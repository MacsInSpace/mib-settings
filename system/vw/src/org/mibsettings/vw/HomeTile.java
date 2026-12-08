/* SPDX-License-Identifier: GPL-3.0-or-later
 *
 * Technique from harman-f/mhi2_altscreen_carplay MibrHomeList (GPL-3.0): one extra item in the HOME grid's own list,
 * the list's clone factory and data transfer wrapped so the item survives scrolling and refreshes. Differences: we
 * add it from the view hook before the factory View.init (the way our App-Connect entry is added, car-tested), not
 * from a replaced list class, and the item is a copy of a stock tile with new targetIds (no stock event points at it).
 */
package org.mibsettings.vw;

import de.vw.mib.datapool.LocalListItemControl;
import de.vw.mib.widgets.AbstractImage;
import de.vw.mib.widgets.controller.DefaultListItemController;
import de.vw.mib.widgets.controller.DefaultPushButtonController;
import de.vw.mib.widgets.event.OutEventListener;
import de.vw.mib.widgets.interfaces.WidgetCloneData;
import de.vw.mib.widgets.interfaces.WidgetCloneFactory;
import de.vw.mib.widgets.interfaces.WidgetCloneable;
import de.vw.mib.widgets.list.ListItemTransfer;
import de.vw.mib.widgets.models.ButtonModel;
import de.vw.mib.widgets.models.ContainerModel;
import de.vw.mib.widgets.models.ListItemModel;
import de.vw.mib.widgets.models.TemplateListModel;
import de.vw.mib.widgets.models.TextAreaModel;
import de.vw.mib.widgets.models.ViewModel;
import de.vw.mib.widgets.models.WidgetModel;
import de.vw.mib.widgets.ui.StaticImageUI;
import java.util.Vector;

/**
 * "Add-on settings" with the rocket icon on the HOME grid (view Sgm, targetId 33077553, list 99828432 on P4521 and
 * MU1440). A tap opens the settings page (Screens). Every lookup happens before the first change; a missing piece logs
 * the reason and leaves HOME stock.
 */
final class HomeTile {
    static final int VIEW_ID = 33077553;
    static final int LIST_ID = 99828432;
    static final String TEXT = "Add-on settings";

    private final ViewModel view;
    private final WidgetModel list;
    private final WidgetModel[] original;
    private final WidgetCloneFactory stockFactory;
    private final ListItemTransfer stockTransfer;
    private final ListItemModel seed;
    private final String iconFile;
    private final Cloner cloner = new Cloner(1049500000);
    private final Hook hook = new Hook();
    private final Vector tiles = new Vector();
    private final Vector listeners = new Vector();
    private ListItemModel master;
    private boolean attached;

    /** Marks our tile and its clones for the wrapped clone factory and transfer. */
    private static final class TileData implements WidgetCloneData {
    }

    static boolean isHome(ViewModel v) {
        return v != null && v.get_targetId() == VIEW_ID && ("Sgm".equals(v.get_name())
                || "SimpleGridMenu".equals(v.get_name()));
    }

    HomeTile(ViewModel home, String icon) throws Exception {
        view = home;
        iconFile = icon;
        list = SettingsPage.findId(view, LIST_ID);
        if (!(list instanceof TemplateListModel) || !(list instanceof ContainerModel)) {
            throw new IllegalStateException("HOME list " + LIST_ID + " missing or of another type");
        }
        original = ((ContainerModel) list).getChildren();
        stockFactory = ((TemplateListModel) list).getWidgetCloneFactory();
        stockTransfer = ((TemplateListModel) list).getListItemTransfer();
        if (original == null || stockFactory == null || stockTransfer == null) {
            throw new IllegalStateException("HOME list without items, clone factory or transfer");
        }
        ListItemModel found = null;
        for (int i = 0; i < original.length && found == null; i++) {
            if (original[i] instanceof ListItemModel && original[i].get_width() > 0 && original[i].get_height() > 0) {
                found = (ListItemModel) original[i];
            }
        }
        if (found == null) {
            throw new IllegalStateException("no stock tile to copy");
        }
        seed = found;
        UiLog.log("HOME_TILE_SEED", describe(seed, 0));
        master = createTile();
    }

    /** The only changes to the factory list, before View.init (MenuHook.attach). */
    void attach() {
        try {
            ((TemplateListModel) list).setWidgetCloneFactory(hook);
            ((TemplateListModel) list).setListItemTransfer(hook);
            WidgetModel[] appended = new WidgetModel[original.length + 1];
            System.arraycopy(original, 0, appended, 0, original.length);
            appended[original.length] = master;
            ((ContainerModel) list).setChildren(appended);
            attached = true;
        } catch (Throwable error) {
            detach();
            throw new IllegalStateException(new StringBuffer("HOME tile attach rolled back: ").append(error).toString());
        }
        UiLog.log(new StringBuffer("HOME_TILE_ATTACHED stock=").append(original.length).toString());
    }

    void detach() {
        int failures = 0;
        for (int i = 0; i < listeners.size(); i++) {
            if (!removeTap(listeners.elementAt(i))) {
                failures++;
            }
        }
        listeners.removeAllElements();
        try {
            ((ContainerModel) list).setChildren(original);
        } catch (Throwable error) {
            failures++;
        }
        try {
            ((TemplateListModel) list).setWidgetCloneFactory(stockFactory);
            ((TemplateListModel) list).setListItemTransfer(stockTransfer);
        } catch (Throwable error) {
            failures++;
        }
        attached = false;
        UiLog.log(new StringBuffer("HOME_TILE_DETACHED failures=").append(failures).toString());
    }

    private static boolean removeTap(Object listener) {
        try {
            Tap tap = (Tap) listener;
            tap.controller.removeOutEventListener(tap);
            return true;
        } catch (Throwable error) {
            return false;
        }
    }

    boolean isAttached() {
        return attached;
    }

    ListItemModel tile() {
        return master;
    }

    ViewModel view() {
        return view;
    }

    /** A copy of the stock tile with our label, our icon and our tap; its own clone data marks it. */
    private ListItemModel createTile() throws Exception {
        ListItemModel item = (ListItemModel) cloner.copy(seed);
        ButtonModel button = SettingsPage.findButtonOf(item);
        if (button == null) {
            throw new IllegalStateException("stock tile has no button");
        }
        item.set_name("MSET_HOME_TILE");
        item.setListItemControl(new LocalListItemControl(1));
        item.set_existenceFlags(null);
        item.set_dynamicIndex(-1);
        item.set_limitation(-1);
        item.set_visible(true);
        item.set_enabled(true);
        item.set_availableInVariant(true);
        item.setCloneData(new TileData());
        DefaultListItemController itemController = new DefaultListItemController();
        item.setController(itemController);
        itemController.setWidget(item);
        TextAreaModel label = firstText(item);
        if (label != null) {
            label.set_text(TEXT);
            label.invalidate();
        }
        placeIcon(button);
        DefaultPushButtonController controller = new DefaultPushButtonController();
        button.setController(controller);
        controller.setWidget(button);
        button.set_predictiveActivation(false);
        button.set_buttonMode(ButtonModel.BUTTONMODE_DEFAULT);
        button.set_interactive(true);
        button.set_enabled(true);
        button.set_visible(true);
        Tap tap = new Tap(controller);
        controller.addOutEventListener(tap);
        listeners.addElement(tap);
        tiles.addElement(item);
        return item;
    }

    /** The stock tile's icon (its largest image smaller than the tile, any image class) becomes ours, same place. */
    private void placeIcon(ButtonModel button) {
        AbstractImage best = null;
        ContainerModel parent = null;
        Vector found = new Vector();
        images(button, null, found);
        int tileArea = seed.get_width() * seed.get_height();
        for (int i = 0; i < found.size(); i += 2) {
            AbstractImage image = (AbstractImage) found.elementAt(i);
            int area = image.get_width() * image.get_height();
            if (area > 0 && area < tileArea * 9 / 10 && (best == null || area > best.get_width() * best.get_height())) {
                best = image;
                parent = (ContainerModel) found.elementAt(i + 1);
            }
        }
        TileIcon icon = new TileIcon(iconFile);
        StaticImageUI ui = new StaticImageUI();
        icon.setUI(ui);
        ui.setWidget(icon);
        icon.set_name("MSET_TILE_ICON");
        icon.set_targetId(cloner.nextId());
        icon.set_enabled(true);
        icon.set_visible(true);
        icon.set_availableInVariant(true);
        icon.set_alpha(255);
        if (best != null) {
            icon.set_x(best.get_x());
            icon.set_y(best.get_y());
            icon.set_width(best.get_width());
            icon.set_height(best.get_height());
            WidgetModel[] kids = parent.getChildren();
            for (int i = 0; i < kids.length; i++) {
                if (kids[i] == best) {
                    kids[i] = icon;
                }
            }
            parent.setChildren(kids);
            UiLog.log(new StringBuffer("HOME_TILE_ICON replaced ").append(best.get_name()).append(' ')
                    .append(best.get_width()).append('x').append(best.get_height()).toString());
        } else {
            int size = Math.min(seed.get_width(), seed.get_height()) / 2;
            icon.set_x((seed.get_width() - size) / 2);
            icon.set_y((seed.get_height() - size) / 3);
            icon.set_width(size);
            icon.set_height(size);
            WidgetModel[] kids = ((ContainerModel) button).getChildren();
            WidgetModel[] more = new WidgetModel[(kids == null ? 0 : kids.length) + 1];
            if (kids != null) {
                System.arraycopy(kids, 0, more, 0, kids.length);
            }
            more[more.length - 1] = icon;
            ((ContainerModel) button).setChildren(more);
            UiLog.log("HOME_TILE_ICON added (no stock icon found)");
        }
        icon.enablePropertyChanged();
    }

    private static void images(WidgetModel node, ContainerModel parent, Vector out) {
        if (node instanceof AbstractImage) {
            out.addElement(node);
            out.addElement(parent);
        }
        if (node instanceof ContainerModel) {
            WidgetModel[] kids = ((ContainerModel) node).getChildren();
            for (int i = 0; kids != null && i < kids.length; i++) {
                images(kids[i], (ContainerModel) node, out);
            }
        }
    }

    private static TextAreaModel firstText(WidgetModel node) {
        if (node instanceof TextAreaModel) {
            return (TextAreaModel) node;
        }
        if (node instanceof ContainerModel) {
            WidgetModel[] kids = ((ContainerModel) node).getChildren();
            for (int i = 0; kids != null && i < kids.length; i++) {
                TextAreaModel t = firstText(kids[i]);
                if (t != null) {
                    return t;
                }
            }
        }
        return null;
    }

    /** One line per widget (class, name, size), for the log: the next build can be exact for this skin. */
    private static String describe(WidgetModel node, int depth) {
        StringBuffer b = new StringBuffer();
        for (int i = 0; i < depth; i++) {
            b.append("  ");
        }
        String cls = node.getClass().getName();
        b.append(cls.substring(cls.lastIndexOf('.') + 1)).append(' ').append(node.get_name()).append(' ')
                .append(node.get_x()).append(',').append(node.get_y()).append(' ').append(node.get_width()).append('x')
                .append(node.get_height());
        if (node instanceof ContainerModel && depth < 6) {
            WidgetModel[] kids = ((ContainerModel) node).getChildren();
            for (int i = 0; kids != null && i < kids.length; i++) {
                b.append('\n').append(describe(kids[i], depth + 1));
            }
        }
        return b.toString();
    }

    /** The HOME list clones its items while scrolling: ours are made here, the stock ones by the stock factory. */
    private final class Hook implements WidgetCloneFactory, ListItemTransfer {
        public WidgetCloneable createWidgetCloneable(WidgetCloneable source) {
            if (!(source.getCloneData() instanceof TileData)) {
                return stockFactory.createWidgetCloneable(source);
            }
            try {
                return (WidgetCloneable) createTile();
            } catch (Throwable error) {
                // on the HMI thread inside the list: never throw. HOME stays usable; no tile from the next start.
                UiLog.log("HOME_TILE_CLONE_FAILED tile off from the next start:", error);
                MenuHook.turnOff();
                return stockFactory.createWidgetCloneable((WidgetCloneable) seed);
            }
        }

        public void destroyWidgetCloneable(WidgetCloneable clone) {
            if (clone.getCloneData() instanceof TileData) {
                tiles.removeElement(clone);
                return;
            }
            stockFactory.destroyWidgetCloneable(clone);
        }

        public boolean transferData(ListItemModel item, int first, int second) {
            if (item.getCloneData() instanceof TileData) {
                return true;
            }
            return stockTransfer.transferData(item, first, second);
        }
    }

    private final class Tap implements OutEventListener {
        final de.vw.mib.widgets.controller.WidgetController controller;

        Tap(de.vw.mib.widgets.controller.WidgetController owner) {
            controller = owner;
        }

        public void outHMIEventFired(String event) {
            if ("released".equals(event)) {
                UiLog.log("HOME_TILE_TAP");
                Screens.openSettingsFrom(view);
            }
        }

        public void outIntegerEventFired(String event, int value) {
        }

        public void outBooleanEventFired(String event, boolean value) {
        }

        public void outStringEventFired(String event, String value) {
        }

        public void outPointEventFired(String event, int a, int b, int c, int d) {
        }

        public void outListItemEventFired(String event, int a, int b, int c, int d, String text, long number) {
        }

        public void outSpellerEventFired(String event, String text, int a, int b, int c) {
        }
    }
}
