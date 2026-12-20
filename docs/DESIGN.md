# mib-settings: design (draft 1, 2026-12-06)

Working name. One settings app on the head unit that any MIB mod can register its
options with. One app per tab or page. It reads and writes each app's own config
file; it never becomes the owner of an app's settings.

## Goals

- An app author writes one small text file (a **settings definition**, `.msd`)
  describing their options. Nothing else.
- Owners get one place on the unit for all their mods' options, with the current
  value shown.
- Works on VW, Skoda, SEAT and Audi MHI2. Where the native page isn't ported yet,
  the same definition gives a green-menu screen instead.
- Safe: no write without checking and backing up first; a bad definition or a
  missing class must never take the HMI down.

Non-goals: discovery of unknown apps (too many apps, too many formats); changing
how any app stores its settings; running app logic.

## Modules

```
 apps/              (1) app side: one .msd per app, shipped and registered by that app
   mib-cluster-map.msd
 core/              shared, platform-neutral: parser, model, store backends, write rules
   java/            J9 / JCL Foundation 1.1, Java 1.4 syntax, StringBuffer, no generics
   sh/mset.sh       pdksh 5.2.14 setter/reader, for installers and SSH
 system/            (2) system side: one front-end per HMI family
   vw/              de.vw.mib  (VW, Skoda, SEAT): page of its own, opened from a tile on the menu grid
   audi-evo/        de.audi.atip evo high (A4 B9, Q7 4M, MHI2Q): page in Connectivity
   audi-old/        de.audi.atip without evo high (A6/A7 C7.5, A3): see AUDI_OLD.md
 tools/
   msd.py           checks a .msd, writes the index (.idx)
   mset_lint.py     checks a .msd (planned)
```

The two system front-ends share `core/java`; only the page-building code differs.
`audi-old` (A6/A7 C7.5, A3) is the third front-end.

## Registration (no discovery)

- The framework installs to `$ROOT` (found at install time, written to
  `$ROOT/ROOT`; never a hard-coded mount point).
- An app registers by copying its `.msd` (and the generated `.idx`) into
  `$ROOT/apps/`. It unregisters by deleting them. Its own installer and uninstaller
  do this; the framework provides `mset.sh register <file>` / `unregister <app>`.
- The `.msd` names the app's store with an absolute path the app's installer fills
  in, because only the app knows where it put its file.
- Missing store file = the app's tab shows "not installed" and nothing can be set.

## Settings definition (`.msd`)

Written in the same style as GEM's `.esd`, which this community already knows.
Full format: [`spec/MSD.md`](../spec/MSD.md). Element types, taken from what the
five reference projects actually use:

| Element | Shown as | Examples |
|---|---|---|
| `switch` | on/off | splash, add NavActiveIgnore |
| `tristate` | auto / on / off | our `auto` lines; harman-f `nav_night auto/light/dark` |
| `choice` | pick one from a list | day/night 0/1/2; tomasz layouts |
| `slider` | number, min/max/step | frame rate, DPI, log size |
| `info` | read-only value | cockpit context set by the installer |
| `action` | button that runs the app's script | Save logs, Status check |
| `group` | heading / sub-page | "Picture", "Buttons", "Advanced" |

Per setting: `label` (with optional per-language lines), `default`, `apply`
(`live`, `connect` = next phone connection, `reboot`, `install`), `level`
(`normal`, `advanced`), `help` (one line). Values are stored exactly as the app
expects them (`hw`, `0`, `auto`...); the UI shows `names`.

## Stores (backends)

Only what the reference apps already use:

| `store` | Layout | Used by |
|---|---|---|
| `kv FILE` | `KEY=VALUE` lines; comments and unknown lines kept as they are | ours, chrzanowy |
| `dir DIR` | one file per key, file content = value (cap 192 bytes) | harman-f, chrzanowy, kamgurgul |
| `flag DIR` | key on = file absent, off = file `KEY` present (or the reverse) | kamgurgul |

Per-setting stores, `field`, `missing`, `alias` and an app `writer` (spec 1.1) cover
tomasz's checksummed files and kamgurgul's mixed files; see spec/MSD.md.

DSIPersistence is deliberately not a backend in v1 (no backup path, unit storage).

## Write rules (same in Java and shell)

1. Validate the value against the definition (type, list, min/max). Refuse otherwise.
2. Check: store exists, is a regular file (no symlink), is writable, key line is
   unique; the filesystem is mounted read-write (remount only the app's own mount,
   and only if the definition allows it).
3. Back up: first change per boot copies the store to `STORE.mset-bak`
   (cluster-map rule 14), checked by size/compare before going on.
4. Write `STORE.mset-new`, sync, rename over the store, read the key back.
5. Lock file `/tmp/mset-<app>.lock` (never a folder: `/tmp` has no `mkdir`) around 2-4 so the page and mset.sh never write at once.
6. Log one line to `/tmp/mib-settings.log` (capped).
7. Call the app's `notify` script if it has one (for `live` settings).

## Native page (system/vw first)

Technique proven by omonob (`vc-menu`), tomasz (MU1367) and chrzanowy (MU1161), all
GPL-3:

- One hook class: a copy of the factory `AbstractViewHandler` with
  `attach/refresh/detach/failure` calls, every call in `catch (Throwable)`.
- On `SMI_SETUP_MAIN` it adds one entry, "Add-on settings", built from clones of
  factory widgets in the same view (donor `Ssm_5458`). The entry opens a list of
  registered apps; each app opens its own page (the "tab").
- Each row type maps to a factory widget: switch -> check row, tristate/choice ->
  value row + drop-down, slider -> value row with +/- (or drop-down of steps),
  info -> plain row, action -> plain row that runs the script.
- Finds every donor by targetId before changing anything; if one is missing, or the
  canvas size is unknown, the view stays factory and the reason goes to the log.
- Off switch for one boot: `/tmp/mib-settings-ui-off`. Lasting: green menu Page off (`lsd/mibsettings/OFF` on the unit).
- **Built per firmware**, checked with the same RefCheck idea chrzanowy uses: every
  referenced factory class and method must exist in that train's `lsd.jar`.

Coordination: chrzanowy's and tomasz's pages each ship their own
`AbstractViewHandler`. Only one copy can load. The framework's copy has to be the
one, so the plan is to offer them a `.msd` route instead and ask before shipping
anything that overlaps theirs.

## Phases

| Phase | What | Test |
|---|---|---|
| 0 | Format + `msd.py` + `mset.sh`; cluster-map `.msd` | host tests of `mset.sh` under the unit's pdksh (done, 20/20) |
| 1 | (dropped: no green-menu fallback, owner 2026-12-06) | |
| 2 | `core/java` + VW page, read-only (shows values, writes nothing) | owner's Golf P4521, then K3342 |
| 3 | VW page writes | Golf, then the VW/Skoda/SEAT testers |
| 4 | Audi evo page | K3346 / K0730 testers |
| 5 | Invite other authors; `audi-old` front-end | |

Every phase follows the cluster-map rules: opt-in, check -> back up -> write, never a
hard-coded mount point, uninstall must work, simtest before any car.

## Open questions

- Canvas: chrzanowy's page needs 1280x640, tomasz's runs on 800x480. Which skins does
  P4521 use in the owner's car, and are both handled by one page layout?
- Licence: GPL-3 (owner, 2026-12-06), same as the projects it learns from. Apps only
  ship a text file, so their own licence is unaffected.
- Name.
