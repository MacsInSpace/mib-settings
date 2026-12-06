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
APP_ID = re.compile(r"^[a-z0-9-]+$")
KEY = re.compile(r"^[A-Za-z0-9_.-]+$")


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
    one(app, "title")
    seen = set()
    level = "normal"
    for e in elems[1:]:
        t, p = e["type"], e["props"]
        if t == "group":
            level = one(e, "level", False) or "normal"
            if level not in LEVEL:
                raise MsdError(f"line {e['line']}: level {level}")
            e["level"] = level
            continue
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
            if not run.startswith("/") or not SAFE.match(run):
                raise MsdError(f"line {e['line']}: run must be an absolute path without spaces")
        for v in e.get("values", []):
            if not SAFE.match(v):
                raise MsdError(f"line {e['line']}: value {v!r} has characters that aren't allowed")
        d = one(e, "default", False)
        if d is not None and "values" in e and d not in e["values"]:
            raise MsdError(f"line {e['line']}: default {d} not in values")
    return elems


def index(elems):
    app = elems[0]
    p = app["props"]
    out = [f"app {app['name']}", f"store {p['store'][0]} {p['store'][1]}"]
    for k in ("remount", "notify"):
        if k in p:
            out.append(f"{k} {p[k][0]}")
    for e in elems[1:]:
        t = e["type"]
        if t in ("switch", "tristate", "choice"):
            out.append(f"C {e['name']} {e['apply']} " + " ".join(e["values"]))
        elif t == "slider":
            lo, hi, st = e["limits"]
            out.append(f"R {e['name']} {e['apply']} {lo} {hi} {st}")
        elif t == "info":
            out.append(f"I {e['name']}")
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
