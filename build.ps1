# Build the APK without Android Studio, using a portable toolchain folder
# (JDK 17 + Android SDK with NDK 27.2 and CMake 3.31.6).
#   .\build.ps1 -Tools D:\android-tools            -> SampleGenYo.apk
#   .\build.ps1 -Tools D:\android-tools -Install   -> + adb install to a connected phone
param([switch]$Install, [string]$Tools = $env:SAMPLEGEN_TOOLS)
$ErrorActionPreference = "Stop"
if (-not $Tools) { throw "Pass -Tools <folder> or set SAMPLEGEN_TOOLS" }
$env:JAVA_HOME = (Get-ChildItem $Tools -Directory -Filter "jdk-17*" | Select-Object -First 1).FullName
$env:ANDROID_HOME = Join-Path $Tools "sdk"
Set-Content -Path "$PSScriptRoot\local.properties" -Value ("sdk.dir=" + $env:ANDROID_HOME.Replace([char]92, [char]47)) -Encoding ascii
Push-Location $PSScriptRoot
try {
    & .\gradlew.bat --no-daemon assembleRelease
    if ($LASTEXITCODE -ne 0) { throw "Gradle build failed" }
    Copy-Item "app\build\outputs\apk\release\app-release.apk" "SampleGenYo.apk" -Force
    Write-Host "APK: $PSScriptRoot\SampleGenYo.apk"
    if ($Install) { & (Join-Path $env:ANDROID_HOME "platform-tools\adb.exe") install -r "SampleGenYo.apk" }
} finally { Pop-Location }
