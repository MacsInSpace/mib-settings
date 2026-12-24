/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.mibsettings.vw;

/**
 * One .msd element as a row: every choice shown, the saved one marked. A choice is saved through Saver (mset.sh) unless
 * the setting is install-time (apply install: the app's installer reads it from its card), an info row, or the app is
 * not installed; then the row says why.
 */
final class MsdSetting extends Setting {
    static final String INSTALL_TIME = "Only changes with an install: set it in the app's settings file on the card, then install again.";
    static final String SHOWN_ONLY = "Shown only, set by the app.";
    static final String NOT_INSTALLED = "Not installed: nothing to change.";
    static final String NO_SETTER = "Saving is not installed: install mib-settings again.";
    static final String BUSY = "Still saving the last change.";
    static final String SAVING = "Saving...";
    static final String APPLYING = "Applying, this can take a minute. Leave the car on.";
    static final String RUNNING = "Running...";
    private static final int[] WINDOW = new int[] {-10, -1, 0, 1, 10};
    private final Msd.App app;
    private final Msd.Item item;
    private final String[] values;
    private final String[] names;

    MsdSetting(Msd.App owner, Msd.Item element) {
        app = owner;
        item = element;
        if (item.type.equals("slider")) {
            values = sliderWindow(item, stored());
            names = values;
        } else if (item.type.equals("info")) {
            String v = stored();
            values = new String[] {v == null ? "" : v};
            names = new String[] {v == null ? "not set" : v};
        } else if (item.fits != null) {
            String[][] offered = fitting(item, (String) app.values.get(item.fits), stored());
            values = offered[0];
            names = offered[1];
        } else {
            values = item.values;
            names = item.names;
        }
    }

    /**
     * fits: the values listed in the fits key's stored value (space-separated), in the item's order, plus the stored
     * value so the row still shows it. Every value when the key is missing (an older install).
     */
    static String[][] fitting(Msd.Item item, String list, String stored) {
        if (list == null || list.trim().length() == 0) {
            return new String[][] {item.values, item.names};
        }
        String padded = new StringBuffer(" ").append(list.trim()).append(' ').toString();
        int n = 0;
        boolean[] keep = new boolean[item.values.length];
        for (int i = 0; i < item.values.length; i++) {
            String v = item.values[i];
            keep[i] = padded.indexOf(new StringBuffer(" ").append(v).append(' ').toString()) >= 0 || v.equals(stored);
            if (keep[i]) {
                n++;
            }
        }
        if (n == 0) {
            return new String[][] {item.values, item.names};
        }
        String[] v = new String[n];
        String[] w = new String[n];
        int j = 0;
        for (int i = 0; i < item.values.length; i++) {
            if (keep[i]) {
                v[j] = item.values[i];
                w[j] = item.names[i];
                j++;
            }
        }
        return new String[][] {v, w};
    }

    boolean isAction() {
        return item.type.equals("action");
    }

    String label() {
        return item.label;
    }

    int count() {
        return Math.min(values.length, SettingsPage.MAX_CHOICES);
    }

    String choice(int i) {
        return names[i];
    }

    int current() {
        if (isAction()) {
            return 0;
        }
        if (!app.installed) {
            return -1;
        }
        String v = stored();
        if (v == null) {
            return -1;
        }
        for (int i = 0; i < count(); i++) {
            if (v.equals(values[i])) {
                return i;
            }
        }
        return -1;
    }

    String invalidText() {
        if (!app.installed) {
            return "not installed";
        }
        String v = stored();
        if (v == null) {
            return "not set";
        }
        // a number between two steps is still the number
        return item.type.equals("slider") ? v : new StringBuffer("other: ").append(v).toString();
    }

    /** Why this setting can't be changed from the page at all; null when it can. */
    String readOnlyReason() {
        if (isAction()) {
            return Saver.available() ? null : NO_SETTER;
        }
        if (item.type.equals("info")) {
            return SHOWN_ONLY;
        }
        if (item.apply.equals("install")) {
            return INSTALL_TIME;
        }
        if (!app.installed) {
            return NOT_INSTALLED;
        }
        if (!Saver.available()) {
            return NO_SETTER;
        }
        return null;
    }

    String blocked(int i) {
        String reason = readOnlyReason();
        if (reason != null) {
            return reason;
        }
        return Saver.busy() ? BUSY : null;
    }

    /** Starts the save; the page shows SAVING until Saver reports back on the HMI thread. */
    String select(int i) throws Exception {
        String reason = blocked(i);
        if (reason != null) {
            throw new IllegalStateException(reason);
        }
        if (isAction()) {
            if (!Saver.startRun(app.id, item.key)) {
                throw new IllegalStateException(BUSY);
            }
            return RUNNING;
        }
        if (i == current()) {
            return "";
        }
        if (!Saver.start(app.id, item.key, values[i], item.writer != null)) {
            throw new IllegalStateException(BUSY);
        }
        return item.writer != null && item.apply.equals("reboot") ? APPLYING : SAVING;
    }

    String key() {
        return item.key;
    }

    /** The line shown after a save: when the change counts, from the setting's apply. */
    String savedText() {
        if (item.apply.equals("live")) {
            return "Saved. Counts within a few seconds.";
        }
        if (item.apply.equals("connect")) {
            return "Saved. Reconnect the phone to use it.";
        }
        return "Saved. Restart the unit (hold the power button ~10 s) to use it.";
    }

    /** The stored value now, for the read back after a save. */
    String storedValue() {
        return stored();
    }

    String valueAt(int i) {
        return values[i];
    }

    String hint() {
        return null;
    }

    private String stored() {
        if (isAction()) {
            return "run";
        }
        return (String) app.values.get(item.key);
    }

    /**
     * Every step when they fit; otherwise the stored value with one and ten steps either way (fewer at an end), so a
     * long range is crossed in a few picks and still set exactly.
     */
    static String[] sliderWindow(Msd.Item item, String stored) {
        int n = (item.max - item.min) / item.step + 1;
        int[] pick;
        if (n <= SettingsPage.MAX_CHOICES) {
            pick = new int[n];
            for (int i = 0; i < n; i++) {
                pick[i] = item.min + i * item.step;
            }
        } else {
            int cur = item.min;
            try {
                cur = Integer.parseInt(stored);
            } catch (Throwable ignored) {
                // not a number: start at min
            }
            int ci = (cur - item.min) / item.step;
            if (ci < 0) {
                ci = 0;
            }
            if (ci > n - 1) {
                ci = n - 1;
            }
            int[] all = new int[WINDOW.length];
            int count = 0;
            for (int i = 0; i < WINDOW.length; i++) {
                int at = ci + WINDOW[i];
                if (at < 0) {
                    at = 0;
                }
                if (at > n - 1) {
                    at = n - 1;
                }
                if (count == 0 || all[count - 1] != at) {
                    all[count++] = at;
                }
            }
            pick = new int[count];
            for (int i = 0; i < count; i++) {
                pick[i] = item.min + all[i] * item.step;
            }
        }
        String[] r = new String[pick.length];
        for (int i = 0; i < pick.length; i++) {
            r[i] = String.valueOf(pick[i]);
        }
        return r;
    }
}
