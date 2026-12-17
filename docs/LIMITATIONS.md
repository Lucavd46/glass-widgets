# Limitations connues

## Vérification

- **Rien n'a encore tourné sur un émulateur ni sur le Galaxy A56.** L'environnement de développement n'a pas de virtualisation matérielle (pas de KVM). Les tests instrumentés et les tests visuels ADB sont écrits et compilés, mais **non exécutés**. Lancez `tests-visuels.bat` pour les exécuter.
- Les rendus de widgets ont été produits par Robolectric (moteur graphique natif). Ils ressemblent au rendu réel sans le garantir : par exemple, la batterie y apparaît « illisible » et les dates sont en anglais, deux artefacts de l'environnement de test.
- Les API réelles (La Poste, IA, flux GTFS Stan) n'ont été testées qu'avec un faux serveur, faute de clés et d'accès réseau.
- Il n'y a pas d'APK release signée, car aucune clé de signature n'existe. L'APK release fournie n'est pas signée et ne peut pas s'installer telle quelle.

## Système Android / One UI

- Les alarmes sont inexactes (pas de `SCHEDULE_EXACT_ALARM`). En veille profonde, une fin de minuteur, un rappel ou le briefing peut arriver quelques minutes en retard, mais les décomptes affichés restent justes.
- One UI peut endormir l'appli : ajoutez-la aux « Applis jamais en veille » (voir le guide Samsung).
- Une APK installée hors Play Store doit d'abord « Autoriser les paramètres restreints » avant l'accès aux notifications.
- Quick Control : depuis Android 10, l'activation directe du Wi-Fi et du Bluetooth est interdite, l'appli ouvre donc le panneau système. Le volume ne règle que la musique.
- Le flou d'arrière-plan réel derrière un widget est impossible : l'effet verre est simulé par un bitmap.

## Par widget

- **Battery Hub** : le niveau des écouteurs Bluetooth utilise une API cachée. Les Galaxy Buds passent souvent par Galaxy Wearable et peuvent afficher « niveau non exposé ».
- **Music Glass** : la barre de progression avance à chaque événement de lecture, pas chaque seconde.
- **Dynamic Activity** : la bulle se place par boutons (Haut / Milieu / Bas), pas au doigt.
- **Focus** : un seul minuteur pour toute l'appli, pas un par instance.
- **Day Progress** : le pourcentage se met à jour toutes les 30 minutes, ou quand l'appli est ouverte.
- **Memories** : rotation toutes les 15 minutes au minimum (limite de WorkManager).
- **Smart Transport** : l'URL GTFS de Stan n'est pas pré-remplie, il faut la coller depuis transport.data.gouv.fr. Sur un gros réseau, l'ajout d'un arrêt favori peut prendre plusieurs secondes.
- **Smart Campus / Drop Radar (ICS)** : les répétitions mensuelles complexes (« 2e mardi », BYSETPOS, BYMONTHDAY) ne sont pas gérées.
- **JARVIS** : les commandes vocales suivent des règles fixes. Une question libre exige une clé d'IA.
- **DRIPR Daily** : la synchronisation avec l'appli DRIPR se fait par fichier. Le connecteur direct reste à écrire quand DRIPR exposera une interface.
- **Night Mode** : la liste des applis musicales est figée (10 applis connues).
- **Concert Radar** : l'artiste et le type sont devinés depuis le titre de l'agenda et restent modifiables.

## Code

- Les textes de certains widgets (DRIPR, Sneakers, Drops, Concert, Night, JARVIS, Campus, Parcel, Transport) sont écrits en dur en français dans le code Kotlin, sans fichier `strings.xml`. L'appli n'est donc pas traduisible en l'état pour ces écrans.
