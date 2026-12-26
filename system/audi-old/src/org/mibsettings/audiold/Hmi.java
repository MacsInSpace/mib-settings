/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.mibsettings.audiold;

import de.audi.atip.hmi.HMIService;
import de.audi.atip.hmi.event.RunnableEvent;

/** The way back to the HMI's event thread, the only one that may touch widgets. */
final class Hmi {
    static HMIService service;

    private Hmi() {
    }

    static void later(Runnable r) {
        service.getEventDispatcher().postEvent(new RunnableEvent(r));
    }
}
