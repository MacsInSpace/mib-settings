# mib-settings definition for mib-cluster-map (example, not shipped yet)
#
# The store is the INSTALLED copy of gal_dualscreen.conf. The installer resolves
# every "auto" line there to a real value, and the hook treats an unknown value
# (including "auto") as off. So on the unit these are plain choices, not tristates.
# A tristate needs an app that resolves "auto" at run time.
#
# Paths below are examples. The app's installer writes the real ones at install
# (it knows where it mounted the card and put the conf); never ship /fs/sda0 fixed.

app mib-cluster-map
    title    "Cluster map"
    version  "1.2.17"
    store    kv "/mnt/app/eso/lib/gal_dualscreen/gal_dualscreen.conf"
    remount  "/mnt/app"

group "Cluster map"

switch GAL_DUALSCREEN_ENABLE
    label    "Phone map on the cockpit"
    on       1
    off      0
    default  1
    apply    reboot

choice GAL_SECONDARY_UI_THEME
    label    "Day/night"
    values   0 1 2
    names    "Follow the headlights" "Always light" "Always dark"
    default  0
    apply    connect
    help     "Waze stays dark whatever is set."

switch CLUSTERMAP_SPLASH
    label    "Start-up splash"
    on       1
    off      0
    default  1
    apply    reboot

group "Picture"

choice GAL_PLAYER_DECODER
    label    "Decoder"
    values   sw hw
    names    "Software (works everywhere)" "Unit's decoder"
    default  sw
    apply    reboot

switch CLUSTERMAP_FULL_FRAME
    label    "Sharper map (full frame)"
    on       1
    off      0
    default  0
    apply    install

switch GAL_ACK_EVERY_FRAME
    label    "Less lag (ack every frame)"
    on       1
    off      0
    default  0
    apply    reboot

choice GAL_PLAYER_PRIORITY_CAP
    label    "Player priority cap"
    values   0 12
    names    "Off" "12"
    default  0
    apply    reboot
    level    advanced

group "Buttons"

choice CLUSTERMAP_WHEEL_KEYS
    label    "Wheel buttons (A6/A7 K3663)"
    values   0 remap
    names    "Stock" "Next/previous song"
    default  0
    apply    install

choice CLUSTERMAP_TEL_KEY
    label    "TEL key (A6/A7 K3663)"
    values   0 smartphone
    names    "Stock" "Opens CarPlay / Android Auto"
    default  0
    apply    install

group "Advanced"
    level    advanced

slider GAL_HOOK_LOG_MAX_MB
    label    "Log size (MB)"
    limits   1 10 1
    default  1
    apply    reboot

info GAL_VC_CONTEXT
    label    "Cockpit context (set by the installer)"

info GAL_SECONDARY_FPS
    label    "Declared frame rate"

action status
    label    "Status and compatibility check"
    run      "/fs/sda0/ClusterMap/GEM/status.sh"

action savelogs
    label    "Save logs to SD"
    run      "/fs/sda0/ClusterMap/GEM/savelogs.sh"
