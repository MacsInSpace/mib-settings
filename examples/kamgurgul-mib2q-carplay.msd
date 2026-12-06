# Example: kamgurgul/mib2q-carplay (Audi MHI2Q / evo high), CarPlaySettings.
# Written from the repo at 96da8b1 (2026-12-05), not by its author; not shipped.
# One small file per setting under /mnt/app; the default is "no file", so writing the
# default value removes the file (missing). "1" is read as "yes" (alias).

app kamgurgul-mib2q-carplay
    title    "CarPlay cockpit"
    store    dir "/mnt/app/root"
    remount  "/mnt/app"

switch MAP
    label    "CarPlay map on the cockpit"
    store    flag "/mnt/app/mibr-carplay111.noadvertise"
    on       absent
    off      present

choice LAYOUT
    label    "Maneuver layout"
    store    file "/mnt/app/root/mibr-carplay111-nav.maneuverLayout"
    values   default left top right
    names    "Default" "Left" "Top" "Right"
    missing  default
    alias    leftAligned left
    alias    topAligned top
    alias    rightAligned right

switch SHOW_ETA
    label    "Arrival time"
    store    file "/mnt/app/root/mibr-carplay111-nav.showETA"
    on       yes
    off      no
    missing  no
    alias    1 yes

choice SHOW_SPEED_LIMIT
    label    "Speed limit"
    store    file "/mnt/app/root/mibr-carplay111-nav.showSpeedLimit"
    values   no yes user
    names    "Off" "On" "User"
    missing  no
    alias    1 yes

switch AA_MAP
    label    "Android Auto map on the cockpit"
    store    flag "/mnt/app/root/aa_cluster.off"
    on       absent
    off      present

switch AA_DAYNIGHT
    label    "Android Auto day/night"
    store    flag "/mnt/app/root/aa_cluster.daynight"
    on       present
    off      absent

choice FPS
    label    "Frame rate"
    store    file "/mnt/app/root/mibr-carplay111-fps"
    values   30 60
    missing  30

# Hardware decoder (two files, plus clearing this boot's failure markers) needs the
# app's own writer; left out.
