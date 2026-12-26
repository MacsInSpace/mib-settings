/* SPDX-License-Identifier: GPL-3.0-or-later. Host test, never installed on the unit. */
package org.mibsettings.audiold;

import de.audi.atip.base.IFrameworkAccess;
import de.audi.atip.hmi.event.EventDispatcher;
import de.audi.atip.hmi.event.KeyEvent;
import de.audi.atip.hmi.event.RunnableEvent;
import de.audi.atip.hmi.view.Screen;
import de.audi.tghu.hmi.view.*;
import de.audi.tghu.hmi.view.d4.*;
import java.lang.reflect.*;
import java.nio.charset.StandardCharsets;
import fi.hybrid.hwg.Composite;
import java.nio.file.*;
import java.util.*;

/**
 * The car's real Setup MMI screen, built by its real factory through ours. Its real menu widget is connected to a
 * stand-in display (Dummy) and worked with the knob and Back, so rows, cursor and paging are the firmware's own code.
 * How it looks can only be checked in the car.
 */
public final class TestAudiOld {
    static int checks;
    static final List<Runnable> queue = new ArrayList<>();

    static void check(boolean ok, String what) {
        checks++;
        if (!ok) throw new IllegalStateException("FAIL " + what);
    }

    static Object value(Class<?> r) {
        if (r == boolean.class) return false;
        if (r == int.class) return 0;
        if (r == long.class) return 0L;
        if (r == short.class) return (short) 0;
        if (r == byte.class) return (byte) 0;
        if (r == char.class) return (char) 0;
        if (r == float.class) return 0f;
        if (r == double.class) return 0d;
        return r.isInterface() ? stub(r) : null;
    }

    static Object stub(Class<?>... types) {
        return Proxy.newProxyInstance(TestAudiOld.class.getClassLoader(), types, (p, m, a) -> {
            if (m.getName().equals("hashCode")) return System.identityHashCode(p);
            if (m.getName().equals("equals")) return p == a[0];
            if (m.getName().equals("toString")) return "stub " + types[0].getName();
            if (p instanceof EventDispatcher && m.getName().equals("postEvent")) {
                queue.add(((RunnableEvent) a[0]).getRunnable());
                return null;
            }
            if (m.getReturnType() == de.audi.atip.log.LogChannel.class) return new Quiet();
            if (m.getReturnType() == de.audi.atip.i18n.Language.class) return language();
            return value(m.getReturnType());
        });
    }

    /** A silent log channel. */
    static final class Quiet extends de.audi.atip.log.LogChannel {
        public void log(int l, String t, Object a, Object b, Object c, Object d, long e, long f, long g, int h,
                Throwable x) {
        }

        public void log(int l, int t, Object a, Object b, Object c, Object d, long e, long f, long g, int h,
                Throwable x) {
        }
    }

    /** Any of the firmware's own language objects. */
    static Object language() throws Exception {
        Class<?> c = de.audi.atip.i18n.Language.class;
        for (Field f : c.getDeclaredFields()) {
            if (f.getType() == c && Modifier.isStatic(f.getModifiers())) {
                f.setAccessible(true);
                if (f.get(null) != null) return f.get(null);
            }
        }
        for (Constructor<?> k : c.getDeclaredConstructors()) {
            Class<?>[] t = k.getParameterTypes();
            Object[] a = new Object[t.length];
            for (int i = 0; i < t.length; i++) a[i] = t[i] == String.class ? "en_GB" : value(t[i]);
            k.setAccessible(true);
            return k.newInstance(a);
        }
        return null;
    }

    static void run() {
        while (!queue.isEmpty()) queue.remove(0).run();
    }

    /** A key to the whole menu, which hands it to the row under the cursor. */
    static KeyEvent key(SettingsPage p, int code) {
        KeyEvent down = new KeyEvent(null, KeyEvent.KEY_PRESSED, code, 0);
        p.menu().keyPressed(down);
        run();
        return down;
    }

    static KeyEvent up(SettingsPage p, int code) {
        KeyEvent up = new KeyEvent(null, KeyEvent.KEY_RELEASED, code, 0);
        p.menu().keyReleased(up);
        run();
        return up;
    }

    /** The knob: clicks > 0 down, < 0 up. */
    static void turn(SettingsPage p, int clicks) throws Exception {
        Method m = MenuWidgetD4.class.getDeclaredMethod("processKeyTurned", int.class, int.class, int.class);
        m.setAccessible(true);
        m.invoke(p.menu(), clicks > 0 ? 1 : 2, Math.abs(clicks), number(p, "focusedDisplayLine"));
        p.menu().animationStopped(0);
    }

    static int number(SettingsPage p, String field) throws Exception {
        Field f = MenuWidgetD4.class.getDeclaredField(field);
        f.setAccessible(true);
        return f.getInt(p.menu());
    }

    /** What the menu lists now, top to bottom. */
    static List<Object> listed(SettingsPage p) throws Exception {
        Method m = MenuWidgetD4.class.getDeclaredMethod("getMenuItem", int.class);
        m.setAccessible(true);
        List<Object> r = new ArrayList<>();
        for (int i = 0; i < number(p, "noOfDisplayLines"); i++) r.add(m.invoke(p.menu(), i));
        return r;
    }

    static List<String> texts(SettingsPage p) throws Exception {
        List<String> r = new ArrayList<>();
        for (Object o : listed(p)) r.add(o instanceof Row ? ((Row) o).getText() : "(factory)");
        return r;
    }

    /** The text under the cursor; every look also checks what must always hold. */
    static String cursor(SettingsPage p) throws Exception {
        Object o = MibSettingsMenu.focused(p.menu());
        int line = number(p, "focusedDisplayLine");
        int top = number(p, "arrayStart");
        check(o != null, "a row under the cursor");
        check(top <= line && line < top + 6 && number(p, "currPos") == line - top, "cursor on the shown page of the list: "
                + line + " of page " + top);
        check(listed(p).get(line) == o && ((MenuItem) o).isFocusable(0), "cursor on a listed row that can have it");
        for (Object l : listed(p)) check(!(l instanceof Row) || !((Row) l).isWanted(), "no row still asks for the cursor");
        return o instanceof Row ? ((Row) o).getText() : "(factory)";
    }

    /** Turns to the row that starts like this. */
    static void to(SettingsPage p, String start) throws Exception {
        for (int i = 0; i < 40 && !cursor(p).startsWith(start); i++) turn(p, 1);
        check(cursor(p).startsWith(start), "turned to " + start + ": " + texts(p));
    }

    /** The hint lines below the cursor, joined; all of them on the page on screen. */
    static String hint(SettingsPage p) throws Exception {
        int line = number(p, "focusedDisplayLine");
        List<Object> all = listed(p);
        StringBuilder r = new StringBuilder();
        for (int i = line + 1; i < all.size() && all.get(i) instanceof Row && ((Row) all.get(i)).item < 0; i++) {
            String t = ((Row) all.get(i)).getText();
            if (t.length() == 0) break;
            check(i < number(p, "arrayStart") + 6, "the hint is on the shown page");
            r.append(r.length() > 0 ? " " : "").append(t);
        }
        return r.toString();
    }

    /** What the label of a row on screen really holds. */
    static String drawn(Object row) throws Exception {
        Field c = AbstractLineWidget.class.getDeclaredField("cells");
        c.setAccessible(true);
        Object label = ((Object[]) c.get(row))[0];
        Field t = LabelCellWidget.class.getDeclaredField("text");
        t.setAccessible(true);
        return (String) t.get(label);
    }

    /** Rows to press have the arrow, lines of explanation don't; in the row and in its cell on screen. */
    static void arrows(SettingsPage p) throws Exception {
        Field c = AbstractLineWidget.class.getDeclaredField("cells");
        c.setAccessible(true);
        for (Object o : listed(p)) {
            if (!(o instanceof Row)) continue;
            Row row = (Row) o;
            Object[] cells = (Object[]) c.get(row);
            check((row.getBitmapIndices() != null) == (row.item >= 0), "arrow of: " + row.getText());
            if (cells != null && cells.length > 1 && cells[1] != null) {
                check((((AbstractWidget) cells[1]).getBitmapIndices() != null) == (row.item >= 0), "arrow on screen: " + row.getText());
            }
        }
    }

    /** Label and arrow; 3 is the row with a range (brightness), 5 the one with a preview (language). */
    static LineDescription[] line(int kind) {
        LineDescription d = new LineDescription();
        d.cellTypes = kind == 3 ? new int[] {1, 7} : kind == 5 ? new int[] {1, 3, 3} : new int[] {1, 3};
        d.cellAttributes = new int[3][8];
        return new LineDescription[] {d, d};
    }

    static int repaints;

    /** Puts the menu on a stand-in display, through the firmware's own connected(). */
    static void connect(AddonScreenFactory f, SettingsPage p, Screen screen) throws Exception {
        HMITerminalImpl terminal = (HMITerminalImpl) Dummy.of(HMITerminalImpl.class);
        Dummy.answer = (self, m, t, first) -> {
            if (t == LineDescription[].class) return line(first);
            if (t == LabelCellWidget.class) return new LabelCellWidget();
            if (t == ImageCellWidget.class) return new ImageCellWidget();
            if (self instanceof AbstractCellFactory && AbstractWidget.class.isAssignableFrom(t)) return Dummy.fresh(t);
            if (t == Composite.class) return Dummy.fresh(t);
            if (m.equals("repaint")) repaints++;
            return null;
        };
        InitializationContext ctx = new InitializationContext(terminal);
        ctx.setScreenFactory(f);
        ctx.setScreen(screen);
        ctx.setScreenID(AddonScreenFactory.SETUP_MAIN);
        Field sc = AbstractWidget.class.getDeclaredField("initContext");
        sc.setAccessible(true);
        sc.set(screen, ctx);
        Field st = AbstractWidget.class.getDeclaredField("terminal");
        st.setAccessible(true);
        st.set(screen, terminal);
        // the scroll bar draws with the unit's native graphics; it only follows the list
        Field bar = MenuWidgetD4.class.getDeclaredField("scrollBar");
        bar.setAccessible(true);
        MibSettingsTree.children(p.menu()).remove(bar.get(p.menu()));
        bar.set(p.menu(), Dummy.of(AbstractScrollBarWidget.class));
        p.menu().connected(ctx);
    }

    static boolean[] factoryState(SettingsPage p) {
        boolean[] r = new boolean[p.factoryRows().size()];
        for (int i = 0; i < r.length; i++) r[i] = ((AbstractLineWidget) p.factoryRows().elementAt(i)).isVisible();
        return r;
    }

    static int count(boolean[] b) {
        int n = 0;
        for (boolean x : b) if (x) n++;
        return n;
    }

    static SettingsPage pageOf(AddonScreenFactory f) throws Exception {
        Field x = AddonScreenFactory.class.getDeclaredField("page");
        x.setAccessible(true);
        return (SettingsPage) x.get(f);
    }

    static Screen mmi(AddonScreenFactory f, int terminal) {
        return f.createScreen(AddonScreenFactory.SETUP_MAIN, terminal);
    }

    /**
     * The setter's shell on this computer: the real mset.sh, but with a "sync" that does nothing (it flushes every
     * disk here: 11 s during a backup, longer than a save may take) and its lock and log in the test's own folder,
     * so that builds can run side by side. Saver gives the script a fixed environment, so it is set here.
     */
    static void hostShell(Path tmp) throws Exception {
        Path bin = Files.createDirectories(tmp.resolve("hostbin"));
        Path sync = bin.resolve("sync");
        Path sh = bin.resolve("unit-sh");
        Files.write(sync, "#!/bin/sh\nexit 0\n".getBytes(StandardCharsets.UTF_8));
        Files.write(sh, ("#!/bin/sh\nPATH=" + bin + ":$PATH MSET_LOCKDIR=" + bin + " MSET_LOG=" + bin
                + "/mset.log exec /bin/sh \"$@\"\n").getBytes(StandardCharsets.UTF_8));
        if (!sync.toFile().setExecutable(true) || !sh.toFile().setExecutable(true)) {
            throw new IllegalStateException("cannot make the test shell executable");
        }
        Saver.shell = sh.toString();
    }

    public static void main(String[] args) throws Exception {
        Path tmp = Files.createTempDirectory("mset-audiold");
        UiLog.path = tmp.resolve("ui.log").toString();
        hostShell(tmp);
        Path repo = Paths.get(System.getProperty("mset.repo"));
        Path root = tmp.resolve("mibsettings");
        Path apps = root.resolve("apps");
        Files.createDirectories(apps);
        Path store = tmp.resolve("conf");
        StringBuilder values = new StringBuilder("A=1\nB=2\n");
        String app = "demo" + ProcessHandle.current().pid(); // mset.sh locks per app: two builds may run at once
        StringBuilder rows = new StringBuilder();
        for (int i = 1; i <= 8; i++) {
            values.append("S").append(i).append("=1\n");
            rows.append("\nswitch S").append(i).append("\n    label \"Extra ").append(i)
                    .append("\"\n    on 1\n    off 0\n");
        }
        Files.write(store, values.toString().getBytes());
        String msd = "app " + app + "\n    title \"Demo\"\n    store kv \"" + store + "\"\n\n"
                + "switch A\n    label \"Switch A\"\n    on 1\n    off 0\n\n"
                + "switch B\n    label \"Only on the card\"\n    on 1\n    off 2\n    apply install\n" + rows;
        Files.write(apps.resolve(app + ".msd"), msd.getBytes(StandardCharsets.UTF_8));
        Process idx = new ProcessBuilder("python3", "-I", repo + "/tools/msd.py", apps.resolve(app + ".msd").toString(),
                apps.toString()).redirectErrorStream(true).start();
        String said = new String(idx.getInputStream().readAllBytes());
        check(idx.waitFor() == 0, "index: " + said);
        Files.copy(repo.resolve("core/sh/mset.sh"), root.resolve("mset.sh"));
        SettingsPage.appsDir = apps.toString();
        SettingsPage.offSwitch = tmp.resolve("off").toString();
        Saver.inlineForTest = true;

        IFrameworkAccess fw = (IFrameworkAccess) stub(IFrameworkAccess.class);
        AbstractWidget.setFrameworkAccess(fw);
        AddonScreenFactory f = new AddonScreenFactory(fw);
        AbstractWidget.setHMIService(fw.getHMIService());
        Screen screen = mmi(f, 0);
        check(screen != null, "screen built");
        SettingsPage p = pageOf(f);
        check(p != null, "page attached: " + new String(Files.readAllBytes(Paths.get(UiLog.path))));
        int factoryRows = p.factoryRows().size();
        check(factoryRows == Integer.getInteger("rows"), "all factory rows found: " + factoryRows);
        check(p.row(-1).isVisible() && f.getText(Texts.FIRST + SettingsPage.LINES).equals("Add-on settings"),
                "closed: the entry, and the factory hands out our text");
        check(p.row(0).getBitmapIndices() != null && p.row(0).getBitmapIndices().length == 4, "the factory's arrow");
        connect(f, p, screen);
        check(listed(p).size() == count(factoryState(p)) + 1 && texts(p).get(listed(p).size() - 1).equals("Add-on settings"),
                "one more row, the last: " + texts(p));
        check(drawn(p.row(-1)).equals("Add-on settings"), "its label");
        check(cursor(p).equals("(factory)"), "the cursor starts where it did");

        // closed: everything on the entry but the press is the car's
        to(p, "Add-on settings");
        check(!key(p, 15).isConsumed() && !up(p, 15).isConsumed() && !p.isOpen(), "closed: Back is the car's");
        boolean[] before = factoryState(p);

        int painted = repaints;
        check(key(p, 17).isConsumed() && p.isOpen(), "press opens");
        check(repaints > painted, "and draws");
        check(texts(p).equals(Arrays.asList("Demo")) && cursor(p).startsWith("Demo"), "app list: " + texts(p));
        // the car switches a row on while the page is up
        AbstractLineWidget hidden = null;
        for (int i = 0; i < before.length; i++) if (!before[i]) hidden = (AbstractLineWidget) p.factoryRows().elementAt(i);
        if (hidden == null) {
            hidden = (AbstractLineWidget) p.factoryRows().elementAt(1);
        }
        key(p, 17);
        check(texts(p).size() == 10 && cursor(p).startsWith("Switch A"), "the app's settings: " + texts(p));
        to(p, "Extra 3");
        Row under = p.underCursor();
        hidden.setVisible(true);
        p.factoryRowsChanged(under);
        check(count(factoryState(p)) == 0 && texts(p).size() == 10 && cursor(p).startsWith("Extra 3"),
                "a row the car shows meanwhile stays hidden, the cursor stays: " + cursor(p));

        // a hint at every place on the list's page: complete, on the same page, right below its row
        String[] settings = texts(p).toArray(new String[0]);
        Method show = SettingsPage.class.getDeclaredMethod("show", String[].class, int.class, String.class);
        show.setAccessible(true);
        String[] many = new String[SettingsPage.ROWS];
        for (int i = 0; i < many.length; i++) many[i] = "Item " + i;
        for (String h : new String[] {null, "Saved.", MsdSetting.APPLYING, MsdSetting.INSTALL_TIME}) {
            for (int i = 0; i < many.length; i++) {
                show.invoke(p, many, i, h);
                check(cursor(p).equals("Item " + i), "cursor on item " + i + ": " + cursor(p));
                check(hint(p).equals(h == null ? "" : h), "hint at " + i + ": " + hint(p));
                check(drawn(MibSettingsMenu.focused(p.menu())).equals("Item " + i), "label at " + i);
                arrows(p);
            }
            // all items can be reached down and up again, no blank or hint takes the cursor
            show.invoke(p, many, 0, h);
            for (int i = 1; i < many.length; i++) {
                turn(p, 1);
                check(cursor(p).equals("Item " + i), "turning down to " + i + ": " + cursor(p));
            }
            for (int i = many.length - 2; i >= 0; i--) {
                turn(p, -1);
                check(cursor(p).equals("Item " + i), "turning up to " + i + ": " + cursor(p));
            }
        }
        check(SettingsPage.wrap(MsdSetting.INSTALL_TIME).length == 3 && SettingsPage.wrap("").length == 0
                && SettingsPage.wrap(new String(new char[400]).replace('\0', 'x')).length == 3, "hints: three lines at most");
        show.invoke(p, settings, 0, null);

        to(p, "Only on the card");
        key(p, 17);
        check(cursor(p).startsWith("Only on the card") && hint(p).equals(MsdSetting.INSTALL_TIME),
                "an install-time setting does not open and says why: " + hint(p));
        turn(p, -1);
        String was = cursor(p);
        check(was.startsWith("Switch A"), "above it");
        key(p, 17);
        check(cursor(p).endsWith(" (now)") && hint(p).equals("Switch A"), "choices, the saved one marked: " + texts(p));
        check(key(p, 15).isConsumed() && cursor(p).equals(was), "Back from the choices");
        check(up(p, 15).isConsumed(), "the release of that Back is used up too");
        key(p, 17);
        String now = cursor(p);
        turn(p, 1);
        if (cursor(p).equals(now)) turn(p, -1);
        check(!cursor(p).equals(now), "the other choice");
        key(p, 17);
        check(cursor(p).startsWith("Switch A") && hint(p).equals(MsdSetting.SAVING), "saving is shown: " + hint(p));
        painted = repaints;
        Saver.awaitForTest();
        Saver.runPendingForTest();
        check(new String(Files.readAllBytes(store)).contains("A=0"), "saved to the file");
        check(!cursor(p).equals(was) && hint(p).startsWith("Saved.") && repaints > painted,
                "new value and result shown and drawn: " + cursor(p) + " / " + hint(p));

        // two presses before the first is handled: the second belongs to a list that is gone
        p.menu().keyPressed(new KeyEvent(null, KeyEvent.KEY_PRESSED, 17, 0));
        p.menu().keyPressed(new KeyEvent(null, KeyEvent.KEY_PRESSED, 17, 0));
        run();
        Saver.awaitForTest();
        check(new String(Files.readAllBytes(store)).contains("A=0"), "a double press does not choose anything");
        key(p, 15);

        // the car leaves the screen and comes back while the page is open
        to(p, "Extra 6");
        p.menu().disconnecting();
        connect(f, p, screen);
        check(p.isOpen() && listed(p).size() >= 10 && cursor(p) != null, "the page is still there");

        key(p, 15);
        check(p.isOpen() && cursor(p).equals("Demo"), "Back to the app list");
        check(key(p, 15).isConsumed() && !p.isOpen(), "Back closes");
        check(cursor(p).equals("Add-on settings"), "the cursor is on the entry: " + cursor(p));
        boolean[] after = factoryState(p);
        for (int i = 0; i < after.length; i++) {
            check(after[i] == (before[i] || p.factoryRows().elementAt(i) == hidden), "factory row " + i + " as the car wants it");
        }
        check(listed(p).size() == count(after) + 1, "our rows are gone");
        check(up(p, 15).isConsumed(), "release after closing is used up");
        check(!key(p, 15).isConsumed(), "and the next Back is the car's");

        // the cluster map's real definition: one car's groups behind Model specific > the car, with the keys
        Path real = apps.resolve("mib-cluster-map.msd");
        Files.copy(repo.resolve("apps/mib-cluster-map.msd"), real);
        to(p, "Add-on settings");
        key(p, 17);
        to(p, "Cluster map");
        key(p, 17);
        check(texts(p).stream().filter(t -> t.length() > 0 && !t.startsWith("Not installed")).collect(java.util.stream.Collectors.toList())
                .equals(Arrays.asList("Android Auto", "CarPlay", "Android Auto: size and position",
                "CarPlay: size and position", "Model specific", "Help")), "names only: " + texts(p));
        to(p, "Model specific");
        key(p, 17);
        check(cursor(p).equals("Audi A6 / A7 C7.5"), "the car: " + texts(p));
        key(p, 17);
        to(p, "Media and calls");
        key(p, 17);
        check(cursor(p).startsWith("Track title in the tab"), "its settings: " + cursor(p));
        key(p, 15);
        check(cursor(p).equals("Media and calls"), "Back: where we were: " + cursor(p));
        key(p, 15);
        check(cursor(p).equals("Audi A6 / A7 C7.5"), "Back: the car: " + cursor(p));
        key(p, 15);
        check(cursor(p).equals("Model specific"), "Back: the groups: " + cursor(p));
        arrows(p);
        key(p, 15);
        key(p, 15);
        up(p, 15);
        check(!p.isOpen(), "and out");
        Files.delete(real);

        // an error inside our part: factory list back, keys go to the car again
        key(p, 17);
        Files.delete(apps.resolve(app + ".msd"));
        Field broken = SettingsPage.class.getDeclaredField("shown");
        broken.setAccessible(true);
        broken.set(p, null);
        key(p, 17);
        check(!p.isOpen() && Arrays.equals(factoryState(p), after) && !p.row(-1).isVisible()
                && listed(p).size() == count(after) && cursor(p).equals("(factory)"), "after an error the factory list is complete");
        check(!p.pressed(p.row(0), 17) && !p.pressed(p.row(0), 15), "after an error keys are the car's");

        // no apps, other terminal, off switch
        AddonScreenFactory g = new AddonScreenFactory(fw);
        Screen second = mmi(g, 0);
        SettingsPage q = pageOf(g);
        connect(g, q, second);
        to(q, "Add-on settings");
        key(q, 17);
        check(texts(q).size() == 1 && cursor(q).startsWith("No add-ons"), "no apps: says so once: " + texts(q));
        key(q, 17);
        key(q, 15);
        check(!q.isOpen(), "and Back closes");
        AddonScreenFactory rear = new AddonScreenFactory(fw);
        mmi(rear, 1);
        check(pageOf(rear) == null, "rear seat terminal untouched");
        Files.createFile(root.resolve("OFF"));
        AddonScreenFactory off = new AddonScreenFactory(fw);
        check(mmi(off, 0) != null && pageOf(off) == null, "Page off: factory screen");
        check(new de.audi.tghu.settings.hmi.Activator() != null, "activator loads");
        check(!new String(Files.readAllBytes(Paths.get(UiLog.path))).contains("ATTACH_FAILED"), "no attach failure logged");
        System.out.println("AUDI_OLD_HOST_PASS " + checks);
        System.exit(0);
    }
}
