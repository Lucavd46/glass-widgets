# NOTES — Agent 2 : design Liquid Glass et interface (branche `agent/ui`)

## Fichiers
- `MainActivity.kt` (autorisé pour cet agent) : bord à bord, `GlassAppRoot`, liens profonds `WidgetIntents` lus dans `onCreate` (premier démarrage uniquement) et `onNewIntent`.
- `core/ui/components/GlassInputs.kt` : `GlassTextField`, `GlassSwitchRow`, `GlassDialog`, `GlassConfirmDialog`… (ajout au design system).
- `ui/UiServices.kt` : interface unique données/actions de l'UI + `AppUiServices` (branchée sur `AppContainer`, `WidgetUpdater`).
- `ui/shell/` : `GlassAppRoot` (NavHost, onboarding, thème effectif), `GlassBottomBar` (barre basse verre 5 onglets), `Routes` + `DeepLink`, `FeatureHost` (écran `FeatureRegistry.screens[type]` ou repli « Personnaliser ce widget »).
- `ui/home/` : recommandations réelles (`HomeLogic` : météo non configurée, permissions utiles, favoris…), widgets récents (instances posées), favoris.
- `ui/explore/` : catalogue, recherche, filtres catégories / favoris, galerie `StylePresets`, aperçu `LiveWidgetPreview` avec choix du format, « Ajouter à l'écran d'accueil » (`requestPin`, instructions One UI sinon), « Personnaliser » → `WidgetStudioScreen(StudioTarget.New)`, « Gérer » si `FeatureRegistry.screens` contient le type.
- `ui/create/` : compositions du Builder (liste, nouvelle → `WidgetBuilderScreen(null)`, modifier, poser `requestPin(CUSTOM, builderLayoutId)`, suppression avec confirmation).
- `ui/mywidgets/` : instances posées (aperçu, modifier → Studio `Instance`), configurations enregistrées (favori, renommer, dupliquer, supprimer avec confirmation, poser, modifier → Studio `Saved`), export/import des thèmes via SAF (`CreateDocument` / `OpenDocument`).
- `ui/settings/` : thème clair/sombre/auto, accent (pastilles + `HueColorPicker`), taille du texte, contraste élevé, réduire les animations, grandes zones tactiles ; `PermissionsScreen` (+ `PermissionCatalog` : localisation approx., calendrier, notifications, accès aux notifications, superposition, Bluetooth connect, écriture des paramètres système, optimisation batterie One UI — statut réel, demande système ou ouverture des réglages, « non utilisée » si non déclarée au manifeste) ; `WeatherSetupScreen` (recherche de ville Open-Meteo / position de l'appareil) ; Intégrations (liens JARVIS / Parcel / Transport via `FeatureRegistry`) ; Confidentialité ; À propos.
- `ui/onboarding/OnboardingScreen.kt` : 3 pages, « Passer » / « Suivant » / « Commencer ».
- `res/values/strings_ui.xml`.
- Tests : `app/src/test/java/com/glass/widgets/ui/**`.

Aucune entrée manifeste ajoutée, aucune ligne `FeatureWiring` nécessaire (l'UI consomme `FeatureRegistry`).

## Corrections faites lors de la reprise
- Le code principal compilait déjà (`:app:compileDebugKotlin` OK au premier essai).
- Tests : `assertTouchHeightIsAtLeast`/`assertTouchWidthIsAtLeast` n'existent pas dans la version de Compose UI Test → remplacés par `assertHeightIsAtLeast(56.dp)` / `assertWidthIsAtLeast(48.dp)` (plus strict : taille de mise en page, pas zone tactile élargie). Le bouton « Nouvelle composition » est maintenant vérifié à ≥ 56 dp (au lieu de 48).
- `exploreFavoriteAndPinFromCard` cherchait l'étoile par texte alors que c'est un `contentDescription` → `onNodeWithContentDescription` + vérification que la description passe à « Retirer … des favoris ».
- Les clics sur « Ajouter à l'écran d'accueil » tombaient sous la barre basse dans l'écran Robolectric par défaut (petit) : la classe de test tourne maintenant avec `qualifiers = "w412dp-h915dp-xxhdpi"` (taille Galaxy A56) et fait `performScrollTo()` avant le clic. Le test « pin non supporté » vérifie en plus qu'aucune demande d'épinglage n'est envoyée et que « Compris » ferme la fenêtre.
- Nouveau test UI : `createTabPinsAndDeletesCompositionOnlyAfterConfirmation` (poser → `requestPin(CUSTOM, builderLayoutId=7)`, « Annuler » ne supprime rien, « Supprimer » supprime réellement et l'état vide réapparaît).

## Tests réellement exécutés (17/12/2026, dans le conteneur)
- `./gradlew :app:compileDebugKotlin` → BUILD SUCCESSFUL.
- `./gradlew :app:testDebugUnitTest --tests 'com.glass.widgets.ui.*'` → BUILD SUCCESSFUL, 36 tests, 0 échec
  (ExploreLogicTest 8, SettingsViewModelTest 3, ExploreViewModelTest 4, MyWidgetsViewModelTest 5, GlassAppUiTest 9, DeepLinkTest 3, HomeLogicTest 4),
  puis `GlassAppUiTest` relancé seul après ajout du 10ᵉ test → 10/10 OK. Total : 37 tests UI passent.
- `./gradlew :app:assembleDebug` → BUILD SUCCESSFUL, `app/build/outputs/apk/debug/app-debug.apk` (≈ 68 Mo).
- `./gradlew --stop` exécuté.

## Limitations honnêtes
- **Aucun test sur appareil ou émulateur** : pas d'émulateur Android dans ce conteneur. Aucun test visuel, capture d'écran ni test ADB n'a été exécuté ; les tests UI sont des tests Compose sous Robolectric (sémantique et interactions, pas le rendu pixel). Le rendu verre/flou, les animations, TalkBack réel et le comportement du lanceur One UI (fenêtre d'épinglage) restent à vérifier sur un Galaxy A56 ou un émulateur.
- Les tests UI utilisent `PlaceholderWidgetPreview` au lieu de `LiveWidgetPreview` (RemoteViews non rendus par Robolectric) : l'aperçu réel n'est pas couvert par ces tests.
- `WidgetStudioScreen` (package `studio`) et `WidgetBuilderScreen` (package `feature/builder`) sont fournis par d'autres agents ; dans cette branche ce sont les versions du socle. La navigation vers eux est en place mais leur contenu dépend de l'intégration.
- `AppUiServices` (implémentation réelle DataStore/Room) n'a pas de test dédié dans cette branche ; seule l'implémentation factice est utilisée par les tests UI/ViewModel.
- Les écrans Intégrations/« Gérer » n'apparaissent que si les fonctionnalités enregistrent leurs écrans dans `FeatureRegistry.screens` (fait à l'intégration via `FeatureWiring`).
- Avertissements de compilation des tests (`ExperimentalCoroutinesApi` opt-in) non bloquants.
