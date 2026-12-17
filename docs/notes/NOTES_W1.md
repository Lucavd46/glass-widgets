# NOTES W1 — widgets système & multimédia

Agent W1 (repris après interruption). Branche `agent/w1`. Smart Clock, Music Glass, Battery Hub, Dynamic Activity, Quick Control.

## Fichiers

### Code (`app/src/main/java/com/glass/widgets/feature/…`)
- `clock/` : `SmartClockWidget.kt` (TextClock via `AndroidRemoteViews`, météo `Loadable`, prévisions horaires/jours, receiver),
  `ClockLogic.kt` (options par instance, mises en page, formats, apparence dynamique), `SmartClockScreen.kt` (`SmartClockFeature`,
  ville / position / options d'instance, ViewModel), `W1Common.kt` (`StyledGlassWidget`, `InstalledApps`, `ArgbColors`),
  `W1Ui.kt` (composants d'écran partagés W1 : scaffold, ligne interrupteur, sélecteur d'instance, dialogue d'explication, sélecteur d'appli).
- `music/` : `MusicGlassWidget.kt` (+ `MediaControlCallback`), `MediaSessionRepository.kt`, `MediaLogic.kt`, `MusicGlassScreen.kt`
  (`MusicGlassFeature`, `NotificationAccessCard`), `MusicListenerService.kt` (NotificationListenerService).
- `battery/` : `BatteryHubWidget.kt` (anneau bitmap / barre, receiver avec WorkManager conditionnel), `BatteryLogic.kt`, `BatteryReader.kt`
  (intent collant + Bluetooth, `getBatteryLevel` par réflexion), `BatteryEvents.kt` (récepteur d'événements + worker 30 min), `BatteryHubScreen.kt` (`BatteryHubFeature`).
- `activity/` : `DynamicActivityWidget.kt` (capsule, Chronometer en compte à rebours, callbacks minuteur), `ActivityLogic.kt` (priorité, stratégie d'alarme),
  `ActivityStore.kt` (réglages + `NotificationFeed` en mémoire), `TimerManager.kt` (AlarmManager inexact, notification, receivers alarme/démarrage),
  `BubbleService.kt` (bulle flottante FGS `specialUse`), `DynamicActivityScreen.kt` (`DynamicActivityFeature`).
- `quickcontrol/` : `QuickControlWidget.kt` (tuiles, `QuickActionCallback`, receiver), `QuickControlLogic.kt` (raccourcis, ordre, paliers),
  `QuickControlSystem.kt` (`TorchController`, `QuickIntents`, `SystemControls`, `AppIcons`, `FavoriteContactsStore`), `QuickControlScreen.kt` (`QuickControlFeature`).

### Ressources
- `res/layout/w1_clock_time.xml`, `res/layout/w1_activity_chrono.xml`, `res/drawable/w1_ic_{play,pause,prev,next,close}.xml`, `res/values/strings_w1.xml`.
- `res/xml/widget_<id>.xml` des 5 widgets : inchangés (conformes).

### Tests (`app/src/test/java/com/glass/widgets/feature/…`)
`clock/ClockLogicTest`, `clock/SmartClockDataTest`, `music/MediaLogicTest`, `music/MusicGlassRobolectricTest`, `battery/BatteryLogicTest`,
`battery/BatteryHubRobolectricTest`, `activity/ActivityLogicTest`, `activity/TimerAndStoreRobolectricTest`,
`quickcontrol/QuickControlLogicTest`, `quickcontrol/QuickControlRobolectricTest`.

## Lignes EXACTES à ajouter dans `FeatureWiring.wire(context)`
```kotlin
FeatureRegistry.screens[WidgetType.SMART_CLOCK] = com.glass.widgets.feature.clock.SmartClockFeature.screen
FeatureRegistry.screens[WidgetType.MUSIC_GLASS] = com.glass.widgets.feature.music.MusicGlassFeature.screen
FeatureRegistry.screens[WidgetType.BATTERY_HUB] = com.glass.widgets.feature.battery.BatteryHubFeature.screen
FeatureRegistry.screens[WidgetType.DYNAMIC_ACTIVITY] = com.glass.widgets.feature.activity.DynamicActivityFeature.screen
FeatureRegistry.screens[WidgetType.QUICK_CONTROL] = com.glass.widgets.feature.quickcontrol.QuickControlFeature.screen
FeatureRegistry.contacts = com.glass.widgets.feature.quickcontrol.QuickControlFeature.contacts(context)
```
(imports : `com.glass.widgets.core.contracts.FeatureRegistry`, `com.glass.widgets.core.model.WidgetType`.)

## Manifeste (sections W1 uniquement)
`PERMISSIONS W1` : `BLUETOOTH_CONNECT`, `SYSTEM_ALERT_WINDOW`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, `WRITE_SETTINGS`
(`tools:ignore="ProtectedPermissions"`), `CALL_PHONE`, `uses-feature` téléphonie / bluetooth / flash en `required="false"`.

`COMPONENTS W1` :
- `.feature.music.MusicListenerService` (exporté, protégé par `BIND_NOTIFICATION_LISTENER_SERVICE`).
- `.feature.activity.BubbleService` (`foregroundServiceType="specialUse"`, `<property android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE>` décrivant l'usage).
- `.feature.activity.TimerAlarmReceiver` (non exporté), `.feature.activity.ActivityBootReceiver` (`BOOT_COMPLETED`, non exporté).
- `.feature.battery.BatteryEventsReceiver` (exporté : `ACTION_POWER_*`, `ACL_CONNECTED/DISCONNECTED` envoyés par le processus Bluetooth ;
  le récepteur ignore toute autre action et ne fait que rafraîchir le widget).

Vérifié dans l'APK debug (`aapt2 dump xmltree`) : service specialUse + propriété, listener, receivers et permissions présents.

## Permissions et justification
| Permission | Usage | Sans elle |
|---|---|---|
| Accès aux notifications (listener, réglage spécial) | Sessions multimédias (Music Glass, capsule) ; dernière notification des **seules** applis choisies dans Dynamic Activity (mémoire uniquement) | Widget « Autoriser l'accès aux notifications » (bouton vers le réglage), capsule sans musique |
| `BLUETOOTH_CONNECT` | Lister les accessoires connectés + niveau (aucun scan) | Téléphone seul + message « Autoriser… » |
| `ACCESS_COARSE_LOCATION` (socle) | Météo locale facultative | Ville choisie manuellement |
| `POST_NOTIFICATIONS` (socle) | Fin du minuteur | Minuteur fonctionne, fin visible seulement sur le widget |
| `RECEIVE_BOOT_COMPLETED` (socle) | Replanifier le minuteur, relancer la bulle si activée | — |
| `SYSTEM_ALERT_WINDOW` | Bulle flottante optionnelle | Bulle désactivée |
| `FOREGROUND_SERVICE(_SPECIAL_USE)` | Garder la bulle visible hors de l'appli (notification « Arrêter ») | — |
| `WRITE_SETTINGS` (réglage spécial) | Paliers de luminosité 10/35/65/100 % | Tuile « Autoriser » ouvrant `ACTION_MANAGE_WRITE_SETTINGS` |
| `CALL_PHONE` | Appel direct d'un favori **si l'option est activée** | `ACTION_DIAL` (clavier pré-rempli) — défaut |
Aucune `READ_CONTACTS` (choix via `ACTION_PICK` sur `Phone.CONTENT_URI`), aucune `SCHEDULE_EXACT_ALARM`, aucune `CAMERA` (torche via `setTorchMode`).

## Intégrations externes
- Open-Meteo (via `AppContainer.weather` du socle) : sans clé. Aucune autre API réseau.

## Tests réellement exécutés (17/12/2026, dans ce dossier)
- `./gradlew :app:compileDebugKotlin` → OK (aucune erreur).
- `./gradlew :app:testDebugUnitTest --tests 'com.glass.widgets.feature.<pkg>.*'` pour clock, music, battery, activity, quickcontrol → **tous OK** ;
  run groupé `com.glass.widgets.feature.*` : **71 tests, 0 échec** (clock 14, music 11, battery 12, activity 17, quickcontrol 17).
- `./gradlew :app:assembleDebug` → OK (APK debug produite, manifeste fusionné vérifié avec aapt2).
- Couverture : formats (température, temps, heure, %), choix de mise en page par format pour les 5 widgets, priorité Dynamic Activity,
  stratégie d'alarme, seuils batterie (inclusif, ignoré en charge, bornes 5–50), parsing batterie (charge rapide/sans fil/pleine),
  apparence dynamique (phases avec/sans lever-coucher, teinte météo, seules les couleurs changent), raccourcis (JSON invalide, ordre
  monter/descendre, doublons, limite 8, appli désinstallée retirée), Robolectric : cache météo hors ligne marqué « stale », hors ligne
  sans cache → erreur (pas de données inventées), accès notifications absent → `NoAccess`, Bluetooth refusé → `NoPermission`,
  POST_NOTIFICATIONS refusée → pas de notification, CALL_PHONE refusée → `ACTION_DIAL`, absence de flash → tuile vers l'écran,
  minuteur persistant + alarme planifiée/annulée, plusieurs instances aux réglages distincts (5 widgets).
- Les tests Robolectric W1 utilisent `@Config(sdk = [34], application = Application::class)` : avec `GlassApp`, la tâche
  WorkManager planifiée dans `onCreate` (`WeatherWorker.schedule`) lève des exceptions non capturées entre les tests
  (`UncaughtExceptionsBeforeTest`). Problème du socle à connaître pour les autres agents.
- **Non exécuté** : aucun test visuel / capture / ADB — pas d'émulateur ni de `/dev/kvm` dans cet environnement. Rien n'a été vérifié sur appareil.

## Limitations honnêtes
- **Rien n'a tourné sur un appareil réel ni un émulateur** : rendu Glance, TextClock/Chronometer dans `AndroidRemoteViews`, bulle, torche non vus.
- Aperçu dans l'app (`renderPreview`) : n'applique pas l'apparence dynamique / couleurs de pochette (méthode non surchargeable du socle) ; le widget posé, si.
- Music Glass : la barre de progression est recalculée à chaque événement de lecture, pas chaque seconde (choix d'économie).
  « Paramètres restreints » : une APK installée hors Play Store doit d'abord autoriser les paramètres restreints (expliqué dans l'écran).
- Battery Hub : `BluetoothDevice.getBatteryLevel()` est une API cachée (réflexion) ; les Galaxy Buds passent souvent par Galaxy Wearable
  et peuvent apparaître « niveau non exposé ». `ACTION_POWER_*` n'est pas livré aux récepteurs du manifeste depuis Android 8 :
  filet = récepteur dynamique quand le processus vit + WorkManager 30 min (uniquement s'il existe une instance).
- Dynamic Activity : fin de minuteur via alarme inexacte (`setAndAllowWhileIdle` ≤ 10 min, `setWindow` 10 min au-delà) — l'alerte peut
  arriver jusqu'à ~10 min en retard en Doze ; le décompte affiché reste exact. Les notifications déjà présentes d'une appli ajoutée ne
  sont prises en compte qu'à la reconnexion du listener (les nouvelles, immédiatement). La bulle est masquée quand rien n'est en cours ;
  elle ne se déplace pas au doigt (positions Haut/Milieu/Bas via boutons, accessibilité). Sans POST_NOTIFICATIONS, la notification
  du service de premier plan n'apparaît pas dans le volet (le bouton « Arrêter » reste dans l'appli).
- Quick Control : Android 10+ interdit l'activation directe du Wi-Fi/Bluetooth → ouverture du panneau Internet / réglages Bluetooth.
  La torche peut s'éteindre si Android tue le processus ou si une appli caméra la prend (état « Occupée »). Luminosité : valeur brute
  0–255 linéaire (pas de courbe perceptuelle) et passe en mode manuel. L'appel direct dépend de CALL_PHONE au moment du rendu ; si elle est
  révoquée, le widget repasse en `ACTION_DIAL` au prochain rafraîchissement.
- Volume : flux musique uniquement.

## À retenir pour l'intégration
- `MediaSessionRepository.dependentWidgets` rafraîchit MUSIC_GLASS et DYNAMIC_ACTIVITY ; Night Mode (autre agent) peut ajouter son type.
- `./gradlew --stop` arrête le démon Gradle **partagé** par tous les agents (un de mes builds a été interrompu ainsi).
