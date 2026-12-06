/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.mibsettings.vw;

/**
 * One .msd element as a row. Phase 2 (read-only test build): every choice is shown, the saved one marked, none can be
 * picked; select() never writes.
 */
final class MsdSetting extends Setting {
    static final String READ_ONLY = "Test build: shows values only, nothing is saved.";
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
        } else {
            values = item.values;
            names = item.names;
        }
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
        return v == null ? "not set" : new StringBuffer("other: ").append(v).toString();
    }

    String blocked(int i) {
        return READ_ONLY;
    }

    String select(int i) throws Exception {
        throw new IllegalStateException(READ_ONLY);
    }

    String hint() {
        return null;
    }

    private String stored() {
        return (String) app.values.get(item.key);
    }

    /** Up to MAX_CHOICES steps: min, max, the stored value and its neighbours, in order. */
    static String[] sliderWindow(Msd.Item item, String stored) {
        int n = (item.max - item.min) / item.step + 1;
        int max = SettingsPage.MAX_CHOICES;
        int[] pick;
        if (n <= max) {
            pick = new int[n];
            for (int i = 0; i < n; i++) {
                pick[i] = item.min + i * item.step;
            }
        } else {
            int cur = item.min;
            try {
                cur = Integer.parseInt(stored);
            } catch (Throwable ignored) {
                // not a number: centre on min
            }
            int ci = (cur - item.min) / item.step;
            if (ci < 0) {
                ci = 0;
            }
            if (ci > n - 1) {
                ci = n - 1;
            }
            int start = ci - (max - 2) / 2;
            if (start < 1) {
                start = 1;
            }
            if (start + (max - 2) > n - 1) {
                start = n - 1 - (max - 2);
            }
            pick = new int[max];
            pick[0] = item.min;
            for (int i = 0; i < max - 2; i++) {
                pick[i + 1] = item.min + (start + i) * item.step;
            }
            pick[max - 1] = item.min + (n - 1) * item.step;
        }
        String[] r = new String[pick.length];
        for (int i = 0; i < pick.length; i++) {
            r[i] = String.valueOf(pick[i]);
        }
        return r;
    }
}
