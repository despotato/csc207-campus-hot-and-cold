"""Builds the static website (GitHub Pages) from the game's resources, with each pack's daily schedule encoded.

Usage: python3 -I tools/static_site.py OUT_DIR

Writes OUT_DIR/index.html, OUT_DIR/packs/index.json, every listed pack and OUT_DIR/packs/clues/. In each pack the
plain "daily" schedule (every day's target) becomes "dailyCodes": one entry per date under a hashed key, its JSON
XOR-ed with a keystream from the campus and date. The page decodes it (index.html packDaily). This only keeps the
answers from being readable at a glance in the browser's Network tab: the website's dailies are on the honour
system. The Java app never sends the schedule at all.
"""
import base64
import json
import pathlib
import shutil
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
RESOURCES = ROOT / "src" / "main" / "resources" / "campus"


def fnv(text):
    h = 0x811C9DC5
    for byte in text.encode("utf-8"):
        h ^= byte
        h = (h * 0x01000193) & 0xFFFFFFFF
    return h


def encode(campus_id, date, puzzle):
    x = fnv(f"{campus_id}|{date}|key") or 1
    out = bytearray()
    for byte in json.dumps(puzzle, separators=(",", ":")).encode("ascii"):
        x = (x ^ (x << 13)) & 0xFFFFFFFF
        x ^= x >> 17
        x = (x ^ (x << 5)) & 0xFFFFFFFF
        out.append(byte ^ (x & 255))
    return f"{fnv(f'{campus_id}|{date}|day'):08x}", base64.b64encode(bytes(out)).decode("ascii")


def static_pack(pack):
    pack = dict(pack)
    pack["dailyCodes"] = dict(encode(pack["id"], date, puzzle) for date, puzzle in sorted(pack.pop("daily", {}).items()))
    return pack


def main(out_dir):
    out = pathlib.Path(out_dir)
    (out / "packs").mkdir(parents=True, exist_ok=True)
    shutil.copyfile(RESOURCES / "explore" / "index.html", out / "index.html")
    shutil.copyfile(RESOURCES / "packs" / "index.json", out / "packs" / "index.json")
    index = json.load(open(RESOURCES / "packs" / "index.json"))
    for campus in index["campuses"]:
        pack = json.load(open(RESOURCES / "packs" / campus["file"]))
        with open(out / "packs" / campus["file"], "w") as dst:
            json.dump(static_pack(pack), dst, separators=(",", ":"), ensure_ascii=False)
    shutil.copytree(RESOURCES / "packs" / "clues", out / "packs" / "clues", dirs_exist_ok=True)
    sounds = RESOURCES / "explore" / "sounds"
    if sounds.is_dir():
        shutil.copytree(sounds, out / "sounds", dirs_exist_ok=True)
    print(f"{len(index['campuses'])} packs written to {out}")


if __name__ == "__main__":
    main(sys.argv[1])
