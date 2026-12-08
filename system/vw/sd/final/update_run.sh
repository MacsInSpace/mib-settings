#!/bin/sh
# Run by final/finalScript.sh on the multimedia processor during the software
# update:
#
#   update_run.sh <card path> <HW> <medium>
#
# Installs, or uninstalls when a file named UNINSTALL is in the
# MibSettings folder, or only reports (changes nothing) when one is named CHECK. Everything
# goes to MibSettings/update_result.txt on the card.
PATH=/proc/boot:/bin:/usr/bin:/usr/sbin:/sbin:/mnt/app/armle/bin:/mnt/app/armle/sbin:/mnt/app/armle/usr/bin:/mnt/app/armle/usr/sbin:$PATH
export PATH

CARD=$1
PKG=$CARD/MibSettings
RESULT=$PKG/update_result.txt
# A card used more than once keeps every earlier result, numbered.
if [ -f "$RESULT" ]; then
    N=1
    while [ -e "$PKG/update_result.$N.txt" ]; do N=$((N + 1)); done
    mv "$RESULT" "$PKG/update_result.$N.txt"
fi
# Started by the autorun file? Switch it off, so the update does not start again
# when the unit restarts with the card still in.
AUTORUN_NOTE=
if [ -f "$CARD/Swdlautorun.txt" ] && mv "$CARD/Swdlautorun.txt" "$CARD/_Swdlautorun.txt"; then
    AUTORUN_NOTE="Autorun: Swdlautorun.txt renamed to _Swdlautorun.txt (off)."
fi
echo "update_run: HW=$2 medium=$3 card=$CARD" > /tmp/mibsettings_final.txt

# Marker files: UNINSTALL or CHECK, any letter case, then nothing or a dot and
# anything (Windows hides extensions, so it may really be UNINSTALL.txt.txt).
# Not a prefix match: the scripts write uninstall_result.txt and status.txt here.
MODE=install
for f in "$PKG"/*; do
    [ -f "$f" ] || continue
    case "${f##*/}" in
        *.sh) ;;
        [Uu][Nn][Ii][Nn][Ss][Tt][Aa][Ll][Ll]|[Uu][Nn][Ii][Nn][Ss][Tt][Aa][Ll][Ll].*) MODE=uninstall ;;
    esac
done
if [ "$MODE" = install ]; then
    for f in "$PKG"/*; do
        [ -f "$f" ] || continue
        case "${f##*/}" in
            *.sh) ;;
            [Cc][Hh][Ee][Cc][Kk]|[Cc][Hh][Ee][Cc][Kk].*) MODE=check ;;
        esac
    done
fi

{
    echo "MIB Settings software update. Mode: $MODE (HW=$2 medium=$3 card=$CARD)"
    if [ -n "$AUTORUN_NOTE" ]; then echo "$AUTORUN_NOTE"; fi
    echo
    if [ "$MODE" = uninstall ]; then
        sh "$PKG/uninstall.sh"
    elif [ "$MODE" = install ]; then
        sh "$PKG/install.sh"
    fi
    echo
    sh "$PKG/status.sh"
} > "$RESULT" 2>&1

if [ "$MODE" = install ] && grep -q "^MSET_INSTALL_OK" "$RESULT"; then
    # Make the green engineering menu reachable (hold MENU > Testmode), so the
    # MibSettings screen this update copied can be used for status and uninstall.
    # The same switch the MIB2 Toolbox and mib-cluster-map set. Left on at uninstall.
    if [ -x /mnt/app/eso/bin/apps/pc ] &&
       LD_LIBRARY_PATH=/mnt/app/root/lib-target:/eso/lib:/mnt/app/usr/lib:/mnt/app/armle/lib:/mnt/app/armle/lib/dll:/mnt/app/armle/usr/lib \
       IPL_CONFIG_DIR=/etc/eso/production \
           /mnt/app/eso/bin/apps/pc b:0:0xC002000D 1 >> "$RESULT" 2>&1; then
        echo "Engineering menu enabled: hold MENU > Testmode > Green Developer Menu > MibSettings" >> "$RESULT"
    else
        echo "Engineering menu: not switched on (no pc tool on this unit)." >> "$RESULT"
    fi
fi
echo "update_run: done, mode $MODE" >> /tmp/mibsettings_final.txt
sync
