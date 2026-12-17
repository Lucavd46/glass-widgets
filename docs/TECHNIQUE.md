# Documentation technique

## Pile

| Élément | Version |
|---|---|
| Android Gradle Plugin | 8.10.1 (wrapper Gradle 8.14.3) |
| Kotlin / KSP | 2.1.21 / 2.1.21-2.0.1 |
| Compose BOM | 2025.05.01 (Material 3) |
| Glance | 1.1.1 |
| Room | 2.7.1 |
| WorkManager | 2.10.1 |
| DataStore | 1.1.7 |
| Retrofit + kotlinx.serialization | 2.11 |
| Coil | 2.7 |
| Robolectric (tests) | 4.14.1 |

minSdk 31, compileSdk/targetSdk 35. La variante debug a le suffixe `.debug`.

## Organisation du code (`app/src/main/java/com/glass/widgets/`)

- `app/` : `GlassApp` (Application, `Configuration.Provider` pour WorkManager), `AppContainer` (injection manuelle des dépendances), `FeatureWiring` (branche chaque fonctionnalité sur les contrats), `WidgetRegistry`, `WidgetUpdater`, `PinCallbackReceiver`, `LiveWidgetPreview` (aperçu RemoteViews réel dans l'appli), `WidgetConfigureActivity`.
- `core/model` : `WidgetType` (catalogue : id, catégories, formats).
- `core/style` : `WidgetStyle` (tous les réglages visuels, `normalized()` borne les valeurs) et `StylePresets`.
- `core/data` : base Room `glass_core.db` (configurations d'instances, configurations enregistrées, favoris, compositions du Builder) et `WidgetConfigRepository` (création à la demande, duplication, export/import de thèmes au format `glass-widgets-theme`). `AppPreferences` utilise DataStore.
- `core/glance` : `GlassRenderer`, `GlassScaffold`, `GlassAppWidget`, `GlassRefresh`, `WidgetSizes`.
- `core/weather` : Open-Meteo (sans clé), cache Room, `WeatherWorker` horaire, mode hors ligne (données marquées « anciennes », jamais inventées).
- `core/security/SecretStore` : clés API chiffrées AES-GCM avec une clé Android Keystore.
- `core/contracts` : interfaces inter-fonctionnalités (voir plus bas).
- `core/ui` : thème Liquid Glass Compose (`GlassTheme`, composants verre, curseurs, champs).
- `feature/<nom>` : une fonctionnalité par widget, chacune avec sa base Room (`dripr.db`, `parcel.db`, `transport.db`, `jarvis.db`, `w3_drops.db`, `w3_concerts.db`…), son dépôt, son écran Compose, son widget Glance et son `*Feature` (point d'entrée).
- `studio/` : Widget Studio. `feature/builder/` : Widget Builder et widget Personnalisé.
- `ui/` : coquille de navigation, les 5 onglets, onboarding, autorisations.

## Rendu « Liquid Glass » des widgets

Glance ne propose ni flou ni dégradé complexe. `GlassRenderer` pré-dessine donc un bitmap de fond pour chaque instance et chaque taille : dégradé, voile givré, halo, reflet, bordure lumineuse et ombre. Le côté le plus long est limité à 720 px pour respecter la limite mémoire des RemoteViews. `GlassScaffold` pose ce fond et calcule des marges proportionnelles au format, pour que les 1×1 et 4×1 ne coupent pas le texte. `GlassPalette.readableAccent()` garantit le contraste des boutons d'accent en mode Clair.

## Rafraîchissement fiable (Glance 1.1)

Dans Glance 1.1, `GlanceAppWidget.update()` sur une session déjà ouverte ne rappelle pas `provideGlance` : les données n'étaient chargées qu'une seule fois. `GlassAppWidget` résout ce problème ainsi :

1. Il lit une clé de version d'état Glance (`GlassRefresh.VERSION`) avec `currentState`.
2. Il observe la configuration Room de l'instance (`collectAsState`).
3. Il recharge les données avec `produceState` chaque fois que l'une des deux change.

`GlassRefresh.refresh(context, type)` incrémente la version de toutes les instances d'un type. Tous les widgets, workers et récepteurs passent par lui.

## Contrats entre fonctionnalités (`core/contracts/Contracts.kt`)

`FeatureRegistry` expose `outfits` (DRIPR), `sneakers`, `concerts`, `drops`, `tasks` (Focus), `courses` (Campus), `transport` et `contacts`, plus `screens[WidgetType]`. Chaque valeur a un repli vide. Un widget qui consomme une source (JARVIS, Night Mode, Builder) ne dépend donc jamais du code d'une autre fonctionnalité. `FeatureWiring.wire()` branche les vraies implémentations au démarrage.

## Connexion future à l'appli DRIPR

`feature/dripr/DriprExchange.kt` définit le port `DriprSyncPort` et le format JSON `dripr-wardrobe v1` (pièces, ports, tenues favorites). Aujourd'hui, `FileDriprSyncPort` échange un fichier via le sélecteur de documents Android.

Pour connecter la vraie appli DRIPR, il suffit d'implémenter `DriprSyncPort` sur l'un de ces canaux :
- un ContentProvider exporté par DRIPR ;
- une API HTTP avec la clé dans `SecretStore` ;
- un Intent de partage.

Il faut ensuite le brancher dans `DriprFeature`, sans toucher aux widgets, puisque ceux-ci lisent `FeatureRegistry.outfits`.

## Travaux de fond

| Worker / alarme | Fréquence | Condition |
|---|---|---|
| `WeatherWorker` | 1 h | réseau |
| `ParcelCheckWorker` | 3 h | seulement s'il reste des colis suivis par API |
| `W4WidgetRefreshWorker` (Transport, Campus, JARVIS) | 15 min | seulement si un de ces widgets est posé |
| Day Progress, Battery Hub, Builder | 30 min | seulement si une instance existe |
| Memories | ≥ 15 min | intervalle le plus court des instances |
| Minuteurs, rappels, briefing | alarmes inexactes `setAndAllowWhileIdle` | replanifiés au démarrage |

## Tests

- `app/src/test` : tests unitaires JVM et Robolectric (ViewModel, dépôts avec Room en mémoire, MockWebServer, Compose UI, rendus natifs).
- `app/src/test/.../visual/` : rendu réel des RemoteViews de chaque widget, dans chaque format et chaque thème, vers `app/build/outputs/widget-snapshots/`, et captures des 5 onglets vers `app/build/outputs/app-screenshots/`.
- `app/src/androidTest/.../device/` : tests instrumentés pour émulateur ou appareil (hébergement réel via `AppWidgetHost`, redimensionnement, instances multiples, thème, navigation, persistance après redémarrage).

Le dépôt Maven Central limitant les gros JAR Robolectric, `settings.gradle.kts` déclare aussi le miroir Google `maven-central.storage-download.googleapis.com`.
