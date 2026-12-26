# Add your app's settings

Your app keeps its options where it already does. You describe them in one text file;
the settings page shows them in the car's own menu, and (from phase 3) changes them
with the same checks every time: check the value, lock, back up, write, read back.

## 1. Write `your-app.msd`

```
app your-app
    title    "Your app"
    store    kv "/mnt/app/your-app/your-app.conf"

switch YOUR_FEATURE
    label    "Your feature"
    on       1
    off      0
    default  0
    apply    reboot

choice YOUR_MODE
    label    "Mode"
    values   a b c
    names    "First" "Second" "Third"
    apply    connect
```

Before you ship anything to a car, read [RULES_AND_TRAPS.md](RULES_AND_TRAPS.md).

Full format: [spec/MSD.md](../spec/MSD.md). Worked examples: [apps/](../apps) (shipped)
and [examples/](../examples) (three other projects' options, written from their repos).

Rules that save support time:
- The store must be on the unit, never on the SD card.
- Values are plain words: letters, digits, `_ . : / + -`. No spaces or shell characters.
- `apply` tells the owner when a change takes effect: `live`, `connect` (next phone
  connection), `reboot` or `install`.
- If your app reads `auto` and decides at run time, use `tristate`. If your installer
  resolves `auto` before writing the file (as mib-cluster-map does), use `choice`.
- If a plain write would break your file (checksum, counter, several files, state
  checks), give a `writer` script; see the spec.

## 2. Check it

```sh
python3 tools/msd.py your-app.msd build      # errors name the line; writes build/your-app.idx
```

## 3. Install it with your app

Copy `your-app.msd` to `/mnt/app/eso/hmi/lsd/mibsettings/apps/` from your installer,
after your own files are in place, and delete it in your uninstaller. That is the whole
registration: no list to edit, no scanning. The page reads the folder when it opens.

If mib-settings isn't installed, the file does nothing.

## What the owner sees

MENU > Add-on settings (rocket tile), then
your title > your groups > your settings, each level one list that scrolls (touch or the
knob), like the factory setup lists. Use `group` for sections, `level advanced` for what
most owners never touch, and `only` for settings that exist on some cars only: the page
hides them elsewhere. Put one car's own groups behind `under "Model specific" "<the car>"`. A choice the owner picks is saved at once by `mset.sh` (checked,
backed up, written, read back); `apply install` settings are shown grey and read-only: give
them a `writer` that does what your installer does instead (spec/MSD.md), so every row works. Keep each `label` under about
35 characters so it fits beside its value; past 24 settings the last row becomes "More".
Nothing in the page is app-specific: what your `.msd` declares is what the owner sees,
so every app gets the same page. A value that isn't in your list shows as "other: VALUE" and is never
rewritten unless the owner picks a new one. A missing store shows "not installed".

Supported now: VW MHI2 (`MHI2_ER_VWG13_P4521` first, read-only test build). Audi is next;
see [DESIGN.md](DESIGN.md).
