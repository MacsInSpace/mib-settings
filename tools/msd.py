#!/usr/bin/env python3
"""Check a settings definition (.msd) and write APP.idx, the compact index that
core/sh/mset.sh and the native pages read on the unit.

Usage: msd.py APP.msd OUTDIR
"""
import re
import shlex
import sys
from pathlib import Path

ELEMENTS = {"app", "group", "switch", "tristate", "choice", "slider", "info", "action"}
APPLY = {"live", "connect", "reboot", "install"}
LEVEL = {"normal", "advanced"}
SAFE = re.compile(r"^[A-Za-z0-9_.:/+-]+$")  # no spaces, quotes or shell characters
REPEATABLE = {"alias"}
ITEM_STORES = {"kv", "file", "flag"}
APP_ID = re.compile(r"^[a-z0-9-]+$")
KEY = re.compile(r"^[A-Za-z0-9_.-]+$")
# cards mount at /fs/sda0, /fs/sdb0, /fs/usb0 ... depending on the slot; never fix one
CARD_FIXED = re.compile(r"^/fs/(sd|usb)[a-z0-9]*/")
# "only": train patterns, * matches any run of characters (MHI2_ER_VWG13_P4521_2, *_AU57x_*)
TRAIN_PATTERN = re.compile(r"^[A-Za-z0-9_*]+$")
# "under": the submenus a group sits in, outermost first
MAX_UNDER = 3
# "needs": words the app's facts value must hold (what its installer found on the unit)
NEED_WORD = re.compile(r"^[a-z0-9_]+$")


class MsdError(Exception):
    pass


def parse(path):
    elems, cur = [], None
    for n, raw in enumerate(Path(path).read_text(encoding="utf-8").splitlines(), 1):
        line = _strip_comment(raw)
        if not line.strip():
            continue
        try:
            toks = shlex.split(line)
        except ValueError as e:
            raise MsdError(f"{path}:{n}: {e}")
        if not raw[0].isspace():
            if toks[0] not in ELEMENTS:
                raise MsdError(f"{path}:{n}: unknown element {toks[0]!r}")
            if len(toks) != 2:
                raise MsdError(f"{path}:{n}: {toks[0]} needs exactly one name")
            cur = {"type": toks[0], "name": toks[1], "line": n, "props": {}}
            elems.append(cur)
        else:
            if cur is None:
                raise MsdError(f"{path}:{n}: property before any element")
            if toks[0] in REPEATABLE:
                cur["props"].setdefault(toks[0], []).append(toks[1:])
            else:
                cur["props"][toks[0]] = toks[1:]
    return validate(path, elems)


def _strip_comment(raw):
    out, q = [], False
    for ch in raw:
        if ch == '"':
            q = not q
        if ch == "#" and not q:
            break
        out.append(ch)
    return "".join(out).rstrip()


def one(e, prop, required=True):
    v = e["props"].get(prop)
    if v is None:
        if required:
            raise MsdError(f"line {e['line']}: {e['type']} {e['name']} needs {prop}")
        return None
    if len(v) != 1:
        raise MsdError(f"line {e['line']}: {prop} takes one value")
    return v[0]


def validate(path, elems):
    if not elems or elems[0]["type"] != "app":
        raise MsdError(f"{path}: the first element must be app")
    if sum(e["type"] == "app" for e in elems) != 1:
        raise MsdError(f"{path}: exactly one app element")
    app = elems[0]
    if not APP_ID.match(app["name"]):
        raise MsdError(f"{path}: app id must be a-z 0-9 -")
    st = app["props"].get("store")
    if not st or len(st) != 2 or st[0] not in ("kv", "dir", "flag") or not st[1].startswith("/"):
        raise MsdError(f"{path}: app needs store kv|dir|flag /absolute/path")
    if CARD_FIXED.match(st[1]):
        raise MsdError(f"{path}: the store must be on the unit, not on a card")
    one(app, "title")
    rem = one(app, "remember", False)
    if rem is not None and (not rem.startswith("/") or not SAFE.match(rem) or CARD_FIXED.match(rem)):
        raise MsdError(f"{path}: remember must be a /path on the unit")
    facts = one(app, "facts", False)
    if facts is not None and (not KEY.match(facts) or st[0] != "kv"):
        raise MsdError(f"{path}: facts names one key of the app's kv store")
    seen = set()
    places = {}  # full place of a group or submenu -> which of the two it is
    level = "normal"
    only = None
    needs = None
    for e in elems[1:]:
        t, p = e["type"], e["props"]
        if t == "group":
            level = one(e, "level", False) or "normal"
            if level not in LEVEL:
                raise MsdError(f"line {e['line']}: level {level}")
            e["level"] = level
            only = _only(e)
            needs = _needs(e, facts)
            _place(e, places)
            continue
        e["only"] = _only(e) or only
        e["needs"] = _needs(e, facts) or needs
        if not KEY.match(e["name"]):
            raise MsdError(f"line {e['line']}: bad key {e['name']!r}")
        if e["name"] in seen:
            raise MsdError(f"line {e['line']}: {e['name']} defined twice")
        seen.add(e["name"])
        one(e, "label")
        e["level"] = one(e, "level", False) or level
        if e["level"] not in LEVEL:
            raise MsdError(f"line {e['line']}: level {e['level']}")
        ap = one(e, "apply", False) or "reboot"
        if ap not in APPLY:
            raise MsdError(f"line {e['line']}: apply {ap}")
        e["apply"] = ap
        own = p.get("store")
        e["own"] = None
        if own is not None and t in ("switch", "tristate", "choice", "slider", "info"):
            if len(own) != 2 or own[0] not in ITEM_STORES or not own[1].startswith("/") or not SAFE.match(own[1]):
                raise MsdError(f"line {e['line']}: store kv|file|flag /absolute/path")
            if CARD_FIXED.match(own[1]):
                raise MsdError(f"line {e['line']}: the store must be on the unit, not on a card")
            e["own"] = own
        kind = own[0] if e["own"] else st[0]
        fld = one(e, "field", False)
        if fld is not None and (kind != "kv" or not KEY.match(fld)):
            raise MsdError(f"line {e['line']}: field is only for a kv store")
        miss = one(e, "missing", False)
        w = one(e, "writer", False) or one(app, "writer", False)
        if w is not None and (not w.startswith("/") or not SAFE.match(w) or CARD_FIXED.match(w)):
            raise MsdError(f"line {e['line']}: writer must be a /path on the unit")
        e["writer"] = w
        fits = one(e, "fits", False)
        if fits is not None and (t != "choice" or not KEY.match(fits)):
            raise MsdError(f"line {e['line']}: fits KEY is for a choice: offer only the values listed in KEY")
        e["fits"] = fits
        aliases = p.get("alias") or []
        for a in aliases:
            if len(a) != 2:
                raise MsdError(f"line {e['line']}: alias RAW VALUE")
        if kind == "flag" and t not in ("switch", "info"):
            raise MsdError(f"line {e['line']}: a flag store only holds switches")
        if kind == "flag" and t == "switch" and sorted([one(e, "on"), one(e, "off")]) != ["absent", "present"]:
            raise MsdError(f"line {e['line']}: flag switch: on and off are absent / present")
        if t == "switch":
            e["values"] = [one(e, "on"), one(e, "off")]
            e["names"] = ["On", "Off"]
        elif t in ("tristate", "choice"):
            vals = p.get("values") or []
            if t == "tristate" and len(vals) != 3:
                raise MsdError(f"line {e['line']}: tristate needs 3 values (auto first)")
            if t == "choice" and not 2 <= len(vals) <= 16:
                raise MsdError(f"line {e['line']}: choice needs 2-16 values")
            names = p.get("names") or vals
            if len(names) != len(vals):
                raise MsdError(f"line {e['line']}: names and values differ in count")
            e["values"], e["names"] = vals, names
        elif t == "slider":
            lim = p.get("limits") or []
            if len(lim) != 3 or not all(re.match(r"^-?\d+$", x) for x in lim):
                raise MsdError(f"line {e['line']}: limits MIN MAX STEP (integers)")
            lo, hi, step = map(int, lim)
            if lo >= hi or step <= 0:
                raise MsdError(f"line {e['line']}: limits out of order")
            e["limits"] = (lo, hi, step)
        elif t == "action":
            run = one(e, "run")
            if not SAFE.match(run) or not (run.startswith("/") or run.startswith("card:")):
                raise MsdError(f"line {e['line']}: run must be /path on the unit or card:FOLDER/FILE, no spaces")
            if CARD_FIXED.match(run):
                raise MsdError(f"line {e['line']}: don't fix the card's mount point; use card:{run.split('/', 3)[-1]}")
        for v in e.get("values", []):
            if not SAFE.match(v):
                raise MsdError(f"line {e['line']}: value {v!r} has characters that aren't allowed")
        d = one(e, "default", False)
        if d is not None and "values" in e and d not in e["values"]:
            raise MsdError(f"line {e['line']}: default {d} not in values")
        if miss is not None and "values" in e and miss not in e["values"]:
            raise MsdError(f"line {e['line']}: missing {miss} not in values")
        for a in aliases:
            if "values" in e and a[1] not in e["values"]:
                raise MsdError(f"line {e['line']}: alias {a[0]} -> {a[1]}: not one of the values")
    return elems


def _needs(e, facts):
    words = e["props"].get("needs")
    if words is None:
        return None
    if facts is None:
        raise MsdError(f"line {e['line']}: needs, but the app names no facts key")
    if not words or not all(NEED_WORD.match(w) for w in words):
        raise MsdError(f"line {e['line']}: needs takes words (a-z, 0-9, _)")
    return words


def _place(e, places):
    under = e["props"].get("under", [])
    if "under" in e["props"] and not 1 <= len(under) <= MAX_UNDER:
        raise MsdError(f"line {e['line']}: under takes 1 to {MAX_UNDER} submenu names")
    if not all(x.strip() for x in under) or (under and not e["name"].strip()):
        raise MsdError(f"line {e['line']}: empty name in a submenu")
    full = tuple(under) + (e["name"],)
    if places.setdefault(full, "group") != "group":
        raise MsdError(f"line {e['line']}: {' > '.join(full)} is a group and a submenu")
    for i in range(1, len(full)):
        if places.setdefault(full[:i], "submenu") != "submenu":
            raise MsdError(f"line {e['line']}: {' > '.join(full[:i])} is a group and a submenu")


def _only(e):
    pats = e["props"].get("only")
    if pats is None:
        return None
    if not pats or not all(TRAIN_PATTERN.match(x) for x in pats):
        raise MsdError(f"line {e['line']}: only takes train patterns (letters, digits, _ and *)")
    return pats


def index(elems):
    app = elems[0]
    p = app["props"]
    out = [f"app {app['name']}", f"store {p['store'][0]} {p['store'][1]}"]
    for k in ("remount", "notify", "remember"):
        if k in p:
            out.append(f"{k} {p[k][0]}")
    for e in elems[1:]:
        t = e["type"]
        if t in ("switch", "tristate", "choice", "slider") and e.get("own"):
            # stores this mset.sh doesn't write itself yet; it refuses these keys
            out.append(f"X {e['name']} own-store")
        if t in ("switch", "tristate", "choice"):
            out.append(f"C {e['name']} {e['apply']} " + " ".join(e["values"]))
        elif t == "slider":
            lo, hi, st = e["limits"]
            out.append(f"R {e['name']} {e['apply']} {lo} {hi} {st}")
        if t in ("switch", "tristate", "choice", "slider") and e.get("writer") and not e.get("own"):
            # the app's own setter does the write (mset.sh set_by_writer)
            out.append(f"W {e['name']} {e['writer']}")
        if t == "info":
            out.append(f"I {e['name']}")
        elif t == "action":
            out.append(f"A {e['name']} {one(e, 'run')}")
    return "\n".join(out) + "\n"


def main(argv):
    if len(argv) < 3:
        print(__doc__)
        return 2
    try:
        elems = parse(argv[1])
    except MsdError as e:
        print("ERROR:", e, file=sys.stderr)
        return 1
    outdir = Path(argv[2])
    outdir.mkdir(parents=True, exist_ok=True)
    aid = elems[0]["name"]
    (outdir / f"{aid}.idx").write_text(index(elems))
    print(f"wrote {outdir}/{aid}.idx")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
