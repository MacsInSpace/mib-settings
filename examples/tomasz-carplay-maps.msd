# Example: tomasz-twardzicki/MHI2-Carplay-Maps settings-v2 (MU1367).
# Written from the repo at fda1104 (2026-11-19), not by its author; not shipped.
# Each setting is a small file (format=1, value, generation, crc32) with .pending and
# .previous copies. The page can read the value field. A plain write would break the
# checksum, so changes go through the app's own writer.

app tomasz-carplay-maps
    title    "CarPlay maps"
    store    dir "/mnt/icab/persistent/cpmap-ui"
    writer   "/mnt/app/carplaymaps/cpmap_set.sh"        # hypothetical

switch MAP_ON_COCKPIT
    label    "Map on the cockpit"
    store    kv "/mnt/icab/persistent/cpmap-ui/maps.state"
    field    enabled
    on       true
    off      false
    missing  true

switch WIRELESS_CARPLAY
    label    "Wireless CarPlay"
    store    kv "/mnt/icab/persistent/cpmap-ui/wireless-carplay.state"
    field    enabled
    on       true
    off      false
    missing  false

choice CARD_POSITION
    label    "Navigation card"
    store    kv "/mnt/icab/persistent/cpmap-ui/navigation-card.state"
    field    position
    values   0 1 2 3
    names    "Centre" "Left" "Right" "Off"
    missing  2

choice VC_ANIMATION
    label    "VC animation"
    store    kv "/mnt/icab/persistent/cpmap-ui/animation.state"
    field    mode
    values   0 1 2
    names    "Every connection" "Once per boot" "Off"
    missing  1

# ProjectionSettings (map / mirror / info bit masks) needs its own page; left out.
