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
    # The emulator starts in touch mode, where nothing has focus: the first key only leaves it.
    press("UP")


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
press("DOWN", "CENTER")
shot("chaine-depuis-accueil", 7)
press("BACK")
time.sleep(5)
press("BACK") if "TF1" not in page() else None
time.sleep(2)
expect("TF1", "retour de la chaîne ouverte à l'accueil")
shot("retour-depuis-accueil")
press("BACK", "BACK", "UP")
time.sleep(1)

# Films.
press("RIGHT", "CENTER")
time.sleep(4)
shot("films")
press("DOWN", "DOWN")
shot("films-lignes", 2)
press("UP", "UP", "RIGHT", "CENTER")
shot("films-onglet", 2)
press("DOWN", "DOWN", "CENTER")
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

home("LEFT", "CENTER")
expect("Chaîne, film ou série", "recherche")
write("orbite")
shot("recherche", 3)
press("BACK")

home("LEFT", "LEFT", "CENTER")
expect("Ma source", "réglages")
shot("reglages")
press("DOWN", "DOWN", "CENTER")
shot("profils", 2)
press("DOWN", "CENTER")
shot("profil-nouveau", 2)
press("BACK", "BACK", "UP", "CENTER")
shot("telephone", 3)
press("BACK", *["DOWN"] * 12, wait=0.2)
shot("reglages-plus-bas")
press(*["DOWN"] * 25, wait=0.2)
shot("reglages-fin")

home("DOWN", "RIGHT")
shot("accueil-cartes")
home("BACK")
shot("quitter")

end()
