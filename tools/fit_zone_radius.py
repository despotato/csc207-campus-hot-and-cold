"""Picks a campus's zone radius: the smallest of build_pack.ZONE_RADII that gives its dailies enough targets.

Usage: python3 -I tools/fit_zone_radius.py tools/campuses/<id>.json src/main/resources/campus/packs/<id>.json [--check]

A zone must hold a real choice of buildings (build_pack.real_choice). On a campus of big buildings far apart (Laval),
a 90 m zone rarely does around most landmarks, so the dailies keep coming back to the few that fit. A bigger zone
lets more landmarks be targets; the starts move out by as much (build_pack.start_range), so the walk is unchanged.

"Enough" is GOAL targets, or, if even the largest radius gives fewer, as many as the largest gives. Writes
"zoneRadius" into the config and the pack (left out when it's the normal 90 m). Then reschedule the dailies from
tomorrow (tools/reschedule_dailies.py), since today's zones were picked for the old radius.
"""
import importlib.util
import json
import pathlib
import random
import sys

_spec = importlib.util.spec_from_file_location("build_pack", pathlib.Path(__file__).with_name("build_pack.py"))
build_pack = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(build_pack)
_codes_spec = importlib.util.spec_from_file_location("daily_codes", pathlib.Path(__file__).with_name("daily_codes.py"))
daily_codes = importlib.util.module_from_spec(_codes_spec)
_codes_spec.loader.exec_module(daily_codes)

GOAL = 8
SEEDS = 4   # a target counts if any of these attempts finds it a zone and a start


def qualifies(landmark, buildings):   # same as reschedule_dailies: the hard hint is real history
    b = buildings[landmark["building"]]
    return bool(landmark.get("facts") or b.get("formerName") or b.get("built") or b.get("architect"))


def targets_by_radius(config, pack):
    buildings = {b["id"]: b for b in pack["buildings"]}
    good = [l for l in pack["landmarks"] if qualifies(l, buildings)] or pack["landmarks"]
    bounds = pack["bounds"]
    lat0 = (bounds["south"] + bounds["north"]) / 2
    walk = pack["walkways"]
    network, clear = build_pack.start_network(pack["buildings"], walk["nodes"], walk["edges"], lat0,
                                              bounds if config.get("dailyStartInsideBounds") else None)
    centres = [[buildings[l["building"]]["lon"], buildings[l["building"]]["lat"]] for l in pack["landmarks"]]
    landmark_buildings = {l["building"] for l in pack["landmarks"]}
    counts = {}
    for radius in build_pack.ZONE_RADII:
        counts[radius] = sum(1 for landmark in good if any(
            build_pack.daily_puzzle(landmark, buildings, pack["buildings"], landmark_buildings, network, clear,
                                    centres, lat0, random.Random(f"{config['id']}-{landmark['id']}-{seed}"), radius)
            for seed in range(SEEDS)))
    return counts, len(good)


def main(config_path, pack_path, check_only):
    config = json.load(open(config_path))
    pack = daily_codes.unpack(json.load(open(pack_path)))
    counts, eligible = targets_by_radius(config, pack)
    goal = min(GOAL, counts[build_pack.ZONE_RADII[-1]])
    radius = next(r for r in build_pack.ZONE_RADII if counts[r] >= goal)
    table = ", ".join(f"{r} m: {n}" for r, n in counts.items())
    print(f"{config['id']}: {eligible} eligible targets; with a zone at {table} -> {radius} m")
    if check_only:
        return
    for doc in (config, pack):
        if radius == build_pack.ZONE_RADIUS:
            doc.pop("zoneRadius", None)
        else:
            doc["zoneRadius"] = radius
    with open(config_path, "w") as out:
        json.dump(config, out, ensure_ascii=False, indent=2)   # the configs' own format (no final newline)
    with open(pack_path, "w") as out:
        json.dump(daily_codes.pack(pack), out, separators=(",", ":"), ensure_ascii=False)


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2], "--check" in sys.argv[3:])
