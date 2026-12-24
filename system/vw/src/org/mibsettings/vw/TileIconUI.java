/* SPDX-License-Identifier: GPL-3.0-or-later
 *
 * Loading and drawing as in harman-f/mhi2_altscreen_carplay MibrFourStateIconUI (MIT), cut down to one picture.
 */
package org.mibsettings.vw;

import de.vw.mib.graphics.Color4b;
import de.vw.mib.graphics.Graphics3D;
import de.vw.mib.graphics.Rectangle;
import de.vw.mib.graphics.drawable.image.ImageDrawable;
import de.vw.mib.graphics.image.BufferImage;
import de.vw.mib.graphics.image.ExifInfo;
import de.vw.mib.graphics.image.ImageInfo;
import de.vw.mib.graphics.image.ImageLoadingListener;
import de.vw.mib.widgets.internal.ServiceManager;
import de.vw.mib.widgets.models.ViewModel;
import de.vw.mib.widgets.models.WidgetModel;
import de.vw.mib.widgets.ui.CommonImageUI;
import org.dsi.ifc.global.ResourceLocator;

/**
 * Paints a PNG given by its full path. The stock image UIs can't: StaticImageUI paints a skin Image and never reads
 * get_imageFile (the blank tile of the first car test), CommonImageUI only looks in the common skin.
 *
 * The file is decoded by the factory image manager in the background; the widget is repainted when it is there.
 * A failed load is tried again a few times (the menu software may still be starting), then left blank. Nothing here
 * throws into the HMI's paint.
 */
final class TileIconUI extends CommonImageUI implements ImageLoadingListener {
    private static final int MAX_TRIES = 5;
    private static final long RETRY_MS = 2000L;
    /** harman-f: a texture drawn right after decoding can show up white; draw it a little later. */
    static long settleMs = 400L;

    private final String path;
    private BufferImage image;
    private long decodedAt;
    private boolean loading;
    private boolean waiting;
    private boolean closed;
    private boolean drawn;
    private int tries;
    /** Paint thread only. */
    private ImageDrawable drawable;

    TileIconUI(String file) {
        path = file;
    }

    // @Override: a factory signature change must fail the build, not leave a method nobody calls (VWG11)
    @Override
    public void paintImage(Graphics3D graphics, ViewModel view, WidgetModel widget, Rectangle source,
            Rectangle destination, Color4b tint, float alpha) {
        try {
            BufferImage ready = ready();
            if (ready == null) {
                return;
            }
            if (drawable == null) {
                drawable = fitted(graphics, widget, ready);
            }
            if (drawable != null) {
                drawable.setAlpha(alpha);
                drawable.draw();
                if (!drawn) {
                    drawn = true;
                    UiLog.log("HOME_TILE_ICON_DRAWN");
                }
            }
        } catch (Throwable error) {
            synchronized (this) {
                closed = true;
            }
            UiLog.log("HOME_TILE_ICON_PAINT_FAILED no icon until the next start:", error);
        }
    }

    /** The decoded picture once it may be drawn; starts the load on the first call. */
    private BufferImage ready() {
        synchronized (this) {
            if (closed) {
                return null;
            }
            if (image != null) {
                long left = settleMs - (System.currentTimeMillis() - decodedAt);
                if (left <= 0 || left > settleMs) {
                    return image;
                }
                repaintIn(left);
                return null;
            }
            if (loading || waiting || tries >= MAX_TRIES) {
                return null;
            }
            loading = true;
            tries++;
        }
        try {
            ServiceManager.imageManager.getImageFromResource(new ResourceLocator(path), this, false);
        } catch (Throwable error) {
            failed(error);
        }
        return null;
    }

    private static ImageDrawable fitted(Graphics3D graphics, WidgetModel widget, BufferImage picture) {
        int pw = picture.getWidth();
        int ph = picture.getHeight();
        int w = widget.get_width();
        int h = widget.get_height();
        if (pw <= 0 || ph <= 0 || w <= 0 || h <= 0) {
            return null;
        }
        // never enlarged, and tile.png is drawn at its own size: the unit's scaling is what made the first icon rough
        float fit = Math.min(1f, Math.min((float) w / pw, (float) h / ph));
        int dw = (int) (fit * pw);
        int dh = (int) (fit * ph);
        ImageDrawable d = graphics.getDrawableManager().createImageDrawable();
        d.setImage(picture);
        d.setSourceWidth(pw);
        d.setSourceHeight(ph);
        d.setDestinationX((w - dw) / 2);
        d.setDestinationY((h - dh) / 2);
        d.setDestinationWidth(dw);
        d.setDestinationHeight(dh);
        return d;
    }

    public void imageAvailable(ResourceLocator source, BufferImage value) {
        if (value == null) {
            failed("no picture");
            return;
        }
        boolean keep;
        synchronized (this) {
            loading = false;
            keep = !closed && image == null;
            if (keep) {
                image = value;
                decodedAt = System.currentTimeMillis();
            }
        }
        if (!keep) {
            value.dispose();
            return;
        }
        UiLog.log(new StringBuffer("HOME_TILE_ICON_LOADED ").append(value.getWidth()).append('x')
                .append(value.getHeight()).toString());
        repaintIn(settleMs);
    }

    public void imageError(ResourceLocator source, Exception error) {
        failed(error);
    }

    private void failed(Object why) {
        boolean again;
        int n;
        synchronized (this) {
            loading = false;
            n = tries;
            again = !closed && n < MAX_TRIES;
        }
        UiLog.log(new StringBuffer("HOME_TILE_ICON_LOAD_FAILED try ").append(n).append(": ").append(path).append(": ")
                .append(String.valueOf(why)).toString());
        if (again) {
            repaintIn(RETRY_MS);
        }
    }

    /** Nothing repaints an idle tile by itself. One timer at a time; the repaint runs on the HMI thread. */
    private void repaintIn(final long ms) {
        synchronized (this) {
            if (waiting || closed) {
                return;
            }
            waiting = true;
        }
        try {
            Thread timer = new Thread(new Runnable() {
                public void run() {
                    try {
                        Thread.sleep(ms);
                    } catch (InterruptedException ignored) {
                        // repaint now
                    }
                    synchronized (TileIconUI.this) {
                        waiting = false;
                    }
                    Screens.later(new Runnable() {
                        public void run() {
                            repaintNow();
                        }
                    });
                }
            }, "MibSettingsIcon");
            timer.setDaemon(true);
            timer.start();
        } catch (Throwable error) {
            synchronized (this) {
                waiting = false;
            }
            UiLog.log("HOME_TILE_ICON_TIMER_FAILED", error);
        }
    }

    private void repaintNow() {
        try {
            WidgetModel widget = getWidget();
            if (widget != null) {
                widget.repaint();
            }
        } catch (Throwable error) {
            UiLog.log("HOME_TILE_ICON_REPAINT_FAILED", error);
        }
    }

    @Override
    public void init() {
        synchronized (this) {
            closed = false;
            tries = 0;
        }
        super.init();
    }

    @Override
    public void deInit() {
        BufferImage old;
        boolean cancel;
        synchronized (this) {
            closed = true;
            cancel = loading;
            loading = false;
            old = image;
            image = null;
        }
        try {
            if (cancel) {
                ServiceManager.imageManager.cancelGetImageFromResource(new ResourceLocator(path), this);
            }
            if (drawable != null) {
                drawable.dispose();
            }
            if (old != null) {
                old.dispose();
            }
        } catch (Throwable error) {
            UiLog.log("HOME_TILE_ICON_RELEASE_FAILED", error);
        }
        drawable = null;
        super.deInit();
    }

    public void imageInfoAvailable(ResourceLocator source, ImageInfo info) {
    }

    public void imageInfoError(ResourceLocator source, Exception error) {
    }

    public void exifInfoAvailable(ResourceLocator source, int kind, int[] attributes, ExifInfo info) {
    }

    public void exifInfoError(ResourceLocator source, int kind, int[] attributes, Exception error) {
    }

    public void imageLoadingProgress(ResourceLocator source, int percentage) {
    }

    public void thumbnailImageAvailable(ResourceLocator source, BufferImage value) {
        if (value != null) {
            value.dispose();
        }
    }

    public void thumbnailImageError(ResourceLocator source, Exception error) {
    }
}
