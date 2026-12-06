# Newer Audi front-end (MHI2Q / "evo high": A4 B9 K3346, Q7, and similar)

Status: plan, 2026-12-06. Code after the VW page has passed its car test.

## Starting point

kamgurgul's `CarPlaySettingsUi` (mib2q-carplay, GPL-3) adds settings to Connection
manager > Options on MHI2Q by replacing `de.audi.tghu.connectivity.hmi.Activator`:
its `getScreenFactory()` returns a subclass of `evohigh.ConnectivityScreenFactory`, and
falls back to the stock factory on any Throwable. Rows are `de.esolutions.hmi.widgets
.audi.evo.*` widgets with `ChoiceModel`s; saving runs on a worker thread (see
SAVING.md).

All 25 HMI classes it uses are in the `AUG22_K3346` HMI (checked against the converted
jar). The older A6/A7 HMI lacks 19 of them, hence AUDI_OLD.md.

## Plan

1. `system/audi-evo/`: our own `Activator` + factory subclass, from kamgurgul's
   (credited), adding one "Add-on settings" entry instead of fixed CarPlay rows.
2. Rows from `.msd` via the shared `Msd`/`Pages` code (moved to `core/java`, after
   the VW test so the tested build doesn't change).
3. Coexistence: kamgurgul's jar replaces the same Activator. If both are installed
   only one loads, the same collision as on VW. So either his settings move to an
   `.msd` (examples/kamgurgul-mib2q-carplay.msd) or our installer refuses while his
   patched Activator is present, and says why.
4. Build pins the K3346 Activator and factory class hashes, as the VW build pins
   `AbstractViewHandler`; converted with luka-dev/jxe2jar only.

## Needed

- A tester with K3346 (or another evo train) and SSH, after the VW result.
- kamgurgul's answer to issue 3: one shared Activator is far better than two
  competing ones.
