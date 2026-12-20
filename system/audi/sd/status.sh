#!/bin/sh
# mib-settings (Audi): what is installed, and the page's log from this start. Writes status.txt on the card.
PATH=/proc/boot:/bin:/usr/bin:/usr/sbin:/sbin:/mnt/app/armle/bin:$PATH
case "$0" in
    /*) HERE=${0%/*} ;;
    *)  HERE=$(pwd)/${0%/*} ;;
esac
HERE=$(cd "$HERE" && pwd)
OUT="$HERE/status.txt"
[ -w "$HERE" ] || mount -uw "${HERE%/*}" 2>/dev/null
LSD_DIR=${MSET_TEST_APP:-/mnt/app}/eso/hmi/lsd
{
    echo "mib-settings status (Audi)  $(date 2>/dev/null)"
    grep "Current train" /net/rcc/dev/shmem/version.txt /dev/shmem/version.txt 2>/dev/null | head -1
    echo "--- jars on the unit (all of them are loaded)"
    ls -l "$LSD_DIR/jars" 2>&1
    echo "--- jars on the card"
    ls -l "$HERE"/MibSettings-*.jar 2>&1
    echo "--- loaded by the running menu software (its command line)"
    J9LINE=$(pidin arg 2>/dev/null | grep 'lsd[.]jxe' | grep Xbootclasspath)
    if [ -z "$J9LINE" ]; then
        echo "MibSettings.jar loaded: unknown (no menu software line from pidin)"
    elif echo "$J9LINE" | grep -q 'MibSettings[.]jar'; then
        echo "MibSettings.jar loaded: yes"
    else
        echo "MibSettings.jar loaded: no (the menu software started without it)"
    fi
    echo "--- setter and registered apps"
    ls -l "$LSD_DIR/mibsettings" "$LSD_DIR/mibsettings/apps" 2>&1
    echo "--- last saves (/tmp/mib-settings.log)"
    tail -8 /tmp/mib-settings.log 2>/dev/null || echo "(none this start)"
    echo "--- page switch (green menu Page off / Page on)"
    if [ -f "$LSD_DIR/mibsettings/OFF" ]; then echo "page: OFF (factory menu)"; else echo "page: on"; fi
    echo "--- page log (/tmp/mib-settings-ui.log)"
    cat /tmp/mib-settings-ui.log 2>&1
} > "$OUT" 2>&1
cat "$OUT"
