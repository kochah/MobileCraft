param(
    [string[]]$Apps = @("pdfcraft")
)

$ErrorActionPreference = "Stop"

$repoRoot = Split-Path -Parent $PSScriptRoot
$sourcesPath = Join-Path $repoRoot "upstream\sources.json"
if (-not (Test-Path $sourcesPath)) {
    throw "Missing upstream manifest: $sourcesPath"
}

$manifest = Get-Content $sourcesPath -Raw | ConvertFrom-Json -AsHashtable
$gitPrefix = @()
if ($env:SSL_CERT_FILE -and (Test-Path $env:SSL_CERT_FILE)) {
    $gitPrefix += @("-c", "http.sslBackend=openssl")
}

foreach ($app in $Apps) {
    if (-not $manifest.ContainsKey($app)) {
        throw "Unknown upstream app '$app' in $sourcesPath"
    }
    $entry = $manifest[$app]
    $url = $entry["url"]
    $rev = $entry["rev"]
    $targetDir = Join-Path $repoRoot "upstream\$app"

    if (Test-Path (Join-Path $targetDir ".git")) {
        $head = (& git -C $targetDir rev-parse HEAD 2>$null)
        if ($LASTEXITCODE -eq 0 -and $head -and $head.Trim() -eq $rev) {
            Write-Host "upstream/${app}: Already at $rev"
            continue
        }
        Write-Host "upstream/${app}: Updating checkout to $rev..."
        & git -C $targetDir @gitPrefix fetch --depth 1 origin $rev
        if ($LASTEXITCODE -ne 0) { throw "git fetch failed for $app" }
        & git -C $targetDir checkout --detach FETCH_HEAD
        if ($LASTEXITCODE -ne 0) { throw "git checkout failed for $app" }
    } else {
        Write-Host "upstream/${app}: Cloning $url @ $rev..."
        New-Item -ItemType Directory -Force -Path $targetDir | Out-Null
        & git -C $targetDir init -q
        & git -C $targetDir remote add origin $url
        & git -C $targetDir @gitPrefix fetch --depth 1 origin $rev
        if ($LASTEXITCODE -ne 0) { throw "git fetch failed for $app" }
        & git -C $targetDir checkout --detach FETCH_HEAD
        if ($LASTEXITCODE -ne 0) { throw "git checkout failed for $app" }
    }
}
