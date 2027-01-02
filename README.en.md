# soso tv

[Français](README.md)

A TV player for Google TV and Android TV: your countries first, one line per channel, the next matches, and everything can be set up from your phone.

| Home | Movies | Phone |
| --- | --- | --- |
| ![Home screen](docs/images/en/home.jpg) | ![Movie list](docs/images/en/movies.jpg) | ![QR code for the phone](docs/images/en/phone.jpg) |

## Install

1. Download the `.apk` file of the [latest version](https://github.com/Lucky12348/soso-tv/releases/latest).
2. Open it on your TV and allow the installation.
3. Add your source, on the TV or from your phone: Xtream, M3U list, Stalker portal or Jellyfin.

The app follows the language of the TV: French on a French TV, English on the others. You can also choose it in Settings.

The app contains no channels and no movies. It is up to you to add a source you have the right to use.

## Build

`./gradlew assembleStandardDebug` with JDK 25, or open the folder in Android Studio. What is new is in [CHANGELOG.md](CHANGELOG.md), in French.

## License

soso tv is a modified version of [OwnTV](https://github.com/ahXN00/OwnTV) 5.2.3, started on December 31, 2026, and is not affiliated with its author. The code is under the [GPLv3](LICENSE) license. Fonts and flags have [their own licenses](licenses). Channel logos come from [tv-logos](https://github.com/tv-logo/tv-logos) and belong to their owners. The match calendar comes from ESPN, and episode dates from [TVmaze](https://www.tvmaze.com) (CC BY-SA). Online subtitles come from [SubDL](https://subdl.com).

## Who did what

![Claude and GitHub ask "Are you sure?", the person sitting answers "Yes"](docs/images/meme.png)

*This project was written from A to Z by Claude.*
