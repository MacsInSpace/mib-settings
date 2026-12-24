#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""The VWG11 generation of the VW menu software (K3342 group, 2026-12-24).

    variant.py <src dir> <out dir> <stock lsd.jar>

Copies the page's sources and, when the firmware has no screen tree
(de/vw/mib/desktop/internal/screenarea/ScreenTree), makes the VWG11 changes. Every change must match
exactly once, or the build stops. Firmware with the screen tree gets the sources unchanged.

What differs on VWG11 (read from the converted lsd.jar and the skins' constant pools):
- no screen tree: HOME is the screen area (from ServiceManager.screenAreaNameTree's path map) whose
  current screen shows it; the area's view-stack list is stale after a switch without animation;
- ViewHandlerAppServices has getAppName/getAppInstanceName, no getAppDefinition;
- the setup screen is generated.de.vw.mib.view.internal.Ssm_5458;
- widget controllers send mapped events through the one global dispatcher, so our private copy's own
  factory widgets have their event mappings cleared each time it is shown (OwnView.silence);
- the skins number their widgets again per firmware: two known sets (Ids.java), picked by HOME's id;
- image paint reads the blend colour (no null check) and paintImage has no tint argument (TileIcon,
  TileIconUI).
With 'tests' as the 4th argument it makes the host tests' VWG11 changes instead: the name tree, no
animation switch (an immediate transition), the Ids and silence checks.
"""
import pathlib, shutil, sys, zipfile

src, out, stock = pathlib.Path(sys.argv[1]), pathlib.Path(sys.argv[2]), sys.argv[3]
tests = len(sys.argv) > 4 and sys.argv[4] == 'tests'  # the host tests' sources instead of the page's
here = pathlib.Path(__file__).resolve().parent
shutil.copytree(src, out)
names = set(zipfile.ZipFile(stock).namelist())
if 'de/vw/mib/desktop/internal/screenarea/ScreenTree.class' in names:
    print('VARIANT standard')
    sys.exit(0)
if 'de/vw/mib/desktop/internal/ScreenAreaNameTree.class' not in names:
    sys.exit('FAIL: neither a screen tree nor a screen area name tree: not a known VW menu generation')
print('VARIANT vwg11' + (' tests' if tests else ''))


def edit(name, pairs):
    p = out / name
    s = p.read_text()
    for a, b in pairs:
        if s.count(a) != 1:
            sys.exit('FAIL: %s changed, expected once: %s' % (name, a.strip()[:80]))
        s = s.replace(a, b)
    p.write_text(s)


TEST_SILENCE = '''    /** VWG11: our copy's factory widgets lose their event mappings; our own listeners still hear them. */
    static void silenceTest() throws Exception {
        View v = new View();
        Button factory = new Button();
        de.vw.mib.widgets.controller.DefaultPushButtonController fc =
                new de.vw.mib.widgets.controller.DefaultPushButtonController();
        factory.setController(fc);
        fc.setWidget(factory);
        fc.setOutEventMapping("buttonReleased", 1234002638);
        Container box = new Container();
        box.setChildren(new WidgetModel[] {factory});
        v.setChildren(new WidgetModel[] {box});
        check(fc.getOutEventMapping("buttonReleased") == 1234002638, "silence: mapped before");
        check(OwnView.silence(v) == 1 && fc.getOutEventMapping("buttonReleased") == -1, "silence: no mapping left");
        check(OwnView.silence(v) == 0, "silence: twice is harmless");
    }

'''
if tests:
    edit('TestUi.java', [
        ('        set(sm, null, "screenAreaTree", new de.vw.mib.desktop.internal.screenarea.ScreenTree(root));',
         '        // VWG11: no screen tree; the name tree knows the area, as on the unit\n'
         '        de.vw.mib.desktop.internal.ScreenAreaNameTree names = new de.vw.mib.desktop.internal.ScreenAreaNameTree();\n'
         '        names.add("ScreenAreaStage");\n'
         '        set(sm, null, "screenAreaNameTree", names);'),
        ('            // nothing to switch off\n',
         '            // VWG11 has no such switch: no transition at all, so the area takes its no-animation path\n'
         '            // (startTransition OFF), as P4521 does with blocking on\n'
         '            java.lang.reflect.Field tm = area.getClass().getDeclaredField("transitionManager");\n'
         '            tm.setAccessible(true);\n'
         '            tm.set(area, java.lang.reflect.Proxy.newProxyInstance(TestUi.class.getClassLoader(),\n'
         '                    new Class<?>[] {tm.getType()}, (p, m, a) -> {\n'
         '                        if (m.getName().equals("startTransition")) {\n'
         '                            ((de.vw.mib.desktop.internal.view2view.TransitionListener) a[2]).updateViewstack();\n'
         '                            return 0;\n'
         '                        }\n'
         '                        return HostRuntime.defaultValue(m.getReturnType());\n'
         '                    }));\n'),
        ('        HostRuntime.installServices();\n',
         '        HostRuntime.installServices();\n'
         '        check(Ids.use(122103) && SettingsPage.ID_BACKGROUND == 122311 && HomeTile.LIST_ID == 122107,'
         ' "VWG11 ids, set A");\n'
         '        check(!Ids.use(33077553), "VWG11: the P4521 HOME id is not one of ours");\n'
         '        silenceTest();\n'),
        ('    /** The owner\'s car: the A6/A7-only groups are hidden. */\n',
         TEST_SILENCE + '    /** The owner\'s car: the A6/A7-only groups are hidden. */\n'),
    ])
    # the stock VWG11 paint() uses the graphics before our paintImage: give the broken picture to ours directly
    p = out / 'TestUi.java'
    s = p.read_text()
    a = '            broken.paint(null, null, icon, null, null, 1f);\n'
    if s.count(a) != 2:
        sys.exit('FAIL: TestUi.java changed, expected twice: ' + a.strip())
    p.write_text(s.replace(a, '            broken.paintImage(null, null, icon, null, null, 1f);\n'))
    sys.exit(0)

edit('Screens.java', [
    ('import de.vw.mib.desktop.internal.screenarea.ScreenAreaNode;\nimport de.vw.mib.desktop.internal.screenarea.ViewNode;\n', ''),
    ('        scan(ServiceManager.screenAreaTree.getScreenAreaNode(""), homeView, f, 0);',
     '        scanNames(homeView, f);'),
    ('''    /** Depth-first over the screen tree: the handler showing view, bounded. */
    private static void scan(ScreenAreaNode area, ViewModel view, Found f, int depth) {''',
     '''    /** VWG11: no screen tree. Every screen area path the name tree knows, and the handlers the desktop has in it. */
    private static void scanNames(ViewModel view, Found f) throws Exception {
        Object tree = ServiceManager.screenAreaNameTree;
        if (tree == null) {
            return;
        }
        java.lang.reflect.Field map = Class.forName("de.vw.mib.desktop.internal.ScreenAreaNameTree")
                .getDeclaredField("screenAreaPath2ScreenAreaNameNode");
        map.setAccessible(true);
        java.util.Map paths = (java.util.Map) map.get(tree);
        if (paths == null) {
            return;
        }
        java.util.Iterator it = new java.util.ArrayList(paths.keySet()).iterator();
        while (it.hasNext() && ++f.nodes <= 256) {
            Object key = it.next();
            if (!(key instanceof String)) {
                continue;
            }
            String path = (String) key;
            // the area's current screen, as check() wants it; its view-stack list is not refreshed by a switch
            // without animation, so it is not asked
            if (path.length() == 0) {
                continue;
            }
            ScreenAreaDude area = ServiceManager.desktopManager.getScreenAreaDude(path);
            SmartViewHandler current = area == null ? null : area.getCurrentViewHandler();
            if (current != null && current.getView() == view) {
                f.hits++;
                f.match = current;
                f.path = path;
            }
        }
    }

    private static void unusedTreeScan(Object area, ViewModel view, Found f, int depth) {'''),
])
# the old tree walk stays as dead text only if it compiles; cut it out instead
p = out / 'Screens.java'
s = p.read_text()
a = s.index('    private static void unusedTreeScan(')
b = s.rindex('}')  # class end
p.write_text(s[:a].rstrip() + '\n}\n')

edit('IsolatedServices.java', [
    ('    private final AppDefinition definition;\n', '    private final ViewHandlerAppServices app;\n'),
    ('        definition = stockApp.getAppDefinition();\n', '        app = stockApp;\n'),
    ('if (resources == null || definition == null || ui == null)', 'if (resources == null || app == null || ui == null)'),
    ('    public AppDefinition getAppDefinition() { return definition; }\n',
     '    public String getAppName() { return app.getAppName(); }\n'
     '    public String getAppInstanceName() { return app.getAppInstanceName(); }\n'),
])

edit('OwnView.java', [
    ('"generated.de.vw.mib.smartphoneintegration.view.internal.Ssm_5458"', '"generated.de.vw.mib.view.internal.Ssm_5458"'),
    ('''    private static Field field(String name) throws Exception {''',
     '''    /**
     * VWG11: a widget controller with an event mapping sends it to the car's one global dispatcher. Our copy's own
     * factory widgets (under the page) must send nothing: clear every mapping in the copy. The page's widgets have
     * controllers of their own without mappings, and their listeners stay.
     */
    static int silence(de.vw.mib.widgets.models.WidgetModel root) {
        int cleared = 0;
        try {
            Field map = Class.forName("de.vw.mib.widgets.controller.AbstractWidgetController")
                    .getDeclaredField("outEventMap");
            map.setAccessible(true);
            java.util.Vector todo = new java.util.Vector();
            todo.addElement(root);
            int seen = 0;
            while (!todo.isEmpty() && ++seen < 4000) {
                Object w = todo.remove(todo.size() - 1);
                if (!(w instanceof de.vw.mib.widgets.models.WidgetModel)) {
                    continue;
                }
                Object c = ((de.vw.mib.widgets.models.WidgetModel) w).getController();
                if (c != null && Class.forName("de.vw.mib.widgets.controller.AbstractWidgetController").isInstance(c)
                        && map.get(c) != null) {
                    map.set(c, null);
                    cleared++;
                }
                if (w instanceof de.vw.mib.widgets.models.ContainerModel) {
                    Object[] kids = ((de.vw.mib.widgets.models.ContainerModel) w).getChildren();
                    for (int i = 0; kids != null && i < kids.length; i++) {
                        todo.addElement(kids[i]);
                    }
                }
            }
            UiLog.log("OWN_VIEW_SILENCED", String.valueOf(cleared));
        } catch (Throwable error) {
            UiLog.log("OWN_VIEW_SILENCE_FAILED", error);
        }
        return cleared;
    }

    private static Field field(String name) throws Exception {'''),
])

edit('MenuHook.java', [
    ('''            SettingsPage page = new SettingsPage(view, new Pages(apps));''',
     '''            OwnView.silence(view);
            SettingsPage page = new SettingsPage(view, new Pages(apps));'''),
    ('''            if (page != null) {
                page.activated();''',
     '''            if (page != null) {
                OwnView.silence(handler.getView());
                page.activated();'''),
])

ids = ['ID_GREY_BAR', 'ID_SELECTOR', 'ID_PLAIN_ENTRY', 'ID_BACKGROUND', 'ID_HEADLINE', 'ID_FRAME']
s = (out / 'SettingsPage.java').read_text()
for n in ids:
    a = '    static final int %s = ' % n
    if s.count(a) != 1:
        sys.exit('FAIL: SettingsPage.java changed: ' + n)
    s = s.replace(a, '    static int %s = ' % n)
(out / 'SettingsPage.java').write_text(s)
# VWG11's AbstractImageUI.paint sets texture blending from the widget's blend colour and mode before paintImage,
# with no null check; P4521's does not read them. White, modulate: the icon's own pixels, no tint.
edit('TileIcon.java', [
    ('        file = path;\n',
     '        file = path;\n'
     '        set_blendColor(de.vw.mib.graphics.Color.WHITE);\n'
     '        set_blendMode(de.vw.mib.widgets.models.AbstractImageModel.BLEND_MODE_MODULATE);\n'),
])
# VWG11 paintImage has no tint argument (P4521: ..., Rectangle, Color4b, float)
edit('TileIconUI.java', [
    ('            Rectangle destination, Color4b tint, float alpha) {',
     '            Rectangle destination, float alpha) {'),
])
edit('HomeTile.java', [
    ('    static final int VIEW_ID = ', '    static int VIEW_ID = '),
    ('    static final int LIST_ID = ', '    static int LIST_ID = '),
    ('''        return v != null && v.get_targetId() == VIEW_ID && ("Sgm".equals(v.get_name())
                || "SimpleGridMenu".equals(v.get_name()));''',
     '''        return v != null && ("Sgm".equals(v.get_name()) || "SimpleGridMenu".equals(v.get_name()))
                && Ids.use(v.get_targetId());'''),
    # LIST_ID is no longer a constant: no string + (it would need StringBuilder, which the unit lacks)
    ('''throw new IllegalStateException("HOME list " + LIST_ID + " missing or of another type");''',
     '''throw new IllegalStateException(new StringBuffer("HOME list ").append(LIST_ID)
                    .append(" missing or of another type").toString());'''),
])
shutil.copy(here / 'Ids.java', out / 'Ids.java')
