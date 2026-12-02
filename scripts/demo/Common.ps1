# Shared helpers for the demo scripts. Dot-source it: . "$PSScriptRoot\Common.ps1"
# No secret is stored here. Tokens are minted locally from $env:JWT_SECRET.
$script:Passed = 0
$script:Failed = 0

function New-DemoToken([string]$Subject, [string]$Role, [int]$Minutes = 4) {
    if (-not $env:JWT_SECRET) { throw 'Set $env:JWT_SECRET first (same value as the running services).' }
    & (Join-Path $PSScriptRoot '..\New-ServiceToken.ps1') -Secret $env:JWT_SECRET -Subject $Subject -Role $Role -Minutes $Minutes
}

function Write-Result([string]$Name, [bool]$Ok, [string]$Detail) {
    if ($Ok) { $script:Passed++; Write-Host ("[PASS] {0} {1}" -f $Name, $Detail) -ForegroundColor Green }
    else { $script:Failed++; Write-Host ("[FAIL] {0} {1}" -f $Name, $Detail) -ForegroundColor Red }
}

# Calls curl.exe. The JSON body goes through a temp file because PowerShell 5.1 loses quotes on inline JSON.
function Invoke-Api {
    param(
        [string]$Name,
        [string]$Method,
        [string]$Url,
        [string]$Token,
        $Body,
        [int[]]$Expect
    )
    $out = [IO.Path]::GetTempFileName()
    $bodyFile = $null
    try {
        $curlArgs = @('-s', '-o', $out, '-w', '%{http_code}', '-X', $Method, $Url, '-H', 'Accept: application/json', '--max-time', '15')
        if ($Token) { $curlArgs += @('-H', "Authorization: Bearer $Token") }
        if ($null -ne $Body) {
            $bodyFile = [IO.Path]::GetTempFileName()
            $json = $Body | ConvertTo-Json -Compress
            [IO.File]::WriteAllText($bodyFile, $json, (New-Object Text.UTF8Encoding($false)))
            $curlArgs += @('-H', 'Content-Type: application/json', '--data-binary', "@$bodyFile")
        }
        $code = [int](& curl.exe @curlArgs)
        $raw = [IO.File]::ReadAllText($out)
        $parsed = $null
        if ($raw) { try { $parsed = $raw | ConvertFrom-Json } catch { $parsed = $null } }
        $errorCode = ''
        if ($parsed -and $parsed.PSObject.Properties['code']) { $errorCode = " code=$($parsed.code)" }
        if ($code -eq 0) {
            Write-Result $Name $false '-> no answer (is the service running?)'
        } else {
            Write-Result $Name ($Expect -contains $code) ("-> HTTP $code$errorCode (expected " + ($Expect -join '/') + ')')
        }
        [pscustomobject]@{ Code = $code; Raw = $raw; Json = $parsed }
    } finally {
        Remove-Item $out -ErrorAction SilentlyContinue
        if ($bodyFile) { Remove-Item $bodyFile -ErrorAction SilentlyContinue }
    }
}

function Write-Summary {
    Write-Host ''
    Write-Host ("Passed: {0}  Failed: {1}" -f $script:Passed, $script:Failed)
    if ($script:Failed -gt 0) { exit 1 }
}
