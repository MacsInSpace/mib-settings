/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.mibsettings.vw;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.util.Vector;

/**
 * Reads settings definitions (.msd, spec/MSD.md) and kv stores. Runs on the unit's J9 (CDC/Foundation 1.1): no
 * String.split or regex, no StringBuilder, no generics. Never throws to the caller for a bad file: the app is skipped
 * and the reason logged.
 */
final class Msd {
    static final int MAX_FILE = 65536;
    /** Between the submenus a group is "under" and its own name: "Model specific", "A6", "Keys" is one group string. */
    static final char SUB = '\n';

    /** One registered app. */
    static final class App {
        String id = "";
        String title = "";
        String storeType = "";
        String store = "";
        final Vector items = new Vector();   // Item, the ones for this car only
        final Vector groups = new Vector();  // String (submenus and name, see SUB), in file order, only for this car
        final java.util.Hashtable values = new java.util.Hashtable();
        boolean installed;
        /** the stored key listing what this unit has (the app's installer writes it); items "needs" words in it */
        String facts;
    }

    /** One element: switch, tristate, choice, slider, info, or action (a row with one choice that runs it). */
    static final class Item {
        String group = "";
        boolean advanced;
        String[] only;
        /** words that must all be in the app's facts value, or the row is hidden */
        String[] needs;
        String type = "";
        String key = "";
        String label = "";
        String[] values = new String[0];
        String[] names = new String[0];
        int min, max, step;
        String apply = "reboot";
        /** choice: offer only the values listed in this key's stored value (the app's installer writes it) */
        String fits;
        /** the app's own setter (mset.sh runs it): a save may take a while */
        String writer;
        /** action: what mset.sh runs (the page only passes the action's id) */
        String run;
    }

    /** Where the unit names its train (Current train = 'MHI2_ER_VWG13_P4521_2'). Host tests point it elsewhere. */
    static String trainFile = "/net/rcc/dev/shmem/version.txt";
    private static String train;
    private static boolean trainRead;

    private Msd() {
    }

    /** The unit's train, read once; null when unknown (then every "only" item is shown). */
    static String train() {
        if (!trainRead) {
            trainRead = true;
            train = readTrain(trainFile);
            UiLog.log(new StringBuffer("TRAIN ").append(train == null ? "unknown, showing every setting" : train)
                    .toString());
        }
        return train;
    }

    static void resetTrainForTest() {
        trainRead = false;
        train = null;
    }

    private static String readTrain(String path) {
        BufferedReader in = null;
        try {
            in = new BufferedReader(new InputStreamReader(new FileInputStream(path), "UTF-8"));
            String line;
            while ((line = in.readLine()) != null) {
                int at = line.indexOf("Current train");
                int eq = line.indexOf('=', at);
                if (at < 0 || eq < 0) {
                    continue;
                }
                StringBuffer v = new StringBuffer();
                for (int i = eq + 1; i < line.length(); i++) {
                    char c = line.charAt(i);
                    if (c != ' ' && c != '\t' && c != '\'' && c != '"' && c != '\r') {
                        v.append(c);
                    }
                }
                return v.length() == 0 ? null : v.toString();
            }
        } catch (Throwable error) {
            // no file on this unit: unknown
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (Throwable ignored) {
                    // read only
                }
            }
        }
        return null;
    }

    /** Glob with * only: "*_AU57x_*" matches MHI2_ER_AU57x_P0901_1. */
    static boolean matches(String pattern, String text) {
        return match(pattern, 0, text, 0);
    }

    private static boolean match(String p, int i, String t, int j) {
        while (i < p.length()) {
            char c = p.charAt(i);
            if (c == '*') {
                for (int k = j; k <= t.length(); k++) {
                    if (match(p, i + 1, t, k)) {
                        return true;
                    }
                }
                return false;
            }
            if (j >= t.length() || t.charAt(j) != c) {
                return false;
            }
            i++;
            j++;
        }
        return j == t.length();
    }

    /** True when the item is for this car: no "only", unknown train, or one pattern matches. */
    static boolean forThisCar(String[] only) {
        if (only == null || only.length == 0) {
            return true;
        }
        String t = train();
        if (t == null) {
            return true;
        }
        for (int i = 0; i < only.length; i++) {
            if (matches(only[i], t)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Hides the rows whose "needs" words are not all in the app's facts value (what the app's installer found on this
     * unit). No facts key, or nothing stored under it yet (an older install): every row stays, as with an unknown train.
     */
    static void applyFacts(App app) {
        if (app.facts == null) {
            return;
        }
        Object stored = app.values.get(app.facts);
        if (stored == null) {
            UiLog.log(new StringBuffer("FACTS_MISSING ").append(app.id).append(' ').append(app.facts).toString());
            return;
        }
        String have = new StringBuffer(" ").append((String) stored).append(' ').toString();
        Vector kept = new Vector();
        Vector groups = new Vector();
        int hidden = 0;
        for (int i = 0; i < app.items.size(); i++) {
            Item it = (Item) app.items.elementAt(i);
            boolean ok = true;
            for (int j = 0; it.needs != null && j < it.needs.length && ok; j++) {
                ok = have.indexOf(new StringBuffer(" ").append(it.needs[j]).append(' ').toString()) >= 0;
            }
            if (ok) {
                kept.addElement(it);
                if (!groups.contains(it.group)) {
                    groups.addElement(it.group);
                }
            } else {
                hidden++;
            }
        }
        app.items.removeAllElements();
        for (int i = 0; i < kept.size(); i++) {
            app.items.addElement(kept.elementAt(i));
        }
        // groups in file order, as parse() left them
        Vector ordered = new Vector();
        for (int i = 0; i < app.groups.size(); i++) {
            if (groups.contains(app.groups.elementAt(i))) {
                ordered.addElement(app.groups.elementAt(i));
            }
        }
        app.groups.removeAllElements();
        for (int i = 0; i < ordered.size(); i++) {
            app.groups.addElement(ordered.elementAt(i));
        }
        UiLog.log(new StringBuffer("FACTS ").append(app.id).append(" hidden=").append(hidden).toString());
    }

    /** Every *.msd in dir, sorted by file name; bad ones are skipped. */
    static App[] loadAll(File dir) {
        String[] files = dir.list();
        Vector apps = new Vector();
        if (files == null) {
            return new App[0];
        }
        sort(files);
        for (int i = 0; i < files.length; i++) {
            if (!files[i].endsWith(".msd")) {
                continue;
            }
            try {
                App app = parse(new File(dir, files[i]));
                readStore(app);
                applyFacts(app);
                apps.addElement(app);
            } catch (Throwable error) {
                UiLog.log(new StringBuffer("MSD_SKIPPED ").append(files[i]).toString(), error);
            }
        }
        App[] result = new App[apps.size()];
        apps.copyInto(result);
        return result;
    }

    static App parse(File file) throws Exception {
        if (file.length() > MAX_FILE) {
            throw new IllegalStateException("file too large");
        }
        App app = new App();
        Item item = null;
        boolean inApp = false;
        boolean inGroup = false;
        String group = "";
        boolean groupAdvanced = false;
        String[] groupOnly = null;
        String[] groupNeeds = null;
        Vector all = new Vector();
        BufferedReader in = new BufferedReader(new InputStreamReader(new FileInputStream(file), "UTF-8"));
        try {
            String line;
            int n = 0;
            while ((line = in.readLine()) != null) {
                n++;
                String[] t = tokens(line);
                if (t.length == 0) {
                    continue;
                }
                boolean indented = line.charAt(0) == ' ' || line.charAt(0) == '\t';
                if (!indented) {
                    if (t.length != 2) {
                        throw new IllegalStateException(new StringBuffer("line ").append(n).append(": one name").toString());
                    }
                    item = null;
                    inApp = false;
                    inGroup = false;
                    if (t[0].equals("group")) {
                        group = t[1];
                        groupAdvanced = false;
                        groupOnly = null;
                        groupNeeds = null;
                        inGroup = true;
                    } else if (t[0].equals("app")) {
                        if (app.id.length() > 0) {
                            throw new IllegalStateException("two app elements");
                        }
                        app.id = t[1];
                        inApp = true;
                    } else if (isRow(t[0])) {
                        item = new Item();
                        item.type = t[0];
                        item.key = t[1];
                        item.group = group;
                        item.advanced = groupAdvanced;
                        item.only = groupOnly;
                        item.needs = groupNeeds;
                        all.addElement(item);
                    }
                    continue;
                }
                if (inGroup) {
                    if (t[0].equals("level") && t.length == 2) {
                        groupAdvanced = t[1].equals("advanced");
                    } else if (t[0].equals("only")) {
                        groupOnly = rest(t);
                    } else if (t[0].equals("needs")) {
                        groupNeeds = rest(t);
                    } else if (t[0].equals("under")) {
                        StringBuffer path = new StringBuffer();
                        for (int i = 1; i < t.length; i++) {
                            path.append(t[i]).append(SUB);
                        }
                        group = path.append(group.substring(group.lastIndexOf(SUB) + 1)).toString();
                    }
                    continue;
                }
                if (inApp) {
                    if (t[0].equals("title") && t.length == 2) {
                        app.title = t[1];
                    } else if (t[0].equals("store") && t.length == 3) {
                        app.storeType = t[1];
                        app.store = t[2];
                    } else if (t[0].equals("facts") && t.length == 2) {
                        app.facts = t[1];
                    }
                } else if (item != null) {
                    property(item, t, n);
                }
            }
        } finally {
            in.close();
        }
        if (app.id.length() == 0 || app.store.length() == 0 || !app.store.startsWith("/")) {
            throw new IllegalStateException("app id or store missing");
        }
        if (app.title.length() == 0) {
            app.title = app.id;
        }
        for (int i = 0; i < all.size(); i++) {
            Item it = (Item) all.elementAt(i);
            check(it);
            if (forThisCar(it.only)) {
                app.items.addElement(it);
                if (!app.groups.contains(it.group)) {
                    app.groups.addElement(it.group);
                }
            }
        }
        return app;
    }

    static boolean isRow(String type) {
        return type.equals("switch") || type.equals("tristate") || type.equals("choice") || type.equals("slider")
                || type.equals("info") || type.equals("action");
    }

    private static void property(Item item, String[] t, int n) {
        String name = t[0];
        if (name.equals("label") && t.length == 2) {
            item.label = t[1];
        } else if (name.equals("values")) {
            item.values = rest(t);
        } else if (name.equals("names")) {
            item.names = rest(t);
        } else if (name.equals("on") && t.length == 2) {
            item.values = put(item.values, 0, t[1]);
        } else if (name.equals("off") && t.length == 2) {
            item.values = put(item.values, 1, t[1]);
        } else if (name.equals("apply") && t.length == 2) {
            item.apply = t[1];
        } else if (name.equals("level") && t.length == 2) {
            item.advanced = t[1].equals("advanced");
        } else if (name.equals("only")) {
            item.only = rest(t);
        } else if (name.equals("needs")) {
            item.needs = rest(t);
        } else if (name.equals("fits") && t.length == 2) {
            item.fits = t[1];
        } else if (name.equals("writer") && t.length == 2) {
            item.writer = t[1];
        } else if (name.equals("run") && t.length == 2) {
            item.run = t[1];
        } else if (name.equals("limits") && t.length == 4) {
            item.min = Integer.parseInt(t[1]);
            item.max = Integer.parseInt(t[2]);
            item.step = Integer.parseInt(t[3]);
        }
    }

    private static void check(Item item) {
        if (item.label.length() == 0) {
            item.label = item.key;
        }
        if (item.type.equals("switch")) {
            if (item.values.length != 2 || item.values[0] == null || item.values[1] == null) {
                throw new IllegalStateException(new StringBuffer(item.key).append(": switch needs on and off").toString());
            }
            item.names = new String[] {"On", "Off"};
        } else if (item.type.equals("tristate") || item.type.equals("choice")) {
            if (item.values.length < 2) {
                throw new IllegalStateException(new StringBuffer(item.key).append(": values").toString());
            }
            if (item.names.length != item.values.length) {
                item.names = item.values;
            }
        } else if (item.type.equals("action")) {
            if (item.run == null || item.run.length() == 0) {
                throw new IllegalStateException(new StringBuffer(item.key).append(": action needs run").toString());
            }
            item.values = new String[] {"run"};
            item.names = new String[] {"Start"};
            item.apply = "live";
        } else if (item.type.equals("slider")) {
            if (item.step <= 0 || item.min >= item.max) {
                throw new IllegalStateException(new StringBuffer(item.key).append(": limits").toString());
            }
        }
    }

    /** kv store: KEY=VALUE lines, last one wins, comments ignored. A missing file means "not installed". */
    static void readStore(App app) {
        app.values.clear();
        app.installed = false;
        if (!app.storeType.equals("kv")) {
            return;
        }
        File file = new File(app.store);
        if (!file.isFile() || file.length() > MAX_FILE) {
            return;
        }
        BufferedReader in = null;
        try {
            in = new BufferedReader(new InputStreamReader(new FileInputStream(file), "UTF-8"));
            String line;
            while ((line = in.readLine()) != null) {
                int eq = line.indexOf('=');
                if (eq <= 0 || line.charAt(0) == '#') {
                    continue;
                }
                app.values.put(line.substring(0, eq).trim(), line.substring(eq + 1).trim());
            }
            app.installed = true;
        } catch (Throwable error) {
            UiLog.log(new StringBuffer("STORE_READ_FAILED ").append(app.store).toString(), error);
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (Throwable ignored) {
                    // read only
                }
            }
        }
    }

    /** Words of a line: double quotes group, # outside quotes ends the line. */
    static String[] tokens(String line) {
        Vector out = new Vector();
        StringBuffer word = null;
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (quoted) {
                if (c == '"') {
                    quoted = false;
                } else {
                    word.append(c);
                }
            } else if (c == '"') {
                if (word == null) {
                    word = new StringBuffer();
                }
                quoted = true;
            } else if (c == '#') {
                break;
            } else if (c == ' ' || c == '\t') {
                if (word != null) {
                    out.addElement(word.toString());
                    word = null;
                }
            } else {
                if (word == null) {
                    word = new StringBuffer();
                }
                word.append(c);
            }
        }
        if (word != null) {
            out.addElement(word.toString());
        }
        String[] result = new String[out.size()];
        out.copyInto(result);
        return result;
    }

    private static String[] rest(String[] t) {
        String[] r = new String[t.length - 1];
        System.arraycopy(t, 1, r, 0, r.length);
        return r;
    }

    private static String[] put(String[] a, int index, String value) {
        String[] r = new String[Math.max(a.length, 2)];
        System.arraycopy(a, 0, r, 0, a.length);
        r[index] = value;
        return r;
    }

    private static void sort(String[] a) {
        for (int i = 1; i < a.length; i++) {
            String v = a[i];
            int j = i - 1;
            while (j >= 0 && a[j].compareTo(v) > 0) {
                a[j + 1] = a[j];
                j--;
            }
            a[j + 1] = v;
        }
    }
}
