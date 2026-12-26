/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.mibsettings.audiold;

import de.audi.atip.base.IFrameworkAccess;
import de.audi.atip.hmi.view.HMIView;
import de.audi.atip.hmi.view.Screen;
import de.audi.tghu.settings.hmi.mibhigh3d.SettingsScreenFactory;

/**
 * The factory's settings screens, with our rows added to one of them (Setup MMI) before it is first shown. Every
 * other screen, text and condition goes straight to the factory class.
 */
public class AddonScreenFactory extends SettingsScreenFactory {
    static final int SETUP_MAIN = 110024;
    private SettingsPage page;

    public AddonScreenFactory(IFrameworkAccess framework) {
        super(framework);
        Hmi.service = framework.getHMIService();
    }

    protected Screen createScreen(int id, int terminal) {
        Screen screen = super.createScreen(id, terminal);
        if (id == SETUP_MAIN && terminal == 0) {
            SettingsPage added = SettingsPage.attach(screen);
            if (added != null) {
                page = added;
            }
        }
        return screen;
    }

    /** The car shows, hides or greys its rows. While our page is open its own rows stay away. */
    public void executeCondition(int condition, int screenId, HMIView[] views, int terminal) {
        boolean setup = screenId == SETUP_MAIN && page != null && terminal == 0;
        Row under = setup ? page.underCursor() : null;
        super.executeCondition(condition, screenId, views, terminal);
        if (setup) {
            page.factoryRowsChanged(under);
        }
    }

    public String getText(int id) {
        return Texts.ours(id) ? Texts.get(id) : super.getText(id);
    }
}
