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

## What's needed before code

- A converted `lsd.jar` of `K3663` (the A6/A7 testers' train) to pin the Activator and
  factory classes, as the VW build pins `AbstractViewHandler`. We have K3341 converted;
  K3663 porting zips have no `lsd.jxe`.
- How the Setup menu lists its entries (`SettingsScreenBag1..5`, `MainSK*` screens) and
  where an extra entry can be added without renumbering stock screen IDs. Next step:
  decompile `SettingsScreenFactory.createScreen` and the bag classes (CFR is in
  `mibtoolbox/vc-build/tools`).
- A3 AU37x: lsd.sh loads every jar in `lsd/jars/` (the "AUTOJARS" layout); check its
  widget package is the same `tghu.hmi.view`.

## Test cars

A6/A7 C7.5 K3663 owners already testing cluster-map add-ons (#254, #258).
