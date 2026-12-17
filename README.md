# GLASS Widgets

Application Android native de widgets d'écran d'accueil au style « Liquid Glass », pensée pour le Samsung Galaxy A56 (One UI, sans root, sans changer de launcher).

- Kotlin, Jetpack Compose, Material 3, Jetpack Glance (widgets), architecture MVVM, Room, DataStore, WorkManager, Retrofit, Coroutines/StateFlow, Gradle KTS.
- Android 12 minimum (minSdk 31), cible Android 15 (targetSdk 35).

## Contenu

- **18 widgets** : Smart Clock, Music Glass, Memories, Battery Hub, DRIPR Daily, Concert Radar, Parcel Tracker, JARVIS, Smart Campus, Quick Control, Dynamic Activity, Sneaker Rotation, Social Hub, Night Mode, Smart Transport, Focus, Drop Radar et Day Progress. Il faut y ajouter le widget « Personnalisé » du Builder.
- **Widget Studio** : style propre à chaque instance (verre, flou simulé, teinte, bordure, ombre, coins, typographie, image de fond). L'aperçu est en direct, avec annulation et modèles Défaut / Sombre / Clair / Teinté / Néon / Sunset / Mono.
- **Widget Builder** : création sans code (éléments à glisser et redimensionner, ou boutons flèches pour l'accessibilité), en 1×1, 2×1, 2×2, 4×1, 4×2 ou 4×4. Le résultat devient un vrai widget.
- **5 onglets** : Accueil, Explorer (recherche, filtres, favoris, aperçus, galerie de modèles, ajout à l'écran d'accueil), Créer, Mes widgets (instances posées, configurations enregistrées, dupliquer, export/import de thèmes) et Paramètres (thème, accent, taille du texte, contraste élevé, animations réduites, grandes zones tactiles, autorisations).

## Compiler

Prérequis : Android Studio (Ladybug ou plus récent) ou un JDK 17+ avec le SDK Android 35.

```bash
./gradlew :app:assembleDebug          # APK debug
./gradlew :app:testDebugUnitTest      # tests unitaires + Robolectric (400 tests)
./gradlew :app:assembleRelease        # APK release (signée si keystore.properties existe)
```

Pour signer la version release, copiez `keystore.properties.example` vers `keystore.properties` et renseignez votre clé. Ce fichier est ignoré par git.

## Lancer sur l'émulateur Windows et tester visuellement

Double-cliquez sur `lancer-emulateur.bat` (démarre ou crée l'AVD, installe et lance l'appli), puis sur `tests-visuels.bat` (tests ADB, captures, rapport HTML). Le détail est dans [docs/TESTS_VISUELS_WINDOWS.md](docs/TESTS_VISUELS_WINDOWS.md).

## Documentation

| Document | Contenu |
|---|---|
| [docs/INSTALLATION_SAMSUNG.md](docs/INSTALLATION_SAMSUNG.md) | Installer l'APK et les widgets sur le Galaxy A56 |
| [docs/TECHNIQUE.md](docs/TECHNIQUE.md) | Architecture, contrats, rafraîchissement Glance, connexion DRIPR |
| [docs/PERMISSIONS_INTEGRATIONS.md](docs/PERMISSIONS_INTEGRATIONS.md) | Autorisations et services externes |
| [docs/RAPPORT_TESTS.md](docs/RAPPORT_TESTS.md) | Tests réellement exécutés et tests préparés |
| [docs/LIMITATIONS.md](docs/LIMITATIONS.md) | Limites connues |
| [docs/TESTS_VISUELS_WINDOWS.md](docs/TESTS_VISUELS_WINDOWS.md) | Scripts émulateur et ADB |
| [PROGRESS.md](PROGRESS.md) | Avancement |
