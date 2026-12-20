/* SPDX-License-Identifier: GPL-3.0-or-later
 *
 * The idea (a private, isolated copy of the factory setup screen, entered from HOME) is from
 * harman-f/mhi2_altscreen_carplay MibrSsmNativePage (GPL-3.0). Difference: we hand the desktop a view supplier of our
 * own, so the factory creates, caches, reloads (skin change) and destroys the copy like any of its screens.
 */
package org.mibsettings.vw;

import de.vw.mib.desktop.ViewHandlerProvider;
import de.vw.mib.desktop.internal.common.ServiceManager;
import de.vw.mib.view.internal.AbstractViewHandler;
import de.vw.mib.view.internal.ViewHandlerAppServices;
import de.vw.mib.view.internal.ViewHandlerServices;
import de.vw.mib.viewmanager.internal.ViewHandler;
import java.lang.reflect.Field;
import java.util.WeakHashMap;

/**
 * Supplies the screen behind the HOME tile. The factory's own App-Connect setup screen is never touched, shown or
 * needed: ours is a second object of the same class, with its own data and events (IsolatedServices), and MenuHook
 * puts the settings page only into objects made here.
 */
final class OwnView implements ViewHandlerProvider {
    /** Our screen's name for the desktop; no factory screen is called this. */
    static final String NAME = "MsetPage";
    static final String DONOR = "generated.de.vw.mib.smartphoneintegration.view.internal.Ssm_5458";
    static final OwnView PROVIDER = new OwnView();

    /** Screens made here. Weak: the factory decides how long they live. HMI thread only. */
    private static final WeakHashMap OURS = new WeakHashMap();
    private static AbstractViewHandler home;

    private OwnView() {
    }

    static boolean isOurs(Object handler) {
        return OURS.containsKey(handler);
    }

    /** MenuHook: the HOME grid's handler; our screen borrows fonts, images and texts from its services. */
    static void rememberHome(AbstractViewHandler handler) {
        home = handler;
    }

    /** Called by the factory's view cache, like its own suppliers; null = no screen (it stays where it was). */
    public ViewHandler getViewHandler(String name) {
        try {
            if (!NAME.equals(name) || home == null) {
                UiLog.log("OWN_VIEW_REFUSED", name);
                return null;
            }
            ViewHandlerServices services = (ViewHandlerServices) field("services").get(home);
            ViewHandlerAppServices app = (ViewHandlerAppServices) field("appServices").get(home);
            ViewHandler fresh = ServiceManager.skinClassLoader.getViewHandler(DONOR);
            if (!(fresh instanceof AbstractViewHandler)) {
                throw new IllegalStateException("the skin has no setup screen to copy");
            }
            IsolatedServices own = new IsolatedServices(services, app);
            ((AbstractViewHandler) fresh).postConstructor(own, own);
            OURS.put(fresh, NAME);
            UiLog.log("OWN_VIEW_CREATED");
            return fresh;
        } catch (Throwable error) {
            UiLog.log("OWN_VIEW_FAILED", error);
            return null;
        }
    }

    private static Field field(String name) throws Exception {
        Field f = Class.forName("de.vw.mib.view.internal.AbstractViewHandler").getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    // ---- host tests ----

    static void adoptForTest(Object handler) {
        OURS.put(handler, NAME);
    }
}
