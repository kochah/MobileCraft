param(
    [string[]]$Abis = @("arm64-v8a", "x86_64"),
    [switch]$SkipRust,
    [switch]$SkipTests
)

$ErrorActionPreference = "Stop"

$repoRoot = Split-Path -Parent $PSScriptRoot
$androidDir = Join-Path $repoRoot "android"
$distDir = Join-Path $repoRoot "dist"
$keystoreProps = Join-Path $androidDir "keystore.properties"

if (-not (Test-Path $keystoreProps) -and -not $env:MOBILECRAFT_KEYSTORE_PATH) {
    throw "Missing signing config. Copy android\keystore.properties.example to android\keystore.properties or set MOBILECRAFT_KEYSTORE_* env vars."
}

if (-not $SkipRust) {
    $rustScript = Join-Path $PSScriptRoot "build-rust-android.ps1"
    & pwsh -NoProfile -ExecutionPolicy Bypass -File $rustScript -Abis $Abis -Profile "release"
    if ($LASTEXITCODE -ne 0) {
        throw "Rust Android cross-compilation failed"
    }
}

if (-not $env:JAVA_HOME -or -not (Test-Path $env:JAVA_HOME)) {
    $jdkCandidate = "C:\Program Files\Android\openjdk\jdk-21.0.8"
    if (Test-Path $jdkCandidate) {
        $env:JAVA_HOME = $jdkCandidate
    }
}

$gradleArgs = @("-p", $androidDir)
if (-not $SkipTests) {
    $gradleArgs += ":apps:pdfcraft:testDebugUnitTest"
}
$gradleArgs += ":apps:pdfcraft:bundleRelease"

$gradlew = if ($IsWindows -or ($env:OS -eq "Windows_NT")) {
    Join-Path $androidDir "gradlew.bat"
} else {
    Join-Path $androidDir "gradlew"
}

& $gradlew @gradleArgs
if ($LASTEXITCODE -ne 0) {
    throw "Gradle bundleRelease failed"
}

$aabOutDir = Join-Path $androidDir "apps\pdfcraft\build\outputs\bundle\release"
$aabFile = Get-ChildItem $aabOutDir -Filter "*.aab" | Select-Object -First 1
if (-not $aabFile) {
    throw "No AAB generated under $aabOutDir"
}

New-Item -ItemType Directory -Force -Path $distDir | Out-Null
$version = "0.1.0-alpha.1"
$destAab = Join-Path $distDir "mobilecraft-pdf-$version-release.aab"
Copy-Item -Force $aabFile.FullName $destAab

$jarsigner = Join-Path $env:JAVA_HOME "bin\jarsigner"
if ($IsWindows -or ($env:OS -eq "Windows_NT")) { $jarsigner += ".exe" }
if (Test-Path $jarsigner) {
    $verifyOut = & $jarsigner -verify $destAab 2>&1 | Out-String
    if ($LASTEXITCODE -ne 0 -or $verifyOut -notmatch "jar verified") {
        throw "AAB signature verification failed for $destAab`n$verifyOut"
    }
    Write-Host "Signature verified with jarsigner."
}

$sizeMb = [Math]::Round((Get-Item $destAab).Length / 1MB, 2)
Write-Host "Built AAB: $destAab ($sizeMb MB)"
