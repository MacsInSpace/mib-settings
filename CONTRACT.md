# Contract: sharing one unit between mods

How mods for MIB2 High units stay out of each other's way. Two things can only have
one owner at a time: the **settings page hook** and the **cockpit map window**.

Status, 2026-12-20: **draft.** Part 1 is agreed in principle with
[chrzanowy](https://github.com/chrzanowy/mhi2-aid-carplay) in
[mhi2-aid-carplay#9](https://github.com/chrzanowy/mhi2-aid-carplay/issues/9), and is
not built on either side yet. chrzanowy offered to write the detailed `HOOK.md` in that
repo; once it exists, it is the reference for part 1 and this file links to it.
Part 2 is in mib-cluster-map since v1.2.18.

## 1. The settings page hook (VW, Skoda, SEAT)

A settings page in the VW menus needs a patched copy of the factory class
`de.vw.mib.view.internal.AbstractViewHandler`. Only one copy can load, so two mods that
each bring their own can't both work.

### Agreed

1. **One shared hook.** A mod that finds it installed registers with it and does not
   install a second copy.
2. **One owner of the hook's part of `lsd.sh`.** The hook jar is loaded from one fixed
   block, owned by chrzanowy's installer. Uninstalling removes only that block and never
   puts an older `lsd.sh` backup over another mod's changes.
3. **A marker** next to the jar holds the hook version and the sha256 of the factory
   `AbstractViewHandler` it was built from. An installer skips or replaces only a hook
   built for the same factory class; a hook for another firmware is never replaced.
4. **Fail closed.** If marker, jar and registrations don't agree, the installer refuses
   and changes nothing.
5. **Registration:** one file per mod in a shared folder, naming either a code extension
   (`com.pmcp.ui.ext`, API 1) or an `.msd` file ([spec/MSD.md](spec/MSD.md)). An extension
   that throws is switched off until the next start; the factory page stays untouched.

Proposed names: `mhi2-ui-hook.jar`, `mhi2-ui-hook.version` and `mhi2-ui.d/<mod>.ext`,
under `/mnt/app/eso/hmi/lsd/`.

### Open

- **Other mods' own jar lines in `lsd.sh`.** The agreed text says other mods never edit
  `lsd.sh`, but mib-cluster-map and others already load their own jars (not the hook)
  from single lines there. Proposal: a mod may add and remove only its own line, checks
  that every other line is unchanged before it replaces the file, refuses otherwise, and
  never restores a backup.
- **Who installs the hook when chrzanowy's mod isn't on the car**, and who removes it
  when the last mod goes.
- **Finding extensions.** `pmcp-ui` looks up one extension by a fixed class name today
  (`com.wlcp.hmi.SettingsEntry`); reading `mhi2-ui.d` is new work.

### mib-settings today

It still installs its own hook and its own `lsd.sh` line, and refuses to install when it
finds another settings page it knows (`pmcp-ui.jar`, `settings-v2`, `cpmap-settings`).
The plan is to become the `.msd` reader that runs as one extension of the shared hook.

## 2. The cockpit map window: the yield file

For a mod that draws in the same cockpit window as mib-cluster-map. Written by
[L0r3kp](https://github.com/L0r3kp) for MIBDash
([mib2h-cluster-map#262](https://github.com/MacsInSpace/mib2h-cluster-map/issues/262)).

1. Create `/tmp/clustermap.yield`. Within about 2.5 s the phone map stops and the stock
   map is given back.
2. Start your own player only when `/tmp/stream-player.lock` is free.
3. Touch the file every few minutes. After 10 minutes without a touch it is removed and
   the phone map comes back, so a mod that crashes can't keep the window.
4. When done: stop your player, give the stock map back, then remove the file.

Full description:
[Development.md](https://github.com/MacsInSpace/mib2h-cluster-map/blob/main/docs/Development.md#yield-file).

Limits: it covers the **Android Auto** map only, not the CarPlay map. It is a short
loan, not an off switch: to keep the map off, set `GAL_DUALSCREEN_ENABLE=0`. A settings
page doesn't need it, because it draws on the centre screen.

## 3. Settings files

- The mod that owns a settings file decides its format. Others change only the values
  its `.msd` offers, one `KEY=` line at a time, and leave every other line as it was.
- Check, back up, write to a new file, rename, read back. Nothing is written before
  every check has passed.
- A green menu and the settings page may both change the same file. Neither keeps its
  own copy of a value: each reads the file again before it writes.
