# Saving from the page (phase 3): research

Checked 2026-12-06 on the owner's P4521 HMI and the other projects' code. Built
2026-12-08 (system/vw Saver.java + core/sh/mset.sh), host-tested with a real save; first
saved and kept after a restart on the Golf (P4521), 20 Dec 2026. PATH for the child includes /mnt/app/armle/* (awk and sed live there on
P4521); /bin/sh exists on the MMX (a stock process runs as /bin/sh).

## Can the page run mset.sh?

Yes. The unit's J9 class library has `java.lang.Runtime.exec(String[] ...)` (all six
forms) and `Process`, backed by `com.ibm.oti.lang.SystemProcess`. There is no
`ProcessBuilder`. Two projects already run shell from the HMI:

- **kamgurgul** (MHI2Q): `Runtime.exec(new String[] {"/bin/sh", "-c", "unset
  LD_PRELOAD; PATH=/proc/boot:/bin:/usr/bin:/usr/sbin:/sbin; mount -uw /mnt/app"})`,
  then writes the files from Java, then `sync` the same way. Saves run on a worker
  thread; the UI shows the pending value until the worker finishes.
- **tomasz** (MU1367): runs a helper binary with a fixed argv, `waitFor()`, and closes
  the process's streams in `finally`.
- **chrzanowy**: writes from Java only (temp file, sync, rename), no exec.

## What our page must do

- Fixed argv, never a command line built from values:
  `{"/bin/sh", "<installed mset.sh>", "set", APP, KEY, VALUE}`. The value has already
  been checked against the definition, and mset.sh checks it again.
- **Unset `LD_PRELOAD`.** The VW lsd.sh exports
  `LD_PRELOAD=/lib/libecpp-ne.so.4:/mnt/app/root/lib-target/libcgdrv.so` (the
  graphics driver) for the HMI; a child shell would load it too. Pass an explicit
  environment (`exec(argv, envp)`) with only `PATH=/proc/boot:/bin:/usr/bin:/sbin:/usr/sbin`.
- Run it on a worker thread, never on the HMI event thread: `waitFor()` blocks, and a
  remount can take a moment. One save at a time (mset.sh also locks per app).
- Read stdout and stderr to the end and close all three streams, or the child can
  block on a full pipe and the HMI leaks file handles.
- A time limit: if mset.sh hasn't finished in 10 s (180 s for a setting with a `writer`,
  whose script may run the app's installer and finishes even if the page stops waiting), `destroy()` it, show "not saved",
  and keep the lock file for mset.sh's own stale-lock message.
- After it returns 0, read the value back from the store before showing it as saved.
- Log the exit code and mset.sh's last line to /tmp/mib-settings-ui.log.

## Open

- Whether `destroy()` on J9/QNX kills the shell's children (a `mount`): test on the unit
  with a script that sleeps.
- `notify` scripts (run by mset.sh after a write) inherit the clean environment; check
  that's enough for cluster-map's restart helper.
