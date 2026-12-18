<#
.SYNOPSIS
  Tests visuels et automatisés de GLASS Widgets via ADB, sur l'émulateur Android Studio (ou un téléphone branché).
.DESCRIPTION
  1. Installe l'application et l'APK de tests instrumentés.
  2. Héberge réellement chaque widget dans chaque format (AppWidgetHost) et capture le rendu système.
  3. Parcourt les 5 onglets (tests instrumentés Compose) avec captures.
  4. Captures ADB : thème clair/sombre, grande police, hors connexion, permissions refusées.
  5. Persistance après arrêt forcé (et après redémarrage avec -Redemarrage).
  6. Écrit un rapport (rapport.md + index.html) avec le statut RÉEL de chaque étape.
  Une étape n'est marquée « RÉUSSI » que si elle a réellement été exécutée sans erreur.
.PARAMETER Redemarrage
  Ajoute le test après redémarrage complet de l'appareil (adb reboot, ~2 min).
.PARAMETER SansEmulateur
  Ne pas démarrer d'émulateur : utiliser l'appareil déjà connecté.
.EXAMPLE
  powershell -ExecutionPolicy Bypass -File scripts\windows\tests-visuels.ps1 -Redemarrage
#>
param([switch]$Redemarrage, [switch]$SansEmulateur, [switch]$Build)
. (Join-Path $PSScriptRoot 'GlassCommon.ps1')
$ErrorActionPreference = 'Continue'

$stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
$Out = Join-Path $RepoRoot "test-results\visuels-$stamp"
New-Item -ItemType Directory -Force -Path $Out, "$Out\adb", "$Out\instrumentes" | Out-Null
$Results = New-Object System.Collections.Generic.List[object]
function Add-Result($etape, $statut, $detail) {
    $Results.Add([pscustomobject]@{ Etape = $etape; Statut = $statut; Detail = $detail })
    switch ($statut) { 'RÉUSSI' { Write-Ok "$etape : $detail" } 'ÉCHEC' { Write-Err "$etape : $detail" } default { Write-Warn2 "$etape : $detail" } }
}

function Screenshot($name) {
    $adb = Get-Adb
    $remote = "/sdcard/glass_$name.png"
    & $adb shell screencap -p $remote | Out-Null
    & $adb pull $remote (Join-Path $Out "adb\$name.png") 2>&1 | Out-Null
    & $adb shell rm $remote | Out-Null
    return (Test-Path (Join-Path $Out "adb\$name.png"))
}

# Trouve un élément à l'écran par texte ou description (TalkBack) et le touche.
function Tap-Label([string]$label) {
    $adb = Get-Adb
    & $adb shell uiautomator dump /sdcard/glass_ui.xml 2>&1 | Out-Null
    $local = Join-Path $env:TEMP 'glass_ui.xml'
    & $adb pull /sdcard/glass_ui.xml $local 2>&1 | Out-Null
    if (-not (Test-Path $local)) { return $false }
    [xml]$doc = Get-Content -Raw -Encoding UTF8 $local
    $node = $doc.SelectNodes('//node') | Where-Object { $_.text -eq $label -or $_.'content-desc' -eq $label } | Select-Object -First 1
    if (-not $node) { return $false }
    if ($node.bounds -match '\[(\d+),(\d+)\]\[(\d+),(\d+)\]') {
        $x = [int](([int]$matches[1] + [int]$matches[3]) / 2); $y = [int](([int]$matches[2] + [int]$matches[4]) / 2)
        & $adb shell input tap $x $y | Out-Null
        Start-Sleep -Milliseconds 1200
        return $true
    }
    return $false
}

function App-Running { return [bool]((Invoke-Adb shell pidof $GlassPackage).Trim()) }
function Crashes { return (Invoke-Adb logcat -b crash -d) -split "`r?`n" | Where-Object { $_ -match [regex]::Escape($GlassPackage) } }
function Launch-App {
    Invoke-Adb shell am force-stop $GlassPackage | Out-Null
    Invoke-Adb shell am start -W -n "$GlassPackage/com.glass.widgets.MainActivity" | Out-Null
    Start-Sleep -Seconds 3
    Tap-Label 'Passer' | Out-Null   # présentation du premier lancement
}

function Run-Instrumentation([string]$class, [string]$label) {
    $adb = Get-Adb
    # Attention : PowerShell ne distingue pas la casse, une variable locale « $out » masquerait le dossier $Out.
    $instrOutput = & $adb shell am instrument -w -r -e class $class "$GlassTestPackage/androidx.test.runner.AndroidJUnitRunner" 2>&1 | Out-String
    $safe = ($label -replace '[^\w\-]', '_')
    $instrOutput | Set-Content -Encoding UTF8 (Join-Path $Out "instrumentes\$safe.txt")
    if ($instrOutput -match 'OK \((\d+) tests?\)') { Add-Result $label 'RÉUSSI' "$($matches[1]) test(s) instrumenté(s)"; return $true }
    $fail = ([regex]::Matches($instrOutput, 'INSTRUMENTATION_STATUS: stack=([^\r\n]+)') | Select-Object -First 1 | ForEach-Object { $_.Groups[1].Value })
    Add-Result $label 'ÉCHEC' ("voir instrumentes\$safe.txt " + $fail)
    return $false
}

# ---------- 0. Appareil ----------
Write-Step "Appareil"
if (-not (Get-OnlineDevice)) {
    if ($SansEmulateur) { throw "Aucun appareil connecté (adb devices)." }
    $launcher = Join-Path $PSScriptRoot 'lancer-emulateur.ps1'
    if ($Build) { & $launcher -Build } else { & $launcher }
}
$dev = Get-OnlineDevice
if (-not $dev) { throw "Aucun appareil disponible." }
$model = (Invoke-Adb shell getprop ro.product.model).Trim(); $api = (Invoke-Adb shell getprop ro.build.version.sdk).Trim()
Add-Result 'Appareil' 'RÉUSSI' "$dev — $model, API $api"
Invoke-Adb logcat -b crash -c | Out-Null

# ---------- 1. Installation ----------
Write-Step "Installation"
if ($Build -or -not (Find-Apk 'test')) { Build-Apks }
$r1 = Invoke-Adb install -r -g (Find-Apk 'app'); $r2 = Invoke-Adb install -r (Find-Apk 'test')
if ($r1 -match 'Success' -and $r2 -match 'Success') { Add-Result 'Installation' 'RÉUSSI' 'application + APK de tests' } else { Add-Result 'Installation' 'ÉCHEC' "$r1 $r2"; throw "Installation impossible" }
Invoke-Adb shell appwidget grantbind --package $GlassPackage --user 0 | Out-Null

# ---------- 2. Tests instrumentés ----------
Write-Step "Tests instrumentés (rendu réel des widgets, navigation)"
Invoke-Adb shell rm -rf "/sdcard/Android/data/$GlassPackage/files/visual-tests" | Out-Null
Run-Instrumentation 'com.glass.widgets.device.WidgetHostRenderingTest' 'Widgets : tous formats, redimensionnement, instances multiples, thème' | Out-Null
Run-Instrumentation 'com.glass.widgets.device.AppNavigationDeviceTest' 'Application : navigation dans les 5 onglets' | Out-Null
& (Get-Adb) pull "/sdcard/Android/data/$GlassPackage/files/visual-tests" (Join-Path $Out 'instrumentes') 2>&1 | Out-Null
$n = (Get-ChildItem -Recurse -Filter *.png (Join-Path $Out 'instrumentes') -ErrorAction SilentlyContinue).Count
if ($n -gt 0) { Add-Result 'Captures des tests instrumentés' 'RÉUSSI' "$n image(s) récupérée(s)" } else { Add-Result 'Captures des tests instrumentés' 'ÉCHEC' 'aucune image récupérée' }

# ---------- 3. Captures ADB : thèmes et grande police ----------
Write-Step "Captures ADB : thème sombre / clair, grande police"
$tabs = @('Accueil', 'Explorer', 'Créer', 'Mes widgets', 'Paramètres')
foreach ($mode in @('yes', 'no')) {
    $nom = if ($mode -eq 'yes') { 'sombre' } else { 'clair' }
    Invoke-Adb shell cmd uimode night $mode | Out-Null; Start-Sleep -Seconds 2
    Launch-App
    $ok = 0
    foreach ($t in $tabs) { if (Tap-Label $t) { if (Screenshot "theme_${nom}_$($t -replace '\s','_')") { $ok++ } } }
    if ($ok -eq $tabs.Count -and (App-Running)) { Add-Result "Thème $nom" 'RÉUSSI' "$ok onglets capturés" } else { Add-Result "Thème $nom" 'ÉCHEC' "$ok/$($tabs.Count) onglets capturés" }
}
Invoke-Adb shell cmd uimode night auto | Out-Null
Invoke-Adb shell settings put system font_scale 1.3 | Out-Null; Start-Sleep -Seconds 2
Launch-App; $s1 = Screenshot 'police_130_accueil'; Tap-Label 'Paramètres' | Out-Null; $s2 = Screenshot 'police_130_parametres'
Invoke-Adb shell settings put system font_scale 1.0 | Out-Null
if ($s1 -and $s2 -and (App-Running)) { Add-Result 'Grande police (130 %)' 'RÉUSSI' 'captures accueil + paramètres' } else { Add-Result 'Grande police (130 %)' 'ÉCHEC' 'capture ou application arrêtée' }

# ---------- 4. Hors connexion ----------
Write-Step "Hors connexion"
Invoke-Adb shell svc wifi disable | Out-Null; Invoke-Adb shell svc data disable | Out-Null; Start-Sleep -Seconds 3
Launch-App; Screenshot 'hors_ligne_accueil' | Out-Null
Tap-Label 'Explorer' | Out-Null; Screenshot 'hors_ligne_explorer' | Out-Null
Run-Instrumentation 'com.glass.widgets.device.WidgetHostRenderingTest#everyWidgetRendersInEverySupportedSize' 'Widgets hors connexion' | Out-Null
$alive = App-Running
Invoke-Adb shell svc wifi enable | Out-Null; Invoke-Adb shell svc data enable | Out-Null
if ($alive) { Add-Result 'Application hors connexion' 'RÉUSSI' 'pas de plantage, captures adb\hors_ligne_*' } else { Add-Result 'Application hors connexion' 'ÉCHEC' "l'application s'est arrêtée" }

# ---------- 5. Permissions refusées ----------
Write-Step "Permissions refusées"
foreach ($p in @('android.permission.ACCESS_COARSE_LOCATION', 'android.permission.READ_CALENDAR', 'android.permission.POST_NOTIFICATIONS', 'android.permission.BLUETOOTH_CONNECT')) {
    Invoke-Adb shell pm revoke $GlassPackage $p | Out-Null
}
Launch-App; Tap-Label 'Paramètres' | Out-Null
$found = $false
for ($i = 0; $i -lt 5 -and -not $found; $i++) {
    $found = Tap-Label 'Autorisations'
    if (-not $found) { $found = Tap-Label 'Permissions' }
    if (-not $found) { Invoke-Adb shell input swipe 540 1700 540 700 400 | Out-Null; Start-Sleep -Milliseconds 700 }
}
Screenshot 'permissions_refusees' | Out-Null
Run-Instrumentation 'com.glass.widgets.device.WidgetHostRenderingTest#everyWidgetRendersInEverySupportedSize' 'Widgets avec permissions refusées' | Out-Null
if (App-Running) { Add-Result 'Application avec permissions refusées' 'RÉUSSI' 'pas de plantage, capture adb\permissions_refusees.png' } else { Add-Result 'Application avec permissions refusées' 'ÉCHEC' "l'application s'est arrêtée" }

# ---------- 6. Persistance ----------
Write-Step "Persistance après arrêt forcé"
if (Run-Instrumentation 'com.glass.widgets.device.PersistenceDeviceTest#prepare' 'Persistance : préparation') {
    Invoke-Adb shell am force-stop $GlassPackage | Out-Null
    Run-Instrumentation 'com.glass.widgets.device.PersistenceDeviceTest#verifyAfterRestart' 'Persistance après arrêt forcé' | Out-Null
}
if ($Redemarrage) {
    Write-Step "Redémarrage complet de l'appareil"
    Run-Instrumentation 'com.glass.widgets.device.PersistenceDeviceTest#prepare' 'Redémarrage : préparation' | Out-Null
    Invoke-Adb reboot | Out-Null
    Start-Sleep -Seconds 10
    if (Wait-ForBoot 420) {
        Invoke-Adb shell appwidget grantbind --package $GlassPackage --user 0 | Out-Null
        Run-Instrumentation 'com.glass.widgets.device.PersistenceDeviceTest#verifyAfterRestart' 'Persistance après redémarrage du téléphone' | Out-Null
        Run-Instrumentation 'com.glass.widgets.device.WidgetHostRenderingTest#everyWidgetRendersInEverySupportedSize' 'Widgets après redémarrage' | Out-Null
    } else { Add-Result 'Redémarrage' 'ÉCHEC' "l'appareil n'a pas redémarré à temps" }
} else {
    Add-Result 'Redémarrage du téléphone' 'NON EXÉCUTÉ' 'relancer avec -Redemarrage'
}

# ---------- 7. Plantages ----------
$crash = Crashes
if ($crash) { $crash | Set-Content -Encoding UTF8 (Join-Path $Out 'plantages.txt'); Add-Result 'Journal des plantages' 'ÉCHEC' "$($crash.Count) ligne(s), voir plantages.txt" }
else { Add-Result 'Journal des plantages' 'RÉUSSI' 'aucun plantage de GLASS Widgets' }

# ---------- Rapport ----------
$ok = ($Results | Where-Object Statut -eq 'RÉUSSI').Count; $ko = ($Results | Where-Object Statut -eq 'ÉCHEC').Count
$md = @("# Rapport de tests visuels GLASS Widgets", "", "Date : $(Get-Date -Format 'dd/MM/yyyy HH:mm') — Appareil : $model (API $api)", "",
        "Réussis : $ok — Échecs : $ko — Non exécutés : $(($Results | Where-Object Statut -eq 'NON EXÉCUTÉ').Count)", "",
        "| Étape | Statut | Détail |", "|---|---|---|")
$Results | ForEach-Object { $md += "| $($_.Etape) | $($_.Statut) | $($_.Detail) |" }
$md | Set-Content -Encoding UTF8 (Join-Path $Out 'rapport.md')
$imgs = Get-ChildItem -Recurse -Filter *.png $Out | ForEach-Object { $rel = $_.FullName.Substring($Out.Length + 1) -replace '\\', '/'; "<figure><img src='$rel' loading='lazy'><figcaption>$rel</figcaption></figure>" }
$rows = $Results | ForEach-Object { $c = if ($_.Statut -eq 'RÉUSSI') { '#2e7d32' } elseif ($_.Statut -eq 'ÉCHEC') { '#c62828' } else { '#9e6a00' }; "<tr><td>$($_.Etape)</td><td style='color:$c;font-weight:bold'>$($_.Statut)</td><td>$($_.Detail)</td></tr>" }
@"
<!DOCTYPE html><html lang='fr'><meta charset='utf-8'><title>Tests visuels GLASS Widgets</title>
<style>body{font-family:Segoe UI,sans-serif;background:#0b0b12;color:#eee;margin:24px}table{border-collapse:collapse}td,th{border:1px solid #444;padding:6px 10px}
figure{display:inline-block;margin:8px;vertical-align:top;background:#1b1b26;padding:8px;border-radius:12px}img{max-width:360px;max-height:560px;display:block}figcaption{font-size:12px;color:#aaa}</style>
<h1>Tests visuels GLASS Widgets</h1><p>$model — API $api — $(Get-Date -Format 'dd/MM/yyyy HH:mm')</p>
<table><tr><th>Étape</th><th>Statut</th><th>Détail</th></tr>$($rows -join '')</table><h2>Captures</h2>$($imgs -join '')</html>
"@ | Set-Content -Encoding UTF8 (Join-Path $Out 'index.html')
Write-Host "`nRapport : $Out\rapport.md  |  Galerie : $Out\index.html" -ForegroundColor Cyan
Start-Process (Join-Path $Out 'index.html')
if ($ko -gt 0) { exit 1 } else { exit 0 }
