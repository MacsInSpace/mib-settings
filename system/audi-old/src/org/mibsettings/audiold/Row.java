/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.mibsettings.audiold;

import de.audi.atip.hmi.event.KeyEvent;
import de.audi.tghu.hmi.view.ImageCellWidget;
import de.audi.tghu.hmi.view.LabelCellWidget;
import de.audi.tghu.hmi.view.SubmenuWidget;

/** A row of the setup list that tells the page about a press and about Back instead of firing a car event. */
final class Row extends SubmenuWidget {
    private final SettingsPage page;
    final int index;
    /** Which of the level's items it shows; -1 for a line of explanation, which the cursor skips. */
    int item = -1;
    /** The menu moves the cursor to the row that says it is selected. Ours says so until it has been drawn once. */
    private boolean wanted;
    /** The arrow at the end of a row that can be pressed. */
    private final int[] arrow;
    private final int[] arrowRtl;

    Row(SettingsPage owner, int number, int[] pictures, int[] picturesRtl) {
        page = owner;
        index = number;
        setLabelId(Texts.FIRST + number);
        arrow = pictures;
        arrowRtl = picturesRtl;
        setBitmaps(pictures);
        setBitmapsRtl(picturesRtl);
        setEvent(0);
    }

    void show(String text, int newItem) {
        item = newItem;
        setFocusable(newItem >= 0);
        arrow(newItem >= 0);
        text(text);
        setVisible(true);
    }

    /** Without pictures the car's cell draws nothing: a line of explanation must not look like something to press. */
    private void arrow(boolean on) {
        int[] now = on ? arrow : null;
        int[] nowRtl = on ? arrowRtl : null;
        setBitmaps(now);
        setBitmapsRtl(nowRtl);
        if (cells != null && cells.length > 1 && cells[1] instanceof ImageCellWidget) {
            ((ImageCellWidget) cells[1]).setBitmaps(now);
            ((ImageCellWidget) cells[1]).setBitmapsRtl(nowRtl);
        }
    }

    void text(String text) {
        Texts.set(index, text);
        // on screen the label keeps its own copy; before that it asks for the text when it is made
        if (cells != null && cells.length > 0 && cells[0] instanceof LabelCellWidget) {
            ((LabelCellWidget) cells[0]).setText(text);
            setCompositeDirty(0);
        }
    }

    void want(boolean cursor) {
        wanted = cursor;
    }

    boolean isWanted() {
        return wanted;
    }

    public int getSelected() {
        return wanted ? 0 : -1;
    }

    public void setPaintArea(int x, int y, int width, int height, int firstLine, int lines, int pageLine) {
        super.setPaintArea(x, y, width, height, firstLine, lines, pageLine);
        if (!page.isSwitching()) {
            wanted = false;
        }
    }

    public String getText() {
        return Texts.get(Texts.FIRST + index);
    }

    public void keyPressed(KeyEvent event) {
        if (event.isConsumed() || !page.pressed(this, event.getKeyCode())) {
            // not ours: Back on the closed page. Never the factory row's press, there is no car event behind it.
            return;
        }
        event.consume(false);
    }

    public void keyReleased(KeyEvent event) {
        if (!event.isConsumed() && page.released(event.getKeyCode())) {
            event.consume(false);
        }
    }
}
