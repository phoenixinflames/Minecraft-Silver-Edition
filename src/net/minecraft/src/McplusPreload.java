package net.minecraft.src;

import java.io.File;
import java.security.CodeSource;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * mcplus: loads the game's classes on a quiet thread while the menu shows. Java reads each from disk the first time
 * it is used (the released game also has to patch it), in the middle of whatever frame that was: 2 to 6 ms each time
 * something new happened. Nothing is run here: classes are only read and checked.
 */
final class McplusPreload {
    private static final String PATCHES = "mcplus-patches/";

    private McplusPreload() {}

    static void start() {
        Thread t = new Thread("Class preload") {
            @Override
            public void run() {
                try {
                    ClassLoader loader = McplusPreload.class.getClassLoader();
                    for (String name : names()) {
                        try {
                            Class.forName(name, false, loader).getDeclaredMethods(); // (asking for the methods makes Java check it now)
                        } catch (Throwable e) {
                            // needs something this computer hasn't got: only matters if the game ever uses it
                        }
                    }
                } catch (Throwable e) {
                    Minecraft.getMinecraft().getLogAgent().logWarning("Couldn't load the classes early: " + e);
                }
            }
        };
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    /** Every class in the game's own jar (or folder). */
    private static List<String> names() throws Exception {
        List<String> l = new ArrayList<String>();
        CodeSource s = McplusPreload.class.getProtectionDomain().getCodeSource();
        if (s == null || s.getLocation() == null) {
            return l;
        }
        File f = new File(s.getLocation().toURI());
        if (f.isDirectory()) {
            walk(f, "", l);
        } else {
            try (ZipFile z = new ZipFile(f)) {
                for (Enumeration<? extends ZipEntry> e = z.entries(); e.hasMoreElements(); ) {
                    String n = e.nextElement().getName();
                    if (n.startsWith(PATCHES) && n.endsWith(".patch")) {
                        n = n.substring(PATCHES.length(), n.length() - 6);
                    }
                    add(n, l);
                }
            }
        }
        return l;
    }

    private static void walk(File dir, String at, List<String> l) {
        File[] files = dir.listFiles();
        if (files != null) {
            for (File f : files) {
                if (f.isDirectory()) {
                    walk(f, at + f.getName() + "/", l);
                } else {
                    add(at + f.getName(), l);
                }
            }
        }
    }

    private static void add(String path, List<String> l) {
        if (path.endsWith(".class") && !path.startsWith("mcplus/boot/") && !path.startsWith("META-INF/")) {
            l.add(path.substring(0, path.length() - 6).replace('/', '.'));
        }
    }
}
