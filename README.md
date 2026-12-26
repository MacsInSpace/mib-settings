# mib-settings (working name)

A shared settings app for MIB2 High head units (MHI2: VW, Skoda, SEAT, Audi).
Mods register their options with one small text file; owners get one place on the
unit to see and change them, as a native page in the factory menus.

Status: **first test build.** VW `MHI2_ER_VWG13_P4521` (MU1367, 1280x640):
a tile on the menu grid opens a page with the registered apps and their settings, and
saves changes. First car test 8 Dec 2026, second 20 Dec 2026 (Golf, P4521_2): the tile and
its icon show. Since then the page has its own screen (nothing in App-Connect > Settings is
used or changed) and the icon is drawn like the factory ones; tested on the Golf (P4521) on 20 Dec 2026,
saving included.

Trains (`system/*/sd/TRAINS`; a train not listed is refused):

| | Car-tested | Same factory code, host-tested only |
|---|---|---|
| VW / Skoda (1280x640) | Golf `MHI2_ER_VWG13_P4521` | Skoda `MHI2_ER_SKG13_P4526`, `MHI2_ER_SKG13_P4518`; China `MHI2_CN_VW48x_P0841`, `MHI2_CN_VW48x_P1102` |
| Audi | A3 `MHI2_ER_AU37x_P5089`, A4 B9 `MHI2_ER_AUG22_K3346` | `MHI2_ER_AUG22_P3241`, `MHI2_US_AUG22_K3345`, `MHI2_US_AUG22_K3347` (A4 B9 build); `MHI2_US_AU37x_K5512`, `MHI2_US_AU37x_P5107` (A3 build) |
| SEAT 8" (800x480), host-tested only | | `MHI2_ER_SEG11_K4522`, `MHI2_ER_SEG11_P4193`, `MHI2_ER_SEG11_P4517`, `MHI2_ER_SEG11_P4709` (the Golf's jar; the page scales to the screen) |
| VW, own build, host-tested only | | US Golf `MHI2_US_VWG13_P3659` (`MibSettings-p3659.jar`) |
| VW / Skoda / SEAT VWG11 generation, own build, host-tested only | | `MHI2_ER_VWG11_K3342`, `K3332`, `P3301`; Skoda `MHI2_ER_SKG11_K3333`, `K3343`; SEAT `MHI2_ER_SEG11_P3302`; China `MHI2_CN_VW48x_P0627` (`MibSettings-vwg11.jar`, from the same sources through [system/vw/vwg11](system/vw/vwg11)) |
| Audi A4/A5/Q5 (evohighmmikombi), own builds, host-tested only | | `MHI2_ER_AU43x_P5098`, `MHI2_ER_AU62x_P5099`, `MHI2_US_AU43x_P5124`, `P5180`, `MHI2_US_AU62x_P5125`, `P5181`, `MHI2_ER_AU62x_K3331`, `MHI2_ER_AU43x_K1074`, `MHI2_US_AU43x_K1075`, `K1083`, `MHI2_US_AU62x_K2569`, `K2588` |
| Audi, own build, host-tested only | | Q2 `MHI2_ER_AU276_P5088`, `MHI2_US_AU276_P5083`; Chinese Q7 `MHI2_CN_AUG22_K0730`; A3 `MHI2_ER_AU37x_P4203`, `MHI2_US_AU37x_P4219`; older A4 B9 `MHI2_ER_AUG22_K2156`, `K2161`, `MHI2_US_AUG22_K2153`, `K2162` (same activator as the tested builds, their own factory classes) |
| Audi A6/A7 C7.5, own build | `MHI2_ER_AU57x_K3663` (opens and saves, 2026-12-26) | `P3634`, `K2570`, `K2589`, `MHI2_US_AU57x_K3341`, `K3324`, `K0538`, `K0539`, `MHI2_CN_AU57x_K1006` |

The VW page scales its layout to the screen it finds: 1280x640 (VW, Skoda) and 800x480 (SEAT 8"); any other size leaves the menu stock. Not covered yet (each needs a port, not a check): the older VWG11 trains (VW K2158, K0261; Skoda K2129, P2104), another menu framework again; Audi A8 (another widget layer); Porsche (`pgen2high`, `porschehigh`); MHI2Q units.

- [docs/FINDINGS.md](docs/FINDINGS.md): what the reference projects do, the HMI
  families, what GEM can and can't do, checks against real firmware.
- [docs/DESIGN.md](docs/DESIGN.md): modules, registration, stores, write rules, phases.
- [docs/AUDI_OLD.md](docs/AUDI_OLD.md): the A6/A7 C7.5 front-end: a row in Setup MMI, opened and saved a setting in one car (K3663).
- [docs/AUDI_EVO.md](docs/AUDI_EVO.md): the A3 8V (P5089) and A4 B9 generation (K3346) front-end; tested in both cars in December 2026, saving included.
- [docs/SAVING.md](docs/SAVING.md): how the page saves, and why that way.
- [docs/HOME_TILE.md](docs/HOME_TILE.md): the HOME screen tile (VW).
- [docs/RULES_AND_TRAPS.md](docs/RULES_AND_TRAPS.md): **for anyone modding MIB2 High**: rules and
  traps learned on real cars (J9, converters, lsd.sh, the unit's shell, mounts, power).
- [CONTRIBUTING.md](CONTRIBUTING.md): the rules for every pull request, and the checks for them.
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

**VW / Skoda (1280x640); SEAT 8" draws the same page at 800x480**

| Tile | Registered apps |
|---|---|
| ![HOME tile](docs/img/1-home-tile.png) | ![App list](docs/img/3-app-list.png) |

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
system/...   audi/ (A3 P5089, A4 B9 K3346: test build), audi-old/ (A6/A7 C7.5: test build)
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
