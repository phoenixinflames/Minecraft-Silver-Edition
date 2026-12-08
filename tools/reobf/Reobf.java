import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import org.objectweb.asm.*;
import org.objectweb.asm.commons.*;

/**
 * Release tool (not part of the game). Renames our compiled classes from MCP names back to the names
 * in Mojang's 1.6.4 jar, so the release can ship only our own classes and patches.
 *
 *   java Reobf remap <mcp conf dir> <classes dir> <out dir>
 *   java Reobf verify <vanilla jar> <shipped dir>
 *
 * remap: MCP 8.11 client.srg + fields.csv/methods.csv. Classes in net/minecraft/src that Mojang's jar
 * doesn't have (ours) move to the default package with the rest, so package access still works.
 * verify: every field/method that a shipped class uses on a game class must exist in the game as it
 * runs (vanilla classes, with the shipped ones replacing theirs).
 */
public class Reobf {
    static final Map<String, String> cls = new HashMap<>();
    static final Map<String, String> fields = new HashMap<>();  // mcpOwner.mcpName -> notch
    static final Map<String, String> methods = new HashMap<>(); // mcpOwner.mcpName+mcpDesc -> notch
    static final Map<String, ClassInfo> info = new HashMap<>();

    static class ClassInfo {
        String name, sup;
        String[] itfs;
        Set<String> fields = new HashSet<>();
        Set<String> methods = new HashSet<>(); // name+desc
    }

    /** Strings our code passes to reflection: name -> {owner, desc} of the method they name. */
    static final Map<String, String[]> REFLECT = new HashMap<>();
    static {
        REFLECT.put("setBlockBoundsBasedOnState", new String[] {"net/minecraft/src/Block", "(Lnet/minecraft/src/IBlockAccess;III)V"});
        REFLECT.put("setBlockBoundsForItemRender", new String[] {"net/minecraft/src/Block", "()V"});
    }

    public static void main(String[] a) throws Exception {
        if (a[0].equals("remap")) {
            remap(Paths.get(a[1]), Paths.get(a[2]), Paths.get(a[3]));
        } else if (a[0].equals("verify")) {
            System.exit(verify(Paths.get(a[1]), Paths.get(a[2])));
        }
    }

    static Map<String, String> csv(Path p) throws IOException {
        Map<String, String> m = new HashMap<>();
        for (String line : Files.readAllLines(p)) {
            String[] s = line.split(",", 4);
            if (s.length >= 3) {
                // the client source only got client names (side 0); others kept their func_/field_ name
                if (s[2].equals("0")) {
                    m.put(s[0], s[1]);
                }
            }
        }
        return m;
    }

    static void remap(Path conf, Path in, Path out) throws Exception {
        Map<String, String> fcsv = csv(conf.resolve("fields.csv")), mcsv = csv(conf.resolve("methods.csv"));
        for (String line : Files.readAllLines(conf.resolve("client.srg"))) {
            String[] s = line.split(" ");
            if (s[0].equals("CL:")) {
                cls.put(s[2], s[1]);
            } else if (s[0].equals("FD:")) {
                String notch = s[1].substring(s[1].lastIndexOf('/') + 1);
                int i = s[2].lastIndexOf('/');
                String srg = s[2].substring(i + 1);
                fields.put(s[2].substring(0, i) + "." + fcsv.getOrDefault(srg, srg), notch);
            } else if (s[0].equals("MD:")) {
                String notch = s[1].substring(s[1].lastIndexOf('/') + 1);
                int i = s[3].lastIndexOf('/');
                String srg = s[3].substring(i + 1);
                methods.put(s[3].substring(0, i) + "." + mcsv.getOrDefault(srg, srg) + s[4], notch);
            }
        }
        List<Path> files = new ArrayList<>();
        try (java.util.stream.Stream<Path> w = Files.walk(in)) {
            w.filter(p -> p.toString().endsWith(".class")).forEach(files::add);
        }
        for (Path p : files) {
            ClassReader r = new ClassReader(Files.readAllBytes(p));
            ClassInfo ci = new ClassInfo();
            ci.name = r.getClassName();
            ci.sup = r.getSuperName();
            ci.itfs = r.getInterfaces();
            r.accept(new ClassVisitor(Opcodes.ASM9) {
                @Override public FieldVisitor visitField(int acc, String n, String d, String s, Object v) {
                    ci.fields.add(n);
                    return null;
                }
                @Override public MethodVisitor visitMethod(int acc, String n, String d, String s, String[] e) {
                    ci.methods.add(n + d);
                    return null;
                }
            }, ClassReader.SKIP_CODE);
            info.put(ci.name, ci);
        }
        Remapper rm = new Remapper() {
            @Override public String map(String n) {
                String m = cls.get(n);
                if (m != null) {
                    return m;
                }
                int d = n.indexOf('$');
                if (d > 0) {
                    return map(n.substring(0, d)) + n.substring(d);
                }
                if (n.startsWith("net/minecraft/src/") && n.indexOf('/', 18) < 0) {
                    return n.substring(18);
                }
                return n;
            }
            @Override public String mapFieldName(String owner, String name, String desc) {
                for (String c = owner; c != null; ) {
                    ClassInfo ci = info.get(c);
                    if (ci == null || ci.fields.contains(name)) {
                        // declared here, or outside the game
                        String m = fields.get(c + "." + name);
                        return m != null ? m : name;
                    }
                    // interface constants
                    for (String i : ci.itfs) {
                        String r = mapFieldName(i, name, desc);
                        if (!r.equals(name)) {
                            return r;
                        }
                    }
                    c = ci.sup;
                }
                return name;
            }
            @Override public String mapMethodName(String owner, String name, String desc) {
                if (name.startsWith("<")) {
                    return name;
                }
                String m = findMethod(owner, name + desc, new HashSet<>());
                return m == null ? name : m;
            }
            @Override public String mapInvokeDynamicMethodName(String name, String desc) {
                // lambda: the method it implements belongs to the interface it returns
                Type t = Type.getReturnType(desc);
                if (t.getSort() != Type.OBJECT) {
                    return name;
                }
                String found = null;
                for (Map.Entry<String, String> e : methods.entrySet()) {
                    String k = e.getKey();
                    if (k.startsWith(t.getInternalName() + "." + name + "(")) {
                        found = e.getValue();
                    }
                }
                return found == null ? name : found;
            }
            @Override public Object mapValue(Object v) {
                if (v instanceof String && REFLECT.containsKey(v)) {
                    String[] r = REFLECT.get(v);
                    return mapMethodName(r[0], (String) v, r[1]);
                }
                return super.mapValue(v);
            }
        };
        int n = 0;
        for (Path p : files) {
            ClassReader r = new ClassReader(Files.readAllBytes(p));
            ClassWriter w = new ClassWriter(0);
            r.accept(new ClassRemapper(w, rm), 0);
            Path o = out.resolve(rm.map(r.getClassName()) + ".class");
            Files.createDirectories(o.getParent());
            Files.write(o, w.toByteArray());
            n++;
        }
        System.out.println("remapped " + n + " classes");
    }

    static String findMethod(String c, String nd, Set<String> seen) {
        if (c == null || !seen.add(c)) {
            return null;
        }
        ClassInfo ci = info.get(c);
        String m = methods.get(c + "." + nd);
        if (ci == null || m != null && ci.methods.contains(nd)) {
            return m; // only where the class still declares it
        }
        m = findMethod(ci.sup, nd, seen);
        if (m != null) {
            return m;
        }
        for (String i : ci.itfs) {
            m = findMethod(i, nd, seen);
            if (m != null) {
                return m;
            }
        }
        return null;
    }

    // ---- verify ----

    static final Map<String, Integer> access = new HashMap<>(); // owner.name:desc / owner.name(desc -> flags

    /**
     * Prints MISSING for a member a shipped class uses that doesn't exist, and NEED for a class that
     * also has to ship (recompiled) so the mix of Mojang's classes and ours links: a shipped class using
     * a member that is private in Mojang's version, or a Mojang class using a member ours no longer has.
     */
    static int verify(Path vanilla, Path shipped) throws Exception {
        Map<String, byte[]> game = new HashMap<>();
        try (ZipFile z = new ZipFile(vanilla.toFile())) {
            for (Enumeration<? extends ZipEntry> e = z.entries(); e.hasMoreElements(); ) {
                ZipEntry en = e.nextElement();
                if (en.getName().endsWith(".class")) {
                    game.put(en.getName().substring(0, en.getName().length() - 6), readAll(z.getInputStream(en)));
                }
            }
        }
        Set<String> ours = new HashSet<>();
        try (java.util.stream.Stream<Path> w = Files.walk(shipped)) {
            for (Path p : (Iterable<Path>) w.filter(x -> x.toString().endsWith(".class"))::iterator) {
                String n = shipped.relativize(p).toString().replace(File.separatorChar, '/');
                n = n.substring(0, n.length() - 6);
                game.put(n, Files.readAllBytes(p));
                ours.add(n);
            }
        }
        for (Map.Entry<String, byte[]> e : game.entrySet()) {
            ClassReader r = new ClassReader(e.getValue());
            ClassInfo ci = new ClassInfo();
            ci.name = r.getClassName();
            ci.sup = r.getSuperName();
            ci.itfs = r.getInterfaces();
            r.accept(new ClassVisitor(Opcodes.ASM9) {
                @Override public FieldVisitor visitField(int acc, String n, String d, String s, Object v) {
                    ci.fields.add(n + ":" + d);
                    access.put(ci.name + "." + n + ":" + d, acc);
                    return null;
                }
                @Override public MethodVisitor visitMethod(int acc, String n, String d, String s, String[] ex) {
                    ci.methods.add(n + d);
                    access.put(ci.name + "." + n + d, acc);
                    return null;
                }
            }, ClassReader.SKIP_CODE);
            info.put(ci.name, ci);
        }
        Set<String> bad = new TreeSet<>(), need = new TreeSet<>();
        for (String n : game.keySet()) {
            boolean mine = ours.contains(n);
            new ClassReader(game.get(n)).accept(new ClassVisitor(Opcodes.ASM9) {
                @Override public MethodVisitor visitMethod(int acc, String mn, String md, String s, String[] ex) {
                    return new MethodVisitor(Opcodes.ASM9) {
                        void check(String owner, String m, boolean field, String what) {
                            if (!info.containsKey(owner)) {
                                return;
                            }
                            String decl = resolve(owner, m, field, new HashSet<>());
                            if (decl == null) {
                                if (mine) {
                                    bad.add(n + "." + mn + ": " + what);
                                } else {
                                    need.add(n);
                                }
                                return;
                            }
                            if (decl.isEmpty() || decl.equals(n)) {
                                return;
                            }
                            int a = access.get(decl + "." + m);
                            boolean ok = (a & Opcodes.ACC_PRIVATE) == 0
                                && ((a & (Opcodes.ACC_PUBLIC | Opcodes.ACC_PROTECTED)) != 0 || pkg(decl).equals(pkg(n)));
                            if (!ok) {
                                need.add(mine ? decl : n);
                            }
                        }
                        @Override public void visitFieldInsn(int op, String owner, String name, String desc) {
                            check(owner, name + ":" + desc, true, "field " + owner + "." + name + " " + desc);
                        }
                        @Override public void visitMethodInsn(int op, String owner, String name, String desc, boolean itf) {
                            check(owner, name + desc, false, "method " + owner + "." + name + desc);
                        }
                    };
                }
            }, 0);
        }
        for (String b : bad) {
            System.out.println("MISSING " + b);
        }
        for (String b : need) {
            System.out.println("NEED " + b);
        }
        System.out.println("verified " + game.size() + " classes (" + ours.size() + " shipped), " + bad.size() + " missing, "
            + need.size() + " more to ship");
        return bad.isEmpty() && need.isEmpty() ? 0 : 1;
    }

    static String pkg(String c) {
        int i = c.lastIndexOf('/');
        return i < 0 ? "" : c.substring(0, i);
    }

    /** The game class declaring the member, "" if it is outside the game, null if it doesn't exist. */
    static String resolve(String c, String m, boolean field, Set<String> seen) {
        if (!seen.add(c)) {
            return null;
        }
        ClassInfo ci = info.get(c);
        if (ci == null) {
            return external(c, m, field) ? "" : null;
        }
        if ((field ? ci.fields : ci.methods).contains(m)) {
            return c;
        }
        String r = ci.sup == null ? null : resolve(ci.sup, m, field, seen);
        if (r != null) {
            return r;
        }
        for (String i : ci.itfs) {
            r = resolve(i, m, field, seen);
            if (r != null) {
                return r;
            }
        }
        return null;
    }

    /** JDK classes are checked by name; library classes (not on this tool's classpath) count as found. */
    static boolean external(String c, String m, boolean field) {
        Class<?> k;
        try {
            k = Class.forName(c.replace('/', '.'), false, Reobf.class.getClassLoader());
        } catch (Throwable t) {
            return true;
        }
        String name = m.substring(0, m.indexOf(field ? ':' : '('));
        if (name.startsWith("<")) {
            return true;
        }
        for (java.lang.reflect.Method x : k.getMethods()) {
            if (!field && x.getName().equals(name)) {
                return true;
            }
        }
        for (Class<?> x = k; x != null; x = x.getSuperclass()) {
            if (field) {
                for (java.lang.reflect.Field f : x.getDeclaredFields()) {
                    if (f.getName().equals(name)) {
                        return true;
                    }
                }
            } else {
                for (java.lang.reflect.Method f : x.getDeclaredMethods()) {
                    if (f.getName().equals(name)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        for (int r; (r = in.read(buf)) > 0; ) {
            b.write(buf, 0, r);
        }
        in.close();
        return b.toByteArray();
    }
}
