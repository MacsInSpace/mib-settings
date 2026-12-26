# mib2h-settings: one settings page for MIB2 High mods

**For MIB2 High / MIB2.5 High only (Harman).** The firmware name must start with `MHI2_`. Not for MIB1,
MIB2 Standard, MIB3 or `MHI2Q_`. (This project was called `mib-settings` until 2026-12-26. The folder on the
card and the unit is still `MibSettings`.)

A shared settings app for VW, Skoda, SEAT and Audi. Mods register their options with one small text file; owners get
one place in the car's own menus to see and change them, by touch or with the MMI knob.

**Status: test stage.** Seen working in four cars, saving included: VW Golf (`P4521`), Audi A3 (`P5089`), Audi A4 B9
(`K3346`) and Audi A6/A7 C7.5 (`K3663`), all in December 2026. On every other train below it has only been
checked on a computer against that car's firmware.

**Do you just want the page?** It comes with [mib2h-cluster-map](https://github.com/MacsInSpace/mib2h-cluster-map) since
v1.2.23, off until you switch it on:
[how to switch it on](https://github.com/MacsInSpace/mib2h-cluster-map/blob/main/docs/SettingsPage.md). The A6/A7 C7.5 build is newer
than v1.2.24, so it isn't on that card yet. This repo has no downloads of its own.

| Car | Where the page is |
|---|---|
| VW, Skoda, SEAT | MENU, then the **Add-on settings** tile (a rocket) |
| Audi A3, A4, A5, Q2, Q5, Q7, TT, R8 | MENU > Settings > MMI settings > **Add-on settings**, the last row |
| Audi A6/A7 C7.5 | Setup MMI > **Add-on settings**, the last row |

## Which cars

54 trains (`system/*/sd/TRAINS`). A train not listed is refused.

| | Car-tested | Same factory code, host-tested only |
|---|---|---|
| VW / Skoda (1280x640) | Golf `MHI2_ER_VWG13_P4521` | Skoda `MHI2_ER_SKG13_P4526`, `MHI2_ER_SKG13_P4518`; China `MHI2_CN_VW48x_P0841`, `MHI2_CN_VW48x_P1102` |
| Audi | A3 `MHI2_ER_AU37x_P5089`, A4 B9 `MHI2_ER_AUG22_K3346` | `MHI2_ER_AUG22_P3241`, `MHI2_US_AUG22_K3345`, `MHI2_US_AUG22_K3347` (A4 B9 build); `MHI2_US_AU37x_K5512`, `MHI2_US_AU37x_P5107` (A3 build) |
| SEAT 8" (800x480), host-tested only | | `MHI2_ER_SEG11_K4522`, `MHI2_ER_SEG11_P4193`, `MHI2_ER_SEG11_P4517`, `MHI2_ER_SEG11_P4709` (the Golf's jar; the page scales to the screen) |
| VW, own build, host-tested only | | US Golf `MHI2_US_VWG13_P3659` (`MibSettings-p3659.jar`) |
| VW / Skoda / SEAT VWG11 generation, own build, host-tested only | | `MHI2_ER_VWG11_K3342`, `K3332`, `P3301`; Skoda `MHI2_ER_SKG11_K3333`, `K3343`; SEAT `MHI2_ER_SEG11_P3302`; China `MHI2_CN_VW48x_P0627` (`MibSettings-vwg11.jar`, from the same sources through [system/vw/vwg11](system/vw/vwg11)) |
| Audi TT and R8 (evohighmmikombi), own builds, host-tested only | | `MHI2_ER_AU43x_P5098`, `MHI2_ER_AU62x_P5099`, `MHI2_US_AU43x_P5124`, `P5180`, `MHI2_US_AU62x_P5125`, `P5181`, `MHI2_ER_AU62x_K3331`, `MHI2_ER_AU43x_K1074`, `MHI2_US_AU43x_K1075`, `K1083`, `MHI2_US_AU62x_K2569`, `K2588` |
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

## What it looks like

Drawings, not photos of a unit. The circle stands for the icon: in the car it's a rocket.

**VW / Skoda (1280x640); SEAT 8" draws the same page at 800x480**

| Tile | Registered apps |
|---|---|
| ![HOME tile](docs/img/1-home-tile.png) | ![App list](docs/img/3-app-list.png) |

| An app's page | A choice |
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
sh tests/test_rules.sh                                  # rules and script linters
python3 tests/test_msd.py                               # definition checks
python3 tools/msd.py apps/mib-cluster-map.msd build     # check a definition, write its index
python3 tools/msd.py tests/fixtures/test-app.msd build  # the index the next test reads
sh tests/test_mset.sh                                   # setter tests
```

The card tests (`tests/test_vw_sd.sh`, `test_audi_sd.sh`, `test_audi_old_sd.sh`) install, check and uninstall in
mib2h-cluster-map's unit simulator and need a unit's own `lsd.sh`: see the top of each file.

Audi: `system/audi/build.sh`, then `tools/package_audi.sh`; A6/A7 C7.5: `system/audi-old/build.sh`, then
`tools/package_audi_old.sh`. What each needs is at the top of the script.

Install on the car without SSH: the card is a software update (same scheme as
mib2h-cluster-map and the MIB2 Toolbox: `metainfo2.txt`, a final script that runs
`install.sh`, `Swdlautorun.txt` to start it when the card goes in, UNINSTALL / CHECK
marker files) and adds a green menu screen. Details in the `README.txt` on each card (`system/*/sd/`).

The setter and installer tests also run under the unit's own shell (pdksh 5.2.14);
see the comments at the top of `tests/*.sh`.

## Layout

```
apps/        (1) one .msd per app
core/sh/     mset.sh: the setter for the unit (check -> back up -> write -> read back)
system/vw/   (2) VW page: src/, patcher/, buildtools/, test/, sd/ (installer, final/, GEM/)
system/audi/ Audi with the newer menus (28 trains); system/audi-old/ A6/A7 C7.5 (9 trains)
tools/       msd.py, package_*.sh, make_metainfo.py, fetch_asm.sh, script linters
third_party/ asm (fetched), mib2-toolbox (signed metainfo2 header, MIT)
tests/       setter, definitions, rules, and one test per packed card
```

## Credits

GPL-3.0-or-later. The VW page, patcher, build tools and host tests are adapted from
[chrzanowy/mhi2-aid-carplay](https://github.com/chrzanowy/mhi2-aid-carplay) (`ui`,
`buildtools`; commit in `system/vw/UPSTREAM.txt`), whose page technique comes from
[omonob/MHI2-Carplay-Maps](https://github.com/omonob/MHI2-Carplay-Maps) `vc-menu`.
Design ideas from tomasz-twardzicki, harman-f and kamgurgul (see FINDINGS.md).
ASM is BSD-3 (fetched, not included). The software-update header is the
[MIB2 Toolbox](https://github.com/jilleb/mib2-toolbox)'s (MIT), used the way mib2h-cluster-map does.
