# NOTES — Agent 5 : Widget Studio et Widget Builder

## Fichiers
**Studio** (`app/src/main/java/com/glass/widgets/studio/`)
- `WidgetStudioScreen.kt` — `StudioTarget` (Instance / Saved / New) et `WidgetStudioScreen(target, onBack)` (signatures figées) ; `StudioContent(vm, onBack, showLivePreview)` testable.
- `StudioViewModel.kt` — état, historique d'annulation (fusion des changements rapides d'un même réglage, 800 ms), réinitialiser, abandonner, enregistrer selon la cible, import d'image de fond + palette (pipette), `StudioEnvironment` (launcher/images, remplaçable en test).
- `StudioComponents.kt` — `StyleEditorSections` (tous les champs de `WidgetStyle`), `PresetRow` (Défaut/Sombre/Clair/Teinté…), pastilles, sections repliables accessibles.

**Builder** (`app/src/main/java/com/glass/widgets/feature/builder/`)
- `BuilderModel.kt` (modèle sérialisable + `BuilderCodec` tolérant + grilles), `BuilderEditor.kt` (opérations pures bornées à la grille + `BuilderGeometry` grille→dp),
  `BuilderViewModel.kt`, `BuilderContent.kt` / `BuilderEditorUi.kt` (éditeur : glisser ET boutons flèches/taille, ajout, propriétés, dupliquer, supprimer, calques, style global, aperçu, enregistrer, enregistrer + ajouter à l'écran d'accueil),
  `BuilderTemplates.kt` (5 modèles de départ), `BuilderRepository.kt` (table socle `builder_layouts`), `BuilderData.kt` (données réelles : météo, batterie, agenda/concerts, raccourcis, progression),
  `CustomWidget.kt` (`CustomWidget` + `CustomWidgetReceiver`, rendu absolu, compteurs +/−), `BuilderRefresh.kt` (WorkManager 30 min seulement si élément dynamique posé),
  `BuilderFeature.kt` (`object BuilderFeature { val screen }` : choix de la composition d'une instance / gestion des compositions), `WidgetBuilderScreen.kt` (signature figée).
- `app/src/main/java/com/glass/widgets/app/WidgetConfigureActivity.kt` — RESULT_OK immédiat (configuration facultative), Studio de l'instance, enregistrer met à jour l'instance et ferme.
- Ressources : `res/values/strings_studio.xml`, `res/layout/studio_builder_clock.xml`, `res/layout/studio_builder_clock_bold.xml` (TextClock). `res/xml/widget_custom.xml` inchangé (déjà correct : `configure` + `reconfigurable|configuration_optional`).

## Lignes à ajouter dans `FeatureWiring.wire()`
```kotlin
com.glass.widgets.core.contracts.FeatureRegistry.screens[com.glass.widgets.core.model.WidgetType.CUSTOM] = com.glass.widgets.feature.builder.BuilderFeature.screen
```
(soit, avec imports : `FeatureRegistry.screens[WidgetType.CUSTOM] = BuilderFeature.screen`). Rien d'autre à brancher.

## Manifeste
- Sections `PERMISSIONS S` / `COMPONENTS S` : **aucune entrée nécessaire** (laissées vides).
  - Photo Picker : pas de permission. Agenda : `READ_CALENDAR` déjà déclarée par le socle (demandée à l'exécution, refus = « Autoriser l'accès à l'agenda » dans le widget).
  - Liste des applis pour les raccourcis : `<queries>` MAIN/LAUNCHER déjà présent dans le socle.
  - `BuilderRefreshWorker` : WorkManager, pas de déclaration requise. `WidgetConfigureActivity` et `CustomWidgetReceiver` déjà déclarés.

## Tests (exécutés réellement, `--rerun`, 17/12/2026)
`./gradlew :app:compileDebugKotlin` → OK.
`./gradlew :app:testDebugUnitTest --tests 'com.glass.widgets.studio.*' --tests 'com.glass.widgets.feature.builder.*'` → **56 tests, 0 échec** :
- `feature/builder/BuilderModelTest` (21, JVM) : aller-retour JSON, champs/valeurs d'énumération inconnus, JSON invalide, ids dupliqués, déplacement/redimensionnement bornés pour chaque format, ajout en place libre, changement de format, dupliquer, calques, suppression, conversion grille → dp pour chaque format, détection de contenu dynamique, modèles valides, compteurs bornés.
- `feature/builder/BuilderViewModelTest` (11, Robolectric + Room en mémoire) : ajout, flèches/taille bornées, dupliquer/calques/supprimer/annuler, glisser = une étape d'annulation, modèle → enregistrer → recharger, mise à jour sans doublon, composition supprimée, changement de format, enregistrer + épingler (accepté/refusé), affectation/propagation du style aux seules instances concernées, progressions.
- `studio/StudioViewModelTest` (15, Robolectric + Room) : modifier/annuler/fusion, bornes, modèle conserve l'image de fond, réinitialiser annulable, thème, cible Instance (style seul, réglages conservés, `updateInstance` appelé), instance sans config (type via launcher), instance inconnue, **instances indépendantes**, cible New (nom par défaut, épinglage facultatif, pas de doublon), sans support d'épinglage, cible Saved, config supprimée, images importées supprimées si abandon, import en échec.
- `studio/StudioScreenTest` (6, Robolectric + Compose UI test, écran 411×891 dp) : −/+ modifie la valeur (et l'état TalkBack), sélection d'un modèle, segment Mode clair/sombre/auto, changement de thème de l'app (clair/sombre/auto) sans perte d'état, Enregistrer ferme l'écran, retour avec modifications → confirmation → quitter sans enregistrer.
- `studio/StudioScreenshotTest` (3, rendu natif Robolectric) : captures réelles écrites dans `app/build/outputs/studio-screenshots/` (`studio_dark.png`, `studio_light.png`, `studio_tinted_couleurs.png`), vérifiées non uniformes et inspectées visuellement (conformes à la référence « Customize » : modèles, teinte, intensité, pastilles, pipette, Mode).

## Limitations honnêtes
- Les captures Robolectric remplacent l'aperçu `LiveWidgetPreview` (RemoteViews) par un texte : le **rendu réel du widget** n'est pas couvert par ces captures ; il reste à vérifier sur émulateur/appareil (ADB) — non fait ici (pas d'émulateur dans cet environnement).
- `CustomWidget` (Glance) n'a pas de test de rendu automatisé ; sa géométrie (`BuilderGeometry`) et ses données (`BuilderProgress`, compteurs) sont testées.
- Sous 320 dp de large (écran Robolectric par défaut), un clic de test sur le 5ᵉ modèle de la rangée défilante n'était pas reçu ; les tests UI utilisent donc un écran 411×891 dp (proche du Galaxy A56). À recontrôler sur petit écran réel.
- Concerts dans l'élément Événement : via `FeatureRegistry` (source vide tant que l'intégration n'est pas faite → « Aucun concert à venir »).
- Pas de `assembleDebug` / APK lancé de mon côté (hors périmètre de cette mission) ; seulement `compileDebugKotlin` + tests.
