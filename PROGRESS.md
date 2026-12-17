# PROGRESS — GLASS Widgets

Dernière mise à jour : 17/12/2026.

## Terminé (code écrit, compilé, couvert par des tests exécutés)

- Socle : catalogue, configurations par instance (Room), préférences (DataStore), rendu verre des widgets, rafraîchissement fiable en session Glance, météo Open-Meteo avec cache hors ligne, stockage chiffré des clés, contrats entre fonctionnalités.
- 18 widgets fonctionnels avec écran de réglages et vraies données (pas de données fictives), plus le widget Personnalisé du Builder.
- Widget Studio : style par instance, aperçu en direct, annulation, modèles, image de fond.
- Widget Builder : éditeur sans code (glisser, redimensionner, boutons d'accessibilité), 5 modèles de départ, conversion en widget.
- Appli : onboarding, 5 onglets (Accueil, Explorer, Créer, Mes widgets, Paramètres), recherche, filtres, favoris, aperçus, galerie de modèles, ajout à l'écran d'accueil, duplication, export/import de thèmes, écran des autorisations, options d'accessibilité.
- Corrections visuelles issues des rendus : texte coupé en 1×1 et 4×1, contraste des boutons en style Clair, horloge tronquée, débordement de Dynamic Activity, barre de navigation.
- Scripts Windows : lancement automatique sur l'émulateur, tests visuels et automatisés via ADB avec rapport HTML.
- APK debug, APK de tests instrumentés, APK release (non signée).

## Préparé mais non exécuté

- Tests instrumentés (hébergement réel des widgets, redimensionnement, instances multiples, thème, navigation, persistance après redémarrage) : compilés, à lancer avec `tests-visuels.bat`.
- Tests visuels ADB (captures, texte agrandi, hors ligne, autorisations refusées, redémarrage) : écrits et vérifiés syntaxiquement, à lancer sur le PC.

## Reste à faire

- Exécuter `tests-visuels.bat` sur l'émulateur puis sur le Galaxy A56 (`-SansEmulateur`), et corriger ce qui en ressort.
- Créer une clé de signature pour produire l'APK release signée.
- Tester les API réelles avec de vraies clés (La Poste, IA) et l'URL GTFS de Stan.
- Connecteur direct avec l'appli DRIPR quand elle exposera une interface (port `DriprSyncPort` prêt).
- Déplacer les textes codés en dur vers `strings.xml`.

Voir aussi [docs/LIMITATIONS.md](docs/LIMITATIONS.md) et [docs/RAPPORT_TESTS.md](docs/RAPPORT_TESTS.md).
