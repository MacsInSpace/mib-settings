/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.mibsettings.vw;

import de.vw.mib.widgets.models.ContainerModel;
import de.vw.mib.widgets.models.WidgetModel;
import de.vw.mib.widgets.ui.WidgetUI;
import java.lang.reflect.Array;
import java.lang.reflect.Method;
import java.util.Enumeration;
import java.util.Hashtable;
import java.util.Vector;

/**
 * Copies factory widget subtrees (from SettingsPage, based on omonob's IndependentMenuViewBridge, GPL-3.0). Each copy
 * gets new targetIds from this cloner's range, so no factory event map points at it.
 */
final class Cloner {
    private final Hashtable copies = new Hashtable();
    private int nextId;

    Cloner(int firstId) {
        nextId = firstId;
    }

    int nextId() {
        return nextId++;
    }

    /**
     * Deep copy of a factory widget subtree: same classes, every get_/is_ property copied through its set_ twin,
     * references inside the subtree remapped to the copies, a fresh UI object of the same class, a new targetId.
     */
    WidgetModel copy(WidgetModel source) throws Exception {
        copies.clear();
        collect(source);
        Enumeration keys = copies.keys();
        while (keys.hasMoreElements()) {
            WidgetModel from = (WidgetModel) keys.nextElement();
            WidgetModel to = (WidgetModel) copies.get(from);
            Method[] pairs = accessors(from.getClass());
            for (int i = 0; i < pairs.length; i += 2) {
                pairs[i + 1].invoke(to, new Object[] {remap(pairs[i].invoke(from, new Object[0]))});
            }
            to.set_name(from.get_name());
            to.set_targetId(nextId++);
            if (from.getUI() != null) {
                WidgetUI ui = (WidgetUI) from.getUI().getClass().newInstance();
                to.setUI(ui);
                ui.setWidget(to);
            }
            if (from instanceof ContainerModel) {
                ((ContainerModel) to).setChildren((WidgetModel[]) remap(((ContainerModel) from).getChildren()));
            }
            to.enablePropertyChanged();
        }
        return (WidgetModel) copies.get(source);
    }

    /** Per widget class (copies have the class of their source): getter, setter, getter, setter, ... Built once. */
    private static final Hashtable ACCESSORS = new Hashtable();

    private static Method[] accessors(Class type) throws Exception {
        Method[] cached = (Method[]) ACCESSORS.get(type);
        if (cached != null) {
            return cached;
        }
        Vector found = new Vector();
        Method[] methods = type.getMethods();
        for (int i = 0; i < methods.length; i++) {
            Method getter = methods[i];
            String name = getter.getName();
            int prefix = name.startsWith("get_") ? 4 : name.startsWith("is_") ? 3 : 0;
            if (prefix == 0 || getter.getParameterTypes().length != 0 || name.equals("is_activated")) {
                continue;
            }
            try {
                Method setter = type.getMethod(new StringBuffer("set_").append(name.substring(prefix)).toString(),
                        new Class[] {getter.getReturnType()});
                found.addElement(getter);
                found.addElement(setter);
            } catch (NoSuchMethodException ignored) {
                // read-only property
            }
        }
        Method[] pairs = new Method[found.size()];
        found.copyInto(pairs);
        ACCESSORS.put(type, pairs);
        return pairs;
    }

    private void collect(WidgetModel from) throws Exception {
        WidgetModel to = (WidgetModel) from.getClass().newInstance();
        to.disablePropertyChanged();
        copies.put(from, to);
        if (from instanceof ContainerModel) {
            WidgetModel[] children = ((ContainerModel) from).getChildren();
            for (int i = 0; children != null && i < children.length; i++) {
                collect(children[i]);
            }
        }
    }

    private Object remap(Object value) {
        if (value instanceof WidgetModel) {
            // A reference out of the copied subtree (for example a popup elsewhere in the view) becomes null.
            return copies.get(value);
        }
        if (value instanceof WidgetModel[]) {
            WidgetModel[] old = (WidgetModel[]) value;
            Object array = Array.newInstance(value.getClass().getComponentType(), old.length);
            for (int i = 0; i < old.length; i++) {
                Array.set(array, i, old[i] == null ? null : copies.get(old[i]));
            }
            return array;
        }
        return value;
    }
}
