# Rapport de tests

Le 17/12/2026, dans le conteneur Linux de développement (sans KVM, donc sans émulateur).

## Exécuté réellement

| Commande | Résultat |
|---|---|
| `./gradlew :app:testDebugUnitTest` | **BUILD SUCCESSFUL : 400 tests, 0 échec, 0 ignoré**, 55 classes |
| `./gradlew :app:assembleDebug` | OK, `app-debug.apk` (environ 75 Mo, non minifiée) |
| `./gradlew :app:assembleDebugAndroidTest` | OK, APK des tests instrumentés |
| `./gradlew :app:assembleRelease` | OK, `app-release-unsigned.apk` (environ 6 Mo, R8 + réduction des ressources), **non signée** |
| Analyse syntaxique des 3 scripts PowerShell (pwsh 7.4.6) | 0 erreur |

### Répartition des 400 tests

| Zone | Tests | Zone | Tests |
|---|---|---|---|
| Socle (`core`) | 11 | Interface (`ui`) | 37 |
| Studio | 24 | Builder | 32 |
| Smart Clock | 14 | Music Glass | 11 |
| Battery Hub | 12 | Dynamic Activity | 17 |
| Quick Control | 17 | Memories | 19 |
| Day Progress | 11 | Focus | 23 |
| Social Hub | 20 | DRIPR Daily | 27 |
| Sneaker Rotation | 8 | Drop Radar | 18 |
| Concert Radar | 7 | Night Mode | 7 |
| JARVIS | 32 | Smart Campus | 18 |
| Parcel Tracker | 14 | Smart Transport | 17 |
| Rendus visuels | 4 | | |

### Types de tests couverts

- **Unitaires** : logique pure (moteur de tenues, rotation des sneakers, Pomodoro, progression du jour, parseurs ICS/GTFS/GTFS-RT, commandes JARVIS, détection des transporteurs, modèle du Builder).
- **ViewModel** : Studio, Builder, Explorer, Mes widgets, Paramètres.
- **Dépôts / intégration** : Room en mémoire et MockWebServer (météo, La Poste, ICS, GTFS, IA).
- **Compose UI** (Robolectric) : navigation des 5 onglets, Studio, Explorer, Créer, tailles tactiles minimales.
- **Configurations de widgets et instances multiples** : réglages distincts par instance pour chaque fonctionnalité, duplication, export/import.
- **Autorisations refusées** : agenda, notifications, Bluetooth, appel, accès aux notifications.
- **Hors ligne** : cache météo marqué comme ancien, ICS et La Poste sans réseau, sans données inventées.
- **Après redémarrage (simulé)** : persistance Room du minuteur Focus, des rappels et des alarmes replanifiées.
- **Changement de thème** : Studio et application en clair, sombre et auto.

### Rendus visuels (Robolectric, moteur graphique natif)

- `WidgetRenderSnapshotTest` : **132 images**, soit chaque widget dans chacun de ses formats, en thème sombre et clair, à partir des vraies RemoteViews. Ces rendus ont été inspectés et ont permis de corriger plusieurs défauts : texte coupé en 1×1 et 4×1, boutons blancs sur fond clair, horloge « 12:0 », débordement de Dynamic Activity, barre de navigation translucide, libellés d'onglets tronqués.
- `AppScreensSnapshotTest` : **10 captures**, soit les 5 onglets en sombre et en clair.
- `StudioScreenshotTest` : 3 captures du Studio.

Ces images sont dans `captures-robolectric/` (planche contact incluse). Elles sont proches du rendu réel sans le remplacer : la batterie y apparaît « illisible » et les dates sont en anglais, deux artefacts de Robolectric.

## Préparé, NON exécuté

| Élément | Raison | Comment l'exécuter |
|---|---|---|
| Tests instrumentés (`WidgetHostRenderingTest`, `AppNavigationDeviceTest`, `PersistenceDeviceTest`) | Pas d'émulateur ici (pas de KVM) | `tests-visuels.bat` |
| Captures ADB, texte agrandi, hors ligne, autorisations révoquées, persistance, redémarrage | Idem | `tests-visuels.bat [-Redemarrage]` |
| Test sur le Galaxy A56 / One UI | Pas d'appareil | `tests-visuels.ps1 -SansEmulateur` avec le téléphone branché |
| Appels réels La Poste, IA, GTFS Stan | Pas de clés ni d'URL | Saisir les clés dans l'appli |

**Les tests visuels sur émulateur et appareil ne sont pas réussis tant qu'ils n'ont pas été exécutés.** Le script produit son propre rapport (`test-results\visuels-<date>\rapport.md`) avec le statut réel de chaque étape.
