param(
    [string]$BaseUrl = 'http://127.0.0.1:8080',
    [switch]$CheckRestartRecovery
)
$ErrorActionPreference = 'Stop'
$previousOrigin = $env:HEALTHLINK_API_ORIGIN
$env:HEALTHLINK_API_ORIGIN = $BaseUrl.TrimEnd('/')
Push-Location ([System.IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..')))
try {
    $nodeArguments = @('microservices/scripts/Test-MicroservicesAuth.mjs')
    if ($CheckRestartRecovery) { $nodeArguments += '--check-restart-recovery' }
    node @nodeArguments
    if ($LASTEXITCODE -ne 0) { throw 'Authenticated microservices checks failed.' }
} finally {
    Pop-Location
    $env:HEALTHLINK_API_ORIGIN = $previousOrigin
}
