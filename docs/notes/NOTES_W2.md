# NOTES W2 — widgets du quotidien (Memories, Day Progress, Focus, Social Hub)

Branche `agent/w2`. Compilation (`:app:compileDebugKotlin`), `:app:assembleDebug` et tests unitaires : **OK** (voir plus bas).

## Fichiers

### Code (`app/src/main/java/com/glass/widgets/feature/…`)
- `memories/` : `MemoriesData.kt` (Room `w2_memories.db` : albums + photos, `PhotoFiles`, `MemoriesRepository`),
  `MemoriesLogic.kt` (réglages d'instance, rotation, recadrage `CropMath`), `MemoriesRender.kt` (bitmaps ≤ 600 px),
  `MemoriesWidget.kt` (widget, `MemoriesNavAction` précédent/suivant, `MemoriesRotationWorker` + `MemoriesScheduler`, `MemoriesWidgetReceiver`),
  `MemoriesScreen.kt` (`MemoriesFeature`, Photo Picker, albums, album/format/intervalle par instance, recadrage par boutons, suppression confirmée).
- `dayprogress/` : `ProgressCalc.kt` (calculs purs jour/semaine/mois/année + réglages), `DayProgressWidget.kt` (anneaux Bitmap ou barres,
  compte à rebours agenda/date, objectifs partagés, `DayGoalAction`, `DayProgressWorker` 30 min si instances), `DayProgressScreen.kt`
  (`DayProgressFeature`, `W2TimeChangeReceiver`).
- `focus/` : `FocusModels.kt` (machine à états Pomodoro/chronomètre pure, état par horodatages), `FocusDatabase.kt` (Room `w2_focus.db` :
  tâches, sessions, objectifs + avancement par jour, clé/valeur pour l'état), `FocusRepository.kt`, `FocusStats.kt` (7 jours, série),
  `FocusAlarms.kt` (alarme inexacte, notification, `FocusAlarmReceiver`, `FocusBootReceiver`), `FocusWidget.kt` (Chronometer via
  `AndroidRemoteViews`, actions start/pause/reprise/reset/phase suivante/terminer, tâches cochables), `FocusScreen.kt` (`FocusFeature`, réglages,
  tâches, objectifs `DailyGoalsEditor`, statistiques).
- `focus/common/` : utilitaires W2 partagés (`W2LiveWidget`, `W2Refresh`, `W2Settings`, `W2Screen`, `W2InstancePicker`, `W2ConfirmDialog`,
  `W2TextField`, `W2RoundButton`).
- `social/` : `SocialModels.kt` (catalogue des réseaux, réglages, logique pure), `SocialRepository.kt` (`AppResolver` /
  `PackageManagerResolver`, raccourcis par instance), `SocialHubWidget.kt` (widget, rendu des icônes `SocialIcons`, `SocialHubWidgetReceiver`,
  `SocialPackageReceiver`), `SocialHubScreen.kt` (`SocialHubFeature`).

### Ressources
- `res/drawable/w2_ic_*.xml` (add, check, focus, next, pause, play, prev, reset, skip, stop), `res/layout/w2_focus_chrono.xml`,
  `res/values/strings_w2.xml`. Les `res/xml/widget_<id>.xml` du socle sont utilisés tels quels (non modifiés).

### Tests (`app/src/test/java/com/glass/widgets/feature/…`)
- `dayprogress/ProgressCalcTest.kt` (11), `focus/PomodoroMachineTest.kt` (13), `focus/FocusStatsTest.kt` (3),
  `focus/FocusRepositoryTest.kt` (7, Robolectric + Room en mémoire), `memories/MemoriesLogicTest.kt` (7), `memories/CropMathTest.kt` (5),
  `memories/MemoriesRepositoryTest.kt` (7, Robolectric + Room en mémoire), `social/SocialLogicTest.kt` (9),
  `social/SocialRepositoryTest.kt` (11, Robolectric + ShadowPackageManager + CoreDatabase en mémoire).

## Lignes EXACTES pour `FeatureWiring.wire()`

Imports :
```kotlin
import com.glass.widgets.core.contracts.FeatureRegistry
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.feature.dayprogress.DayProgressFeature
import com.glass.widgets.feature.focus.FocusFeature
import com.glass.widgets.feature.memories.MemoriesFeature
import com.glass.widgets.feature.social.SocialHubFeature
```
Dans `wire(context)` :
```kotlin
FeatureRegistry.tasks = FocusFeature.tasks(context)
FeatureRegistry.screens[WidgetType.MEMORIES] = MemoriesFeature.screen
FeatureRegistry.screens[WidgetType.DAY_PROGRESS] = DayProgressFeature.screen
FeatureRegistry.screens[WidgetType.FOCUS] = FocusFeature.screen
FeatureRegistry.screens[WidgetType.SOCIAL_HUB] = SocialHubFeature.screen
```

## Manifeste (section `COMPONENTS W2` uniquement)
- `.feature.focus.FocusAlarmReceiver` (non exporté) : fin de phase Pomodoro.
- `.feature.focus.FocusBootReceiver` (non exporté) : `BOOT_COMPLETED`, `MY_PACKAGE_REPLACED` → rattrapage de l'état + replanification de l'alarme.
- `.feature.dayprogress.W2TimeChangeReceiver` (non exporté) : `TIME_SET`, `TIMEZONE_CHANGED` → recalcul immédiat Day Progress / Focus.
- `.feature.social.SocialPackageReceiver` (non exporté) : `PACKAGE_FULLY_REMOVED` (scheme `package`) → raccourci retiré et signalé.
Toutes ces diffusions sont exemptées des restrictions des diffusions implicites. Les récepteurs de widgets du socle ne sont pas touchés.

## Permissions
Section `PERMISSIONS W2` laissée vide : tout ce qui est nécessaire est déjà déclaré par le socle.
- `POST_NOTIFICATIONS` (fin de phase Focus) : demandée dans l'écran Focus au premier démarrage ; refus = pas de notification, aucun plantage
  (`FocusNotifications.canNotify`). Canal dédié `w2_focus_timer`.
- `RECEIVE_BOOT_COMPLETED` : replanification de l'alarme Focus.
- `READ_CALENDAR` (Day Progress, compte à rebours vers le prochain événement) : demandée dans l'écran ; refus → message « Agenda non autorisé ».
- Pas de `SCHEDULE_EXACT_ALARM` (alarme inexacte `setAndAllowWhileIdle`), pas de `QUERY_ALL_PACKAGES` (le `<queries>` MAIN/LAUNCHER du socle suffit),
  aucune permission de stockage (Photo Picker + copie privée via `ImageLoading.importToPrivateStorage`).

## Comportements clés
- **Memories** : photos copiées en stockage privé (survivent au redémarrage, aucune permission d'URI), date EXIF, albums Room ; album, format
  (plein cadre, polaroïd, arrondi, mosaïque 2×2/4×2/4×4 selon le format), intervalle et position **par instance** ; un seul travail
  WorkManager périodique (période = plus petit intervalle des instances, ≥ 15 min), créé seulement s'il existe des instances, annulé sinon ;
  boutons précédent/suivant ; recadrage par point focal + zoom (boutons flèches/recentrer + curseur avec −/+) ; suppression photo/album
  confirmée, fichiers privés supprimés (cascade Room).
- **Day Progress** : durées réelles (jour de 23 h / 25 h au changement d'heure, semaine lundi→lundi, années bissextiles) ; compte à rebours vers
  le prochain événement de l'agenda (non journée entière) ou une date choisie ; objectifs quotidiens partagés avec Focus (table `w2_goals`,
  remise à zéro naturelle par clé de jour) ; anneaux Bitmap ou barres selon `style.progressShape` ; rafraîchissement WorkManager 30 min
  seulement si instances, + changement d'heure.
- **Focus** : un minuteur global, état sérialisé (horodatages muraux) dans Room → survit à la mort du processus et au redémarrage ; fins de phase
  rattrapées de façon idempotente (`PomodoroMachine.reconcile`), pas de relance auto de la concentration après plus de 2 min de retard ;
  affichage par `Chronometer` système (aucun réveil pendant le décompte) ; tâches Room cochables depuis le widget ;
  `FocusFeature.tasks(context): TaskSource` (tâches non terminées, priorité décroissante).
- **Social Hub** : à la première lecture d'une instance, pré-remplissage avec les réseaux du catalogue **réellement installés**
  (Instagram, Snapchat, TikTok `com.zhiliaoapp.musically`/`com.ss.android.ugc.trill`, X, WhatsApp, Telegram, Discord, YouTube, Threads, BeReal,
  Reddit, Twitch, Messenger, Pinterest, Spotify, Facebook, LinkedIn, Signal, Bluesky) ; ajout de n'importe quelle appli lançable (recherche) ;
  icônes réelle / verre teinté monochrome (icône thématique Android 13+, sinon initiale) / image perso par raccourci ; ordre par boutons
  monter/descendre par instance ; colonnes selon le format (2×1 : 4, 4×1 : 6, 2×2 : 3×3, 4×2 : 6×2 ; une de moins avec les noms), case « +N »
  si trop de raccourcis ; ouverture via `getLaunchIntentForPackage` ; appli désinstallée → retirée, image perso supprimée, nom signalé dans
  le widget et l'écran jusqu'à « J'ai compris ». Les aperçus de l'app (instance fictive −1) ne déclenchent aucune écriture.

## Contournements du socle (non modifié)
- `W2LiveWidget` : dans Glance 1.1, `update()` sur une session ouverte ne rappelle pas `provideGlance` ; la base `GlassAppWidget` chargeait
  donc les données une seule fois par session. `W2LiveWidget` observe la config d'instance et une clé de version d'état Glance
  (`W2Refresh.refresh`) pour recharger. À envisager dans le socle pour tous les widgets.
- Les utilitaires communs W2 sont dans `feature/focus/common/` (package autorisé) et non dans `core/`.

## Tests exécutés (résultats réels)
```
./gradlew :app:compileDebugKotlin                                              → BUILD SUCCESSFUL (aucun avertissement W2)
./gradlew :app:testDebugUnitTest --tests 'com.glass.widgets.feature.*'          → BUILD SUCCESSFUL, 73 tests, 0 échec, 0 ignoré
./gradlew :app:assembleDebug                                                   → BUILD SUCCESSFUL (app-debug.apk), récepteurs W2 présents dans le manifeste fusionné
```
Couverture : progression (minuit, dimanche→lundi, bissextile, heure d'été/hiver, fuseau sans minuit, réglages invalides) ; machine Pomodoro
(démarrage/pause/reprise, fin + pause auto, pause longue après N cycles, idempotence, redémarrage simulé via JSON, retard > délai de grâce,
reset/skip, chronomètre < 1 min) ; statistiques 7 jours/série ; dépôt Focus (persistance entre deux instances de dépôt = redémarrage,
tâches, objectifs + changement de jour, JSON corrompu, `TaskSource`) ; rotation Memories (ordre, bouclage, album vide, tolérance, mosaïque),
recadrage (ratio, point focal borné, zoom borné), dépôt Memories (import partiel, tri EXIF, suppression + nettoyage fichiers, cascade album,
repli si album supprimé, plusieurs instances) ; Social Hub (détection, applis absentes, désinstallation signalée + nettoyage, ordre par instance,
images perso, aperçu sans écriture, rendu d'icônes borné).

**Non exécuté par cet agent** : tests visuels / captures d'écran / tests ADB sur émulateur (aucun émulateur dans cet environnement).
Ils restent à faire à l'intégration et ne doivent pas être considérés comme réussis.

## Limitations restantes (honnêtes)
- Focus : un seul minuteur pour toute l'app (pas un par instance) ; la notification de fin peut arriver avec quelques minutes de retard
  (alarme inexacte, Doze) — l'affichage du widget reste juste (Chronometer), et l'état est rattrapé à chaque lecture.
- Day Progress : le pourcentage affiché en texte n'est rafraîchi que toutes les 30 min (WorkManager) ou à l'ouverture/modification ; pas de mise
  à jour à la minute (choix d'économie d'énergie). Événements « journée entière » ignorés pour le compte à rebours.
- Memories : rotation minimale 15 min (limite WorkManager) ; le recadrage se règle dans l'app (pas depuis le widget).
- Social Hub : une appli désactivée (non lançable) est traitée comme désinstallée et retirée ; l'icône « verre » n'a de glyphe que pour les applis
  fournissant une icône monochrome (Android 13+), sinon initiale ; l'ajout d'un réseau installé après la première configuration se fait
  depuis l'écran (section « Réseaux détectés »), pas automatiquement.
- Aucun test d'UI Compose/Glance (rendu) ni test instrumenté.
