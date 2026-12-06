"""Moves the zone of future daily puzzles that hold fewer landmark choices than their target's spot allows.

Usage: python3 -I tools/rezone_dailies.py tools/campuses/<id>.json src/main/resources/campus/packs/<id>.json FROM

Targets are always landmarks, so a zone with only a few landmark buildings lets a player guess every one of them.
For each daily on or after FROM (use tomorrow, so today's and past puzzles stay as players saw them) whose zone has
fewer than 4 landmark choices, this looks for a zone around the SAME target with more (see build_pack.zone_around)
and a fresh start for it. The day's target never changes; a daily is left alone when nothing better exists.
Afterwards run tools/repair_daily_starts.py (a new start can fall outside the map) and mvn verify; re-run
tools/fetch_clue_photos.py for the campus if street-view coverage of upcoming dailies dropped.
"""
import datetime
import hashlib
import importlib.util
import json
import pathlib
import random
import sys

_spec = importlib.util.spec_from_file_location("build_pack", pathlib.Path(__file__).with_name("build_pack.py"))
build_pack = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(build_pack)

_codes_spec = importlib.util.spec_from_file_location("daily_codes", pathlib.Path(__file__).with_name("daily_codes.py"))
daily_codes = importlib.util.module_from_spec(_codes_spec)   # the stored daily schedule is encoded (daily_codes.py)
_codes_spec.loader.exec_module(daily_codes)


def landmark_choices(buildings, landmark_buildings, zone, lat0, radius):
    return sum(1 for b in build_pack.zone_choices(buildings, zone, lat0, radius) if b["id"] in landmark_buildings)


def main(config_path, pack_path, first):
    datetime.date.fromisoformat(first)
    config = json.load(open(config_path))
    pack = daily_codes.unpack(json.load(open(pack_path)))
    buildings = pack["buildings"]
    by_id = {b["id"]: b for b in buildings}
    landmarks = {l["id"]: l for l in pack["landmarks"]}
    landmark_buildings = {l["building"] for l in pack["landmarks"]}
    bounds = pack["bounds"]
    lat0 = (bounds["south"] + bounds["north"]) / 2
    walk = pack["walkways"]
    start_bounds = bounds if config.get("dailyStartInsideBounds") else None
    network, clear = build_pack.start_network(buildings, walk["nodes"], sorted(walk["edges"]), lat0, start_bounds)
    centres = [[by_id[l["building"]]["lon"], by_id[l["building"]]["lat"]] for l in pack["landmarks"]]
    best = build_pack.ZONE_LANDMARK_TIERS[0]
    moved = 0
    for date in sorted(d for d in pack["daily"] if d >= first):
        puzzle = pack["daily"][date]
        radius = build_pack.puzzle_radius(puzzle)   # same size: zones grow only where 90 m offers no real choice
        low, high = build_pack.start_range(radius)
        have = landmark_choices(buildings, landmark_buildings, puzzle["zone"], lat0, radius)
        if have >= best:
            continue
        target = by_id[landmarks[puzzle["landmark"]]["building"]]
        rng = random.Random(int(hashlib.sha256((config["id"] + date + "-rezone").encode()).hexdigest(), 16))
        for _ in range(20):
            found = build_pack.zone_around(target, buildings, landmark_buildings, network, lat0, rng, (radius,))
            zone = found and found[0]
            if zone is None or landmark_choices(buildings, landmark_buildings, zone, lat0, radius) <= have:
                break   # this target's spot allows no more landmarks than the zone already has
            starts = build_pack.on_campus([p for p in network if low <= build_pack.metres(p, zone, lat0) <= high],
                                          centres, lat0)
            rng.shuffle(starts)
            start = next((p for p in starts[:40] if clear(p)), None)
            if start:
                pack["daily"][date] = {**puzzle, "zone": [round(zone[0], 7), round(zone[1], 7)], "start": start}
                moved += 1
                break
    with open(pack_path, "w") as out:
        json.dump(daily_codes.pack(pack), out, separators=(",", ":"), ensure_ascii=False)
    print(f"{config['id']}: {moved} dailies rezoned from {first}")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2], sys.argv[3])
