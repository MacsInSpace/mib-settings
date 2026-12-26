# Settings definition format (`.msd`), version 1

Plain text, UTF-8, one file per app. Same layout rules as GEM `.esd`: an element
keyword at the start of a line, its properties on the indented lines below, `#`
starts a comment, strings in double quotes.

## The app block (first element, exactly one)

```
app mib-cluster-map
    title    "Cluster map"
    version  "1.2.17"
    store    kv "/mnt/app/eso/lib/gal_dualscreen/gal_dualscreen.conf"
    notify   "/mnt/app/eso/lib/gal_dualscreen/mset_notify.sh"   # optional
    remount  "/mnt/app"                                         # optional
```

- `app ID`: lower case, `a-z 0-9 -`, unique; the file is `ID.msd`.
- `store kv|dir|flag PATH`: where the values live (see DESIGN.md, Stores).
- `notify`: run after a successful write as `notify KEY VALUE`.
- `remount`: the only mount point the setter may remount read-write.

## Settings

```
group "Picture"

tristate GAL_PLAYER_DECODER
    label    "Hardware decoder"
    label.de "Hardware-Decoder"
    values   auto sw hw
    names    "Auto" "Off" "On"
    default  auto
    apply    reboot
    level    normal
    help     "Auto: on where owners have tested it."

switch CLUSTERMAP_SPLASH
    label    "Start-up splash"
    on       1
    off      0
    default  1
    apply    connect

choice GAL_SECONDARY_UI_THEME
    label    "Day/night"
    values   0 1 2
    names    "Follow the headlights" "Always light" "Always dark"
    default  0

slider GAL_HOOK_LOG_MAX_MB
    label    "Log size (MB)"
    limits   1 8 1          # min max step
    default  1

info GAL_VC_CONTEXT
    label    "Cockpit context (set by the installer)"

action savelogs
    label    "Save logs to SD"
    run      "card:ClusterMap/GEM/savelogs.sh"
```

| Element | Required | Optional |
|---|---|---|
| `switch KEY` | `label`, `on`, `off` | `default`, `apply`, `level`, `help`, `label.xx` |
| `tristate KEY` | `label`, `values` (3, first is the auto value) | `names`, ... |
| `choice KEY` | `label`, `values` (2-16) | `names`, `fits KEY2`, ... |
| `slider KEY` | `label`, `limits MIN MAX STEP` (integers) | `unit`, ... |
| `info KEY` | `label` | `help` |
| `action ID` | `label`, `run` | `confirm "text"`, `level` |
| `group "Name"` | | `level`, `only`, `needs` (apply to the elements after it), `under` |

`apply`: `live` | `connect` | `reboot` | `install` (default `reboot`). `install` means the
app's installer reads the setting from its card: the page shows it but never changes it
("change it on the card, then install again"), and `mset.sh` refuses it.

`only PATTERN...` (on a group or a setting): show it only on these trains; `*` matches
any run of characters (`*_AU57x_*`). The page reads the unit's train once; when it can't,
everything shows. Use it so owners see only what exists in their car.

`facts KEY` (on the app, `kv` store) and `needs WORD...` (on a group or a setting): show
it only when every word is in KEY's stored value, a space-separated list the app's
installer writes, such as `CLUSTERMAP_HAS=hwdecode arrows`. Use it for what depends on the
unit and not only on the train. A setting's own `needs` replaces its group's. While
nothing is stored under KEY (an older install) everything shows; an empty value hides
every row that needs a word. It only hides rows: `mset.sh` still accepts the key.

`under "Menu" ["Menu" ["Menu"]]` (on a group): the submenus the group sits in, outermost
first. Groups under the same names share one row, at the place of the first of them. Use
it for one car's own settings, together with `only`, so other cars don't see the submenu:

```
group "Keys"
    under    "Model specific" "Audi A6 / A7 C7.5"
    only     *_AU57x_*
```

A page from before `under` (2026-12-26) ignores it and shows the group on the first level.

Groups are sub-pages: an app with more than one group opens to its group list. Settings
marked `level advanced` sit behind an "Advanced" row at the end of their group.

App property `remember PATH`: the app's own file of the owner's choices. After a save,
`mset.sh` replaces the key's lines there with `KEY=VALUE` (creating the file), so the app's
next install keeps the choice. mib-cluster-map uses `gal_dualscreen.owner.conf`.
`level`: `normal` | `advanced` (default `normal`).

A slider shows its stored number and offers the steps one and ten either side of it.
Use a step of 1 when an installer may write any number: a value off the steps can be left, but not picked again.
A value not in `values` / outside `limits` is shown as "other: VALUE" (a slider: the number) and is never
rewritten unless the owner picks a new one.

`run`: a path on the unit, or `card:FOLDER/FILE` for a script on the app's SD card.
Cards mount at `/fs/sda0`, `/fs/sdb0` or `/fs/usb0` depending on the slot, so a fixed
card path is refused; the page finds the card that holds `FOLDER/FILE`.

## Stores per setting (version 1.1)

The app's `store` is the default. A setting can have its own, for apps that keep
each option in its own file (as tomasz's, kamgurgul's and chrzanowy's do):

```
choice SPEEDLIMIT_MODE
    label    "Speed limit"
    store    file "/mnt/persist/pmcp/native-speedlimit-mode"   # whole file is the value
    values   off turnto street
    missing  off            # what no file (or no line) means; writing it removes the file

switch AA_MAP
    label    "Android Auto map on the cockpit"
    store    flag "/mnt/app/root/aa_cluster.off"                # the file's presence is the value
    on       absent
    off      present

switch WIRELESS_CARPLAY
    label    "Wireless CarPlay"
    store    kv "/mnt/icab/persistent/cpmap-ui/wireless-carplay.state"
    field    enabled        # the key inside the file (default: the setting's KEY)
    on       true
    off      false

choice LAYOUT
    ...
    alias    leftAligned left    # a raw value read as one of the values (repeatable)
```

| Property | Meaning |
|---|---|
| `store kv\|file\|flag PATH` | where this setting lives; must be on the unit |
| `field NAME` | the key inside a `kv` file |
| `missing VALUE` | the value when the file or key isn't there; must be one of `values` |
| `alias RAW VALUE` | another spelling of a value the app accepts when reading |
| `writer PATH` | (app or setting) the app's own setter, run as `writer KEY VALUE` |

`flag` holds switches only, with `on`/`off` set to `absent`/`present`.

Use `writer` when a plain write isn't enough: the file carries a checksum or a
generation counter, a change must touch several files, or the app refuses changes in
some states. The framework still checks the value against the definition, takes the
lock and logs; the writer does the write.

A setting in the app's `kv` store with a writer is indexed as `C` plus `W KEY PATH`:
`mset.sh set` checks the value, takes the lock, runs `/bin/sh PATH KEY VALUE` and reads
the value back from the store (the writer must write the KEY line). A slider is indexed as
`R` plus the same `W` line. The page waits up to 180 s for a setting with a writer (10 s for
a plain one), so the writer may run the app's own installer. After that only `mset.sh` is
stopped: a writer that takes long must send its output to a file, not to the page, and must
be able to finish alone. Its last line is what the page shows after a failure. With this an
app needs no `apply install` rows: they are shown grey, and owners read that as broken. A setting with its
own store is still `X KEY`: `mset.sh` refuses to change it, and the page shows it.

`fits KEY2` (on a choice): the page offers only the values listed, space-separated, in
KEY2's stored value, for an app whose installer knows what this car can use (cluster-map
writes `CLUSTERMAP_PICTURE_FITS=std full 720p` from the cockpit window and the decoder).
When KEY2 is missing, every value is offered. The setter still accepts any listed value;
the app's writer refuses one that doesn't fit.

An action is indexed as `A ID PATH`. `mset.sh run APP ID` runs only that path (a
`card:FOLDER/FILE` is looked for on every card and stick), under the app's lock. Exit 0
and 3 (nothing to do) count as done; the page shows the script's last line.
