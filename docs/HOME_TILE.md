# HOME screen tile (VW)

Status: research done 2026-12-06, code next. Comes after the App-Connect page passes its
car test. Placeholder icon: a plain circle (proper icon later).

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
