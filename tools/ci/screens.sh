#!/usr/bin/env bash
# Walks through the soso tv screens with remote control keys and takes a picture at each stop.
set -euo pipefail

package=tv.soso.player
out="${SHOTS:?}"
mkdir -p "$out"

press() { for key in "$@"; do adb shell input keyevent "$key"; sleep 0.4; done; }
shot() { sleep 1; adb exec-out screencap -p > "$out/$1.png"; }

adb shell am force-stop "$package"
adb shell wm size 1920x1080
adb shell wm density 320
adb shell settings put system time_12_24 24
adb logcat -b crash -c
adb shell am start -W -n "$package/tv.own.owntv.soso.SampleScreensActivity"
sleep 4
# The emulator starts in touch mode, where nothing has focus: the first key only leaves it.
press DPAD_UP
shot 01-accueil
press DPAD_RIGHT
shot 02-accueil-films
press DPAD_LEFT DPAD_DOWN DPAD_RIGHT
shot 03-reprendre
press DPAD_UP DPAD_CENTER
sleep 1
shot 04-direct
press DPAD_DOWN DPAD_CENTER
sleep 1
press DPAD_DOWN DPAD_DOWN
shot 05-chaines
press DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT
shot 06-qualite
press DPAD_CENTER DPAD_UP DPAD_LEFT DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN
shot 07-tous-les-bouquets
press DPAD_CENTER
sleep 1
shot 08-regions
press DPAD_DOWN DPAD_CENTER
sleep 1
shot 09-maghreb
press DPAD_DOWN DPAD_CENTER
sleep 1
shot 10-algerie
press BACK BACK
shot 11-retour
press BACK BACK
shot 12-retour-accueil
press DPAD_RIGHT DPAD_CENTER
sleep 2
shot 13-films
press DPAD_RIGHT DPAD_RIGHT DPAD_DOWN DPAD_DOWN
shot 14-films-grille
press BACK DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN
shot 15-films-categorie
press DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_RIGHT DPAD_CENTER
sleep 2
shot 16-fiche-film
press BACK
shot 17-films-retour
press BACK BACK DPAD_RIGHT DPAD_CENTER
sleep 1
press DPAD_RIGHT DPAD_RIGHT DPAD_CENTER
sleep 2
shot 18-fiche-serie
press DPAD_DOWN DPAD_RIGHT
shot 19-episodes
press DPAD_UP DPAD_RIGHT DPAD_CENTER
sleep 1
shot 20-saison
press BACK BACK BACK DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_CENTER
sleep 1
shot 21-reglages
press DPAD_DOWN DPAD_DOWN DPAD_CENTER DPAD_DOWN DPAD_DOWN DPAD_CENTER
shot 22-reglages-qualite
press DPAD_UP DPAD_CENTER DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_CENTER
shot 23-premiere-page
press BACK DPAD_DOWN DPAD_DOWN DPAD_CENTER
sleep 1
shot 24-telephone
press BACK DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN
shot 25-reglages-fin

crash=$(adb logcat -b crash -d)
if grep -Fq "$package" <<< "$crash"; then
    echo "$crash" >&2
    exit 1
fi
