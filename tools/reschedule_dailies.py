"""Re-picks every daily puzzle from a date on with a new seed: new targets, zones and starts.

Usage: python3 -I tools/reschedule_dailies.py tools/campuses/<id>.json src/main/resources/campus/packs/<id>.json FROM SALT

Use it when upcoming answers have leaked (e.g. an old plain schedule in the public git history). FROM is the first
date that changes; use tomorrow so today's and past puzzles stay as players saw them. SALT is any new word (keep a
note of it); the same SALT gives the same schedule. Puzzles come from build_pack.daily_schedule (qualifying targets,
landmark-rich zones). Afterwards run tools/repair_daily_starts.py and mvn verify; re-run tools/fetch_clue_photos.py if
street-view coverage of upcoming dailies dropped.
"""
import datetime
import importlib.util
import json
import pathlib
import sys

_spec = importlib.util.spec_from_file_location("build_pack", pathlib.Path(__file__).with_name("build_pack.py"))
build_pack = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(build_pack)
_codes_spec = importlib.util.spec_from_file_location("daily_codes", pathlib.Path(__file__).with_name("daily_codes.py"))
daily_codes = importlib.util.module_from_spec(_codes_spec)
_codes_spec.loader.exec_module(daily_codes)


def main(config_path, pack_path, first, salt):
    config = json.load(open(config_path))
    pack = daily_codes.unpack(json.load(open(pack_path)))
    buildings = {b["id"]: b for b in pack["buildings"]}

    def qualifies(landmark):   # same as retarget_dailies: the hard hint is real history
        b = buildings[landmark["building"]]
        return bool(landmark.get("facts") or b.get("formerName") or b.get("built") or b.get("architect"))
    good = [l for l in pack["landmarks"] if qualifies(l)] or pack["landmarks"]
    dates = sorted(d for d in pack["daily"] if d >= first)
    bounds = pack["bounds"]
    walk = pack["walkways"]
    fresh = build_pack.daily_schedule(pack["buildings"], good, walk["nodes"], walk["edges"],
                                      (bounds["south"] + bounds["north"]) / 2, f"{config['id']}-{salt}",
                                      datetime.date.fromisoformat(first),
                                      bounds if config.get("dailyStartInsideBounds") else None, pack["landmarks"],
                                      build_pack.zone_radius(pack))
    missing = [d for d in dates if d not in fresh]
    for date in dates:
        if date in fresh:
            pack["daily"][date] = fresh[date]
    with open(pack_path, "w") as out:
        json.dump(daily_codes.pack(pack), out, separators=(",", ":"), ensure_ascii=False)
    print(f"{config['id']}: {len(dates) - len(missing)} dailies re-picked from {first}")
    if missing:
        sys.exit(f"{config['id']}: no new puzzle for {', '.join(missing)} (kept the old ones)")


if __name__ == "__main__":
    main(*sys.argv[1:5])
