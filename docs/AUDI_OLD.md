# Older Audi front-end (A6/A7 C7.5 AU57x, probably A3 AU37x)

Status: research, 2026-12-06. Checked against the converted HMI of the US A6 `K3341`
(`lsd_K3341.jar`) and the `K3663` lsd.sh from a porting zip.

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

## What's still needed before code

- A K3663 HMI converted with luka-dev/jxe2jar (only K3341 so far) to pin the classes
  and check screen 110024 is built the same way.
- How `MenuWidgetD4` handles children added or removed after `connected()`
  (decompile `MenuWidgetD4` and `AbstractContainerWidget`).
- A3 AU37x: lsd.sh loads every jar in `lsd/jars/` (the "AUTOJARS" layout); check its
  widget package is the same `tghu.hmi.view`.
## Test cars

A6/A7 C7.5 K3663 owners already testing cluster-map add-ons (#254, #258).
