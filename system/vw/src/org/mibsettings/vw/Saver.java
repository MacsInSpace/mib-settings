/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.mibsettings.vw;

import java.io.File;
import java.io.InputStream;

/**
 * Saves one setting by running the installed mset.sh (core/sh/mset.sh: checks the value against the app's index,
 * locks, backs up, writes, reads back, remembers it for the app's next install, mounts read-only again).
 *
 * Never on the HMI thread: a worker runs {"/bin/sh", mset.sh, "set", APP, KEY, VALUE} with a fixed argv (no command
 * line built from values) and only PATH in the environment (the HMI's LD_PRELOAD must not reach the child), reads its
 * output to the end, closes every stream, and stops it after LIMIT_MS. The result goes back to the HMI thread through
 * the view event dispatcher. One save at a time.
 *
 * docs/SAVING.md has the research (kamgurgul and tomasz run shell from the HMI the same way).
 */
final class Saver {
    static final long LIMIT_MS = 10000;
    /**
     * A setting with a writer: the app's own script may run its installer. Past the limit only mset.sh is stopped; the
     * writer keeps its output in a file, so it goes on to its end.
     */
    static final long WRITER_LIMIT_MS = 180000;
    /** An action (an app's own script: restart, status, Save logs) may take longer than a save. */
    static final long RUN_LIMIT_MS = 120000;
    // the same PATH as the card scripts: awk, sed and friends live under /mnt/app/armle on these units
    static final String[] ENV = new String[] {"PATH=/proc/boot:/bin:/usr/bin:/usr/sbin:/sbin:/mnt/app/armle/bin:"
            + "/mnt/app/armle/sbin:/mnt/app/armle/usr/bin:/mnt/app/armle/usr/sbin"};

    /** Told on the HMI thread when a save ended. */
    interface Done {
        void saved(String key, String value, boolean ok, String message);
    }

    /** The installed setter, <HMI dir>/lsd/mibsettings/mset.sh; null when missing (saving off). */
    static String mset;
    static String shell = "/bin/sh";
    /** Host tests: keep the result for runPendingForTest() (the test's thread plays the HMI thread). */
    static boolean inlineForTest;
    private static Runnable pending;
    static Done listener;
    private static boolean busy;
    // no class literals on the unit's class format (46): a plain lock object
    private static final Object LOCK = new Object();
    private static Thread worker;

    private Saver() {
    }

    static boolean available() {
        return mset != null && new File(mset).isFile();
    }

    static boolean busy() {
        synchronized (LOCK) {
            return busy;
        }
    }

    /** Starts a save; false when one is running or saving is not installed. */
    static boolean start(final String app, final String key, final String value, final boolean writer) {
        synchronized (LOCK) {
            if (busy || !available()) {
                return false;
            }
            busy = true;
        }
        final String[] argv = new String[] {shell, mset, "set", app, key, value};
        worker = new Thread(new Runnable() {
            public void run() {
                String[] result = execute(argv, writer ? WRITER_LIMIT_MS : LIMIT_MS);
                finish(key, value, result);
            }
        }, "mib-settings-save");
        worker.start();
        UiLog.log(new StringBuffer("SAVE_START ").append(app).append(' ').append(key).append('=').append(value)
                .toString());
        return true;
    }

    /**
     * Starts an app's action through mset.sh run (it runs only the path the app's index names for that id); false
     * when a save or run is going or saving is not installed. Reported like a save, with value "run".
     */
    static boolean startRun(final String app, final String id) {
        synchronized (LOCK) {
            if (busy || !available()) {
                return false;
            }
            busy = true;
        }
        final String[] argv = new String[] {shell, mset, "run", app, id};
        worker = new Thread(new Runnable() {
            public void run() {
                String[] result = execute(argv, RUN_LIMIT_MS);
                finish(id, "run", result);
            }
        }, "mib-settings-run");
        worker.start();
        UiLog.log(new StringBuffer("RUN_START ").append(app).append(' ').append(id).toString());
        return true;
    }

    /** Host tests: wait for the running save. */
    static void awaitForTest() throws InterruptedException {
        Thread t = worker;
        if (t != null) {
            t.join(RUN_LIMIT_MS + 5000);
        }
    }

    /** Host tests: the save's result, delivered on the calling thread. */
    static void runPendingForTest() {
        Runnable r;
        synchronized (LOCK) {
            r = pending;
            pending = null;
        }
        if (r != null) {
            r.run();
        }
    }

    /** {exit code, last line of output}. */
    static String[] execute(String[] argv, final long limit) {
        Process process = null;
        final Process[] watched = new Process[1];
        final boolean[] ended = new boolean[1];
        String last = "";
        int code = -1;
        try {
            process = Runtime.getRuntime().exec(argv, ENV);
            watched[0] = process;
            Thread watchdog = new Thread(new Runnable() {
                public void run() {
                    try {
                        Thread.sleep(limit);
                    } catch (InterruptedException stop) {
                        return;
                    }
                    synchronized (ended) {
                        if (!ended[0]) {
                            UiLog.log("SAVE_TIMEOUT, stopping mset.sh");
                            watched[0].destroy();
                        }
                    }
                }
            }, "mib-settings-save-limit");
            watchdog.start();
            // mset.sh writes a line or two; stderr is read after stdout (it is tiny, never fills a pipe)
            last = lastLine(process.getInputStream(), "");
            last = lastLine(process.getErrorStream(), last);
            code = process.waitFor();
            synchronized (ended) {
                ended[0] = true;
            }
            watchdog.interrupt();
        } catch (Throwable error) {
            UiLog.log("SAVE_RUN_FAILED", error);
            last = "could not run the setter";
        } finally {
            if (process != null) {
                close(process.getInputStream());
                close(process.getErrorStream());
                try {
                    process.getOutputStream().close();
                } catch (Throwable ignored) {
                    // closing only
                }
            }
        }
        return new String[] {String.valueOf(code), last};
    }

    private static void finish(final String key, final String value, String[] result) {
        final boolean ok = "0".equals(result[0]);
        String line = result[1];
        if (line.startsWith("FAILED: ")) {
            line = line.substring(8);
        }
        final String message = line;
        UiLog.log(new StringBuffer("SAVE_END ").append(key).append(" exit=").append(result[0]).append(' ')
                .append(result[1]).toString());
        Runnable done = new Runnable() {
            public void run() {
                synchronized (LOCK) {
                    busy = false;
                }
                Done target = listener;
                if (target != null) {
                    try {
                        target.saved(key, value, ok, message);
                    } catch (Throwable error) {
                        UiLog.log("SAVE_RESULT_FAILED", error);
                    }
                }
            }
        };
        try {
            if (inlineForTest) {
                synchronized (LOCK) {
                    pending = done;
                }
            } else if (de.vw.mib.widgets.internal.ServiceManager.eventDispatcher == null) {
                UiLog.log("SAVE_NO_DISPATCHER result dropped");
                synchronized (LOCK) {
                    busy = false;
                }
            } else {
                de.vw.mib.widgets.internal.ServiceManager.eventDispatcher.invoke(done);
            }
        } catch (Throwable error) {
            UiLog.log("SAVE_DISPATCH_FAILED", error);
            synchronized (LOCK) {
                busy = false;
            }
        }
    }

    private static String lastLine(InputStream in, String previous) throws Exception {
        StringBuffer line = new StringBuffer();
        String last = previous;
        int c;
        int total = 0;
        // read to the end (a child must never block on a full pipe), keep the last line
        while ((c = in.read()) >= 0 && total++ < 1048576) {
            if (c == '\n') {
                if (line.length() > 0) {
                    last = line.toString().trim();
                }
                line.setLength(0);
            } else if (c != '\r') {
                line.append((char) c);
            }
        }
        if (line.length() > 0) {
            last = line.toString().trim();
        }
        return last;
    }

    private static void close(InputStream in) {
        try {
            in.close();
        } catch (Throwable ignored) {
            // closing only
        }
    }
}
