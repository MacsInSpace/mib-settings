/* SPDX-License-Identifier: GPL-3.0-or-later. Host test only: stand-ins for the unit's display classes. */
package org.mibsettings.audiold;

import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.*;
import org.objectweb.asm.*;

public final class Dummy {
    public interface Answer {
        /** An answer for this call, or null for the default one. first: its first argument when that is an int. */
        Object to(Object self, String method, Class<?> type, int first) throws Exception;
    }

    public static Answer answer = (o, m, t, i) -> null;
    private static final Map<Class<?>, Object> made = new HashMap<>();
    private static int count;

    /** Every method the generated classes answer comes here. */
    public static Object call(Object self, String method, Class<?> type, int first) throws Exception {
        Object a = answer.to(self, method, type, first);
        if (a != null) return a;
        if (type == boolean.class) return false;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        if (type == float.class) return 0f;
        if (type == double.class) return 0d;
        if (type == short.class) return (short) 0;
        if (type == byte.class) return (byte) 0;
        if (type == char.class) return (char) 0;
        if (type == void.class || type.isArray()) return null;
        if (type == String.class) return "";
        return of(type);
    }

    public static synchronized Object of(Class<?> c) throws Exception {
        Object o = made.get(c);
        if (o == null && !made.containsKey(c)) {
            o = fresh(c);
            made.put(c, o);
        }
        return o;
    }

    /** A new object of a generated subclass, no constructor run. */
    public static Object fresh(Class<?> c) throws Exception {
        if (c.isInterface()) {
            return java.lang.reflect.Proxy.newProxyInstance(Dummy.class.getClassLoader(), new Class<?>[] {c}, (p, m, a) -> {
                if (m.getName().equals("hashCode")) return System.identityHashCode(p);
                if (m.getName().equals("equals")) return p == a[0];
                if (m.getName().equals("toString")) return "dummy " + c.getName();
                return call(p, m.getName(), m.getReturnType(),
                        a != null && a[0] instanceof Integer ? (Integer) a[0] : 0);
            });
        }
        if (Modifier.isFinal(c.getModifiers()) || c.getName().startsWith("java.")) return null;
        String name = Type.getInternalName(c) + "$Dummy" + count++;
        ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        w.visit(Opcodes.V1_5, Opcodes.ACC_PUBLIC, name, null, Type.getInternalName(c), null);
        Set<String> done = new HashSet<>();
        Deque<Class<?>> todo = new ArrayDeque<>();
        for (Class<?> k = c; k != null && k != Object.class; k = k.getSuperclass()) todo.add(k);
        while (!todo.isEmpty()) {
            Class<?> k = todo.poll();
            todo.addAll(Arrays.asList(k.getInterfaces()));
            for (Method m : k.getDeclaredMethods()) {
                int mod = m.getModifiers();
                String d = Type.getMethodDescriptor(m);
                boolean seen = !(Modifier.isPrivate(mod) || Modifier.isStatic(mod)) && !done.add(m.getName() + d);
                if (seen || Modifier.isPrivate(mod) || Modifier.isStatic(mod) || Modifier.isFinal(mod)) continue;
                Type r = Type.getReturnType(m);
                MethodVisitor v = w.visitMethod(mod & (Modifier.PUBLIC | Modifier.PROTECTED), m.getName(), d, null, null);
                v.visitCode();
                v.visitVarInsn(Opcodes.ALOAD, 0);
                v.visitLdcInsn(m.getName());
                boolean prim = r.getSort() < Type.ARRAY;
                if (prim) v.visitFieldInsn(Opcodes.GETSTATIC, box(r), "TYPE", "Ljava/lang/Class;");
                else v.visitLdcInsn(r);
                Class<?>[] args = m.getParameterTypes();
                if (args.length > 0 && args[0] == int.class) v.visitVarInsn(Opcodes.ILOAD, 1);
                else v.visitInsn(Opcodes.ICONST_0);
                v.visitMethodInsn(Opcodes.INVOKESTATIC, "org/mibsettings/audiold/Dummy", "call",
                        "(Ljava/lang/Object;Ljava/lang/String;Ljava/lang/Class;I)Ljava/lang/Object;", false);
                if (r.getSort() == Type.VOID) {
                    v.visitInsn(Opcodes.POP);
                } else {
                    v.visitTypeInsn(Opcodes.CHECKCAST, prim ? box(r) : r.getInternalName());
                    if (prim) v.visitMethodInsn(Opcodes.INVOKEVIRTUAL, box(r), r.getClassName() + "Value", "()" + r, false);
                }
                v.visitInsn(r.getOpcode(Opcodes.IRETURN));
                v.visitMaxs(0, 0);
                v.visitEnd();
            }
        }
        w.visitEnd();
        Class<?> made = MethodHandles.privateLookupIn(c, MethodHandles.lookup()).defineClass(w.toByteArray());
        Field u = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe");
        u.setAccessible(true);
        return ((sun.misc.Unsafe) u.get(null)).allocateInstance(made);
    }

    private static String box(Type t) {
        switch (t.getSort()) {
            case Type.VOID: return "java/lang/Void";
            case Type.BOOLEAN: return "java/lang/Boolean";
            case Type.CHAR: return "java/lang/Character";
            case Type.BYTE: return "java/lang/Byte";
            case Type.SHORT: return "java/lang/Short";
            case Type.INT: return "java/lang/Integer";
            case Type.FLOAT: return "java/lang/Float";
            case Type.LONG: return "java/lang/Long";
            default: return "java/lang/Double";
        }
    }
}
