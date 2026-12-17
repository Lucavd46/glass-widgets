# Autorisations et intégrations

Chaque autorisation est demandée au moment où une fonction en a besoin. Un refus ne fait jamais planter l'appli : le widget affiche un message et un bouton « Autoriser ».

## Autorisations déclarées

| Autorisation | Utilisée par | Sans elle |
|---|---|---|
| `INTERNET`, `ACCESS_NETWORK_STATE` | Météo, ICS, La Poste, GTFS, IA facultative | Données en cache, signalées comme anciennes |
| `ACCESS_COARSE_LOCATION` | Météo locale | Ville choisie à la main |
| `READ_CALENDAR` | Day Progress, Concert Radar, Night Mode, JARVIS, Builder | Section agenda absente + message |
| `POST_NOTIFICATIONS` | Focus, minuteur, rappels, briefing, colis | Rien n'est notifié, l'état reste visible dans le widget |
| `RECEIVE_BOOT_COMPLETED` | Replanification après redémarrage | — |
| `BLUETOOTH_CONNECT` | Battery Hub (accessoires connectés, sans scan) | Téléphone seul |
| `SYSTEM_ALERT_WINDOW` | Bulle flottante facultative (Dynamic Activity) | Bulle désactivée |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE` | Garder la bulle visible | — |
| `WRITE_SETTINGS` (réglage spécial) | Luminosité dans Quick Control | Tuile « Autoriser » |
| `CALL_PHONE` | Appel direct d'un favori, si l'option est activée | Clavier pré-rempli (`ACTION_DIAL`), par défaut |
| Accès aux notifications (service d'écoute) | Music Glass, Dynamic Activity | Message « Autoriser » |

Ne sont **pas** demandées : contacts (sélection ponctuelle via le sélecteur système), stockage (sélecteur de photos), micro (reconnaissance vocale par l'activité système), alarmes exactes, liste de toutes les applis (requêtes `<queries>` ciblées).

## Intégrations externes

| Service | Usage | Clé | Statut |
|---|---|---|---|
| Open-Meteo | Météo | Aucune | Intégrée, testée avec un faux serveur |
| La Poste Suivi v2 | Suivi Colissimo / Chronopost | `X-Okapi-Key`, saisie dans l'écran Parcel Tracker (stockée chiffrée) | Intégrée, **non appelée en réel** (pas de clé) |
| GTFS / GTFS-RT | Horaires Stan (théoriques + temps réel) | Aucune, URL à coller depuis transport.data.gouv.fr | Intégrée, testée sur un mini-réseau fictif |
| ICS (ADE, Celcat, calendriers de sorties) | Smart Campus, Drop Radar | Aucune | Intégrée |
| Anthropic Messages ou API compatible OpenAI | Questions libres de JARVIS uniquement | Clé API, saisie dans l'écran JARVIS | Facultative, **non appelée en réel** |
| Reconnaissance vocale et synthèse vocale système | JARVIS | Aucune | Dépend des services installés |
| DRIPR | Dressing, tenue du jour | — | Échange par fichier JSON, port prêt pour un connecteur direct |

Les clés sont chiffrées avec une clé Android Keystore (`SecretStore`) et ne sortent jamais de l'appareil, sauf vers le service concerné.
