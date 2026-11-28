"""The daily schedule as stored in packs: encoded, so the answers aren't readable in the repo, the jar or the browser.

Each date's puzzle is JSON XOR-ed with a keystream from the campus and date, base64-encoded, under a hashed key
("dailyCodes"). The game decodes one date at a time (Java DailyCodes, page packDaily). This is obfuscation, not
secrecy: the app runs on the player's own machine. Tools work on the plain schedule: call unpack() after loading a
pack and pack() before saving it.
"""
import base64
import datetime
import json

FIRST, LAST = datetime.date(2026, 1, 1), datetime.date(2031, 12, 31)   # dates a schedule may cover


def fnv(text):
    h = 0x811C9DC5
    for byte in text.encode("utf-8"):
        h ^= byte
        h = (h * 0x01000193) & 0xFFFFFFFF
    return h


def _xor(campus_id, date, data):
    x = fnv(f"{campus_id}|{date}|key") or 1
    out = bytearray()
    for byte in data:
        x = (x ^ (x << 13)) & 0xFFFFFFFF
        x ^= x >> 17
        x = (x ^ (x << 5)) & 0xFFFFFFFF
        out.append(byte ^ (x & 255))
    return bytes(out)


def key(campus_id, date):
    return f"{fnv(f'{campus_id}|{date}|day'):08x}"


def encode(campus_id, date, puzzle):
    data = json.dumps(puzzle, separators=(",", ":")).encode("ascii")
    return key(campus_id, date), base64.b64encode(_xor(campus_id, date, data)).decode("ascii")


def decode(campus_id, date, code):
    return json.loads(_xor(campus_id, date, base64.b64decode(code)))


def unpack(pack):
    """Gives the pack a plain "daily" schedule (from its dailyCodes, if it has them). Returns the pack."""
    if "dailyCodes" in pack:
        codes = pack.pop("dailyCodes")
        daily = {}
        day = FIRST
        while day <= LAST:
            code = codes.get(key(pack["id"], day.isoformat()))
            if code:
                daily[day.isoformat()] = decode(pack["id"], day.isoformat(), code)
            day += datetime.timedelta(days=1)
        if len(daily) != len(codes):
            raise ValueError(f"{pack['id']}: {len(codes) - len(daily)} daily codes fall outside {FIRST}..{LAST}")
        pack["daily"] = daily
    return pack


def pack(pack_json):
    """Replaces a plain "daily" schedule with dailyCodes, in place of it (key order kept). Returns the pack."""
    if "daily" not in pack_json:
        return pack_json
    out = {}
    for k, v in pack_json.items():
        if k == "daily":
            out["dailyCodes"] = dict(encode(pack_json["id"], d, p) for d, p in sorted(v.items()))
        else:
            out[k] = v
    return out
