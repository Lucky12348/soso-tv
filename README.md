# soso tv

[English](README.en.md)

Un lecteur de télé pour Google TV et Android TV : tes pays d'abord, une ligne par chaîne, les prochains matchs, et tout se règle depuis ton téléphone.

| Accueil | Films | Téléphone |
| --- | --- | --- |
| ![Écran d'accueil](docs/images/accueil.jpg) | ![Liste des films](docs/images/films.jpg) | ![QR code pour le téléphone](docs/images/telephone.jpg) |

## Installer

1. Télécharge le fichier `.apk` de la [dernière version](https://github.com/Lucky12348/soso-tv/releases/latest).
2. Ouvre-le sur ta télé et autorise l'installation.
3. Ajoute ta source, sur la télé ou depuis ton téléphone : Xtream, liste M3U, portail Stalker ou Jellyfin.

L'appli ne contient aucune chaîne ni aucun film. À toi d'y ajouter une source que tu as le droit d'utiliser.

## Construire

`./gradlew assembleStandardDebug` avec le JDK 25, ou ouvre le dossier dans Android Studio. Les nouveautés sont dans [CHANGELOG.md](CHANGELOG.md).

## Licence

soso tv est une version modifiée d'[OwnTV](https://github.com/ahXN00/OwnTV) 5.2.3, commencée le 31 décembre 2026, et n'est pas liée à son auteur. Le code est sous licence [GPLv3](LICENSE). Les polices et les drapeaux ont [leurs propres licences](licenses). Les logos des chaînes viennent de [tv-logos](https://github.com/tv-logo/tv-logos) et appartiennent à leurs propriétaires. Le calendrier des matchs vient d'ESPN, et les dates des épisodes de [TVmaze](https://www.tvmaze.com) (CC BY-SA). Les sous-titres en ligne viennent de [SubDL](https://subdl.com).

## Qui a fait quoi

![Claude et GitHub demandent « Are you sure? », la personne assise répond « Yes »](docs/images/meme.png)

*Ce projet a été écrit de A à Z par Claude.*
