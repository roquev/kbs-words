# KBS Messages

Messagerie SMS pour Android 8 et plus, créée pour KOFFI BROU SYLVESTRE.

- Compiler : ouvrir ce dossier dans Android Studio puis Build > Build APK, ou lancer `./gradlew assembleRelease`.
- L'APK se trouve ensuite dans `app/build/outputs/apk/release/`.
- Interface : `app/src/main/assets/`. Partie téléphone : `app/src/main/java/ci/kbs/messages/`.
- La clé de signature n'est pas dans ce dépôt : indiquez son chemin dans `KBS_KEY` et son mot de passe dans `KBS_PASS`.

Limites de la version 1.0 : les MMS ne sont pas téléchargés, et la boîte privée masque les conversations dans KBS Messages sans les chiffrer.
