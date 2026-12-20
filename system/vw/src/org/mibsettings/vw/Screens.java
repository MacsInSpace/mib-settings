/* SPDX-License-Identifier: GPL-3.0-or-later
 *
 * Screen switching from harman-f/mhi2_altscreen_carplay MibrSsmSourceBinding / MibrSsmNativePage (GPL-3.0): find
 * HOME's SmartViewHandler in the screen tree, then the screen area's own enterView.
 */
package org.mibsettings.vw;

import de.vw.mib.desktop.ViewHandlerProvider;
import de.vw.mib.desktop.internal.ScreenAreaDude;
import de.vw.mib.desktop.internal.common.ServiceManager;
import de.vw.mib.desktop.internal.screenarea.ScreenAreaNode;
import de.vw.mib.desktop.internal.screenarea.ViewNode;
import de.vw.mib.desktop.internal.viewhandler.SmartViewHandler;
import de.vw.mib.widgets.models.ViewModel;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.List;

/**
 * HOME tile -> our own screen (OwnView) in HOME's place; Back on the page's first level or MENU -> HOME again.
 * Works from the first tap after a start: no factory screen has to be opened before. Every step logs; any failure
 * leaves the screen where it was.
 */
final class Screens {
    private static String homePath;
    private static String homeName;
    private static ViewHandlerProvider homeProvider;
    /** Host tests: run switches on the calling thread. */
    static boolean inlineForTest;

    private Screens() {
    }

    /** HOME tile tapped: switch after the tap has finished. */
    static void openSettingsFrom(final ViewModel homeView) {
        later(new Runnable() {
            public void run() {
                try {
                    open(homeView);
                } catch (Throwable error) {
                    UiLog.log("SCREENS_OPEN_FAILED", error);
                }
            }
        });
    }

    private static void open(ViewModel homeView) throws Exception {
        long started = System.currentTimeMillis();
        Found f = new Found();
        scan(ServiceManager.screenAreaTree.getScreenAreaNode(""), homeView, f, 0);
        if (f.match == null || f.hits != 1) {
            throw new IllegalStateException(new StringBuffer("HOME not found once in the screen tree: ").append(f.hits)
                    .toString());
        }
        check(f.path, f.match);
        SmartViewHandler own = ServiceManager.smartViewHandlerProvider.getViewHandler(OwnView.PROVIDER, OwnView.NAME,
                true);
        if (own == null) {
            throw new IllegalStateException("our own screen could not be made");
        }
        homePath = f.path;
        homeName = f.match.getShortViewHandlerName();
        homeProvider = f.match.getViewHandlerProvider();
        enter(homePath, own);
        UiLog.log(new StringBuffer("SCREENS_OPENED from ").append(homeName).append(" area=").append(homePath)
                .append(" ms=").append(System.currentTimeMillis() - started).toString());
    }

    /** Back to HOME, unless another screen took our place already (a phone call, the HOME button). */
    static void backToHome() {
        later(new Runnable() {
            public void run() {
                try {
                    back();
                } catch (Throwable error) {
                    UiLog.log("SCREENS_BACK_HOME_FAILED", error);
                }
            }
        });
    }

    private static void back() throws Exception {
        SmartViewHandler now = homePath == null ? null
                : ServiceManager.desktopManager.getDominantViewHandlerOfScreenArea(homePath);
        if (now == null || !OwnView.NAME.equals(now.getShortViewHandlerName())) {
            UiLog.log("SCREENS_BACK_NOT_OURS", String.valueOf(now));
            return;
        }
        // asked for again, not kept: the factory may have dropped HOME while our page was up
        SmartViewHandler target = ServiceManager.smartViewHandlerProvider.getViewHandler(homeProvider, homeName, true);
        if (target == null) {
            throw new IllegalStateException("HOME not available");
        }
        enter(homePath, target);
        UiLog.log("SCREENS_BACK_HOME");
    }

    /** HOME is what is shown, with no switch under way. */
    private static void check(String path, SmartViewHandler expected) {
        ScreenAreaDude area = ServiceManager.desktopManager.getScreenAreaDude(path);
        if (area == null || area.getCurrentViewHandler() != expected
                || ServiceManager.desktopManager.getDominantViewHandlerOfScreenArea(path) != expected
                || ServiceManager.desktopManager.isSkinChanging()) {
            throw new IllegalStateException("another screen switch is under way");
        }
    }

    /** The screen area's own transition, package-private in the factory: reflection, as harman-f does. */
    private static void enter(String path, SmartViewHandler next) throws Exception {
        ScreenAreaDude area = ServiceManager.desktopManager.getScreenAreaDude(path);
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

    /** Depth-first over the screen tree: the handler showing view, bounded. */
    private static void scan(ScreenAreaNode area, ViewModel view, Found f, int depth) {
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
            if (smart != null && smart.getView() == view) {
                f.hits++;
                f.match = smart;
                f.path = area.getScreenAreaPath();
            }
            List children = node.getChildren();
            for (int j = 0; children != null && j < children.size(); j++) {
                Object child = children.get(j);
                if (child instanceof ScreenAreaNode) {
                    scan((ScreenAreaNode) child, view, f, depth + 1);
                }
            }
        }
    }
}
