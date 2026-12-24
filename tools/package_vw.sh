#!/bin/sh
# Assemble the VW test SD card: build/sd/ (copy everything in it to the card's root)
#   MibSettings/      jar, installer, apps, green menu screen, final script
#   metainfo2.txt     makes the card a software update (MENU hold > Software update)
#   Swdlautorun.txt   starts that update by itself when the card goes in
set -eu
R=$(cd "$(dirname "$0")/.." && pwd)
S=$R/build/sd
O=$S/MibSettings
rm -rf "$S"; mkdir -p "$O/apps" "$O/GEM" "$O/final"
cp "$R/build/vw/MibSettings.jar" "$O/"
# trains with their own build: TRAINS names MibSettings-<name>.jar, built with
#   system/vw/build.sh <that train's lsd.jar> build/vw-<name>
for j in $(awk '!/^#/ && NF > 1 { print $2 }' "$R/system/vw/sd/TRAINS" | sort -u); do
    n=${j#MibSettings-}; n=${n%.jar}
    [ -f "$R/build/vw-$n/MibSettings.jar" ] || { echo "TRAINS lists $j: build build/vw-$n first"; exit 1; }
    cp "$R/build/vw-$n/MibSettings.jar" "$O/$j"
done
cp "$R/system/vw/sd/install.sh" "$R/system/vw/sd/uninstall.sh" "$R/system/vw/sd/status.sh" "$R/system/vw/sd/page.sh" "$R/system/vw/sd/page_off.sh" "$R/system/vw/sd/page_on.sh" "$R/system/vw/sd/TRAINS" "$R/system/vw/sd/README.txt" "$O/"
cp "$R/system/vw/sd/GEM/mib-settings.esd" "$O/GEM/"
cp "$R/system/vw/sd/final/finalScript.sh" "$R/system/vw/sd/final/update_run.sh" "$O/final/"
python3 "$R/tools/msd.py" "$R/apps/mib-cluster-map.msd" "$R/build/idx" >/dev/null
cp "$R/apps/mib-cluster-map.msd" "$O/apps/"
python3 "$R/tools/msd.py" "$R/apps/mib-cluster-map.msd" "$O/apps" >/dev/null || { echo "msd check failed"; exit 1; }
cp "$R/core/sh/mset.sh" "$O/"
mkdir -p "$O/icons" && cp "$R"/system/vw/sd/icons/*.png "$O/icons/"
# every tile picture install.sh names is on the card (tile_skoda.png once wasn't)
for i in $(grep -o 'tile[a-z_]*\.png' "$O/install.sh" | sort -u); do
    [ -s "$O/icons/$i" ] || { echo "install.sh names icons/$i, which is not on the card"; exit 1; }
done
# Ready-made markers: move one up into MibSettings/ to change what the update does.
M="$O/to uninstall, move this file up one folder"
mkdir -p "$M"
printf 'While this file (UNINSTALL.txt) is in the MibSettings folder,\r\nthe software update from this card REMOVES mib-settings. Move it back here to install again.\r\n' > "$M/UNINSTALL.txt"
M="$O/to only check, move this file up one folder"
mkdir -p "$M"
printf 'While this file (CHECK.txt) is in the MibSettings folder,\r\nthe software update from this card CHANGES NOTHING: it only writes the status to\r\nupdate_result.txt. Move it back here to install.\r\n' > "$M/CHECK.txt"
# Empty, as in M.I.B. and mib-cluster-map: the unit starts the update when the card goes
# in. update_run.sh renames it to _Swdlautorun.txt afterwards so it doesn't loop.
: > "$S/Swdlautorun.txt"
bad=$(perl -ne 'if (/\r|[^\x00-\x7F]/) { print "$ARGV\n"; close ARGV }' "$O"/*.sh "$O"/final/*.sh "$O"/GEM/*.esd | sort -u)
[ -z "$bad" ] || { echo "REJECTED: CR or non-ASCII in: $bad"; exit 1; }
VER="test-$(date +%y%m%d%H%M)-$(git -C "$R" rev-parse --short HEAD 2>/dev/null || echo local)"
python3 "$R/tools/make_metainfo.py" "$S" "$VER"
(cd "$O" && shasum -a 256 MibSettings*.jar *.sh TRAINS apps/*.msd apps/*.idx GEM/*.esd final/*.sh icons/*.png > SHA256SUMS.txt)
echo "$S  ($VER)"; (cd "$S" && find . -type f | sort)
