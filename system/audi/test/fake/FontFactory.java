/* SPDX-License-Identifier: GPL-3.0-or-later. Host test only: no fonts (the real ones need the unit's graphics). */
package de.audi.tghu.settings.hmi.@PKG@;

public class FontFactory {
    public static de.esolutions.hmi.widgets.audi.base.eal.IWrappedFont[] getFonts(int a, int b,
            de.audi.atip.base.IFrameworkAccess fw) {
        return new de.esolutions.hmi.widgets.audi.base.eal.IWrappedFont[8];
    }
}
