/* SPDX-License-Identifier: GPL-3.0-or-later */
package de.audi.tghu.hmi.view;

import java.util.List;

/** Reads what the factory widgets only show to their own package. Changes nothing. */
public final class MibSettingsTree {
    private MibSettingsTree() {
    }

    public static List children(AbstractWidget widget) {
        return widget.children;
    }

    /** A row's pictures for right-to-left languages. */
    public static int[] picturesRtl(AbstractWidget widget) {
        return widget.bitmapIndicesRtl;
    }
}
