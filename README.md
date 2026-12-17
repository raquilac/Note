# Noté — scanner → ExpenseIt (Concur)

Un tap sur l'icône → le scanner s'ouvre → photo (recadrage/redressement auto) → le
ticket part tout seul vers `receipts@expenseit.com`. Historique local de 2 mois.

## Obtenir l'APK

### Option A — GitHub (sans rien installer)
1. Crée un dépôt **privé** sur github.com (ex. `note`).
2. Envoie-y le contenu de ce dossier (bouton « uploading an existing file » sur la page
   du dépôt, en glissant tout le dossier, y compris `.github`).
3. Onglet **Actions** → « Compiler l'APK » se lance (≈ 5 min).
4. Ouvre l'exécution terminée → section *Artifacts* → télécharge `Note-apk` (zip
   contenant `app-release.apk`).
5. Sur le téléphone : ouvre l'APK, autorise « installer des applis inconnues » pour
   ton navigateur / gestionnaire de fichiers.

> Si l'onglet Actions n'apparaît pas tout de suite : Actions → « I understand… enable ».
>
> Le dossier `.github` est caché sur Mac/Windows et peut ne pas partir avec le
> glisser-déposer. Si Actions ne propose rien : *Add file › Create new file*, nom
> `.github/workflows/build.yml`, et colle le contenu du fichier du même nom.

### Option B — Android Studio
Ouvrir le dossier, laisser Gradle synchroniser, Run ▶ sur le téléphone branché en USB.

Les mises à jour s'installent par-dessus (signature fixe `app/tickets.keystore`),
l'historique est conservé.

## Réglages au premier lancement

| Champ | Valeur |
|---|---|
| Adresse d'envoi | ton adresse Infomaniak, **vérifiée dans Concur** (Profil › Adresses e-mail) |
| Mot de passe | celui **de l'adresse mail** (idéalement un mot de passe dédié), pas celui du compte client Infomaniak |
| Destinataire | `receipts@expenseit.com` (par défaut) |
| Serveur / port | `mail.infomaniak.com` / `587` (par défaut ; `465` marche aussi) |
| Identifiant SMTP | vide (= adresse complète) |

« Tester l'envoi » envoie un mail **à toi-même**, pas à ExpenseIt.

Gmail possible aussi : serveur `smtp.gmail.com` + mot de passe d'application Google.

## Fonctionnement
- **Scanner un ticket** : appareil photo + recadrage automatique.
- **Importer un PDF** : choisis un ou plusieurs PDF/images dans le téléphone.
- **Partager › Noté** depuis n'importe quelle appli (pièce jointe Gmail/Infomaniak
  Mail, Fichiers, appli Hotels.com...) : le document est envoyé directement.
- Chaque fichier = un ticket = un e-mail séparé (ExpenseIt crée une dépense par reçu).
- 1 page → envoi du JPEG ; plusieurs pages (facture d'hôtel) → un seul PDF.
- Pas de réseau → mis en attente, envoyé automatiquement dès que ça revient
  (même app fermée).
- Historique : tickets **envoyés** effacés après ~2 mois ; les non envoyés ne sont
  jamais effacés automatiquement.
- Le mot de passe d'application est stocké dans les préférences privées de l'app
  (sauvegarde Android désactivée). Révocable à tout moment côté Google.
