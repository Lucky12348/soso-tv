"""A made-up Xtream source for the simulated television: a few categories, test pictures, real streams.

Run it with the folder of the app's pictures and a folder for the streams, both on the machine that hosts
the emulator. The app reaches it at 10.0.2.2:8000 with any user and password. DAYS is what is
left of the subscription, ENGLISH=1 gives a library in English.
"""
import json
import os
import re
import subprocess
import sys
import time
from datetime import datetime, timezone
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlparse

PICTURES, STREAMS = sys.argv[1], sys.argv[2]
BASE = "http://10.0.2.2:8000"
DAYS = int(os.environ.get("DAYS") or 115)
ENGLISH = os.environ.get("ENGLISH") == "1"

LIVE = {
    "EU | FR | GÉNÉRAL": ["TF1", "France 2", "France 3", "Canal+", "France 5", "M6", "Arte", "C8", "W9", "TMC", "NRJ 12", "Gulli"],
    "EU | FR | NEWS": ["BFM TV", "CNews", "LCI", "France Info"],
    "EU | FR | SPORTS": ["beIN Sports 1", "beIN Sports 2", "Canal+ Sport", "RMC Sport 1", "Eurosport 1", "L'Équipe"],
    "EU | FR | CINÉMA": ["Canal+ Cinéma", "OCS Max", "Ciné+ Premier", "Paramount Channel"],
    "EU | FR | DOCUMENTAIRE": ["National Geographic", "Planète+", "Ushuaïa TV"],
    "EU | FR | ENFANTS": ["Disney Channel", "Cartoon Network", "Nickelodeon"],
    "EU | BELGIUM": ["La Une", "RTL TVI"],
    "EU | ES | GENERAL": ["La 1", "Antena 3"],
    "AR | MOROCCO": ["Al Aoula", "2M", "Medi 1 TV", "Arryadia"],
    "AR | ALGERIA": ["ENTV", "Echorouk TV", "El Bilad"],
    "AR | TUNISIA": ["Watania 1", "Nessma"],
    "AR | OSN": ["OSN Yahala", "OSN Movies"],
    "AR | ROTANA": ["Rotana Cinema", "Rotana Drama"],
    "AR | MYHD PREMIUM": ["MBC 1", "MBC 5", "MBC Drama", "Fox Life"],
    "AR | MBC": ["MBC 1", "MBC 2", "MBC 1 +6H", "MBC Drama", "MBC Masr"],
    "AR | SHAHID": ["Shahid Cinema 1", "Shahid Aflam"],
    "AR | LEBANON": ["LBC", "MTV Lebanon"],
    "AR | MAURITANIA": ["Elmouritania"],
    "AR | EGYPT": ["CBC", "ON E"],
    "AR | ARABIC NEWS": ["Al Jazeera", "Al Arabiya", "Sky News Arabia"],
    "AR | ARABIC KIDS": ["Spacetoon", "القناة الأولى"],
    "EU | UK | GENERAL": ["BBC One", "ITV 1", "Channel 4"],
    "EU | IT | GENERAL": ["Rai 1", "Canale 5"],
    "AM | USA | NEWS": ["CNN", "ABC News"],
    "AS | JAPAN": ["NHK World"],
    "VIP | FR | LIGUE 1 PPV": ["Ligue 1 Match 1", "Ligue 1+ 1", "Ligue 1+ 2"],
    "AF | SENEGAL": ["RTS 1", "TFM"],
}
MOVIES = ["VOD | FR - LATEST MOVIES", "VOD | FR - ACTION & WAR", "VOD | FR - COMÉDIE", "VOD | FR - FAMILLE & ENFANTS", "VOD | FR - FILMS 4K",
          "VOD | FR - DOCUMENTAIRE", "VOD | AR - أفلام مغربية", "VOD | AR - أفلام عربية", "VOD | AR - أفلام اجنبي دراما", "VOD | EN - DRAMA"]
SHOWS = ["SRS | FR - ACTION", "SRS | FR - COMÉDIE", "SRS | FR - DRAMES", "SRS | AR - مسلسلات عربية", "SRS | ARABIC [TR]", "SRS | EN - DRAMA"]
TITLES = ["FR - La Route du Sel - 2026", "FR - L'Orbite - 2025", "AR - ليلة في تونس - 2024", "FR - Dernier train de nuit - 2023", "FR - Le Grand Ballon - 2022",
          "AR - Bab El Qamar - 2026", "FR - Brigade du Port - 2025 [VOSTFR]", "FR - Un titre bien plus long que les autres pour voir - 2021", "EN - The Long Road - 2024"]
SCENES = ["desert", "espace", "medina", "foret", "ballons", "lanternes", "mer", "ville", "montagne"]
PLOT = "Une caravane, trois frères et une carte que personne ne devait retrouver. Au bout de la piste, une ville que le désert a gardée pour lui."

SHOWN = ["Le magazine du soir", "Le journal", "Grand écran", "Les carnets de route", "La matinale"]
PARTS = ["Le retour", "La promesse", "Sans témoin", "La clé"]
if ENGLISH:
    MOVIES = ["VOD | EN - LATEST MOVIES", "VOD | EN - ACTION", "VOD | EN - COMEDY", "VOD | EN - KIDS & FAMILY", "VOD | EN - 4K MOVIES", "VOD | EN - DOCUMENTARY", "VOD | EN - DRAMA", "VOD | FR - COMÉDIE"]
    SHOWS = ["SRS | EN - ACTION", "SRS | EN - COMEDY", "SRS | EN - DRAMA", "SRS | FR - DRAMES"]
    TITLES = ["EN - The Salt Road - 2026", "EN - Orbit - 2025", "EN - One Night Downtown - 2024", "EN - Last Night Train - 2023", "EN - The Big Balloon - 2022", "EN - Lantern Bay - 2026",
              "EN - Harbor Squad - 2025", "EN - A title much longer than all of the others - 2021", "FR - La longue route - 2024"]
    PLOT = "A caravan, three siblings and a map nobody was meant to find. At the end of the track, a city the desert kept for them."
    SHOWN = ["The Evening Magazine", "The News", "Big Screen", "Travel Notes", "The Morning Show"]
    PARTS = ["The Return", "The Promise", "No Witness", "The Key"]


def picture(n):
    return None if n % 7 == 4 else f"{BASE}/picture/{SCENES[n % len(SCENES)]}"


def categories(names):
    return [{"category_id": str(i + 1), "category_name": name, "parent_id": 0} for i, name in enumerate(names)]


def channels():
    out = []
    for c, (category, names) in enumerate(LIVE.items()):
        lang = "AR" if category.startswith("AR") else "EN" if "| UK |" in category else "FR"
        for n, name in enumerate(names):
            for suffix in [" 4K", " FHD", " HEVC", " HD", " SD"][(n + c) % 3:3 + (n % 3)]:
                out.append({
                    "num": len(out) + 1, "name": f"{lang} - {name}{suffix}", "stream_type": "live", "stream_id": len(out) + 1, "stream_icon": "",
                    "epg_channel_id": guide_id(name), "category_id": str(c + 1), "tv_archive": 1 if name == "TF1" else 0, "tv_archive_duration": 3 if name == "TF1" else 0,
                })
    return out


def guide_id(name):
    return re.sub(r"\W+", "", name.lower()) + ".soso"


def titles(names, many):
    out = []
    for n in range(many):
        title = TITLES[n % len(TITLES)]
        if n >= len(TITLES):
            title = title.replace(" - ", f" - {n // len(TITLES) + 1}. ", 1)
        fits = [i for i, name in enumerate(names) if f" {title[:2]}" in name]
        out.append((n + 1, title, picture(n), str(fits[n % len(fits)] + 1), 1_790_000_000 - n * 86_400))
    return out


def movies():
    rows = [{"num": i, "name": name, "stream_type": "movie", "stream_id": i, "stream_icon": art, "rating": "7.4", "added": str(added), "category_id": category, "container_extension": "mp4"}
            for i, name, art, category, added in titles(MOVIES, 12_000)]
    return rows + [dict(rows[0], stream_id=90_000, num=90_000, name=TITLES[0] + " [4K]", category_id="5", stream_icon="")]


def shows():
    """The last ones are a series cut in three listings, one for each season, and one that is not in French."""
    more = [(90_002, "AR - Dar El Qamar ج2", 4), (90_001, "AR - Dar El Qamar ج1", 4), (90_003, "AR - Dar El Qamar ج3", 4), (90_004, "TR - Deniz Yolu - 2025", 5),
            (90_005, "TR - Kara Liman - 2025", 5), (90_006, "AR - Mina Aswad - 2025 [SUB]", 4)]
    return [{"num": i, "series_id": i, "name": name, "cover": f"{BASE}/picture/ville?liman" if i > 90_004 else "", "plot": PLOT, "rating": "8", "category_id": str(category), "last_modified": "1700000000", "releaseDate": "2025-10-02"}
            for i, name, category in more if not ENGLISH] + [{"num": i, "series_id": i, "name": name, "cover": art, "plot": PLOT, "rating": "8", "category_id": category, "last_modified": str(added), "releaseDate": "2025-10-02"}
            for i, name, art, category, added in titles(SHOWS, 2_000)]


def show_info(i):
    seasons = (1,) if 90_000 < i < 90_004 else (1, 2)
    return {
        "seasons": [], "info": {"name": "", "cover": picture(i), "plot": PLOT, "backdrop_path": [picture(0)]},
        "episodes": {str(s): [{
            "id": str(i * 1000 + s * 100 + e), "episode_num": e, "title": "Title - S%02dE%02d - %s" % (s, e, PARTS[e % 4]),
            "container_extension": "mp4", "season": s, "info": {"movie_image": picture(e), "duration_secs": 600},
        } for e in range(1, 9)] for s in seasons},
    }


def guide():
    now = int(time.time()) // 3600 * 3600
    stamp = lambda t: datetime.fromtimestamp(t, timezone.utc).strftime("%Y%m%d%H%M%S +0000")
    names = {name for group in LIVE.values() for name in group}
    out = ['<?xml version="1.0" encoding="UTF-8"?><tv>']
    out += [f'<channel id="{guide_id(n)}"><display-name>{n}</display-name></channel>' for n in names]
    for k, n in enumerate(names):
        for h in range(-6, 12):
            start = now + h * 3600
            out.append(f'<programme start="{stamp(start)}" stop="{stamp(start + 3600)}" channel="{guide_id(n)}"><title>{SHOWN[(h + k) % 5]}</title><desc>{PLOT}</desc></programme>')
    return "".join(out) + "</tv>"


KEY = "cle-de-test-123"


def subtitles(asked):
    """What SubDL would answer: French for the odd episodes, Arabic for the others."""
    if asked.get("api_key") != KEY:
        return {"status": False, "error": "invalid api_key"}
    if asked.get("film_name", "").startswith(("Kara", "Mina")):
        return {"status": False, "error": "can't find movie or tv"}
    episode, season = int(asked.get("episode_number", 1)), int(asked.get("season_number", 1))
    language = "FR" if episode % 2 else "AR"
    return {"status": True, "results": [{"sd_id": "sd1", "type": "tv", "name": asked.get("film_name", "Deniz Yolu")}], "subtitles": [
        {"release_name": f"Deniz.Yolu.{n}", "lang": language, "language": language, "url": f"/subtitle/{language}-{n}.zip", "season": season, "episode": episode, "hi": False,
         "unpack_files": [{"file_n_id": str(n), "name": f"Deniz.Yolu.S{season:02}E{episode:02}.srt", "season": season, "episode": episode, "language": language, "format": "srt", "url": f"/subtitle/{language}/{n}"}]}
        for n in (1, 2)]}


def subtitle_file(language, n):
    said = {"FR": "Tu ne devais pas revenir ici.", "AR": "لم يكن عليك أن تعود إلى هنا."}[language]
    line = lambda i: f"{i + 1}\n00:{i * 5 // 60:02}:{i * 5 % 60:02},000 --> 00:{(i * 5 + 4) // 60:02}:{(i * 5 + 4) % 60:02},500\n{said} ({n})\n"
    return "\n".join(line(i) for i in range(50))


class Source(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, form, *args):
        print(form % args, flush=True)

    def answer(self, body, kind="application/json"):
        data = body if isinstance(body, bytes) else body.encode()
        self.send_response(200)
        self.send_header("Content-Type", kind)
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def do_GET(self):
        url = urlparse(self.path)
        asked = {k: v[0] for k, v in parse_qs(url.query).items()}
        if url.path == "/player_api.php":
            return self.answer(json.dumps(self.api(asked), ensure_ascii=False))
        if url.path == "/api/v1/subtitles":
            return self.answer(json.dumps(subtitles(asked)))
        if url.path.startswith("/subtitle/"):
            return self.answer(subtitle_file(*url.path.split("/")[2:4]), "text/plain")
        if url.path == "/xmltv.php":
            return self.answer(guide(), "application/xml")
        if url.path == "/liste.m3u":
            lines = [f'#EXTINF:-1 tvg-id="{c["epg_channel_id"]}" group-title="Chaînes",{c["name"]}\n{BASE}/live/essai/essai/{c["stream_id"]}.ts' for c in channels()]
            return self.answer("#EXTM3U\n" + "\n".join(lines), "audio/x-mpegurl")
        if url.path.startswith("/picture/"):
            return self.file(os.path.join(PICTURES, f"soso_scene_{os.path.basename(url.path)}.webp"), "image/webp")
        if url.path.startswith(("/live/", "/timeshift/", "/streaming/")) and not url.path.endswith(".m3u8"):
            return self.live()
        if url.path.startswith(("/movie/", "/series/")):
            short = url.path.startswith("/movie/") and not url.path.endswith("/2.mp4")
            return self.file(os.path.join(STREAMS, "court.mp4" if short else "film.mp4"), "video/mp4")
        self.send_response(404)
        self.send_header("Content-Length", "0")
        self.end_headers()

    def api(self, asked):
        action = asked.get("action")
        only = lambda rows: [r for r in rows if asked.get("category_id") in (None, r["category_id"])]
        if action is None:
            return {
                "user_info": {"username": asked.get("username"), "auth": 1, "status": "Active", "exp_date": str(int(time.time()) + DAYS * 86_400), "is_trial": "0",
                              "active_cons": "0", "max_connections": "2", "allowed_output_formats": ["ts"]},
                "server_info": {"url": "10.0.2.2", "port": "8000", "server_protocol": "http", "timezone": "Europe/Paris", "timestamp_now": int(time.time())},
            }
        return {
            "get_live_categories": lambda: categories(LIVE), "get_vod_categories": lambda: categories(MOVIES), "get_series_categories": lambda: categories(SHOWS),
            "get_live_streams": lambda: only(channels()), "get_vod_streams": lambda: only(movies()), "get_series": lambda: only(shows()),
            "get_series_info": lambda: show_info(int(asked["series_id"])),
            "get_vod_info": lambda: {"info": {"plot": PLOT, "releasedate": "2026-03-01", "duration_secs": 600, "backdrop_path": [picture(0)]}, "movie_data": {}},
            "get_short_epg": lambda: {"epg_listings": []}, "get_simple_data_table": lambda: {"epg_listings": []},
        }.get(action, lambda: [])()

    def file(self, path, kind):
        size = os.path.getsize(path)
        part = re.match(r"bytes=(\d+)-(\d*)", self.headers.get("Range", ""))
        start = int(part[1]) if part else 0
        end = int(part[2]) if part and part[2] else size - 1
        self.send_response(206 if part else 200)
        self.send_header("Content-Type", kind)
        self.send_header("Accept-Ranges", "bytes")
        self.send_header("Content-Length", str(end - start + 1))
        if part:
            self.send_header("Content-Range", f"bytes {start}-{end}/{size}")
        self.end_headers()
        with open(path, "rb") as f:
            f.seek(start)
            left = end - start + 1
            while left > 0 and (data := f.read(min(65_536, left))):
                self.wfile.write(data)
                left -= len(data)

    def live(self):
        self.send_response(200)
        self.send_header("Content-Type", "video/mp2t")
        self.send_header("Connection", "close")
        self.end_headers()
        self.close_connection = True
        stream = subprocess.Popen(
            ["ffmpeg", "-loglevel", "error", "-re", "-stream_loop", "-1", "-i", os.path.join(STREAMS, "film.mp4"), "-map", "0:v", "-map", "0:a", "-c", "copy", "-f", "mpegts", "-"],
            stdout=subprocess.PIPE,
        )
        try:
            while data := stream.stdout.read(18_800):
                self.wfile.write(data)
        finally:
            stream.kill()

    def handle(self):
        try:
            super().handle()
        except (BrokenPipeError, ConnectionResetError):
            pass


ThreadingHTTPServer(("0.0.0.0", 8000), Source).serve_forever()
