/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.mibsettings.vw;

/**
 * VWG11 only (system/vw/vwg11/variant.py): the skins number their widgets per firmware. Read from each train's skins
 * (Ssm_5458 and Sgm constant pools, every skin of a train gives the same numbers, 2026-12-24):
 *   A: K3342, K3332 (VW), K3333, K3343 (Skoda)
 *   B: P3301 (VW), P3302 (SEAT), P0627 (China)
 * HOME's own id picks the set. The page still finds every part by that id before it changes anything, so an
 * unknown firmware leaves the menu stock.
 */
final class Ids {
    //                             VIEW    LIST    GREY_BAR SELECTOR PLAIN   BACKGROUND HEADLINE FRAME
    private static final int[][] SETS = {
        {122103, 122107, 122358, 122327, 122323, 122311, 122312, 122372},
        {122096, 122100, 122351, 122320, 122316, 122304, 122305, 122365},
    };
    private static int chosen = -1;

    private Ids() {
    }

    /** True when homeId is a known HOME; the page's ids are then that firmware's. */
    static boolean use(int homeId) {
        for (int i = 0; i < SETS.length; i++) {
            if (SETS[i][0] == homeId) {
                if (chosen != i) {
                    int[] s = SETS[i];
                    HomeTile.VIEW_ID = s[0];
                    HomeTile.LIST_ID = s[1];
                    SettingsPage.ID_GREY_BAR = s[2];
                    SettingsPage.ID_SELECTOR = s[3];
                    SettingsPage.ID_PLAIN_ENTRY = s[4];
                    SettingsPage.ID_BACKGROUND = s[5];
                    SettingsPage.ID_HEADLINE = s[6];
                    SettingsPage.ID_FRAME = s[7];
                    chosen = i;
                    UiLog.log("IDS_SET", String.valueOf(i));
                }
                return true;
            }
        }
        return false;
    }
}
