mib2h-settings, Audi test build. MIB2 High only (firmware name MHI2_...).
Your firmware name must be in the file TRAINS (install.sh refuses every other). Tried in two
cars so far: Audi A3 (MHI2_ER_AU37x_P5089) and A4 B9 (MHI2_ER_AUG22_K3346).

What it does
  MENU > Settings > MMI settings gets one more row at the bottom, "Add-on settings". It opens
  the settings of the mods that registered some (here: mib-cluster-map). Turn and press to
  choose, Back to go back. Grey-type settings say why they can't be changed there.
  One file is added to the unit (lsd/jars/MibSettings.jar), plus a small folder beside it and a
  green menu screen. lsd.sh and the factory software are not changed.

Install (software update)
  Park, engine running or charger on. Copy everything in the package to the root of a FAT32
  card and put it in SD slot 1. The update starts by itself within a minute or two; if not,
  start it from the engineering menu's software update page, source SD card.
  "Version back documentation" screen: press Cancel. Then restart the unit: hold the
  MMI's restart keys, or the power button about 10 s.
  Result: MibSettings/update_result.txt on the card.

Check or uninstall with the card
  Move UNINSTALL.txt or CHECK.txt from its folder up into MibSettings/, rename
  _Swdlautorun.txt back to Swdlautorun.txt, put the card in. Move the file back afterwards.

Green menu > MibSettings
  1. Status / 2. Install / 3. Uninstall / 4. Page off (factory menu) / 5. Page on
  Restart after 2 to 5.

SSH, if the menu ever does not come up
  mount -uw /mnt/app ; rm /mnt/app/eso/hmi/lsd/jars/MibSettings.jar ; mount -ur /mnt/app
  and restart. That one file is the whole change to the menu software.

Please report
  status.txt (green menu > 1. Status, after opening the page once) and photos of the MMI
  settings list, the page and a setting's choices. Did Back, the cursor and saving work?
