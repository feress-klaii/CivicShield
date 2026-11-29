<#
.SYNOPSIS
  Creates a signed HS256 token for local demos and manual tests. Never use a real secret with it.
.EXAMPLE
  .\scripts\New-ServiceToken.ps1 -Secret $env:JWT_SECRET -Subject report-service
  .\scripts\New-ServiceToken.ps1 -Secret $env:JWT_SECRET -Subject operator-1 -Role OPERATOR -Minutes 15
#>
param(
    [Parameter(Mandatory = $true)][string]$Secret,
    [Parameter(Mandatory = $true)][string]$Subject,
    [ValidateSet('SERVICE', 'OPERATOR', 'ADMIN', 'CITIZEN')][string]$Role = 'SERVICE',
    [int]$Minutes = 4
)

if ($Role -eq 'SERVICE' -and $Minutes -gt 5) {
    throw 'Service tokens may live at most 5 minutes.'
}

function ConvertTo-Base64Url([byte[]]$Bytes) {
    [Convert]::ToBase64String($Bytes).TrimEnd('=').Replace('+', '-').Replace('/', '_')
}

$issuedAt = [DateTimeOffset]::UtcNow.ToUnixTimeSeconds()
$header = ConvertTo-Base64Url ([Text.Encoding]::UTF8.GetBytes('{"alg":"HS256","typ":"JWT"}'))
$claims = [ordered]@{ sub = $Subject; role = $Role; iat = $issuedAt; exp = $issuedAt + ($Minutes * 60) } |
    ConvertTo-Json -Compress
$payload = ConvertTo-Base64Url ([Text.Encoding]::UTF8.GetBytes($claims))

$hmac = New-Object System.Security.Cryptography.HMACSHA256
$hmac.Key = [Convert]::FromBase64String($Secret)
$signature = ConvertTo-Base64Url ($hmac.ComputeHash([Text.Encoding]::UTF8.GetBytes("$header.$payload")))

"$header.$payload.$signature"