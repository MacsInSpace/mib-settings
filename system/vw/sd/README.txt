mib-settings, VW test build (read-only page)
Made for: MHI2_ER_VWG13_P4521 (MU1367), 1280x640 screen. install.sh refuses other trains.

What it does
  App-Connect > Settings gets one more entry, "Add-on settings". It lists the apps that
  registered settings (here: mib-cluster-map) and shows their current values.
  Nothing can be changed in this build: choices are grey and "nothing is saved".

Install (SSH, or any way you run a script from the card)
  sh <card>/MibSettings/install.sh       -> install_result.txt on the card
  Restart the unit (hold the power button about 10 s).
  App-Connect > Settings > Add-on settings

Back to stock
  Quickest: take this card out and restart. The jar lives on the card; lsd.sh only
  loads it when the file is there.
  For good: sh <card>/MibSettings/uninstall.sh, then restart.
  Just this start: touch /tmp/mib-settings-ui-off before opening App-Connect.

Report
  sh <card>/MibSettings/status.sh        -> status.txt on the card (includes the page log
                                            /tmp/mib-settings-ui.log)
  Photos of the entry and a page help a lot.
