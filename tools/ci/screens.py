"""Uses the app on the simulated television the way someone would, with the keys of a remote control.

The walk is cut in parts that run at the same time, each on its own television, with a made-up source
(fake_source.py): a for the source and Direct, b for films and series, c for the matches and the settings,
d for the app in English and its updates. Each step leaves a picture. What has to be on screen is checked where it is written
by the app itself; a step that fails is told at the end, after all the pictures.
"""
import hashlib
import json
import os
import re
import subprocess
import sys
import time

PACKAGE = "tv.soso.player"
OUT = os.environ["SHOTS"]
PART = sys.argv[1]
os.makedirs(OUT, exist_ok=True)
failed = []
count = 0


def adb(*args, **more):
    return subprocess.run(["adb", *args], capture_output=True, timeout=60, **more).stdout


def end(problem=None):
    if problem:
        print(adb("logcat", "-b", "crash", "-d").decode(errors="replace"))
        failed.append(problem)
    # The app is to show no notification of its own.
    told = adb("logcat", "-d", "-s", "SosoNotice").decode(errors="replace")
    print("notifications :", told, flush=True)
    if "Notice(" in told:
        failed.append("notification affichée")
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
    with open(f"{OUT}/{PART}{count:02d}-{name}.png", "wb") as f:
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


def home(*keys):
    adb("shell", "am", "force-stop", PACKAGE)
    start()
    press(*keys)
    time.sleep(3)


def choose_language(name):
    """What the settings keep. The simulated television speaks English."""
    saved = f"<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><string name=\"language\">{name}</string><string name=\"subdl_host\">http://10.0.2.2:8000/</string></map>"
    adb("shell", f"run-as {PACKAGE} sh -c 'mkdir -p shared_prefs && cat > shared_prefs/soso_tv.xml'", input=saved.encode())


def add_source(ready):
    """The Xtream source, typed with the remote control. The page that says welcome is on screen."""
    press("RIGHT", "CENTER")
    time.sleep(2)
    press("DOWN", "CENTER")
    write("10.0.2.2:8000")
    press("BACK", "DOWN", "CENTER")
    write("essai")
    press("BACK", "DOWN", "CENTER")
    write("essai")
    press("BACK", "DOWN", "CENTER")
    wait_for(ready, "source prête", 120)
    if failed:
        end()
    press("CENTER")
    time.sleep(3)


def source_and_direct():
    # The source, typed with the remote control, after a look at the other kinds.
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
    press("RIGHT")
    expect("Page 2 sur 2", "huit chaînes plus loin")
    shot("chaines-page")
    press("LEFT")
    expect("Page 1 sur 2", "huit chaînes plus haut")
    hold()
    expect("Ajouter aux favoris", "menu d'une chaîne")
    shot("chaines-menu")
    press("BACK")
    # Faster than anyone: the line chosen has to stay on screen.
    adb("shell", "input", "keyevent", *["DPAD_DOWN"] * 9)
    shot("chaines-vite", 1)
    adb("shell", "input", "keyevent", *["DPAD_UP"] * 9)
    # Down right after OK, while the channel opens.
    time.sleep(3)
    press("DOWN", wait=3)
    shot("chaine-avant")
    # Which one it is depends on how many of the fast keys the television took.
    chosen = lambda: page().split(" | Ensuite")[0].split(" | ")[-5:]
    before = chosen()
    adb("shell", "input", "keyevent", "DPAD_CENTER", "DPAD_DOWN", "DPAD_DOWN", "DPAD_DOWN")
    shot("chaine-vite", 9)
    press("BACK")
    wait_for("Page 1 sur 2", "retour à la liste après OK puis bas", 20)
    after = chosen()
    print("chaîne avant et après :", before, after, flush=True)
    named = {name for name in before if name.startswith(("France", "TF1", "Canal"))}
    if named and not named & set(after):
        failed.append("la chaîne choisie a changé")
    shot("chaine-vite-retour")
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
    press("DOWN", wait=1.5)
    shot("chaine-suivante", 0)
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
    press("BACK") if " sur 2" not in page() else None
    time.sleep(2)
    expect(" sur 2", "retour de la chaîne ouverte à l'accueil")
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
    press("DOWN", "CENTER")
    time.sleep(2)
    expect("MBC / Shahid", "bouquets arabes")
    shot("arabe")
    press("DOWN", "CENTER")
    time.sleep(2)
    expect("ROTANA", "Arabic Premium")
    shot("arabic-premium")
    press("BACK")
    press("DOWN", "CENTER")
    time.sleep(2)
    expect("MBC 1", "MBC et Shahid")
    shot("mbc-shahid", 4)
    press("BACK", "BACK")
    time.sleep(1)
    press("UP", "CENTER")
    time.sleep(1)
    expect("Royaume-Uni", "pays d'Europe")
    shot("pays")
    press("BACK", "BACK", "BACK")
    time.sleep(1)


def give_dates():
    """What TVmaze would answer for the made-up series: nine of ten episodes of its second season are out."""
    day = lambda n: time.strftime("%Y-%m-%d", time.gmtime(time.time() + n * 86_400))
    episodes = [(1, n, day(n - 200)) for n in range(1, 9)] + [(2, n, day((n - 10) * 7 + 2)) for n in range(1, 13)]
    answer = {"name": "La Route du Sel", "status": "Running", "soso_names": ["Bab El Qamar"], "_embedded": {"episodes": [
        {"season": s, "number": n, "airdate": d, "airstamp": d + "T18:00:00+00:00"} for s, n, d in episodes]}}
    name = hashlib.sha1("[La Route du Sel]/2026".encode()).hexdigest()
    adb("shell", f"run-as {PACKAGE} sh -c 'mkdir -p cache/broadcast && cat > cache/broadcast/{name}'", input=json.dumps(answer).encode())


def films_and_series():
    add_source("Ta source est prête")
    give_dates()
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

    # This film lasts 25 seconds: at its end the app goes back to its page by itself.
    press("RIGHT", "CENTER")
    time.sleep(4)
    press("CENTER")
    time.sleep(40)
    wait_for("Ajouter à ma liste", "retour à la fiche à la fin d'un film", 20)
    shot("film-fini")
    press("BACK")

    home("RIGHT", "RIGHT", "CENTER")
    expect("Séries", "séries")
    shot("series")
    press("DOWN", "CENTER")
    shot("serie-fiche", 5)
    expect("Prochain épisode", "dates de la série")
    press("DOWN", "RIGHT")
    shot("serie-saisons", 2)
    press("DOWN", *["RIGHT"] * 9)
    expect("pas encore sur ta source", "épisode qui manque")
    shot("serie-a-venir", 2)
    press("UP", "LEFT", "UP", "RIGHT", "RIGHT", "CENTER")
    expect("Choisis une version", "autres versions")
    shot("serie-versions")
    press("BACK")
    press("LEFT", "LEFT", "CENTER")
    shot("episode", 9)
    press("DOWN")
    shot("episode-barre", 0.5)
    press("RIGHT", "RIGHT", "CENTER", wait=0.5)
    shot("episode-suivant", 7)
    press("BACK")
    time.sleep(1)
    press("BACK") if not page() else None
    shot("serie-retour", 3)

    # Back from a search opened over the countries.
    home("RIGHT", "RIGHT", "CENTER")
    time.sleep(2)
    press("UP", "CENTER")
    expect("Monde arabe", "pays des séries")
    press(*["UP"] * 4, "LEFT", "CENTER")
    time.sleep(1)
    write("dar el qamar")
    time.sleep(3)
    shot("serie-decoupee-trouvee")
    press(*["RIGHT"] * 7, "CENTER")
    time.sleep(5)
    expect("Saison 3", "saisons réunies")
    expect("3 saisons", "nombre de saisons")
    shot("serie-reunie")
    for _ in range(6):
        press("BACK", wait=1.5)
        if "Matchs" in page():
            break
    expect("Matchs", "retour à l'accueil après la recherche")
    shot("recherche-quittee")

    # Subtitles: the key, then a series that is not in French.
    home("UP", "CENTER")
    press(*["DOWN"] * 4, "CENTER")
    press(*["DOWN"] * 3)
    shot("reglages-sous-titres")
    press("CENTER")
    time.sleep(1)
    press("CENTER")
    write("mauvaise-cle")
    press("BACK", "DOWN", "CENTER")
    time.sleep(3)
    expect("SubDL refuse cette clé", "mauvaise clé")
    press("UP", "CENTER")
    for _ in range(12):
        adb("shell", "input", "keyevent", "KEYCODE_DEL")
    write("cle-de-test-123")
    press("BACK", "DOWN", "CENTER")
    time.sleep(3)
    expect("Ta clé fonctionne", "clé acceptée")
    shot("sous-titres-cle")
    home("RIGHT", "RIGHT", "CENTER")
    time.sleep(2)
    press("UP", "LEFT", "CENTER")
    time.sleep(1)
    write("deniz")
    time.sleep(3)
    press(*["RIGHT"] * 7, "CENTER")
    time.sleep(8)
    expect("Français, trouvés en ligne", "sous-titres annoncés sur la fiche")
    shot("serie-sous-titres")
    press("RIGHT", "RIGHT", "RIGHT", "CENTER")
    expect("Sous-titres de cette série", "choix des sous-titres")
    press(*["DOWN"] * 8)
    shot("serie-sous-titres-choix")
    press("BACK")
    press("LEFT", "LEFT", "LEFT", "CENTER")
    shot("episode-sous-titre", 9)
    time.sleep(4)
    press("DOWN")
    press("RIGHT", "RIGHT", "RIGHT", "CENTER", wait=0.5)
    shot("episode-sous-titres-menu", 1)
    press(*["DOWN"] * 9, "CENTER", wait=0.5)
    shot("episode-autre-fichier", 5)
    press("UP", "RIGHT", "RIGHT", wait=0.5)
    shot("episode-decale", 1)
    press("BACK")
    press("DOWN")
    press("RIGHT", "RIGHT", "CENTER", wait=0.5)
    shot("episode-arabe", 12)
    press("BACK")
    time.sleep(1)
    press("BACK") if not page() else None

    # Nothing online for this one: the same series with Arabic in its picture opens in its place.
    home("RIGHT", "RIGHT", "CENTER")
    time.sleep(2)
    press("UP", "LEFT", "CENTER")
    time.sleep(1)
    write("kara")
    time.sleep(3)
    press(*["RIGHT"] * 7, "CENTER")
    time.sleep(12)
    expect("Mina Aswad", "version sous-titrée ouverte d'office")
    expect("Arabe, dans l'image", "sous-titres de l'image annoncés")
    shot("serie-version-arabe")
    press("CENTER")
    time.sleep(12)
    press("DOWN")
    press("RIGHT", "RIGHT", "RIGHT", "CENTER", wait=0.5)
    shot("episode-arabe-menu", 3)
    press(*["DOWN"] * 3, "CENTER", wait=0.5)
    shot("episode-arabe-cherche", 3)
    press("BACK")
    time.sleep(1)
    press("BACK")

    # Two listings with nothing in common, gathered by hand.
    home("RIGHT", "RIGHT", "CENTER")
    time.sleep(2)
    press("UP", "LEFT", "CENTER")
    time.sleep(1)
    write("deniz")
    time.sleep(3)
    press(*["RIGHT"] * 7, "CENTER")
    time.sleep(6)
    press("RIGHT", "RIGHT", "CENTER")
    time.sleep(1)
    expect("Réunir « Deniz Yolu » avec", "recherche d'une fiche à réunir")
    write("dar el")
    shot("serie-reunir", 3)
    press(*["RIGHT"] * 7, "CENTER")
    time.sleep(8)
    expect("Autres versions", "fiches réunies")
    shot("serie-reunie-main")
    press("RIGHT", "RIGHT", "CENTER")
    time.sleep(1)
    expect("Ne plus réunir", "choix entre les fiches réunies")
    shot("serie-reunie-choix")
    press("DOWN", "CENTER")
    time.sleep(6)
    expect("Dar El Qamar", "passage à la fiche réunie")

    home("LEFT", "LEFT", "CENTER")
    expect("Chaîne, film ou série", "recherche")
    write("orbite")
    shot("recherche", 3)
    press("BACK")

    home("DOWN")
    shot("accueil-cartes")
    hold()
    expect("Retirer de Reprendre", "menu d'une reprise")
    shot("accueil-menu")
    press("DOWN", "DOWN", "CENTER")
    shot("accueil-retire", 2)
    press("DOWN", "DOWN")
    shot("accueil-plus-bas", 1.5)


def matches_and_settings():
    add_source("Ta source est prête")
    home()
    wait_for("Ton abonnement se termine dans 20 jours", "alerte de fin d'abonnement", 30)
    shot("abonnement")
    press("CENTER")
    time.sleep(1)
    home()
    time.sleep(5)
    if "abonnement" in page():
        failed.append("alerte donnée deux fois")
    shot("abonnement-vu")

    # The matches come from the real calendar: what is on screen changes from day to day.
    home("LEFT")
    shot("accueil-matchs")
    press("CENTER")
    time.sleep(12)
    expect("Compétitions", "matchs")
    shot("matchs", 3)
    press("DOWN", "DOWN", "DOWN")
    shot("matchs-plus-bas", 3)
    # A reminder is for a match to come: those being played, or about to be, are passed by.
    downs = 3
    while downs < 60:
        seen = page()
        if "Me prévenir" in seen and not re.search(r"dans \d+ min", seen):
            break
        press("DOWN", "DOWN", wait=0.5)
        downs += 2
        time.sleep(1)
    press("CENTER")
    shot("matchs-rappel", 1)
    press("RIGHT")
    shot("matchs-chaines", 1)
    press("LEFT")
    press(*["UP"] * (downs + 3), "RIGHT")
    shot("competitions", 20)
    press("DOWN", "RIGHT")
    shot("competitions-date")
    press("DOWN", "DOWN")
    shot("competitions-plus-bas")
    press("UP", "UP", "LEFT", "CENTER")
    shot("competition-matchs", 3)
    press("BACK", "BACK", "BACK")
    time.sleep(1)

    # The time of a reminder cannot be waited for: it is moved to now, and doubled, to close one and watch the other.
    # The invented guide knows no real match: it gets this one, on TF1.
    adb("root")
    time.sleep(4)
    adb("wait-for-device")
    adb("shell", "am", "force-stop", PACKAGE)
    soon = int(time.time() * 1000) + 240_000
    same = "profileId, channelId, channelName, epgChannelId, title"
    orders = [
        "INSERT INTO epg_programmes (sourceId, epgChannelId, startMs, stopMs, title, contentHash) SELECT s.id, \"tf1.soso\", r.startMs, r.stopMs, r.title, 0 FROM sources s, programme_reminders r",
        f"UPDATE programme_reminders SET startMs={soon}, stopMs={soon + 7_200_000}",
        f"INSERT INTO programme_reminders ({same}, startMs, stopMs, leadMinutes, createdAt) SELECT {same}, {soon + 1000}, {soon + 7_201_000}, leadMinutes, createdAt FROM programme_reminders",
        "SELECT title FROM programme_reminders",
    ]
    print(adb("shell", f"sqlite3 /data/data/{PACKAGE}/databases/owntv.db '{'; '.join(orders)};' 2>&1").decode(errors="replace"), flush=True)
    start()
    time.sleep(8)
    shot("rappel")
    press("RIGHT", "CENTER")
    time.sleep(6)
    expect("Regarder sur TF1", "chaîne du match dans le rappel")
    shot("rappel-chaine")

    # A channel watched from a match leaves Direct alone.
    press("CENTER")
    shot("match-chaine", 8)
    for _ in range(6):
        press("BACK", wait=1.5)
        seen = page()
        if "Réglages" in seen and "Recherche" in seen:
            break
    press("CENTER")
    shot("direct-apres-match", 5)
    expect("Tous les bouquets", "Direct à sa première page après un match")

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
    press(*["DOWN"] * 6, "CENTER")
    expect("Des contours plus clairs", "image plus nette")
    shot("reglages-nette")
    press("BACK", "DOWN", "CENTER")
    shot("profils", 2)
    press("DOWN", "CENTER")
    shot("profil-nouveau", 2)
    press("BACK", "BACK", "DOWN", "CENTER")
    shot("reglages-source")
    press("DOWN", "DOWN")
    expect("Ton compte permet 2 écrans à la fois", "fin de l'abonnement dans les réglages")
    shot("reglages-abonnement")
    press("UP", "CENTER")
    shot("telephone", 3)
    press("BACK", "BACK", "DOWN", "CENTER")
    shot("reglages-appli")
    press(*["DOWN"] * 9)
    expect("aucune notification", "dernière notification")
    shot("reglages-notification")
    press("UP")
    expect("Aucun blocage", "journal des blocages")
    shot("reglages-blocage")

    home("BACK")
    shot("quitter")

    # With the clearer picture turned on above: a channel, then a film.
    home("CENTER", "DOWN", "CENTER")
    press("DOWN", "CENTER")
    shot("nette-chaine", 9)
    home("RIGHT", "CENTER")
    wait_for("Nouveautés", "films rangés", 60)
    press("DOWN", "CENTER")
    time.sleep(4)
    expect("Lire le film", "fiche du film")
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

    # The other language, from the settings: the app opens again by itself.
    home("UP", "CENTER")
    press(*["DOWN"] * 7, "CENTER")
    press(*["DOWN"] * 9, "UP", "UP")
    shot("reglages-langue")
    press("CENTER")
    wait_for("Movies", "appli en anglais", 30)
    shot("en-anglais")


def in_english():
    expect("With my phone", "welcome")
    shot("welcome")
    add_source("Your source is ready")
    expect("Movies", "home in English")
    press("LEFT", "LEFT", "CENTER")
    write("bbc")
    time.sleep(2)
    expect("BBC One", "a channel found")
    shot("search")
    press(*["RIGHT"] * 7, "CENTER")
    shot("channel", 8)
    press("CENTER")
    shot("channel-bar")
    home("RIGHT", "CENTER")
    wait_for("Action", "movies sorted", 60)
    press("DOWN", "RIGHT")
    shot("movies", 3)
    press("CENTER")
    shot("movie", 4)
    press("CENTER")
    time.sleep(25)
    press("DOWN")
    shot("movie-bar", 0.5)
    home("RIGHT", "RIGHT", "CENTER")
    press("DOWN", "CENTER")
    shot("series", 4)
    press("CENTER")
    time.sleep(20)
    home()
    shot("home")
    home("CENTER")
    shot("live")
    press("DOWN", "CENTER")
    shot("live-channels", 4)
    home("LEFT", "CENTER")
    time.sleep(12)
    shot("matches")
    press("UP", "UP", "RIGHT")
    shot("matches-dates", 15)
    home("UP", "CENTER")
    shot("settings")
    for n, name in enumerate(["live", "movies", "series", "matches", "picture", "profiles", "source", "app"]):
        press("CENTER", wait=0.8)
        shot(f"settings-{name}", 1)
        if name == "source":
            press("DOWN", "CENTER")
            shot("phone", 3)
            press("BACK")
        press("BACK", "DOWN")
    updates_itself()


def updates_itself():
    """A newer version that is already there takes its place as soon as the app is left, without a question."""
    newer = os.environ.get("NEWER")
    if not newer:
        return
    print(adb("push", newer, "/data/local/tmp/newer.apk").decode(), flush=True)
    adb("shell", f"run-as {PACKAGE} sh -c 'mkdir -p files/updates && cat /data/local/tmp/newer.apk > files/updates/soso-99.99.100.apk'")
    adb("shell", "appops", "set", PACKAGE, "REQUEST_INSTALL_PACKAGES", "allow")
    home()
    time.sleep(6)
    adb("shell", "input", "keyevent", "HOME")
    for _ in range(30):
        time.sleep(2)
        if b"versionCode=100000" in adb("shell", "dumpsys", "package", PACKAGE):
            print("OK  mise à jour sans question", flush=True)
            start()
            shot("updated", 3)
            return
    print(adb("logcat", "-d", "-s", "SosoUpdate", "PackageInstaller", "PackageManager").decode(errors="replace")[-3000:], flush=True)
    failed.append("mise à jour sans question")


adb("shell", "wm", "size", "1920x1080")
adb("shell", "wm", "density", "320")
adb("shell", "settings", "put", "system", "time_12_24", "24")
adb("shell", "pm", "clear", PACKAGE)
if PART != "d":
    choose_language("FRENCH")
adb("logcat", "-b", "crash", "-c")
start()
{"a": source_and_direct, "b": films_and_series, "c": matches_and_settings, "d": in_english}[PART]()
end()
