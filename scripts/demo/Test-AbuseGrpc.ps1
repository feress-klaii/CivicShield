<#
.SYNOPSIS
  Calls abuse-service with grpcurl: unary ScoreReport, client-streaming ScoreBatch and the auth errors.
.DESCRIPTION
  Needs grpcurl on the PATH (https://github.com/fullstorydev/grpcurl) and $env:JWT_SECRET set.
  The server has no reflection, so the .proto file is passed with -proto.
.EXAMPLE
  $env:JWT_SECRET = '<same value as .env>'
  .\scripts\demo\Test-AbuseGrpc.ps1
#>
param([string]$Target = 'localhost:9092')
$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'Common.ps1')

if (-not (Get-Command grpcurl -ErrorAction SilentlyContinue)) { throw 'grpcurl is not on the PATH.' }
$protoDir = (Resolve-Path (Join-Path $PSScriptRoot '..\..\contracts\grpc')).Path
$service = 'civicshield.abuse.v1.AbuseService'

# grpcurl writes its status errors to stderr, so the call is run with the error preference relaxed.
function Invoke-Grpc([string]$Name, [string]$Method, [string]$Token, [string]$Json, [string]$ExpectText) {
    $headers = @()
    if ($Token) { $headers = @('-H', "authorization: Bearer $Token") }
    $previous = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        $output = ($Json | & grpcurl -plaintext -max-time 5 -import-path $protoDir -proto abuse.proto @headers -d '@' $Target "$service/$Method" 2>&1 | Out-String)
    } finally { $ErrorActionPreference = $previous }
    Write-Result $Name ($output -match $ExpectText) "(expected: $ExpectText)"
    $output.TrimEnd().Split("`n") | ForEach-Object { Write-Host "    $_" -ForegroundColor DarkGray }
}

$serviceToken = New-DemoToken 'report-service' 'SERVICE' 4
$citizenToken = New-DemoToken 'a-citizen' 'CITIZEN' 4
$reporter = 'reporter-' + [Guid]::NewGuid().ToString('N').Substring(0, 8)
$clean = '{"report_id":"11111111-1111-1111-1111-111111111111","user_id":"' + $reporter + '","text":"Large pothole near the bus stop on Avenue Habib Bourguiba"}'
$spam = '{"report_id":"22222222-2222-2222-2222-222222222222","user_id":"' + $reporter + '","text":"ok"}'

Write-Host '== ScoreReport (unary)'
Invoke-Grpc 'clean report' 'ScoreReport' $serviceToken $clean 'riskLevel'
Invoke-Grpc 'very short text (short-text rule, still answered)' 'ScoreReport' $serviceToken $spam 'riskLevel'
Write-Host ''
Write-Host '== ScoreBatch (client streaming: two messages on stdin, one summary back)'
Invoke-Grpc 'batch of two' 'ScoreBatch' $serviceToken ($clean + "`n" + $spam) 'total'
Write-Host ''
Write-Host '== Errors'
Invoke-Grpc 'no token' 'ScoreReport' $null $clean 'Unauthenticated'
Invoke-Grpc 'citizen token (not a service)' 'ScoreReport' $citizenToken $clean 'PermissionDenied'
Invoke-Grpc 'missing report_id' 'ScoreReport' $serviceToken '{"user_id":"x","text":"hello"}' 'InvalidArgument'

Write-Summary
