/* SPDX-License-Identifier: GPL-3.0-or-later. Host test, never installed on the unit. */
package org.mibsettings.audi;

import de.audi.atip.base.IFrameworkAccess;
import de.audi.atip.hmi.event.EventDispatcher;
import de.audi.atip.hmi.event.KeyEvent;
import de.audi.atip.hmi.event.RunnableEvent;
import de.audi.atip.hmi.view.Screen;
import de.esolutions.hmi.widgets.audi.base.AbstractWidget;
import de.esolutions.hmi.widgets.audi.evo.widgets.menu.MenuItemController;
import java.lang.reflect.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * The car's real settings screen, built by its real factory through ours, then worked with keys. The screen is not
 * connected to a terminal here: what is drawn, the cursor and the info line can only be checked in the car.
 */
public final class TestAudi {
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
        return Proxy.newProxyInstance(TestAudi.class.getClassLoader(), types, (p, m, a) -> {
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

    static KeyEvent key(Row row, int code) {
        KeyEvent down = new KeyEvent(null, KeyEvent.KEY_PRESSED, code, 0);
        row.keyPressed(down);
        run();
        return down;
    }

    static String text(SettingsPage p, int row) {
        return Texts.get(Texts.FIRST + row);
    }

    static int visibleRows(SettingsPage p) {
        int n = 0;
        for (int i = 0; i < SettingsPage.ROWS; i++) if (p.row(i).isVisible()) n++;
        return n;
    }

    static int find(SettingsPage p, String start) {
        for (int i = 0; i < SettingsPage.ROWS; i++) if (p.row(i).isVisible() && text(p, i).startsWith(start)) return i;
        throw new IllegalStateException("no row " + start);
    }

    static boolean[] factoryState(SettingsPage p) {
        boolean[] r = new boolean[p.factoryRows().size()];
        for (int i = 0; i < r.length; i++) r[i] = ((MenuItemController) p.factoryRows().elementAt(i)).isVisible();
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
        return f.createScreen(AddonScreenFactory.MMI_SETTINGS, terminal);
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
        Path tmp = Files.createTempDirectory("mset-audi");
        UiLog.path = tmp.resolve("ui.log").toString();
        hostShell(tmp);
        Path repo = Paths.get(System.getProperty("mset.repo"));
        Path root = tmp.resolve("mibsettings");
        Path apps = root.resolve("apps");
        Files.createDirectories(apps);
        Path store = tmp.resolve("conf");
        Files.write(store, "A=1\nB=2\nC=x\n".getBytes());
        String app = "demo" + ProcessHandle.current().pid(); // mset.sh locks per app: two builds may run at once
        String msd = "app " + app + "\n    title \"Demo\"\n    store kv \"" + store + "\"\n\n"
                + "switch A\n    label \"Switch A\"\n    on 1\n    off 0\n\n"
                + "switch B\n    label \"Only on the card\"\n    on 1\n    off 2\n    apply install\n";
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
        check(mmi(f, 0) != null, "screen built");
        SettingsPage p = pageOf(f);
        check(p != null, "page attached: " + new String(Files.readAllBytes(Paths.get(UiLog.path))));
        check(p.factoryRows().size() == 9, "nine factory rows");
        check(p.row(-1).isVisible() && visibleRows(p) == 0 && text(p, SettingsPage.ROWS).equals("Add-on settings"),
                "closed: only the entry is added");
        check(f.getText(Texts.FIRST + SettingsPage.ROWS).equals("Add-on settings"), "the factory hands out our text");
        check(f.getText(Texts.FIRST + SettingsPage.ROWS, 0).equals("Add-on settings")
                && f.getText(Texts.FIRST + SettingsPage.ROWS, 1).equals("Add-on settings"), "in both view sizes");

        // closed: Back and other keys on the entry are the car's
        check(!key(p.row(-1), 15).isConsumed() && !p.isOpen(), "closed: Back is the car's");
        ((MenuItemController) p.factoryRows().elementAt(4)).setVisible(false);
        boolean[] before = factoryState(p);
        check(count(before) == 8, "one factory row hidden by the car");

        check(key(p.row(-1), 17).isConsumed() && p.isOpen(), "press opens");
        check(count(factoryState(p)) == 0 && !p.row(-1).isVisible() && visibleRows(p) == 1
                && text(p, 0).equals("Demo: 2 settings"), "app list: " + text(p, 0));
        // the car switches a row on while the page is up
        ((MenuItemController) p.factoryRows().elementAt(4)).setVisible(true);
        p.factoryRowsChanged();
        check(count(factoryState(p)) == 0, "a row the car shows meanwhile stays hidden");
        key(p.row(0), 17);
        check(visibleRows(p) == 2, "the app's settings");
        int a = find(p, "Switch A");
        String was = text(p, a);
        int b = find(p, "Only on the card");
        key(p.row(b), 17);
        check(visibleRows(p) == 2 && text(p, b).startsWith("Only on the card"), "install-time setting does not open");
        check(MsdSetting.INSTALL_TIME.equals(p.row(b).getInfolineTextEnabled()), "and says why");

        key(p.row(a), 17);
        int now = -1;
        int other = -1;
        for (int i = 0; i < 2; i++) if (text(p, i).endsWith(" (now)")) now = i; else other = i;
        check(visibleRows(p) == 2 && now >= 0 && other >= 0, "choices, the saved one marked");
        check(key(p.row(now), 15).isConsumed() && text(p, a).equals(was), "Back from the choices");
        KeyEvent up = new KeyEvent(null, KeyEvent.KEY_RELEASED, 15, 0);
        p.row(a).keyReleased(up);
        check(up.isConsumed(), "the release of that Back is used up too");

        key(p.row(a), 17);
        key(p.row(other), 17);
        check(p.row(a).getInfolineTextEnabled().equals(MsdSetting.SAVING), "saving is shown");
        Saver.awaitForTest();
        Saver.runPendingForTest();
        check(new String(Files.readAllBytes(store)).contains("A=0"), "saved to the file");
        check(!text(p, a).equals(was) && p.row(a).getInfolineTextEnabled().startsWith("Saved."),
                "new value and result shown: " + p.row(a).getInfolineTextEnabled());

        // two presses before the first is handled: the second belongs to a list that is gone
        p.row(a).keyPressed(new KeyEvent(null, KeyEvent.KEY_PRESSED, 17, 0));
        p.row(a).keyPressed(new KeyEvent(null, KeyEvent.KEY_PRESSED, 17, 0));
        run();
        Saver.awaitForTest();
        check(new String(Files.readAllBytes(store)).contains("A=0"), "a double press does not choose anything");
        key(p.row(0), 15);

        key(p.row(0), 15);
        check(p.isOpen() && text(p, 0).equals("Demo: 2 settings"), "Back to the app list");
        check(key(p.row(0), 15).isConsumed() && !p.isOpen(), "Back closes");
        check(visibleRows(p) == 0 && p.row(-1).isVisible(), "our rows are gone, the entry is there");
        check(count(factoryState(p)) == 9, "factory rows back, with the one the car switched on");
        up = new KeyEvent(null, KeyEvent.KEY_RELEASED, 15, 0);
        p.row(-1).keyReleased(up);
        check(up.isConsumed(), "release after closing is used up");

        // an error inside our part: factory menu back, keys go to the car again
        key(p.row(-1), 17);
        Files.delete(apps.resolve(app + ".msd"));
        Field broken = SettingsPage.class.getDeclaredField("shown");
        broken.setAccessible(true);
        broken.set(p, null);
        key(p.row(0), 17);
        check(!p.isOpen() && count(factoryState(p)) == 9 && !p.row(-1).isVisible() && visibleRows(p) == 0,
                "after an error the factory menu is complete");
        check(p.pressed(p.row(0), 17) == false && p.pressed(p.row(0), 15) == false, "after an error keys are the car's");

        // no apps, other terminal, off switch
        AddonScreenFactory g = new AddonScreenFactory(fw);
        mmi(g, 0);
        SettingsPage q = pageOf(g);
        key(q.row(-1), 17);
        check(visibleRows(q) == 1 && text(q, 0).startsWith("No add-ons"), "no apps: says so");
        key(q.row(0), 17);
        key(q.row(0), 15);
        check(!q.isOpen(), "and Back closes");
        AddonScreenFactory rear = new AddonScreenFactory(fw);
        mmi(rear, 1);
        check(pageOf(rear) == null, "rear seat terminal untouched");
        Files.createFile(root.resolve("OFF"));
        AddonScreenFactory off = new AddonScreenFactory(fw);
        check(mmi(off, 0) != null && pageOf(off) == null, "Page off: factory screen");
        check(new de.audi.tghu.settings.hmi.Activator() != null, "activator loads");
        System.out.println("AUDI_HOST_PASS " + checks);
        System.exit(0);
    }
}
