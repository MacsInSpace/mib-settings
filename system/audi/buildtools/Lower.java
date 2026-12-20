/* SPDX-License-Identifier: GPL-3.0-or-later. Host build tool, never installed on the unit. */
import java.nio.file.*;
import java.util.*;
import java.util.stream.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** javac --release 8 classes -> class version 46 for the unit's J9. Same refusals as the VW build's PatchMenuHook. */
public final class Lower {
    static void expect(boolean ok, String what) {
        if (!ok) throw new IllegalStateException(what);
    }

    public static void main(String[] args) throws Exception {
        Path in = Paths.get(args[0]);
        Path out = Paths.get(args[1]);
        List<Path> files;
        try (Stream<Path> s = Files.walk(in)) {
            files = s.filter(p -> p.toString().endsWith(".class")).sorted().collect(Collectors.toList());
        }
        expect(!files.isEmpty(), "no classes");
        for (Path f : files) {
            ClassNode n = new ClassNode();
            new ClassReader(Files.readAllBytes(f)).accept(n, ClassReader.SKIP_FRAMES);
            expect(n.version == 52, n.name + ": compile with --release 8");
            for (MethodNode m : n.methods) {
                for (AbstractInsnNode i : m.instructions) {
                    String at = n.name + "." + m.name;
                    expect(!(i instanceof InvokeDynamicInsnNode), at + " invokedynamic");
                    if (i instanceof LdcInsnNode) expect(!(((LdcInsnNode) i).cst instanceof Type), at + " class literal");
                    if (i instanceof MethodInsnNode) {
                        String o = ((MethodInsnNode) i).owner;
                        expect(!o.equals("java/lang/StringBuilder") && !o.startsWith("java/util/concurrent/")
                                && !o.startsWith("java/nio/"), at + " uses " + o);
                    }
                }
                m.localVariables = null;
            }
            n.version = 46;
            ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            n.accept(w);
            Path t = out.resolve(n.name + ".class");
            Files.createDirectories(t.getParent());
            Files.write(t, w.toByteArray());
        }
        System.out.println("LOWERED " + files.size());
    }
}
