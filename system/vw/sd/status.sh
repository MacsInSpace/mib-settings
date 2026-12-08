#!/bin/sh
# mib-settings: what is installed, and the page's log from this start. Writes status.txt on the card.
PATH=/proc/boot:/bin:/usr/bin:/usr/sbin:/sbin:/mnt/app/armle/bin:$PATH
case "$0" in
    /*) HERE=${0%/*} ;;
    *)  HERE=$(pwd)/${0%/*} ;;
esac
HERE=$(cd "$HERE" && pwd)
OUT="$HERE/status.txt"
[ -w "$HERE" ] || mount -uw "${HERE%/*}" 2>/dev/null
LSD_DIR=/mnt/app/eso/hmi/lsd
{
    echo "mib-settings status  $(date 2>/dev/null)"
    grep "Current train" /net/rcc/dev/shmem/version.txt /dev/shmem/version.txt 2>/dev/null | head -1
    echo "--- lsd.sh line"
    grep -n '# mib-settings' "$LSD_DIR/lsd.sh" || echo "(none)"
    echo "--- loaded by the running menu software (its command line)"
    if pidin arg 2>/dev/null | grep -q 'MibSettings.jar'; then
        echo "MibSettings.jar loaded: yes"
    elif pidin arg 2>/dev/null | grep -q 'lsd.jxe'; then
        echo "MibSettings.jar loaded: no (the menu software started without it)"
    else
        echo "MibSettings.jar loaded: unknown (pidin gave no menu software line)"
    fi
    echo "--- jar on card"
    ls -l "$HERE/MibSettings.jar" 2>&1
    echo "--- registered apps"
    ls -l "$LSD_DIR/mibsettings/apps" 2>&1
    echo "--- green menu screen"
    ls -l /mnt/app/eso/hmi/engdefs/mib-settings.esd 2>&1
    echo "--- off switch"
    ls -l /tmp/mib-settings-ui-off 2>&1
    echo "--- page log (/tmp/mib-settings-ui.log)"
    cat /tmp/mib-settings-ui.log 2>&1
} > "$OUT" 2>&1
cat "$OUT"
