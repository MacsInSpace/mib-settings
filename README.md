# mib-settings (working name)

A shared settings app for MIB2 High head units (MHI2: VW, Skoda, SEAT, Audi).
Mods register their options with one small text file; owners get one place on the
unit to see and change them, as a native page in the factory menus.

Status: **first test build.** VW `MHI2_ER_VWG13_P4521` (MU1367, 1280x640), read-only:
App-Connect > Settings > "Add-on settings" shows the registered apps and their
current values, and saves nothing. Car-tested on 8 Dec 2026 (Golf, P4521_2): the read-only page opens in App-Connect > Settings and shows the cluster map's settings. Since then: one scrolling list instead of 4-row parts, and a green menu Page off / Page on switch; saving; and a HOME tile, which opened the page in its first car test. Its blank icon and a flash of the App-Connect list are fixed, retest pending.

- [docs/FINDINGS.md](docs/FINDINGS.md): what the reference projects do, the HMI
  families, what GEM can and can't do, checks against real firmware.
- [docs/DESIGN.md](docs/DESIGN.md): modules, registration, stores, write rules, phases.
- [docs/AUDI_OLD.md](docs/AUDI_OLD.md): the A6/A7 C7.5 front-end plan.
- [docs/AUDI_EVO.md](docs/AUDI_EVO.md): the A3 8V (P5089) and A4 B9 generation (K3346) front-end, test build, not yet tried in a car.
- [docs/SAVING.md](docs/SAVING.md): how the page will save (phase 3 research).
- [docs/HOME_TILE.md](docs/HOME_TILE.md): the HOME screen tile (VW), next.
- [docs/RULES_AND_TRAPS.md](docs/RULES_AND_TRAPS.md): **for anyone modding MIB2 High**: rules and
  traps learned on real cars (J9, converters, lsd.sh, the unit's shell, mounts, power).
- [CONTRACT.md](CONTRACT.md): **for mod authors**: how mods share the settings page hook and
  the cockpit window (draft).
- [docs/ADD_YOUR_APP.md](docs/ADD_YOUR_APP.md): **for app authors**: register your settings.
- [spec/MSD.md](spec/MSD.md): the settings definition format.
- [examples/](examples): chrzanowy's, tomasz's and kamgurgul's options as definitions
  (written from their repos, not by them).
- [apps/mib-cluster-map.msd](apps/mib-cluster-map.msd): first example.

## What it will look like

Mockups, drawn on the Mac to show the plan, not screenshots from a unit. The circle is a
placeholder icon.

**VW / Skoda / SEAT (1280x640)**

| HOME tile (next step) | App-Connect > Settings | Registered apps |
|---|---|---|
| ![HOME tile](docs/img/1-home-tile.png) | ![App-Connect settings](docs/img/2-app-connect-settings.png) | ![App list](docs/img/3-app-list.png) |

| An app's page | A choice (read-only in the first build) |
|---|---|
| ![Cluster map page](docs/img/4-cluster-map-p1.png) | ![Choice](docs/img/5-choice-readonly.png) |

**Older Audi MMI: A6/A7 C7.5 (800x480)**

| Setup MMI > Add-on settings | An app's page |
|---|---|
| ![Audi Setup MMI](docs/img/6-audi-setup-mmi.png) | ![Audi add-on page](docs/img/7-audi-addon-page.png) |

## Build

Needs JDK 11+, Python 3, and a converted `lsd.jar` of the target firmware made with
[luka-dev/jxe2jar](https://github.com/luka-dev/jxe2jar) at commit `9eeb45bb` (other
converters give broken class files for this). Firmware files are never in this repo.

```sh
sh tools/fetch_asm.sh                                   # ASM 9.7, hash-checked
system/vw/build.sh <converted lsd.jar> build/vw         # patch, RefCheck, verify, host tests
sh tools/package_vw.sh                                  # build/sd/: copy its contents to the card root
sh tests/test_mset.sh                                   # setter tests
python3 tests/test_msd.py                               # definition checks
python3 tools/msd.py apps/mib-cluster-map.msd build     # check a definition
```

Install on the car without SSH: the card is a software update (same scheme as
mib-cluster-map and the MIB2 Toolbox: `metainfo2.txt`, a final script that runs
`install.sh`, `Swdlautorun.txt` to start it when the card goes in, UNINSTALL / CHECK
marker files) and adds a green menu screen. Details in `system/vw/sd/README.txt`.

The setter and installer tests also run under the unit's own shell (pdksh 5.2.14);
see the comments at the top of `tests/*.sh`.

## Layout

```
apps/        (1) one .msd per app
core/sh/     mset.sh: the setter for the unit (check -> back up -> write -> read back)
system/vw/   (2) VW page: src/, patcher/, buildtools/, test/, sd/ (installer, final/, GEM/)
system/...   audi/ (A3 P5089, A4 B9 K3346: test build), audi-old/ (planned)
tools/       msd.py, package_vw.sh, make_metainfo.py, fetch_asm.sh
third_party/ asm (fetched), mib2-toolbox (signed metainfo2 header, MIT)
tests/
```

## Credits

GPL-3.0-or-later. The VW page, patcher, build tools and host tests are adapted from
[chrzanowy/mhi2-aid-carplay](https://github.com/chrzanowy/mhi2-aid-carplay) (`ui`,
`buildtools`; commit in `system/vw/UPSTREAM.txt`), whose page technique comes from
[omonob/MHI2-Carplay-Maps](https://github.com/omonob/MHI2-Carplay-Maps) `vc-menu`.
Design ideas from tomasz-twardzicki, harman-f and kamgurgul (see FINDINGS.md).
ASM is BSD-3 (fetched, not included). The software-update header is the
[MIB2 Toolbox](https://github.com/jilleb/mib2-toolbox)'s (MIT), used the way mib-cluster-map does.
