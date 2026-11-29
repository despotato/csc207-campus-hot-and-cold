"""Builds the static website (GitHub Pages) from the game's resources, with each pack's daily schedule encoded.

Usage: python3 -I tools/static_site.py OUT_DIR

Writes OUT_DIR/index.html, OUT_DIR/packs/index.json, every listed pack and OUT_DIR/packs/clues/. Packs keep their
encoded daily schedule ("dailyCodes", tools/daily_codes.py), which the page decodes one day at a time (packDaily).
The website's dailies are on the honour system; the Java app never sends the schedule at all.
"""
import importlib.util
import json
import pathlib
import shutil
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
RESOURCES = ROOT / "src" / "main" / "resources" / "campus"


_codes_spec = importlib.util.spec_from_file_location("daily_codes", pathlib.Path(__file__).with_name("daily_codes.py"))
daily_codes = importlib.util.module_from_spec(_codes_spec)
_codes_spec.loader.exec_module(daily_codes)


def static_pack(pack):
    return daily_codes.pack(pack)   # packs are stored encoded already; this only covers a plain one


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
