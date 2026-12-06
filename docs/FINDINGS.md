# Findings, 2026-12-06

Research for a shared settings app on MIB2 High units (MHI2 and its relatives).
Everything below was checked against files on disk, not taken from READMEs alone,
unless it says otherwise.

## 1. What we have to test against

From `mibtoolbox/` (cluster-map project): porting files from 22 firmware trains,
21 HMI images (`lsd.jxe` / converted `lsd.jar`), and the owner's own unit dump
(`unit_dump/`, Golf MU1367, train `MHI2_ER_VWG13_P4521`, with its HMI, GEM files and
skins).

Trains with porting files: VW `VWG11_K3332`, `VWG11_K3342`, `VWG13_P4512_1/_2`,
`VWG13_P4521` (owner's unit), `US_VWG13_P3662`, `JP_VW48x_P0953`; Skoda `SKG13_P4526`;
SEAT `SEG11_P4709`; Audi `AUG22_K3346`, `CN_AUG22_K0730`, `TW_AUG11_P0011`,
`AU57x_K3663_1`, `AU57x_P3236`, `AU57x_P3634`, `US_AU57x_K3341_1`, `KR_AU57x_P0901`,
`AU37x_P4203`, `AU37x_P5089`, `AU276_P3243`.

## 2. The HMI comes in (at least) three families

Package counts in the converted `lsd.jar`:

| Family | Example jars | Main packages | Settings UI proven by |
|---|---|---|---|
| **VW group** (VW, Skoda, SEAT) | owner's P4521, K3342 | `de.vw.mib` (13-14k classes) | chrzanowy (MU1161), tomasz/omonob (MU1367), harman-f (Skoda MU1440) |
| **Audi "evo high"** (A4 B9, Q7 4M; same family as MHI2Q) | K3346 | `de.audi.tghu`, `de.audi.app`, `de.audi.atip`, `de.esolutions.hmi.widgets.audi.evo.high` | kamgurgul (MHI2Q) |
| **Audi older** (A6/A7 C7.5 AU57x, probably A3 AU37x) | K3341 | `de.audi.tghu`, `de.audi.atip`, no `evo.high` widgets | nobody yet |

Checks run:
- chrzanowy's settings page imports 27 factory classes. **All 27 are in the owner's
  P4521 HMI**, and so is the donor view `Ssm_5458` (`unit_dump/hmi_lsd/Resources/skin1/viewhandler.zip`).
- kamgurgul's MHI2Q settings UI imports 25 factory classes. **All 25 are in K3346**
  (Audi A4 B9). 19 are missing from K3341 (A6 C7.5), so the older Audi HMI needs
  its own adapter or the GEM fallback.

## 3. The green menu (GEM) alone is not enough

`GEM.jar` from the owner's unit (`de.audi.gem.*`), read with `javap`:

- Element types: Screen, Slider, Choice, KeyValue, Button, Table, Script, BIOSCtrl,
  BitSelect, BitValue, Bitcheck, Bitslider, Config, Export, Numericlist, Slideshow, Return.
- Data sources are only `per` (DSIPersistence, namespace + key), `hmi` (also
  DSIPersistence) and `sys`.
- `sys` namespace 1: `0x100` run a script, `0x101`/`0x102` run a script and show its
  output on a console screen, `0x200` shell exec, `0x300` removed. Namespace 2: Java
  free/total memory and GC. **Nothing reads a file.**
- Script strings are split on spaces (`StringTokenizer`), so one script can take
  arguments: `"/path/mset.sh set app KEY value"`. (To confirm on a unit.)
- Sliders and choices write DSIPersistence directly, with no check or backup step.
  `dumb_persistence_reader/writer` exist on the unit, so a script could mirror a
  value into persistence, but that means writing unit storage for every setting.

So GEM can *run* our setters and *print* current values, but it can't show a slider
bound to a value in a file. It's the fallback, not the main UI.

## 4. How the reference projects store their options

| Project | Platform | Storage | UI |
|---|---|---|---|
| **mib-cluster-map** (ours) | MHI2 VW/Skoda/SEAT/Audi | one `KEY=VALUE` file, `gal_dualscreen.conf` (35 live keys: 22 numbers, 11 `auto`, 2 words) in `/mnt/app/eso/lib/gal_dualscreen/`; values `0/1`, numbers, words, `auto` | GEM screens of script buttons, 72 buttons, no read-back |
| **harman-f** mhi2_altscreen_carplay | Skoda MU1440 P4526 | `settings/registry.json` (schema 3): 48 settings, type `integer/enum/version/uuid/url(s)`, `min/max/allowed/default`, `apply` = `session/reconnect/presentation/unit_reboot`, `hmi` = `normal/advanced/developer`, `read_only`, one file per value (cap 192 bytes); a native broker owns every write (`GET/SET` ops, revision check, layers temp > persistent > preset > compiled) | OEM-style Java page from `Ssm_5458` (PLAIN, VALUE drop-down, CHECK rows), menu editor `tools/menu-editor`, labels in de/en |
| **chrzanowy** mhi2-aid-carplay | VW MU1161 (1280x640 skin) | `KEY=VALUE` (`/mnt/persist/pmcp/aa-extra.conf`), one-value files (`native-speedlimit-mode`), lock file shared with GEM | App-Connect > Settings > "AID navigation configuration": native rows and drop-downs, cloned from factory widgets; hook in a copy of `AbstractViewHandler`; every call wrapped in `catch (Throwable)`; off switch `/ramdisk/pmcp-ui-off`; GEM menu does the same changes |
| **tomasz-twardzicki** MHI2-Carplay-Maps | VW MU1367 (800x480), cluster 791 | one file per setting in `/mnt/icab/persistent/cpmap-ui/` (size cap 192, symlinks refused); each file is `format=1`, the value, a `generation` counter and a `crc32`, written as `.pending`, checked, then rotated to `.state` with the old one kept as `.previous` (checked 2026-12-06, fda1104) | App-Connect > Settings > "Virtual Cockpit settings": six native selectors, from omonob's `vc-menu` |
| **kamgurgul** mib2q-carplay | Audi MHI2Q | one file per value under `/mnt/app/...`, flag files (`*.off` present = off), atomic replace; translations in `.properties` files (14 languages) | Connectivity menu: stock `ChoiceModel` + checkbox and choice menu items, 15 settings |

Also looked at: M.I.B. (GEM launcher screens only), aberbic Audi altscreen
(build-time JSON profiles, no runtime settings), jilleb mib2-toolbox (GEM screens
bound to persistence).

## 5. What this means

1. **Every project reinvents the same thing**: a list of typed options, a file per
   app, a GEM menu, and (lately) a native page cloned from factory widgets.
2. **They collide.** chrzanowy and tomasz both ship their own copy of
   `de.vw.mib.view.internal.AbstractViewHandler` on the boot classpath. Two mods
   with two copies means the one loaded first wins and the other page silently
   disappears. A shared framework that owns that one hook, and that apps register
   with, fixes this. That's the strongest argument for it.
3. The option types are the same everywhere: on/off, auto/on/off, pick-one list,
   number with min/max (slider), read-only info, and an action button.
4. The write rules are converging too: validate, write to a temp file, sync, rename,
   read back; a lock; a per-boot off switch. Ours adds "back up before the first
   write" (rule 14).
5. `apply` timing matters to users: live, next phone connection, next unit start.
   harman-f's split is a good one to copy.
