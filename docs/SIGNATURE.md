# Clé de signature de production

La clé prouve que les mises à jour viennent bien de vous. **Perdue, elle ne se récupère pas.**
Elle ne doit jamais être ajoutée au dépôt, envoyée par messagerie ou collée dans une conversation.

## La créer (sur un ordinateur avec Java)

```bash
keytool -genkeypair -v -keystore kbs-release.jks -alias kbs -keyalg RSA -keysize 4096 -validity 10000
```

Choisir un mot de passe long et unique.

## La conserver

- Deux copies hors ligne du fichier `kbs-release.jks` (clé USB, disque) en deux lieux différents.
- Le mot de passe et l'alias dans un gestionnaire de mots de passe.

## La confier à GitHub Actions

Dépôt → *Settings* → *Secrets and variables* → *Actions* → *New repository secret* :

| Secret | Valeur |
|---|---|
| `KBS_KEYSTORE_BASE64` | résultat de `base64 -w0 kbs-release.jks` |
| `KBS_KEYSTORE_PASSWORD` | mot de passe du fichier |
| `KBS_KEY_ALIAS` | `kbs` |
| `KBS_KEY_PASSWORD` | mot de passe de la clé |

Le flux signe alors l'APK et l'AAB avec cette clé. Sans ces secrets, il utilise une clé d'essai,
créée une fois et gardée dans le cache GitHub (effacé après 7 jours sans utilisation) : suffisante
pour essayer le jeu, pas pour le publier. Passer de la clé d'essai à la clé de production oblige à
désinstaller l'application : exporter d'abord ses données.
