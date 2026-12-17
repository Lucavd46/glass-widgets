# Émulateur et tests visuels ADB sous Windows

## Prérequis

- Android Studio installé (avec son SDK, généralement `%LOCALAPPDATA%\Android\Sdk`).
- Virtualisation activée dans le BIOS. Windows Hypervisor Platform est recommandé.
- Les APK de `dist\` (`GlassWidgets-debug.apk` et `GlassWidgets-debug-androidTest.apk`). Vous pouvez aussi compiler avec l'option `-Build`.

Les scripts trouvent le SDK via `ANDROID_SDK_ROOT`, `ANDROID_HOME` ou l'emplacement par défaut d'Android Studio.

## 1. Lancer l'appli : `lancer-emulateur.bat`

1. Il réutilise un AVD existant. S'il n'y en a aucun, il crée `GlassWidgets_API35` (Pixel 7, Android 15, image `google_apis;x86_64`, téléchargée si besoin).
2. Il démarre l'émulateur et attend la fin du démarrage.
3. Il installe l'APK avec toutes les autorisations (`install -r -g`), lance l'appli et vérifie que le processus tourne.

Options PowerShell : `scripts\windows\lancer-emulateur.ps1 -Avd NomDeMonAvd -Build -Froid` (`-Froid` : démarrage sans instantané).

## 2. Tests visuels et automatisés : `tests-visuels.bat`

Le script exécute réellement chaque étape et note RÉUSSI, ÉCHEC ou NON EXÉCUTÉ, jamais un succès supposé.

1. Installation de l'appli et de l'APK de test, puis `appwidget grantbind` pour héberger les widgets sans dialogue.
2. Tests instrumentés :
   - `WidgetHostRenderingTest` : chaque widget dans chaque format, redimensionnement, instances multiples, thème clair/sombre ;
   - `AppNavigationDeviceTest` : les 5 onglets ;
   - `PersistenceDeviceTest`.
   Les captures produites sur l'appareil sont récupérées.
3. Captures ADB des 5 onglets en thème sombre puis clair (navigation par uiautomator).
4. Texte agrandi (`font_scale 1.3`), puis capture.
5. Hors ligne (Wi-Fi et données coupés), puis capture et rendu des widgets.
6. Autorisations révoquées (`pm revoke`), puis vérification de l'absence de plantage.
7. Persistance après arrêt forcé de l'appli.
8. Avec `-Redemarrage` : redémarrage de l'émulateur et vérification après démarrage.
9. Lecture du journal des plantages (`logcat -b crash`) : toute ligne de l'appli est un ÉCHEC, recopié dans `plantages.txt`.

Résultat : un dossier `test-results\visuels-<date>\` avec les captures, `rapport.md` et `index.html` (galerie et tableau des résultats).

Options : `scripts\windows\tests-visuels.ps1 -Redemarrage -Build`. Avec `-SansEmulateur`, le script utilise le téléphone branché en USB (débogage USB activé) au lieu de démarrer l'émulateur, ce qui permet de faire les mêmes tests sur le Galaxy A56.

## Statut

Ces scripts ont été vérifiés syntaxiquement avec PowerShell 7.4 (aucune erreur d'analyse). Ils **n'ont pas pu être exécutés** dans l'environnement de développement, qui n'a ni Windows ni émulateur. Les tests visuels ne seront considérés comme réussis qu'après une exécution réelle sur votre PC.
