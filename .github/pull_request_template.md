<!-- The rules this is checked against: CONTRIBUTING.md, "Rules for every pull request". -->

**What it does, and for which cars:**

**Tested on:** make, firmware train (`MHI2_...`), what you did on the car, and the log lines that show it.

**Checklist** ([rules](https://github.com/MacsInSpace/mib2h-settings/blob/main/CONTRIBUTING.md#rules-for-every-pull-request)):
- [ ] Nothing is written to the unit before the checks and the backup (rule 1)
- [ ] The uninstall removes everything this adds (rule 2)
- [ ] Only commands every unit has; no `mkdir` or rename in `/tmp` (rule 3)
- [ ] No fixed card path (rule 4)
- [ ] Every new `/tmp` log has a size cap and is listed in `tests/test_rules.sh` (rule 5)
- [ ] No addresses, names, phone numbers, VINs or IMSIs in logs or commits (rule 6)
- [ ] Off by default, and nothing changes for other cars (rule 7)
- [ ] Patched factory classes pinned and built from each train's own file; positions from the canvas (rule 8)
- [ ] `@Override` on every method overriding a factory class's; generation changes in the variant script (rule 8)
- [ ] No firmware files or classes taken from them; no build output (rule 9)
- [ ] Writers and actions run only through `mset.sh` from the index; `apply` matches when the app reads it (rule 10)
- [ ] Rows that can't work on a unit are hidden there (`only`, `needs`) (rule 10)
- [ ] A new cluster map row is in its green menu and docs too; its `menu_docs_check.py --page` passes (rule 10)
- [ ] Anything that differed between firmwares is written above (rule 10)
- [ ] `sh tests/test_rules.sh`, `tests/test_msd.py` and `tests/test_mset.sh` pass
