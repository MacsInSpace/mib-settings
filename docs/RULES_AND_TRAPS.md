# Rules and traps for MIB2 High mods

What we learned the hard way, mostly on the maintainer's Golf (`MHI2_ER_VWG13_P4521`,
MU1367) while building mib-cluster-map and this framework. Each entry: the trap, what
happens, the rule. Many of them cost a trip to the car, so please add yours.

## Java on the unit (J9, CDC / Foundation 1.1)

- **`"a" + b` doesn't run.** javac compiles string `+` to `StringBuilder`, which the
  unit's class library doesn't have. You get `NoClassDefFoundError` in the car and
  nothing on the Mac. Use `new StringBuffer(a).append(b).toString()`. Also missing:
  `String.split`, regex, generics at run time, `ProcessBuilder`. Our build rejects
  any helper class that references `StringBuilder`.
- **Class file version.** The unit's own patch jars are version 46. Compile with
  `--release 8`, convert or check, and fail the build on anything above 49.
- **Patch only a class you've pinned.** Hash the factory class you patch (sha256 of the
  converted class) and refuse to build against any other. Different trains have
  different classes under the same name.
- **Guard every hook.** Wrap each hook in `catch (Throwable)` and fall back to the stock
  behaviour. A hook that throws in a class every screen uses takes the whole HMI down.
  `Throwable`, not `Exception`: a missing class (card pulled while running) is an
  `Error`.
- **Never block the HMI event thread.** File writes, `Process.waitFor()` and remounts
  go on a worker thread; the UI shows "saving" until it reports back.

## Converting the firmware (`lsd.jxe` -> jar)

- **Use luka-dev/jxe2jar at `9eeb45bb`.** adi961's older converter gives class files
  that look fine but are wrong: version 50, and methods whose `max_locals` is smaller
  than their arguments (`init(boolean)`: 1 local, 2 arguments). ASM's analyser rejects
  them ("Trying to set an inexistant local variable"); a patch built on them may still
  load and then fail in the car. With the luka-dev output, P4521's
  `AbstractViewHandler` is byte-identical to the MU1161/K4525 one others have patched.
- **The skin's view files don't convert.** `Resources/skinN/viewhandler.zip` holds one
  `.jxe` per screen (`Sgm.jxe` = HOME, `Ssm_5458.jxe` = App-Connect setup). The same
  converter produces a broken constant pool for them (`javap`: "unexpected tag").
  Constants (view and list target ids) can still be read straight from the bytes,
  little-endian.
- **Never commit firmware.** Converted jars, `lsd.jxe`, skin files and the unit's
  `lsd.sh` stay local. Tests that need them say where to mount them.

## Two mods, one class

- **Only one copy of a class loads.** `-Xbootclasspath/p:` puts jars in front of the
  firmware; the first jar on the path that has `AbstractViewHandler` wins and every
  other copy is silently ignored. chrzanowy's and tomasz's pages each ship one, so
  with both installed one page disappears. This is the reason for a shared framework.
  Installers should look for the other known copies and refuse, saying which.

## Native lists (VW widgets)

- **A static list needs item counts.** A `WidgetList` with our own items as children and
  no ASL list control counts its rows from each item's own count, and scrolling stops at
  the last counted row. A cloned `ListItem` starts at count 0 with the donor's
  `limitation` (it never went through `reset()`), so: `set_limitation(-1)`, then
  `itemsInserted(0, 0, n)` (the public way a list control sets the count: `n` is the new
  total) with 1 for a used row and 0 for an unused one, then `invalidateList()` +
  `validateList()`. `setViewportY` does not clamp, so test the end from
  `getItemY(last) + getItemHeight(last)`, as the list does.
- **Paging is a smell.** The factory setup screens scroll; a "Part 1 of 4" page does not
  look native and owners notice (first car test, 8 Dec 2026).

## Java on the unit (J9, class format 46)

- **No class literals** (`Foo.class`, `synchronized (Foo.class)`): use a lock object and
  `Class.forName("...")`. The patcher refuses them.
- **No `+` on strings with non-constants**: javac makes a StringBuilder, which J9 CDC
  lacks. Use StringBuffer. RefCheck catches it.
- **Keep try/catch out of loops that cast**: the bytecode verifier merges the loop's local
  with the caught Throwable and fails; move the body into a helper (`removeTap`).
- **A child process needs the unit's PATH**, including `/mnt/app/armle/{bin,sbin,usr/bin,
  usr/sbin}`: `awk` and `sed` live there on P4521. Pass only PATH (not the HMI's
  LD_PRELOAD).
- **The unit's shell has no `printf`**: use `echo`, in tests too (the unit_sim image
  catches it).

## lsd.sh (how the HMI starts)

- **Back up, change one line, check, then move.** Copy `lsd.sh` aside once, write the
  new file next to it, check it is the old file plus exactly your line, `sync`, `mv`,
  then read it back. A broken `lsd.sh` is a black screen.
- **The SD card is not mounted yet when lsd.sh runs.** A jar loaded from the card
  (`if [ -f "/fs/sda0/X.jar" ] ...`) is skipped at every boot: the unit mounts the card
  after the HMI has started (VW P4521, first car test, 8 Dec 2026). Copy the jar to
  `lsd/jars/` and load it from `$BASE_DIR/lsd/jars/`, like the other mods. For a way
  back without SSH, give the green menu an on/off entry (a small file on the unit the
  page checks) and keep an uninstall that runs from the software update.
- **Layouts differ.** VW lsd.sh: `-Xbootclasspath/a:/ifs/lsd.jxe` plus `/p:` lines
  before the `$J9` line. Audi AU57x (A6/A7 C7.5): `-Xbootclasspath:$BOOTCLASSPATH` built
  line by line. AU37x / K3346: every jar in `lsd/jars/` is loaded. Detect, don't assume.
  On AU57x `LSD_DIR` is `/ifs`: write the jar's full path, `/eso/hmi/lsd/jars/<Name>.jar`.
- **`LD_PRELOAD` is set for the HMI.** VW lsd.sh exports
  `LD_PRELOAD=/lib/libecpp-ne.so.4:/mnt/app/root/lib-target/libcgdrv.so` (the graphics
  driver). Anything the HMI starts inherits it.
- `BASE_DIR` is `/eso/hmi` normally and `/ramdisk/hmi` during a software update (SWDL).

## Running a script from the HMI

- `Runtime.exec(String[] argv, String[] envp)` is there; `ProcessBuilder` isn't.
- **Fixed argv, never a command line built from values.** No `sh -c "... " + value`.
- **Clean environment**: pass `envp` with only `PATH=/proc/boot:/bin:/usr/bin:/sbin:/usr/sbin`
  (no `LD_PRELOAD`).
- Read stdout and stderr to the end and close all three streams, or the child blocks on
  a full pipe and the HMI leaks handles. Set a time limit and `destroy()` after it.

## The unit's shell

- **`/bin/sh` is PD KSH 5.2.14** (1999). A block (`if`/`case`/`for`/`{ }`) whose last
  command is a false `A && B` stops a `set -e` script right there; dash, bash, mksh and
  ksh93 don't. Benches on a Mac passed every time; cars failed four times. End such
  blocks with an explicit `if`, or `|| true`.
- **Missing on some units:** `rmdir`, `date`, `printf`, `tr`, `cmp`, `diff`, `seq`, `cut`, `sort`. `grep`
  has no `-a`/`-o`, and `\|` alternation isn't reliable. `expr` exists but exits 1 when
  the result is 0. Use `awk` for comparisons and arithmetic text work.
- Test scripts under the real shell: mibtoolbox's `mib-unit-sim` image builds
  pdksh 5.2.14 from source (`docker run ... /bin/unit-ksh script.sh`).

## Files, mounts and power

- **Card mount points vary:** `/fs/sda0`, `/fs/sdb0`, `/fs/usb0` depending on the slot
  and the car; during SWDL the final script gets `/net/mmx.mibhigh.net/fs/sda0` (the
  full node name). Find your own folder (`dirname "$0"`), never fix a path, and grep
  the whole package (menus, docs, configs) when you fix one.
- **`/mnt/app` is read-only.** `mount -uw /mnt/app` before writing; remount only what you
  need. A read-only image is mounted inside `/mnt/app/eso/lib`, so `df <path>` there
  reports the wrong filesystem: pick the `df -k` line by mount point.
- `/tmp` is `/dev/shmem`: RAM, empty after every start. Good for off switches and logs,
  not for settings. **Files only: `mkdir` fails ("Function not implemented"), and don't
  rename there.** A lock is a file made with `set -C`, never a folder. Our own saver broke
  this rule and no save worked in the car (Golf P4521, December 2026); every bench passed.
  `/mnt/system` is tiny (about 572 KB free on P4521).
- **Power can go at any moment** (ignition off mid-write). Write a temp file, `sync`,
  rename over the old one, read it back. Keep the previous copy. tomasz goes further:
  every settings file has a generation counter and a crc32, written as `.pending`,
  checked, then rotated, with `.previous` as the fallback. If you rewrite such a file
  without updating the checksum, the app throws your change away.
- **Cap your logs.** A log that grows forever fills the flash.

## Settings and menus

- **GEM (the green menu) can't read files.** Its data sources are DSI persistence and
  `sys` (run a script, show its console). It can run your scripts, not show your
  config values.
- **"auto" may already be resolved.** mib-cluster-map's installer rewrites every `auto`
  in the installed conf to a real value, and the hook treats an unknown value as off.
  Writing `auto` into that file means off. Know which copy your setting edits.
- **Screens differ:** VW 1280x640 (Golf) and 800x480 (MU1367 units tomasz targets); older
  Audi Setup is 800x480. Check the size and leave the menu stock if it isn't one you
  built for. The VW page draws its 1280x640 layout scaled to 800x480 on SEAT 8" (the factory
  widgets come from that skin, so only our positions scale; rows never closer than the skin's
  own row is tall).
- **Pin one converter's output.** The older jxe2jar (367e99b) turns the Golf's own
  `AbstractViewHandler` into another file (padding, and three `getView()` calls made
  `invokevirtual`); 9eeb45bb gives the car-tested one. Convert every train with 9eeb45bb
  before comparing. Where a train really has another file (US P3659), build from its own:
  never ship one train's patched copy to another.
- **VWG11 is another menu framework** (K3342, K3332, P3301, Skoda K3333/K3343, SEAT
  P3302, China P0627; one factory `AbstractViewHandler`). The build turns the shared
  sources into its own jar (`system/vw/vwg11/variant.py`). What differs from P4521:
  - no screen tree (`desktop.internal.screenarea`): the screen areas come from the name
    tree's path map, and HOME is the area whose *current* screen shows it. The area's
    view-stack list is not refreshed by a switch without animation, so don't search it;
  - the setup screen class is `generated.de.vw.mib.view.internal.Ssm_5458`; the app
    services have no `getAppDefinition` (use the app name), no setup step in a screen's
    life (create, init, activate), and `getName()` is left to each generated screen;
  - skin parts are renumbered, in two sets (K3342/K3332 and Skoda; P3301, P3302, P0627),
    picked by HOME's id at the start;
  - a widget's events go out through the global event dispatcher whenever its controller
    has a mapping, so the copied setup screen's factory widgets would still act on the
    rotary knob: the build clears their mappings when the page attaches and on every
    refresh;
  - image paint sets texture blending from the widget's blend colour and mode before
    `paintImage`, with no null check, and `paintImage` has no tint argument: an own
    image widget needs a blend colour (white, modulate), and an override with the old
    signature is silently never called.
- **Audi has two widget families.** MHI2Q / evo high (`de.esolutions.hmi.widgets.audi.evo`)
  and older AU57x (`de.audi.tghu.hmi.view`) share the `de.audi.atip` model layer but not
  the widgets; code for one doesn't load on the other.
- **Always leave an off switch**: a file in `/tmp` the hook checks before touching
  anything (`/tmp/mib-settings-ui-off` here).

## Working with a car

- **One SSH session over the car's Wi-Fi?** Don't run Wi-Fi commands (`ifconfig`,
  `wpa_cli`, `uaputl`, `pfctl`) in it; you cut your own link.
- After a car run, read the result file the script left on the card *before* judging
  what the screen showed.
- Software-update installs end on a "Version back documentation / Start diagnostic
  tester" screen; that's normal, press Cancel.
- **The unit reports a numbered train**: `version.txt` says `MHI2_ER_VWG13_P4521_2`,
  not `MHI2_ER_VWG13_P4521`. Match a pinned train as the name or the name plus
  `_<digits>`, never exactly, and test with the string the unit really prints (our
  first car test refused its own target unit on an exact match).
- **Status should say what is running, not only what is installed.** A line in
  `lsd.sh` proves nothing about the menu software that started; `pidin arg` shows
  whether the jar is on its command line.
