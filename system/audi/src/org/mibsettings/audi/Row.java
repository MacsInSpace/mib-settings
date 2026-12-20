/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.mibsettings.audi;

import de.audi.atip.hmi.event.KeyEvent;
import de.esolutions.hmi.widgets.audi.base.AbstractWidget;
import de.esolutions.hmi.widgets.audi.evo.high.widgets.CompositeRendererHigh;
import de.esolutions.hmi.widgets.audi.evo.widgets.LabelController;
import de.esolutions.hmi.widgets.audi.evo.widgets.menu.MenuItemController;

/** A row of the MMI settings menu that tells the page about a press and about Back instead of firing a car event. */
final class Row extends MenuItemController {
    private final SettingsPage page;
    final int index;

    Row(SettingsPage owner, int number) {
        page = owner;
        index = number;
        // the same set-up as the factory's own rows in this menu
        setRenderer(new CompositeRendererHigh(this));
        setBitmaps(new int[] {39, 39, 39, 39});
        setLabelId(Texts.FIRST + number);
        setGlassplateInsetsBottom(6);
        setGlassplateInsetsTop(7);
        setType(4);
    }

    void text(String text) {
        Texts.set(index, text);
        // the label exists once the row was on screen; before that it reads the text when it is made
        for (int i = 0; i < getChildrenSize(); i++) {
            AbstractWidget child = getChild(i);
            if (child instanceof LabelController) {
                ((LabelController) child).updateContent();
            }
        }
    }

    public void keyPressed(KeyEvent event) {
        if (!page.pressed(this, event.getKeyCode())) {
            super.keyPressed(event);
            return;
        }
        // used up here: the car must not also act on it (Back would leave the settings)
        event.consume(false);
    }

    public void keyReleased(KeyEvent event) {
        if (page.released(event.getKeyCode())) {
            event.consume(false);
            return;
        }
        super.keyReleased(event);
    }
}
