/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * Based on org.omonob.cpmap.ui.IndependentMenuViewBridge from omonob/MHI2-Carplay-Maps (src/vc-menu, commit 5ba6f7f,
 * GPL-3.0), the "Virtual Cockpit settings" page in App-Connect > Settings. Changes for pmcp: only the 1280x640 VW skin
 * path (MU1161 HIGH_GP_VW_Skin_A), rows come from Setting objects, one note line under the rows instead of the
 * confirmation popup, a guarded detach that restores each part separately, and no font, profile or language tables.
 *
 * mib-settings changes: the page has a screen of its own (OwnView) instead of an entry in App-Connect > Settings, rows come from Pages (registered .msd apps, links to an app), shown in one scrolling native
 * list (a clone of the factory drop-down list, like the choices), Back goes up one level before it closes the page,
 * unused rows are hidden, widget names MSET_*.
 */
package org.mibsettings.vw;

import de.vw.mib.widgets.Container;
import de.vw.mib.widgets.WidgetList;
import de.vw.mib.widgets.controller.DefaultInactiveAreaController;
import de.vw.mib.widgets.controller.DefaultListItemController;
import de.vw.mib.widgets.controller.DefaultPushButtonController;
import de.vw.mib.widgets.controller.DefaultPushUpController;
import de.vw.mib.widgets.controller.DefaultWidgetListController;
import de.vw.mib.widgets.event.OutEventListener;
import de.vw.mib.widgets.models.AbstractButtonModel;
import de.vw.mib.widgets.models.AbstractTextModel;
import de.vw.mib.widgets.models.ButtonModel;
import de.vw.mib.widgets.models.ContainerModel;
import de.vw.mib.widgets.models.DropDownButtonModel;
import de.vw.mib.widgets.models.DropDownModel;
import de.vw.mib.widgets.models.InactiveAreaModel;
import de.vw.mib.widgets.models.ListItemModel;
import de.vw.mib.widgets.models.PushUpModel;
import de.vw.mib.widgets.models.TemplateListModel;
import de.vw.mib.widgets.models.TextAreaModel;
import de.vw.mib.widgets.models.ViewModel;
import de.vw.mib.widgets.models.WidgetListModel;
import de.vw.mib.widgets.models.WidgetModel;
import de.vw.mib.widgets.ui.ContainerUI;
import java.util.Vector;

/**
 * A native-looking settings page that covers our own copy of the factory setup screen (OwnView, view SMI_SETUP_MAIN).
 * Nothing new is loaded from the skin: every widget is a clone of a widget of that view (found by its targetId), with
 * our own controllers and listeners. The view gets two more children, the page and the choice popup; detach puts the
 * original array back.
 *
 * Every lookup happens before the first change. A missing donor, an unexpected type or another canvas size throws in
 * the constructor (MenuHook logs it).
 */
final class SettingsPage {
    // targetIds of the donors in Resources/skin1/viewhandler.zip:Ssm_5458.jxe (each present once, MU1161 and MU1367)
    static final int ID_GREY_BAR = 56030257;       // the visible grey bar image of a row (row width and height)
    static final int ID_SELECTOR = 40267630;       // DropDownButton "connection type" (row look, popup, touch layer)
    static final int ID_PLAIN_ENTRY = 4894361;     // button of the SelectDevice entry (its label is our note line)
    static final int ID_BACKGROUND = 69892873;     // view background image
    static final int ID_HEADLINE = 19482720;       // headline with title and back button
    static final int ID_FRAME = 96892073;          // line under the headline
    static final int MAX_CHOICES = 6;
    // The layout is drawn for the VW 1280x640 skin and scaled to the canvas it finds: 800x480 on the SEAT 8" skin
    // (ScreenRes=1). The factory widgets come from the skin itself, so only our positions scale.
    static final int VIEW_WIDTH = 1280;
    static final int VIEW_HEIGHT = 640;
    static final int ROW_PITCH = 91;
    static final int PANEL_X = 30;
    static final int PANEL_Y = 84;
    static final int PANEL_HEIGHT = 549;

    static final int MAX_ROWS = Pages.ROWS; // rows built once; a longer app gets "More" as its last row
    static final int VISIBLE_ROWS = 5;      // list height; the rest scrolls
    static final int LABEL_WIDTH = 640;
    static final int VALUE_X = 720;
    static final int ACTION_ROW = 100;      // 100 .. 100+MAX_ROWS-1
    static final int ACTION_CHOICE = 10;    // 10 .. 10+MAX_CHOICES-1
    static final int ACTION_DISMISS = 20;
    static final int ACTION_BACK = 61;
    static final int ACTION_PAGE_TOUCH = 90;

    private Setting[] settings = new Setting[0];
    private final Pages pages;
    private final ViewModel view;
    /** The factory row's size, read once: scripts of the copied view must not change our rows later. */
    private final int rowWidth;
    private final int rowHeight;
    /** The canvas, and the layout scaled to it (equal to the constants above on 1280x640). */
    private final int viewW;
    private final int viewH;
    private final int pitch;
    private final int panelX;
    private final int panelY;
    private final int panelHeight;
    private final WidgetModel[] originalViewChildren;
    private final Container page;
    private final Container panel;
    private final TextAreaModel pageTitle;
    private final TextAreaModel note;
    private final WidgetList rowList;
    private final ListItemModel[] rowItems;
    private final ButtonModel[] rows;
    private final TextAreaModel[] names;
    private final TextAreaModel[] values;

    private final Container popup;
    private final DropDownModel popupBackground;
    private final WidgetList choiceList;
    private final ListItemModel[] choiceItems = new ListItemModel[MAX_CHOICES];
    private final ButtonModel[] options = new ButtonModel[MAX_CHOICES];
    private final TextAreaModel[] optionLabels = new TextAreaModel[MAX_CHOICES];

    private final Vector listeners = new Vector();
    private final Cloner cloner = new Cloner(1049000000);
    private int activeRow = -1;
    private String noteText = "";
    private boolean attached;

    SettingsPage(ViewModel target, Pages source) throws Exception {
        view = target;
        pages = source;
        viewW = view.get_width();
        viewH = view.get_height();
        if (!supportedCanvas(viewW, viewH)) {
            throw new IllegalStateException(new StringBuffer("Unsupported canvas ").append(viewW).append('x')
                    .append(viewH).toString());
        }
        panelX = sx(PANEL_X);
        panelY = sy(PANEL_Y);
        panelHeight = sy(PANEL_HEIGHT);

        // ---- every factory lookup first, nothing changed yet ----
        WidgetModel greyBar = required(view, ID_GREY_BAR);
        rowWidth = greyBar.get_width();
        rowHeight = greyBar.get_height();
        if (panelX + rowWidth > viewW || rowWidth < sx(600) || rowHeight < sy(64) || rowHeight > 100) {
            throw new IllegalStateException(new StringBuffer("OEM grey-bar bounds ").append(rowWidth).append('x')
                    .append(rowHeight).toString());
        }
        // rows never closer than the skin's own row is tall
        pitch = Math.max(sy(ROW_PITCH), viewW == VIEW_WIDTH ? 0 : rowHeight);
        if (VISIBLE_ROWS * pitch > panelHeight - sy(80) || ACTION_ROW + MAX_ROWS > 1000) {
            throw new IllegalStateException("Row count");
        }
        originalViewChildren = view.getChildren();
        if (originalViewChildren == null) {
            throw new IllegalStateException("Factory children missing");
        }
        WidgetModel rowDonor = required(view, ID_SELECTOR);
        if (!(rowDonor instanceof DropDownButtonModel) || !(rowDonor instanceof ButtonModel)) {
            throw new IllegalStateException("Selector type");
        }
        WidgetModel noteDonor = find(required(view, ID_PLAIN_ENTRY), "TextLabel");
        if (!(noteDonor instanceof TextAreaModel)) {
            throw new IllegalStateException("Native entry label missing");
        }
        DropDownModel dropDownDonor = ((DropDownButtonModel) rowDonor).get_dropDownRef();
        if (dropDownDonor == null || dropDownDonor.get_dropDownListRef() == null) {
            throw new IllegalStateException("OEM DropDown template missing");
        }
        if (!(dropDownDonor.get_dropDownListRef() instanceof WidgetList)) {
            throw new IllegalStateException("OEM DropDown list type");
        }
        InactiveAreaModel touchDonor = ((DropDownButtonModel) rowDonor).get_inactiveAreaRef();
        if (touchDonor == null) {
            throw new IllegalStateException("OEM inactive area missing");
        }
        WidgetModel itemDonor = findListItem(dropDownDonor.get_dropDownListRef());
        if (itemDonor == null || findButton(itemDonor) == null || find(findButton(itemDonor), "RowLabel") == null) {
            throw new IllegalStateException("OEM list item template missing");
        }
        WidgetModel backgroundDonor = required(view, ID_BACKGROUND);
        WidgetModel headlineDonor = required(view, ID_HEADLINE);
        WidgetModel frameDonor = required(view, ID_FRAME);
        if (!(headlineDonor instanceof ContainerModel) || find(headlineDonor, "TextLabel") == null
                || findButton(headlineDonor) == null) {
            throw new IllegalStateException("Headline template");
        }

        // ---- clones (still detached from the factory tree) ----
        page = container("MSET_SETTINGS_PAGE", 0, 0, viewW, viewH);
        WidgetModel background = cloneTree(backgroundDonor);
        geometry(background, 0, 0, viewW, viewH);
        // Full-screen layer under the rows: a touch outside them must not reach the factory widgets below the page.
        InactiveAreaModel pageTouch = (InactiveAreaModel) cloneTree(touchDonor);
        geometry(pageTouch, 0, 0, viewW, viewH);
        pageTouch.set_exclusionArea(new de.vw.mib.graphics.Rectangle());
        DefaultInactiveAreaController pageTouchController = new DefaultInactiveAreaController();
        pageTouch.setController(pageTouchController);
        pageTouchController.setWidget(pageTouch);
        listen(pageTouch, pageTouchController, ACTION_PAGE_TOUCH);
        ContainerModel headline = (ContainerModel) cloneTree(headlineDonor);
        pageTitle = (TextAreaModel) find(headline, "TextLabel");
        push(findButton(headline), ACTION_BACK);
        WidgetModel frame = cloneTree(frameDonor);
        geometry(frame, 0, sy(82), viewW, sy(16));
        panel = container("MSET_SETTINGS_ROWS", panelX, panelY, sx(1139), panelHeight);
        rowList = (WidgetList) cloneTree(dropDownDonor.get_dropDownListRef());
        rowList.set_name("MSET_ROWS");
        plainList(rowList);
        DefaultWidgetListController rowListController = new DefaultWidgetListController();
        rowList.setController(rowListController);
        rowListController.setWidget(rowList);
        rowItems = new ListItemModel[MAX_ROWS];
        rows = new ButtonModel[MAX_ROWS];
        names = new TextAreaModel[MAX_ROWS];
        values = new TextAreaModel[MAX_ROWS];
        for (int i = 0; i < MAX_ROWS; i++) {
            rows[i] = (ButtonModel) cloneTree(rowDonor);
            names[i] = (TextAreaModel) find(rows[i], "TextLabel");
            values[i] = (TextAreaModel) find(rows[i], "CurrentConnectiontype");
            if (names[i] == null || values[i] == null) {
                throw new IllegalStateException("Exact selector labels missing");
            }
            // The native selector look with our own push event and popup; no link to the factory state machine.
            ((DropDownButtonModel) rows[i]).set_dropDownRef(null);
            ((DropDownButtonModel) rows[i]).set_inactiveAreaRef(null);
            ((DropDownButtonModel) rows[i]).set_openDropDown(false);
            geometry(rows[i], 0, 0, sx(1139), rowHeight);
            push(rows[i], ACTION_ROW + i);
            // each row is a native list item (a clone of the drop-down's item) holding the selector-look button
            rowItems[i] = (ListItemModel) cloneTree(itemDonor);
            listItem(rowItems[i], rows[i], "MSET_ROW_ITEM");
            rowItems[i].setChildren(new WidgetModel[] {rows[i]});
            geometry(rowItems[i], 0, i * pitch, sx(1139), pitch);
        }
        rowList.setChildren(rowItems);
        note = (TextAreaModel) cloneTree(noteDonor);
        normalizeText(note, 100, true);
        panel.setChildren(new WidgetModel[] {rowList, note});
        page.setChildren(new WidgetModel[] {background, pageTouch, frame, (WidgetModel) headline, panel});

        popup = container("MSET_CHOICE_POPUP", 0, 0, viewW, viewH);
        InactiveAreaModel dismiss = (InactiveAreaModel) cloneTree(touchDonor);
        geometry(dismiss, 0, 0, viewW, viewH);
        dismiss.set_exclusionArea(new de.vw.mib.graphics.Rectangle());
        DefaultInactiveAreaController dismissController = new DefaultInactiveAreaController();
        dismiss.setController(dismissController);
        dismissController.setWidget(dismiss);
        listen(dismiss, dismissController, ACTION_DISMISS);
        // The complete native DropDown graph (skin, insets, option pitch), never a stretched button.
        popupBackground = (DropDownModel) cloneTree(dropDownDonor);
        popupBackground.set_name("MSET_DROPDOWN");
        popupBackground.set_closeAutomatically(false);
        popupBackground.set_closeMode(PushUpModel.CLOSEMODE_IMMEDIATE);
        DefaultPushUpController popupController = new DefaultPushUpController();
        popupBackground.setController(popupController);
        popupController.setWidget(popupBackground);
        choiceList = (WidgetList) popupBackground.get_dropDownListRef();
        choiceList.set_name("MSET_CHOICES");
        plainList(choiceList);
        geometry(choiceList, sx(26), sy(23), sx(562), panelHeight);
        DefaultWidgetListController listController = new DefaultWidgetListController();
        choiceList.setController(listController);
        listController.setWidget(choiceList);
        WidgetModel[] itemNodes = new WidgetModel[MAX_CHOICES];
        for (int i = 0; i < MAX_CHOICES; i++) {
            choiceItems[i] = (ListItemModel) cloneTree(itemDonor);
            options[i] = findButton(choiceItems[i]);
            optionLabels[i] = (TextAreaModel) find(options[i], "RowLabel");
            if (optionLabels[i] == null) {
                throw new IllegalStateException("Native option label missing");
            }
            geometry(options[i], 0, 0, sx(562), sy(94));
            push(options[i], ACTION_CHOICE + i);
            listItem(choiceItems[i], options[i], "MSET_CHOICE_ITEM");
            geometry(choiceItems[i], 0, i * pitch, sx(562), sy(94));
            itemNodes[i] = choiceItems[i];
        }
        choiceList.setChildren(itemNodes);
        popupBackground.setChildren(new WidgetModel[] {choiceList});
        popup.setChildren(new WidgetModel[] {dismiss, popupBackground});
        popup.set_visible(false);
        pages.reload();
        noteText = pages.hint();
        fill();
    }

    /** A static native list: our items as children, no ASL list control, touch and rotary scrolling. */
    private static void plainList(WidgetList list) {
        list.setListControl(null);
        list.setListItemTransfer(null);
        list.set_cursorImageRef(null);
        list.set_followItemRefs(null);
        list.set_letterScrollingIndicatorRef(null);
        list.set_letterScrollingTextRef(null);
        list.set_listControlEnabled(false);
        list.set_followMode(false);
        list.set_dragDropEnabled(false);
        list.set_letterScrollingEnabled(false);
        list.set_listViewObserverEnabled(false);
        list.set_dynamicItemSize(false);
        list.set_cyclicScrolling(false);
        list.set_interactive(true);
        list.set_orientation(WidgetListModel.ORIENTATION_VERTICAL);
        list.set_scrollTypeTouch(TemplateListModel.SCROLLTYPETOUCH_STEPLESS);
        list.set_scrollTypeRotary(TemplateListModel.SCROLLTYPEROTARY_LAST_ELEMENT);
        list.set_forwardPressDelay(120);
        list.set_padding(new de.vw.mib.graphics.Insets(0, 0, 0, 0));
        list.set_spacingVertical(-3);
        list.set_spacingHorizontal(0);
        list.set_spacingPage(0);
        list.set_separatorMode(WidgetListModel.SEPARATOR_MODE_ENABLED);
    }

    /** One static list item: no ASL index, rotary focus on its button, no activated mark (the value is ours). */
    private static void listItem(ListItemModel item, ButtonModel button, String name) {
        item.set_name(name);
        item.setListItemControl(null);
        item.set_dynamicIndex(-1);
        item.set_existenceFlags(null);
        item.set_subItemRefs(null);
        item.set_dummyContentRef(null);
        item.set_effectWidgetRefs(null);
        item.set_dynamicResizeWidgetRef(null);
        item.set_dynamicResizeDirection(ListItemModel.DYNAMICRESIZEDIRECTION_NONE);
        item.set_numberContainerRef(null);
        item.set_numberTextRef(null);
        item.set_selectable(true);
        item.set_draggable(false);
        item.set_lockable(false);
        item.set_selectedButtonRefs(new AbstractButtonModel[] {button});
        // The saved value belongs to the Setting, not to an ASL list: rotary focus (selected) and the current-value
        // mark (activated) stay separate.
        item.set_activatedButtonRefs(new AbstractButtonModel[0]);
        item.set_activatedIndex(-1);
        item.set_limitation(-1);  // no cap on the item's count (the donor's may be 0)
        DefaultListItemController controller = new DefaultListItemController();
        item.setController(controller);
        controller.setWidget(item);
    }

    /**
     * Called from MenuHook at the start of AbstractViewHandler.init(), before the factory View.init(): its
     * initialization then builds list caches and touch delegation for our widgets too. The page is up from here on:
     * nothing of the copied screen is ever seen.
     */
    void attach() {
        Saver.listener = saveResult;
        try {
            view.setChildren(append(append(originalViewChildren, page), popup));
            attached = true;
        } catch (Throwable error) {
            detach();
            throw new IllegalStateException(new StringBuffer("attach rolled back: ").append(error).toString());
        }
        UiLog.log(new StringBuffer("PAGE_ATTACHED rows=").append(settings.length).toString());
    }

    void detach() {
        int failures = 0;
        for (int i = 0; i < listeners.size(); i++) {
            if (!removeListener(listeners.elementAt(i))) {
                failures++;
            }
        }
        listeners.removeAllElements();
        try {
            view.setChildren(originalViewChildren);
        } catch (Throwable error) {
            failures++;
            UiLog.log("DETACH_VIEW_FAILED", error);
        }
        attached = false;
        if (Saver.listener == saveResult) {
            Saver.listener = null;
        }
        UiLog.log(new StringBuffer("PAGE_DETACHED failures=").append(failures).toString());
    }

    private static boolean removeListener(Object listener) {
        try {
            Action action = (Action) listener;
            action.controller.removeOutEventListener(action);
            return true;
        } catch (Throwable error) {
            return false;
        }
    }

    /** AbstractViewHandler.activate() finished: shown, or shown again after something covered it. Same level. */
    void activated() throws Exception {
        if (!attached) {
            return;
        }
        closePopup();
        fill();
        page.repaint();
        UiLog.log("PAGE_SHOWN");
    }

    int listenerCount() {
        return listeners.size();
    }

    boolean isAttached() {
        return attached;
    }

    boolean isPageVisible() {
        return page.is_visible();
    }

    boolean isPopupVisible() {
        return popup.is_visible();
    }

    String noteText() {
        return noteText;
    }

    /** Host tests: every shown row, label, value and choice that reaches outside w x h, or "" when all fit. */
    String boundsReport(int w, int h) {
        StringBuffer out = new StringBuffer();
        for (int i = 0; i < rows.length; i++) {
            if (i < settings.length && i < VISIBLE_ROWS) {
                outside(out, "row", i, rows[i], w, h);
                outside(out, "name", i, names[i], w, h);
                outside(out, "value", i, values[i], w, h);
            }
        }
        if (popup.is_visible()) {
            for (int i = 0; i < MAX_CHOICES; i++) {
                if (options[i].is_visible()) {
                    outside(out, "choice", i, options[i], w, h);
                }
            }
        }
        return out.toString();
    }

    private static void outside(StringBuffer out, String what, int index, WidgetModel widget, int w, int h) {
        de.vw.mib.graphics.Rectangle r = new de.vw.mib.graphics.Rectangle();
        widget.getAbsBounds(r);
        if (r.x < 0 || r.y < 0 || r.x + r.width > w || r.y + r.height > h) {
            out.append(what).append(index).append('=').append(r.x).append(',').append(r.y).append(',').append(r.width).append('x')
                    .append(r.height).append(' ');
        }
    }

    String rowValue(int row) {
        return values[row].get_text();
    }

    /** The canvases a skin is known to draw this page on: VW 1280x640 and the SEAT 8" 800x480. */
    static boolean supportedCanvas(int w, int h) {
        return (w == VIEW_WIDTH && h == VIEW_HEIGHT) || (w == 800 && h == 480);
    }

    /** A position or size of the 1280x640 layout, on this canvas (rounded; the same number on 1280x640). */
    private int sx(int v) {
        return (v * viewW + VIEW_WIDTH / 2) / VIEW_WIDTH;
    }

    private int sy(int v) {
        return (v * viewH + VIEW_HEIGHT / 2) / VIEW_HEIGHT;
    }

    /** Texts and the geometry the factory layout may have changed during init/activate. */
    private void fill() {
        settings = pages.rows();
        pageTitle.set_text(pages.title());
        pageTitle.set_alignmentHorizontal(AbstractTextModel.ALIGNMENTHORIZONTAL_LEFT);
        pageTitle.invalidate();
        int width = rowWidth;
        int height = rowHeight;
        geometry(panel, panelX, panelY, width, panelHeight);
        int shown = Math.min(settings.length, VISIBLE_ROWS);
        int listHeight = Math.max(shown, 1) * pitch + (height - pitch);
        geometry(rowList, 0, 0, width, listHeight);
        rowList.set_spacingVertical(pitch - height);
        for (int i = 0; i < rows.length; i++) {
            boolean used = i < settings.length;
            geometry(rowItems[i], 0, i * pitch, width, height);
            geometry(rows[i], 0, 0, width, height);
            resizeBackground(rows[i]);
            // wider label column than the factory selector: the labels are the long part, the values are short
            names[i].set_x(sx(30));
            names[i].set_width(sx(LABEL_WIDTH));
            values[i].set_x(sx(VALUE_X));
            values[i].set_width(sx(1047) - sx(VALUE_X));
            WidgetModel arrow = find(rows[i], "ArrowGlowContainer");
            if (arrow != null) {
                arrow.set_x(sx(1067));
            }
            WidgetModel separator = find(rows[i], "Separator");
            if (separator != null) {
                separator.set_x(sx(VALUE_X) - sx(31));
            }
            rowItems[i].set_visible(used);
            rowItems[i].set_selectable(used);
            rows[i].set_visible(used);
            names[i].set_text(used ? settings[i].label() : "");
            values[i].set_text(used ? valueText(settings[i]) : "");
            names[i].set_alignmentHorizontal(AbstractTextModel.ALIGNMENTHORIZONTAL_LEFT);
            values[i].set_alignmentHorizontal(AbstractTextModel.ALIGNMENTHORIZONTAL_LEFT);
            int alpha = used && settings[i].readOnlyReason() != null ? 110 : 255;
            names[i].set_alpha(alpha);
            values[i].set_alpha(alpha);
            names[i].invalidate();
            values[i].invalidate();
            rows[i].repaint();
        }
        // The list counts its rows from each item's own count (there is no ASL list control to give it): 1 for a
        // used row, 0 for an unused one, so scrolling ends at the last used row. itemsInserted(-, -, n) is the public
        // way a list control sets it (count = n) and tells the list.
        for (int i = 0; i < rowItems.length; i++) {
            int n = i < settings.length ? 1 : 0;
            if (rowItems[i].getItemCount() != n) {
                rowItems[i].itemsInserted(0, 0, n);
            }
        }
        rowList.invalidateList();
        rowList.validateList();
        geometry(note, sx(30), listHeight + sy(16), width - sx(60), panelHeight - listHeight - sy(16));
        note.set_alignmentHorizontal(AbstractTextModel.ALIGNMENTHORIZONTAL_LEFT);
        note.set_text(noteText);
        note.invalidate();
    }

    private static String valueText(Setting setting) {
        return setting.valueText();
    }

    private String openHint() {
        return pages.hint();
    }

    /** Another level (open, app, back): start at the top of the list. */
    private void toTop() {
        rowList.setViewportY(0);
        rowList.repaint();
    }

    int rowCount() {
        return settings.length;
    }

    /** Host test: how far the list scrolls, as the factory list computes its end (item count, last item's bottom). */
    int scrollLimit() {
        int last = rowList.get_itemCount() - 1;
        if (last < 0) {
            return 0;
        }
        int end = rowList.getItemY(last) + rowList.getItemHeight(last);
        return Math.max(0, end - rowList.getViewport().height);
    }

    /** Host test: the list's own numbers, for a failure message. */
    String scrollInfo() {
        int last = rowList.get_itemCount() - 1;
        return new StringBuffer("n=").append(last + 1).append(" y=").append(last < 0 ? -1 : rowList.getItemY(last))
                .append(" h=").append(last < 0 ? -1 : rowList.getItemHeight(last)).append(" viewport=")
                .append(rowList.getViewport().height).append(" list=").append(rowList.get_height())
                .append(" item0 exist=").append(rowItems[0].getExistenceItemCount()).append(" count=")
                .append(rowItems[0].getItemCount()).append(" sub=").append(rowItems[0].isSubItem())
                .append(" kids=").append(rowList.getChildren().length).append(" class=")
                .append(rowList.getClass().getName()).toString();
    }

    private void setNote(String text) {
        noteText = text == null ? "" : text;
        note.set_text(noteText);
        note.invalidate();
    }

    private void openChoices(int row) {
        activeRow = row;
        Setting setting = settings[row];
        int count = setting.count();
        int current = setting.current();
        choiceList.set_visible(true);
        choiceList.set_height(count * pitch + sy(3));
        popupBackground.set_height(count * pitch + sy(50));
        for (int i = 0; i < MAX_CHOICES; i++) {
            boolean visible = i < count;
            boolean allowed = visible && setting.blocked(i) == null;
            // A disabled native widget passes its tap to the dismiss layer: keep it enabled, draw it grey and refuse
            // it in action() (and again in the Setting).
            choiceItems[i].set_visible(visible);
            options[i].set_visible(visible);
            options[i].set_enabled(true);
            options[i].set_selected(false);
            optionLabels[i].set_text(visible ? setting.choice(i) : "");
            optionLabels[i].set_alpha(allowed ? 255 : 96);
            optionLabels[i].invalidate();
            options[i].repaint();
        }
        // Visibility changes initialize the native list viewport: show first, then set the position.
        popup.set_visible(true);
        choiceList.validateList();
        if (current >= 0) {
            choiceList.setActivatedIndex(current);
            choiceList.set_selectedIndex(current);
        }
        popupBackground.set_layoutAutomatically(true);
        popupBackground.setAutoLayoutArea(new de.vw.mib.graphics.Rectangle(0, panelY, viewW, panelHeight));
        de.vw.mib.graphics.Rectangle anchor = new de.vw.mib.graphics.Rectangle();
        rows[row].getAbsBounds(anchor);
        popupBackground.setArrowDestinationArea(anchor);
        popupBackground.set_visible(true);
        choiceList.setViewportY(0);
        for (int i = 0; i < count; i++) {
            options[i].set_activated(i == current);
        }
        popup.repaint();
        UiLog.log(new StringBuffer("CHOICES_OPEN row=").append(row).append(" current=").append(current).toString());
    }

    private void closePopup() {
        popupBackground.set_visible(false);
        popup.set_visible(false);
        activeRow = -1;
    }

    private void choose(int choice) {
        Setting setting = settings[activeRow];
        if (choice >= setting.count()) {
            return;
        }
        String reason = setting.blocked(choice);
        closePopup();
        if (reason != null) {
            setNote(reason);
            UiLog.log("CHOICE_BLOCKED", reason);
            return;
        }
        try {
            setNote(setting.select(choice));
        } catch (Throwable error) {
            String message = error.getMessage();
            setNote(message == null || message.length() == 0 ? "Not saved." : message);
            UiLog.log("SAVE_FAILED", error);
        }
        fill();
    }

    /** Every touch of our widgets ends here, on the HMI thread. Nothing thrown leaves it. */
    void action(int action) {
        try {
            if (action == ACTION_BACK) {
                closePopup();
                if (pages.back()) {
                    noteText = "";
                    fill();
                    setNote(openHint());
                    toTop();
                    page.repaint();
                    UiLog.log("PAGE_UP");
                } else {
                    UiLog.log("PAGE_CLOSE");
                    Screens.backToHome();
                }
            } else if (action == ACTION_DISMISS) {
                closePopup();
            } else if (action >= ACTION_ROW && action < ACTION_ROW + settings.length) {
                Setting row = settings[action - ACTION_ROW];
                if (row.isLink()) {
                    pages.follow(row);
                    noteText = "";
                    fill();
                    setNote(openHint());
                    toTop();
                    page.repaint();
                } else if (row.readOnlyReason() != null) {
                    // no list of choices that can't be picked: say why
                    setNote(row.readOnlyReason());
                    UiLog.log("ROW_READ_ONLY", row.label());
                } else {
                    fill();
                    openChoices(action - ACTION_ROW);
                }
            } else if (action >= ACTION_CHOICE && action < ACTION_CHOICE + MAX_CHOICES && activeRow >= 0) {
                choose(action - ACTION_CHOICE);
            }
        } catch (Throwable error) {
            UiLog.log("ACTION_FAILED", error);
            try {
                closePopup();
                setNote("Error, see /tmp/mib-settings-ui.log.");
            } catch (Throwable ignored) {
                // the page stays as it is; Back still works
            }
        }
    }

    /** A save ended (HMI thread): read the stores again, check the value is there, say so under the rows. */
    private final Saver.Done saveResult = new Saver.Done() {
        public void saved(String key, String value, boolean ok, String message) {
            if (!attached) {
                return;
            }
            try {
                pages.refresh();
                fill();
                MsdSetting row = null;
                for (int i = 0; i < settings.length; i++) {
                    if (settings[i] instanceof MsdSetting && ((MsdSetting) settings[i]).key().equals(key)) {
                        row = (MsdSetting) settings[i];
                    }
                }
                String now = row == null ? null : row.storedValue();
                if (row != null && row.isAction()) {
                    // an app's script ran: its last line says what happened
                    if (ok) {
                        setNote(message.length() == 0 ? "Done." : message);
                    } else {
                        setNote(new StringBuffer("Not done: ").append(message.length() == 0 ? "the script failed"
                                : message).toString());
                    }
                } else if (ok && row != null && value.equals(now)) {
                    setNote(row.savedText());
                } else if (ok && row == null) {
                    setNote("Saved.");
                } else if (ok) {
                    setNote(new StringBuffer("Not saved: the file reads ").append(now).append('.').toString());
                } else {
                    setNote(new StringBuffer("Not saved: ").append(message.length() == 0 ? "setter failed" : message)
                            .toString());
                }
                page.repaint();
                UiLog.log(new StringBuffer("SAVE_SHOWN ").append(key).append(" ok=").append(ok).append(" now=")
                        .append(now).toString());
            } catch (Throwable error) {
                UiLog.log("SAVE_SHOW_FAILED", error);
            }
        }
    };

    private final class Action implements OutEventListener {
        final de.vw.mib.widgets.controller.WidgetController controller;
        final int code;

        Action(de.vw.mib.widgets.controller.WidgetController owner, int value) {
            controller = owner;
            code = value;
        }

        public void outHMIEventFired(String event) {
            if ("released".equals(event)) {
                action(code);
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

    private Action listen(WidgetModel widget, de.vw.mib.widgets.controller.WidgetController controller, int code) {
        Action listener = new Action(controller, code);
        controller.addOutEventListener(listener);
        listeners.addElement(listener);
        return listener;
    }

    private Action push(ButtonModel button, int code) {
        DefaultPushButtonController controller = new DefaultPushButtonController();
        button.setController(controller);
        controller.setWidget(button);
        button.set_predictiveActivation(false);
        button.set_buttonMode(ButtonModel.BUTTONMODE_DEFAULT);
        button.set_interactive(true);
        return listen(button, controller, code);
    }

    private Container container(String name, int x, int y, int w, int h) {
        Container result = new Container();
        ContainerUI ui = new ContainerUI();
        result.setUI(ui);
        ui.setWidget(result);
        result.set_name(name);
        result.set_targetId(cloner.nextId());
        geometry(result, x, y, w, h);
        return result;
    }

    private static void geometry(WidgetModel widget, int x, int y, int w, int h) {
        widget.set_enabled(true);
        widget.set_visible(true);
        widget.set_availableInVariant(true);
        widget.set_layoutable(false);
        widget.set_alpha(255);
        widget.set_x(x);
        widget.set_y(y);
        widget.set_width(w);
        widget.set_height(h);
    }

    private static void normalizeText(TextAreaModel text, int height, boolean multiline) {
        text.set_height(height);
        text.set_baselineOffset(0);
        text.set_lineSpacing(0);
        text.set_padding(new de.vw.mib.graphics.Insets(0, 0, 0, 0));
        text.set_alignmentVertical(multiline ? TextAreaModel.ALIGNMENTVERTICAL_TOP : TextAreaModel.ALIGNMENTVERTICAL_CENTER);
        text.set_lineBreakMode(multiline ? TextAreaModel.LINEBREAKMODE_WORD : TextAreaModel.LINEBREAKMODE_NONE);
        text.set_visualLineCount(multiline ? 2 : 1);
    }

    private static void resizeBackground(ButtonModel button) {
        WidgetModel image = find(button, "ScaleImage");
        if (image != null) {
            geometry(image, 0, 0, button.get_width(), button.get_height());
        }
    }

    private static WidgetModel[] append(WidgetModel[] original, WidgetModel added) {
        WidgetModel[] result = new WidgetModel[original.length + 1];
        System.arraycopy(original, 0, result, 0, original.length);
        result[original.length] = added;
        return result;
    }

    private static WidgetModel required(WidgetModel root, int id) {
        WidgetModel result = findId(root, id);
        if (result == null) {
            throw new IllegalStateException(new StringBuffer("Missing stock template ").append(id).toString());
        }
        return result;
    }

    static WidgetModel findId(WidgetModel root, int id) {
        if (root.get_targetId() == id) {
            return root;
        }
        if (root instanceof ContainerModel) {
            WidgetModel[] children = ((ContainerModel) root).getChildren();
            for (int i = 0; children != null && i < children.length; i++) {
                WidgetModel result = findId(children[i], id);
                if (result != null) {
                    return result;
                }
            }
        }
        return null;
    }

    private static WidgetModel findListItem(WidgetModel root) {
        if (root instanceof ListItemModel) {
            return root;
        }
        if (root instanceof ContainerModel) {
            WidgetModel[] children = ((ContainerModel) root).getChildren();
            for (int i = 0; children != null && i < children.length; i++) {
                WidgetModel result = findListItem(children[i]);
                if (result != null) {
                    return result;
                }
            }
        }
        return null;
    }

    static ButtonModel findButtonOf(WidgetModel root) {
        return findButton(root);
    }

    private static ButtonModel findButton(WidgetModel root) {
        if (root instanceof ButtonModel) {
            return (ButtonModel) root;
        }
        if (root instanceof ContainerModel) {
            WidgetModel[] children = ((ContainerModel) root).getChildren();
            for (int i = 0; children != null && i < children.length; i++) {
                ButtonModel result = findButton(children[i]);
                if (result != null) {
                    return result;
                }
            }
        }
        return null;
    }

    static WidgetModel find(WidgetModel root, String name) {
        if (name.equals(root.get_name())) {
            return root;
        }
        if (root instanceof ContainerModel) {
            WidgetModel[] children = ((ContainerModel) root).getChildren();
            for (int i = 0; children != null && i < children.length; i++) {
                WidgetModel result = find(children[i], name);
                if (result != null) {
                    return result;
                }
            }
        }
        return null;
    }

    private WidgetModel cloneTree(WidgetModel source) throws Exception {
        return cloner.copy(source);
    }
}
