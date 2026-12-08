/* SPDX-License-Identifier: GPL-3.0-or-later. Host test, never installed on the unit. */
package org.mibsettings.vw;

import de.vw.mib.widgets.Button;
import de.vw.mib.widgets.CommonImage;
import de.vw.mib.widgets.Container;
import de.vw.mib.widgets.DropDown;
import de.vw.mib.widgets.DropDownButton;
import de.vw.mib.widgets.InactiveArea;
import de.vw.mib.widgets.ListItem;
import de.vw.mib.widgets.TextArea;
import de.vw.mib.widgets.View;
import de.vw.mib.widgets.WidgetList;
import de.vw.mib.widgets.interfaces.WidgetCloneFactory;
import de.vw.mib.widgets.interfaces.WidgetCloneable;
import de.vw.mib.widgets.models.ContainerModel;
import de.vw.mib.widgets.models.TemplateListModel;
import de.vw.mib.widgets.models.WidgetModel;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

/**
/**
 * Host tests of the VW page with the factory classes (converted lsd.jar of the target firmware) and the patched
 * AbstractViewHandler: the .msd parser and store reader, the read-only rows, paging and the page lifecycle on a widget
 * tree built from real factory widget classes shaped like SMI_SETUP_MAIN.
 * Based on chrzanowy's mhi2-aid-carplay ui/test (GPL-3.0).
 */
public final class TestUi {
    static int checks;
    static Path tmp;

    public static void main(String[] args) throws Exception {
        tmp = Files.createTempDirectory("mset-ui-test");
        UiLog.path = tmp.resolve("ui.log").toString();
        HostRuntime.installServices();
        msdParser();
        sliderWindow();
        pageLifecycle();
        missingDonorKeepsFactory();
        otherViewsUntouched();
        offSwitchAndFailure();
        noAppsDir();
        pageOffSwitch();
        manyApps();
        System.out.println("UI_HOST_PASS " + checks);
    }

    static void check(boolean ok, String what) {
        checks++;
        if (!ok) {
            throw new IllegalStateException("FAIL " + what);
        }
    }

    static String bytes(Path p) throws Exception {
        return Files.exists(p) ? new String(Files.readAllBytes(p), StandardCharsets.ISO_8859_1) : null;
    }

    static void write(Path p, String text) throws Exception {
        Files.createDirectories(p.getParent());
        Files.write(p, text.getBytes(StandardCharsets.UTF_8));
    }

    static final String CONF = "# comment\nGAL_DUALSCREEN_ENABLE=1\n#GAL_PLAYER_DECODER=hw\nGAL_PLAYER_DECODER=sw\n"
            + "GAL_SECONDARY_UI_THEME=7\nGAL_HOOK_LOG_MAX_MB=4\nGAL_VC_CONTEXT=70\n";

    /** apps dir with the cluster-map example pointed at a test store, plus N small apps. */
    static Path appsDir(String name, int extraApps, boolean installed) throws Exception {
        Path root = tmp.resolve(name);
        Path apps = root.resolve("lsd/mibsettings/apps");
        Files.createDirectories(apps);
        Path store = root.resolve("store/gal_dualscreen.conf");
        if (installed) {
            write(store, CONF);
        }
        String msd = new String(Files.readAllBytes(Path.of(System.getProperty("mset.example"))), StandardCharsets.UTF_8)
                .replace("/mnt/app/eso/lib/gal_dualscreen/gal_dualscreen.conf", store.toString());
        write(apps.resolve("mib-cluster-map.msd"), msd);
        for (int i = 0; i < extraApps; i++) {
            write(root.resolve("store/z" + i + ".conf"), "K=1\n");
            write(apps.resolve("z-app" + i + ".msd"), "app z-app" + i + "\n    title \"App " + i + "\"\n    store kv \""
                    + root.resolve("store/z" + i + ".conf") + "\"\n\nswitch K\n    label \"K\"\n    on 1\n    off 0\n");
        }
        write(apps.resolve("broken.msd"), "app Broken Id\n");
        write(apps.resolve("notes.txt"), "not an msd");
        return apps;
    }

    static void msdParser() throws Exception {
        String[] t = Msd.tokens("  label \"Day/night # not a comment\" # comment");
        check(t.length == 2 && t[1].equals("Day/night # not a comment"), "tokens: quotes and comments");
        check(Msd.tokens("   # only a comment").length == 0, "comment line");
        Path apps = appsDir("parser", 0, true);
        Msd.App[] all = Msd.loadAll(apps.toFile());
        check(all.length == 1, "broken.msd and notes.txt skipped: " + all.length);
        Msd.App a = all[0];
        check(a.id.equals("mib-cluster-map") && a.title.equals("Cluster map") && a.installed, "app block");
        check(a.items.size() == 12, "rows (groups and actions not rows): " + a.items.size());
        Msd.Item sw = (Msd.Item) a.items.elementAt(0);
        check(sw.type.equals("switch") && sw.values[0].equals("1") && sw.values[1].equals("0") && sw.names[0].equals("On"),
                "switch values");
        check("sw".equals(a.values.get("GAL_PLAYER_DECODER")), "commented line ignored, last value kept");
        check(readLog().indexOf("MSD_SKIPPED broken.msd") >= 0, "bad file logged");
        Setting theme = new MsdSetting(a, (Msd.Item) a.items.elementAt(1));
        check(theme.current() == -1 && theme.valueText().equals("other: 7"), "unknown value shown as other: " + theme.valueText());
        Setting dec = new MsdSetting(a, (Msd.Item) a.items.elementAt(3));
        check(dec.current() == 0 && dec.valueText().startsWith("Software"), "choice shows its name");
        check(dec.blocked(1) != null, "read-only build: choices blocked");
        boolean threw = false;
        try {
            dec.select(1);
        } catch (Exception expected) {
            threw = true;
        }
        check(threw, "select never saves");
        Setting info = new MsdSetting(a, (Msd.Item) a.items.elementAt(10));
        check(info.valueText().equals("70"), "info row shows the value: " + info.valueText());
        Path missing = appsDir("parser-missing", 0, false);
        Msd.App m = Msd.loadAll(missing.toFile())[0];
        check(!m.installed && new MsdSetting(m, sw).valueText().equals("not installed"), "missing store: not installed");
    }

    static void sliderWindow() {
        Msd.Item s = new Msd.Item();
        s.type = "slider";
        s.min = 1;
        s.max = 10;
        s.step = 1;
        String[] w = MsdSetting.sliderWindow(s, "4");
        check(w.length == 6 && w[0].equals("1") && w[5].equals("10") && java.util.Arrays.asList(w).contains("4"),
                "slider window: " + java.util.Arrays.toString(w));
        w = MsdSetting.sliderWindow(s, "10");
        check(w.length == 6 && w[5].equals("10") && w[4].equals("9"), "slider window at max: " + java.util.Arrays.toString(w));
        s.max = 3;
        check(MsdSetting.sliderWindow(s, "x").length == 3, "short slider: every step");
    }

    static final class Tree {
        View view;
        WidgetList list;
        WidgetCloneFactory factory;
        WidgetCloneable factoryCloned;   // last source the factory clone factory was asked for
        WidgetModel[] viewChildren;
        WidgetModel[] listChildren;
    }

    static TextArea text(String name, int id) {
        TextArea t = new TextArea();
        t.set_name(name);
        t.set_targetId(id);
        return t;
    }

    static CommonImage image(String name, int id, int w, int h) {
        CommonImage i = new CommonImage();
        i.set_name(name);
        i.set_targetId(id);
        i.set_width(w);
        i.set_height(h);
        return i;
    }

    static Tree tree(String viewName, int width, int height, boolean withSelector) {
        Tree t = new Tree();
        View view = new View();
        view.set_name(viewName);
        view.set_targetId(1);
        view.set_width(width);
        view.set_height(height);
        Container headline = new Container();
        headline.set_name("headline");
        headline.set_targetId(SettingsPage.ID_HEADLINE);
        Button back = new Button();
        back.set_name("BackButton");
        headline.setChildren(new WidgetModel[] {text("TextLabel", 501), back});

        WidgetList list = new WidgetList();
        list.set_name("WidgetList");
        list.set_targetId(SettingsPage.ID_SETUP_LIST);
        list.set_height(549);
        t.factory = new WidgetCloneFactory() {
            public WidgetCloneable createWidgetCloneable(WidgetCloneable source) {
                t.factoryCloned = source;
                return null;
            }

            public void destroyWidgetCloneable(WidgetCloneable clone) {
            }
        };
        list.setWidgetCloneFactory(t.factory);

        ListItem plainItem = new ListItem();
        plainItem.set_name("SelectDevice");
        Button plain = new Button();
        plain.set_name("Button");
        plain.set_targetId(SettingsPage.ID_PLAIN_ENTRY);
        plain.setChildren(new WidgetModel[] {image("ScaleImage", 502, 1139, 80), text("TextLabel", 101603979)});
        plainItem.setChildren(new WidgetModel[] {plain});

        WidgetList options = new WidgetList();
        options.set_name("DropDownList");
        ListItem optionItem = new ListItem();
        Button option = new Button();
        option.setChildren(new WidgetModel[] {text("RowLabel", 503)});
        optionItem.setChildren(new WidgetModel[] {option});
        options.setChildren(new WidgetModel[] {optionItem});
        DropDown dropDown = new DropDown();
        dropDown.set_name("DropDown");
        dropDown.set_dropDownListRef(options);
        // on the unit the skin supplies these (cloneTree copies them); fewer than 5 skips the arrow adjustment
        dropDown.set_compositeBackgroundImages(new de.vw.mib.graphics.image.Image[0]);
        dropDown.setChildren(new WidgetModel[] {options});
        InactiveArea touch = new InactiveArea();
        touch.set_name("InactiveArea");

        ListItem selectorItem = new ListItem();
        DropDownButton selector = new DropDownButton();
        selector.set_name("DropDownButton");
        selector.set_targetId(withSelector ? SettingsPage.ID_SELECTOR : 999);
        Container arrow = new Container();
        arrow.set_name("ArrowGlowContainer");
        selector.setChildren(new WidgetModel[] {image("ScaleImage", 504, 1139, 80), text("TextLabel", 505),
            text("CurrentConnectiontype", 506), arrow, image("Separator", 507, 2, 80)});
        selector.set_dropDownRef(dropDown);
        selector.set_inactiveAreaRef(touch);
        selectorItem.setChildren(new WidgetModel[] {selector});
        list.setChildren(new WidgetModel[] {plainItem, selectorItem});

        Container popup = new Container();
        popup.set_name("MirrorlinkNotificationPopup");
        popup.setChildren(new WidgetModel[] {image("ScaleImage", SettingsPage.ID_GREY_BAR, 1139, 80)});
        view.setChildren(new WidgetModel[] {image("BackgroundImage", SettingsPage.ID_BACKGROUND, 1280, 640), headline,
            image("Frame", SettingsPage.ID_FRAME, 1280, 16), list, dropDown, touch, popup});
        t.view = view;
        t.list = list;
        t.viewChildren = view.getChildren();
        t.listChildren = list.getChildren();
        return t;
    }


    static void hookEnv(String name, int extraApps) throws Exception {
        MenuHook.resetForTest();
        MenuHook.appsDir = appsDir(name, extraApps, true).toString();
        MenuHook.offSwitch = tmp.resolve(name + "-ui-off").toString();
    }

    static void hookEnv(String name) throws Exception {
        hookEnv(name, 0);
    }

    /** As the factory: setup() then init(false); lifecycle CREATED -> INITIALIZED. */
    static void start(Object handler) throws Exception {
        HostRuntime.call(handler, "setup");
        HostRuntime.init(handler);
    }

    static void factoryState(Tree t, String what) {
        check(t.view.getChildren() == t.viewChildren || Arrays.equals(t.view.getChildren(), t.viewChildren),
                what + ": view children are the factory ones");
        check(Arrays.equals(t.list.getChildren(), t.listChildren), what + ": list children are the factory ones");
        check(((TemplateListModel) t.list).getWidgetCloneFactory() == t.factory, what + ": factory clone factory");
    }


    static void pageLifecycle() throws Exception {
        hookEnv("page", 5);
        Tree t = tree("SMI_SETUP_MAIN", 1280, 640, true);
        Object handler = HostRuntime.createdHandler(t.view);
        start(handler);
        check(MenuHook.attachedCount() == 1, "attached at the start of init(), before View.init");
        SettingsPage page = MenuHook.pageOf((de.vw.mib.view.internal.AbstractViewHandler) handler);
        WidgetModel[] vc = t.view.getChildren();
        check(vc.length == t.viewChildren.length + 2, "view gets page and popup");
        WidgetModel[] lc = t.list.getChildren();
        check(lc.length == 3 && lc[2] == page.entry(), "our entry appended last, factory entries kept");
        WidgetCloneFactory cf = ((TemplateListModel) t.list).getWidgetCloneFactory();
        int listenersBefore = page.listenerCount();
        WidgetCloneable clone = cf.createWidgetCloneable((WidgetCloneable) page.entry());
        check(clone != null && page.listenerCount() == listenersBefore + 1, "entry clone with listener");
        cf.destroyWidgetCloneable(clone);
        check(page.listenerCount() == listenersBefore, "destroyed clone drops its listener");
        HostRuntime.call(handler, "activate");
        check(!page.isPageVisible() && !page.isPopupVisible(), "activate: factory list shown");

        // 6 apps: one list, no parts, nothing to scroll
        page.action(SettingsPage.ACTION_OPEN);
        check(page.isPageVisible() && page.rowValue(0).equals("12 settings"), "app list, first app: " + page.rowValue(0));
        check(page.rowCount() == 6 && page.rowValue(5).equals("1 settings"), "all 6 apps in one list: " + page.rowCount());
        check(page.scrollLimit() <= 91, "6 rows: (almost) no scrolling: " + page.scrollLimit());
        // open the cluster map app: all 12 settings in one list that scrolls
        page.action(SettingsPage.ACTION_ROW);
        check(page.rowValue(0).equals("On") && page.rowCount() == 12, "app page, one list: " + page.rowCount());
        check(page.rowValue(11).length() > 0 && !page.rowValue(11).startsWith("Part"), "last setting, no More row");
        int limit = page.scrollLimit();
        check(limit >= 6 * 91 && limit <= 8 * 91, "12 rows scroll by about 7 rows: " + limit + " " + page.scrollInfo());
        check(page.noteText().equals(MsdSetting.READ_ONLY), "read-only note: " + page.noteText());
        page.action(SettingsPage.ACTION_ROW + 1);
        check(page.isPopupVisible(), "row opens the choices");
        page.action(SettingsPage.ACTION_CHOICE + 2);
        check(!page.isPopupVisible() && page.noteText().equals(MsdSetting.READ_ONLY), "choice refused, note shown");
        check(bytes(Path.of(MenuHook.appsDir).getParent().getParent().getParent().resolve("store/gal_dualscreen.conf"))
                .equals(CONF), "store unchanged");
        page.action(SettingsPage.ACTION_ROW + 1);
        page.action(SettingsPage.ACTION_CHOICE + 5);
        check(page.isPopupVisible(), "unused option slot ignored");
        page.action(SettingsPage.ACTION_DISMISS);
        check(!page.isPopupVisible(), "dismiss");
        page.action(12345);
        page.action(SettingsPage.ACTION_BACK);
        check(page.isPageVisible() && page.rowValue(0).equals("12 settings"), "back: up to the app list");
        page.action(SettingsPage.ACTION_BACK);
        check(!page.isPageVisible(), "back again closes the page");
        HostRuntime.setLifeCycle(handler, 3);
        HostRuntime.call(handler, "activate");
        check(!page.isPageVisible(), "re-activate hides the page");

        HostRuntime.setLifeCycle(handler, 3);
        HostRuntime.call(handler, "deinit");
        check(MenuHook.attachedCount() == 0 && !page.isAttached(), "deinit detaches");
        factoryState(t, "after deinit");
        check(t.view.getChildren() == t.viewChildren, "exact factory view array back");
        HostRuntime.setLifeCycle(handler, 2);
        HostRuntime.init(handler);
        check(MenuHook.attachedCount() == 1, "deinit -> init without setup: attached again");
        HostRuntime.call(handler, "activate");
        HostRuntime.call(handler, "deactivate");
        HostRuntime.call(handler, "deinit");
        factoryState(t, "after the second deinit");
        HostRuntime.setLifeCycle(handler, 1);
        HostRuntime.call(handler, "destroy");
        factoryState(t, "after destroy");
        check(readLog().indexOf("PAGE_DETACHED failures=0") >= 0, "clean detach logged");
    }

    static void pageOffSwitch() throws Exception {
        hookEnv("pageoff");
        Path off = Path.of(MenuHook.appsDir).getParent().resolve("OFF");
        Tree t = tree("SMI_SETUP_MAIN", 1280, 640, true);
        start(HostRuntime.createdHandler(t.view));
        check(MenuHook.attachedCount() == 1, "no OFF file: page attached");
        Files.write(off, new byte[0]);
        hookEnv("pageoff");
        Tree u = tree("SMI_SETUP_MAIN", 1280, 640, true);
        start(HostRuntime.createdHandler(u.view));
        check(MenuHook.attachedCount() == 0, "green menu Page off keeps the view factory");
        factoryState(u, "page off");
        check(readLog().indexOf("PAGE_OFF set in the green menu") >= 0, "page off logged");
        Files.delete(off);
        MenuHook.resetForTest();
    }

    static void manyApps() throws Exception {
        hookEnv("many", 30);
        Tree t = tree("SMI_SETUP_MAIN", 1280, 640, true);
        Object handler = HostRuntime.createdHandler(t.view);
        start(handler);
        SettingsPage page = MenuHook.pageOf((de.vw.mib.view.internal.AbstractViewHandler) handler);
        page.action(SettingsPage.ACTION_OPEN);
        check(page.rowCount() == 24 && page.rowValue(23).equals("Part 1 of 2"), "past 24 rows: More last: " + page.rowCount());
        page.action(SettingsPage.ACTION_ROW + 23);
        check(page.rowValue(23 - 23).length() > 0 && page.rowValue(page.rowCount() - 1).equals("Part 2 of 2"), "second part");
        page.action(SettingsPage.ACTION_ROW + page.rowCount() - 1);
        check(page.rowValue(0).equals("12 settings"), "More wraps to the first part");
        MenuHook.resetForTest();
    }

    static void noAppsDir() throws Exception {
        MenuHook.resetForTest();
        MenuHook.appsDir = tmp.resolve("nowhere/apps").toString();
        MenuHook.offSwitch = tmp.resolve("noapps-ui-off").toString();
        Tree t = tree("SMI_SETUP_MAIN", 1280, 640, true);
        start(HostRuntime.createdHandler(t.view));
        check(MenuHook.attachedCount() == 0, "no apps folder: view stays factory");
        factoryState(t, "no apps folder");
        check(readLog().indexOf("NO_APPS_DIR") >= 0, "reason logged");
        MenuHook.resetForTest();
    }

    static void missingDonorKeepsFactory() throws Exception {
        hookEnv("missing");
        Tree t = tree("SMI_SETUP_MAIN", 1280, 640, false);
        Object handler = HostRuntime.createdHandler(t.view);
        start(handler);
        check(MenuHook.attachedCount() == 0, "no attach without the selector donor");
        factoryState(t, "missing donor");
        check(t.view.getChildren() == t.viewChildren, "view array not even replaced");
        check(readLog().indexOf("Missing stock template 40267630") >= 0, "reason logged");
        HostRuntime.setLifeCycle(handler, 3);
        HostRuntime.call(handler, "activate");
        HostRuntime.setLifeCycle(handler, 3);
        HostRuntime.call(handler, "deinit");
        factoryState(t, "missing donor after lifecycle");

        hookEnv("canvas");
        Tree small = tree("SMI_SETUP_MAIN", 800, 480, true);
        handler = HostRuntime.createdHandler(small.view);
        start(handler);
        check(MenuHook.attachedCount() == 0, "800x480 canvas refused");
        factoryState(small, "800x480");
    }

    static void otherViewsUntouched() throws Exception {
        hookEnv("other");
        Tree t = tree("SYSTEM_SETUP_UNITS", 1280, 640, true);
        Object handler = HostRuntime.createdHandler(t.view);
        start(handler);
        check(MenuHook.attachedCount() == 0, "other view not attached");
        factoryState(t, "other view");
        HostRuntime.setLifeCycle(handler, 3);
        HostRuntime.call(handler, "activate");
        HostRuntime.fatal(handler, new IllegalStateException("not ours"));
        check(!new File(MenuHook.offSwitch).exists(), "failure of another view does not switch us off");
    }

    static void offSwitchAndFailure() throws Exception {
        hookEnv("off");
        Files.write(Path.of(MenuHook.offSwitch), new byte[0]);
        Tree t = tree("SMI_SETUP_MAIN", 1280, 640, true);
        Object handler = HostRuntime.createdHandler(t.view);
        start(handler);
        check(MenuHook.attachedCount() == 0, "off switch keeps the view factory");
        factoryState(t, "off switch");

        hookEnv("failure");
        Tree a = tree("SMI_SETUP_MAIN", 1280, 640, true);
        Object h1 = HostRuntime.createdHandler(a.view);
        start(h1);
        check(MenuHook.attachedCount() == 1, "attached before the failure");
        HostRuntime.call(h1, "activate");
        SettingsPage p1 = MenuHook.pageOf((de.vw.mib.view.internal.AbstractViewHandler) h1);
        // an entry clone alive (the list scrolled), then a lifecycle error: the factory fatalError only logs and goes on
        WidgetCloneFactory cf = ((TemplateListModel) a.list).getWidgetCloneFactory();
        int listeners = p1.listenerCount();
        WidgetCloneable alive = cf.createWidgetCloneable((WidgetCloneable) p1.entry());
        check(p1.listenerCount() == listeners + 1, "entry clone alive before the failure");
        HostRuntime.fatal(h1, new IllegalStateException("lifecycle error in our view"));
        check(new File(MenuHook.offSwitch).exists(), "failure sets the off switch");
        check(MenuHook.attachedCount() == 1 && p1.isAttached(), "failure leaves the page in the tree until deinit");
        check(((TemplateListModel) a.list).getWidgetCloneFactory() == cf, "our clone factory stays for the factory teardown");
        check(readLog().indexOf("lifecycle error in our view") >= 0, "stack logged");
        // the factory teardown destroys the clone through the list's clone factory: still ours, no NPE on clone data
        cf.destroyWidgetCloneable(alive);
        check(p1.listenerCount() == listeners, "clone destroyed by our factory after the failure");
        HostRuntime.setLifeCycle(h1, 3);
        HostRuntime.call(h1, "deinit");
        check(MenuHook.attachedCount() == 0 && !p1.isAttached(), "end-of-deinit hook detaches after the failure");
        factoryState(a, "detached after failure");
        check(readLog().lastIndexOf("PAGE_DETACHED failures=0") > readLog().indexOf("lifecycle error in our view"),
                "clean detach after the failure");
        HostRuntime.setLifeCycle(h1, 1);
        HostRuntime.call(h1, "destroy");
        factoryState(a, "after destroy");
        Tree b = tree("SMI_SETUP_MAIN", 1280, 640, true);
        Object h2 = HostRuntime.createdHandler(b.view);
        start(h2);
        check(MenuHook.attachedCount() == 0, "no new page after a failure");
        factoryState(b, "after failure");
        MenuHook.resetForTest();

        // our entry clone fails (any Throwable): the list gets a factory clone of the factory entry, nothing thrown
        hookEnv("clonefail");
        Tree c = tree("SMI_SETUP_MAIN", 1280, 640, true);
        Object h3 = HostRuntime.createdHandler(c.view);
        start(h3);
        SettingsPage p3 = MenuHook.pageOf((de.vw.mib.view.internal.AbstractViewHandler) h3);
        WidgetCloneFactory cf3 = ((TemplateListModel) c.list).getWidgetCloneFactory();
        int before = p3.listenerCount();
        SettingsPage.failCloneForTest = true;
        WidgetCloneable fallback;
        try {
            fallback = cf3.createWidgetCloneable((WidgetCloneable) p3.entry());
        } finally {
            SettingsPage.failCloneForTest = false;
        }
        check(c.factoryCloned != null && c.factoryCloned != p3.entry() && Arrays.asList(c.listChildren).contains(c.factoryCloned)
                && p3.listenerCount() == before, "clone failure: the factory clones the factory entry instead");
        check(new File(MenuHook.offSwitch).exists() && readLog().indexOf("ENTRY_CLONE_FAILED") >= 0, "clone failure: off switch, logged");
        cf3.destroyWidgetCloneable(fallback);
        HostRuntime.setLifeCycle(h3, 3);
        HostRuntime.call(h3, "deinit");
        factoryState(c, "after a clone failure");
        Tree d = tree("SMI_SETUP_MAIN", 1280, 640, true);
        start(HostRuntime.createdHandler(d.view));
        check(MenuHook.attachedCount() == 0, "no page after a clone failure");
        MenuHook.resetForTest();
    }

    // ---------------------------------------------------------------- Changes: Save (= GEM 5. Confirm)


    static String readLog() throws Exception {
        String s = bytes(Path.of(UiLog.path));
        return s == null ? "" : s;
    }
}
