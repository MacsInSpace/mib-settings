/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.mibsettings.audi;

import de.audi.atip.base.IFrameworkAccess;
import de.audi.atip.hmi.view.HMIView;
import de.audi.atip.hmi.view.Screen;
import de.audi.tghu.settings.hmi.@PKG@.SettingsScreenFactory;

/**
 * The factory's settings screens, with our rows added to one of them (MMI settings) before it is first shown. Every
 * other screen, text and condition goes straight to the factory class.
 */
public class AddonScreenFactory extends SettingsScreenFactory {
    static final int MMI_SETTINGS = 1100040;
    private SettingsPage page;

    public AddonScreenFactory(IFrameworkAccess framework) {
        super(framework);
        Hmi.service = framework.getHMIService();
    }

    protected Screen createScreen(int id, int terminal) {
        Screen screen = super.createScreen(id, terminal);
        if (id == MMI_SETTINGS && terminal == 0) {
            SettingsPage added = SettingsPage.attach(screen);
            if (added != null) {
                page = added;
            }
        }
        return screen;
    }

    public void executeCondition(int condition, int screenId, HMIView[] views, int terminal) {
        super.executeCondition(condition, screenId, views, terminal);
        if (screenId == MMI_SETTINGS && page != null && terminal == 0) {
            page.factoryRowsChanged();
        }
    }

    public String getText(int id) {
        return Texts.ours(id) ? Texts.get(id) : super.getText(id);
    }

    public String getAltText(int id) {
        return Texts.ours(id) ? Texts.get(id) : super.getAltText(id);
    }

    // @TEXTSTATUS@ begin: left out by build.sh where the firmware's AbstractScreenFactory has no
    // text status (older A4 B9 trains: nothing there asks for it)
    public int getTextStatus(int id) {
        return Texts.ours(id) ? 0 : super.getTextStatus(id);
    }

    public int getAltTextStatus(int id) {
        return Texts.ours(id) ? 0 : super.getAltTextStatus(id);
    }
    // @TEXTSTATUS@ end
}
