/* SPDX-License-Identifier: GPL-3.0-or-later */
package de.audi.tghu.settings.hmi;

import de.audi.atip.activator.AbstractHMIActivator;
import de.audi.atip.hmi.view.AbstractScreenFactory;
import de.audi.atip.hmi.view.Screen;
import de.audi.tghu.settings.hmi.mibhigh3d.SettingsScreenFactory;
import org.mibsettings.audiold.AddonScreenFactory;
import org.mibsettings.audiold.UiLog;

/**
 * Takes the place of the settings module's activator on the older Audi menu software (A6/A7 C7.5, AU57x). The only
 * difference to the factory one is our screen factory, a subclass of the factory's. If it can't be made, the
 * factory's own is used.
 */
public class Activator extends AbstractHMIActivator {
    private SettingsScreenFactory instance = null;

    public Activator() {
        super(11, "Settings", System.getProperty("variant.skin", "MIBHigh3D"));
    }

    protected AbstractScreenFactory getScreenFactory() {
        if (instance == null) {
            try {
                instance = new AddonScreenFactory(getFramework());
            } catch (Throwable error) {
                UiLog.log("FACTORY_FAILED the settings screens stay factory:", error);
                instance = new SettingsScreenFactory(getFramework());
            }
        }
        return instance;
    }

    public Screen[] getPartialPopupStubs(int terminal) {
        return ((SettingsScreenFactory) getScreenFactory()).getPartialPopupStubs(terminal);
    }

    public Screen getPartialPopup(int id, int terminal) {
        SettingsScreenFactory factory = (SettingsScreenFactory) getScreenFactory();
        return factory.getPartialPopup(id, terminal, factory);
    }
}
