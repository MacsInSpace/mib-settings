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
    run      "/fs/sda0/ClusterMap/GEM/savelogs.sh"
```

| Element | Required | Optional |
|---|---|---|
| `switch KEY` | `label`, `on`, `off` | `default`, `apply`, `level`, `help`, `label.xx` |
| `tristate KEY` | `label`, `values` (3, first is the auto value) | `names`, ... |
| `choice KEY` | `label`, `values` (2-16) | `names`, ... |
| `slider KEY` | `label`, `limits MIN MAX STEP` (integers) | `unit`, ... |
| `info KEY` | `label` | `help` |
| `action ID` | `label`, `run` | `confirm "text"`, `level` |
| `group "Name"` | | `level` (applies to the elements after it) |

`apply`: `live` | `connect` | `reboot` | `install` (default `reboot`).
`level`: `normal` | `advanced` (default `normal`).

A value not in `values` / outside `limits` is shown as "other: VALUE" and is never
rewritten unless the owner picks a new one.
