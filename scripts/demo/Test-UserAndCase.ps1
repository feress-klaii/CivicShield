<#
.SYNOPSIS
  Checks user-service and case-service through the gateway and prints PASS or FAIL per call.
.DESCRIPTION
  Needs the stack running and $env:JWT_SECRET set to the same value as the services.
  Operator and service tokens are minted locally with scripts\New-ServiceToken.ps1.
  The internal incident endpoint is called on case-service directly (-CaseDirectUrl) because the gateway blocks it on purpose.
  Without the gateway, pass -UserUrl and -CaseUrl to talk to the services directly.
.EXAMPLE
  $env:JWT_SECRET = '<same value as .env>'
  .\scripts\demo\Test-UserAndCase.ps1
.EXAMPLE
  .\scripts\demo\Test-UserAndCase.ps1 -UserUrl http://localhost:8081 -CaseUrl http://localhost:8083
#>
param(
    [string]$GatewayUrl = 'http://localhost:8080',
    [string]$CaseDirectUrl = 'http://localhost:8083',
    [string]$UserUrl = '',
    [string]$CaseUrl = ''
)
$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'Common.ps1')

# Through the gateway by default, straight to the services when -UserUrl / -CaseUrl are given.
$userBase = if ($UserUrl) { $UserUrl } else { $GatewayUrl }
$caseBase = if ($CaseUrl) { $CaseUrl } else { $GatewayUrl }
$userApi = "$userBase/api/v1"
$caseApi = "$caseBase/api/v1"
$caseDirect = if ($CaseUrl) { $CaseUrl } else { $CaseDirectUrl }
$email = "demo-$([Guid]::NewGuid().ToString('N').Substring(0, 8))@example.test"
$password = [Guid]::NewGuid().ToString('N') + 'aA1!'

Write-Host "== user-service ($userBase)"
$r = Invoke-Api 'register' 'POST' "$userApi/auth/register" -Body @{ email = $email; password = $password; firstName = 'Demo'; lastName = 'Citizen' } -Expect 201
Invoke-Api 'register same email again' 'POST' "$userApi/auth/register" -Body @{ email = $email; password = $password; firstName = 'Demo'; lastName = 'Citizen' } -Expect 409 | Out-Null
Invoke-Api 'register invalid data' 'POST' "$userApi/auth/register" -Body @{ email = 'not-an-email'; password = 'short'; firstName = ''; lastName = '' } -Expect 400 | Out-Null
Invoke-Api 'login wrong password' 'POST' "$userApi/auth/login" -Body @{ email = $email; password = 'wrong-password-123' } -Expect 401 | Out-Null
$login = Invoke-Api 'login' 'POST' "$userApi/auth/login" -Body @{ email = $email; password = $password } -Expect 200
$citizenToken = $null
$citizenId = $null
if ($login.Json) { $citizenToken = $login.Json.accessToken; $citizenId = $login.Json.userId }
Invoke-Api 'me without token' 'GET' "$userApi/users/me" -Expect 401 | Out-Null
Invoke-Api 'me' 'GET' "$userApi/users/me" -Token $citizenToken -Expect 200 | Out-Null
Invoke-Api 'citizen tries to become ADMIN' 'PATCH' "$userApi/users/$citizenId/role" -Token $citizenToken -Body @{ role = 'ADMIN' } -Expect 403 | Out-Null

Write-Host ''
Write-Host "== case-service: access control ($caseBase)"
Invoke-Api 'incidents without token' 'GET' "$caseApi/incidents" -Expect 401 | Out-Null
Invoke-Api 'incidents as citizen' 'GET' "$caseApi/incidents" -Token $citizenToken -Expect 403 | Out-Null
$serviceToken = New-DemoToken 'report-service' 'SERVICE' 4
$operatorToken = New-DemoToken 'demo-operator' 'OPERATOR' 10
if (-not $CaseUrl) {
    Invoke-Api 'internal endpoint through the gateway is hidden' 'POST' "$caseApi/internal/incidents" -Token $serviceToken -Body @{ reportId = [Guid]::NewGuid().ToString() } -Expect 404 | Out-Null
}
Invoke-Api 'internal endpoint with an operator token' 'POST' "$caseDirect/api/v1/internal/incidents" -Token $operatorToken -Body @{ reportId = [Guid]::NewGuid().ToString() } -Expect 403 | Out-Null

Write-Host ''
Write-Host '== case-service: incident lifecycle'
$reportId = [Guid]::NewGuid().ToString()
$incidentBody = @{
    reportId = $reportId; reporterUserId = $citizenId
    category = 'POTHOLE'; description = 'Deep pothole in the middle of the lane'
    latitude = 36.8065; longitude = 10.1815; priority = 'MEDIUM'; abuseRiskLevel = 'LOW'
}
$created = Invoke-Api 'create incident (service token)' 'POST' "$caseDirect/api/v1/internal/incidents" -Token $serviceToken -Body $incidentBody -Expect 201
$repeat = Invoke-Api 'same report again returns the same incident' 'POST' "$caseDirect/api/v1/internal/incidents" -Token $serviceToken -Body $incidentBody -Expect 200
if ($created.Json -and $repeat.Json) {
    Write-Result 'same incident id' ($created.Json.id -eq $repeat.Json.id) ''
}
$id = $null
if ($created.Json) { $id = $created.Json.id }
Invoke-Api 'list incidents' 'GET' "$caseApi/incidents?status=OPEN" -Token $operatorToken -Expect 200 | Out-Null
Invoke-Api 'get incident' 'GET' "$caseApi/incidents/$id" -Token $operatorToken -Expect 200 | Out-Null
Invoke-Api 'get unknown incident' 'GET' "$caseApi/incidents/$([Guid]::NewGuid())" -Token $operatorToken -Expect 404 | Out-Null
Invoke-Api 'change status to IN_PROGRESS' 'PATCH' "$caseApi/incidents/$id/status" -Token $operatorToken -Body @{ status = 'IN_PROGRESS'; note = 'Crew assigned' } -Expect 200 | Out-Null
Invoke-Api 'change status to an unknown value' 'PATCH' "$caseApi/incidents/$id/status" -Token $operatorToken -Body @{ status = 'DONE' } -Expect 400 | Out-Null
Invoke-Api 'history' 'GET' "$caseApi/incidents/$id/history" -Token $operatorToken -Expect 200 | Out-Null
# 200 when the work order was held for review, 409 when it is not waiting for approval.
Invoke-Api 'approve work order' 'POST' "$caseApi/incidents/$id/work-order/approve" -Token $operatorToken -Expect 200, 409 | Out-Null

Write-Host ''
Write-Host '== case-service: nearby reports (SSE, needs correlation-service)'
$sse = & curl.exe -s -N --max-time 8 -w "`nHTTP %{http_code}" -H 'Accept: text/event-stream' -H "Authorization: Bearer $operatorToken" "$caseApi/incidents/$id/nearby-reports?radiusMeters=200&maxResults=10"
$sse | ForEach-Object { Write-Host "  $_" }
Write-Host '  Expected with correlation-service up: "event:report" lines then "event:done". Without it: an "event:error" or an HTTP 503 JSON error.'

Write-Summary
