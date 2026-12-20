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
        Saver.inlineForTest = true;
        Screens.inlineForTest = true;
        golf();
        msdParser();
        sliderWindow();
        pageLifecycle();
        missingDonorKeepsFactory();
        otherViewsUntouched();
        offSwitchAndFailure();
        noAppsDir();
        pageOffSwitch();
        manyApps();
        homeTile();
        openFromTile();
        tileIcon();
        System.out.println("UI_HOST_PASS " + checks);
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

    static void msdParser() throws Exception {
        String[] t = Msd.tokens("  label \"Day/night # not a comment\" # comment");
        check(t.length == 2 && t[1].equals("Day/night # not a comment"), "tokens: quotes and comments");
        check(Msd.tokens("   # only a comment").length == 0, "comment line");
        Path apps = appsDir("parser", 0, true);
        Msd.App[] all = Msd.loadAll(apps.toFile());
        check(all.length == 1, "broken.msd and notes.txt skipped: " + all.length);
        Msd.App a = all[0];
        check(a.id.equals("mib-cluster-map") && a.title.equals("Cluster map") && a.installed, "app block");
        check(a.items.size() == 16, "rows for this Golf (A6/A7 groups and actions not rows): " + a.items.size());
        check(a.groups.size() == 4 && a.groups.elementAt(0).equals("Map") && a.groups.elementAt(3).equals("Logs"),
                "groups for this car: " + a.groups);
        check(((Msd.Item) a.items.elementAt(4)).key.equals("GAL_PLAYER_DECODER"), "file order kept");
        Msd.Item sw = (Msd.Item) a.items.elementAt(0);
        check(sw.type.equals("switch") && sw.values[0].equals("1") && sw.values[1].equals("0") && sw.names[0].equals("On"),
                "switch values");
        check("sw".equals(a.values.get("GAL_PLAYER_DECODER")), "commented line ignored, last value kept");
        check(readLog().indexOf("MSD_SKIPPED broken.msd") >= 0, "bad file logged");
        Setting theme = new MsdSetting(a, (Msd.Item) a.items.elementAt(1));
        check(theme.current() == -1 && theme.valueText().equals("other: 7"), "unknown value shown as other: " + theme.valueText());
        Setting dec = new MsdSetting(a, (Msd.Item) a.items.elementAt(4));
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
        Setting splash = new MsdSetting(a, (Msd.Item) a.items.elementAt(2));
        check(MsdSetting.INSTALL_TIME.equals(splash.blocked(0)), "install-time setting: set on the card");
        Setting info = new MsdSetting(a, (Msd.Item) a.items.elementAt(14));
        check(info.valueText().equals("70"), "info row shows the value: " + info.valueText());
        // an A6/A7: its groups show
        Path v = tmp.resolve("version-a6.txt");
        write(v, "Current train = 'MHI2_ER_AU57x_P0901_1'\n");
        Msd.trainFile = v.toString();
        Msd.resetTrainForTest();
        Msd.App a6 = Msd.loadAll(apps.toFile())[0];
        check(a6.items.size() == 35 && a6.groups.size() == 7, "A6/A7: every group: " + a6.items.size());
        check(Msd.matches("*_AU57x_*", "MHI2_ER_AU57x_P0901_1") && !Msd.matches("*_AU57x_*", "MHI2_ER_VWG13_P4521_2")
                && Msd.matches("MHI2_*", "MHI2_") && !Msd.matches("MHI2", "MHI2_X"), "train patterns");
        Msd.trainFile = tmp.resolve("no-such-file").toString();
        Msd.resetTrainForTest();
        check(Msd.loadAll(apps.toFile())[0].items.size() == 35, "train unknown: every setting shown");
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
        installSetter(Path.of(MenuHook.appsDir));
        page.action(SettingsPage.ACTION_OPEN);
        check(page.isPageVisible() && page.rowValue(0).equals("16 settings"), "app list, first app: " + page.rowValue(0));
        check(page.rowCount() == 6 && page.rowValue(5).equals("1 setting"), "all 6 apps in one list: " + page.rowCount());
        check(page.scrollLimit() <= 91, "6 rows: (almost) no scrolling: " + page.scrollLimit());
        // the cluster map app: its groups for this car
        page.action(SettingsPage.ACTION_ROW);
        check(page.rowCount() == 4 && page.rowValue(0).equals("4 settings") && page.rowValue(3).equals("5 settings"),
                "groups: " + page.rowCount());
        // Map: four rows, no Advanced row
        page.action(SettingsPage.ACTION_ROW);
        check(page.rowCount() == 4 && page.rowValue(0).equals("On") && page.rowValue(1).equals("other: 7"),
                "Map group: " + page.rowValue(1));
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
        check(page.noteText().startsWith("Saved. Restart the unit") && page.rowValue(1).equals("Always dark"),
                "saved and shown: " + page.noteText() + " / " + page.rowValue(1));
        // install-time setting: choices grey, a tap says where to change it, nothing written
        String before = bytes(storeDir.resolve("gal_dualscreen.conf"));
        page.action(SettingsPage.ACTION_ROW + 2);
        page.action(SettingsPage.ACTION_CHOICE + 1);
        check(page.noteText().equals(MsdSetting.INSTALL_TIME) && bytes(storeDir.resolve("gal_dualscreen.conf")).equals(before),
                "install-time refused: " + page.noteText());
        page.action(SettingsPage.ACTION_ROW + 1);
        page.action(SettingsPage.ACTION_CHOICE + 5);
        check(page.isPopupVisible(), "unused option slot ignored");
        page.action(SettingsPage.ACTION_DISMISS);
        check(!page.isPopupVisible(), "dismiss");
        // Logs: two normal rows then "Advanced"
        page.action(SettingsPage.ACTION_BACK);
        check(page.rowCount() == 4, "back: up to the groups");
        page.action(SettingsPage.ACTION_ROW + 3);
        check(page.rowCount() == 2 && page.rowValue(1).equals("4 settings"), "Logs: Advanced row last: " + page.rowCount());
        page.action(SettingsPage.ACTION_ROW + 1);
        check(page.rowCount() == 4 && page.rowValue(2).equals("70"), "advanced rows: " + page.rowValue(2));
        page.action(SettingsPage.ACTION_BACK);
        page.action(SettingsPage.ACTION_BACK);
        page.action(12345);
        page.action(SettingsPage.ACTION_BACK);
        check(page.isPageVisible() && page.rowValue(0).equals("16 settings"), "back: up to the app list");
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
        check(page.rowValue(0).equals("16 settings"), "More wraps to the first part");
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
        // a tap before App-Connect settings was ever shown: logged, nothing switches
        Screens.openSettingsFrom(view);
        check(readLog().indexOf("SCREENS_SMI_UNKNOWN") >= 0, "tap before App-Connect was shown: logged");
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

    static void request(boolean on) throws Exception {
        java.lang.reflect.Field f = Screens.class.getDeclaredField("openRequested");
        f.setAccessible(true);
        f.setBoolean(null, on);
    }

    /** Opened from the tile: the page is up before the screen is activated (no App-Connect list in between). */
    static void openFromTile() throws Exception {
        hookEnv("from-tile", 0);
        Tree t = tree("SMI_SETUP_MAIN", 1280, 640, true);
        Object handler = HostRuntime.createdHandler(t.view);
        request(true);
        start(handler);
        SettingsPage page = MenuHook.pageOf((de.vw.mib.view.internal.AbstractViewHandler) handler);
        check(page != null && page.isPageVisible(), "tile: page up right after init, before activate");
        HostRuntime.setLifeCycle(handler, 3);
        HostRuntime.call(handler, "activate");
        check(page.isPageVisible() && !Screens.openPending() && readLog().indexOf("PAGE_OPEN_FROM_TILE") >= 0,
                "tile: page still up after activate, request used once");
        page.action(SettingsPage.ACTION_BACK);
        check(!page.isPageVisible(), "Back: page gone once the switch is over, also when it fails");
        HostRuntime.setLifeCycle(handler, 3);
        HostRuntime.call(handler, "activate");
        check(!page.isPageVisible(), "shown the normal way: App-Connect list first");
        // a screen that is already built
        MenuHook.openEarly(handler);
        check(page.isPageVisible(), "already built screen: page up before the switch");
        MenuHook.hidePages(true);
        check(!page.isPageVisible(), "failed switch: page down again");
        MenuHook.openEarly(null);
        HostRuntime.setLifeCycle(handler, 3);
        HostRuntime.call(handler, "deinit");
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
            icon.set_width(120);
            icon.set_height(96);
            ui.paint(g, null, icon, null, null, 1f);
            ui.paint(g, null, icon, null, null, 1f);
            check(calls.size() == 1 && calls.get(0).equals("load " + path), "icon file asked for once, by path: " + calls);
            check(draws.isEmpty(), "nothing drawn before it is loaded");
            ((de.vw.mib.graphics.image.ImageLoadingListener) listener[0]).imageAvailable(null,
                    new de.vw.mib.graphics.image.BufferImage(1L, java.nio.ByteBuffer.allocateDirect(256 * 256 * 4), 0, 256, 256));
            ui.paint(g, null, icon, null, null, 1f);
            check(draws.contains("draw") && draws.contains("setDestinationWidth=96") && draws.contains("setDestinationX=12")
                    && draws.contains("setSourceWidth=256"), "icon drawn, fitted and centred: " + draws);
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
