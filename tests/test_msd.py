#!/usr/bin/env python3
"""Checks tools/msd.py: every shipped and example definition passes, bad ones fail."""
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
MSD = ROOT / "tools" / "msd.py"
HEAD = 'app x\n    title "X"\n    store kv "/mnt/app/x.conf"\n'
BAD = {
    "store on a card": 'app x\n    title "X"\n    store kv "/fs/sda0/x.conf"\n',
    "action on a fixed card": HEAD + 'action s\n    label "S"\n    run "/fs/sdb0/s.sh"\n',
    "flag holds a choice": HEAD + 'choice A\n    label "A"\n    store flag "/mnt/app/a"\n    values 1 2\n',
    "flag switch values": HEAD + 'switch A\n    label "A"\n    store flag "/mnt/app/a"\n    on 1\n    off 0\n',
    "field without kv": HEAD + 'switch A\n    label "A"\n    store file "/mnt/app/a"\n    field x\n    on 1\n    off 0\n',
    "missing not a value": HEAD + 'choice A\n    label "A"\n    values 1 2\n    missing 3\n',
    "alias to unknown": HEAD + 'choice A\n    label "A"\n    values 1 2\n    alias yes 3\n',
    "shell characters": HEAD + 'choice A\n    label "A"\n    values "1;reboot" 2\n',
    "relative writer": 'app x\n    title "X"\n    store kv "/mnt/app/x.conf"\n    writer "w.sh"\nswitch A\n    label "A"\n    on 1\n    off 0\n',
    "two apps": HEAD + 'app y\n',
    "needs without facts": HEAD + 'switch A\n    label "A"\n    on 1\n    off 0\n    needs hw\n',
    "needs with capitals": 'app x\n    title "X"\n    store kv "/mnt/app/x.conf"\n    facts X_HAS\nswitch A\n    label "A"\n    on 1\n    off 0\n    needs Hw\n',
    "under without a name": HEAD + 'group "G"\n    under\nswitch A\n    label "A"\n    on 1\n    off 0\n',
    "under too deep": HEAD + 'group "G"\n    under a b c d\nswitch A\n    label "A"\n    on 1\n    off 0\n',
    "a group that is also a submenu": HEAD + 'group "G"\nswitch A\n    label "A"\n    on 1\n    off 0\ngroup "H"\n    under G\nswitch B\n    label "A"\n    on 1\n    off 0\n',
    "facts on a dir store": 'app x\n    title "X"\n    store dir "/mnt/app/x"\n    facts X_HAS\n',
}


def run(path, out):
    return subprocess.run([sys.executable, str(MSD), str(path), str(out)], capture_output=True, text=True)


def main():
    fails = 0
    with tempfile.TemporaryDirectory() as t:
        t = Path(t)
        for f in sorted(list((ROOT / "apps").glob("*.msd")) + list((ROOT / "examples").glob("*.msd"))):
            r = run(f, t)
            if r.returncode != 0:
                fails += 1
                print(f"FAIL: {f.name}: {r.stderr.strip()}")
        idx = (t / "chrzanowy-aid-carplay.idx").read_text()
        if "W PMCP_AA_OUTPUT /mnt/app/carplaymaps/mset_writer.sh" not in idx or "X PMCP_AA_OUTPUT" in idx:
            fails += 1
            print("FAIL: writer key not indexed as C + W")
        if "X SPEEDLIMIT_MODE own-store" not in idx:
            fails += 1
            print("FAIL: own-store key not marked X")
        cm = (t / "mib-cluster-map.idx").read_text()
        if "A restart /mnt/app/eso/lib/gal_dualscreen/soft_restart.sh" not in cm or "W CLUSTERMAP_PICTURE " not in cm:
            fails += 1
            print("FAIL: cluster-map restart action or picture writer not indexed")
        # every setting that names a writer gets its W line, whatever its type (a slider's was
        # missing: the page said "Saved" and nothing moved, Golf, 2026-12-24)
        for f in list((ROOT / "apps").glob("*.msd")) + list((ROOT / "examples").glob("*.msd")):
            key = own = None
            for line in f.read_text().splitlines() + ["info END"]:
                w = line.split()
                if line[:1].strip() and w and w[0] in ("switch", "choice", "slider", "tristate", "info", "action", "group"):
                    key, own = (w[1] if len(w) > 1 else None), False
                elif key and w[:1] == ["store"]:
                    own = True
                elif key and w[:1] == ["writer"] and not own:
                    if f"W {key} " not in (t / f"{f.stem}.idx").read_text():
                        fails += 1
                        print(f"FAIL: {f.name}: {key} has a writer but no W line")
        for name, text in BAD.items():
            p = t / "bad.msd"
            p.write_text(text)
            if run(p, t).returncode == 0:
                fails += 1
                print(f"FAIL: accepted: {name}")
    print(f"msd: {'ok' if not fails else str(fails) + ' failed'}")
    return 1 if fails else 0


if __name__ == "__main__":
    sys.exit(main())
