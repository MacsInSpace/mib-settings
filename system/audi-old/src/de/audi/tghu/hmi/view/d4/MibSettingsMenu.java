/* SPDX-License-Identifier: GPL-3.0-or-later */
package de.audi.tghu.hmi.view.d4;

/** Reads the menu's state, which the factory only shows to its own package. Changes nothing. */
public final class MibSettingsMenu {
    private MibSettingsMenu() {
    }

    public static boolean onScreen(MenuWidgetD4 menu) {
        return menu.connected;
    }

    /** The row under the cursor, or null. */
    public static Object focused(MenuWidgetD4 menu) {
        return menu.focusedDisplayLine < menu.noOfDisplayLines ? menu.getMenuItem(menu.focusedDisplayLine) : null;
    }
}
