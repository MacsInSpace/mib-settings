/* SPDX-License-Identifier: GPL-3.0-or-later
 *
 * From harman-f/mhi2_altscreen_carplay MibrMenuKeyBack (GPL-3.0).
 */
package org.mibsettings.vw;

import de.vw.mib.asl.api.system.ASLSystemAPI;
import de.vw.mib.asl.api.system.ASLSystemFactory;
import de.vw.mib.asl.api.system.KeyAdapter;
import de.vw.mib.asl.api.system.KeyListener;

/**
 * The MENU button while our page is up. The HMI's state machine does not know our page and still believes the menu
 * grid is shown, so it ignores MENU. This adds a listener (the factory's stay) that goes back to the grid.
 */
final class MenuKey extends KeyAdapter {
    private static MenuKey armed;

    private MenuKey() {
    }

    static void arm() {
        if (armed != null) {
            return;
        }
        try {
            ASLSystemAPI api = ASLSystemFactory.getSystemApi();
            if (api == null) {
                UiLog.log("MENU_KEY_NO_API");
                return;
            }
            MenuKey listener = new MenuKey();
            api.addKeyListener(KeyListener.KEY_MENU, listener);
            armed = listener;
        } catch (Throwable error) {
            UiLog.log("MENU_KEY_ARM_FAILED", error);
        }
    }

    static void disarm() {
        MenuKey listener = armed;
        armed = null;
        if (listener == null) {
            return;
        }
        try {
            ASLSystemFactory.getSystemApi().removeKeyListener(KeyListener.KEY_MENU, listener);
        } catch (Throwable error) {
            UiLog.log("MENU_KEY_DISARM_FAILED", error);
        }
    }

    @Override
    public void onReleased(int key) {
        if (key == KeyListener.KEY_MENU && armed == this) {
            UiLog.log("MENU_KEY");
            Screens.backToHome();
        }
    }
}
