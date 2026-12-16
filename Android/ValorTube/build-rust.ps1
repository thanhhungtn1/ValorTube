param(
    [switch]$Release,
    [string[]]$Abis = @("arm64-v8a", "armeabi-v7a", "x86_64")
)

# Step 1 of the Android build (ytm-rs workflow): compile crates/rusttube-core
# to .so for each ABI with cargo-ndk, then generate the UniFFI Kotlin
# bindings. Run .\build-rust.ps1 [-Release] before any ./gradlew build;
# the generated jniLibs/ and java/uniffi/ trees are gitignored.

$ErrorActionPreference = "Stop"

$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot "..\..")).Path
$manifestPath = Join-Path $repoRoot "crates\Cargo.toml"
$jniLibsDir = Join-Path $PSScriptRoot "app\src\main\jniLibs"
$kotlinOutDir = Join-Path $PSScriptRoot "app\src\main\java"

$cargoBin = Join-Path $env:USERPROFILE ".cargo\bin"
if (Test-Path $cargoBin) { $env:PATH = "$cargoBin;$env:PATH" }

# Resolve ANDROID_NDK_HOME if unset
if (-not $env:ANDROID_NDK_HOME -or -not (Test-Path $env:ANDROID_NDK_HOME)) {
    $sdkRoot = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { Join-Path $env:LOCALAPPDATA "Android\Sdk" }
    $ndkParent = Join-Path $sdkRoot "ndk"
    if (Test-Path $ndkParent) {
        $latestNdk = Get-ChildItem -Path $ndkParent -Directory | Sort-Object Name -Descending | Select-Object -First 1
        if ($latestNdk) {
            $env:ANDROID_NDK_HOME = $latestNdk.FullName
        }
    }
}

if (-not $env:ANDROID_NDK_HOME -or -not (Test-Path $env:ANDROID_NDK_HOME)) {
    throw "ANDROID_NDK_HOME could not be resolved. Install Android NDK and set ANDROID_NDK_HOME."
}

Write-Host "Using ANDROID_NDK_HOME=$env:ANDROID_NDK_HOME"
New-Item -ItemType Directory -Force -Path $jniLibsDir | Out-Null
New-Item -ItemType Directory -Force -Path $kotlinOutDir | Out-Null

$ndkArgs = @("ndk")
foreach ($abi in $Abis) {
    $ndkArgs += @("-t", $abi)
}
$ndkArgs += @(
    "-o", $jniLibsDir,
    "--platform", "26",
    "build",
    "--manifest-path", $manifestPath,
    "-p", "rusttube-android-ffi"
)
if ($Release) {
    $ndkArgs += "--release"
}

Write-Host "Running: cargo $($ndkArgs -join ' ')"
# Cargo writes progress to stderr; Windows PowerShell 5.1 would turn that
# into a terminating error under $ErrorActionPreference = "Stop".
$ErrorActionPreference = "Continue"
& cargo @ndkArgs
$ErrorActionPreference = "Stop"
if ($LASTEXITCODE -ne 0) {
    exit $LASTEXITCODE
}

$firstAbi = $Abis[0]
$arm64So = Join-Path $jniLibsDir "$firstAbi\librusttube_android_ffi.so"
if (-not (Test-Path $arm64So)) {
    throw "Expected compiled shared library not found at $arm64So"
}

$bindgenLib = $arm64So
if ($Release) {
    Write-Host "Building unstripped host rusttube-android-ffi for UniFFI metadata extraction..."
    $ErrorActionPreference = "Continue"
    & cargo build --manifest-path $manifestPath -p rusttube-android-ffi
    $ErrorActionPreference = "Stop"
    if ($LASTEXITCODE -ne 0) {
        exit $LASTEXITCODE
    }
    $hostDll = Join-Path $repoRoot "crates\target\debug\rusttube_android_ffi.dll"
    $hostSo = Join-Path $repoRoot "crates\target\debug\librusttube_android_ffi.so"
    if (Test-Path $hostDll) {
        $bindgenLib = $hostDll
    } elseif (Test-Path $hostSo) {
        $bindgenLib = $hostSo
    }
}

Write-Host "Generating UniFFI Kotlin bindings from $bindgenLib..."
$ErrorActionPreference = "Continue"
& cargo run --manifest-path $manifestPath --bin uniffi-bindgen -- generate `
    --library $bindgenLib `
    --language kotlin `
    --out-dir $kotlinOutDir
$ErrorActionPreference = "Stop"
if ($LASTEXITCODE -ne 0) {
    exit $LASTEXITCODE
}

Write-Host "Rust Android build and UniFFI binding generation succeeded."
