# NOTES W4 — Widgets d'organisation (JARVIS, Smart Campus, Parcel Tracker, Smart Transport)

Branche `agent/w4`. Aucun fichier du socle (`core/**`, `app/**`, Gradle, `MainActivity`) n'a été modifié.

## Fichiers

### `feature/campus` (Smart Campus)
- `IcsParser.kt` — parseur iCalendar : UTC, TZID (IANA + noms Outlook « Romance Standard Time »), heure flottante, date seule,
  DURATION, lignes repliées, échappements, RRULE DAILY/WEEKLY/MONTHLY/YEARLY simples (UNTIL/COUNT/INTERVAL/BYDAY), EXDATE (liste, TZID),
  RECURRENCE-ID (occurrence modifiée), STATUS:CANCELLED, VALARM ignoré. Les récurrences suivent l'heure locale (changement d'heure géré).
- `CampusData.kt` — Room `campus.db` (sources ICS, occurrences développées, devoirs/examens).
- `CampusRepository.kt` — abonnement URL (http/https/webcal), import fichier SAF, cache ICS brut hors ligne, fenêtre glissante
  −1 j/+180 j, agendas Android choisis (READ_CALENDAR), `CourseSource.nextCourses`, devoirs/examens.
- `CampusBackground.kt` — `CampusSyncWorker` (WorkManager quotidien, réseau requis, planifié dès qu'un abonnement URL existe,
  annulé quand il n'y en a plus), `CampusReminders` (alarmes inexactes) + `CampusReminderReceiver`.
- `CampusScreen.kt`, `SmartCampusWidget.kt` (+ `SmartCampusWidgetReceiver`), `CampusFeature.kt`.
- `W4Common.kt` / `W4Glance.kt` — utilitaires partagés par les 4 fonctionnalités W4 (canaux de notification + vérification
  POST_NOTIFICATIONS, barre haute « Retour », champs texte, état vide de widget, bouton rond Glance, badge).

### `feature/parcel` (Parcel Tracker)
- `Carrier.kt` — détection du transporteur par regex (La Poste/Colissimo, Chronopost, UPS, Amazon, DHL, DPD, FedEx, GLS,
  Mondial Relay, Colis Privé) + lien vers la page de suivi officielle ; `ParcelStatus` + correspondance des codes La Poste.
- `LaPosteApi.kt` — API officielle La Poste « Suivi v2 » (`GET https://api.laposte.fr/suivi/v2/idships/{id}?lang=fr_FR`,
  en-tête `X-Okapi-Key`), `LaPosteMapper` (200/400/401/403/404/429/5xx/JSON illisible).
- `ParcelData.kt` — Room `parcel.db` (colis + historique d'événements dédoublonné).
- `ParcelRepository.kt` — ajout, actualisation API (clé lue dans `SecretStore.PARCEL_API_KEY`), mode manuel, archivage.
- `ParcelBackground.kt` — `ParcelCheckWorker` toutes les 3 h (réseau requis) **uniquement s'il reste des colis actifs suivis par
  l'API** ; notification à chaque changement de statut.
- `ParcelScreen.kt` (écran de clé API + lien développeur La Poste, mode manuel, lien vers la vraie page de suivi),
  `ParcelTrackerWidget.kt` (+ receiver), `ParcelFeature.kt`.

### `feature/transport` (Smart Transport)
- `Gtfs.kt` — lecteur CSV en flux (RFC 4180, BOM, CRLF, guillemets), accès ZIP/dossier, parsing GTFS en flux : `stop_times.txt`
  et `trips.txt` ne sont lus **que pour les arrêts favoris** (+ quais enfants).
- `Departures.kt` — prochains passages **théoriques** (calendar + calendar_dates, service de la veille pour les horaires ≥ 24:00:00,
  origine « midi − 12 h ») ; `RealtimeMerger` (GTFS-RT : retard, heure absolue, propagation, annulation, arrêt sauté).
- `GtfsRealtime.kt` — décodeur protobuf GTFS-RT écrit à la main (aucune dépendance ajoutée).
- `TransportData.kt` — Room `transport.db` ; `TransportRepository.kt` — import depuis une **URL configurable** (aucune URL
  inventée : `DEFAULT_GTFS_URL = ""`, l'écran renvoie vers la recherche transport.data.gouv.fr), recherche d'arrêts sans accents,
  favoris, temps réel facultatif (URL GTFS-RT TripUpdates), `TransportSource`.
- `TransportScreen.kt`, `SmartTransportWidget.kt` (+ receiver ; horaires étiquetés « théorique » / « temps réel »),
  `TransportFeature.kt`, `W4WidgetRefreshWorker.kt` (rafraîchissement 15 min des widgets dépendant de l'heure — Transport,
  Campus, JARVIS — qui s'annule seul quand aucun n'est posé).

### `feature/jarvis` (JARVIS)
- `CommandParser.kt` — analyse **locale** des phrases françaises : rappels (« demain à 18 h 30 », « dans 20 minutes », jour de la
  semaine, matin/midi/soir), météo, prochain cours, prochain bus/tram, ma journée, mes rappels, « ouvre X », sinon question libre.
- `JarvisAssistant.kt` — exécution des commandes (`JarvisEnvironment` réel : Room, `FeatureRegistry`, météo du socle, applis
  lançables) ; `JarvisReminders` (création/suppression/fait + alarmes) ; `JarvisApps`.
- `Briefing.kt` — collecte (agenda du jour, `FeatureRegistry.courses/tasks/concerts/drops/outfits`, météo, rappels, batterie) et
  mise en forme du résumé. `Suggestions.kt` — règles de suggestions (pluie, froid, chaleur, neige, cours imminent, batterie,
  soirée, tâches du jour).
- `JarvisData.kt` — Room `jarvis.db` (rappels, raccourcis), réglages (`w4_jarvis`), config IA.
- `JarvisAi.kt` — IA **facultative** : Anthropic Messages API (`/v1/messages`, `x-api-key`, `anthropic-version: 2023-06-01`,
  modèle par défaut `claude-sonnet-5-5`) ou API compatible OpenAI (`{base}/chat/completions`, Bearer). Clé dans
  `SecretStore.AI_API_KEY`. Utilisée **uniquement** pour une question libre non reconnue ; seul le texte de la question est envoyé.
- `JarvisBackground.kt` — `JarvisAlarms` (briefing quotidien + rappels, `setAndAllowWhileIdle`), `JarvisAlarmReceiver`,
  `JarvisBriefingWorker` (notification du briefing), `W4BootReceiver` (replanifie briefing, rappels JARVIS et rappels de devoirs
  au démarrage et après mise à jour ; un rappel manqué pendant l'extinction est notifié).
- `JarvisShortcuts.kt` — raccourcis personnalisés (appli, lien web, actions : parler, lire ma journée, alarmes).
- `JarvisVoiceActivity.kt` — activité transparente : `RecognizerIntent.ACTION_RECOGNIZE_SPEECH` (fr-FR) → `CommandParser` →
  `JarvisAssistant` → réponse texte + `TextToSpeech` (Locale.FRANCE). Champ texte de secours si aucun service de reconnaissance.
- `JarvisWidget.kt` (+ `JarvisWidgetReceiver`) — salutation, météo, prochains éléments datés, bouton micro ; 4×4 : suggestions +
  raccourcis. `JarvisScreen.kt` — résumé du jour, suggestions, parler/écrire, rappels, raccourcis, heure du briefing, réponses
  vocales on/off, configuration IA. `JarvisFeature.kt`.

### Tests et ressources de test
- `app/src/test/java/com/glass/widgets/feature/{campus,parcel,transport,jarvis}/…` (12 classes, 81 tests).
- `app/src/test/resources/w4/gtfs_mini/*.txt` — mini GTFS **de test uniquement** (réseau fictif, non embarqué dans l'APK).

## Lignes EXACTES pour `FeatureWiring.wire(context)`

```kotlin
FeatureRegistry.courses = com.glass.widgets.feature.campus.CampusFeature.courses(context)
FeatureRegistry.transport = com.glass.widgets.feature.transport.TransportFeature.source(context)
FeatureRegistry.screens[WidgetType.SMART_CAMPUS] = com.glass.widgets.feature.campus.CampusFeature.screen
FeatureRegistry.screens[WidgetType.PARCEL_TRACKER] = com.glass.widgets.feature.parcel.ParcelFeature.screen
FeatureRegistry.screens[WidgetType.SMART_TRANSPORT] = com.glass.widgets.feature.transport.TransportFeature.screen
FeatureRegistry.screens[WidgetType.JARVIS] = com.glass.widgets.feature.jarvis.JarvisFeature.screen
com.glass.widgets.feature.jarvis.JarvisFeature.init(context)
```
(imports : `com.glass.widgets.core.contracts.FeatureRegistry`, `com.glass.widgets.core.model.WidgetType`.)
`JarvisFeature.init` replanifie l'alarme du briefing au lancement de l'app (idempotent) ; le redémarrage est couvert par
`W4BootReceiver`.

## Manifeste (sections W4 uniquement)
- `PERMISSIONS W4` : **aucune nouvelle permission**. Ajout d'un bloc `<queries>` ciblé (visibilité Android 11+) :
  `android.intent.action.TTS_SERVICE` (TextToSpeech), `android.speech.action.RECOGNIZE_SPEECH` et `android.speech.RecognitionService`.
- `COMPONENTS W4` : `.feature.jarvis.JarvisVoiceActivity` (non exportée, `@android:style/Theme.Translucent.NoTitleBar`,
  excludeFromRecents, taskAffinity vide), `.feature.jarvis.JarvisAlarmReceiver`, `.feature.campus.CampusReminderReceiver`,
  `.feature.jarvis.W4BootReceiver` (BOOT_COMPLETED, MY_PACKAGE_REPLACED), tous non exportés.
- Permissions du socle utilisées : INTERNET/ACCESS_NETWORK_STATE (ICS, La Poste, GTFS, GTFS-RT, IA facultative), READ_CALENDAR
  (agendas Android, rendez-vous du briefing — demandée à l'usage, refus = section absente + message), POST_NOTIFICATIONS
  (rappels, briefing, colis — refus = rien n'est publié, pas de plantage), RECEIVE_BOOT_COMPLETED (replanification).
  Pas de RECORD_AUDIO (la reconnaissance passe par l'activité système), pas de SCHEDULE_EXACT_ALARM.

## Intégrations externes
| Service | Usage | Clé | Repli |
|---|---|---|---|
| Fichier/URL ICS (ADE, Celcat…) | emploi du temps | non | cache hors ligne, import fichier, agenda Android |
| La Poste Suivi v2 | suivi Colissimo/Chronopost/lettre suivie | `X-Okapi-Key` (écran dédié, SecretStore) | mode manuel + page de suivi officielle |
| GTFS (URL fournie par l'utilisateur) | horaires théoriques Stan | non | — (aucune URL inventée) |
| GTFS-RT (URL facultative) | temps réel | non | horaires théoriques, message d'état |
| Anthropic / compatible OpenAI | questions libres uniquement | oui (SecretStore) | commandes locales sans IA |
| Reconnaissance vocale + TTS système | JARVIS vocal | non | saisie texte, réponse en texte seul |

## Tests exécutés (réels)
`./gradlew :app:compileDebugKotlin` → BUILD SUCCESSFUL.
`./gradlew :app:testDebugUnitTest --tests 'com.glass.widgets.feature.jarvis.*' --tests '…campus.*' --tests '…parcel.*' --tests '…transport.*'`
→ BUILD SUCCESSFUL, **81 tests, 0 échec, 0 erreur** :
- campus : `IcsParserTest` (14 : UTC, TZID/Outlook/New York, date seule, lignes repliées + échappements + VALARM, WEEKLY BYDAY COUNT,
  WEEKLY INTERVAL UNTIL à travers le changement d'heure, DAILY INTERVAL UNTIL + EXDATE, EXDATE TZID en liste, RECURRENCE-ID + CANCELLED,
  fenêtre, fichier non ICS, …) ; `CampusRepositoryTest` (4, Robolectric + MockWebServer : abonnement → 404 → hors ligne avec cache
  conservé, entrées invalides, **READ_CALENDAR refusée**, rappel de devoir planifié/annulé).
- parcel : `CarrierTest` (6 : détection, normalisation, ambiguïtés, inconnus, liens, codes La Poste) ; `LaPosteRepositoryTest`
  (8, MockWebServer : succès + en-tête clé + historique sans doublon, **401 clé invalide**, **404**, **hors ligne** (serveur coupé et
  pas de réseau), sans clé, transporteur sans API + mode manuel, erreurs 5xx/429/JSON, numéro trop court).
- transport : `GtfsTest` (10 : CSV, fixture, 24:30:00, flux limité aux favoris + pickup_type, services du jour/exceptions,
  départ vs arrivée, veille après minuit, fusion temps réel) ; `GtfsRtDecoderTest` (4 : décodage complet dont int32 négatif,
  annulation, entités supprimées, champ inconnu, flux vide, tronqué, illisible) ; `TransportRepositoryTest` (3, Robolectric : import
  ZIP via MockWebServer, recherche sans accents, favoris, passages théoriques, temps réel OK/503/hors ligne, entrées invalides).
- jarvis : `CommandParserTest` (7), `SuggestionAndBriefingTest` (9), `JarvisAssistantTest` (7, environnement factice, pas d'IA
  appelée pour les commandes locales), `JarvisAiTest` (4, MockWebServer : Anthropic, OpenAI, 401, 500, JSON illisible, hors ligne,
  URL invalide, non configuré = aucune requête), `W4PermissionsTest` (5, Robolectric : **POST_NOTIFICATIONS refusée** → rien de
  publié et rappel quand même traité, accordée → canal dédié, **READ_CALENDAR refusée** → briefing avec mention, alarme du briefing
  suivant le réglage).
`./gradlew :app:assembleDebug` → BUILD SUCCESSFUL (APK debug généré). `./gradlew --stop` exécuté.

## Limitations restantes (honnêtes)
- **Aucun test visuel / sur appareil ou émulateur n'a été exécuté** par cet agent (pas d'émulateur dans l'environnement) :
  rendu des widgets, écrans Compose, reconnaissance vocale réelle, synthèse vocale, notifications et alarmes réelles restent à
  vérifier sur un appareil (Galaxy A56) ou un émulateur. Aucun test d'UI Compose n'a été écrit pour les écrans W4.
- API La Poste, IA Anthropic/OpenAI et flux GTFS/GTFS-RT réels **non appelés** : uniquement testés via MockWebServer (formats
  conformes à la documentation publique). Le format exact des erreurs de la passerelle La Poste peut différer légèrement.
- L'URL du GTFS Stan n'est pas pré-remplie (non vérifiable depuis l'environnement) : l'utilisateur doit la coller depuis
  transport.data.gouv.fr. Sur un gros flux, l'ajout d'un favori relit `stop_times.txt` en entier (flux, mémoire bornée mais
  plusieurs secondes possibles).
- ICS : RRULE MONTHLY/YEARLY limitées au même jour du mois/de l'année (pas de BYMONTHDAY, BYSETPOS, « 2e mardi ») ; BYDAY avec
  ordinal ignore l'ordinal.
- Commandes vocales : grammaire à base de règles (pas de compréhension libre sans IA) ; « ce soir » prononcé après 19 h crée un
  rappel déjà échu (affiché, non notifié).
- Rappels et briefing : alarmes **inexactes** (pas de SCHEDULE_EXACT_ALARM) → retard possible de quelques minutes en Doze.
- Le widget JARVIS recalcule le briefing à chaque rafraîchissement (météo depuis le cache du socle, délai max 12 s).
- Aucun fichier `strings_w4.xml` : les textes W4 sont dans le code Kotlin (français), comme dans le travail initial.
