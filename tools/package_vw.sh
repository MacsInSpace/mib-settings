#!/bin/sh
# Assemble the VW test SD folder: build/sd/MibSettings/
set -eu
R=$(cd "$(dirname "$0")/.." && pwd)
O=$R/build/sd/MibSettings
rm -rf "$R/build/sd"; mkdir -p "$O/apps"
cp "$R/build/vw/MibSettings.jar" "$O/"
cp "$R/system/vw/sd/install.sh" "$R/system/vw/sd/uninstall.sh" "$R/system/vw/sd/status.sh" "$R/system/vw/sd/TRAINS" "$R/system/vw/sd/README.txt" "$O/"
python3 "$R/tools/msd.py" "$R/apps/mib-cluster-map.msd" "$R/build/idx" >/dev/null
cp "$R/apps/mib-cluster-map.msd" "$O/apps/"
(cd "$O" && shasum -a 256 MibSettings.jar *.sh TRAINS apps/*.msd > SHA256SUMS.txt)
echo "$O"; ls -la "$O"
