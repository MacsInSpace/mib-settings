/* SPDX-License-Identifier: GPL-3.0-or-later */
package de.audi.tghu.settings.hmi;

import de.audi.atip.activator.AbstractHMIActivator;
import de.audi.atip.hmi.HMIConditionBank;
import de.audi.atip.hmi.view.AbstractScreenFactory;
import de.audi.atip.model.SettingsModelBank;
import de.audi.tghu.settings.hmi.@PKG@.SettingsConditionBank;
import de.audi.tghu.settings.hmi.@PKG@.SettingsScreenFactory;
import org.mibsettings.audi.AddonScreenFactory;
import org.mibsettings.audi.UiLog;

/**
 * Takes the place of the MMI settings module's activator (the idea is kamgurgul's, mib2q-carplay, GPL-3.0, who does it
 * for the connection manager: a different module, so both can be installed). The only difference to the factory one is
 * our screen factory, a subclass of the factory's. If it can't be made, the factory's own is used.
 */
public class Activator extends AbstractHMIActivator {
    private SettingsScreenFactory instance = null;
    private SettingsConditionBank conditionBank;

    public Activator() {
        super(11, "Settings", System.getProperty("variant.skin", "@SKIN@"), new SettingsModelBank());
    }

    protected synchronized AbstractScreenFactory getScreenFactory() {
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

    public HMIConditionBank getConditionBank() {
        if (conditionBank == null) {
            conditionBank = new SettingsConditionBank((SettingsScreenFactory) getScreenFactory());
        }
        return conditionBank;
    }
}
