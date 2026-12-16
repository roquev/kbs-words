# Installer sur un téléphone Android (7.0 ou plus récent)

1. Télécharger l'archive produite (voir COMPILATION.md) et l'ouvrir avec le gestionnaire de fichiers.
2. Toucher `KBS_WORDS_EMPIRE_DES_MOTS.apk`.
3. Android demande d'autoriser l'installation depuis cette application : accepter pour celle-ci seulement.
4. Toucher **Installer**. Play Protect peut avertir que l'application est inconnue : c'est attendu
   pour un fichier qui ne vient pas du Play Store.

Le premier accès au dictionnaire d'une langue le décompresse (prévoir environ 100 Mo libres au total).

## Mises à jour

Une mise à jour ne s'installe par-dessus l'ancienne que si elle est signée avec la même clé.
Sans clé de production (voir SIGNATURE.md), la clé peut changer d'une construction à l'autre :
exporter alors les données (Paramètres → Exporter), désinstaller, installer, puis restaurer.
