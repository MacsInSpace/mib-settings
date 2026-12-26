/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.mibsettings.audiold;

/**
 * Our rows' texts. A row asks for its text by number, and the menu software finds the module by number / 10000: ours
 * must be the settings module's (11), and are far above its own.
 */
final class Texts {
    static final int FIRST = 119000;
    private static final String[] TEXT = new String[SettingsPage.LINES + 1];

    private Texts() {
    }

    static boolean ours(int id) {
        return id >= FIRST && id < FIRST + TEXT.length;
    }

    static synchronized String get(int id) {
        String text = TEXT[id - FIRST];
        return text == null ? "" : text;
    }

    static synchronized void set(int row, String text) {
        TEXT[row] = text;
    }
}
