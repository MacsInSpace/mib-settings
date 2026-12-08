/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.mibsettings.vw;

import java.io.File;

/**
 * What the page shows: the list of registered apps, or one app's settings, in one scrolling list of up to ROWS rows.
 * Only when there are more, the last row is "More" and moves to the next part (and back to the first after the last).
 */
final class Pages {
    static final int ROWS = 24;  // one scrolling list; only an app with more gets "More" as row 24
    static final String TITLE = "Add-on settings";

    private final File appsDir;
    private Msd.App[] apps = new Msd.App[0];
    private int app = -1;
    private int part;
    private Setting[] rows = new Setting[0];

    Pages(File dir) {
        appsDir = dir;
    }

    /** Page opened: read every registration and store again, start at the app list. */
    void reload() {
        apps = Msd.loadAll(appsDir);
        app = -1;
        part = 0;
        build();
    }

    Setting[] rows() {
        return rows;
    }

    String title() {
        return app < 0 ? TITLE : apps[app].title;
    }

    String hint() {
        if (app < 0) {
            return apps.length == 0 ? "No add-ons have registered settings." : "";
        }
        if (!apps[app].installed) {
            return "Not installed: its settings file is missing.";
        }
        return MsdSetting.READ_ONLY;
    }

    /** Back: from an app to the list (true), from the list out of the page (false). */
    boolean back() {
        if (app < 0) {
            return false;
        }
        app = -1;
        part = 0;
        build();
        return true;
    }

    void follow(Setting row) {
        if (row instanceof Link) {
            Link link = (Link) row;
            if (link.target < 0) {
                part = part + 1 >= parts(count()) ? 0 : part + 1;
            } else {
                app = link.target;
                part = 0;
            }
            build();
        }
    }

    private int count() {
        return app < 0 ? apps.length : apps[app].items.size();
    }

    private static int parts(int n) {
        return n <= ROWS ? 1 : (n + ROWS - 2) / (ROWS - 1);
    }

    private void build() {
        int n = count();
        int per = n <= ROWS ? ROWS : ROWS - 1;
        int first = part * per;
        int shown = Math.min(per, n - first);
        boolean more = n > ROWS;
        rows = new Setting[shown + (more ? 1 : 0)];
        for (int i = 0; i < shown; i++) {
            int k = first + i;
            if (app < 0) {
                Msd.App a = apps[k];
                rows[i] = new Link(a.title, a.installed
                        ? new StringBuffer().append(a.items.size()).append(" settings").toString() : "not installed", k);
            } else {
                rows[i] = new MsdSetting(apps[app], (Msd.Item) apps[app].items.elementAt(k));
            }
        }
        if (more) {
            rows[shown] = new Link("More", new StringBuffer("Part ").append(part + 1).append(" of ")
                    .append(parts(n)).toString(), -1);
        }
    }

    /** A row that opens an app (target >= 0) or the next part (target -1). */
    static final class Link extends Setting {
        final String text;
        final String value;
        final int target;

        Link(String label, String valueText, int to) {
            text = label;
            value = valueText;
            target = to;
        }

        boolean isLink() {
            return true;
        }

        String label() {
            return text;
        }

        int count() {
            return 1;
        }

        String choice(int i) {
            return value;
        }

        int current() {
            return 0;
        }

        String invalidText() {
            return value;
        }

        String blocked(int i) {
            return null;
        }

        String select(int i) {
            return "";
        }

        String hint() {
            return null;
        }
    }
}
