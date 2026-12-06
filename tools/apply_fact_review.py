"""Checks a reviewed fact draft and copies its kept facts into the campus config (docs/fact-drafts/README.md).

Usage: python3 -I tools/apply_fact_review.py docs/fact-drafts/<campus>.json [--check]

Guards against a reviewer (person or model) inventing or leaking:
  - every candidate needs "decision": "keep" or "drop" (a landmark with undecided candidates is skipped);
  - a kept fact's words must come from its "original" sentence (only shortening and small rewording);
  - it must not give the building away, by the game's own rule (LandmarkNames.givesAway, mirrored below);
  - at most two per landmark: one without a year (normal hint) first, one with a year (hard hint) second.
Landmarks that already have facts in tools/campuses/<campus>.json are never overwritten. --check changes nothing.
"""
import json
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
YEAR = re.compile(r"\b(1[6-9]|20)\d\d\b")
# Same as LandmarkNames.GENERIC in the Java domain.
GENERIC = set("""hall college building library centre center house university toronto residence faculty school theatre
information technology science sciences studies laboratories laboratory campus student students services management
innovation chemical physical engineering health rare book stadium arena tower facility central exams with from the and
for""".split())
MIN_OVERLAP = 0.85


def distinctive_words(name):
    return list(dict.fromkeys(w for w in re.split(r"[^\w]+|[\d_]+", name.lower()) if len(w) >= 4 and w not in GENERIC))


def gives_away(text, name):
    lower = text.lower()
    return name.lower() in lower or any(re.search(r"\b" + re.escape(w) + r"\b", lower) for w in distinctive_words(name))


def word_set(text):
    return {w for w in re.findall(r"\w+", text.lower()) if w != "____"}


def check_fact(candidate, name):
    fact = (candidate.get("fact") or "").strip()
    if len(fact) < 20:
        return "too short"
    if gives_away(fact.replace("____", ""), name):
        return "gives the name away"
    words = [w for w in re.findall(r"\w+", fact.lower()) if w != "____"]
    original = word_set(candidate["original"])
    overlap = sum(1 for w in words if w in original) / max(1, len(words))
    if overlap < MIN_OVERLAP:
        return f"only {overlap:.0%} of its words come from the original sentence"
    return None


def main(draft_path, check_only):
    draft = json.load(open(draft_path))
    config_path = ROOT / "tools" / "campuses" / f"{draft['campus']}.json"
    config = json.load(open(config_path))
    by_osm = {l["osm"]: l for l in config["landmarks"]}
    problems, applied, undecided = [], 0, 0
    for entry in draft["landmarks"]:
        name = entry["name"]
        decisions = [c.get("decision") for c in entry["candidates"]]
        if any(d not in ("keep", "drop") for d in decisions):
            undecided += 1
            continue
        kept = [c for c in entry["candidates"] if c["decision"] == "keep"]
        bad = [(c["id"], why) for c in kept if (why := check_fact(c, name))]
        known = [c for c in kept if not YEAR.search(c["fact"])]
        dated = [c for c in kept if YEAR.search(c["fact"])]
        if len(known) > 1 or len(dated) > 1:
            bad.append((name, "keep at most one fact without a year and one with a year"))
        if known and not dated:
            bad.append((name, "a single fact must be the historical one (with a year): the hard hint uses it"))
        if bad:
            problems += [f"{entry['osm']} {name}: {cid}: {why}" for cid, why in bad]
            continue
        landmark = by_osm.get(entry["osm"])
        if landmark is None or landmark.get("facts") or not kept:
            continue
        landmark["facts"] = [c["fact"].strip() for c in known + dated]
        applied += 1
    for problem in problems:
        print("PROBLEM", problem)
    print(f"{draft['campus']}: {applied} landmarks get facts, {len(problems)} problems, {undecided} not fully reviewed")
    if not check_only and applied:
        with open(config_path, "w") as out:
            json.dump(config, out, ensure_ascii=False, indent=2)   # the configs' own format (no final newline)
        print(f"wrote {config_path.relative_to(ROOT)}")
    if problems:
        sys.exit(1)


if __name__ == "__main__":
    main(sys.argv[1], "--check" in sys.argv[2:])
