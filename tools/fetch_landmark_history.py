"""Fills in when landmarks were built and who designed them, from Wikidata, for landmarks with no recorded history.

Usage: python3 -I tools/fetch_landmark_history.py <campus id> [<campus id> ...] [--check]

A landmark needs a real hard hint (a fact, a year built, an architect or a former name) to be a daily target
(CampusMap.targets). OpenStreetMap rarely records these, but Wikidata often does. The Wikidata item is found:
  - through OpenStreetMap: the element's "wikidata" tag, or a Wikidata item that names the element's OSM id; or
  - by the landmark's name, accepted only if the item is linked to the university (part of, owned by, occupied by...).
Either way the item must be a building or structure (not a faculty or school of the same name), and its opening
date (P1619), else its inception (P571), gives the year built; P84 the architects.

Writes "history": {"built", "architect", "source"} onto those landmarks in tools/campuses/<id>.json (never replacing
what's there). tools/apply_facts.py then copies it into the pack wherever OpenStreetMap has nothing; build_pack.py
does the same on a rebuild. --check prints what it would add, changing nothing.
"""
import json
import pathlib
import re
import ssl
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

ROOT = pathlib.Path(__file__).resolve().parent.parent
AGENT = "campus-hot-and-cold-tools/1.0 (educational project)"
try:   # python.org builds on macOS ship without system certificates
    import certifi
    TLS = ssl.create_default_context(cafile=certifi.where())
except ImportError:
    TLS = ssl.create_default_context()
STRUCTURE = "Q811979"   # architectural structure: buildings, halls, arenas... but not faculties or schools
LINKS = "wdt:P361|wdt:P127|wdt:P466|wdt:P1830|wdt:P131|wdt:P276|wdt:P2541|wdt:P749"
FRENCH = {"ulaval", "umontreal", "concordia"}
OSM_KIND = {"w": ("ways", "P10689"), "r": ("relations", "P402"), "n": ("nodes", "P11693")}


def fetch(request):
    for attempt in range(6):
        try:
            with urllib.request.urlopen(request, timeout=90, context=TLS) as r:
                return json.load(r)
        except urllib.error.HTTPError as error:
            if error.code not in (429, 502, 503, 504):
                raise
            time.sleep(int(error.headers.get("Retry-After") or 10 * (attempt + 1)))
    sys.exit(f"gave up on {request.full_url} (throttled); try again later")


def get(url):
    time.sleep(1)   # one request a second: Wikidata throttles anything faster
    return fetch(urllib.request.Request(url, headers={"User-Agent": AGENT}))


def sparql(query):
    data = urllib.parse.urlencode({"query": query, "format": "json"}).encode()
    request = urllib.request.Request("https://query.wikidata.org/sparql", data=data, headers={
        "User-Agent": AGENT, "Content-Type": "application/x-www-form-urlencoded"})
    return fetch(request)["results"]["bindings"]


def qid(uri):
    return uri.rsplit("/", 1)[1]


def osm_wikidata(osm_ids):
    """The "wikidata" tag of each OSM element that has one."""
    found = {}
    for kind, (plural, _) in OSM_KIND.items():
        ids = [o[1:] for o in osm_ids if o[0] == kind]
        for i in range(0, len(ids), 100):
            url = f"https://api.openstreetmap.org/api/0.6/{plural}.json?{plural}=" + ",".join(ids[i:i + 100])
            for element in get(url)["elements"]:
                if re.fullmatch(r"Q\d+", element.get("tags", {}).get("wikidata", "")):
                    found[kind + str(element["id"])] = element["tags"]["wikidata"]
    return found


def items_naming_osm(osm_ids):
    """Wikidata items that give an OSM element's id."""
    found = {}
    for kind, (_, prop) in OSM_KIND.items():
        ids = " ".join(f'"{o[1:]}"' for o in osm_ids if o[0] == kind)
        if ids:
            for row in sparql(f"SELECT ?item ?id WHERE {{ VALUES ?id {{ {ids} }} ?item wdt:{prop} ?id }}"):
                found.setdefault(kind + row["id"]["value"], qid(row["item"]["value"]))
    return found


def university_item(name):
    url = "https://www.wikidata.org/w/api.php?" + urllib.parse.urlencode(
        {"action": "wbsearchentities", "search": name, "language": "en", "limit": 1, "format": "json"})
    hits = get(url).get("search", [])
    return hits[0]["id"] if hits else None


def items_by_name(landmarks, french):
    found = {}
    for landmark in landmarks:
        hits = []
        for lang in ("en", "fr") if french else ("en",):
            url = "https://www.wikidata.org/w/api.php?" + urllib.parse.urlencode(
                {"action": "wbsearchentities", "search": landmark["name"], "language": lang, "limit": 5,
                 "format": "json"})
            hits += [h["id"] for h in get(url).get("search", [])]
        if hits:
            found[landmark["osm"]] = list(dict.fromkeys(hits))
    return found


def history_of(items, university=None):
    """Year built and architects of each item that is a structure (and, if given, linked to the university)."""
    items = sorted(set(items))
    rows = []
    for i in range(0, len(items), 50):   # small queries: a big one times out
        rows += history_rows(items[i:i + 50], university)
    return summarise(rows)


def history_rows(items, university):
    values = " ".join("wd:" + q for q in items)
    # One or two links (a hall that is part of a college that is part of the university), not any chain: an open
    # chain through "located in" is slow and reaches the university from anything in its city.
    linked = f"?item ({LINKS})/({LINKS})? wd:{university}." if university else ""
    return sparql(f"""SELECT ?item ?opened ?inception ?architectLabel WHERE {{ VALUES ?item {{ {values} }}
        ?item wdt:P31/wdt:P279* wd:{STRUCTURE}. {linked}
        OPTIONAL {{ ?item wdt:P1619 ?opened }} OPTIONAL {{ ?item wdt:P571 ?inception }}
        OPTIONAL {{ ?item wdt:P84 ?architect }}
        SERVICE wikibase:label {{ bd:serviceParam wikibase:language "en,fr". }} }}""")


def summarise(rows):
    out = {}
    for row in rows:
        entry = out.setdefault(qid(row["item"]["value"]), {"opened": set(), "inception": set(), "architects": set()})
        for field in ("opened", "inception"):
            year = row.get(field, {}).get("value", "")[:4]
            if year.isdigit() and 1600 <= int(year) <= 2099:
                entry[field].add(int(year))
        architect = row.get("architectLabel", {}).get("value")
        if architect and not re.fullmatch(r"Q\d+", architect):   # an unlabelled item has its id as label
            entry["architects"].add(architect)
    result = {}
    for item, entry in out.items():
        years = entry["opened"] or entry["inception"]
        history = {}
        if years:
            history["built"] = min(years)
        if 0 < len(entry["architects"]) <= 2:   # a longer list (every firm of every wing) makes a clumsy hint
            history["architect"] = " and ".join(sorted(entry["architects"]))
        if history:
            result[item] = history
    return result


def main(ids, check_only):
    index = {c["id"]: c for c in json.load(open(ROOT / "src/main/resources/campus/packs/index.json"))["campuses"]}
    for campus in ids:
        config_path = ROOT / "tools" / "campuses" / f"{campus}.json"
        config = json.load(open(config_path))
        todo = [l for l in config["landmarks"] if not l.get("history")]
        osm_ids = [l["osm"] for l in todo]
        linked = osm_wikidata(osm_ids)
        for osm, item in items_naming_osm(osm_ids).items():
            linked.setdefault(osm, item)
        histories = history_of(linked.values()) if linked else {}
        added = {}
        for landmark in todo:
            item = linked.get(landmark["osm"])
            if item in histories:
                added[landmark["osm"]] = {**histories[item], "source": "wikidata:" + item}
        unmatched = [l for l in todo if l["osm"] not in added and l["osm"] not in linked]
        university = university_item(index[campus]["name"].split("—")[0].strip())
        if unmatched and university:
            named = items_by_name(unmatched, campus in FRENCH)
            histories = history_of([q for qs in named.values() for q in qs], university) if named else {}
            for osm, items in named.items():
                item = next((q for q in items if q in histories), None)   # the best-ranked hit that qualifies
                if item:
                    added[osm] = {**histories[item], "source": "wikidata:" + item}
        for landmark in todo:
            if landmark["osm"] in added:
                landmark["history"] = added[landmark["osm"]]
                print(f"  {campus} {landmark['name']}: {added[landmark['osm']]}")
        print(f"{campus}: {len(added)} of {len(todo)} landmarks without history get some")
        if added and not check_only:
            with open(config_path, "w") as out:
                json.dump(config, out, ensure_ascii=False, indent=2)   # the configs' own format (no final newline)


if __name__ == "__main__":
    main([a for a in sys.argv[1:] if not a.startswith("--")], "--check" in sys.argv[1:])
