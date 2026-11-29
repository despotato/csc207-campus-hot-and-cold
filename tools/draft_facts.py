"""Drafts candidate hint facts for landmarks that have none, for review. Never edits configs or packs.

Usage: python3 -I tools/draft_facts.py <campus id> [<campus id> ...]

For each landmark in tools/campuses/<id>.json without "facts", searches Wikipedia (English; French too for Québec
campuses) and keeps sentences that are clearly about that building:
  - an article ABOUT the building (its title has the building's distinctive words, and it mentions the university):
    its opening sentences; or
  - an article about the university or its campus (it names the university): sentences that contain the building's
    distinctive words as a phrase.
Generic words ("Science", "Hall", "Residence", the university's own name) never count as distinctive, so a building
named only with them ("Physics Building", "Education") gets no candidates and is listed for a manual source.

Writes docs/fact-drafts/<id>.json for review (docs/fact-drafts/README.md: the rules, written for an offline reviewer
such as Codex). Each candidate carries the original sentence and its neighbours, so it can be judged without
the internet. tools/apply_fact_review.py checks the decisions and copies kept facts into the config.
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
FRENCH = {"ulaval", "umontreal", "concordia"}
# Other names the university goes by on Wikipedia; an article must use one to count as about this campus.
ALIASES = {
    "western": ["Western University", "University of Western Ontario", "Western Ontario"],
    "sfu": ["Simon Fraser University", "Simon Fraser"],
    "york": ["York University"],
    "concordia": ["Concordia University", "Université Concordia", "Sir George Williams"],
    "umontreal": ["Université de Montréal", "University of Montreal", "Université de Montreal"],
    "ulaval": ["Université Laval", "Laval University"],
    "mun": ["Memorial University"],
    "umanitoba": ["University of Manitoba"],
}
GENERIC = set("""
pavillon building buildings hall halls residence residences centre center complex the of and de la le les des du d l
for et à au aux university université universite college campus faculty faculté édifice institute institut school
école science sciences social engineering arts art humanities education music physics chemistry biology biological
geological geology medical medicine health research student students dining community tower towers east west north
south main new old library libraries bibliothèque lecture house court law dental life applied business
administration earth ocean coastal river physical field fitness works centre theatre film fine visual graduate study
studies pool arena stadium gym gymnasium recreation clinical skills learning public family classroom block wing annex
centre memorial building-e1 information technology plant animal agriculture agricultural human ecology architecture
architectural structures structures entomology optics optique photonique laser scientifique sciences médecine
dentaire nordique milieu vie mall west east tower towers dining commons strand
""".split())
# A title with the building's words is about the building only if it also names a kind of building
# ("Saugeen–Maitland Hall"), not a person or place ("John Robarts", "Delaware").
BUILDING_WORDS = set("""
hall building library centre center college residence pavillon tower house institute arena gallery theatre theater
auditorium complex chapel stadium gymnasium bibliothèque édifice
""".split())
YEAR = re.compile(r"\b(1[6-9]|20)\d\d\b")
AGENT = "campus-hot-and-cold-fact-drafts/2.0 (educational project)"
try:   # python.org builds on macOS ship without system certificates
    import certifi
    TLS = ssl.create_default_context(cafile=certifi.where())
except ImportError:
    TLS = ssl.create_default_context()
CACHE = {}
FAILED = []   # lookups that never answered (throttled or down): the draft says so, so it isn't silently incomplete


def api(lang, **params):
    params.update(format="json", formatversion="2")
    url = f"https://{lang}.wikipedia.org/w/api.php?" + urllib.parse.urlencode(params)
    if url in CACHE:
        return CACHE[url]
    time.sleep(0.3)   # one request at a time, gently: parallel runs get throttled and answer nothing
    for attempt in range(4):
        try:
            request = urllib.request.Request(url, headers={"User-Agent": AGENT})
            with urllib.request.urlopen(request, timeout=20, context=TLS) as r:
                CACHE[url] = json.load(r)
                return CACHE[url]
        except urllib.error.HTTPError as error:
            if error.code != 429:
                return {}
            time.sleep(10 * (attempt + 1))
        except OSError as error:
            if isinstance(getattr(error, "reason", None), ssl.SSLError):
                sys.exit(f"TLS failed ({error}); pip install certifi")
            time.sleep(2)
    FAILED.append(params.get("srsearch") or params.get("titles"))
    return {}


def words(text):
    return [w for w in re.split(r"[\s\-–,.'’/&()]+", text) if w]


def distinctive(name, aliases):
    """The building's own words: not generic, not the university's, not 1-2 letter codes ("CL", "FG")."""
    own = {w.lower() for alias in aliases for w in words(alias)}
    name = re.sub(r"\(.*?\)", " ", name)
    return [w for w in words(name) if len(w) > 2 and w.lower() not in GENERIC and w.lower() not in own]


def has_phrase(text, tokens):
    """The tokens in order as a phrase (any spaces or hyphens between them), as whole words with their capitals (names
    are proper nouns: "Little" must not match "a little")."""
    pattern = r"(?<!\w)" + r"[\s\-–.]+".join(re.escape(t) for t in tokens) + r"(?!\w)"
    return re.search(pattern, text) is not None


def names_university(text, aliases):
    return any(re.search(re.escape(alias), text, re.I) for alias in aliases)


def clean(text):
    """One line of prose: no wiki section headings ("== References =="), no line breaks."""
    text = re.sub(r"^\s*=+[^=\n]*=+\s*$", " ", text, flags=re.M)
    return re.sub(r"\s+", " ", text).strip()


def sentences(text):
    paragraphs = re.split(r"\n\s*\n|\n(?=\s*=)", text)   # a sentence never runs across paragraphs or headings
    return [clean(s) for paragraph in paragraphs
            for s in re.split(r"(?<=[.!?])\s+(?=[A-ZÀ-Ý0-9«\"])", clean(paragraph)) if clean(s)]


def blank(sentence, name, tokens):
    out = sentence
    for variant in sorted({name, re.sub(r"\(.*?\)", "", name).strip(), " ".join(tokens)}, key=len, reverse=True):
        if variant:
            out = re.sub(re.escape(variant), "____", out, flags=re.I)
    for t in tokens:   # any word of the name left over still gives it away
        out = re.sub(r"(?<!\w)" + re.escape(t) + r"(?!\w)", "____", out, flags=re.I)
    return re.sub(r"(____[\s\-–]*)+", "____ ", out).strip()


def candidates(landmark, aliases, lang):
    name = landmark["name"]
    tokens = distinctive(name, aliases)
    full = words(re.sub(r"\(.*?\)", " ", name))   # the whole name: a sentence elsewhere must use all of it
    if len(full) < 2 and not tokens:
        return None, "too generic to search"
    found = []
    seen = set()
    queries = [landmark["wikipedia"]] if landmark.get("wikipedia") else []
    queries.append(f'"{" ".join(tokens or full)}" {aliases[0]}')
    for query in queries:
        hits = api(lang, action="query", list="search", srsearch=query, srlimit=4).get("query", {}).get("search", [])
        for hit in hits:
            title = hit["title"]
            if title in seen:
                continue
            seen.add(title)
            page = api(lang, action="query", prop="extracts", explaintext=1, titles=title)
            pages = page.get("query", {}).get("pages", [])
            text = pages[0].get("extract", "") if pages else ""
            if not text or not names_university(text, aliases):
                continue   # not this university: a namesake elsewhere
            names_building = any(w.lower() in BUILDING_WORDS for w in words(title))
            about = title == landmark.get("wikipedia") or (bool(tokens) and has_phrase(title, tokens) and names_building)
            parts = sentences(text)
            for i, sentence in enumerate(parts):
                if not 30 <= len(sentence) <= 260:
                    continue
                if not ((about and i < 6) or has_phrase(sentence, full)):
                    continue
                fact = blank(sentence, name, tokens or full)
                if fact.count("____") > 2 or len(fact.replace("____", "").strip()) < 25:
                    continue   # mostly the name: nothing left to learn
                found.append({
                    "kind": "history" if YEAR.search(sentence) else "well-known",
                    "source": {"title": title, "url": f"https://{lang}.wikipedia.org/wiki/"
                               + urllib.parse.quote(title.replace(" ", "_")), "about_the_building": about},
                    "original": sentence,
                    "context": " ".join(parts[max(0, i - 1):i + 2]),
                    "fact": fact,
                    "decision": None,
                })
                if len(found) >= 6:
                    return tokens, found
            time.sleep(0.2)
    return tokens, found


def main(ids):
    index = {c["id"]: c for c in json.load(open(ROOT / "src/main/resources/campus/packs/index.json"))["campuses"]}
    out_dir = ROOT / "docs" / "fact-drafts"
    out_dir.mkdir(parents=True, exist_ok=True)
    for campus in ids:
        config = json.load(open(ROOT / "tools" / "campuses" / f"{campus}.json"))
        aliases = ALIASES.get(campus) or [index[campus]["name"].split("—")[0].strip()]
        todo = [l for l in config["landmarks"] if not l.get("facts")]
        FAILED.clear()
        draft = {"campus": campus, "university": index[campus]["name"], "instructions": "docs/fact-drafts/README.md",
                 "landmarks": [], "no_candidates": []}
        for number, landmark in enumerate(todo, 1):
            print(f"  {campus} {number}/{len(todo)} {landmark['name']}", flush=True)
            tokens, found = None, []
            for lang in (["en", "fr"] if campus in FRENCH else ["en"]):
                tokens, found = candidates(landmark, aliases, lang)
                if isinstance(found, list) and found:
                    break
            if not isinstance(found, list) or not found:
                reason = found if isinstance(found, str) else "no sentence about it on Wikipedia"
                draft["no_candidates"].append({"osm": landmark["osm"], "name": landmark["name"], "reason": reason})
                continue
            for n, candidate in enumerate(found, 1):
                candidate["id"] = f"{landmark['osm']}-{n}"
            draft["landmarks"].append({"osm": landmark["osm"], "name": landmark["name"],
                                       "category": landmark.get("category"), "name_words": tokens,
                                       "candidates": found})
        draft["lookup_failures"] = list(FAILED)   # re-run the campus if this isn't empty
        with open(out_dir / f"{campus}.json", "w") as out:
            json.dump(draft, out, ensure_ascii=False, indent=1)
        total = sum(len(l["candidates"]) for l in draft["landmarks"])
        print(f"{campus}: {len(draft['landmarks'])}/{len(todo)} landmarks, {total} candidates, "
              f"{len(FAILED)} lookups failed")


if __name__ == "__main__":
    main(sys.argv[1:])
