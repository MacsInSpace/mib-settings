/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.mibsettings.audiold;

import de.audi.atip.hmi.view.Screen;
import de.audi.tghu.hmi.view.AbstractLineWidget;
import de.audi.tghu.hmi.view.AbstractWidget;
import de.audi.tghu.hmi.view.MibSettingsTree;
import de.audi.tghu.hmi.view.ScreenWidget;
import de.audi.tghu.hmi.view.SubmenuWidget;
import de.audi.tghu.hmi.view.d4.MenuWidgetD4;
import de.audi.tghu.hmi.view.d4.MibSettingsMenu;
import java.io.File;
import java.util.List;
import java.util.Vector;

/**
 * "Add-on settings" in the Setup MMI list of the A6/A7 C7.5, and the pages behind it, in that same list: all our rows
 * are put in before the screen is first shown, hidden. Opening shows them and hides the factory rows; Back does the
 * opposite. Factory rows are never taken out and nothing is added to a list that is on screen.
 *
 * A setting opens its list of choices; a press there saves (Saver, mset.sh) and goes back to the setting. This list
 * has no line of explanation of its own, so a hint takes up to HINTS rows below the one it belongs to, which the
 * cursor skips.
 *
 * The same page as system/audi, on that car's older widgets.
 */
final class SettingsPage {
    /** Pages.ROWS is the longest level. */
    static final int ROWS = Pages.ROWS;
    static final int MAX_CHOICES = 12;
    static final int HINTS = 3;
    /** Our rows in the list: the longest level, its hint, and blanks to keep the hint on the same page of the list. */
    static final int LINES = ROWS + 2 * HINTS;
    private static final int HINT_WIDTH = 44;
    private static final int PRESS = 17;
    private static final int BACK = 15;
    static String appsDir = "/mnt/app/eso/hmi/lsd/mibsettings/apps";
    static String offSwitch = "/tmp/mib-settings-ui-off";

    private final MenuWidgetD4 menu;
    private final ScreenWidget screen;
    private final Vector factory = new Vector();
    private boolean[] factoryVisible;
    private final Row[] rows = new Row[LINES];
    private final Row entry;
    private final Pages pages = new Pages(new File(appsDir));
    private final Vector cameFrom = new Vector();
    private Setting choosing;
    private String choosingKey;
    private int choosingRow;
    private Setting[] shown = new Setting[0];
    private String[] texts = new String[0];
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
            MenuWidgetD4 menu = findMenu(screen);
            if (menu == null || !(screen instanceof ScreenWidget)) {
                UiLog.log("NO_MENU the settings menu stays factory");
                return null;
            }
            if (Saver.mset == null) {
                Saver.mset = new File(new File(appsDir).getParentFile(), "mset.sh").getPath();
                UiLog.log(Saver.available() ? "SAVER" : "SAVER_MISSING values only:", Saver.mset);
            }
            // everything that can fail before the first change to the menu
            SettingsPage page = new SettingsPage(menu, (ScreenWidget) screen);
            page.addRows();
            UiLog.log(new StringBuffer("PAGE_ATTACHED factory rows=").append(page.factory.size()).toString());
            return page;
        } catch (Throwable error) {
            UiLog.log("ATTACH_FAILED", error);
            return null;
        }
    }

    private SettingsPage(MenuWidgetD4 target, ScreenWidget owner) {
        menu = target;
        screen = owner;
        AbstractWidget model = null;
        List children = MibSettingsTree.children(menu);
        for (int i = 0; i < children.size(); i++) {
            Object child = children.get(i);
            if (child instanceof AbstractLineWidget) {
                factory.addElement(child);
                if (child.getClass() == new SubmenuWidget().getClass()) {
                    model = (AbstractWidget) child;
                }
            }
        }
        // the arrow at the end of a row: picture numbers differ between firmwares, so use the ones next to us
        int[] pictures = model.getBitmapIndices();
        int[] picturesRtl = MibSettingsTree.picturesRtl(model);
        for (int i = 0; i < LINES; i++) {
            rows[i] = new Row(this, i, pictures, picturesRtl);
            rows[i].setVisible(false);
        }
        entry = new Row(this, LINES, pictures, picturesRtl);
        entry.text(Pages.TITLE);
    }

    private void addRows() {
        menu.add(entry);
        for (int i = 0; i < LINES; i++) {
            menu.add(rows[i]);
        }
    }

    /** The menu with the settings rows: the one with the most rows on the screen. */
    private static MenuWidgetD4 findMenu(Object root) {
        MenuWidgetD4 best = null;
        int most = 4;
        Vector todo = new Vector();
        todo.addElement(root);
        for (int at = 0; at < todo.size(); at++) {
            Object widget = todo.elementAt(at);
            if (!(widget instanceof AbstractWidget)) {
                continue;
            }
            List children = MibSettingsTree.children((AbstractWidget) widget);
            int items = 0;
            for (int i = 0; children != null && i < children.size(); i++) {
                Object child = children.get(i);
                todo.addElement(child);
                if (child instanceof AbstractLineWidget) {
                    items++;
                }
            }
            if (widget instanceof MenuWidgetD4 && items > most) {
                best = (MenuWidgetD4) widget;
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
                        repaint();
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
        int i = row.item;
        if (i < 0) {
            return;
        }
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
            note(i, reason);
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
            factoryVisible[i] = ((AbstractLineWidget) factory.elementAt(i)).isVisible();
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
            entry.want(true);
            entry.setVisible(true);
            showFactoryRows();
            for (int i = 0; i < LINES; i++) {
                rows[i].want(false);
                rows[i].setVisible(false);
            }
            open = false;
            generation++;
        } finally {
            switching = false;
        }
        settle(entry);
        UiLog.log("PAGE_CLOSE");
    }

    private void choose(int i) {
        if (i >= choosing.count()) {
            return;
        }
        String reason = choosing.blocked(i);
        if (reason != null) {
            note(i, reason);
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
            // the list is narrow: a number of settings would push the name out
            text[i] = shown[i] instanceof Pages.Link && ((Pages.Link) shown[i]).countOnly() ? shown[i].label()
                    : new StringBuffer(shown[i].label()).append(": ").append(shown[i].valueText()).toString();
        }
        if (text.length == 0) {
            text = new String[] {hint == null || hint.length() == 0 ? "Nothing to show." : hint};
            hint = null;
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

    /**
     * Shows a level: its items, and the hint right below the focused one. The list turns whole pages, so when the hint
     * would fall on the next page, blank lines move both there. The menu is never without a row that can have the
     * cursor: ours come first, then the factory's go.
     */
    private void show(String[] items, int focusItem, String hint) {
        int n = Math.min(items.length, ROWS);
        int at = focusItem < n ? focusItem : 0;
        texts = items;
        String[] hints = wrap(hint);
        int perPage = menu.getVisibleRows();
        int blanks = 0;
        if (hints.length > 0 && hints.length < perPage && at % perPage + hints.length >= perPage) {
            blanks = perPage - at % perPage;
        }
        switching = true;
        int line = 0;
        Row target = rows[at + blanks];
        try {
            generation++;
            entry.want(false);
            for (int i = 0; i < LINES; i++) {
                rows[i].want(rows[i] == target);
            }
            for (int i = 0; i < n; i++) {
                for (int b = 0; i == at && b < blanks; b++) {
                    rows[line++].show("", -1);
                }
                rows[line++].show(items[i], i);
                for (int h = 0; i == at && h < hints.length; h++) {
                    rows[line++].show(hints[h], -1);
                }
            }
            entry.setVisible(false);
            hideFactoryRows();
            for (int i = line; i < LINES; i++) {
                rows[i].setVisible(false);
            }
        } finally {
            switching = false;
        }
        settle(target);
    }

    /** At most HINTS lines, broken at spaces; what doesn't fit ends in "...". */
    static String[] wrap(String hint) {
        Vector lines = new Vector();
        String left = hint == null ? "" : hint.trim();
        while (left.length() > 0) {
            if (left.length() <= HINT_WIDTH) {
                lines.addElement(left);
                break;
            }
            if (lines.size() == HINTS - 1) {
                lines.addElement(new StringBuffer(left.substring(0, HINT_WIDTH - 3)).append("...").toString());
                break;
            }
            int cut = left.lastIndexOf(' ', HINT_WIDTH);
            if (cut <= 0) {
                cut = HINT_WIDTH;
            }
            lines.addElement(left.substring(0, cut));
            left = left.substring(cut).trim();
        }
        String[] result = new String[lines.size()];
        lines.copyInto(result);
        return result;
    }

    private void note(int item, String line) {
        show(texts, item, line);
    }

    /**
     * One more look by the menu, with the cursor's new place: it takes it and draws. While a page of the list is still
     * turning it does so at the end of that by itself, and off screen when the screen comes up.
     */
    private void settle(Row target) {
        if (MibSettingsMenu.onScreen(menu)) {
            menu.visibilityChanged(target);
        }
    }

    /** Nothing draws after a queued event here, unlike after a key. */
    private void repaint() {
        if (MibSettingsMenu.onScreen(menu)) {
            screen.doCheckedRepaint();
        }
    }

    boolean isSwitching() {
        return switching;
    }

    private void hideFactoryRows() {
        for (int i = 0; i < factory.size(); i++) {
            ((AbstractLineWidget) factory.elementAt(i)).setVisible(false);
        }
    }

    private void showFactoryRows() {
        for (int i = 0; factoryVisible != null && i < factory.size(); i++) {
            ((AbstractLineWidget) factory.elementAt(i)).setVisible(factoryVisible[i]);
        }
    }

    /**
     * The car has just set one of its rows visible or not. While our page is open they are all hidden, so a row that is
     * visible now was switched on: remember that for the way back and hide it again.
     */
    void factoryRowsChanged(Row under) {
        if (!open || switching || failed) {
            return;
        }
        boolean changed = false;
        switching = true;
        try {
            for (int i = 0; i < factory.size(); i++) {
                AbstractLineWidget row = (AbstractLineWidget) factory.elementAt(i);
                if (row.isVisible()) {
                    factoryVisible[i] = true;
                    if (under != null) {
                        under.want(true);
                    }
                    row.setVisible(false);
                    changed = true;
                }
            }
        } catch (Throwable error) {
            giveUp(error);
        } finally {
            switching = false;
        }
        if (changed && !failed && under != null) {
            settle(under);
        }
    }

    /** Our row under the cursor while the page is open, else null. */
    Row underCursor() {
        Object row = open && MibSettingsMenu.onScreen(menu) ? MibSettingsMenu.focused(menu) : null;
        return row instanceof Row ? (Row) row : null;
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
        for (int i = 0; i <= LINES; i++) {
            try {
                Row row = i == LINES ? entry : rows[i];
                row.want(false);
                row.setVisible(false);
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
                repaint();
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
        Row row = underCursor();
        return row == null || row.item < 0 ? 0 : row.item;
    }

    // ---- host tests ----

    MenuWidgetD4 menu() {
        return menu;
    }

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
