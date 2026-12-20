# HOME screen tile (VW)

Status: first car test Dec 2026 (owner's Golf, P4521): the tile shows on HOME and a tap
opens the page. Two faults, both fixed and host-tested, retest next:
- **Blank tile:** `StaticImageUI` paints a skin `Image` and never reads `get_imageFile`.
  The icon now has its own painter (`TileIconUI`), which loads the PNG by its path.
- **App-Connect list flashed before the page:** the desktop starts the transition before it
  activates the screen, and the page only opened on activate. It is now up before the
  switch, and on Back it stays up until the switch to HOME is over.

Icon: rocket in a circle (`system/vw/sd/icons/tile.svg` -> `tile.png`, installed as
`lsd/mibsettings/tile.png`). The App-Connect entry stays until the tile is proven.

The retest's log should show `PAGE_EARLY` before `SCREENS_ENTERED_SMI`, then
`HOME_TILE_ICON_LOADED 256x256` and `HOME_TILE_ICON_DRAWN`. `HOME_TILE_ICON_LOAD_FAILED`
gives the reason if the tile is still blank.

What the first car test must show (`/tmp/mib-settings-ui.log`):
- `HOME_TILE_SEED` (the stock tile's widget tree, to make the icon exact) and
  `HOME_TILE_ATTACHED`; the tile on HOME with the rocket and "Add-on settings".
- Tap before App-Connect settings was shown since the start: `SCREENS_SMI_UNKNOWN`
  (known limit of this build: the desktop only knows that handler once it was shown).
- Open App-Connect > Settings once (`SCREENS_SMI ...`), HOME, tap: `SCREENS_ENTERED_SMI`,
  `PAGE_OPEN_FROM_TILE`; Back on the first level: `SCREENS_BACK_HOME`.

## Checked on P4521 (owner's Golf)

- The HOME grid is view `Sgm` (`skin1/viewhandler.zip` -> `Sgm.jxe`), view targetId
  `33077553`, tile list targetId `99828432`: the same numbers as harman-f's Skoda
  MU1440 tile, so their tile technique applies.
- `AbstractTemplateList` has public `setWidgetCloneFactory`, `setListItemTransfer`,
  `getWidgetCloneFactory`, `getListItemTransfer`. So our existing view hook (init of the
  `Sgm` view) can add a tile to the stock list. harman-f patches `WidgetFactoryImpl`
  slot 55 instead; we don't need to, which keeps us to one patched factory class.
- Every framework class harman-f's page opener uses (SmartViewHandler, ScreenAreaDude,
  ScreenTree, ViewHandlerProvider, SkinClassLoader, Timer, ...) is in the P4521 HMI.
  The donor page `Ssm_5458` is in `skin1/viewhandler.zip`.

## Plan

1. Tile: on `Sgm` init, find list `99828432`, take a stock tile as the size and
   animation template, build a new `ListItem` (not a clone: a clone keeps the stock
   tile's tap event), label "Add-on settings", circle icon. Wrap the list's clone
   factory and item transfer so the extra item survives list refreshes. Any Throwable:
   remove our tile, leave the stock list.
2. Tap: open an owned copy of `Ssm_5458` on the HOME screen area (harman-f's
   `MibrSsmNativePage` route: fresh handler from the skin loader, `SmartViewHandler`,
   enter via the screen area; back returns to HOME with the focus restored), and fill
   it with the same `SettingsPage`/`Pages` as App-Connect.
3. Off by default? No: the tile is the point of installing. The green menu Page off
   (`lsd/mibsettings/OFF`) and `/tmp/mib-settings-ui-off` also hide the tile.
4. Icon: a rocket in a circle (owner's choice, 8 Dec 2026; may be redrawn later). The
   tile replaces the App-Connect entry: the page lives in one place.

Adapted from harman-f/mhi2_altscreen_carplay `modules/menu/source` (GPL-3), credited.

## Needed

- `Sgm.jxe` and `Ssm_5458.jxe` converted with luka-dev/jxe2jar for host tests (the
  tile list's real children and the donor's widget tree).
- Car test: tile shows, tap opens, Back returns to HOME on the same tile, tiles can
  still be re-ordered, no change after the card is removed.
