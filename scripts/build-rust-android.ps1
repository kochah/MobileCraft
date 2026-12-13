param(
    [string]$Abis = "arm64-v8a,x86_64",
    [ValidateSet("release", "debug")]
    [string]$Profile = "release",
    [int]$ApiLevel = 26
)

$ErrorActionPreference = "Stop"
$abiList = @($Abis -split "," | ForEach-Object { $_.Trim() } | Where-Object { $_ })

$repoRoot = Split-Path -Parent $PSScriptRoot
$engineCargo = Join-Path $repoRoot "upstream\pdfcraft\crates\engine\Cargo.toml"
if (-not (Test-Path $engineCargo)) {
    & pwsh -NoProfile -ExecutionPolicy Bypass -File (Join-Path $PSScriptRoot "sync-upstream.ps1") -Apps @("pdfcraft")
    if ($LASTEXITCODE -ne 0) { throw "Failed to sync upstream/pdfcraft" }
}
$manifestPath = Join-Path $repoRoot "rust\pdfcraft-jni\Cargo.toml"
$jniLibsRoot = Join-Path $repoRoot "android\apps\pdfcraft\src\main\jniLibs"

function Resolve-NdkPath {
    if ($env:ANDROID_NDK_HOME -and (Test-Path $env:ANDROID_NDK_HOME)) {
        return $env:ANDROID_NDK_HOME
    }
    if ($env:ANDROID_NDK_ROOT -and (Test-Path $env:ANDROID_NDK_ROOT)) {
        return $env:ANDROID_NDK_ROOT
    }
    $sdkRoot = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } elseif ($env:ANDROID_SDK_ROOT) { $env:ANDROID_SDK_ROOT } else { Join-Path $env:LOCALAPPDATA "Android\Sdk" }
    $ndkDir = Join-Path $sdkRoot "ndk"
    if (Test-Path $ndkDir) {
        $latest = Get-ChildItem $ndkDir -Directory | Sort-Object Name -Descending | Select-Object -First 1
        if ($latest) { return $latest.FullName }
    }
    throw "Android NDK not found. Set ANDROID_NDK_HOME or install NDK via Android SDK."
}

$ndkPath = Resolve-NdkPath
$hostTag = if ($IsLinux) { "linux-x86_64" } elseif ($IsMacOS) { "darwin-x86_64" } else { "windows-x86_64" }
$ndkBin = Join-Path $ndkPath "toolchains\llvm\prebuilt\$hostTag\bin"
if (-not (Test-Path $ndkBin)) {
    throw "NDK LLVM bin directory missing: $ndkBin"
}

$env:PATH = "$ndkBin;$env:PATH"
$ext = if ($IsWindows -or ($env:OS -eq "Windows_NT")) { ".cmd" } else { "" }
$arExe = if ($IsWindows -or ($env:OS -eq "Windows_NT")) { Join-Path $ndkBin "llvm-ar.exe" } else { Join-Path $ndkBin "llvm-ar" }
$ranlibExe = if ($IsWindows -or ($env:OS -eq "Windows_NT")) { Join-Path $ndkBin "llvm-ranlib.exe" } else { Join-Path $ndkBin "llvm-ranlib" }

if ($env:SSL_CERT_FILE -and (Test-Path $env:SSL_CERT_FILE)) {
    $env:CARGO_NET_GIT_FETCH_WITH_CLI = "true"
    $env:CARGO_HTTP_CAINFO = $env:SSL_CERT_FILE
    $env:CARGO_HTTP_CHECK_REVOKE = "false"
    $env:GIT_CONFIG_COUNT = "1"
    $env:GIT_CONFIG_KEY_0 = "http.sslBackend"
    $env:GIT_CONFIG_VALUE_0 = "openssl"
}

$abiMap = @{
    "arm64-v8a" = @{
        Triple = "aarch64-linux-android"
        Upper  = "AARCH64_LINUX_ANDROID"
        Under  = "aarch64_linux_android"
        Clang  = "aarch64-linux-android"
    }
    "x86_64" = @{
        Triple = "x86_64-linux-android"
        Upper  = "X86_64_LINUX_ANDROID"
        Under  = "x86_64_linux_android"
        Clang  = "x86_64-linux-android"
    }
    "armeabi-v7a" = @{
        Triple = "armv7-linux-androideabi"
        Upper  = "ARMV7_LINUX_ANDROIDEABI"
        Under  = "armv7_linux_androideabi"
        Clang  = "armv7a-linux-androideabi"
    }
}

foreach ($abi in $abiList) {
    if (-not $abiMap.ContainsKey($abi)) {
        throw "Unsupported ABI: $abi"
    }
    $cfg = $abiMap[$abi]
    $triple = $cfg.Triple
    $cc = Join-Path $ndkBin "$($cfg.Clang)$ApiLevel-clang$ext"
    $cxx = Join-Path $ndkBin "$($cfg.Clang)$ApiLevel-clang++$ext"
    if (-not (Test-Path $cc)) {
        throw "NDK clang wrapper not found: $cc"
    }

    Set-Item "Env:CARGO_TARGET_$($cfg.Upper)_LINKER" $cc
    Set-Item "Env:CARGO_TARGET_$($cfg.Upper)_RUSTFLAGS" "-C link-arg=-Wl,-z,max-page-size=16384"
    Set-Item "Env:CC_$($cfg.Under)" $cc
    Set-Item "Env:CXX_$($cfg.Under)" $cxx
    Set-Item "Env:AR_$($cfg.Under)" $arExe
    Set-Item "Env:RANLIB_$($cfg.Under)" $ranlibExe
    $env:ANDROID_NDK_ROOT = $ndkPath
    $env:ANDROID_NDK_HOME = $ndkPath

    Write-Host "Building pdfcraft_jni for $abi ($triple, $Profile)..."
    $cargoArgs = @("build", "--manifest-path", $manifestPath, "--target", $triple)
    if ($Profile -eq "release") {
        $cargoArgs += "--release"
    }

    & cargo @cargoArgs
    if ($LASTEXITCODE -ne 0) {
        throw "cargo build failed for $triple"
    }

    $soSrc = Join-Path $repoRoot "rust\pdfcraft-jni\target\$triple\$Profile\libpdfcraft_jni.so"
    if (-not (Test-Path $soSrc)) {
        throw "Expected native library not found: $soSrc"
    }

    $destDir = Join-Path $jniLibsRoot $abi
    New-Item -ItemType Directory -Force -Path $destDir | Out-Null
    $soDst = Join-Path $destDir "libpdfcraft_jni.so"
    Copy-Item -Force $soSrc $soDst
    $sizeMb = [Math]::Round((Get-Item $soDst).Length / 1MB, 2)
    Write-Host "Copied $soDst ($sizeMb MB)"
}
