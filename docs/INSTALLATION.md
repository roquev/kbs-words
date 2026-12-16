# Installer sur un téléphone Android (7.0 ou plus récent)

1. Sur le téléphone, ouvrir dans le navigateur la page des versions du dépôt
   (`https://github.com/roquev/kbs-words/releases`), connecté au compte propriétaire : le dépôt est privé.
2. Sous la version la plus récente, télécharger `KBS_WORDS_EMPIRE_DES_MOTS.apk`, puis l'ouvrir.
3. Android demande d'autoriser l'installation depuis cette application : accepter pour celle-ci seulement.
4. Toucher **Installer**. Play Protect peut avertir que l'application est inconnue : c'est attendu
   pour un fichier qui ne vient pas du Play Store.

Le premier accès au dictionnaire d'une langue le décompresse (prévoir environ 100 Mo libres au total).

## Mises à jour

Une mise à jour ne s'installe par-dessus l'ancienne que si elle est signée avec la même clé.
Sans clé de production (voir SIGNATURE.md), la construction GitHub conserve une clé d'essai dans son
cache ; GitHub l'efface après 7 jours sans utilisation. Si Android refuse la mise à jour :
exporter alors les données (Paramètres → Exporter), désinstaller, installer, puis restaurer.
