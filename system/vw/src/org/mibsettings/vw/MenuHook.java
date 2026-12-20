/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.mibsettings.vw;

import de.vw.mib.view.internal.AbstractViewHandler;
import de.vw.mib.widgets.models.ViewModel;
import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.Enumeration;
import java.util.Hashtable;

/**
 * Entry points called from the factory AbstractViewHandler (ui/patcher/PatchMenuHook.java). Every view of the HMI
 * passes through them, so the work for a view that is not ours is one name compare (attach) or one empty-table test.
 * Each call site in the factory class is also wrapped in catch (Throwable) by the patcher: nothing from here, not even
 * a missing class, reaches the HMI.
 *
 *   init(boolean) start-> attach   (widget tree built, before the factory View.init; also after deinit -> init
 *                                    without a new setup, which the factory does on some screen-area paths)
 *   activate()    end  -> refresh
 *   deinit()      end  -> detach
 *   destroy()     end  -> detach
 *   fatalError()  start-> failure
 *
 * Switches: <HMI dir>/lsd/mibsettings/OFF (the owner's, green menu Page off / Page on) keeps the view factory.
 * /tmp/mib-settings-ui-off (RAM) keeps every view factory until the next start. A lifecycle error in our view
 * sets it; the page stays in the tree until the factory's own deinit/destroy, whose end hook detaches it, so the
 * factory teardown (clone destruction through our clone factory, listener deregistration) runs over a consistent tree.
 * The uninstaller removes the package (lsd.sh line and jar).
 *
 * mib-settings: the apps folder is <HMI dir>/lsd/mibsettings/apps, found from the HMI's own start option
 * de.vw.mib.resources.directory (<HMI dir>/lsd/Resources/). If that folder is missing the view stays factory.
 */
public final class MenuHook {
    static final String VIEW_NAME = "SMI_SETUP_MAIN";
    static String offSwitch = "/tmp/mib-settings-ui-off";
    static String appsDir = null;
    private static final Hashtable PAGES = new Hashtable();
    private static final Hashtable TILES = new Hashtable();
    private static boolean disabled;

    private MenuHook() {
    }

    /**
     * The owner's switch, set from the green menu (MibSettings > Page off / Page on): a file named OFF beside the
     * registered apps (<HMI dir>/lsd/mibsettings/OFF). Read when the screen is built. Null when the page is on.
     */
    static String pageOffFile() {
        File apps = apps();
        File dir = apps == null ? null : apps.getParentFile();
        if (dir == null) {
            return null;
        }
        File off = new File(dir, "OFF");
        return off.exists() ? off.getPath() : null;
    }

    /** <HMI dir>/lsd/mibsettings/apps, or null when the HMI start option is missing. */
    static File apps() {
        if (appsDir != null) {
            return new File(appsDir);
        }
        String resources = System.getProperty("de.vw.mib.resources.directory");
        if (resources == null || resources.length() == 0) {
            return null;
        }
        File lsd = new File(resources).getParentFile();
        return lsd == null ? null : new File(new File(lsd, "mibsettings"), "apps");
    }

    public static void attach(AbstractViewHandler handler) {
        try {
            if (disabled) {
                return;
            }
            ViewModel view = handler.getView();
            if (view == null || PAGES.containsKey(handler) || TILES.containsKey(handler)) {
                return;
            }
            boolean home = HomeTile.isHome(view);
            if (!home && !VIEW_NAME.equals(view.get_name())) {
                return;
            }
            if (new File(offSwitch).exists()) {
                UiLog.log("OFF_SWITCH present, view stays factory");
                return;
            }
            String pageOff = pageOffFile();
            if (pageOff != null) {
                UiLog.log("PAGE_OFF set in the green menu, view stays factory:", pageOff);
                return;
            }
            File apps = apps();
            if (apps == null || !apps.isDirectory()) {
                UiLog.log("NO_APPS_DIR view stays factory:", String.valueOf(apps));
                return;
            }
            long started = System.currentTimeMillis();
            if (home) {
                HomeTile tile = new HomeTile(view, new File(apps.getParentFile(), "tile.png").getPath());
                tile.attach();
                TILES.put(handler, tile);
                UiLog.log("HOME_TILE_MS", String.valueOf(System.currentTimeMillis() - started));
                return;
            }
            if (Saver.mset == null) {
                // the setter the installer put beside the registrations; without it the page shows values only
                Saver.mset = new File(apps.getParentFile(), "mset.sh").getPath();
                UiLog.log(Saver.available() ? "SAVER" : "SAVER_MISSING values only:", Saver.mset);
            }
            SettingsPage page = new SettingsPage(view, new Pages(apps));
            page.attach();
            PAGES.put(handler, page);
            if (Screens.openPending()) {
                page.showEarly();
            }
            UiLog.log("ATTACH_MS", String.valueOf(System.currentTimeMillis() - started));
        } catch (Throwable error) {
            UiLog.log("ATTACH_FAILED view stays factory:", error);
        }
    }

    /** Screens, before it switches to a settings screen that is already built: our page covers it from the start. */
    static void openEarly(Object handler) {
        SettingsPage page = handler == null ? null : (SettingsPage) PAGES.get(handler);
        if (page != null) {
            page.showEarly();
        }
    }

    /** After a switch: pages still up from a Back to HOME go (all = also one put up for a switch that failed). */
    static void hidePages(boolean all) {
        Enumeration pages = PAGES.elements();
        while (pages.hasMoreElements()) {
            SettingsPage page = (SettingsPage) pages.nextElement();
            if (all) {
                page.hide();
            } else {
                page.hideIfLeaving();
            }
        }
    }

    public static void refresh(AbstractViewHandler handler) {
        if (PAGES.isEmpty()) {
            return;
        }
        try {
            SettingsPage page = (SettingsPage) PAGES.get(handler);
            if (page != null) {
                page.activated();
                Screens.remember(handler);
                if (Screens.takeOpenRequest()) {
                    page.openFromTile();
                }
            }
        } catch (Throwable error) {
            UiLog.log("REFRESH_FAILED", error);
        }
    }

    public static void detach(AbstractViewHandler handler) {
        if (!TILES.isEmpty()) {
            try {
                HomeTile tile = (HomeTile) TILES.remove(handler);
                if (tile != null) {
                    tile.detach();
                }
            } catch (Throwable error) {
                UiLog.log("HOME_TILE_DETACH_FAILED", error);
            }
        }
        if (PAGES.isEmpty()) {
            return;
        }
        try {
            SettingsPage page = (SettingsPage) PAGES.remove(handler);
            if (page != null) {
                page.detach();
            }
        } catch (Throwable error) {
            UiLog.log("DETACH_FAILED", error);
        }
    }

    /**
     * A lifecycle error in a view that has our page: no page again until the next start, and the stack in the log.
     * The page is NOT detached here: the factory fatalError only logs and the lifecycle goes on, and View.deInit must
     * still find our page, popup and entry clones (with our clone factory) in the tree. The end-of-deinit and
     * end-of-destroy hooks detach it as usual.
     */
    public static void failure(AbstractViewHandler handler, RuntimeException error) {
        try {
            if (!PAGES.containsKey(handler) && !TILES.containsKey(handler)) {
                return;
            }
            turnOff();
            StringWriter text = new StringWriter();
            error.printStackTrace(new PrintWriter(text));
            UiLog.log("VIEW_LIFECYCLE_FAILURE page off until restart:", text.toString());
        } catch (Throwable ignored) {
            // diagnostics only
        }
    }

    /** No page in any view attached from now on, and none until the next unit start (the RAM off switch). */
    static void turnOff() {
        disabled = true;
        try {
            FileOutputStream marker = new FileOutputStream(offSwitch);
            marker.close();
        } catch (Throwable ignored) {
            // the flag above still holds for this HMI run
        }
    }

    // ---- host tests ----

    static int attachedCount() {
        return PAGES.size();
    }

    static SettingsPage pageOf(AbstractViewHandler handler) {
        return (SettingsPage) PAGES.get(handler);
    }

    static HomeTile tileOf(AbstractViewHandler handler) {
        return (HomeTile) TILES.get(handler);
    }

    static void resetForTest() {
        PAGES.clear();
        TILES.clear();
        disabled = false;
    }
}
