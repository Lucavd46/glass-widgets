<#
.SYNOPSIS
  Démarre un émulateur Android Studio, installe GLASS Widgets et lance l'application.
.PARAMETER Avd
  Nom de l'AVD à utiliser. Par défaut : le premier AVD trouvé, ou création de « GlassWidgets_API35 ».
.PARAMETER Build
  Recompiler les APK avec Gradle au lieu d'utiliser ceux de dist\.
.PARAMETER Froid
  Démarrage à froid (sans instantané), utile après un plantage de l'émulateur.
.EXAMPLE
  powershell -ExecutionPolicy Bypass -File scripts\windows\lancer-emulateur.ps1
#>
param([string]$Avd, [switch]$Build, [switch]$Froid)
. (Join-Path $PSScriptRoot 'GlassCommon.ps1')

$sdk = Find-AndroidSdk
Write-Ok "SDK Android : $sdk"
$emu = Get-EmulatorExe
if (-not (Test-Path $emu)) { throw "Émulateur absent. Android Studio > SDK Manager > SDK Tools > cocher « Android Emulator »." }

$device = Get-OnlineDevice
if ($device) {
    Write-Ok "Appareil déjà connecté : $device (aucun nouvel émulateur démarré)"
} else {
    $avds = & $emu -list-avds 2>$null | Where-Object { $_ -and $_ -notmatch '^INFO' }
    if (-not $Avd) { $Avd = $avds | Select-Object -First 1 }
    if (-not $Avd) {
        Write-Step "Aucun AVD : création de GlassWidgets_API35 (image système Android 15, ~1,5 Go à télécharger)"
        $cmdline = Get-ChildItem (Join-Path $sdk 'cmdline-tools') -Directory -ErrorAction SilentlyContinue | Sort-Object Name -Descending | Select-Object -First 1
        if (-not $cmdline) { throw "Installez « Android SDK Command-line Tools » dans Android Studio (SDK Manager > SDK Tools)." }
        $sdkmanager = Join-Path $cmdline.FullName 'bin\sdkmanager.bat'
        $avdmanager = Join-Path $cmdline.FullName 'bin\avdmanager.bat'
        $image = 'system-images;android-35;google_apis;x86_64'
        "y`ny`ny`ny`ny`ny`ny`n" | & $sdkmanager --licenses | Out-Null
        & $sdkmanager $image 'emulator' 'platform-tools'
        'no' | & $avdmanager create avd -n 'GlassWidgets_API35' -k $image -d 'pixel_7' --force
        $Avd = 'GlassWidgets_API35'
    }
    Write-Step "Démarrage de l'émulateur « $Avd »"
    $emuArgs = @('-avd', $Avd, '-netdelay', 'none', '-netspeed', 'full')
    if ($Froid) { $emuArgs += '-no-snapshot-load' }
    Start-Process -FilePath $emu -ArgumentList $emuArgs | Out-Null
    if (-not (Wait-ForBoot 420)) { throw "L'émulateur n'a pas fini de démarrer en 7 minutes." }
    Write-Ok "Émulateur démarré"
}

if ($Build -or -not (Find-Apk 'app')) { Build-Apks }
$apk = Find-Apk 'app'
Write-Step "Installation de $apk"
$res = Invoke-Adb install -r -g $apk
if ($res -notmatch 'Success') { Write-Err $res; throw "Installation échouée." }
Write-Ok "Application installée"

Write-Step "Lancement de GLASS Widgets"
Invoke-Adb shell am start -n "$GlassPackage/com.glass.widgets.MainActivity" | Out-Null
Start-Sleep -Seconds 3
$procId = (Invoke-Adb shell pidof $GlassPackage).Trim()
if ($procId) { Write-Ok "Application en cours d'exécution (pid $procId)" } else { Write-Err "L'application ne tourne pas : voir « adb logcat -b crash »"; exit 1 }
Write-Host "`nPour poser un widget : appui long sur l'écran d'accueil de l'émulateur > Widgets > GLASS Widgets."
Write-Host "Pour les tests visuels automatisés : scripts\windows\tests-visuels.ps1"
