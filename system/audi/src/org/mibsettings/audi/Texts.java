/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.mibsettings.audi;

/** Our rows' texts. A row asks its screen factory for a text id; ours are far above the settings module's own. */
final class Texts {
    static final int FIRST = 1190000;
    private static final String[] TEXT = new String[SettingsPage.ROWS + 1];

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
