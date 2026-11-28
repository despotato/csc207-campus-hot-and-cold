"""Drafts candidate hint facts for landmarks that have none, for a person to review. Never applies anything.

Usage: python3 -I tools/draft_facts.py <campus id> [<campus id> ...]

For each landmark in tools/campuses/<id>.json without "facts", searches Wikipedia (English; French too for Québec
campuses) for the building and keeps sentences that mention it, with its name blanked as ____ (as stored facts
are). Writes docs/fact-drafts/<id>.md: per landmark, the source article and up to five candidates, each marked
[well-known] (what students know) or [history] (has a year). Review rules (docs/ADD_A_CAMPUS.md): keep only true,
specific sentences that don't name the building, edit them into the "facts" list of tools/campuses/<id>.json
(well-known first, then historical), then run tools/apply_facts.py and tools/retarget_dailies.py from tomorrow.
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
GENERIC = {"pavillon", "building", "hall", "residence", "centre", "center", "complex", "the", "of", "and", "de", "la",
           "le", "des", "du", "for", "building-e1", "université", "university", "montréal", "faculté", "édifice"}
YEAR = re.compile(r"\b(1[6-9]|20)\d\d\b")
AGENT = "campus-hot-and-cold-fact-drafts/1.0 (educational project)"
try:   # python.org builds on macOS ship without system certificates
    import certifi
    TLS = ssl.create_default_context(cafile=certifi.where())
except ImportError:
    TLS = ssl.create_default_context()
CACHE = {}


def api(lang, **params):
    params.update(format="json", formatversion="2")
    url = f"https://{lang}.wikipedia.org/w/api.php?" + urllib.parse.urlencode(params)
    if url in CACHE:
        return CACHE[url]
    for attempt in range(3):
        try:
            request = urllib.request.Request(url, headers={"User-Agent": AGENT})
            with urllib.request.urlopen(request, timeout=15, context=TLS) as r:
                CACHE[url] = json.load(r)
                return CACHE[url]
        except urllib.error.HTTPError as error:
            if error.code != 429:
                return {}
            time.sleep(5 * (attempt + 1))
        except OSError as error:
            if isinstance(getattr(error, "reason", None), ssl.SSLError):
                sys.exit(f"TLS failed ({error}); pip install certifi")
            time.sleep(2)
    return {}


def core_tokens(name):
    name = re.sub(r"\(.*?\)", " ", name)
    # Two-letter building codes ("CL", "FG") match far too much.
    return [t for t in re.split(r"[\s\-–,.'’/&()]+", name) if t and t.lower() not in GENERIC and len(t) > 2]


def mentions(sentence, tokens):
    return bool(tokens) and all(re.search(r"(?<!\w)" + re.escape(t) + r"(?!\w)", sentence, re.I) for t in tokens)


def blank(sentence, name, tokens):
    out = sentence
    for variant in sorted({name, re.sub(r"\(.*?\)", "", name).strip(), " ".join(tokens)}, key=len, reverse=True):
        if variant:
            out = re.sub(re.escape(variant), "____", out, flags=re.I)
    for t in tokens:   # anything left of the name still gives it away
        out = re.sub(r"\b" + re.escape(t) + r"\b", "____", out, flags=re.I)
    return re.sub(r"(____[\s\-]*)+", "____ ", out).strip()


def sentences(text):
    text = re.sub(r"\n+=+[^=]+=+\n+", "\n", text)
    return [s.strip() for s in re.split(r"(?<=[.!?])\s+(?=[A-ZÀ-Ý0-9«\"])", text) if 30 <= len(s.strip()) <= 260]


def university_word(university):
    """The university's distinctive word ("Concordia", "Laval", "Western"), which a relevant article mentions."""
    words = [w for w in re.split(r"[\s,.'’]+", university) if len(w) > 3 and w.lower() not in
             {"university", "université", "universite", "college", "of", "main", "campus", "ontario"}]
    return words[0] if words else university


def candidates(landmark, university, lang):
    name, tokens = landmark["name"], core_tokens(landmark["name"])
    if not tokens:
        return None, []
    query = landmark.get("wikipedia") or f'"{" ".join(tokens)}" {university}'
    hits = api(lang, action="query", list="search", srsearch=query, srlimit=3).get("query", {}).get("search", [])
    for hit in hits:
        page = api(lang, action="query", prop="extracts", explaintext=1, titles=hit["title"])
        pages = page.get("query", {}).get("pages", [])
        text = pages[0].get("extract", "") if pages else ""
        if not mentions(text, [university_word(university)]):
            continue   # another place with a similar name
        about = mentions(hit["title"], tokens)   # an article about the building itself: its lead counts too
        found = []
        for i, s in enumerate(sentences(text)):
            if (about and i < 8) or mentions(s, tokens):
                fact = blank(s, name, tokens)
                if "____" in fact or about:
                    found.append(("history" if YEAR.search(fact) else "well-known", fact))
            if len(found) >= 5:
                break
        if found:
            return f"https://{lang}.wikipedia.org/wiki/" + urllib.parse.quote(hit["title"].replace(" ", "_")), found
        time.sleep(0.2)
    return None, []


def main(ids):
    index = {c["id"]: c for c in json.load(open(ROOT / "src/main/resources/campus/packs/index.json"))["campuses"]}
    out_dir = ROOT / "docs" / "fact-drafts"
    out_dir.mkdir(parents=True, exist_ok=True)
    for campus in ids:
        config = json.load(open(ROOT / "tools" / "campuses" / f"{campus}.json"))
        university = index[campus]["name"].split("—")[0].strip()
        lines = [f"# Fact drafts: {index[campus]['name']}", "",
                 "Drafted by tools/draft_facts.py from Wikipedia. **Unreviewed: nothing here is in the game yet.**",
                 "Keep only true, specific sentences that don't give the name away; copy them into the landmark's",
                 f"`facts` in tools/campuses/{campus}.json (well-known first, then history). `____` is the blanked name.", ""]
        empty = []
        todo = [l for l in config["landmarks"] if not l.get("facts")]
        for number, landmark in enumerate(todo, 1):
            print(f"  {campus} {number}/{len(todo)} {landmark['name']}", flush=True)
            source, found = None, []
            for lang in (["en", "fr"] if campus in FRENCH else ["en"]):
                source, found = candidates(landmark, university, lang)
                if found:
                    break
            if not found:
                empty.append(landmark["name"])
                continue
            lines += [f"## {landmark['name']}  (`{landmark['osm']}`)", f"Source: {source}", ""]
            lines += [f"- [ ] [{kind}] {fact}" for kind, fact in found]
            lines.append("")
        lines += ["## No candidates found", "",
                  "These need a source by hand (campus website, building history page) or stay fact-free:", ""]
        lines += [f"- {name}" for name in empty] or ["- (none)"]
        (out_dir / f"{campus}.md").write_text("\n".join(lines) + "\n")
        print(f"{campus}: {len(todo) - len(empty)}/{len(todo)} landmarks with candidates")


if __name__ == "__main__":
    main(sys.argv[1:])
