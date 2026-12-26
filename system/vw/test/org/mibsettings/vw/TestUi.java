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
        hostShell();
        Saver.inlineForTest = true;
        Screens.inlineForTest = true;
        golf();
        msdParser();
        sliderWindow();
        pageLifecycle();
        seatCanvas();
        missingDonorKeepsFactory();
        otherViewsUntouched();
        offSwitchAndFailure();
        noAppsDir();
        pageOffSwitch();
        manyApps();
        homeTile();
        realDesktop();
        tileIcon();
        System.out.println("UI_HOST_PASS " + checks);
    }

    /**
     * The setter's shell on this computer: the real mset.sh, but with a "sync" that does nothing (it flushes every
     * disk here: 11 s during a backup, longer than a save may take) and its lock and log in the test's own folder,
     * so that builds can run side by side. Saver gives the script a fixed environment, so it is set here.
     */
    static void hostShell() throws Exception {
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

    static String labels(Pages p) {
        StringBuilder out = new StringBuilder();
        for (Setting r : p.rows()) out.append(out.length() == 0 ? "" : "|").append(r.label());
        return out.toString();
    }

    /** The owner's car: the A6/A7-only groups are hidden. */
    static void golf() throws Exception {
        Path v = tmp.resolve("version.txt");
        write(v, "Current train = 'MHI2_ER_VWG13_P4521_2'\n");
        Msd.trainFile = v.toString();
        Msd.resetTrainForTest();
    }

    /** APP.idx next to the .msd, as the installer puts it (tools/msd.py), and the setter beside apps/. */
    static void installSetter(Path apps) throws Exception {
        String repo = System.getProperty("mset.repo");
        Process p = new ProcessBuilder("python3", "-I", repo + "/tools/msd.py",
                apps.resolve("mib-cluster-map.msd").toString(), apps.toString()).redirectErrorStream(true).start();
        p.getInputStream().readAllBytes();
        check(p.waitFor() == 0, "index written");
        Files.copy(Path.of(repo, "core/sh/mset.sh"), apps.getParent().resolve("mset.sh"));
        Saver.mset = apps.getParent().resolve("mset.sh").toString();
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
            + "GAL_SECONDARY_UI_THEME=7\nGAL_HOOK_LOG_MAX_MB=4\nGAL_SECONDARY_DPI=138\nCLUSTERMAP_CARPLAY=1\n";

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
                .replace("/mnt/app/eso/lib/gal_dualscreen/gal_dualscreen.conf", store.toString())
                .replace("/mnt/app/eso/lib/gal_dualscreen/gal_dualscreen.owner.conf",
                        root.resolve("store/owner.conf").toString())
                .replace("    remount  \"/mnt/app\"\n", "");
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

    static Msd.Item item(Msd.App a, String key) {
        for (int i = 0; i < a.items.size(); i++) {
            Msd.Item it = (Msd.Item) a.items.elementAt(i);
            if (it.key.equals(key)) {
                return it;
            }
        }
        throw new IllegalStateException("FAIL no row " + key);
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
        check(a.items.size() == 41, "rows for this Golf (A6/A7 groups left out, actions as rows): " + a.items.size());
        check(a.groups.size() == 5 && a.groups.elementAt(0).equals("Android Auto") && a.groups.elementAt(1).equals("CarPlay")
                && a.groups.elementAt(4).equals("Help"), "groups for this car: " + a.groups);
        check(((Msd.Item) a.items.elementAt(5)).key.equals("GAL_PLAYER_DECODER"), "file order kept");
        check(readLog().indexOf("FACTS_MISSING mib-cluster-map CLUSTERMAP_HAS") >= 0,
                "no facts line (an older install): every row shown, logged");
        Msd.Item sw = (Msd.Item) a.items.elementAt(0);
        check(sw.type.equals("switch") && sw.values[0].equals("1") && sw.values[1].equals("0") && sw.names[0].equals("On"),
                "switch values");
        check("sw".equals(a.values.get("GAL_PLAYER_DECODER")), "commented line ignored, last value kept");
        check(readLog().indexOf("MSD_SKIPPED broken.msd") >= 0, "bad file logged");
        Setting theme = new MsdSetting(a, item(a, "GAL_SECONDARY_UI_THEME"));
        check(theme.current() == -1 && theme.valueText().equals("other: 7"), "unknown value shown as other: " + theme.valueText());
        Setting dec = new MsdSetting(a, item(a, "GAL_PLAYER_DECODER"));
        check(dec.current() == 0 && dec.valueText().startsWith("Software"), "choice shows its name");
        Saver.mset = null;
        check(MsdSetting.NO_SETTER.equals(dec.blocked(1)), "no setter installed: values only");
        boolean threw = false;
        try {
            dec.select(1);
        } catch (Exception expected) {
            threw = true;
        }
        check(threw, "select without a setter never saves");
        // an app may still have install-time and info rows; the cluster map has none
        for (int i = 0; i < a.items.size(); i++) {
            Msd.Item it = (Msd.Item) a.items.elementAt(i);
            check(!it.apply.equals("install") && !it.type.equals("info"), "works from the page: " + it.key);
        }
        Msd.Item own = new Msd.Item();
        own.type = "switch";
        own.key = "CLUSTERMAP_CARPLAY";
        own.values = new String[] {"1", "0"};
        own.names = new String[] {"On", "Off"};
        own.apply = "install";
        check(MsdSetting.INSTALL_TIME.equals(new MsdSetting(a, own).blocked(0)), "install-time setting: set on the card");
        check(item(a, "CLUSTERMAP_CARPLAY").writer.endsWith("/apply_setting.sh") && item(a, "GAL_SECONDARY_DPI").writer == null,
                "the app's own setter is read");
        Msd.Item inf = new Msd.Item();
        inf.type = "info";
        inf.key = "GAL_SECONDARY_DPI";
        Setting info = new MsdSetting(a, inf);
        MsdSetting dpi = new MsdSetting(a, item(a, "GAL_SECONDARY_DPI"));
        check(dpi.valueText().equals("138") && dpi.count() == 5 && dpi.choice(0).equals("128") && dpi.current() == 2
                && dpi.choice(2).equals("138") && dpi.choice(4).equals("148"), "a number: shown as it is, one and ten steps around it");
        // an action is a row with one choice; without a setter it says so
        MsdSetting restart = new MsdSetting(a, item(a, "restart"));
        check(restart.isAction() && restart.count() == 1 && restart.current() == 0 && restart.valueText().equals("Start")
                && MsdSetting.NO_SETTER.equals(restart.readOnlyReason()), "action row: " + restart.valueText());
        // fits: only the picture sizes the installer listed, plus the stored one
        Msd.Item pic = item(a, "CLUSTERMAP_PICTURE");
        String[][] f = MsdSetting.fitting(pic, "std 720p", "full");
        check(f[0].length == 3 && f[0][0].equals("std") && f[0][1].equals("full") && f[0][2].equals("720p")
                && f[1][2].equals("Sharpest, 720p"), "fits: listed values and the stored one, in order");
        check(MsdSetting.fitting(pic, null, null)[0].length == 4, "fits: every value when the list is missing");
        check(MsdSetting.fitting(pic, "1080p", null)[0].length == 1, "fits: one value");
        check(new MsdSetting(a, pic).count() == 4, "fits: no list in this store, every size offered");
        check(info.valueText().equals("138"), "info row shows the value: " + info.valueText());
        // an A6/A7: its groups show
        Path v = tmp.resolve("version-a6.txt");
        write(v, "Current train = 'MHI2_ER_AU57x_P0901_1'\n");
        Msd.trainFile = v.toString();
        Msd.resetTrainForTest();
        Msd.App a6 = Msd.loadAll(apps.toFile())[0];
        check(a6.items.size() == 67 && a6.groups.size() == 7, "A6/A7: every group: " + a6.items.size());
        // its own groups sit behind one row, on the car they are for
        Pages tree = new Pages(apps.toFile());
        tree.reload();
        tree.follow(tree.rows()[0]);
        check(labels(tree).equals("Android Auto|CarPlay|Android Auto: size and position|CarPlay: size and position|"
                + "Model specific|Help"), "A6/A7: first level: " + labels(tree));
        check(tree.rows()[4].valueText().equals("26 settings"), "all below it counted: " + tree.rows()[4].valueText());
        tree.follow(tree.rows()[4]);
        check(labels(tree).equals("Audi A6 / A7 C7.5") && tree.title().equals("Model specific"), labels(tree));
        tree.follow(tree.rows()[0]);
        check(labels(tree).equals("Keys|Media and calls") && tree.title().equals("Audi A6 / A7 C7.5"), labels(tree));
        tree.follow(tree.rows()[1]);
        check(tree.rows().length == 13 && tree.title().equals("Media and calls"), "its settings: " + tree.rows().length);
        tree.refresh();
        check(tree.rows().length == 13, "a save keeps the place");
        check(tree.back() && labels(tree).equals("Keys|Media and calls"), "Back: the car");
        check(tree.back() && labels(tree).equals("Audi A6 / A7 C7.5"), "Back: Model specific");
        check(tree.back() && tree.rows().length == 6, "Back: the groups");
        check(tree.back() && !tree.back(), "Back: the apps, then out");
        check(Msd.matches("*_AU57x_*", "MHI2_ER_AU57x_P0901_1") && !Msd.matches("*_AU57x_*", "MHI2_ER_VWG13_P4521_2")
                && Msd.matches("MHI2_*", "MHI2_") && !Msd.matches("MHI2", "MHI2_X"), "train patterns");
        Msd.trainFile = tmp.resolve("no-such-file").toString();
        Msd.resetTrainForTest();
        check(Msd.loadAll(apps.toFile())[0].items.size() == 67, "train unknown: every setting shown");
        // facts: the installer found the arrows jar works here, nothing else; rows needing more are hidden
        Path factsStore = apps.getParent().getParent().getParent().resolve("store/gal_dualscreen.conf");
        String conf = new String(Files.readAllBytes(factsStore), StandardCharsets.UTF_8);
        write(factsStore, conf + "CLUSTERMAP_HAS=arrows\n");
        Msd.App few = Msd.loadAll(apps.toFile())[0];
        check(few.items.size() == 49 && item(few, "CLUSTERMAP_KEEP_ARROWS").key.length() > 0,
                "facts: CarPlay, decoder, route map and the 3 view insets hidden, arrows kept: " + few.items.size());
        boolean gone = true;
        for (int i = 0; i < few.items.size(); i++) {
            String k = ((Msd.Item) few.items.elementAt(i)).key;
            gone &= !k.equals("GAL_PLAYER_DECODER") && !k.equals("CLUSTERMAP_CARPLAY") && !k.startsWith("view");
        }
        check(gone && readLog().indexOf("FACTS mib-cluster-map hidden=18") >= 0, "facts: the right rows, logged");
        write(factsStore, conf + "CLUSTERMAP_HAS=hwdecode arrows carplay insets routefix\n");
        check(Msd.loadAll(apps.toFile())[0].items.size() == 67, "facts: every word, every row");
        write(factsStore, conf + "CLUSTERMAP_HAS=\n");
        check(Msd.loadAll(apps.toFile())[0].items.size() == 48, "facts: an empty line hides every row that needs a word");
        write(factsStore, conf);
        golf();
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
        check(java.util.Arrays.asList(w).equals(java.util.Arrays.asList("1", "3", "4", "5", "10")),
                "slider: one and ten steps either way: " + java.util.Arrays.toString(w));
        w = MsdSetting.sliderWindow(s, "10");
        check(java.util.Arrays.asList(w).equals(java.util.Arrays.asList("1", "9", "10")), "slider at max: "
                + java.util.Arrays.toString(w));
        w = MsdSetting.sliderWindow(s, null);
        check(java.util.Arrays.asList(w).equals(java.util.Arrays.asList("1", "2", "10")), "slider not set: starts at min");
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

    /** Fixture sizes are the 1280x640 skin's; a smaller skin draws the same widgets scaled. */
    static int fx(int v, int width) {
        return v * width / 1280;
    }

    static Tree tree(String viewName, int width, int height, boolean withSelector) {
        final int w = width;
        final int h = height;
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
        list.set_targetId(47234883);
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
        plain.setChildren(new WidgetModel[] {image("ScaleImage", 502, fx(1139, w), fx(80, w)), text("TextLabel", 101603979)});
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
        selector.setChildren(new WidgetModel[] {image("ScaleImage", 504, fx(1139, w), fx(80, w)), text("TextLabel", 505),
            text("CurrentConnectiontype", 506), arrow, image("Separator", 507, 2, fx(80, w))});
        selector.set_dropDownRef(dropDown);
        selector.set_inactiveAreaRef(touch);
        selectorItem.setChildren(new WidgetModel[] {selector});
        list.setChildren(new WidgetModel[] {plainItem, selectorItem});

        Container popup = new Container();
        popup.set_name("MirrorlinkNotificationPopup");
        popup.setChildren(new WidgetModel[] {image("ScaleImage", SettingsPage.ID_GREY_BAR, fx(1139, w), fx(80, w))});
        view.setChildren(new WidgetModel[] {image("BackgroundImage", SettingsPage.ID_BACKGROUND, w, h), headline,
            image("Frame", SettingsPage.ID_FRAME, w, 16 * h / 640), list, dropDown, touch, popup});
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
        OwnView.adoptForTest(handler);
        startStock(handler);
    }

    /** The same for a screen the factory made itself. */
    static void startStock(Object handler) throws Exception {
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
        check(Arrays.equals(t.list.getChildren(), t.listChildren)
                && ((TemplateListModel) t.list).getWidgetCloneFactory() == t.factory, "the copied list is left alone");
        check(page.isPageVisible() && !page.isPopupVisible(), "page up right after init, before activate");
        HostRuntime.call(handler, "activate");
        check(page.isPageVisible() && !page.isPopupVisible(), "activate: page stays");

        // 6 apps: one list, no parts, nothing to scroll
        installSetter(Path.of(MenuHook.appsDir));
        check(page.isPageVisible() && page.rowValue(0).equals("41 settings"), "app list, first app: " + page.rowValue(0));
        check(page.rowCount() == 6 && page.rowValue(5).equals("1 setting"), "all 6 apps in one list: " + page.rowCount());
        check(page.scrollLimit() <= 91, "6 rows: (almost) no scrolling: " + page.scrollLimit());
        // the cluster map app: its groups for this car
        page.action(SettingsPage.ACTION_ROW);
        check(page.rowCount() == 5 && page.rowValue(0).equals("15 settings") && page.rowValue(1).equals("7 settings"),
                "groups: " + page.rowCount());
        // Android Auto: eleven rows, then Advanced (the priority cap and the view insets)
        page.action(SettingsPage.ACTION_ROW);
        check(page.rowCount() == 12 && page.rowValue(0).equals("On") && page.rowValue(1).equals("other: 7")
                && page.rowValue(3).equals("Start") && page.rowValue(11).equals("4 settings"),
                "Android Auto group: " + page.rowValue(1));
        // save: Day/night -> Always dark, through the installed mset.sh
        page.action(SettingsPage.ACTION_ROW + 1);
        check(page.isPopupVisible(), "row opens the choices");
        page.action(SettingsPage.ACTION_CHOICE + 2);
        check(!page.isPopupVisible() && page.noteText().equals(MsdSetting.SAVING), "saving shown: " + page.noteText());
        Saver.awaitForTest();
        Saver.runPendingForTest();
        Path storeDir = Path.of(MenuHook.appsDir).getParent().getParent().getParent().resolve("store");
        check(bytes(storeDir.resolve("gal_dualscreen.conf")).indexOf("GAL_SECONDARY_UI_THEME=2\n") >= 0, "saved in the store");
        check(bytes(storeDir.resolve("owner.conf")).indexOf("GAL_SECONDARY_UI_THEME=2") >= 0, "remembered for the next install");
        check(page.noteText().startsWith("Saved. Reconnect the phone") && page.rowValue(1).equals("Always dark"),
                "saved and shown: " + page.noteText() + " / " + page.rowValue(1));
        // the restart button runs the app's action through mset.sh run; on the host its script isn't there
        page.action(SettingsPage.ACTION_ROW + 3);
        check(page.isPopupVisible(), "restart row opens its one choice");
        page.action(SettingsPage.ACTION_CHOICE);
        check(page.noteText().equals(MsdSetting.RUNNING), "running shown: " + page.noteText());
        Saver.awaitForTest();
        Saver.runPendingForTest();
        check(page.noteText().startsWith("Not done: restart: ") && page.noteText().indexOf("missing") > 0,
                "action result shown: " + page.noteText());
        // the start picture is read by the player at each connection: can be changed
        page.action(SettingsPage.ACTION_ROW + 2);
        check(page.isPopupVisible(), "start picture can be changed here");
        page.action(SettingsPage.ACTION_DISMISS);
        page.action(SettingsPage.ACTION_ROW + 1);
        page.action(SettingsPage.ACTION_CHOICE + 5);
        check(page.isPopupVisible(), "unused option slot ignored");
        page.action(SettingsPage.ACTION_DISMISS);
        check(!page.isPopupVisible(), "dismiss");
        page.action(SettingsPage.ACTION_BACK);
        check(page.rowCount() == 5, "back: up to the groups");
        // CarPlay map: changed by the app's own setter; on the host it isn't there, and nothing is written
        page.action(SettingsPage.ACTION_ROW + 1);
        String before = bytes(storeDir.resolve("gal_dualscreen.conf"));
        page.action(SettingsPage.ACTION_ROW);
        check(page.isPopupVisible() && page.rowValue(0).equals("On"), "CarPlay map can be changed here");
        page.action(SettingsPage.ACTION_CHOICE + 1);
        check(page.noteText().equals(MsdSetting.APPLYING), "says it can take a while: " + page.noteText());
        Saver.awaitForTest();
        Saver.runPendingForTest();
        check(page.noteText().indexOf("writer") > 0 && page.rowValue(0).equals("On")
                && bytes(storeDir.resolve("gal_dualscreen.conf")).equals(before), "refused, nothing written: " + page.noteText());
        // Help: five normal rows then "Advanced"
        page.action(SettingsPage.ACTION_BACK);
        page.action(SettingsPage.ACTION_ROW + 4);
        check(page.rowCount() == 6 && page.rowValue(5).equals("2 settings"), "Help: Advanced row last: " + page.rowCount());
        page.action(SettingsPage.ACTION_ROW + 5);
        check(page.rowCount() == 2 && page.rowValue(0).equals("4"), "advanced rows: " + page.rowValue(0));
        page.action(SettingsPage.ACTION_BACK);
        page.action(SettingsPage.ACTION_BACK);
        page.action(12345);
        page.action(SettingsPage.ACTION_BACK);
        check(page.isPageVisible() && page.rowValue(0).equals("41 settings"), "back: up to the app list");
        page.action(SettingsPage.ACTION_BACK);
        check(page.isPageVisible(), "back on the first level: up until HOME has taken over");
        page.action(SettingsPage.ACTION_ROW);
        HostRuntime.setLifeCycle(handler, 3);
        HostRuntime.call(handler, "activate");
        check(page.isPageVisible() && page.rowCount() == 5, "covered and shown again: same level");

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
        check(page.rowCount() == 24 && page.rowValue(23).equals("Part 1 of 2"), "past 24 rows: More last: " + page.rowCount());
        page.action(SettingsPage.ACTION_ROW + 23);
        check(page.rowValue(23 - 23).length() > 0 && page.rowValue(page.rowCount() - 1).equals("Part 2 of 2"), "second part");
        page.action(SettingsPage.ACTION_ROW + page.rowCount() - 1);
        check(page.rowValue(0).equals("41 settings"), "More wraps to the first part");
        MenuHook.resetForTest();
    }

    /** HOME grid as on P4521 (Sgm 33077553, list 99828432): tiles with a background, an icon and a label. */
    static void homeTile() throws Exception {
        hookEnv("home");
        View view = new View();
        view.set_name("Sgm");
        view.set_targetId(HomeTile.VIEW_ID);
        view.set_width(1280);
        view.set_height(640);
        WidgetList grid = new WidgetList();
        grid.set_targetId(HomeTile.LIST_ID);
        final int[] stock = new int[3];
        WidgetCloneFactory factory = new WidgetCloneFactory() {
            public WidgetCloneable createWidgetCloneable(WidgetCloneable source) {
                stock[0]++;
                return null;
            }

            public void destroyWidgetCloneable(WidgetCloneable clone) {
                stock[1]++;
            }
        };
        de.vw.mib.widgets.list.ListItemTransfer transfer = new de.vw.mib.widgets.list.ListItemTransfer() {
            public boolean transferData(de.vw.mib.widgets.models.ListItemModel item, int a, int b) {
                stock[2]++;
                return true;
            }
        };
        grid.setWidgetCloneFactory(factory);
        grid.setListItemTransfer(transfer);
        WidgetModel[] tiles = new WidgetModel[3];
        for (int i = 0; i < 3; i++) {
            ListItem tile = new ListItem();
            tile.set_width(235);
            tile.set_height(154);
            Button b = new Button();
            b.set_width(235);
            b.set_height(154);
            b.setChildren(new WidgetModel[] {image("Background", 700 + i, 235, 154), image("Icon", 710 + i, 96, 96),
                text("Label", 720 + i)});
            tile.setChildren(new WidgetModel[] {b});
            tiles[i] = tile;
        }
        grid.setChildren(tiles);
        view.setChildren(new WidgetModel[] {grid});
        Object handler = HostRuntime.createdHandler(view);
        start(handler);
        HomeTile t = MenuHook.tileOf((de.vw.mib.view.internal.AbstractViewHandler) handler);
        check(t != null && t.isAttached(), "HOME tile attached");
        WidgetModel[] now = grid.getChildren();
        check(now.length == 4 && now[3] == t.tile() && now[0] == tiles[0], "tile appended last, stock tiles kept");
        check(SettingsPage.find(t.tile(), "MSET_TILE_ICON") instanceof TileIcon
                && ((TileIcon) SettingsPage.find(t.tile(), "MSET_TILE_ICON")).get_imageFile().endsWith("/tile.png")
                && SettingsPage.find(t.tile(), "MSET_TILE_ICON").get_width() == 96, "stock icon replaced by ours");
        check(SettingsPage.find(t.tile(), "Background") != null, "tile background kept");
        check(((TextArea) SettingsPage.find(t.tile(), "Label")).get_text().equals(HomeTile.TEXT), "label");
        check(SettingsPage.find(tiles[0], "Icon") != null && SettingsPage.find(tiles[0], "MSET_TILE_ICON") == null,
                "stock tile untouched");
        WidgetCloneFactory wrapped = grid.getWidgetCloneFactory();
        WidgetCloneable copy = wrapped.createWidgetCloneable((WidgetCloneable) t.tile());
        check(copy != null && copy != t.tile() && stock[0] == 0, "our tile cloned by us");
        wrapped.createWidgetCloneable((WidgetCloneable) tiles[0]);
        check(stock[0] == 1, "stock tiles cloned by the stock factory");
        check(grid.getListItemTransfer().transferData(t.tile(), 0, 0) && stock[2] == 0, "no stock data into our tile");
        grid.getListItemTransfer().transferData((de.vw.mib.widgets.models.ListItemModel) tiles[1], 0, 0);
        check(stock[2] == 1, "stock data into stock tiles");
        HostRuntime.setLifeCycle(handler, 3);
        HostRuntime.call(handler, "deinit");
        check(grid.getChildren() == tiles && grid.getWidgetCloneFactory() == factory && grid.getListItemTransfer() == transfer,
                "deinit: exact stock list back");
        // Page off in the green menu hides the tile too
        hookEnv("home-off");
        Files.write(Path.of(MenuHook.appsDir).getParent().resolve("OFF"), new byte[0]);
        grid.setChildren(tiles);
        Object h2 = HostRuntime.createdHandler(view);
        start(h2);
        check(MenuHook.tileOf((de.vw.mib.view.internal.AbstractViewHandler) h2) == null && grid.getChildren() == tiles,
                "Page off: no tile");
        MenuHook.resetForTest();
    }

    static void set(Class<?> c, Object on, String name, Object value) throws Exception {
        java.lang.reflect.Field f = c.getDeclaredField(name);
        f.setAccessible(true);
        f.set(on, value);
    }

    interface Answer {
        Object to(Object[] args) throws Exception;
    }

    /** A do-nothing service that answers one method. */
    static Object service(Class<?> type, String method, Answer answer) {
        return java.lang.reflect.Proxy.newProxyInstance(TestUi.class.getClassLoader(), new Class<?>[] {type},
                (p, m, a) -> m.getName().equals(method) ? answer.to(a)
                        : m.getName().equals("hashCode") ? (Object) System.identityHashCode(p)
                        : m.getName().equals("equals") ? (Object) (p == a[0])
                        : m.getName().equals("toString") ? type.getName() : HostRuntime.defaultValue(m.getReturnType()));
    }

    static View homeView() {
        View view = new View();
        view.set_name("Sgm");
        view.set_targetId(HomeTile.VIEW_ID);
        view.set_width(1280);
        view.set_height(640);
        return view;
    }

    static Object cloneData(Object view) throws Exception {
        Class<?> cd = Class.forName("de.vw.mib.view.internal.CloneData");
        Object data = cd.getConstructor(int.class, int.class).newInstance(1, 0);
        ((Object[]) cd.getField("widgets").get(data))[0] = view;
        return data;
    }

    /**
     * Tap, Back, MENU and a theme change through the factory's own desktop: DesktopManagerImpl, ScreenTree,
     * ScreenAreaDude, the view cache and SmartViewHandler are the real classes. Nothing opened App-Connect before.
     */
    static void realDesktop() throws Exception {
        hookEnv("desktop");
        installSetter(Path.of(MenuHook.appsDir));
        Class<?> sm = Class.forName("de.vw.mib.desktop.internal.common.ServiceManager");
        for (java.lang.reflect.Field f : sm.getDeclaredFields()) {
            f.setAccessible(true);
            if (f.getType().isInterface() && f.get(null) == null) {
                f.set(null, HostRuntime.Stub.of(f.getType()));
            }
        }
        final int[] made = new int[2];
        final View[] last = new View[1];
        set(sm, null, "skinClassLoader", service(de.vw.mib.skin.SkinClassLoader.class, "getViewHandler", a -> {
            check(OwnView.DONOR.equals(a[0]), "the skin is asked for the setup screen's class");
            made[0]++;
            return HostRuntime.handlerClass().getDeclaredConstructor().newInstance();
        }));
        final Object builder = service(de.vw.mib.view.internal.treebuilder.WidgetTreeBuilder.class,
                "createFullWidgetTree", a -> {
                    last[0] = tree("SMI_SETUP_MAIN", 1280, 640, true).view;
                    return cloneData(last[0]);
                });
        final Object services = service(de.vw.mib.view.internal.ViewHandlerServices.class, "getWidgetTreeBuilder",
                a -> builder);

        // the screen with one area, as on the unit: ScreenAreaStage
        final de.vw.mib.widgets.ScreenArea stage = new de.vw.mib.widgets.ScreenArea();
        stage.set_name("ScreenAreaStage");
        View rootView = new View();
        rootView.setChildren(new WidgetModel[] {stage});
        final de.vw.mib.widgets.models.ScreenAreaModel[] areas = {stage};
        de.vw.mib.desktop.internal.viewhandler.SmartViewHandler root =
                new de.vw.mib.desktop.internal.viewhandler.SmartViewHandler(
                        (de.vw.mib.viewmanager.internal.ViewHandler) HostRuntime.createdHandler(rootView), "Root", null) {
                    public de.vw.mib.widgets.models.ScreenAreaModel[] getScreenAreas() {
                        return areas;
                    }
                };
        de.vw.mib.desktop.internal.DesktopManagerImpl desk = new de.vw.mib.desktop.internal.DesktopManagerImpl(
                (de.vw.mib.log4mib.LoggerFactory) HostRuntime.Stub.of(de.vw.mib.log4mib.LoggerFactory.class));
        set(desk.getClass(), desk, "screenViewHandler", root);
        set(sm, null, "desktopManager", desk);
        set(sm, null, "screenAreaTree", new de.vw.mib.desktop.internal.screenarea.ScreenTree(root));
        java.lang.reflect.Constructor<?> cc = Class.forName(
                "de.vw.mib.desktop.internal.viewhandler.cache.ViewHandlerCacheImpl").getConstructors()[0];
        Object factory = service(de.vw.mib.viewmanager.internal.ViewHandlerFactory.class, "getFastAccessibleViewHandler",
                a -> new String[0]);
        factory = java.lang.reflect.Proxy.newProxyInstance(TestUi.class.getClassLoader(),
                new Class<?>[] {de.vw.mib.viewmanager.internal.ViewHandlerFactory.class},
                (p, m, a) -> m.getReturnType() == String[].class ? new String[0]
                        : HostRuntime.defaultValue(m.getReturnType()));
        Object cache = cc.newInstance(factory, 5);
        java.lang.reflect.Constructor<?> pc = Class.forName(
                "de.vw.mib.desktop.internal.viewhandler.SmartViewHandlerProviderImpl").getConstructors()[0];
        final de.vw.mib.desktop.internal.viewhandler.SmartViewHandlerProvider provider =
                (de.vw.mib.desktop.internal.viewhandler.SmartViewHandlerProvider) pc.newInstance(
                        pc.getParameterCount() == 0 ? new Object[0] : new Object[] {cache});
        if (pc.getParameterCount() == 0) {
            set(provider.getClass(), provider, "viewHandlerCache", cache);
        }
        set(sm, null, "smartViewHandlerProvider", provider);

        // HOME, made by a factory supplier
        final View home = homeView();
        final WidgetList grid = new WidgetList();
        home.setChildren(new WidgetModel[] {grid});
        de.vw.mib.desktop.ViewHandlerProvider stock = new de.vw.mib.desktop.ViewHandlerProvider() {
            public de.vw.mib.viewmanager.internal.ViewHandler getViewHandler(String name) {
                try {
                    made[1]++;
                    Object h = HostRuntime.createdHandler(home);
                    HostRuntime.setLifeCycle(h, 0);
                    Class<?> base = h.getClass().getSuperclass();
                    set(base, h, "services", service(de.vw.mib.view.internal.ViewHandlerServices.class,
                            "getWidgetTreeBuilder", a -> service(
                                    de.vw.mib.view.internal.treebuilder.WidgetTreeBuilder.class, "createFullWidgetTree",
                                    b -> cloneData(home))));
                    return (de.vw.mib.viewmanager.internal.ViewHandler) h;
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }
        };
        de.vw.mib.desktop.internal.ScreenAreaDude area = desk.getScreenAreaDude("ScreenAreaStage");
        // switch at once, no animation clock on the host (older trains such as US P3659 have no such switch)
        try {
            area.getClass().getMethod("setAnimationBlockingEnabled", boolean.class).invoke(area, Boolean.TRUE);
        } catch (NoSuchMethodException e) {
            // nothing to switch off
        }
        java.lang.reflect.Method enter = area.getClass().getDeclaredMethod("enterView",
                de.vw.mib.desktop.internal.viewhandler.SmartViewHandler.class);
        enter.setAccessible(true);
        de.vw.mib.desktop.internal.viewhandler.SmartViewHandler homeSmart = provider.getViewHandler(stock, "H_69BD", true);
        enter.invoke(area, homeSmart);
        check(area.getCurrentViewHandler() == homeSmart && homeSmart.isActive(), "HOME shown");
        OwnView.rememberHome((de.vw.mib.view.internal.AbstractViewHandler) homeSmart.getViewHandler());
        set(homeSmart.getViewHandler().getClass().getSuperclass(), homeSmart.getViewHandler(), "services", services);

        // first tap after a start
        Screens.openSettingsFrom(home);
        check(area.getCurrentViewName().equals(OwnView.NAME) && made[0] == 1 && MenuHook.attachedCount() == 1,
                "first tap opens our screen, no visit anywhere before: " + readLog());
        Object ours = area.getCurrentViewHandler().getViewHandler();
        SettingsPage page = MenuHook.pageOf((de.vw.mib.view.internal.AbstractViewHandler) ours);
        check(page.isPageVisible() && page.rowValue(0).equals("41 settings"), "with the app list");
        check(stage.getChildren().length == 1 && stage.getChildren()[0] == last[0], "and it is what the area shows");
        check(!homeSmart.isActive(), "HOME left");
        Screens.openSettingsFrom(home);
        check(area.getCurrentViewName().equals(OwnView.NAME) && made[0] == 1, "a second tap does nothing");

        // Back
        page.action(SettingsPage.ACTION_BACK);
        check(area.getCurrentViewName().equals("H_69BD") && stage.getChildren()[0] == home
                && area.getCurrentViewHandler().isActive(), "Back: HOME again");
        check(MenuHook.attachedCount() == 0 && !page.isAttached(), "our page is gone");
        Screens.backToHome();
        check(area.getCurrentViewName().equals("H_69BD") && readLog().indexOf("SCREENS_BACK_NOT_OURS") >= 0,
                "Back or MENU when another screen is shown: nothing");

        // again, then a theme change while it is up
        Screens.openSettingsFrom(home);
        check(area.getCurrentViewName().equals(OwnView.NAME) && MenuHook.attachedCount() == 1, "opens again");
        int before = made[0];
        area.releaseResourcesForSkinChange();
        check(MenuHook.attachedCount() == 0, "theme change: page let go");
        provider.clear();
        java.lang.reflect.Method restore = area.getClass().getDeclaredMethod("restoreResourcesForSkinChange");
        restore.setAccessible(true);
        area.prepareRestoreResourcesForSkinChange();
        restore.invoke(area);
        check(made[0] == before + 1 && MenuHook.attachedCount() == 1
                && area.getCurrentViewName().equals(OwnView.NAME), "theme change: a new copy with our page");
        Screens.backToHome();
        check(area.getCurrentViewName().equals("H_69BD") && MenuHook.attachedCount() == 0, "and back to HOME after it");

        // a screen our page does not fit: never leave the owner on a dead copy
        SettingsPage.findId(last[0], SettingsPage.ID_SELECTOR).set_targetId(999);
        Screens.inlineForTest = false;
        final java.util.ArrayList<Runnable> queue = new java.util.ArrayList<Runnable>();
        Class<?> wsm = Class.forName("de.vw.mib.widgets.internal.ServiceManager");
        java.lang.reflect.Field ef = wsm.getDeclaredField("eventDispatcher");
        Object dispatcher = ef.get(null);
        ef.set(null, service(ef.getType(), "invoke", a -> {
            queue.add((Runnable) a[0]);
            return null;
        }));
        try {
            Screens.openSettingsFrom(home);
            for (int i = 0; i < 10 && !queue.isEmpty(); i++) {
                queue.remove(0).run();
            }
        } finally {
            ef.set(null, dispatcher);
            Screens.inlineForTest = true;
        }
        check(area.getCurrentViewName().equals("H_69BD") && readLog().indexOf("PAGE_FAILED back to HOME") >= 0,
                "page can't be built: back on HOME by itself");
        MenuHook.resetForTest();
    }

    /** The icon's own painter: loads the file by its full path, draws it fitted, survives errors. */
    static void tileIcon() throws Exception {
        final java.util.List<String> calls = new java.util.ArrayList<String>();
        final Object[] listener = new Object[1];
        java.lang.reflect.Field f = Class.forName("de.vw.mib.widgets.internal.ServiceManager").getDeclaredField("imageManager");
        f.setAccessible(true);
        Object before = f.get(null);
        ClassLoader cl = TestUi.class.getClassLoader();
        f.set(null, java.lang.reflect.Proxy.newProxyInstance(cl, new Class<?>[] {f.getType()}, (p, m, a) -> {
            if (m.getName().equals("getImageFromResource")) {
                calls.add("load " + ((org.dsi.ifc.global.ResourceLocator) a[0]).getUrl());
                listener[0] = a[1];
            }
            return HostRuntime.defaultValue(m.getReturnType());
        }));
        final java.util.List<String> draws = java.util.Collections.synchronizedList(new java.util.ArrayList<String>());
        final Object drawable = java.lang.reflect.Proxy.newProxyInstance(cl,
                new Class<?>[] {de.vw.mib.graphics.drawable.image.ImageDrawable.class}, (p, m, a) -> {
                    draws.add(m.getName() + (a != null && a[0] instanceof Integer ? "=" + a[0] : ""));
                    return HostRuntime.defaultValue(m.getReturnType());
                });
        final Object manager = java.lang.reflect.Proxy.newProxyInstance(cl,
                new Class<?>[] {de.vw.mib.graphics.drawable.DrawableManager.class},
                (p, m, a) -> m.getName().equals("createImageDrawable") ? drawable
                        : HostRuntime.defaultValue(m.getReturnType()));
        de.vw.mib.graphics.Graphics3D g = (de.vw.mib.graphics.Graphics3D) java.lang.reflect.Proxy.newProxyInstance(cl,
                new Class<?>[] {de.vw.mib.graphics.Graphics3D.class},
                (p, m, a) -> m.getName().equals("getDrawableManager") ? manager
                        : HostRuntime.defaultValue(m.getReturnType()));
        try {
            TileIconUI.settleMs = 0L;
            String path = "/x/lsd/mibsettings/tile.png";
            TileIcon icon = new TileIcon(path);
            TileIconUI ui = new TileIconUI(path);
            icon.setUI(ui);
            ui.setWidget(icon);
            icon.set_colorEnabled(false);
            icon.set_width(235);
            icon.set_height(154);
            ui.paint(g, null, icon, null, null, 1f);
            ui.paint(g, null, icon, null, null, 1f);
            check(calls.size() == 1 && calls.get(0).equals("load " + path), "icon file asked for once, by path: " + calls);
            check(draws.isEmpty(), "nothing drawn before it is loaded");
            ((de.vw.mib.graphics.image.ImageLoadingListener) listener[0]).imageAvailable(null,
                    new de.vw.mib.graphics.image.BufferImage(1L, java.nio.ByteBuffer.allocateDirect(128 * 128 * 4), 0, 128, 128));
            ui.paint(g, null, icon, null, null, 1f);
            check(draws.contains("draw") && draws.contains("setDestinationWidth=128") && draws.contains("setDestinationX=53")
                    && draws.contains("setDestinationY=13")
                    && draws.contains("setSourceWidth=128"), "icon drawn at its own size and centred: " + draws);
            check(readLog().indexOf("HOME_TILE_ICON_DRAWN") >= 0, "drawn: logged");

            TileIconUI bad = new TileIconUI("/missing.png");
            bad.setWidget(icon);
            bad.paint(g, null, icon, null, null, 1f);
            ((de.vw.mib.graphics.image.ImageLoadingListener) listener[0]).imageError(null, new java.io.IOException("gone"));
            int asked = calls.size();
            bad.paint(g, null, icon, null, null, 1f);
            check(calls.size() == asked && readLog().indexOf("HOME_TILE_ICON_LOAD_FAILED try 1") >= 0,
                    "failed load: logged, not asked again at once");
            TileIconUI broken = new TileIconUI(path);
            broken.setWidget(icon);
            broken.paint(null, null, icon, null, null, 1f);
            ((de.vw.mib.graphics.image.ImageLoadingListener) listener[0]).imageAvailable(null,
                    new de.vw.mib.graphics.image.BufferImage(2L, java.nio.ByteBuffer.allocateDirect(64), 0, 4, 4));
            broken.paint(null, null, icon, null, null, 1f);
            check(readLog().indexOf("HOME_TILE_ICON_PAINT_FAILED") >= 0, "a paint error stays inside");
        } finally {
            TileIconUI.settleMs = 400L;
            f.set(null, before);
        }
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
        check(readLog().indexOf("Missing stock template " + SettingsPage.ID_SELECTOR) >= 0, "reason logged");
        HostRuntime.setLifeCycle(handler, 3);
        HostRuntime.call(handler, "activate");
        HostRuntime.setLifeCycle(handler, 3);
        HostRuntime.call(handler, "deinit");
        factoryState(t, "missing donor after lifecycle");

        hookEnv("canvas");
        Tree odd = tree("SMI_SETUP_MAIN", 1024, 600, true);
        handler = HostRuntime.createdHandler(odd.view);
        start(handler);
        check(MenuHook.attachedCount() == 0, "1024x600 canvas refused");
        factoryState(odd, "1024x600");
    }

    /** The SEAT 8" skin (ScreenRes=1): the same page on 800x480, everything inside the canvas. */
    static void seatCanvas() throws Exception {
        hookEnv("seat", 5);
        Tree t = tree("SMI_SETUP_MAIN", 800, 480, true);
        Object handler = HostRuntime.createdHandler(t.view);
        start(handler);
        check(MenuHook.attachedCount() == 1, "800x480: page attached");
        SettingsPage page = MenuHook.pageOf((de.vw.mib.view.internal.AbstractViewHandler) handler);
        check(page.isPageVisible(), "800x480: page up");
        installSetter(Path.of(MenuHook.appsDir));
        check(page.rowCount() == 6, "800x480: all 6 apps: " + page.rowCount());
        WidgetModel[] vc = t.view.getChildren();
        WidgetModel pageNode = vc[vc.length - 2];
        check(pageNode.get_width() == 800 && pageNode.get_height() == 480, "800x480: page covers the canvas");
        String out = page.boundsReport(800, 480);
        check(out.length() == 0, "800x480: every row, label and value inside the canvas: " + out);
        page.action(SettingsPage.ACTION_ROW);
        page.action(SettingsPage.ACTION_ROW);
        page.action(SettingsPage.ACTION_ROW + 1);
        check(page.isPopupVisible(), "800x480: choices open");
        out = page.boundsReport(800, 480);
        check(out.length() == 0, "800x480: choices inside the canvas: " + out);
        page.action(SettingsPage.ACTION_DISMISS);
        check(!page.isPopupVisible(), "800x480: choices close");
        HostRuntime.setLifeCycle(handler, 3);
        HostRuntime.call(handler, "deinit");
    }

    static void otherViewsUntouched() throws Exception {
        hookEnv("other");
        Tree t = tree("SMI_SETUP_MAIN", 1280, 640, true);
        Object handler = HostRuntime.createdHandler(t.view);
        startStock(handler);
        check(MenuHook.attachedCount() == 0, "the factory's own App-Connect settings screen is left alone");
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
        HostRuntime.fatal(h1, new IllegalStateException("lifecycle error in our view"));
        check(new File(MenuHook.offSwitch).exists(), "failure sets the off switch");
        check(MenuHook.attachedCount() == 1 && p1.isAttached(), "failure leaves the page in the tree until deinit");
        check(readLog().indexOf("lifecycle error in our view") >= 0, "stack logged");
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
    }

    // ---------------------------------------------------------------- Changes: Save (= GEM 5. Confirm)


    static String readLog() throws Exception {
        String s = bytes(Path.of(UiLog.path));
        return s == null ? "" : s;
    }
}
