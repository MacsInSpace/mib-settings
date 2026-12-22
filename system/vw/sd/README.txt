mib-settings, VW test build
Made for: MHI2_ER_VWG13_P4521 (MU1367), car-tested on a Golf, and MHI2_ER_SKG13_P4526
(not car-tested yet). 1280x640 screen only (Skoda: the 9.2" Columbus). install.sh refuses
trains that are not in TRAINS.

What it does
  The menu grid gets one more tile, "Add-on settings" (a rocket). It opens a page that lists
  the apps that registered settings (here: mib-cluster-map); pick a choice and it is saved.

The card (FAT32; copy everything in the package to the card's root)
  MibSettings/       this folder: jar, installer, menu screen
  metainfo2.txt      makes the card a software update
  Swdlautorun.txt    starts that update by itself when the card goes in
  Keep the card in the same slot afterwards: the jar is loaded from it.

Install, no SSH (software update)
  Park, engine running or charger on. Put the card in SD slot 1.
  - With Swdlautorun.txt on the card the update starts by itself within a minute or two.
  - Otherwise: hold MENU > Software updates/versions > Update > SD card > "MIB Settings".
  The unit may restart and show a module list ("MibSettings OK"): press back. A
  "Version back documentation" screen is normal: press Cancel. Then hold the power
  button about 10 s to restart. MENU > Add-on settings.
  Result: MibSettings/update_result.txt on the card (ends with the status).
  The update renames Swdlautorun.txt to _Swdlautorun.txt so it doesn't start again;
  rename it back to run it again.

  Marker files change what the update does. Move one from its folder up into
  MibSettings/, run the update, move it back:
    UNINSTALL.txt   "to uninstall, move this file up one folder": removes mib-settings
    CHECK.txt       "to only check, move this file up one folder": changes nothing,
                    writes the status to update_result.txt

Green menu
  The update adds a screen and switches the menu on: hold MENU > Testmode > Green
  Developer Menu > MibSettings > 1. Status / 2. Install / 3. Uninstall.

SSH (still works)
  sh <card>/MibSettings/install.sh       -> install_result.txt on the card
  sh <card>/MibSettings/uninstall.sh     -> uninstall_result.txt
  sh <card>/MibSettings/status.sh        -> status.txt (includes /tmp/mib-settings-ui.log)

What's new in this build
  The tile works from the first tap after a start. The page has its own screen: nothing is
  added to App-Connect > Settings any more and nothing there is needed.
  The rocket is drawn like the factory icons. MENU goes back to the grid.
  Saving: pick a choice and it is saved (mset.sh: check, backup, write, read back).
  Grey choices are set on the app's card: change them there and install again.
  Settings for other cars are hidden; groups are sub-menus; "Advanced" at the end.

Back to stock
  Quickest: green menu > MibSettings > 4. Page off, then restart: no tile. 5. Page on brings it back. Only a small OFF file
  beside the registered apps changes; lsd.sh and the jar stay as they are.
  The jar is on the unit (lsd/jars): the unit mounts the card after the menu software
  has started, so it can't be loaded from the card.
  For good: UNINSTALL marker + update, green menu > 3. Uninstall, or uninstall.sh.
  Just this start: touch /tmp/mib-settings-ui-off and leave the menu grid once.

One card per package: mib-cluster-map's card has its own metainfo2.txt, so don't merge
the two onto one card for the software update route.

Report: update_result.txt or status.txt, plus photos of the tile and a page.
