# Older Audi front-end (A6/A7 C7.5 AU57x)

The A3 (AU37x, read in P5089) is not one of these: its menu software uses the newer widgets,
see AUDI_EVO.md.

Status, 2026-12-26: **works in one car, a K3663_1 with mib-cluster-map 1.2.24**: the page opens from Setup MMI, a setting
(TEL key) was saved twice and read back. The other eight firmwares are host-tested only. `system/audi-old/` adds an
"Add-on settings" row at the bottom of Setup MMI that opens our page in the same list. One jar for all nine
AU57x firmwares we have: `MHI2_ER_AU57x_K3663`, `P3634`, `K2570`, `K2589`, `MHI2_US_AU57x_K3341`, `K3324`, `K0538`,
`K0539`, `MHI2_CN_AU57x_K1006`. Next: one car (K3663), then a main-menu entry.

## How it was built (what the plan below turned into)

- `settings.hmi.Activator` (the same class in all nine) returns our subclass of `mibhigh3d.SettingsScreenFactory`;
  screen 110024 gets the entry and 30 hidden rows **before** it is first shown. Nothing is added to a list on screen.
- Moving the cursor: `MenuWidgetD4` has no public call for it. It does go to a visible row whose `getSelected()` is 0
  each time a row is shown or hidden, turning to the right page by itself. Our row says so until it has been drawn.
- This list has no line of explanation under a row. A hint takes up to three rows right below, which the cursor
  skips (`setFocusable(false)`), with blank rows before it when it would fall on the next page of six.
- After a key the screen draws by itself; after a queued event it does not. We call `ScreenWidget.doCheckedRepaint()`.
- Text numbers must be in the settings module's range (11xxxx): the menu software finds the module by number / 10000.
- Differences between the firmwares: K2570 and K2589 build the screen in `SettingsScreenBag1` (the others `Bag2`) with
  other arrow picture numbers, so the pictures are taken from the factory row beside ours. K1006's lsd.sh only
  differs in `-DisAsia=true`.
- **`LSD_DIR` is `/ifs` in this lsd.sh** (where lsd.jxe is), not the folder with the jars: a class path line needs the
  full `/eso/hmi/lsd/jars/...`. The card test runs the class path lines and looks at the result.
- Host test: the firmware's own menu widget is connected to a stand-in display and worked with the knob, so rows,
  cursor and paging are the car's code. The look, the fonts and the real key route need the car.

Build and test:

    system/audi-old/build.sh k3663 <converted lsd.jar> <work>/k3663     # and every other car in CARS
    tools/package_audi_old.sh <work>                                   # build/sd_audi_old
    tests/test_audi_old_sd.sh                                          # see its first lines

## What the HMI is

- Same model layer as the newer Audi ("evo high") and MHI2Q: `de.audi.atip.*`
  (`AbstractHMIActivator`, `AbstractScreenFactory`, `ChoiceModel`, `ButtonModel`,
  `LabelModel`, model banks).
- Different widget layer: `de.audi.tghu.hmi.view.*` (550 classes: `CheckBoxWidget`,
  `ComboBoxWidget`, `SubmenuWidget`, `GroupWidgetMenuItem`, `LabelWidget`, `ScreenWidget`,
  `d4.*`), skin package `mibhigh3d`, fonts through `fi.hybrid.hwg`. The newer Audi uses
  `de.esolutions.hmi.widgets.audi.evo.*` instead, which is why 19 of kamgurgul's 25
  classes are missing here.
- lsd.sh starts J9 with `-Xbootclasspath:$BOOTCLASSPATH`, built one line at a time; a
  class-replacing jar goes on its own line before `lsd.jxe` (cluster-map's
  `lsd_jar.sh` already handles this layout, the "AU57x" case).

## Hook point

The MMI's own Setup menu is the Settings module, and it has exactly the shape
kamgurgul hooks on MHI2Q (Connectivity):

```
de.audi.tghu.settings.hmi.Activator extends de.audi.atip.activator.AbstractHMIActivator
    protected AbstractScreenFactory getScreenFactory()   // new mibhigh3d.SettingsScreenFactory(fw)
```

So the front-end is:
1. A replacement `settings.hmi.Activator` (same members) whose `getScreenFactory()`
   returns our subclass of `mibhigh3d.SettingsScreenFactory`, and falls back to the stock
   factory on any Throwable (kamgurgul's pattern).
2. The subclass adds one Setup entry, "Add-on settings", then pages built from
   `.msd` rows: switch -> `CheckBoxWidget`, choice/tristate/slider -> `ComboBoxWidget`
   with a `ChoiceModel`, info -> `LabelWidget`, app list -> `SubmenuWidget`.
3. Shared with VW: `Msd`, stores, `Pages` paging logic (move to `core/java`).

## The Setup main menu (decompiled with CFR, K3341, 2026-12-06)

- `SettingsScreenFactory.createScreen(int id, int terminal)` is one switch over screen
  ids 110000-110256, each built by a static method in `SettingsScreenBag1..5`.
- Setup main is **110024** (`SettingsScreenBag2.mainSKSetupMain`). The screen is
  **800x480**: a `MenuWidgetD4` named `menu` at 79,73, 607x300, `setVisibleRows(6)`,
  with a scroll bar, a cursor bar, then one widget per row: `SubmenuPreviewWidgetD4`
  (language), `SubmenuWidget`s (`btRse`, `units`, `sds`, `smartphone`, `smartDisplay`,
  `wirelessCharging`, `factorySettings`, `update`, `updateMediaDriver`, `dataEncrypt`,
  `version`, `rseSettings`, `resetApnList`) and a `RotaryActionWidget` (brightness).
- A row's text comes from `setLabelId(resource id)`; selecting it runs
  `setEvent(id)` -> `fireSMEvent` into the generated state machine. Rows are shown or
  hidden with `setVisible`/`setEnabled` from models.
- `SubmenuWidget` is not final; `getText()` and `keyPressed(KeyEvent)` are public.

## How "Add-on settings" goes in

1. Our factory subclass overrides `createScreen`: for 110024 it calls the stock
   method, finds the widget named `menu` and adds one row after `version`:
   a `SubmenuWidget` subclass whose `getText()` returns "Add-on settings" (no resource
   id needed) and whose `keyPressed` on select opens our page instead of firing a
   state-machine event. Any other id: stock, untouched.
2. Our page can't be a new state-machine screen (the states are generated). It works
   like the VW page: it fills the same `menu` widget in place with our rows
   (`SubmenuWidget` for apps, `ComboBoxWidget`/`CheckBoxWidget` for settings), and
   Back puts the stock rows back. Six rows show at once; the
   VW page is one scrolling list (a clone of the factory list), so use the menu widget's
   own scrolling here too rather than parts.
3. Every override is wrapped: on any Throwable the stock screen is returned as built.

## Open, only a car can tell

- Answered by the K3663 photos (2026-12-26): the page draws, hints are readable. About 38 characters fit before a row
  ends in "...", so rows that open a level show only their name here, without the number of settings. A hint row had
  the arrow of a row to press: now it has none (the car's image cell draws nothing without pictures; not seen in a car yet).
- Back through every level: not in the car's log yet.
- A main-menu entry (rocket): the main menu is another module (3D wizard), not looked at yet.
