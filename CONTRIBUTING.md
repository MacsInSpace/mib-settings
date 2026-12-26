# Contributing

Work in your own fork and open a pull request against `main`: one topic per pull
request, with the car it ran on (make, full firmware train `MHI2_...`), what you did
and the log lines that show it. No car? Say so, that's fine for docs and tools.

To add your app's settings you don't need to change this repository at all: see
[docs/ADD_YOUR_APP.md](docs/ADD_YOUR_APP.md).

<a id="rules-for-every-pull-request"></a>
## Rules for every pull request

These are [mib-cluster-map's rules](https://github.com/MacsInSpace/mib2h-cluster-map/blob/main/CONTRIBUTING.md#rules-for-every-pull-request),
with the same numbers, worded for this project. Each comes from something that went
wrong on a real car. The background is in [docs/RULES_AND_TRAPS.md](docs/RULES_AND_TRAPS.md).
Run the checks before you push:

```sh
sh tests/test_rules.sh       # the rules below that a script can check
python3 tests/test_msd.py
python3 tools/msd.py tests/fixtures/test-app.msd build && sh tests/test_mset.sh
```

### 1. Check, then back up, then write

Nothing is written to the unit until the checks have passed: the right train, the
partition takes a test write, there is room, the files are what we expect. Then back up
what will change, prove the copy, write to a temporary file, put it in place and read it
back. A failure before the write leaves the unit as it was and says so.

### 2. Everything you add, the uninstall removes

It must work from any half-installed state, and never remove a file that `lsd.sh` still
loads.

### 3. The unit's shell and commands

The shell is **pdksh 5.2.14** and the toolbox is small.

- **Not on every unit:** `printf`, `tr`, `cmp`, `diff`, `seq`, `cut`, `sort`, `rmdir`,
  `date`, `cksum`. Use `awk` and `sed`.
- `expr` exits 1 when the result is 0. `grep` takes `\|` as plain text: use
  `grep -e A -e B`.
- Never end a block with `A && B` in a `set -e` script; no `! cmd` as a statement;
  `echo` expands backslashes.
- **`/tmp` is RAM (`/dev/shmem`): files only, no `mkdir`, no rename.** A lock is a file
  made with `set -C`.
- `tests/test_rules.sh` runs three linters over every script. `tools/unit_shell_lint.py` and
  `tools/check_scripts.py` are the same file in mib-cluster-map: change both.
- `df` output differs between units: pick the line by mount point.
- `/mnt/system` is tiny. Files go on `/mnt/app`.

### 4. The card is not always `/fs/sda0`

Find files from where the script runs (`dirname "$0"`). Menu screens (`.esd`) use
`/fs/sda0` by convention; the install rewrites them to the real card.

### 5. Every log in `/tmp` has a size cap

64 KB. Its name goes in `tests/test_rules.sh` with a check for the cap.

### 6. No personal data in logs or commits

No addresses, routes, names, phone numbers, VINs or IMSIs. Never commit run logs, unit
files or photos with a VIN.

### 7. Off by default

A feature ships off. The page and tile are offered only on trains they were tested on.
A change for one car must not change anything for the others.

### 8. Java in the menu

- Class version 46, built through the system's `build.sh`. No `StringBuilder`: join
  strings with `StringBuffer`.
- Wrap every hook in `catch (Throwable)` and fall back to the stock behaviour. A missing
  class is an `Error`, which `catch (Exception)` does not catch.
- Change the car's widgets only on the HMI thread, and never block that thread.
- Nothing polls faster than every 2 s.
- Nothing about one app in the page's code: what it shows comes from the app's `.msd`.
- No paths from your own machine in build scripts.
- Pin each factory class file you patch, converted with jxe2jar 9eeb45bb (another
  converter gives another file), and build from the train's own file: never ship one
  train's patched copy to another. A train that needs its own build names its jar in
  `TRAINS`.
- No fixed screen positions: place the page from the canvas it finds, and leave the menu
  stock on a size you haven't tested.
- `@Override` on every method that overrides a factory class's. When a firmware changes
  that method's signature (VWG11's `paintImage` has no tint argument), the build fails
  instead of shipping a method nobody calls.
- A change for one firmware generation goes in that generation's variant script
  (`system/vw/vwg11/variant.py`), which edits a copy of the sources at build time; every
  edit there must match exactly once, so a change to the shared sources stops the build.

### 9. What not to commit

No firmware files and nothing copied out of them (`lsd.jxe`, classes taken from it,
patched or not), and no build output (`.class`, `.jar`, `build/`).

### 10. Settings and docs

- A setting is `apply install` only when its app's installer really has to run. If the
  running software reads it again, it can be changed on the page (`connect`, `reboot` or
  `live`).
- Show owners only what works on their unit: `only` for a train, `needs` for what the
  app's installer found there. Don't list an option that can't do anything.
- A new row for mib-cluster-map also goes in its green menu and its docs (`docs/Settings.md`,
  `docs/SettingsPage.md`); its `tools/menu_docs_check.py --page apps/mib-cluster-map.msd`
  says what is missing.
- When something differed between firmwares (a class, a widget id, a size, a signature),
  write it in the pull request, and in
  [RULES_AND_TRAPS](docs/RULES_AND_TRAPS.md) when the next port would hit it too.
- A file the installer copies is packed by `tools/package_vw.sh`, `package_audi.sh` or `package_audi_old.sh`, and
  the card tests take it from the packed card, not from the source folder (a tile picture
  passed its test and was missing from the card).
- A change to the `.msd` format goes in [spec/MSD.md](spec/MSD.md) in the same pull request.
- The page never runs a script itself: a setting with a `writer` and every `action` go
  through `mset.sh` (`set`, `run`), which runs only the path the app's index names. A
  writer writes the KEY line, so `mset.sh` can read the value back.
- Choose `apply` by when the app reads the value again, checked in a car log: a
  setting read at the next phone connection is `connect`, not `reboot`.

### 11. Stacked pull requests

If one builds on another, base it on that one, not side by side on `main`.

### 12 to 15

Cluster-map only (video sizes, `profiles.conf`, its third-party jars, focus control).
One part of 13 applies here: match a train with or without its `_1`/`_2` suffix.
