#!/bin/sh
# Assemble the Audi A6/A7 C7.5 test SD card: build/sd_audi_old/ (copy everything in it to the card's root).
#   tools/package_audi_old.sh <dir holding <car>/MibSettings.jar for every car in system/audi-old/CARS>
# One jar for all of them: every build must have come out the same, or this stops.
set -eu
R=$(cd "$(dirname "$0")/.." && pwd)
J=$(cd "$1" && pwd)
S=$R/build/sd_audi_old
O=$S/MibSettings
A=$R/system/audi-old/sd
V=$R/system/vw/sd
rm -rf "$S"; mkdir -p "$O/apps" "$O/GEM" "$O/final"
grep -v '^#' "$R/system/audi-old/CARS" | while read -r car rest; do
    [ -s "$J/$car/MibSettings.jar" ] || { echo "no jar for $car in $J"; exit 1; }
    [ -f "$O/MibSettings.jar" ] || cp "$J/$car/MibSettings.jar" "$O/MibSettings.jar"
    cmp "$J/$car/MibSettings.jar" "$O/MibSettings.jar" || { echo "the $car jar is not the same as the others"; exit 1; }
done
cp "$A/install.sh" "$A/uninstall.sh" "$A/status.sh" "$A/TRAINS" "$A/README.txt" "$V/page_off.sh" "$V/page_on.sh" "$O/"
# the same switch as on VW, only the name of the screen differs
sed 's/no Add-on settings tile from the next start/the Setup MMI list stays factory/' "$V/page.sh" > "$O/page.sh"
grep -q 'the Setup MMI list stays factory' "$O/page.sh" || { echo "page.sh changed"; exit 1; }
cp "$V/GEM/mib-settings.esd" "$O/GEM/"
cp "$V/final/finalScript.sh" "$V/final/update_run.sh" "$O/final/"
cp "$R/apps/mib-cluster-map.msd" "$O/apps/"
python3 "$R/tools/msd.py" "$R/apps/mib-cluster-map.msd" "$O/apps" >/dev/null || { echo "msd check failed"; exit 1; }
cp "$R/core/sh/mset.sh" "$O/"
M="$O/to uninstall, move this file up one folder"
mkdir -p "$M"
printf 'While this file (UNINSTALL.txt) is in the MibSettings folder,\r\nthe software update from this card REMOVES mib-settings. Move it back here to install again.\r\n' > "$M/UNINSTALL.txt"
M="$O/to only check, move this file up one folder"
mkdir -p "$M"
printf 'While this file (CHECK.txt) is in the MibSettings folder,\r\nthe software update from this card CHANGES NOTHING: it only writes the status to\r\nupdate_result.txt. Move it back here to install.\r\n' > "$M/CHECK.txt"
: > "$S/Swdlautorun.txt"
bad=$(perl -ne 'if (/\r|[^\x00-\x7F]/) { print "$ARGV\n"; close ARGV }' "$O"/*.sh "$O"/final/*.sh "$O"/GEM/*.esd "$O/TRAINS" | sort -u)
[ -z "$bad" ] || { echo "REJECTED: CR or non-ASCII in: $bad"; exit 1; }
VER="audi-c75-$(date +%y%m%d%H%M)-$(git -C "$R" rev-parse --short HEAD 2>/dev/null || echo local)"
python3 "$R/tools/make_metainfo.py" "$S" "$VER"
(cd "$O" && shasum -a 256 *.jar *.sh TRAINS apps/*.msd apps/*.idx GEM/*.esd final/*.sh > SHA256SUMS.txt)
echo "$S  ($VER)"
