#!/bin/sh
# mib-settings Audi test build: take the settings page out again. The jar first (that alone
# gives the factory menu back), then the registrations and the green menu screen.
PATH=/proc/boot:/bin:/usr/bin:/usr/sbin:/sbin:/mnt/app/armle/bin:/mnt/app/armle/sbin:/mnt/app/armle/usr/bin:/mnt/app/armle/usr/sbin:$PATH
export PATH
case "$0" in
    /*) HERE=${0%/*} ;;
    *)  HERE=$(pwd)/${0%/*} ;;
esac
HERE=$(cd "$HERE" && pwd)
RESULT="$HERE/uninstall_result.txt"
APP=${MSET_TEST_APP:-/mnt/app}
app_rw() { [ -n "${MSET_TEST_APP:-}" ] || mount -uw $APP; }
app_ro() { [ -n "${MSET_TEST_APP:-}" ] || mount -ur $APP 2>/dev/null; }
LSD_DIR=$APP/eso/hmi/lsd
say() { echo "$*"; echo "$*" >> "$RESULT"; }
if [ -z "${MSET_TEST_APP:-}" ] && [ ! -w "$HERE" ]; then mount -uw "${HERE%/*}" 2>/dev/null; fi
: > "$RESULT"
say "mib-settings uninstall (Audi)  $(date 2>/dev/null)"
app_rw || { say "FAILED: could not make $APP writable. Nothing changed."; exit 1; }
rm -f "$LSD_DIR/jars/MibSettings.jar" "$LSD_DIR/jars/MibSettings.mset_new"
sync
if [ -f "$LSD_DIR/jars/MibSettings.jar" ]; then say "FAILED: the jar is still there."; app_ro; exit 1; fi
say "Jar: gone from $LSD_DIR/jars."
if [ -d "$LSD_DIR/mibsettings" ]; then if rm -rf "$LSD_DIR/mibsettings"; then say "Registrations removed."; fi; fi
if [ -f "$APP/eso/hmi/engdefs/mib-settings.esd" ]; then
    if rm -f "$APP/eso/hmi/engdefs/mib-settings.esd"; then say "Green menu screen removed (gone after the restart)."; fi
fi
sync
app_ro
say "MSET_UNINSTALL_OK"
say "Done. Restart the unit."
exit 0
