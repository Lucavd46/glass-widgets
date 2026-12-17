# NOTES W3 — DRIPR & streetwear (DRIPR Daily, Sneaker Rotation, Drop Radar, Concert Radar, Night Mode)

Branche `agent/w3`. Compilation, tests unitaires et `assembleDebug` exécutés réellement dans `/root/gw-w3` (résultats plus bas).

## Fichiers

### DRIPR Daily — `feature/dripr/`
- `DriprModels.kt` : domaine en Kotlin pur. Catégories SNEAKERS/BAGGY/JOGGING/VESTE/PULL/TSHIRT, styles (tags), occasions (cours, soirée rap, shatta, techno, quotidien), statut propre/sale/indisponible, matières sensibles, chaleur 1–5, imperméable, `WeatherInput` (auto, manuelle, inconnue).
- `ColorHarmony.kt` : harmonie des couleurs (neutres, camaïeu, analogues, complémentaires, nombre de couleurs dominantes).
- `OutfitEngine.kt` : 5 tenues notées /10 et expliquées (couleurs 3 + style 2 + météo 2,5 + occasion 1,5 + fraîcheur 1), déterministes (graine jour + nombre de régénérations), exclusion des pièces sales ou indisponibles, couches selon la température et la pluie, remplacement d'une pièce, message clair si le dressing est vide ou incomplet.
- `DriprDatabase.kt` (Room `dripr.db` : `garments`, `wears`, `favorite_outfits`), `DriprRepository.kt` (photo copiée en privé + couleurs extraites par Palette, météo auto Open-Meteo/manuelle/forcée, « je porte » + panier, lavage rapide, favoris, export/import).
- `DriprExchange.kt` : format JSON « dripr-wardrobe v1 », `DriprSyncPort` + `FileDriprSyncPort` (SAF : CreateDocument/OpenDocument).
- `DriprViewModel.kt`, `DriprScreen.kt` (onglets Tenues / Dressing / Favoris / Échange), `DriprDailyWidget.kt` (meilleure tenue + actions suivante / régénérer / je porte), `DriprFeature.kt`.
- `W3Ui.kt` (composants Compose partagés W3), `W3Glance.kt` (vignettes et pilules Glance partagées).

### Sneaker Rotation — `feature/sneakers/`
- `SneakerRotation.kt` (pur : repos depuis le dernier port, pas de daim ni de blanc sous la pluie, bonus si la paire va avec la tenue DRIPR du jour, bonus favorites), `SneakerRepository.kt` (sneakers du dressing DRIPR, historique `wears`), `SneakerScreen.kt` (+ `SneakerFeature`), `SneakerRotationWidget.kt` (bouton « Je les porte » : `WearSneakersAction`).

### Drop Radar — `feature/drops/`
- `DropDatabase.kt` (Room `w3_drops.db`, marques favorites, `DropMapping` ICS → sortie), `IcsParser.kt` (RFC 5545 : dépliage des lignes, échappements, Z/TZID/flottant/VALUE=DATE, VALARM ignoré), `DropRepository.kt` (manuel, import ICS fichier/URL https/webcal, dédoublonnage par UID), `DropScreen.kt` (+ `DropFeature`), `DropRadarWidget.kt`.
- Partagés W3 : `Countdown.kt` (compte à rebours), `W3Reminders.kt` (canaux `w3_drops`/`w3_concerts`, `setAndAllowWhileIdle`, `W3ReminderReceiver`, `W3BootReceiver`), `W3Pickers.kt` (sélecteur date/heure accessible, carte de permission des notifications).

### Concert Radar — `feature/concert/` (nouveau)
- `ConcertDatabase.kt` : Room `w3_concerts.db` ; `ConcertEntity` (artiste, titre, lieu, début/fin, type concert/soirée/festival/club/autre, image, billet URL ou fichier, rappels multiples) ; `ConcertMapping` (pur : rappels, heuristiques artiste/type depuis un événement d'agenda).
- `ConcertRepository.kt` : CRUD + rappels (jusqu'à 8 délais : 30 min…1 semaine), `calendarCandidates()` → `PermissionDenied` ou liste à cocher, import choisi et dédoublonné, image d'artiste (Photo Picker → stockage privé), billet PDF/image copié dans `files/w3_tickets/` (15 Mo max) et ouvert via `FileProvider` `${applicationId}.fileprovider` (chemin `files-path` du socle).
- `ConcertScreen.kt` : liste à venir/passés, éditeur, sélection des événements du calendrier, refus de permission géré (explication, nouvelle demande ou réglages de l'app) ; `ConcertFeature` (`screen`, `events(context)`).
- `ConcertRadarWidget.kt` : formats 2×1 / 2×2 / 4×1 / 4×2, compte à rebours, bouton billet, état vide « Ajouter ».

### Night Mode — `feature/night/` (nouveau)
- `NightLogic.kt` (pur) : applis musicales connues (Spotify, Deezer, YouTube Music, SoundCloud, Apple Music, Shazam, Amazon Music, Tidal, Qobuz, Samsung Music), fenêtre « ce soir » (16 h → 6 h), filtrage et dédoublonnage des événements, itinéraires de retour (Citymapper, Google Maps en transports puis à pied, sinon `geo:`), fusion des contacts, libellé « temps réel » ou « théorique » des transports. Les sections vides sont masquées (`visibleSections`) et des invitations à configurer sont proposées (`setupHints`).
- `NightRepository.kt` : adresse du domicile et contacts choisis ici (SharedPreferences `w3_night`, 6 au maximum), agrégation de `FeatureRegistry.concerts`, du calendrier (si READ_CALENDAR est accordée, sans les événements « journée entière »), de `FeatureRegistry.contacts` et de `FeatureRegistry.transport`. Chaque source est isolée : une source en échec donne une section vide.
- `NightScreen.kt` (+ `NightFeature`) : lancement des applis musicales, événements de ce soir, demande de permission du calendrier, saisie de l'adresse, boutons d'itinéraire, contacts (ACTION_PICK sur `Phone.CONTENT_URI`, sans READ_CONTACTS ; appel via ACTION_DIAL), transports.
- `NightModeWidget.kt` : formats 4×2 / 4×4.

### Tests — `app/src/test/java/com/glass/widgets/feature/`
`dripr/OutfitEngineTest.kt`, `dripr/DriprRepositoryTest.kt`, `sneakers/SneakerRotationTest.kt`, `drops/IcsParserTest.kt`, `drops/CountdownTest.kt`, `drops/DropRepositoryTest.kt`, `concert/ConcertTest.kt`, `night/NightTest.kt`.

## Lignes à ajouter dans `FeatureWiring.wire(context)`
```kotlin
val app = context.applicationContext
FeatureRegistry.outfits = com.glass.widgets.feature.dripr.DriprFeature.outfits(app)
FeatureRegistry.sneakers = com.glass.widgets.feature.sneakers.SneakerFeature.source(app)
FeatureRegistry.drops = com.glass.widgets.feature.drops.DropFeature.events(app)
FeatureRegistry.concerts = com.glass.widgets.feature.concert.ConcertFeature.events(app)
FeatureRegistry.screens[WidgetType.DRIPR_DAILY] = com.glass.widgets.feature.dripr.DriprFeature.screen
FeatureRegistry.screens[WidgetType.SNEAKER_ROTATION] = com.glass.widgets.feature.sneakers.SneakerFeature.screen
FeatureRegistry.screens[WidgetType.DROP_RADAR] = com.glass.widgets.feature.drops.DropFeature.screen
FeatureRegistry.screens[WidgetType.CONCERT_RADAR] = com.glass.widgets.feature.concert.ConcertFeature.screen
FeatureRegistry.screens[WidgetType.NIGHT_MODE] = com.glass.widgets.feature.night.NightFeature.screen
```
(imports : `com.glass.widgets.core.contracts.FeatureRegistry`, `com.glass.widgets.core.model.WidgetType`). Night Mode lit `FeatureRegistry.concerts`, `contacts` et `transport` au moment du chargement : il faut donc câbler ces sources avant le premier rendu (c'est le cas si `wire()` est appelé dans `GlassApp.onCreate`).

## Manifeste (section `COMPONENTS W3`, déjà ajoutée)
```xml
<receiver android:name=".feature.drops.W3ReminderReceiver" android:exported="false" />
<receiver android:name=".feature.drops.W3BootReceiver" android:exported="false">
    <intent-filter>
        <action android:name="android.intent.action.BOOT_COMPLETED" />
        <action android:name="android.intent.action.MY_PACKAGE_REPLACED" />
    </intent-filter>
</receiver>
```
Section `PERMISSIONS W3` : **vide**. Aucune nouvelle permission n'est nécessaire.
- Le socle déclare déjà INTERNET (import ICS par URL, météo), READ_CALENDAR (import Concert Radar et événements de Night Mode), POST_NOTIFICATIONS (rappels, vérifiée à chaque envoi) et RECEIVE_BOOT_COMPLETED (replanification).
- Pas de SCHEDULE_EXACT_ALARM : les alarmes sont inexactes (`setAndAllowWhileIdle`).
- Pas de READ_CONTACTS : ACTION_PICK accorde un accès temporaire au seul contact choisi.
- Pas de QUERY_ALL_PACKAGES : la requête `<queries>` MAIN/LAUNCHER du socle suffit pour détecter les applis musicales, Maps et Citymapper.

## Ressources
Aucune ressource `w3_` ni `strings_w3.xml` n'a été créée : tous les textes sont dans le code Kotlin (en français), comme pour le reste de W3. Les `res/xml/widget_<id>.xml` du socle sont utilisés tels quels, sans modification.

## Tests exécutés (réels, 17/12/2026)
- `./gradlew :app:compileDebugKotlin` → OK (premier essai : 7 erreurs, toutes dues à l'absence de `ConcertRepository`, corrigées en créant Concert Radar).
- `./gradlew :app:testDebugUnitTest --tests 'com.glass.widgets.feature.{dripr,sneakers,drops,concert,night}.*'` → **BUILD SUCCESSFUL, 67 tests, 0 échec, 0 ignoré** :
  - OutfitEngineTest 19 : dressing vide, exclusion des pièces sales ou indisponibles, t-shirts tous sales, froid → pull + veste, chaleur → aucune couche, pluie → veste imperméable et pas de daim, avertissement si seul du daim est disponible, harmonie des couleurs, note bornée [0 ; 10], 5 tenues distinctes triées, petit dressing, déterminisme, influence de l'occasion, remplacement (et absence d'alternative), fraîcheur, aller-retour d'échange et rejet d'un format ou d'une version inconnus.
  - DriprRepositoryTest 8 (Robolectric, Room en mémoire) : dressing vide, statuts et lavage, « je porte » + panier + historique, favoris (et favori invalidé après suppression d'une pièce), météo manuelle forcée ou en repli, pluie → pas de sneakers blanches, graine de régénération, export/import sans doublon via `DriprSyncPort`.
  - SneakerRotationTest 8 : collection vide, paires toutes sales, rotation, pluie et matières fragiles, cohérence avec la tenue, déterminisme.
  - IcsParserTest 6, CountdownTest 5.
  - DropRepositoryTest 7 (Robolectric + MockWebServer) : rappel planifié à l'enregistrement et annulé à la suppression, nom vide refusé, import ICS (passés ignorés, dédoublonnage), filtre des marques favorites, URL : succès, HTTP 500, URL invalide, **hors ligne** ; **POST_NOTIFICATIONS refusée** → `notify` renvoie false sans plantage ; rappel dans le passé non planifié.
  - ConcertTest 7 (Robolectric, Room en mémoire) : **permission calendrier refusée** → `PermissionDenied`, import choisi et dédoublonné, validation et rappels, événements en cours ou passés, déclencheurs, heuristiques, billet ouvert via FileProvider (URI `content://<package>.fileprovider`, droit de lecture accordé) avec repli sur l'URL.
  - NightTest 7 (Robolectric) : **toutes les sources vides → aucune section + invitations à configurer**, sources en échec sans plantage, permission calendrier refusée → seulement Concert Radar, état complet, repli `geo:`, fenêtre « ce soir », contacts (persistance, doublons, limite).
- `./gradlew :app:assembleDebug` → OK (`app/build/outputs/apk/debug/app-debug.apk`, environ 69 Mo). Manifeste fusionné sans erreur.
- `./gradlew --stop` exécuté.

## Non fait / limitations (honnêtes)
- **Aucun test visuel, aucune capture d'écran, aucun test ADB n'a été exécuté** : il n'y a pas d'émulateur dans cet environnement. Le rendu réel des écrans et des widgets W3 n'a donc **pas** été vérifié visuellement. Le script Windows de lancement sur l'émulateur, les captures et les tests ADB ne font pas partie de ce lot.
- Les écrans Compose et les widgets Glance ne sont couverts que par la compilation, pas par des tests d'interface.
- La synchronisation DRIPR avec une application externe se limite à un fichier (SAF). `DriprSyncPort` est prêt pour un vrai connecteur, mais aucun n'existe.
- Concert Radar : l'artiste et le type sont devinés à partir du titre de l'agenda (heuristique) et restent modifiables. Les rappels sont inexacts (Doze peut les retarder de quelques minutes). Si les notifications sont refusées, les rappels restent planifiés mais rien ne s'affiche (expliqué à l'écran).
- Night Mode : l'itinéraire dépend des applis installées (Citymapper : lien universel `https://citymapper.com/directions`). Les transports n'apparaissent que si W2 câble `FeatureRegistry.transport`, et la mention « temps réel » ou « théorique » vient de `DepartureItem.realtime`. Il n'y a pas d'actualisation périodique propre : le widget est mis à jour quand Concert Radar ou Drop Radar change, à l'ouverture de l'écran, et selon la politique de mise à jour du socle.
- Les noms de paquets des applis musicales sont codés en dur (liste de 10). Une appli absente de cette liste n'est pas détectée.
- `W3BootReceiver` est déclaré dans le package `drops` mais replanifie aussi les rappels de Concert Radar.
