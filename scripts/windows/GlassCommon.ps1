# Fonctions communes aux scripts GLASS Widgets (Windows / PowerShell 5.1+).
# 'Continue' : sous Windows PowerShell 5.1, 'Stop' transforme la moindre sortie stderr d'adb en erreur fatale.
$ErrorActionPreference = 'Continue'
$Global:GlassPackage = 'com.glass.widgets.debug'
$Global:GlassTestPackage = 'com.glass.widgets.debug.test'
$Global:RepoRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path

function Write-Step($msg) { Write-Host "`n==> $msg" -ForegroundColor Cyan }
function Write-Ok($msg) { Write-Host "  [OK] $msg" -ForegroundColor Green }
function Write-Warn2($msg) { Write-Host "  [!] $msg" -ForegroundColor Yellow }
function Write-Err($msg) { Write-Host "  [ECHEC] $msg" -ForegroundColor Red }

function Find-AndroidSdk {
    $candidates = @($env:ANDROID_HOME, $env:ANDROID_SDK_ROOT, (Join-Path $env:LOCALAPPDATA 'Android\Sdk'), 'C:\Android\Sdk') | Where-Object { $_ }
    foreach ($c in $candidates) { if (Test-Path (Join-Path $c 'platform-tools\adb.exe')) { return (Resolve-Path $c).Path } }
    throw "SDK Android introuvable. Installez Android Studio (SDK Manager) ou définissez ANDROID_HOME."
}

function Get-Adb { Join-Path (Find-AndroidSdk) 'platform-tools\adb.exe' }
function Get-EmulatorExe { Join-Path (Find-AndroidSdk) 'emulator\emulator.exe' }

# Fonction simple (sans bloc param) : tous les arguments, y compris ceux qui commencent par « - » (-W, -r, -e…),
# sont transmis tels quels à adb au lieu d'être interprétés comme paramètres PowerShell.
function Invoke-Adb {
    $adb = Get-Adb
    $adbOutput = & $adb @args 2>&1
    return ($adbOutput | Out-String)
}

function Get-OnlineDevice {
    $lines = (Invoke-Adb devices) -split "`r?`n" | Where-Object { $_ -match "`tdevice$" }
    if ($lines.Count -eq 0) { return $null }
    return ($lines[0] -split "`t")[0]
}

function Wait-ForBoot([int]$TimeoutSec = 300) {
    $adb = Get-Adb
    & $adb wait-for-device | Out-Null
    $sw = [Diagnostics.Stopwatch]::StartNew()
    while ($sw.Elapsed.TotalSeconds -lt $TimeoutSec) {
        $b = (& $adb shell getprop sys.boot_completed 2>$null | Out-String).Trim()
        if ($b -eq '1') { Start-Sleep -Seconds 3; return $true }
        Start-Sleep -Seconds 3
    }
    return $false
}

function Find-Apk([string]$kind) {
    # kind = app | test
    $dist = Join-Path $RepoRoot 'dist'
    $name = if ($kind -eq 'test') { 'GlassWidgets-debug-androidTest.apk' } else { 'GlassWidgets-debug.apk' }
    $p = Join-Path $dist $name
    if (Test-Path $p) { return $p }
    $built = if ($kind -eq 'test') { 'app\build\outputs\apk\androidTest\debug\app-debug-androidTest.apk' } else { 'app\build\outputs\apk\debug\app-debug.apk' }
    $p2 = Join-Path $RepoRoot $built
    if (Test-Path $p2) { return $p2 }
    return $null
}

function Build-Apks {
    Write-Step "Compilation des APK avec Gradle (premier lancement : plusieurs minutes)"
    if (-not $env:JAVA_HOME) {
        $jbr = @("$env:ProgramFiles\Android\Android Studio\jbr", "$env:LOCALAPPDATA\Programs\Android Studio\jbr") | Where-Object { Test-Path $_ } | Select-Object -First 1
        if ($jbr) { $env:JAVA_HOME = $jbr; Write-Ok "JAVA_HOME = $jbr (JDK d'Android Studio)" }
    }
    $sdk = Find-AndroidSdk
    $lp = Join-Path $RepoRoot 'local.properties'
    if (-not (Test-Path $lp)) { "sdk.dir=$($sdk -replace '\\','\\\\')" | Set-Content -Encoding ASCII $lp }
    Push-Location $RepoRoot
    try {
        & .\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest
        if ($LASTEXITCODE -ne 0) { throw "La compilation Gradle a échoué (code $LASTEXITCODE)." }
    } finally { Pop-Location }
}
