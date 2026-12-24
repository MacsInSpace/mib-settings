/* SPDX-License-Identifier: GPL-3.0-or-later. Host build tool, never installed on the unit. */
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

/**
 * Five calls into org.mibsettings.vw.MenuHook (from chrzanowy's mhi2-aid-carplay ui/patcher, GPL-3.0) in a copy of the factory de.vw.mib.view.internal.AbstractViewHandler
 * of MU1161 (the same class file as MU1367 K4525, sha256 7afadc2e). The idea and the hook points are omonob's
 * BuildNativeHook (MHI2-Carplay-Maps src/vc-menu, GPL-3.0); here every call is guarded (buildtools/Guard.java).
 *
 *   init(Z)V       first                   MenuHook.attach(this)   (before the factory View.init)
 *   activate()V    before its one RETURN   MenuHook.refresh(this)
 *   deinit()V      before its one RETURN   MenuHook.detach(this)
 *   destroy()V     before its one RETURN   MenuHook.detach(this)
 *   fatalError(RuntimeException)V  first   MenuHook.failure(this, e)
 *
 * Nothing else in the class changes; TestMenuHookPatch compares every method with the factory one.
 *
 * Usage: PatchMenuHook <stockClassesDir> <helperClassesDir> <outDir>
 */
public final class PatchMenuHook {
    static final String HELPER = "org/mibsettings/vw/MenuHook";
    static final String HELPER_PACKAGE = "org/mibsettings/vw/";
    static final String TARGET = "de/vw/mib/view/internal/AbstractViewHandler";
    // Pinned factory class, converted with luka-dev/jxe2jar @9eeb45bb. The same file on MU1161, MU1367 K4525
    // (chrzanowy) and MHI2_ER_VWG13_P4521 MU1367 (checked 2026-12-06). adi961's older converter gives a different,
    // broken file for P4521 (max_locals too small), so only this converter's output is accepted.
    // The SEAT 8" trains (K4522, P4193, P4517, P4709), Skoda P4518/P4526 and China P0841/P1102 convert to the
    // same file as P4521. US P3659 has its own (4b1c8977, 2026-12-24): each build patches the train's own file,
    // so it ships as MibSettings-p3659.jar. Older converters give other files for the same class: pin only this
    // converter's output.
    static final String[] TARGET_SHA256S = {
        "7afadc2e226ef2b3444ea0e138e82fda5d839401d58e2beb0bcc00170972ddd6",
        "4b1c89772224ba29af6c1876d55827dbe02f58368c2ff04bbc5552c00f189f73",
        // VWG11 generation (K3342, K3332, P3301; Skoda K3333, K3343; SEAT P3302; China P0627): one file,
        // MibSettings-vwg11.jar with the system/vw/vwg11 changes (2026-12-24)
        "9bd0d996786badfbb968c1876c86f5ddfdb8e765c3fbc08522c2630e053b6059",
    };
    static final int FACTORY_VERSION = 46;
    static final String[][] RETURN_HOOKS = {
        {"activate", "refresh"}, {"deinit", "detach"}, {"destroy", "detach"},
    };
    // At the start of init(boolean), not the end of setup(): the factory may run deinit -> init without a new setup
    // (ScreenAreaDude zoom paths), and the page must come back there too. Both are before View.init.
    static final String[][] START_HOOKS = {
        {"init", "(Z)V", "attach"},
    };

    public static void main(String[] args) throws Exception {
        expect(args.length == 3, "usage: PatchMenuHook <stock> <helpers> <output>");
        Path stock = Paths.get(args[0]);
        Path helpers = Paths.get(args[1]);
        Path output = Paths.get(args[2]);
        expect(!stock.toAbsolutePath().normalize().equals(output.toAbsolutePath().normalize()), "output equals stock");
        write(output, patch(Files.readAllBytes(stock.resolve(TARGET + ".class"))));
        copyHelpers(helpers, output);
        System.out.println("Menu hooks built");
    }

    static void expect(boolean condition, String message) {
        if (!condition) {
            throw new IllegalStateException("menu hook patch mismatch: " + message);
        }
    }

    static ClassNode patch(byte[] bytes) throws Exception {
        expect(java.util.Arrays.asList(TARGET_SHA256S).contains(sha256(bytes)), "stock hash " + TARGET + " " + sha256(bytes));
        ClassNode node = read(bytes);
        expect(node.name.equals(TARGET), "class name " + node.name);
        expect(node.version == 46 || node.version == 49, "class version " + node.version);
        rejectModernInstructions(node);
        node.version = FACTORY_VERSION;
        String desc = "(L" + TARGET + ";)V";
        for (String[] hook : RETURN_HOOKS) {
            MethodNode method = method(node, hook[0], "()V");
            expect((method.access & Opcodes.ACC_STATIC) == 0, hook[0] + " instance method");
            int returns = 0;
            for (AbstractInsnNode insn : method.instructions.toArray()) {
                if (insn.getOpcode() == Opcodes.RETURN) {
                    InsnList call = new InsnList();
                    call.add(new VarInsnNode(Opcodes.ALOAD, 0));
                    MethodInsnNode invoke = new MethodInsnNode(Opcodes.INVOKESTATIC, HELPER, hook[1], desc, false);
                    call.add(invoke);
                    method.instructions.insertBefore(insn, call);
                    Guard.wrapCall(node.name, method, invoke, Guard.popArgsReturnZero(invoke.desc));
                    returns++;
                }
            }
            expect(returns == 1, hook[0] + " RETURN count " + returns);
        }
        for (String[] hook : START_HOOKS) {
            MethodNode method = method(node, hook[0], hook[1]);
            expect((method.access & Opcodes.ACC_STATIC) == 0, hook[0] + " instance method");
            InsnList call = new InsnList();
            call.add(new VarInsnNode(Opcodes.ALOAD, 0));
            MethodInsnNode invoke = new MethodInsnNode(Opcodes.INVOKESTATIC, HELPER, hook[2], desc, false);
            call.add(invoke);
            method.instructions.insert(call);
            Guard.wrapCall(node.name, method, invoke, Guard.popArgsReturnZero(invoke.desc));
        }
        MethodNode fatal = method(node, "fatalError", "(Ljava/lang/RuntimeException;)V");
        expect((fatal.access & Opcodes.ACC_STATIC) == 0, "fatalError instance method");
        InsnList call = new InsnList();
        call.add(new VarInsnNode(Opcodes.ALOAD, 0));
        call.add(new VarInsnNode(Opcodes.ALOAD, 1));
        MethodInsnNode failure = new MethodInsnNode(Opcodes.INVOKESTATIC, HELPER, "failure",
                "(L" + TARGET + ";Ljava/lang/RuntimeException;)V", false);
        call.add(failure);
        fatal.instructions.insert(call);
        Guard.wrapCall(node.name, fatal, failure, Guard.popArgsReturnZero(failure.desc));

        int calls = 0;
        for (MethodNode method : node.methods) {
            for (AbstractInsnNode insn : method.instructions) {
                if (insn instanceof MethodInsnNode && ((MethodInsnNode) insn).owner.startsWith(HELPER_PACKAGE)) {
                    calls++;
                }
            }
        }
        expect(calls == 5, "helper call count " + calls);
        Guard.checkAllGuarded(node, HELPER_PACKAGE);
        return node;
    }

    static ClassNode read(byte[] bytes) {
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, ClassReader.SKIP_FRAMES);
        return node;
    }

    static String sha256(byte[] bytes) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
        StringBuilder text = new StringBuilder();
        for (byte value : digest) {
            text.append(String.format("%02x", value & 255));
        }
        return text.toString();
    }

    static MethodNode method(ClassNode node, String name, String descriptor) {
        MethodNode found = null;
        for (MethodNode candidate : node.methods) {
            if (candidate.name.equals(name) && candidate.desc.equals(descriptor)) {
                expect(found == null, "duplicate " + node.name + "." + name);
                found = candidate;
            }
        }
        expect(found != null, "missing " + node.name + "." + name + descriptor);
        return found;
    }

    static void copyHelpers(Path helpers, Path output) throws IOException {
        Path root = helpers.resolve("org/mibsettings/vw");
        List<Path> files = new ArrayList<Path>();
        try (Stream<Path> paths = Files.walk(root)) {
            paths.filter(path -> path.toString().endsWith(".class"))
                    .sorted(Comparator.comparing(Path::toString)).forEach(files::add);
        }
        expect(!files.isEmpty(), "no helper classes");
        boolean mainFound = false;
        for (Path path : files) {
            ClassNode node = read(Files.readAllBytes(path));
            expect(node.name.startsWith(HELPER_PACKAGE) && node.name.indexOf('/', HELPER_PACKAGE.length()) < 0,
                    "unexpected helper " + node.name);
            mainFound |= node.name.equals(HELPER);
            expect(node.version == 52, "helper must be compiled with --release 8");
            rejectModernInstructions(node);
            for (MethodNode method : node.methods) {
                method.localVariables = null;
            }
            node.version = FACTORY_VERSION;
            write(output, node);
        }
        expect(mainFound, "MenuHook missing");
    }

    static void rejectModernInstructions(ClassNode node) {
        for (MethodNode method : node.methods) {
            for (AbstractInsnNode instruction : method.instructions) {
                expect(!(instruction instanceof InvokeDynamicInsnNode), node.name + "." + method.name + " invokedynamic");
                if (instruction instanceof LdcInsnNode) {
                    Object constant = ((LdcInsnNode) instruction).cst;
                    expect(!(constant instanceof Type), node.name + "." + method.name + " class literal");
                }
                if (instruction instanceof MethodInsnNode) {
                    String owner = ((MethodInsnNode) instruction).owner;
                    expect(!owner.equals("java/lang/StringBuilder"), node.name + "." + method.name + " StringBuilder");
                    expect(!owner.startsWith("java/util/concurrent/") && !owner.startsWith("java/nio/"),
                            node.name + "." + method.name + " post-CDC API " + owner);
                }
            }
        }
    }

    static void write(Path output, ClassNode node) throws IOException {
        expect(node.version == FACTORY_VERSION, "output class version");
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        node.accept(writer);
        Path path = output.resolve(node.name + ".class");
        Files.createDirectories(path.getParent());
        Files.write(path, writer.toByteArray());
        System.out.println("wrote " + node.name);
    }
}
