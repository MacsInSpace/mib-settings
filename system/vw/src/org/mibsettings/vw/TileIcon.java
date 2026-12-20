/* SPDX-License-Identifier: GPL-3.0-or-later
 *
 * Pattern from harman-f/mhi2_altscreen_carplay MibrOwnedIconImage (MIT): a stock StaticImage whose image file is ours.
 */
package org.mibsettings.vw;

import de.vw.mib.widgets.StaticImage;
import de.vw.mib.widgets.models.CommonImageModel;

/** The HOME tile's icon (<HMI dir>/lsd/mibsettings/tile.png): a stock image widget, painted by TileIconUI. */
final class TileIcon extends StaticImage implements CommonImageModel {
    private final String file;

    TileIcon(String path) {
        file = path;
    }

    public String get_imageFile() {
        return file;
    }

    public void set_imageFile(String path) {
        // ours: list data transfer and skin scripts never change it
    }

    public int get_imageType() {
        return CommonImageModel.IMAGE_TYPE_COMMON;
    }

    public void set_imageType(int type) {
    }

    public int get_scaleMode() {
        return CommonImageModel.SCALE_MODE_FIT;
    }

    public void set_scaleMode(int mode) {
    }
}
