# Example: chrzanowy/mhi2-aid-carplay (MHI2 MU1161/MU1367, Google Maps on the cockpit).
# Written from the repo at 7fbf8f3 (2026-11-29), not by its author; not shipped.
# Its page also blocks choices while Android Auto is off or a trial start is pending.
# The writer script is where that logic would live: mset.sh checks the value, then runs
# the writer to do the write (index lines C + W). Keys with their own store stay X.

app chrzanowy-aid-carplay
    title    "CarPlay / AA on the cockpit"
    store    kv "/mnt/persist/pmcp/aa-extra.conf"
    writer   "/mnt/app/carplaymaps/mset_writer.sh"      # hypothetical

choice PMCP_AA_OUTPUT
    label    "Android Auto output"
    values   direct ring
    names    "pmcp MOST writer" "CarPlay bridge (fallback)"
    missing  direct
    apply    reboot

choice SPEEDLIMIT_MODE
    label    "Speed limit"
    store    file "/mnt/persist/pmcp/native-speedlimit-mode"
    values   off turnto street
    names    "Off" "Before street name" "Street name (trial)"
    missing  off
    apply    reboot
