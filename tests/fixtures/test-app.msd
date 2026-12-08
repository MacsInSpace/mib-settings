# Fixture for tests/test_mset.sh: one of each kind, independent of any real app.
app test-app
    title    "Test app"
    store    kv "/mnt/app/test/app.conf"
    remount  "/mnt/app"
    remember "/mnt/app/test/app.owner.conf"

switch GAL_DUALSCREEN_ENABLE
    label    "Map"
    on       1
    off      0
    apply    reboot

choice GAL_SECONDARY_UI_THEME
    label    "Day/night"
    values   0 1 2
    apply    connect

choice GAL_PLAYER_DECODER
    label    "Decoder"
    values   sw hw
    apply    connect

switch CLUSTERMAP_SPLASH
    label    "Splash"
    on       1
    off      0
    apply    live

choice CLUSTERMAP_FULL_FRAME
    label    "Full frame (installer)"
    values   0 1
    apply    install

slider GAL_HOOK_LOG_MAX_MB
    label    "Log size"
    limits   1 10 1

info GAL_VC_CONTEXT
    label    "Context"
