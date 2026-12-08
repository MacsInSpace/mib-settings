#!/bin/sh
# mib-settings: green menu > MibSettings > Page off / Page on (page_off.sh / page_on.sh run this).
# Usage: page.sh off | on
# Off = a file named OFF beside the registered apps (<lsd>/mibsettings/OFF); the page reads it when the
# settings screen is built, so the change shows after a restart. lsd.sh and the jar are not touched.
PATH=/proc/boot:/bin:/usr/bin:/usr/sbin:/sbin:/mnt/app/armle/bin:/mnt/app/armle/sbin:/mnt/app/armle/usr/bin:/mnt/app/armle/usr/sbin:$PATH
export PATH
case "$0" in
    /*) HERE=${0%/*} ;;
    *)  HERE=$(pwd)/${0%/*} ;;
esac
HERE=$(cd "$HERE" && pwd)
RESULT="$HERE/page_result.txt"
# tests/test_vw_sd.sh sets MSET_TEST_APP (a copy, no mounts)
APP=${MSET_TEST_APP:-/mnt/app}
app_rw() { [ -n "${MSET_TEST_APP:-}" ] || mount -uw $APP; }
app_ro() { [ -n "${MSET_TEST_APP:-}" ] || mount -ur $APP 2>/dev/null; }
DIR=$APP/eso/hmi/lsd/mibsettings
OFF=$DIR/OFF
case "$1" in
    on|off) WANT=$1 ;;
    *) echo "usage: page.sh off | on"; exit 2 ;;
esac
say() { echo "$*"; echo "$*" >> "$RESULT"; }

if [ -z "${MSET_TEST_APP:-}" ] && [ ! -w "$HERE" ]; then mount -uw "${HERE%/*}" 2>/dev/null; fi
: > "$RESULT"
say "mib-settings page $WANT  $(date 2>/dev/null)"
if [ ! -d "$DIR" ]; then
    say "FAILED: not installed ($DIR missing). Nothing changed."
    exit 1
fi
if [ "$WANT" = off ] && [ -f "$OFF" ]; then say "Already off."; say "MSET_PAGE_OK off"; exit 0; fi
if [ "$WANT" = on ] && [ ! -f "$OFF" ]; then say "Already on."; say "MSET_PAGE_OK on"; exit 0; fi
app_rw || { say "FAILED: could not make $APP writable. Nothing changed."; exit 1; }
if [ "$WANT" = off ]; then
    : > "$OFF"
else
    rm -f "$OFF"
fi
sync
app_ro
if [ "$WANT" = off ] && [ ! -f "$OFF" ]; then say "FAILED: OFF file not there after writing."; exit 1; fi
if [ "$WANT" = on ] && [ -f "$OFF" ]; then say "FAILED: OFF file still there."; exit 1; fi
if [ "$WANT" = off ]; then
    say "Page OFF: the App-Connect settings screen stays factory."
else
    say "Page ON."
fi
say "MSET_PAGE_OK $WANT"
say "Restart the unit (hold the power button ~10 s) for it to take effect."
exit 0
