/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.mibsettings.vw;

import java.io.File;
import java.util.Vector;

/**
 * What the page shows, one level at a time, each in one scrolling list of up to ROWS rows:
 * the registered apps; an app's groups (skipped when it has one), those "under" a submenu behind its row; a group's settings, with an "Advanced" row last
 * when some are marked advanced; the advanced ones. Settings for other cars ("only") were dropped by Msd.
 * Only when a level has more than ROWS rows, the last row is "More" and moves to the next part.
 */
final class Pages {
    static final int ROWS = 24;  // one scrolling list; only a level with more gets "More" as row 24
    static final String TITLE = "Add-on settings";
    static final String ADVANCED = "Advanced";

    private final File appsDir;
    private Msd.App[] apps = new Msd.App[0];
    private int app = -1;
    private int group = -1;
    /** The submenus we are in, each followed by Msd.SUB; empty at the app's first level. */
    private String path = "";
    private boolean advanced;
    private int part;
    private Setting[] rows = new Setting[0];

    Pages(File dir) {
        appsDir = dir;
    }

    /** Page opened: read every registration and store again, start at the app list. */
    void reload() {
        apps = Msd.loadAll(appsDir);
        app = -1;
        group = -1;
        path = "";
        advanced = false;
        part = 0;
        build();
    }

    /** After a save: read the stores again, stay where we are. */
    void refresh() {
        for (int i = 0; i < apps.length; i++) {
            Msd.readStore(apps[i]);
        }
        build();
    }

    Setting[] rows() {
        return rows;
    }

    String title() {
        if (app < 0) {
            return TITLE;
        }
        if (advanced) {
            return ADVANCED;
        }
        if (group >= 0 && apps[app].groups.size() > 1) {
            String name = last((String) apps[app].groups.elementAt(group));
            return name.length() == 0 ? apps[app].title : name;
        }
        if (path.length() > 0) {
            return last(path.substring(0, path.length() - 1));
        }
        return apps[app].title;
    }

    String hint() {
        if (app < 0) {
            return apps.length == 0 ? "No add-ons have registered settings." : "";
        }
        if (!apps[app].installed) {
            return "Not installed: its settings file is missing.";
        }
        return "";
    }

    /** Back one level; false at the app list (the page closes). */
    boolean back() {
        if (app < 0) {
            return false;
        }
        if (advanced) {
            advanced = false;
        } else if (group >= 0 && apps[app].groups.size() > 1) {
            group = -1;
        } else if (path.length() > 0) {
            path = path.substring(0, path.lastIndexOf(Msd.SUB, path.length() - 2) + 1);
        } else {
            app = -1;
            group = -1;
        }
        part = 0;
        build();
        return true;
    }

    void follow(Setting row) {
        if (!(row instanceof Link)) {
            return;
        }
        Link link = (Link) row;
        if (link.kind == Link.MORE) {
            part = part + 1 >= parts(level().size()) ? 0 : part + 1;
        } else if (link.kind == Link.APP) {
            app = link.target;
            group = apps[app].groups.size() > 1 ? -1 : 0;
            path = "";
            advanced = false;
            part = 0;
        } else if (link.kind == Link.GROUP) {
            group = link.target;
            advanced = false;
            part = 0;
        } else if (link.kind == Link.MENU) {
            path = new StringBuffer(path).append(link.text).append(Msd.SUB).toString();
            part = 0;
        } else if (link.kind == Link.ADVANCED) {
            advanced = true;
            part = 0;
        }
        build();
    }

    /** The rows of the current level, before parts. */
    private Vector level() {
        Vector out = new Vector();
        if (app < 0) {
            for (int k = 0; k < apps.length; k++) {
                Msd.App a = apps[k];
                out.addElement(new Link(a.title, a.installed ? count(a.items.size()) : "not installed", Link.APP, k));
            }
            return out;
        }
        Msd.App a = apps[app];
        if (a.groups.size() == 0) {
            return out;
        }
        if (group < 0) {
            Vector menus = new Vector();
            for (int g = 0; g < a.groups.size(); g++) {
                String name = (String) a.groups.elementAt(g);
                if (!name.startsWith(path)) {
                    continue;
                }
                int sub = name.indexOf(Msd.SUB, path.length());
                if (sub >= 0) {                      // one row for all groups below it, at the first one's place
                    String below = name.substring(0, sub + 1);
                    if (!menus.contains(below)) {
                        menus.addElement(below);
                        out.addElement(new Link(name.substring(path.length(), sub), count(under(a, below)), Link.MENU, -1));
                    }
                    continue;
                }
                name = last(name);
                out.addElement(new Link(name.length() == 0 ? a.title : name, count(items(a, g, -1).size()),
                        Link.GROUP, g));
            }
            return out;
        }
        Vector list = items(a, group, advanced ? 1 : 0);
        for (int i = 0; i < list.size(); i++) {
            out.addElement(new MsdSetting(a, (Msd.Item) list.elementAt(i)));
        }
        if (!advanced) {
            int extra = items(a, group, 1).size();
            if (extra > 0) {
                out.addElement(new Link(ADVANCED, count(extra), Link.ADVANCED, -1));
            }
        }
        return out;
    }

    /** A group's own name, without the submenus it is in. */
    private static String last(String name) {
        return name.substring(name.lastIndexOf(Msd.SUB) + 1);
    }

    /** How many settings are in the groups below this submenu. */
    private static int under(Msd.App a, String below) {
        int n = 0;
        for (int i = 0; i < a.items.size(); i++) {
            if (((Msd.Item) a.items.elementAt(i)).group.startsWith(below)) {
                n++;
            }
        }
        return n;
    }

    /** Items of group g; which -1 = all, 0 = normal only, 1 = advanced only. */
    private static Vector items(Msd.App a, int g, int which) {
        Vector out = new Vector();
        String name = (String) a.groups.elementAt(g);
        for (int i = 0; i < a.items.size(); i++) {
            Msd.Item it = (Msd.Item) a.items.elementAt(i);
            if (it.group.equals(name) && (which < 0 || it.advanced == (which == 1))) {
                out.addElement(it);
            }
        }
        return out;
    }

    private static String count(int n) {
        return new StringBuffer().append(n).append(n == 1 ? " setting" : " settings").toString();
    }

    private static int parts(int n) {
        return n <= ROWS ? 1 : (n + ROWS - 2) / (ROWS - 1);
    }

    private void build() {
        Vector all = level();
        int n = all.size();
        int per = n <= ROWS ? ROWS : ROWS - 1;
        if (part >= parts(n)) {
            part = 0;
        }
        int first = part * per;
        int shown = Math.min(per, n - first);
        boolean more = n > ROWS;
        rows = new Setting[shown + (more ? 1 : 0)];
        for (int i = 0; i < shown; i++) {
            rows[i] = (Setting) all.elementAt(first + i);
        }
        if (more) {
            rows[shown] = new Link("More", new StringBuffer("Part ").append(part + 1).append(" of ")
                    .append(parts(n)).toString(), Link.MORE, -1);
        }
    }

    /** A row that opens another level: an app, a submenu, a group, the advanced settings, or the next part. */
    static final class Link extends Setting {
        static final int APP = 0;
        static final int GROUP = 1;
        static final int ADVANCED = 2;
        static final int MORE = 3;
        static final int MENU = 4;
        final String text;
        final String value;
        final int kind;
        final int target;

        Link(String label, String valueText, int linkKind, int to) {
            text = label;
            value = valueText;
            kind = linkKind;
            target = to;
        }

        boolean isLink() {
            return true;
        }

        /** Its value only says how many settings are behind it. */
        boolean countOnly() {
            return kind != MORE && value.length() > 0 && Character.isDigit(value.charAt(0));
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
