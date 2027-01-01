"""Uses the app on the simulated television the way someone would, with the keys of a remote control.

A made-up source (fake_source.py) is added by hand, a channel, a film and an episode are played, and Back is
pressed from everywhere. Each step leaves a picture. What has to be on screen is checked where it is written
by the app itself; a step that fails is told at the end, after all the pictures.
"""
import os
import re
import subprocess
import sys
import time

PACKAGE = "tv.soso.player"
OUT = os.environ["SHOTS"]
os.makedirs(OUT, exist_ok=True)
failed = []
count = 0


def adb(*args, **more):
    return subprocess.run(["adb", *args], capture_output=True, timeout=60, **more).stdout


def end(problem=None):
    if problem:
        print(adb("logcat", "-b", "crash", "-d").decode(errors="replace"))
        failed.append(problem)
    if failed:
        sys.exit("Failed: " + ", ".join(failed))
    sys.exit()


def press(*keys, wait=0.35):
    for key in keys:
        adb("shell", "input", "keyevent", key if key in ("BACK", "MEDIA_PLAY_PAUSE", "CHANNEL_UP") else "DPAD_" + key)
        time.sleep(wait)


def hold():
    """A long press on OK."""
    adb("shell", "input", "keyevent", "--longpress", "DPAD_CENTER")
    time.sleep(0.8)


def write(text):
    adb("shell", "input", "text", text)
    time.sleep(0.6)


def shot(name, wait=1.0):
    global count
    count += 1
    # Nothing after a crash is worth looking at: the keys would go to another app.
    if not adb("shell", "pidof", PACKAGE).strip() or b"FATAL EXCEPTION" in adb("logcat", "-b", "crash", "-d"):
        end("crash before " + name)
    time.sleep(wait)
    with open(f"{OUT}/{count:02d}-{name}.png", "wb") as f:
        f.write(adb("exec-out", "screencap", "-p"))


def page():
    """Every text and description on screen. Empty while a picture that moves keeps the page busy."""
    for _ in range(2):
        adb("shell", "rm", "-f", "/sdcard/page.xml")
        adb("shell", "uiautomator", "dump", "/sdcard/page.xml")
        xml = adb("shell", "cat", "/sdcard/page.xml").decode(errors="replace")
        if "<hierarchy" in xml:
            return " | ".join(x for x in re.findall(r'(?:text|content-desc)="([^"]+)"', xml))
    return ""


def expect(text, step):
    seen = page()
    ok = text.lower() in seen.lower()
    print(("OK  " if ok else "KO  ") + f"{step}: {text!r}" + ("" if ok else f" not in: {seen[:600]}"), flush=True)
    if not ok:
        failed.append(step)
        shot("ko-" + re.sub(r"\W+", "-", step), 0)


def wait_for(text, step, seconds):
    end = time.time() + seconds
    while time.time() < end:
        if text.lower() in page().lower():
            print(f"OK  {step}", flush=True)
            return
        time.sleep(2)
    expect(text, step)


def start():
    adb("shell", "am", "start", "-W", "-n", f"{PACKAGE}/tv.own.owntv.MainActivity")
    time.sleep(6)
    # The emulator starts in touch mode, where nothing has focus: the first key may only leave it.
    press("UP", "UP", "DOWN")


adb("shell", "wm", "size", "1920x1080")
adb("shell", "wm", "density", "320")
adb("shell", "settings", "put", "system", "time_12_24", "24")
adb("shell", "pm", "clear", PACKAGE)
adb("logcat", "-b", "crash", "-c")
start()

# The source, typed with the remote control.
expect("Avec mon téléphone", "bienvenue")
shot("bienvenue")
press("RIGHT", "CENTER")
time.sleep(2)
expect("Adresse du serveur", "ajout de la source")
shot("source")
press("CENTER")
expect("Adresse de la liste", "liste M3U")
shot("source-m3u")
press("CENTER")
expect("Adresse MAC", "portail Stalker")
press("CENTER")
expect("Jellyfin", "serveur Jellyfin")
press("CENTER", "DOWN", "CENTER")
write("10.0.2.2:8000")
shot("source-clavier")
press("BACK", "DOWN", "CENTER")
write("essai")
press("BACK", "DOWN", "CENTER")
write("essai")
press("BACK", "DOWN", "CENTER")
shot("source-en-cours", 1.5)
wait_for("Ta source est prête", "source prête", 120)
shot("source-prete")
if failed:
    end()
press("CENTER")
time.sleep(3)
expect("Direct", "accueil après la source")
shot("accueil-neuf")

# Direct.
press("CENTER")
time.sleep(3)
shot("direct")
press("DOWN", "CENTER")
time.sleep(2)
expect("TF1", "chaînes de France")
press("DOWN")
shot("chaines", 4)
press("CENTER")
shot("chaine", 7)
press("CENTER")
shot("chaine-barre")
press("RIGHT", "CENTER")
shot("chaine-menu")
press("BACK")
time.sleep(1)
press("LEFT")
shot("chaine-liste", 2)
press("DOWN", "DOWN")
shot("chaine-liste-plus-bas")
press("LEFT")
shot("chaine-bouquets")
press("BACK")
press("UP")
shot("chaine-suivante", 6)
time.sleep(5)
press("BACK")
time.sleep(2)
expect("France", "retour de la chaîne")
shot("retour-chaine", 3)
press("BACK", "BACK")
time.sleep(1)
shot("accueil-reprise", 2)

# The channel again, from the home page this time: Back lands on the list that holds it.
press("DOWN")
shot("accueil-ouvert", 1.5)
press("CENTER")
shot("chaine-depuis-accueil", 7)
press("BACK")
time.sleep(5)
press("BACK") if "TF1" not in page() else None
time.sleep(2)
expect("TF1", "retour de la chaîne ouverte à l'accueil")
shot("retour-depuis-accueil")
press("BACK", "BACK", "UP")
time.sleep(1)

# Everything the source has, by region and by country.
press("CENTER")
time.sleep(2)
press(*["DOWN"] * 12, "CENTER")
time.sleep(2)
expect("Asie et Océanie", "régions")
shot("regions")
press("CENTER")
time.sleep(1)
expect("Royaume-Uni", "pays d'Europe")
shot("pays")
press("BACK", "BACK", "BACK")
time.sleep(1)

# Films.
press("RIGHT", "CENTER")
shot("films-attente", 0)
wait_for("Nouveautés", "films rangés", 60)
shot("films")
press("DOWN", "DOWN")
shot("films-lignes", 2)
press("UP", "UP", "CENTER")
expect("Monde arabe", "pays des films")
shot("films-pays")
press("BACK", "LEFT", "CENTER")
time.sleep(1)
press("RIGHT", "RIGHT")
shot("films-clavier")
write("orbite")
time.sleep(2)
expect("L'Orbite", "recherche d'un film")
shot("films-recherche")
press(*["RIGHT"] * 4)
shot("films-trouves")
press("BACK", "BACK", "RIGHT", "RIGHT", "CENTER")
shot("films-genres", 2)
press("RIGHT", "CENTER")
shot("films-un-genre", 2)
press("CENTER")
shot("film-fiche", 4)
press("CENTER")
shot("film", 9)
press("DOWN")
shot("film-barre", 0.5)
press("RIGHT", "RIGHT", "CENTER")
shot("film-pistes", 0.5)
press("BACK")
press("RIGHT", "RIGHT", wait=0.8)
shot("film-avance", 1)
time.sleep(12)
press("BACK")
time.sleep(1)
press("BACK") if not page() else None
shot("film-retour", 3)
press("CENTER")
shot("film-reprise", 9)
press("BACK")
time.sleep(1)
press("BACK") if not page() else None
press("BACK")
shot("films-retour", 2)
hold()
expect("Retirer de Reprendre", "menu d'un film commencé")
shot("film-options")
press("BACK")

# What is next opens from the home page, always started the same way.
def home(*keys):
    adb("shell", "am", "force-stop", PACKAGE)
    start()
    press(*keys)
    time.sleep(3)


home("RIGHT", "RIGHT", "CENTER")
expect("Séries", "séries")
shot("series")
press("DOWN", "CENTER")
shot("serie-fiche", 5)
press("CENTER")
shot("episode", 9)
press("DOWN")
shot("episode-barre", 0.5)
press("RIGHT", "RIGHT", "CENTER", wait=0.5)
shot("episode-suivant", 7)
press("BACK")
time.sleep(1)
press("BACK") if not page() else None
shot("serie-retour", 3)

home("LEFT", "LEFT", "CENTER")
expect("Chaîne, film ou série", "recherche")
write("orbite")
shot("recherche", 3)
press("BACK")

# The matches come from the real calendar: what is on screen changes from day to day.
home("LEFT")
shot("accueil-matchs")
press("CENTER")
time.sleep(12)
expect("Compétitions", "matchs")
shot("matchs", 3)
press("DOWN", "DOWN", "DOWN")
shot("matchs-plus-bas", 3)
press("CENTER")
shot("matchs-rappel", 1)
press("RIGHT")
shot("matchs-chaines", 1)
press("LEFT")
press(*["UP"] * 6, "RIGHT")
shot("competitions", 20)
press("DOWN", "RIGHT")
shot("competitions-date")
press("DOWN", "DOWN")
shot("competitions-plus-bas")
press("UP", "UP", "LEFT", "CENTER")
shot("competition-matchs", 3)
press("BACK", "BACK", "BACK")
time.sleep(1)

# The time of a reminder cannot be waited for: it is moved to now.
adb("root")
time.sleep(4)
adb("wait-for-device")
adb("shell", "am", "force-stop", PACKAGE)
soon = int(time.time() * 1000) + 240_000
for base in adb("shell", "ls", f"/data/data/{PACKAGE}/databases/").decode().split():
    if base.endswith((".db", "owntv")) or "." not in base:
        print(base, adb("shell", f"sqlite3 /data/data/{PACKAGE}/databases/{base} 'UPDATE programme_reminders SET startMs={soon}, stopMs={soon + 7_200_000}; SELECT title FROM programme_reminders;'").decode(errors="replace"), flush=True)
start()
time.sleep(8)
shot("rappel")
press("RIGHT", "CENTER")
shot("rappel-ferme")

home("UP")
shot("accueil-reglages")
press("CENTER")
time.sleep(2)
expect("Ma source et téléphone", "réglages")
shot("reglages")
press("CENTER")
expect("Ce que tu verras dans Direct", "réglages de Direct")
shot("reglages-direct")
press(*["DOWN"] * 9, "CENTER")
time.sleep(1)
expect("Europe", "ajout d'un pays")
press("CENTER")
shot("reglages-pays")
press(*["DOWN"] * 2, "CENTER")
shot("reglages-pays-choisi")
press("BACK", "BACK")
shot("reglages-direct-apres")
press("DOWN", "DOWN")
shot("reglages-apercu")
press("BACK", "DOWN", "CENTER")
shot("reglages-films", 2)
press("CENTER")
shot("reglages-films-pays")
press("BACK", "BACK", "DOWN", "DOWN", "CENTER")
expect("Ligue des champions", "réglages des matchs")
shot("reglages-matchs")
press("BACK", "DOWN", "CENTER")
shot("reglages-image")
press(*["DOWN"] * 5, "CENTER")
expect("Des contours plus clairs", "image plus nette")
shot("reglages-nette")
press("BACK", "DOWN", "CENTER")
shot("profils", 2)
press("DOWN", "CENTER")
shot("profil-nouveau", 2)
press("BACK", "BACK", "DOWN", "CENTER", "DOWN", "CENTER")
shot("telephone", 3)
press("BACK", "BACK", "DOWN", "CENTER")
shot("reglages-appli")

home("DOWN")
shot("accueil-cartes")
hold()
expect("Retirer de Reprendre", "menu d'une reprise")
shot("accueil-menu")
press("DOWN", "DOWN", "CENTER")
shot("accueil-retire", 2)
press("DOWN", "DOWN")
shot("accueil-plus-bas", 1.5)
home("BACK")
shot("quitter")

# With the clearer picture turned on above: a channel, then a film.
home("CENTER", "DOWN", "CENTER")
press("DOWN", "CENTER")
shot("nette-chaine", 9)
home("RIGHT", "CENTER")
press("DOWN", "CENTER")
time.sleep(3)
press("CENTER")
shot("nette-film", 10)
print(adb("logcat", "-d", "-s", "SosoSharp").decode(errors="replace")[-1500:], flush=True)

# Another kind of source in place of the first.
home("UP", "CENTER")
press(*["DOWN"] * 6, "CENTER")
press("CENTER")
press(*["DOWN"] * 6, "CENTER")
press("RIGHT", "CENTER")
time.sleep(6)
expect("Type de source", "source retirée")
press("CENTER", "DOWN", "CENTER")
write("10.0.2.2:8000/liste.m3u")
press("BACK", "DOWN", "DOWN", "CENTER")
wait_for("Ta source est prête", "liste M3U prête", 60)
shot("source-m3u-prete")

end()
