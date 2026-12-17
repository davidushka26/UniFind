$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$target = Join-Path $root '.env'
if (Test-Path -LiteralPath $target) {
    Write-Host '.env already exists.'
    return
}

$template = Get-Content -Raw -LiteralPath (Join-Path $root '.env.example')
foreach ($key in @('POSTGRES_PASSWORD', 'IDENTITY_DB_PASSWORD', 'TEMPORAL_DB_PASSWORD')) {
    $random = [byte[]]::new(32)
    $generator = [Security.Cryptography.RandomNumberGenerator]::Create()
    try { $generator.GetBytes($random) } finally { $generator.Dispose() }
    $password = -join ($random | ForEach-Object { $_.ToString('x2') })
    $template = $template -replace "(?m)^$key=(?=\r?$)", "$key=$password"
}
[IO.File]::WriteAllText($target, $template, [Text.UTF8Encoding]::new($false))
Write-Host 'Created .env with separate database passwords.'
