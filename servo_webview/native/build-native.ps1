$ErrorActionPreference = "Stop"
$scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$moduleDir = Split-Path -Parent $scriptDir
$repoRoot = Split-Path -Parent $moduleDir

# Helper to find Android SDK from environment or local.properties
function Get-AndroidSdkDir {
    if ($env:ANDROID_SDK_ROOT -and (Test-Path $env:ANDROID_SDK_ROOT)) { return $env:ANDROID_SDK_ROOT }
    if ($env:ANDROID_HOME -and (Test-Path $env:ANDROID_HOME)) { return $env:ANDROID_HOME }
    $localProps = Join-Path $repoRoot "local.properties"
    if (Test-Path $localProps) {
        $line = Get-Content $localProps | Where-Object { $_ -match "^sdk\.dir=" } | Select-Object -First 1
        if ($line) {
            $raw = ($line -replace "^sdk\.dir=", "").Trim() -replace "\\\\", "\" -replace "\\:", ":"
            if (Test-Path $raw) { return $raw }
        }
    }
    return $null
}

$sdkDir = Get-AndroidSdkDir

# Check for MSVC link.exe / Visual Studio Build Tools and load VsDevCmd environment if needed
$hasMsvcLink = $null -ne (Get-Command "link.exe" -ErrorAction SilentlyContinue)
if (-not $hasMsvcLink) {
    $vswhere = "${env:ProgramFiles(x86)}\Microsoft Visual Studio\Installer\vswhere.exe"
    if (Test-Path $vswhere) {
        $vsPath = & $vswhere -latest -products * -requires Microsoft.VisualStudio.Component.VC.Tools.x86.x64 -property installationPath
        if ($vsPath) {
            $vsDevCmd = Join-Path $vsPath "Common7\Tools\VsDevCmd.bat"
            if (Test-Path $vsDevCmd) {
                Write-Host "Loading Visual Studio C++ environment from $vsDevCmd"
                $envDump = cmd /c "`"$vsDevCmd`" -arch=x64 -host_arch=x64 -no_logo >nul && set"
                foreach ($line in $envDump) {
                    $idx = $line.IndexOf('=')
                    if ($idx -gt 0) {
                        $name = $line.Substring(0, $idx)
                        $val = $line.Substring($idx + 1)
                        Set-Item -Path "Env:$name" -Value $val
                    }
                }
            }
            $hasMsvcLink = $null -ne (Get-Command "link.exe" -ErrorAction SilentlyContinue)
        }
    }
}
if (-not $hasMsvcLink) {
    throw @"
MSVC C++ Build Tools (link.exe) tidak ditemukan.
Target resmi Servo di Windows (x86_64-pc-windows-msvc) memerlukan Visual Studio 2022 Build Tools (MSVC v143 + Windows SDK + ATL).
Jalankan perintah ini terlebih dahulu di PowerShell:
  winget install Microsoft.VisualStudio.2022.BuildTools --override "--wait --passive --add Microsoft.VisualStudio.Workload.VCTools --add Microsoft.VisualStudio.Component.VC.ATL --includeRecommended"
Setelah selesai, buka ulang terminal lalu jalankan kembali .\gradlew.bat :servo_webview:buildServoNative
"@
}

# Ensure real Python 3 (ignore Microsoft Store WindowsApps stub)
$realPython = Get-Command "python.exe" -All -ErrorAction SilentlyContinue |
    Where-Object { $_.Source -notlike "*\WindowsApps\*" } |
    Select-Object -First 1
if (-not $realPython -and $sdkDir) {
    $ndkPython = Get-ChildItem (Join-Path $sdkDir "ndk") -Directory -ErrorAction SilentlyContinue |
        Sort-Object Name -Descending |
        ForEach-Object { Join-Path $_.FullName "toolchains\llvm\prebuilt\windows-x86_64\python3\python.exe" } |
        Where-Object { Test-Path $_ } |
        Select-Object -First 1
    if ($ndkPython) {
        $pyDir = Split-Path -Parent $ndkPython
        $env:PATH = "$pyDir;" + $env:PATH
        $env:PYTHON3 = $ndkPython
        $env:PYTHON = $ndkPython
        Write-Host "Using Android NDK Python 3: $ndkPython"
    }
}

# Ensure LIBCLANG_PATH for bindgen (mozjs_sys)
if (-not $env:LIBCLANG_PATH) {
    if (Test-Path "C:\Program Files\LLVM\bin\libclang.dll") {
        $env:LIBCLANG_PATH = "C:\Program Files\LLVM\bin"
    } elseif ($sdkDir) {
        $ndkClangBin = Get-ChildItem (Join-Path $sdkDir "ndk") -Directory -ErrorAction SilentlyContinue |
            Sort-Object Name -Descending |
            ForEach-Object { Join-Path $_.FullName "toolchains\llvm\prebuilt\windows-x86_64\bin" } |
            Where-Object { Test-Path (Join-Path $_ "libclang.dll") } |
            Select-Object -First 1
        if ($ndkClangBin) {
            $env:LIBCLANG_PATH = $ndkClangBin
            Write-Host "Using Android NDK libclang: $ndkClangBin"
        }
    }
}

# Ensure cmake is available if not already on PATH
if (-not (Get-Command "cmake.exe" -ErrorAction SilentlyContinue) -and $sdkDir) {
    $sdkCmake = Get-ChildItem (Join-Path $sdkDir "cmake") -Directory -ErrorAction SilentlyContinue |
        Sort-Object Name -Descending |
        ForEach-Object { Join-Path $_.FullName "bin" } |
        Where-Object { Test-Path (Join-Path $_ "cmake.exe") } |
        Select-Object -First 1
    if ($sdkCmake) {
        $env:PATH = "$sdkCmake;" + $env:PATH
        Write-Host "Using Android SDK CMake: $sdkCmake"
    }
}

Push-Location $scriptDir
try {
    cargo build --release
    if ($LASTEXITCODE -ne 0) {
        throw "cargo build --release failed with exit code $LASTEXITCODE"
    }

    $arch = if ([System.Runtime.InteropServices.RuntimeInformation]::OSArchitecture -eq "Arm64") { "aarch64" } else { "x86_64" }
    $targetDir = Join-Path $moduleDir "src\jvmMain\resources\native\windows-$arch"
    New-Item -ItemType Directory -Force -Path $targetDir | Out-Null

    $dllPath = Join-Path $scriptDir "target\release\servo_webview_jni.dll"
    if (-not (Test-Path $dllPath)) {
        throw "Expected DLL not found at $dllPath"
    }

    Copy-Item -Force $dllPath (Join-Path $targetDir "servo_webview_jni.dll")
    Write-Host "Copied servo_webview_jni.dll to $targetDir"
} finally {
    Pop-Location
}
