# Newer Audi front-end (A3 8V AU37x, A4 B9 generation AUG22)

Status: test build, 2026-12-20. Host tests pass for both firmwares. **In the car (December 2026, both firmwares):**
the "Add-on settings" row shows in MMI settings and opens the registered apps and their groups, a saved
setting is kept after a restart, and Back returns to the factory menu.
Source: `system/audi/`. Firmwares: `system/audi/CARS` (P5089, K3346). Others are refused.

## What it does

MENU > Settings > MMI settings gets one more row, "Add-on settings". It opens the apps that
registered an `.msd`, then their groups and settings, in the same menu. A setting opens its
choices; a press saves through `mset.sh` and shows what the file holds afterwards. Back goes up.

## How

- The jar holds a copy-in-function of `de.audi.tghu.settings.hmi.Activator` (our own source). It
  returns a subclass of the factory's `SettingsScreenFactory`, or the factory's own if ours fails.
  The idea is kamgurgul's (mib2q-carplay, GPL-3.0). That mod replaces the *Connectivity*
  activator, this one the *Settings* activator, so both fit on one unit.
- Screen 1100040 (MMI settings) is built by the factory, then our rows are added before it is ever
  shown: one entry row and a hidden pool. Opening hides the factory rows and shows ours; closing
  puts them back as the car wants them by then. Nothing is added or removed while on screen.
- **No icon, on purpose.** The factory rows on this screen are text only. They carry picture 39 in
  slots 0-3, but a submenu row draws a picture only from slot 4 (`MenuItemBuilder`, same in both
  firmwares). Our rows are set up the same way. The rocket is for the VW tile menu.
- Row texts come from `getText` of our factory, for ids 1190000 and up.
- Keys: 17 = press, 15 = Back. Both are used up by the row, Back including its release, so the car
  doesn't leave the settings. The work runs afterwards on the HMI thread.
- Any error in our part: the factory rows come back, our rows stay away until the next start.
- Rear seat and cockpit (terminals other than 0) are untouched.
- `Msd`, `Pages`, `Saver`, ... are the VW build's files under another package name, made at build
  time, so there is one copy to maintain.

## Install

These units' `lsd.sh` loads every jar in `lsd/jars/`. Installing copies one file there and
uninstalling removes it; `lsd.sh` is never edited. The installer refuses when another jar holds the
same Activator. There is no checksum program on these units: the copy is compared by size and line.

## Build

    tools/fetch_asm.sh
    system/audi/build.sh p5089 <converted lsd.jar of P5089> <work>/p5089
    system/audi/build.sh k3346 <converted lsd.jar of K3346> <work>/k3346
    tools/package_audi.sh <work>            # build/sd_audi
    tests/test_audi_sd.sh                   # in the unit_sim image, see its header

The build stops when the factory classes aren't the ones this was written against. Convert with
luka-dev/jxe2jar; no firmware files in the repository.

## Not yet looked at in a car

Drawing of the rows, the cursor after opening and closing, the hint line, scrolling of long lists,
and long texts.

## Not covered

MHI2Q and other AUG22 trains (each needs its hashes checked and a line in CARS and TRAINS), and the
AU57x cars (AUDI_OLD.md).
