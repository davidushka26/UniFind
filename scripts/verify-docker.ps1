param([string]$DockerCommand = 'docker')

$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path $PSScriptRoot -Parent
$composeFile = Join-Path $projectRoot 'compose.yaml'
$environmentFile = Join-Path $projectRoot '.env'
$reportDirectory = Join-Path $projectRoot '.local'
$reportPath = Join-Path $reportDirectory 'docker-verification.json'
$projectName = 'unifind-check-' + [Guid]::NewGuid().ToString('N').Substring(0, 12)

if (-not (Get-Command $DockerCommand -ErrorAction SilentlyContinue)) {
    $dockerCandidates = @(
        "$env:LOCALAPPDATA\Programs\DockerDesktop\resources\bin\docker.exe",
        "$env:ProgramFiles\Docker\Docker\resources\bin\docker.exe"
    )
    $DockerCommand = $dockerCandidates | Where-Object { Test-Path -LiteralPath $_ } | Select-Object -First 1
    if (-not $DockerCommand) { throw 'Install Docker Desktop, start it, and run this script again.' }
}

$engineType = & $DockerCommand info --format '{{.OSType}}'
if ($LASTEXITCODE -ne 0 -or $engineType -ne 'linux') {
    throw 'Start Docker Desktop with the Linux containers backend before running this script.'
}
$engineVersion = & $DockerCommand version --format '{{.Server.Version}}'
if ($LASTEXITCODE -ne 0) { throw 'Could not read Docker Engine version.' }
$composeExecutable = $DockerCommand
$composePrefix = @('compose')
$composeVersion = try { & $DockerCommand compose version --short 2>$null } catch { $null }
if (($LASTEXITCODE -ne 0 -or -not $composeVersion) -and (Get-Command docker-compose -ErrorAction SilentlyContinue)) {
    $composeExecutable = 'docker-compose'
    $composePrefix = @()
    $composeVersion = & $composeExecutable version --short
}
if ($LASTEXITCODE -ne 0 -or -not $composeVersion) { throw 'Docker Compose is unavailable.' }

if (-not (Test-Path -LiteralPath $environmentFile)) { & (Join-Path $PSScriptRoot 'init-env.ps1') }
[void][System.IO.Directory]::CreateDirectory($reportDirectory)

if ($projectName -notmatch '^unifind-check-[0-9a-f]{12}$') { throw 'Invalid verification project name.' }
$composeArguments = @('--project-directory', $projectRoot, '--env-file', $environmentFile,
    '-f', $composeFile, '--project-name', $projectName)
function Invoke-VerificationCompose {
    param([string[]]$ComposeCommand)
    & $composeExecutable @composePrefix @composeArguments @ComposeCommand
    if ($LASTEXITCODE -ne 0) { throw "Docker Compose failed: $($ComposeCommand -join ' ')" }
}
function Wait-VerificationServer {
    for ($attempt = 0; $attempt -lt 45; $attempt++) {
        try {
            $health = Invoke-RestMethod -UseBasicParsing "$baseUrl/health" -TimeoutSec 5
            if ($health.status -eq 'UP') { return }
        } catch { }
        Start-Sleep -Seconds 2
    }
    Invoke-VerificationCompose -ComposeCommand @('logs', '--tail', '80', 'server')
    throw 'The server did not become healthy.'
}

$portListener = [System.Net.Sockets.TcpListener]::new([System.Net.IPAddress]::Loopback, 0)
$portListener.Start()
try { $serverPort = $portListener.LocalEndpoint.Port } finally { $portListener.Stop() }
$previousServerPort = [Environment]::GetEnvironmentVariable('SERVER_PORT', 'Process')
$baseUrl = "http://127.0.0.1:$serverPort"
$containersCreated = $false
$checksPassed = $false
try {
    $env:SERVER_PORT = [string]$serverPort
    Write-Host "Verification project: $projectName; server: $baseUrl"
    Invoke-VerificationCompose -ComposeCommand @('--profile', 'test', 'config', '--quiet')
    Invoke-VerificationCompose -ComposeCommand @('-f', (Join-Path $projectRoot 'compose.dev.yaml'), 'config', '--quiet')
    $containersCreated = $true
    Invoke-VerificationCompose -ComposeCommand @('--profile', 'test', 'run', '--build', '--rm', 'tests')
    Invoke-VerificationCompose -ComposeCommand @('up', '--build', '-d', '--wait', 'server')
    Wait-VerificationServer
    & (Join-Path $PSScriptRoot 'demo.ps1') -BaseUrl $baseUrl
    Invoke-VerificationCompose -ComposeCommand @('stop', 'identity')
    & (Join-Path $PSScriptRoot 'demo.ps1') -BaseUrl $baseUrl -IdentityUnavailable
    Invoke-VerificationCompose -ComposeCommand @('up', '-d', '--wait', 'identity')
    $before = (Invoke-RestMethod -UseBasicParsing "$baseUrl/api/v1/posts?status=RETURNED").items |
        Where-Object title -eq 'Headphones found' | Select-Object -First 1
    if (-not $before) { throw 'The completed return is missing.' }
    Invoke-VerificationCompose -ComposeCommand @('up', '-d', '--wait', '--force-recreate', 'db', 'identity-db', 'identity', 'server')
    Wait-VerificationServer
    $after = Invoke-RestMethod -UseBasicParsing "$baseUrl/api/v1/posts/$($before.id)"
    if ($after.id -ne $before.id -or $after.status -ne 'RETURNED') {
        throw 'The completed return was not preserved after container recreation.'
    }
    $checksPassed = $true
} finally {
    try {
        if ($containersCreated) {
            Invoke-VerificationCompose -ComposeCommand @('--profile', 'test', 'down', '--volumes', '--remove-orphans')
        }
    } finally {
        [Environment]::SetEnvironmentVariable('SERVER_PORT', $previousServerPort, 'Process')
    }
}

if ($checksPassed) {
    $report = [ordered]@{
        checkedAt = [DateTime]::UtcNow.ToString('o')
        dockerEngine = [string]$engineVersion
        dockerCompose = [string]$composeVersion
        checks = @('compose-configurations', 'unit-and-postgresql-tests', 'runtime-health',
            'full-return-and-errors-over-http', 'identity-unavailable', 'persistence-after-container-recreation')
        result = 'PASSED'
    }
    [System.IO.File]::WriteAllText($reportPath, ($report | ConvertTo-Json -Depth 4), [System.Text.UTF8Encoding]::new($false))
    Write-Host "All Docker checks passed. Report: $reportPath"
}
