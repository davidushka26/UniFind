$ErrorActionPreference = 'Stop'
$destination = Join-Path (Split-Path $PSScriptRoot -Parent) '.env'
if (Test-Path -LiteralPath $destination) {
    Write-Host '.env already exists; no changes made.'
    exit 0
}
$bytes = New-Object byte[] 32
$rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
$password = [Convert]::ToBase64String($bytes)
$template = Get-Content -Raw (Join-Path (Split-Path $PSScriptRoot -Parent) '.env.example')
[System.IO.File]::WriteAllText($destination, $template.Replace('POSTGRES_PASSWORD=', "POSTGRES_PASSWORD=$password"), [System.Text.UTF8Encoding]::new($false))
Write-Host 'Created .env with a random database password.'
