# Installer GLASS Widgets sur un Samsung Galaxy A56 (One UI)

## 1. Installer l'APK

1. Copiez `GlassWidgets-debug.apk` sur le téléphone (câble USB, Google Drive, Quick Share…).
2. Ouvrez le fichier depuis l'application **Mes fichiers**.
3. One UI demande l'autorisation d'installer des applis inconnues : **Paramètres → Autoriser depuis cette source** pour Mes fichiers (ou l'appli utilisée), puis revenez et touchez **Installer**.
4. Si **Auto Blocker** (Paramètres → Sécurité et confidentialité → Auto Blocker) est activé, désactivez-le le temps de l'installation, sinon l'APK est refusée.
5. Play Protect peut afficher « Appli non vérifiée ». Touchez **Plus de détails → Installer quand même**.

La version debug s'appelle « GLASS Widgets » avec l'identifiant `com.glass.widgets.debug`. Elle peut cohabiter avec une future version release.

Par câble avec ADB (débogage USB activé dans Options de développement) :

```
adb install -r -g GlassWidgets-debug.apk
```

## 2. Ajouter un widget

- **Depuis l'appli** : Explorer → choisir un widget → **Ajouter à l'écran d'accueil**. One UI affiche une fenêtre de confirmation, touchez **Ajouter**.
- **Depuis l'écran d'accueil** : appui long sur une zone vide → **Widgets** → chercher « GLASS » → choisir le widget et le format → **Ajouter**.
- **Redimensionner** : appui long sur le widget → poignées bleues. La mise en page s'adapte aux formats 1×1 à 4×4.
- **Personnaliser une instance** : appui long → **Paramètres** (ou l'icône crayon), ce qui ouvre le Widget Studio de cette instance. On peut aussi passer par l'onglet Mes widgets de l'appli.

## 3. Réglages One UI importants

| Réglage | Où | Pourquoi |
|---|---|---|
| Batterie « Sans restriction » | Paramètres → Applications → GLASS Widgets → Batterie | Rafraîchissements, minuteurs et rappels fiables |
| Applis jamais en veille | Paramètres → Batterie → Limites d'utilisation en arrière-plan → Applis jamais en veille → ajouter GLASS Widgets | One UI met en veille les applis peu ouvertes, ce qui fige les widgets |
| Paramètres restreints | Paramètres → Applications → GLASS Widgets → ⋮ → **Autoriser les paramètres restreints** | Obligatoire pour une APK installée hors Play Store avant d'accorder l'accès aux notifications |
| Accès aux notifications | Paramètres → Notifications → Paramètres avancés → Accès aux notifications de l'appareil | Music Glass, Dynamic Activity |
| Modifier les paramètres système | Paramètres → Applications → GLASS Widgets → Modifier les paramètres système | Paliers de luminosité de Quick Control |
| Superposition | Paramètres → Applications → GLASS Widgets → Apparaître au-dessus | Bulle flottante facultative de Dynamic Activity |

Les autres autorisations (localisation approximative, agenda, notifications, appareils à proximité, téléphone) sont demandées dans l'appli au moment où une fonction en a besoin. **Paramètres → Autorisations** de l'appli les regroupe toutes.

## 4. Après une mise à jour ou un redémarrage

Les widgets, minuteurs, rappels et le briefing JARVIS sont replanifiés au démarrage du téléphone (`BOOT_COMPLETED`) et après une mise à jour de l'appli. Si un widget reste figé après un redémarrage, ouvrez l'appli une fois. Vérifiez aussi qu'elle figure dans « Applis jamais en veille ».

## 5. Désinstaller

Appui long sur l'icône → **Désinstaller**. Les widgets posés disparaissent de l'écran d'accueil.
