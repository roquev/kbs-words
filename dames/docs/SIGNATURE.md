# Signature de l'application

## Version d'essai (actuelle)
Faute de clé de production, la compilation crée une clé d'essai, gardée dans le cache GitHub Actions
(effacé après 7 jours sans compilation). Si elle change, il faut désinstaller avant de réinstaller.
**Ne pas publier sur le Play Store avec cette clé.**

## Clé de production (à faire par le propriétaire, sur son ordinateur)
```bash
keytool -genkeypair -v -keystore kbs-production.jks -alias kbs -keyalg RSA -keysize 4096 -validity 10950
```
- Choisir un mot de passe long, le noter hors de l'ordinateur.
- Garder **deux copies** du fichier `.jks` sur des supports distincts. Perdue, la clé ne se remplace pas.
- Ne jamais mettre la clé ni son mot de passe dans le dépôt, un message ou le code.
- Dans GitHub : Settings → Secrets and variables → Actions, créer `KBS_KEYSTORE_BASE64`
  (contenu de `base64 -w0 kbs-production.jks`), `KBS_KEYSTORE_PASSWORD`, `KBS_KEY_ALIAS`
  et `KBS_KEY_PASSWORD`. La compilation suivante signe avec cette clé.
