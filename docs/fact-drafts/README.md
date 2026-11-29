# Reviewing fact drafts

`tools/draft_facts.py` drafted these from Wikipedia. **Nothing here is in the game until it is reviewed and applied.**
These rules are written for a reviewer working **offline** (for example Codex in a sandbox): every candidate carries
the sentence it came from and the sentences around it, so you never need to open a link. If the context doesn't
make a candidate clearly true *and* clearly about this building, drop it.

## What facts are for

Each landmark can have up to two facts. The game uses them as hints once the player has found the zone:

- **normal hint**: the first fact, something students know (what's inside, what it's used for, what it's known for);
- **hard hint**: the second fact, a piece of history. It **must contain a year** (1600–2099).

With only one fact, the hard hint uses it, so a single fact should be the historical one.

## Your job, per candidate

Each file is `<campus>.json`. For every candidate under `landmarks[].candidates[]`, set `"decision"` to:

- `"keep"`: the fact is true according to `original`/`context`, is about **this** building (not the university, a
  person it's named after, a city, or another building), and would help a student recognise it;
- `"drop"`: anything else. When in doubt, drop.

You may edit `"fact"` to tidy it (cut a trailing clause, fix the grammar around `____`), but:

- **never add information** that isn't in `original`. Shorten or reword only; `tools/apply_fact_review.py` refuses a fact
  whose words don't come from `original`;
- **never name the building**: `____` stands for its name. Also avoid the distinctive words of its name (e.g. "Saugeen"),
  the person it's named after, or any phrase that makes it obvious. The apply script runs the game's own check
  (`LandmarkNames.givesAway`) and refuses leaks;
- write a complete sentence that makes sense without the context.

Keep **at most two** per landmark: at most one without a year (the normal hint) and at most one with a year (the hard
hint). Drop the rest. Prefer candidates whose `source.about_the_building` is true.

Don't touch `no_candidates`: those buildings need a source found by a person.

## Checking and applying

```
python3 -I tools/apply_fact_review.py docs/fact-drafts/<campus>.json --check   # report problems, change nothing
python3 -I tools/apply_fact_review.py docs/fact-drafts/<campus>.json           # write kept facts into tools/campuses/<campus>.json
```

Then, as for any fact change (docs/ADD_A_CAMPUS.md):

```
python3 -I tools/apply_facts.py tools/campuses/<campus>.json src/main/resources/campus/packs/<campus>.json
python3 -I tools/retarget_dailies.py tools/campuses/<campus>.json src/main/resources/campus/packs/<campus>.json <tomorrow>
python3 -I tools/rezone_dailies.py tools/campuses/<campus>.json src/main/resources/campus/packs/<campus>.json <tomorrow>
python3 -I tools/repair_daily_starts.py tools/campuses/<campus>.json src/main/resources/campus/packs/<campus>.json
mvn verify
```

Landmarks that already have facts in the config are never overwritten.
