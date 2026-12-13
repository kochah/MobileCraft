param(
    [string[]]$Abis = @("arm64-v8a", "x86_64"),
    [ValidateSet("debug", "release")]
    [string]$BuildType = "debug",
    [switch]$SkipRust,
    [switch]$SkipTests
)

$ErrorActionPreference = "Stop"

$repoRoot = Split-Path -Parent $PSScriptRoot
$androidDir = Join-Path $repoRoot "android"
$distDir = Join-Path $repoRoot "dist"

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

$gradleTask = if ($BuildType -eq "release") { ":apps:pdfcraft:assembleRelease" } else { ":apps:pdfcraft:assembleDebug" }
$gradleArgs = @("-p", $androidDir)
if (-not $SkipTests) {
    $gradleArgs += ":apps:pdfcraft:testDebugUnitTest"
}
$gradleArgs += $gradleTask

$gradlew = if ($IsWindows -or ($env:OS -eq "Windows_NT")) {
    Join-Path $androidDir "gradlew.bat"
} else {
    Join-Path $androidDir "gradlew"
}

& $gradlew @gradleArgs
if ($LASTEXITCODE -ne 0) {
    throw "Gradle build failed"
}

$apkOutDir = Join-Path $androidDir "apps\pdfcraft\build\outputs\apk\$BuildType"
$apkFile = Get-ChildItem $apkOutDir -Filter "*.apk" | Select-Object -First 1
if (-not $apkFile) {
    throw "No APK generated under $apkOutDir"
}

New-Item -ItemType Directory -Force -Path $distDir | Out-Null
$version = "0.1.0-alpha.1"
$destApk = Join-Path $distDir "mobilecraft-pdf-$version-$BuildType.apk"
Copy-Item -Force $apkFile.FullName $destApk
$sizeMb = [Math]::Round((Get-Item $destApk).Length / 1MB, 2)
Write-Host "Built APK: $destApk ($sizeMb MB)"
