#!/usr/bin/env python3
"""Write the software-update metadata for the SD card.

    python3 tools/make_metainfo.py <card dir> <version label>

Writes <card>/metainfo2.txt and <card>/MibSettings/final/hashes.txt.

Same scheme as mib-cluster-map and the MQB Coding MIB2 Toolbox: the toolbox's
signed header unchanged (third_party/mib2-toolbox), then our own [common] section
naming the final script, then one file the update copies: the green menu screen.
That screen is the only thing the update itself writes to the unit; the final
script runs install.sh, which checks, backs up and writes.
Checksums are SHA-1.
"""
import hashlib, os, sys

PKG = "MibSettings"
ESD = "mib-settings.esd"


def sha1(path):
    return hashlib.sha1(open(path, "rb").read()).hexdigest()


def main():
    card, version = sys.argv[1], sys.argv[2]
    here = os.path.dirname(os.path.abspath(__file__))
    header = open(os.path.join(here, "..", "third_party", "mib2-toolbox", "metainfo2_signed_header.bin"), "rb").read()
    final_dir = os.path.join(card, PKG, "final")
    script = os.path.join(final_dir, "finalScript.sh")
    esd = os.path.join(card, PKG, "GEM", ESD)
    for p in [esd] + [os.path.join(final_dir, n) for n in os.listdir(final_dir) if n.endswith(".sh")]:
        data = open(p, "rb").read()
        if b"\r" in data or any(c > 127 for c in data):
            sys.exit(f"{p}: must be LF and ASCII")

    names = sorted(n for n in os.listdir(final_dir) if n.endswith(".sh"))
    hashes = "".join(
        f'FileName = "{n}"\nFileSize = "{os.path.getsize(os.path.join(final_dir, n))}"\n'
        f'CheckSum = "{sha1(os.path.join(final_dir, n))}"\n\n' for n in names)
    hpath = os.path.join(final_dir, "hashes.txt")
    open(hpath, "w", newline="\n").write(hashes)
    dir_size = sum(os.path.getsize(os.path.join(final_dir, n)) for n in names) + os.path.getsize(hpath)

    # the update compares this number: the first 8 digits of the label (yymmddHH), rising
    numeric = "".join(c for c in version if c.isdigit())[:8] or "1"
    body = f'''[common]
skipSaveTrainName = "true"
vendor = "MQB.Coding"
skipCheckSignatureAndVariant = "true"
region = "Europe"
region2 = "RoW"
region3 = "USA"
region4 = "Japan"
region5 = "China"
region6 = "Taiwan"
region7 = "Korea"
variant = "FM?-*-*-*-*"
release = "MIB Settings {version}"
skipMetaCRC = "true"
skipFileCopyCrc = "true"
skipCheckVariant = "true"
skipCheckRegion = "true"
FinalScript = "./{PKG}/final/finalScript.sh"
FinalScriptChecksum = "{sha1(script)}"
FinalScriptMaxTime = "30"
FinalScriptName = "Final Script"

[{PKG}\\final\\Dir]
FileSize = "{dir_size}"
CheckSum = "{sha1(hpath).upper()}"

[{PKG}]
VendorInfo = "MQB.Coding"
DeviceDescription = "MIB Settings"
DownloadGroup = "{PKG}"

[{PKG}\\GEM\\0\\default\\File]
checkUpdate = "true"
CheckSumSize = "524288"
CheckSum = "{sha1(esd)}"
FileSize = "{os.path.getsize(esd)}"
Version = "{numeric}"
Source = "../../{ESD}"
Destination = "/net/mmx/mnt/app/eso/hmi/engdefs/{ESD}"
DisplayName = "MIB Settings"
DeleteDestinationDirBeforeCopy = "false"
UpdateOnlyExisting = "false"
'''
    out = header + body.replace("\n", "\r\n").encode("ascii")
    open(os.path.join(card, "metainfo2.txt"), "wb").write(out)
    print(f"metainfo2.txt: {len(out)} bytes, final script sha1 {sha1(script)}")


if __name__ == "__main__":
    main()
