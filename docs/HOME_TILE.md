# HOME screen tile (VW)

Status: the tile opens a screen of its own. Host-tested through the factory's real desktop
classes; tested on the Golf (P4521) on 20 Dec 2026.

Car tests so far (owner's Golf, P4521):
- **8 Dec 2026:** the tile shows and a tap opens the page. Blank icon (`StaticImageUI` never
  reads `get_imageFile`; now our own painter `TileIconUI`), and the App-Connect list flashed.
- **20 Dec 2026:** the icon shows, but twice as high as the factory's and rough (a 256 px
  picture scaled by the unit). A tap did nothing until App-Connect > Settings had been opened
  once. Owner's decision: the page must not live under App-Connect > Settings or rely on it.

## How it works

- `HomeTile` adds the tile to the grid's list.
- A tap (`Screens`) asks the factory's view cache for a screen called `MsetPage`, with
  `OwnView` as the supplier. `OwnView` makes a second object of the factory class `Ssm_5458`
  with its own data and events (`IsolatedServices`), and `MenuHook` puts `SettingsPage` over
  it before it is drawn. The factory caches, reloads (theme change) and destroys it.
- The real App-Connect setup screen is never touched.
- Back on the first level, or MENU, goes back to the grid. If the page can't be built, the
  unit goes back by itself.
- Icon: `tile.svg` -> `tile.png`, 128x128, drawn 1:1. 78 px high, 3.5 px lines, light to grey
  from top to bottom, black shadow: measured on the factory's 235x154 tile icons. Rebuild:
  `rsvg-convert -w 128 -h 128 tile.svg -o tile.png`.

The car log (`/tmp/mib-settings-ui.log`) should show `HOME_TILE_TAP`, `OWN_VIEW_CREATED`,
`PAGE_ATTACHED`, `SCREENS_OPENED`, then `SCREENS_BACK_HOME`.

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

Adapted from harman-f/mhi2_altscreen_carplay `modules/menu/source` (GPL-3), credited.
