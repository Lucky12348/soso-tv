# soso tv

Lecteur Xtream pour Google TV et Android TV, pensé pour la télécommande : seulement
tes langues, une seule ligne par chaîne, et les chaînes rangées par région puis par pays.

L'appli ne contient aucune chaîne ni aucun contenu. Chacun y ajoute sa propre source.

## Construire l'appli

Chaque envoi sur GitHub fabrique deux APK, à télécharger dans l'onglet **Actions** :

- `soso-tv-streamer.apk` pour un boîtier Google TV ou Android TV
- `soso-tv-emulateur.apk` pour l'émulateur d'Android Studio

En local, ouvre le dossier dans Android Studio, ou lance `./gradlew assembleStandardDebug`
(JDK 25).

## À ne jamais envoyer ici

Ce dépôt est public. N'y mets jamais l'adresse de ta source, tes identifiants, ni la
liste de tes chaînes.

## Origine et licence

soso tv est une version modifiée d'[OwnTV](https://github.com/ahXN00/OwnTV) (commit
`0600303`), commencée le 31 décembre 2026. Elle utilise aussi
[OwnTV_Core](https://github.com/ahXN00/OwnTV_Core). soso tv n'est pas liée à leur auteur.

Le tout est sous licence [GPLv3](LICENSE). Le README d'origine est dans
[docs/README-OwnTV.md](docs/README-OwnTV.md).
