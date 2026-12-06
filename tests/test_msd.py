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
        if "X PMCP_AA_OUTPUT own-store" not in idx:
            fails += 1
            print("FAIL: writer key not marked X")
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
