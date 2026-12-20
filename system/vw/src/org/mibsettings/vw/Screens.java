/* SPDX-License-Identifier: GPL-3.0-or-later
 *
 * Screen switching from harman-f/mhi2_altscreen_carplay MibrSsmSourceBinding / MibrSsmNativePage (GPL-3.0): find
 * HOME's SmartViewHandler in the screen tree, then the screen area's own enterView. Difference: harman-f enters a
 * fresh private copy of the App-Connect settings screen; we enter the stock one, where our page is already attached,
 * and open the page on top.
 */
package org.mibsettings.vw;

import de.vw.mib.desktop.ViewHandlerProvider;
import de.vw.mib.desktop.internal.ScreenAreaDude;
import de.vw.mib.desktop.internal.common.ServiceManager;
import de.vw.mib.desktop.internal.screenarea.ScreenAreaNode;
import de.vw.mib.desktop.internal.screenarea.ViewNode;
import de.vw.mib.desktop.internal.viewhandler.SmartViewHandler;
import de.vw.mib.viewmanager.internal.ViewHandler;
import de.vw.mib.widgets.models.ViewModel;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.List;

/**
 * HOME tile -> App-Connect settings screen with our page open; Back on the page's first level -> HOME again.
 *
 * The App-Connect settings handler is remembered the first time that screen is shown (remember()); before that, a
 * tap says so in the log and does nothing. Every step logs; any failure leaves the screen where it was.
 */
final class Screens {
    private static ViewHandlerProvider smiProvider;
    private static String smiName;
    private static SmartViewHandler home;
    private static String homePath;
    private static boolean openRequested;
    private static boolean fromHome;
    /** Host tests: run switches on the calling thread. */
    static boolean inlineForTest;

    private Screens() {
    }

    /** The App-Connect settings screen is active (MenuHook.refresh): remember how to find it again. */
    static void remember(ViewHandler handler) {
        try {
            if (ServiceManager.screenAreaTree == null) {
                return;
            }
            Found f = new Found();
            scan(ServiceManager.screenAreaTree.getScreenAreaNode(""), null, handler, f, 0);
            if (f.match == null) {
                UiLog.log("SCREENS_SMI_NOT_IN_TREE");
                return;
            }
            boolean first = smiName == null;
            smiProvider = f.match.getViewHandlerProvider();
            smiName = f.match.getShortViewHandlerName();
            if (first) {
                UiLog.log(new StringBuffer("SCREENS_SMI ").append(smiName).append(" area=").append(f.path).toString());
            }
        } catch (Throwable error) {
            UiLog.log("SCREENS_REMEMBER_FAILED", error);
        }
    }

    /** HOME tile tapped: after the tap finished, switch to the App-Connect settings screen and open the page. */
    static void openSettingsFrom(final ViewModel homeView) {
        later(new Runnable() {
            public void run() {
                try {
                    open(homeView);
                } catch (Throwable error) {
                    openRequested = false;
                    UiLog.log("SCREENS_OPEN_FAILED", error);
                    MenuHook.hidePages(true);
                }
            }
        });
    }

    private static void open(ViewModel homeView) throws Exception {
        if (smiName == null) {
            UiLog.log("SCREENS_SMI_UNKNOWN open App-Connect > Settings once after a start, then the tile works");
            return;
        }
        Found f = new Found();
        scan(ServiceManager.screenAreaTree.getScreenAreaNode(""), homeView, null, f, 0);
        if (f.match == null || f.hits != 1) {
            throw new IllegalStateException(new StringBuffer("HOME not found once in the screen tree: ").append(f.hits)
                    .toString());
        }
        SmartViewHandler smi = ServiceManager.smartViewHandlerProvider.getViewHandler(smiProvider, smiName, true);
        if (smi == null) {
            throw new IllegalStateException("App-Connect settings handler not available");
        }
        smi.setup();
        home = f.match;
        homePath = f.path;
        openRequested = true;
        // the desktop starts the transition before it activates the screen: our page has to be up before that, or the
        // App-Connect list shows for a moment (first car test, Dec 2026). A screen built by the switch itself gets
        // the page in MenuHook.attach.
        MenuHook.openEarly(smi.getViewHandler());
        enter(homePath, home, smi);
        UiLog.log("SCREENS_ENTERED_SMI");
    }

    /** A tile tap is on its way to the App-Connect settings screen. */
    static boolean openPending() {
        return openRequested;
    }

    /** MenuHook.refresh on the App-Connect settings screen: true once after a tile tap (the page opens itself). */
    static boolean takeOpenRequest() {
        if (!openRequested) {
            return false;
        }
        openRequested = false;
        fromHome = true;
        return true;
    }

    /** Back on the page's first level: true when it went back to HOME (the page was opened from the tile). */
    static boolean backToHome() {
        if (!fromHome) {
            return false;
        }
        fromHome = false;
        final SmartViewHandler target = home;
        final String path = homePath;
        later(new Runnable() {
            public void run() {
                try {
                    ScreenAreaDude area = ServiceManager.desktopManager.getScreenAreaDude(path);
                    SmartViewHandler now = area == null ? null : area.getCurrentViewHandler();
                    target.setup();
                    enter(path, now, target);
                    UiLog.log("SCREENS_BACK_HOME");
                } catch (Throwable error) {
                    UiLog.log("SCREENS_BACK_HOME_FAILED", error);
                    MenuHook.hidePages(false);
                    return;
                }
                // the old screen is still drawn while the transition runs
                afterTransition(new Runnable() {
                    public void run() {
                        MenuHook.hidePages(false);
                    }
                });
            }
        });
        return true;
    }

    /** The screen area's own transition, package-private in the factory: reflection, as harman-f does. */
    private static void enter(String path, SmartViewHandler expected, SmartViewHandler next) throws Exception {
        ScreenAreaDude area = ServiceManager.desktopManager.getScreenAreaDude(path);
        if (area == null || area.getCurrentViewHandler() != expected) {
            throw new IllegalStateException("screen area changed before the switch");
        }
        // no class literals on the unit's class format (46)
        Method m = Class.forName("de.vw.mib.desktop.internal.ScreenAreaDude").getDeclaredMethod("enterView",
                new Class[] {Class.forName("de.vw.mib.desktop.internal.viewhandler.SmartViewHandler")});
        m.setAccessible(true);
        try {
            m.invoke(area, new Object[] {next});
        } catch (InvocationTargetException failure) {
            Throwable cause = failure.getTargetException();
            throw new IllegalStateException(new StringBuffer("enterView: ").append(cause).toString());
        }
    }

    private static final long TRANSITION_MS = 1500L;

    private static void afterTransition(final Runnable r) {
        if (inlineForTest) {
            r.run();
            return;
        }
        Thread timer = new Thread(new Runnable() {
            public void run() {
                try {
                    Thread.sleep(TRANSITION_MS);
                } catch (InterruptedException ignored) {
                    // now, then
                }
                later(r);
            }
        }, "MibSettingsBack");
        timer.setDaemon(true);
        timer.start();
    }

    static void later(Runnable r) {
        if (!inlineForTest && de.vw.mib.widgets.internal.ServiceManager.eventDispatcher != null) {
            de.vw.mib.widgets.internal.ServiceManager.eventDispatcher.invoke(r);
        } else {
            r.run();
        }
    }

    private static final class Found {
        SmartViewHandler match;
        String path;
        int hits;
        int nodes;
    }

    /** Depth-first over the screen tree: a handler showing view (or wrapping handler), bounded. */
    private static void scan(ScreenAreaNode area, ViewModel view, ViewHandler handler, Found f, int depth) {
        if (area == null || depth > 16 || ++f.nodes > 256) {
            return;
        }
        List views = area.getChildren();
        for (int i = 0; views != null && i < views.size(); i++) {
            Object entry = views.get(i);
            if (!(entry instanceof ViewNode)) {
                continue;
            }
            ViewNode node = (ViewNode) entry;
            SmartViewHandler smart = node.getViewHandler();
            if (smart != null && (view != null && smart.getView() == view
                    || handler != null && smart.getViewHandler() == handler)) {
                f.hits++;
                f.match = smart;
                f.path = area.getScreenAreaPath();
            }
            List children = node.getChildren();
            for (int j = 0; children != null && j < children.size(); j++) {
                Object child = children.get(j);
                if (child instanceof ScreenAreaNode) {
                    scan((ScreenAreaNode) child, view, handler, f, depth + 1);
                }
            }
        }
    }
}
