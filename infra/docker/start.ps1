#Requires -Version 7.0
$ErrorActionPreference = 'Stop'

$envFile = Join-Path $PSScriptRoot '.env'
$keyFile = 'D:/zcx-chen-stack/script/dev/.env'
foreach ($file in @($envFile, $keyFile)) {
    if (!(Test-Path -LiteralPath $file -PathType Leaf)) {
        throw "Required environment file missing: $file"
    }
}

$keyLine = Get-Content -LiteralPath $keyFile | Where-Object { $_ -match '^DEEPSEEK_API_KEY=' } | Select-Object -First 1
if (!$keyLine) {
    throw 'DeepSeek key missing'
}
$key = ($keyLine -split '=', 2)[1].Trim().Trim('"').Trim("'")
if ([string]::IsNullOrWhiteSpace($key)) {
    throw 'DeepSeek key is empty'
}

$previousKey = $env:DEEPSEEK_API_KEY
try {
    $env:DEEPSEEK_API_KEY = $key
    & docker info --format '{{.ServerVersion}}'
    if ($LASTEXITCODE -ne 0) {
        throw 'Docker engine is unavailable'
    }
    & docker compose --env-file $envFile -f (Join-Path $PSScriptRoot 'compose.yaml') -f (Join-Path $PSScriptRoot 'compose.apps.yaml') up -d --build --wait --wait-timeout 180
    if ($LASTEXITCODE -ne 0) {
        throw 'Docker Compose startup failed; inspect the service logs'
    }
} finally {
    $env:DEEPSEEK_API_KEY = $previousKey
    $key = $null
    $keyLine = $null
}
