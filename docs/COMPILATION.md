# Compiler l'application

## Sur GitHub (sans ordinateur)

1. Chaque envoi sur la branche `main` lance le flux **Construire KBS WORDS** (onglet *Actions*).
   On peut aussi le lancer à la main avec **Run workflow**.
2. Quand il est vert, ouvrir l'exécution et télécharger **KBS_WORDS_EMPIRE_DES_MOTS** en bas de page.
3. L'archive contient l'APK, l'AAB, la signature, la liste des permissions et les sommes SHA-256.
4. Si les essais sur Android 11 et 15 réussissent, l'APK est aussi publié dans les *Releases* du dépôt,
   d'où un téléphone peut le télécharger directement.

L'envoi d'une exécution consomme des minutes GitHub Actions du compte (dépôt privé).

## Sur un ordinateur

Prérequis : JDK 17, Android SDK (plateforme 36, build-tools 36.0.0), connexion au premier lancement.

```bash
./gradlew :engine:test            # tests du moteur
./gradlew :app:assembleRelease    # APK
./gradlew :app:bundleRelease      # AAB (Play Store)
```

APK : `app/build/outputs/apk/release/app-release.apk`.

## Reconstruire les dictionnaires (facultatif)

Les fichiers prêts sont déjà dans `app/src/main/assets`. Pour les refaire, cloner
LibreOffice/dictionaries, hermitdave/FrequencyWords, globalwordnet/english-wordnet et omwn/omw-data, puis :

```bash
python3 -I tools/build_lexicons.py --libreoffice DIR --frequency DIR --oewn DIR --omw DIR --out app/src/main/assets
for f in app/src/main/assets/dico/*.db; do gzip -9n "$f"; mv "$f.gz" "${f%.db}.dbz"; done
```
