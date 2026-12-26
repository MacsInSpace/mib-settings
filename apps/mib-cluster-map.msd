# mib-settings definition for mib-cluster-map
#
# Writable here = every setting the running software reads again from the installed
# settings file: at once (the HMI), or at the next phone connection. The hook lives in gal,
# which the unit starts anew for every phone (or wireless adapter) connection and which
# reads the file each time (a new gal pid per connection on every car's log; #312's frame
# size changed in one boot), so "connect" covers the hook's settings too. "Restart the
# Android Auto map" makes that connection happen without unplugging.
# The page also writes the owner's saved lines (gal_dualscreen.owner.conf) so the next
# cluster-map install keeps the choice.
# Settings that need more than their line changed name a "writer": the cluster map's own
# apply_setting.sh, in the copy of its installer the unit keeps, so no card is needed. It
# answers within a second for a file or a line, or runs the installer (CarPlay on or off and
# its size, the route map, the turn arrows) and then asks for a restart. Nothing here is
# "apply install": every row works from the page.
#
# The installer resolves every "auto" line to a real value in the installed file, so
# on the unit these are plain choices.
#
# Not here, green menu only: install, uninstall and the turn-arrows switch (they replace the
# software this page runs in), the full porting collect (too long), the page ON switch.
#
# "only" hides a group on other cars: *_AU57x_* is the Audi A6/A7 C7.5 (K3663 and
# friends), where the extra keys and the cockpit media screen exist.

app mib-cluster-map
    title    "Cluster map"
    version  "1.2.24"
    store    kv "/mnt/app/eso/lib/gal_dualscreen/gal_dualscreen.conf"
    remount  "/mnt/app"
    remember "/mnt/app/eso/lib/gal_dualscreen/gal_dualscreen.owner.conf"
    facts    CLUSTERMAP_HAS

# routefix: the route-map patch can be added and taken out here (not where it is always on).
# CLUSTERMAP_HAS: what the installer found on this unit (hwdecode: the unit's decoder is
# known to work or is set; arrows: the turn-arrows jar works on this train; carplay: this
# unit's CarPlay library is one the map knows; insets: the per-view map insets are set).
# A row that "needs" a word is hidden without it. Installs before 1.2.24 don't write the
# line: then every row shows.

# Android Auto and CarPlay are equals: a setting that only one of them reads goes in that
# one's group, and neither sits in a general group the other isn't in.
group "Android Auto"

switch GAL_DUALSCREEN_ENABLE
    label    "Android Auto map"
    on       1
    off      0
    default  1
    apply    connect
    help     "Off leaves everything installed (for a wireless adapter that stops working with the map)."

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
    apply    connect

# Changed settings count at the next phone connection; this makes one now (Android Auto
# drops and comes back), for a wireless adapter that stays plugged in.
action restart
    label    "Restart the Android Auto map"
    run      "/mnt/app/eso/lib/gal_dualscreen/soft_restart.sh"

# The picture sizes this car can use: the installer lists them in CLUSTERMAP_PICTURE_FITS
# from the cockpit window and the decoder; full_frame.sh writes the choice and checks it again.
choice CLUSTERMAP_PICTURE
    label    "Picture"
    values   std full 720p 1080p
    names    "Standard" "Sharper (full frame)" "Sharpest, 720p" "Sharpest, 1080p"
    fits     CLUSTERMAP_PICTURE_FITS
    writer   "/mnt/app/eso/lib/gal_dualscreen/full_frame.sh"
    default  std
    apply    connect

choice GAL_PLAYER_DECODER
    label    "Decoder"
    values   sw hw
    names    "Software" "Unit's decoder"
    default  sw
    apply    connect
    needs    hwdecode

# Reads only; the verdict is the last line, the details go to ClusterMap/logs/hw_check.txt.
action hwcheck
    label    "Hardware decoder check"
    run      "card:ClusterMap/GEM/hw_check.sh"

switch GAL_PLAYER_REASSERT
    label    "Keep the phone's map"
    on       1
    off      0
    default  0
    apply    connect

switch GAL_ACK_EVERY_FRAME
    label    "Less lag (ack every frame)"
    on       1
    off      0
    default  0
    apply    connect

choice GAL_PLAYER_PRIORITY_CAP
    label    "Player priority cap"
    values   0 12
    names    "Off" "12"
    default  0
    apply    connect
    level    advanced

switch CLUSTERMAP_ADD_NAVIGNORE
    label    "Keep the map during a route"
    on       1
    off      0
    default  0
    apply    reboot
    writer   "/mnt/app/eso/lib/gal_dualscreen/pkg/scripts/apply_setting.sh"
    needs    routefix

switch CLUSTERMAP_KEEP_ARROWS
    label    "Keep the turn arrows"
    on       1
    off      0
    default  0
    apply    reboot
    needs    arrows
    writer   "/mnt/app/eso/lib/gal_dualscreen/pkg/scripts/apply_setting.sh"

# One setting for both phones: the installer fills in the car maker's own free area per view.
# "fit": this car and cockpit window have numbers. Shown in both groups, as equals.
switch CLUSTERMAP_FIT_DIALS
    label    "Fit to dials (test)"
    on       1
    off      0
    default  0
    apply    reboot
    needs    fit
    writer   "/mnt/app/eso/lib/gal_dualscreen/pkg/scripts/apply_setting.sh"
    help     "Android Auto and CarPlay: the car and the cards stay clear of the dials. Your own numbers win."

# The green menu's view buttons: only with GAL_SECONDARY_LARGE_INSETS or _SPORT_INSETS set
# (else the script says so and changes nothing).
action viewclassic
    label    "Map insets: Classic view"
    run      "card:ClusterMap/GEM/view_classic.sh"
    level    advanced
    needs    insets

action viewlarge
    label    "Map insets: Large view"
    run      "card:ClusterMap/GEM/view_large.sh"
    level    advanced
    needs    insets

action viewsport
    label    "Map insets: Sport view"
    run      "card:ClusterMap/GEM/view_sport.sh"
    level    advanced
    needs    insets

group "CarPlay"
    needs    carplay

switch CLUSTERMAP_CARPLAY
    label    "CarPlay map"
    on       1
    off      0
    default  1
    apply    reboot
    writer   "/mnt/app/eso/lib/gal_dualscreen/pkg/scripts/apply_setting.sh"

# Read when the iPhone connects. No defaults: the installer writes what this car uses now
# (SEAT: card at the top).
choice CLUSTERMAP_CARPLAY_VIEW
    label    "Show"
    values   iphone full map card
    names    "The iPhone decides" "Map and turn card" "Map only" "Turn card only"
    apply    connect
    writer   "/mnt/app/eso/lib/gal_dualscreen/pkg/scripts/apply_setting.sh"

choice CLUSTERMAP_CARPLAY_CARD_POSITION
    label    "Turn card"
    values   iphone left right top
    names    "The iPhone decides" "Left" "Right" "Top"
    apply    connect
    writer   "/mnt/app/eso/lib/gal_dualscreen/pkg/scripts/apply_setting.sh"

switch CLUSTERMAP_CARPLAY_HIDE_NAV
    label    "Keep the map during a route"
    on       1
    off      0
    apply    connect
    writer   "/mnt/app/eso/lib/gal_dualscreen/pkg/scripts/apply_setting.sh"

choice CLUSTERMAP_CARPLAY_SPEEDLIMIT
    label    "Speed limit"
    values   iphone yes no
    names    "The iPhone decides" "Show" "Hide"
    apply    connect
    writer   "/mnt/app/eso/lib/gal_dualscreen/pkg/scripts/apply_setting.sh"

choice CLUSTERMAP_CARPLAY_COMPASS
    label    "Compass"
    values   iphone yes no
    names    "The iPhone decides" "Show" "Hide"
    apply    connect
    writer   "/mnt/app/eso/lib/gal_dualscreen/pkg/scripts/apply_setting.sh"

choice CLUSTERMAP_CARPLAY_ETA
    label    "Arrival time"
    values   iphone yes no
    names    "The iPhone decides" "Show" "Hide"
    apply    connect
    writer   "/mnt/app/eso/lib/gal_dualscreen/pkg/scripts/apply_setting.sh"

# Size and position, one group for each phone, the same rows in the same order. The numbers are
# how much of the picture the dials cover on each side: a larger number moves the map's middle,
# and what the phone draws on it (the car, the cards), away from that side. The map still fills the
# whole picture, so the row says which way things move.
group "Android Auto: size and position"

slider GAL_SECONDARY_DPI
    label    "Size (DPI, larger = bigger)"
    limits   60 300 1
    apply    connect

slider CLUSTERMAP_AA_TOP
    label    "Move down (space at the top)"
    limits   0 300 1
    apply    connect
    writer   "/mnt/app/eso/lib/gal_dualscreen/pkg/scripts/apply_setting.sh"

slider CLUSTERMAP_AA_BOTTOM
    label    "Move up (space at the bottom)"
    limits   0 300 1
    apply    connect
    writer   "/mnt/app/eso/lib/gal_dualscreen/pkg/scripts/apply_setting.sh"

slider CLUSTERMAP_AA_LEFT
    label    "Move right (space on the left)"
    limits   0 300 1
    apply    connect
    writer   "/mnt/app/eso/lib/gal_dualscreen/pkg/scripts/apply_setting.sh"

slider CLUSTERMAP_AA_RIGHT
    label    "Move left (space on the right)"
    limits   0 300 1
    apply    connect
    writer   "/mnt/app/eso/lib/gal_dualscreen/pkg/scripts/apply_setting.sh"

action aareset
    label    "Back to this car's tested values"
    run      "/mnt/app/eso/lib/gal_dualscreen/pkg/scripts/reset_aa_size.sh"

group "CarPlay: size and position"
    needs    carplay

# The iPhone draws everything smaller, and more map, on a display declared larger.
slider CLUSTERMAP_CARPLAY_SCALE
    label    "Size (percent, larger = smaller)"
    limits   70 200 1
    apply    reboot
    writer   "/mnt/app/eso/lib/gal_dualscreen/pkg/scripts/apply_setting.sh"

slider CLUSTERMAP_CARPLAY_TOP
    label    "Move down (space at the top)"
    limits   0 500 1
    apply    connect
    writer   "/mnt/app/eso/lib/gal_dualscreen/pkg/scripts/apply_setting.sh"

slider CLUSTERMAP_CARPLAY_BOTTOM
    label    "Move up (space at the bottom)"
    limits   0 500 1
    apply    connect
    writer   "/mnt/app/eso/lib/gal_dualscreen/pkg/scripts/apply_setting.sh"

slider CLUSTERMAP_CARPLAY_LEFT
    label    "Move right (space on the left)"
    limits   0 500 1
    apply    connect
    writer   "/mnt/app/eso/lib/gal_dualscreen/pkg/scripts/apply_setting.sh"

slider CLUSTERMAP_CARPLAY_RIGHT
    label    "Move left (space on the right)"
    limits   0 500 1
    apply    connect
    writer   "/mnt/app/eso/lib/gal_dualscreen/pkg/scripts/apply_setting.sh"

action cpreset
    label    "Back to this car's tested values"
    run      "/mnt/app/eso/lib/gal_dualscreen/pkg/scripts/reset_carplay_size.sh"

# One car's own settings: Model specific > the car > its groups. "only" hides them, and the
# submenus with them, on every other car.
group "Keys"
    under    "Model specific" "Audi A6 / A7 C7.5"
    only     *_AU57x_*

choice CLUSTERMAP_WHEEL_KEYS
    label    "Wheel keys"
    values   0 remap log
    names    "Off (stock)" "On" "Log only"
    default  0
    apply    live

choice CLUSTERMAP_WHEEL_KEYS_NEXT
    label    "Voice key"
    values   0 140001
    names    "Stock (Siri)" "Next track"
    default  140001
    apply    live

choice CLUSTERMAP_WHEEL_KEYS_PREV
    label    "Nav-info key"
    values   0 40961
    names    "Stock" "Previous track"
    default  40961
    apply    live

switch CLUSTERMAP_WHEEL_KEYS_DOUBLE_NEXT
    label    "Voice key double tap = Siri"
    on       1
    off      0
    default  1
    apply    live

switch CLUSTERMAP_WHEEL_KEYS_DOUBLE_PREV
    label    "Nav-info double tap = repeat"
    on       1
    off      0
    default  1
    apply    live

choice CLUSTERMAP_TEL_KEY
    label    "TEL key"
    values   0 smartphone log
    names    "Stock" "Opens CarPlay / AA" "Log only"
    default  0
    apply    live

choice CLUSTERMAP_TEL_KEY_LED
    label    "TEL light"
    values   0 any
    names    "Stock" "On with CarPlay / AA"
    default  any
    apply    live

switch CLUSTERMAP_TEL_KEY_PLAY
    label    "TEL starts CarPlay's music"
    on       1
    off      0
    default  0
    apply    live

choice CLUSTERMAP_CAR_KEY
    label    "Hold CAR"
    values   0 lift log
    names    "Stock" "Raise / lower" "Log only"
    default  0
    apply    live

switch CLUSTERMAP_CAR_KEY_POPUP
    label    "Raise / lower banner"
    on       1
    off      0
    default  1
    apply    live

switch CLUSTERMAP_CAR_KEY_FLASH
    label    "Raise / lower flash"
    on       1
    off      0
    default  1
    apply    live

choice CLUSTERMAP_HEATER_KEY
    label    "Hold RADIO"
    values   0 toggle log
    names    "Stock" "Heater" "Log only"
    default  0
    apply    live

switch CLUSTERMAP_HEATER_KEY_POPUP
    label    "Heater banner"
    on       1
    off      0
    default  1
    apply    live

group "Media and calls"
    under    "Model specific" "Audi A6 / A7 C7.5"
    only     *_AU57x_*

switch CLUSTERMAP_MEDIA_TEXT_TAB
    label    "Track title in the tab"
    on       1
    off      0
    default  0
    apply    live

choice CLUSTERMAP_MEDIA_TEXT_FORMAT
    label    "Tab text"
    values   title artist_title
    names    "Title" "Artist - Title"
    default  title
    apply    live

switch CLUSTERMAP_MEDIA_TEXT_ROWS
    label    "Plain media rows"
    on       1
    off      0
    default  0
    apply    live

switch CLUSTERMAP_MEDIA_TEXT_HEADER
    label    "Hide the Apple CarPlay line"
    on       1
    off      0
    default  0
    apply    live

switch CLUSTERMAP_MEDIA_TEXT_RADIO
    label    "Radio tab: Station: Artist - Title"
    on       1
    off      0
    default  0
    apply    live

choice CLUSTERMAP_MEDIA_TEXT_SCROLL
    label    "Long texts"
    values   0 once loop
    names    "Don't scroll" "Scroll once" "Scroll again and again"
    default  0
    apply    live

choice CLUSTERMAP_MEDIA_TEXT_STEP
    label    "Scroll by"
    values   char word
    names    "A character" "A word"
    default  char
    apply    live

slider CLUSTERMAP_MEDIA_TEXT_WIDTH
    label    "Tab width (characters)"
    limits   8 80 4
    default  24
    apply    live
    level    advanced

choice CLUSTERMAP_MEDIA_TEXT_ICON
    label    "Media tab icon"
    values   118 91 106 0
    names    "Media" "Audio player" "Music file" "None"
    default  118
    apply    live

switch CLUSTERMAP_MEDIA_TEXT_CASE
    label    "Capitals to title case"
    on       1
    off      0
    default  1
    apply    live

switch CLUSTERMAP_CALL_LOG
    label    "CarPlay calls"
    on       1
    off      0
    default  0
    apply    reboot

switch CLUSTERMAP_MEDIA_TEXT_CALL
    label    "Caller on the cockpit"
    on       1
    off      0
    default  0
    apply    live

switch CLUSTERMAP_AUDIO_FIX
    label    "Music back after a call"
    on       1
    off      0
    default  0
    apply    live

group "Help"

action status
    label    "Status and compatibility check"
    run      "card:ClusterMap/GEM/status.sh"

action savelogs
    label    "Save logs to SD"
    run      "card:ClusterMap/GEM/savelogs.sh"

# The quick one only: the green menu's full collect (Java image, 55 MB) takes longer than
# the page lets a script run.
action collect
    label    "Collect files for porting"
    run      "card:ClusterMap/GEM/collect_for_porting.sh"

switch GAL_PLAYER_STATS
    label    "Performance figures in the log"
    on       1
    off      0
    default  0
    apply    connect

# Takes this page off again (green menu: ClusterMapSupport > 8); gone after a reboot.
action pageoff
    label    "Settings page OFF (after a reboot)"
    run      "card:ClusterMap/GEM/opt_settings_off.sh"

slider GAL_HOOK_LOG_MAX_MB
    label    "Log size (MB)"
    limits   1 10 1
    default  1
    apply    connect
    level    advanced

switch GAL_DUALSCREEN_DEBUG
    label    "Full trace"
    on       1
    off      0
    default  0
    apply    connect
    level    advanced

