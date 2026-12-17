# Brief commun des agents — GLASS Widgets

Application Android native (Kotlin, Compose, Glance 1.1.1, Room 2.7, WorkManager, DataStore, Retrofit + kotlinx.serialization,
Coil 2.7, minSdk 31, compileSdk/targetSdk 35). Cible : Samsung Galaxy A56 (One UI 7/8, Android 15+), sans root ni launcher.
Toute l'UI et les textes sont en **français**. Package racine : `com.glass.widgets`.

## Règles absolues
1. **Aucune donnée fictive** présentée comme réelle. Pas de données → état vide explicite avec action (« Ajouter… », « Configurer… »).
   Aucun bouton mort : chaque bouton fait réellement quelque chose ou n'existe pas.
2. Si une API externe exige une clé : implémenter l'intégration + l'écran de saisie de la clé (stockée via `SecretStore`), et un **mode manuel**.
3. Ne modifier **que vos fichiers** (liste dans votre mission). Interdit de modifier : `core/**`, `app/**` (sauf indication), `MainActivity.kt`,
   les fichiers Gradle, les fichiers d'autres agents. Si le socle a un bug ou qu'il vous manque quelque chose : contournez-le dans votre package et
   **notez-le** dans votre fichier `docs/notes/NOTES_<AGENT>.md`.
4. Manifeste : n'éditez que **vos sections** balisées `<!-- PERMISSIONS Wx -->…<!-- /PERMISSIONS Wx -->` et `<!-- COMPONENTS Wx -->…`.
   Les récepteurs de widgets sont déjà déclarés (ne pas les toucher). Ressources : préfixez vos fichiers (`res/values/strings_<agent>.xml`,
   `res/drawable/<agent>_*.xml`, `res/layout/<agent>_*.xml`, `res/xml/<agent>_*.xml`).
5. Dépendance Gradle manquante : ne l'ajoutez pas ; faites sans, ou notez le besoin.
6. Ne lancez pas de `git push`. À la fin : `git add` de vos fichiers puis `git commit` sur votre branche (déjà checkout dans votre dossier).

## Socle disponible (à lire avant de coder)
- `core/model/WidgetType.kt` : catalogue (id stables, formats supportés `WidgetSizeClass`).
- `core/style/WidgetStyle.kt` : style par instance (Widget Studio) + `StylePresets`.
- `core/data/WidgetConfigRepository.kt` : config **par instance** (`WidgetInstanceConfig` : style + `settings: Map<String,String>`).
  Paramètres propres à votre widget = clés dans `settings` (préfixez-les, ex. `clock.showForecast`). `updateSettings(id, type, map)`.
- `core/glance/GlassAppWidget.kt` : **classe de base de tous les widgets**. Implémentez `loadData(context, config): D` (données réelles,
  ne doit pas lever) et `@Composable Content(data, config, palette)`. Le fond verre (`GlassScaffold`) est appliqué automatiquement.
  `backgroundAction` ouvre par défaut l'écran de la fonctionnalité dans l'app. Utilisez `LocalSize.current` + `sizeClassFor(size, type.sizes)`
  pour adapter la mise en page aux formats (1×1, 2×1, 2×2, 4×1, 4×2, 4×4).
- `core/glance/GlassScaffold.kt` : `GlassPalette` (`palette.title()`, `body()`, `caption()`, `text(size, weight, color)`, `accent`, `onGlass`).
- `core/glance/GlassRenderer.kt` : rendu bitmap du verre. Pour anneaux/barres/pochettes arrondies dans un widget, dessinez un `Bitmap` avec
  `Canvas` (Glance n'a pas de dessin libre) — gardez les bitmaps ≤ ~600 px de côté (limite mémoire RemoteViews).
- `app/WidgetUpdater.kt` : `WidgetUpdater.updateType(context, WidgetType.X)` après chaque modification de données ; `requestPin(context, type)`.
- `app/AppContainer.kt` : `AppContainer.get(context)` → `widgetConfigs`, `preferences` (AppPreferences), `secrets` (SecretStore),
  `httpClient`, `weather` (WeatherRepository Open-Meteo, cache + hors ligne → `Loadable`).
- `core/weather/*` : `WeatherSnapshot` (temp, code WMO, `kind`, `isRainy`, `isCold`, prévisions horaires/jours), `WeatherCodes.emoji/description`.
- `core/util/` : `CalendarReader` (calendrier Android, permission READ_CALENDAR), `ImageLoading` (décodage échantillonné,
  `importToPrivateStorage` pour copier une photo choisie dans le stockage privé → survit au redémarrage), `TimeFormat` (fr), `Network`, `AppJson`.
- `core/contracts/Contracts.kt` : interfaces inter-fonctionnalités (`OutfitSuggestionSource`, `EventSource`, `TaskSource`, `CourseSource`,
  `TransportSource`, `ContactSource`, `SneakerSource`) et `FeatureRegistry` (implémentations par défaut vides). **Consommez** ces sources
  via `FeatureRegistry.x` ; **fournissez** vos implémentations dans un `object <Nom>Feature` de votre package (voir mission). Le branchement
  dans `app/FeatureWiring.kt` sera fait à l'intégration : écrivez les lignes exactes à ajouter dans vos notes.
- `core/ui/theme/GlassTheme.kt` + `core/ui/components/*` : design system Compose (GlassBackdrop, GlassCard, GlassButton, GlassIconButton,
  GlassSegmented, GlassChip, GlassSlider (avec −/+ accessibles), HueColorPicker, ProgressRing, SectionHeader, EmptyState). `Glass.tokens`.
- `app/LiveWidgetPreview.kt` : aperçu Compose du **vrai** rendu d'un widget (RemoteViews).

## Écrans de gestion
Chaque fonctionnalité fournit un écran Compose `@Composable fun <Nom>Screen(appWidgetId: Int?, onBack: () -> Unit)` exposé par
`<Nom>Feature.screen: FeatureScreen` (voir `FeatureScreen` dans Contracts). Utilisez `GlassBackdrop` + design system, une barre haute avec
bouton retour (GlassIconButton, contentDescription « Retour »), `statusBarsPadding()/navigationBarsPadding()`.
ViewModel : `androidx.lifecycle.ViewModel` + `StateFlow`, créé avec `viewModel(factory = viewModelFactory { initializer { … } })`
en récupérant les dépendances via `AppContainer.get(context)` / vos propres singletons.

## Données
Une **base Room propre à votre domaine** dans votre package (nom de fichier unique, ex. `dripr.db`), `exportSchema = false`, singleton.
Pas de `fallbackToDestructiveMigration` silencieux sur des données utilisateur importantes (version 1 pour l'instant).
Tâches de fond : WorkManager (`CoroutineWorker`) avec contraintes ; jamais de service permanent sauf nécessité documentée.
Notifications : canal dédié créé par votre code, permission POST_NOTIFICATIONS vérifiée (refus = fonctionnalité dégradée, pas de crash).
Alarmes de rappel : `AlarmManager.setAndAllowWhileIdle` (inexact, pas de permission SCHEDULE_EXACT_ALARM) + replanification au démarrage
(`BOOT_COMPLETED`) si nécessaire.

## Glance — rappels
Composables : Box, Row, Column, Text, Image, Button, CircleIconButton/SquareIconButton (1.1), CircularProgressIndicator, LinearProgressIndicator,
LazyColumn, Spacer, CheckBox, Switch, AndroidRemoteViews. Modificateurs : padding, size, width, height, fillMaxX, background, cornerRadius,
clickable, defaultWeight (dans Row/Column). Actions : `actionRunCallback<T : ActionCallback>(actionParametersOf(...))`,
`actionStartActivity(intent)`, `actionSendBroadcast`, `actionStartService`. Pour une horloge : `AndroidRemoteViews` avec un layout contenant
`TextClock` (se met à jour seul, zéro réveil). Les émojis sont acceptables comme icônes compactes. `contentDescription` sur les images utiles.
Les petits formats doivent rester lisibles (taille de texte ≥ 11 sp).

## Accessibilité (mobilité réduite)
Zones tactiles ≥ 56 dp dans l'app (`Glass.tokens.minTouch`), aucun geste complexe obligatoire, alternative bouton à tout glisser-déposer,
`contentDescription`/`stateDescription` pour TalkBack, actions réalisables en un minimum de gestes.

## Tests (obligatoires)
`app/src/test/java/com/glass/widgets/feature/<package>/…` : tests JVM purs pour la logique, Robolectric
(`@RunWith(RobolectricTestRunner::class) @Config(sdk = [34])`) pour Room (`Room.inMemoryDatabaseBuilder`) et les repositories,
tests de ViewModel avec `kotlinx-coroutines-test` (+ Turbine dispo), MockWebServer pour les API. Couvrez : permissions refusées,
hors ligne, plusieurs instances, entrées invalides.

## Vérification avant de terminer
```
./gradlew :app:compileDebugKotlin
./gradlew :app:testDebugUnitTest --tests 'com.glass.widgets.feature.<package>.*'
./gradlew --stop
```
Les deux doivent réussir. Mémoire limitée (plusieurs agents en parallèle) : pas plus d'un build à la fois de votre côté.

## Livrable de fin
`docs/notes/NOTES_<AGENT>.md` : fichiers créés, lignes à ajouter dans `FeatureWiring.wire()`, entrées manifeste ajoutées,
permissions et justification, intégrations externes, tests écrits + résultats réels, **limitations restantes honnêtes**.
Votre message final : résumé court de ce qui est fait et de ce qui ne l'est pas.
