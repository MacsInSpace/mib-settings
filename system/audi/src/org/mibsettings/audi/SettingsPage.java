/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.mibsettings.audi;

import de.audi.atip.hmi.view.Screen;
import de.esolutions.hmi.widgets.audi.base.AbstractWidget;
import de.esolutions.hmi.widgets.audi.evo.widgets.menu.MenuController;
import de.esolutions.hmi.widgets.audi.evo.widgets.menu.MenuItemController;
import java.io.File;
import java.util.List;
import java.util.Vector;

/**
 * "Add-on settings" in the MMI settings menu, and the pages behind it, in that same menu: all our rows are put in
 * before the screen is first shown, hidden. Opening shows them and hides the factory rows; Back does the opposite.
 * Factory rows are never taken out (they keep getting updates, the clock every minute) and nothing is added to a menu
 * that is on screen.
 *
 * A setting opens its list of choices; a press there saves (Saver, mset.sh) and goes back to the setting.
 */
final class SettingsPage {
    /** Pages.ROWS is the longest level. */
    static final int ROWS = Pages.ROWS;
    static final int MAX_CHOICES = 12;
    private static final int PRESS = 17;
    private static final int BACK = 15;
    static String appsDir = "/mnt/app/eso/hmi/lsd/mibsettings/apps";
    static String offSwitch = "/tmp/mib-settings-ui-off";

    private final MenuController menu;
    private final Vector factory = new Vector();
    private boolean[] factoryVisible;
    private final Row[] rows = new Row[ROWS];
    private final Row entry;
    private final Pages pages = new Pages(new File(appsDir));
    private final Vector cameFrom = new Vector();
    private Setting choosing;
    private String choosingKey;
    private int choosingRow;
    private Setting[] shown = new Setting[0];
    private boolean open;
    private boolean failed;
    private boolean switching;
    private boolean backDown;
    /** Goes up with every change of what the rows mean: a press queued before it is dropped. */
    private int generation;

    /** Adds our rows to the screen; null (screen untouched) when switched off or when it isn't as expected. */
    static SettingsPage attach(Screen screen) {
        try {
            if (new File(offSwitch).exists() || new File(new File(appsDir).getParentFile(), "OFF").exists()) {
                UiLog.log("PAGE_OFF the settings menu stays factory");
                return null;
            }
            MenuController menu = findMenu(screen);
            if (menu == null) {
                UiLog.log("NO_MENU the settings menu stays factory");
                return null;
            }
            if (Saver.mset == null) {
                Saver.mset = new File(new File(appsDir).getParentFile(), "mset.sh").getPath();
                UiLog.log(Saver.available() ? "SAVER" : "SAVER_MISSING values only:", Saver.mset);
            }
            // everything that can fail before the first change to the menu
            SettingsPage page = new SettingsPage(menu);
            page.addRows();
            UiLog.log(new StringBuffer("PAGE_ATTACHED factory rows=").append(page.factory.size()).toString());
            return page;
        } catch (Throwable error) {
            UiLog.log("ATTACH_FAILED", error);
            return null;
        }
    }

    private SettingsPage(MenuController target) {
        menu = target;
        List children = menu.getChildren();
        for (int i = 0; i < children.size(); i++) {
            if (children.get(i) instanceof MenuItemController) {
                factory.addElement(children.get(i));
            }
        }
        for (int i = 0; i < ROWS; i++) {
            rows[i] = new Row(this, i);
            rows[i].setVisible(false);
        }
        entry = new Row(this, ROWS);
        entry.text(Pages.TITLE);
    }

    private void addRows() {
        menu.add(entry);
        for (int i = 0; i < ROWS; i++) {
            menu.add(rows[i]);
        }
    }

    /** The menu with the settings rows: the one with the most rows on the screen. */
    private static MenuController findMenu(Object root) {
        MenuController best = null;
        int most = 4;
        Vector todo = new Vector();
        todo.addElement(root);
        for (int at = 0; at < todo.size(); at++) {
            Object widget = todo.elementAt(at);
            if (!(widget instanceof AbstractWidget)) {
                continue;
            }
            List children = ((AbstractWidget) widget).getChildren();
            int items = 0;
            for (int i = 0; children != null && i < children.size(); i++) {
                Object child = children.get(i);
                todo.addElement(child);
                if (child instanceof MenuItemController) {
                    items++;
                }
            }
            if (widget instanceof MenuController && items > most) {
                best = (MenuController) widget;
                most = items;
            }
        }
        return best;
    }

    // ---- keys (HMI thread, in the middle of the car's key handling: decide now, act after it) ----

    /** true when the key is ours. */
    boolean pressed(final Row row, int key) {
        if (failed || !(open || row == entry)) {
            return false;
        }
        final int when = generation;
        if (key == PRESS) {
            return later(new Runnable() {
                public void run() {
                    if (when == generation) {
                        press(row);
                    }
                }
            });
        }
        if (key == BACK && open) {
            backDown = later(new Runnable() {
                public void run() {
                    if (when == generation) {
                        back();
                    }
                }
            });
            return backDown;
        }
        return false;
    }

    /** true for the release of a Back we used, also when the page has closed in between. */
    boolean released(int key) {
        if (key != BACK || !backDown) {
            return false;
        }
        backDown = false;
        return true;
    }

    private boolean later(final Runnable work) {
        try {
            Hmi.later(new Runnable() {
                public void run() {
                    try {
                        work.run();
                    } catch (Throwable error) {
                        giveUp(error);
                    }
                }
            });
            return true;
        } catch (Throwable error) {
            UiLog.log("KEY_QUEUE_FAILED", error);
            return false;
        }
    }

    private void press(Row row) {
        if (row == entry) {
            open();
            return;
        }
        int i = row.index;
        if (choosing != null) {
            choose(i);
            return;
        }
        if (i >= shown.length) {
            return;
        }
        Setting setting = shown[i];
        if (setting.isLink()) {
            cameFrom.addElement(new Integer(i));
            pages.follow(setting);
            showLevel(0, pages.hint());
            return;
        }
        String reason = ((MsdSetting) setting).readOnlyReason();
        if (reason != null) {
            note(row, reason);
            return;
        }
        choosing = setting;
        choosingKey = ((MsdSetting) setting).key();
        choosingRow = i;
        showChoices();
    }

    private void open() {
        cameFrom.removeAllElements();
        choosing = null;
        pages.reload();
        Saver.listener = saved;
        factoryVisible = new boolean[factory.size()];
        for (int i = 0; i < factoryVisible.length; i++) {
            factoryVisible[i] = ((MenuItemController) factory.elementAt(i)).isVisible();
        }
        open = true;
        showLevel(0, pages.hint());
        UiLog.log(new StringBuffer("PAGE_OPEN rows=").append(shown.length).toString());
    }

    private void back() {
        if (choosing != null) {
            choosing = null;
            showLevel(choosingRow, null);
            return;
        }
        if (!pages.back()) {
            close();
            return;
        }
        int row = 0;
        if (cameFrom.size() > 0) {
            row = ((Integer) cameFrom.lastElement()).intValue();
            cameFrom.removeElementAt(cameFrom.size() - 1);
        }
        showLevel(row, null);
    }

    private void close() {
        switching = true;
        try {
            entry.setVisible(true);
            focus(entry);
            showFactoryRows();
            for (int i = 0; i < ROWS; i++) {
                rows[i].setVisible(false);
            }
            open = false;
            generation++;
        } finally {
            switching = false;
        }
        UiLog.log("PAGE_CLOSE");
    }

    private void choose(int i) {
        if (i >= choosing.count()) {
            return;
        }
        String reason = choosing.blocked(i);
        if (reason != null) {
            note(rows[i], reason);
            return;
        }
        String line;
        try {
            line = choosing.select(i);
        } catch (Exception refused) {
            line = refused.getMessage();
        }
        choosing = null;
        showLevel(choosingRow, line);
    }

    // ---- drawing ----

    private void showLevel(int focusRow, String hint) {
        shown = pages.rows();
        String[] text = new String[shown.length];
        for (int i = 0; i < text.length; i++) {
            text[i] = new StringBuffer(shown[i].label()).append(": ").append(shown[i].valueText()).toString();
        }
        if (text.length == 0) {
            text = new String[] {hint == null || hint.length() == 0 ? "Nothing to show." : hint};
        }
        show(text, focusRow, hint);
    }

    private void showChoices() {
        String[] text = new String[choosing.count()];
        int now = choosing.current();
        for (int i = 0; i < text.length; i++) {
            text[i] = i == now ? new StringBuffer(choosing.choice(i)).append(" (now)").toString() : choosing.choice(i);
        }
        show(text, now < 0 ? 0 : now, choosing.label());
    }

    /** The menu is never without a row and the cursor never on a hidden one: show, move the cursor, then hide. */
    private void show(String[] text, int focusRow, String hint) {
        int n = Math.min(text.length, ROWS);
        int at = focusRow < n ? focusRow : 0;
        switching = true;
        try {
            generation++;
            for (int i = 0; i < n; i++) {
                rows[i].setInfolineTextEnabled(i == at && hint != null && hint.length() > 0 ? hint : null);
                rows[i].text(text[i]);
                rows[i].setVisible(true);
            }
            focus(rows[at]);
            entry.setVisible(false);
            hideFactoryRows();
            for (int i = n; i < ROWS; i++) {
                rows[i].setVisible(false);
            }
        } finally {
            switching = false;
        }
    }

    private void note(Row row, String line) {
        row.setInfolineTextEnabled(line);
        menu.updateInfoline();
    }

    private void focus(Row row) {
        if (menu.isConnected()) {
            menu.focusItemImmediately(menu.getMenuItemIndex(row));
        }
    }

    private void hideFactoryRows() {
        for (int i = 0; i < factory.size(); i++) {
            ((MenuItemController) factory.elementAt(i)).setVisible(false);
        }
    }

    private void showFactoryRows() {
        for (int i = 0; factoryVisible != null && i < factory.size(); i++) {
            ((MenuItemController) factory.elementAt(i)).setVisible(factoryVisible[i]);
        }
    }

    /**
     * The car has just set one of its rows visible or not. While our page is open they are all hidden, so a row that is
     * visible now was switched on: remember that for the way back and hide it again.
     */
    void factoryRowsChanged() {
        if (!open || switching || failed) {
            return;
        }
        try {
            for (int i = 0; i < factory.size(); i++) {
                MenuItemController row = (MenuItemController) factory.elementAt(i);
                if (row.isVisible()) {
                    factoryVisible[i] = true;
                    row.setVisible(false);
                }
            }
        } catch (Throwable error) {
            giveUp(error);
        }
    }

    /** Something went wrong in our part: the factory menu comes back and our rows stay away until the next start. */
    private void giveUp(Throwable error) {
        failed = true;
        UiLog.log("PAGE_FAILED the factory menu is back:", error);
        try {
            showFactoryRows();
        } catch (Throwable again) {
            UiLog.log("RESTORE_FAILED", again);
        }
        for (int i = 0; i <= ROWS; i++) {
            try {
                (i == ROWS ? entry : rows[i]).setVisible(false);
            } catch (Throwable again) {
                UiLog.log("HIDE_FAILED", again);
            }
        }
        open = false;
    }

    // ---- saving ----

    /** A save ended (HMI thread): read the stores again and say what the file holds now. */
    private final Saver.Done saved = new Saver.Done() {
        public void saved(String key, String value, boolean ok, String message) {
            if (failed) {
                return;
            }
            try {
                pages.refresh();
                if (!open || choosing != null) {
                    if (choosing != null) {
                        replaceChoosing();
                    }
                    return;
                }
                int focus = focusedRow();
                int at = -1;
                Setting[] now = pages.rows();
                for (int i = 0; i < now.length; i++) {
                    if (now[i] instanceof MsdSetting && ((MsdSetting) now[i]).key().equals(key)) {
                        at = i;
                    }
                }
                String line;
                boolean action = at >= 0 && ((MsdSetting) now[at]).isAction();
                if (action) {
                    // an app's script ran: its last line says what happened
                    line = ok ? (message.length() == 0 ? "Done." : message)
                            : new StringBuffer("Not done: ").append(message.length() == 0 ? "the script failed" : message)
                                    .toString();
                } else if (!ok) {
                    line = new StringBuffer("Not saved: ").append(message.length() == 0 ? "setter failed" : message)
                            .toString();
                } else if (at < 0) {
                    line = "Saved.";
                } else if (value.equals(((MsdSetting) now[at]).storedValue())) {
                    line = ((MsdSetting) now[at]).savedText();
                } else {
                    line = new StringBuffer("Not saved: the file reads ").append(((MsdSetting) now[at]).storedValue())
                            .append('.').toString();
                }
                showLevel(focus, line);
                UiLog.log(new StringBuffer("SAVE_SHOWN ").append(key).append(" ok=").append(ok).append(' ').append(line)
                        .toString());
            } catch (Throwable error) {
                giveUp(error);
            }
        }
    };

    /** The choices on screen belong to a row from before the refresh: take the new one, so a save sees today's value. */
    private void replaceChoosing() {
        Setting[] now = pages.rows();
        for (int i = 0; i < now.length; i++) {
            if (now[i] instanceof MsdSetting && ((MsdSetting) now[i]).key().equals(choosingKey)) {
                choosing = now[i];
            }
        }
    }

    private int focusedRow() {
        for (int i = 0; i < ROWS; i++) {
            if (menu.hasFocusedItem() && menu.getMenuItemIndex(rows[i]).equals(menu.getFocusedIndex())) {
                return i;
            }
        }
        return 0;
    }

    // ---- host tests ----

    boolean isOpen() {
        return open;
    }

    Row row(int i) {
        return i < 0 ? entry : rows[i];
    }

    Vector factoryRows() {
        return factory;
    }
}
