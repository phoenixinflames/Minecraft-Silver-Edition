package mcplus.boot;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.InvocationTargetException;
import java.net.URL;
import java.net.URLClassLoader;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.security.CodeSource;
import java.security.ProtectionDomain;
import java.security.cert.Certificate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Release launcher. The release jar holds only our own classes and resources, plus binary patches for
 * the Minecraft classes we changed. This class finds Mojang's 1.6.4 client jar on the class path (the
 * launcher downloads it from Mojang), applies the patches in memory and starts the game from the result.
 * Nothing is written to disk.
 */
public final class Boot {
    static final String PATCHES = "mcplus-patches/";

    public static void main(String[] args) throws Throwable {
        File self = new File(Boot.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        File vanilla = System.getProperty("mcplus.vanillaJar") == null ? null : new File(System.getProperty("mcplus.vanillaJar"));
        List<URL> libs = new ArrayList<URL>();
        for (String e : System.getProperty("java.class.path").split(File.pathSeparator)) {
            File f = new File(e);
            if (e.isEmpty() || f.getAbsoluteFile().equals(self.getAbsoluteFile()) || f.equals(vanilla)) {
                continue;
            }
            if (vanilla == null && isVanilla(f)) {
                vanilla = f;
                continue;
            }
            libs.add(f.toURI().toURL());
        }
        if (vanilla == null) {
            throw new IllegalStateException("Minecraft 1.6.4 client jar not found on the class path");
        }
        ClassLoader libLoader = new URLClassLoader(libs.toArray(new URL[0]), ClassLoader.getSystemClassLoader().getParent());
        Game game = new Game(new ZipFile(self), new ZipFile(vanilla), self.toURI().toURL(), vanilla.toURI().toURL(), libLoader);
        Thread.currentThread().setContextClassLoader(game);
        try {
            Class.forName("net.minecraft.client.main.Main", true, game).getMethod("main", String[].class).invoke(null, (Object) args);
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
    }

    static boolean isVanilla(File f) {
        if (!f.isFile()) {
            return false;
        }
        try (ZipFile z = new ZipFile(f)) {
            return z.getEntry("net/minecraft/client/main/Main.class") != null && z.getEntry("atv.class") != null;
        } catch (IOException e) {
            return false;
        }
    }

    static byte[] read(ZipFile z, ZipEntry e) throws IOException {
        try (InputStream in = z.getInputStream(e)) {
            ByteArrayOutputStream b = new ByteArrayOutputStream(Math.max(64, (int) e.getSize()));
            byte[] buf = new byte[16384];
            for (int r; (r = in.read(buf)) > 0; ) {
                b.write(buf, 0, r);
            }
            return b.toByteArray();
        }
    }

    /** The game's class loader: patched Minecraft classes, then ours, then Mojang's jar as it is. */
    static final class Game extends ClassLoader {
        static {
            registerAsParallelCapable();
        }

        final ZipFile self, vanilla;
        final URL selfUrl, vanillaUrl;
        final ProtectionDomain domain;

        Game(ZipFile self, ZipFile vanilla, URL selfUrl, URL vanillaUrl, ClassLoader parent) {
            super(parent);
            this.self = self;
            this.vanilla = vanilla;
            this.selfUrl = selfUrl;
            this.vanillaUrl = vanillaUrl;
            // no signers: classes defined here share packages with Mojang's (signed) jar
            this.domain = new ProtectionDomain(new CodeSource(selfUrl, (Certificate[]) null), null, this, null);
        }

        /** The file as the game sees it, or null. */
        byte[] bytes(String path) throws IOException {
            ZipEntry p = self.getEntry(PATCHES + path + ".patch");
            if (p != null) {
                ZipEntry v = vanilla.getEntry(path);
                if (v == null) {
                    throw new IOException(path + " missing from the Minecraft jar");
                }
                return Patch.apply(read(vanilla, v), read(self, p), path);
            }
            ZipEntry e = self.getEntry(path);
            if (e != null && !path.startsWith("META-INF/")) {
                return read(self, e);
            }
            e = vanilla.getEntry(path);
            return e != null && !path.startsWith("META-INF/") ? read(vanilla, e) : null;
        }

        @Override
        protected Class<?> findClass(String name) throws ClassNotFoundException {
            if (name.startsWith("mcplus.boot.")) {
                throw new ClassNotFoundException(name);
            }
            byte[] b;
            try {
                b = bytes(name.replace('.', '/') + ".class");
            } catch (IOException e) {
                throw new ClassNotFoundException(name, e);
            }
            if (b == null) {
                throw new ClassNotFoundException(name);
            }
            return defineClass(name, b, 0, b.length, domain);
        }

        @Override
        protected URL findResource(final String name) {
            try {
                if (name.startsWith("META-INF/")) {
                    return null;
                }
                if (self.getEntry(PATCHES + name + ".patch") != null) {
                    final byte[] b = bytes(name);
                    return new URL("mcplus", null, -1, "/" + name, new URLStreamHandler() {
                        @Override
                        protected URLConnection openConnection(URL u) {
                            return new URLConnection(u) {
                                @Override public void connect() {
                                }
                                @Override public InputStream getInputStream() {
                                    return new java.io.ByteArrayInputStream(b);
                                }
                                @Override public int getContentLength() {
                                    return b.length;
                                }
                            };
                        }
                    });
                }
                if (self.getEntry(name) != null) {
                    return new URL("jar:" + selfUrl + "!/" + name);
                }
                if (vanilla.getEntry(name) != null) {
                    return new URL("jar:" + vanillaUrl + "!/" + name);
                }
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
            return null;
        }

        @Override
        protected Enumeration<URL> findResources(String name) {
            URL u = findResource(name);
            return u == null ? Collections.<URL>emptyEnumeration() : Collections.enumeration(Collections.singletonList(u));
        }
    }

    /**
     * bsdiff-style patch: header "MCPATCH1", old length, old CRC32, new length, control/diff/extra lengths
     * (big-endian ints), then the three blocks. Control entries are bsdiff's 8-byte signed numbers.
     */
    static final class Patch {
        static byte[] apply(byte[] old, byte[] p, String what) throws IOException {
            if (!new String(p, 0, 8, "US-ASCII").equals("MCPATCH1")) {
                throw new IOException("bad patch for " + what);
            }
            int oldLen = i32(p, 8), oldCrc = i32(p, 12), newLen = i32(p, 16), cl = i32(p, 20), dl = i32(p, 24), el = i32(p, 28);
            CRC32 crc = new CRC32();
            crc.update(old);
            if (old.length != oldLen || (int) crc.getValue() != oldCrc) {
                throw new IOException(what + " in the Minecraft jar is not the 1.6.4 original");
            }
            int c = 32, d = c + cl, x = d + dl;
            byte[] out = new byte[newLen];
            int np = 0, op = 0;
            while (np < newLen) {
                long a = off(p, c), b = off(p, c + 8), s = off(p, c + 16);
                c += 24;
                for (int i = 0; i < a; i++) {
                    int o = op + i;
                    out[np + i] = (byte) (p[d + i] + (o >= 0 && o < old.length ? old[o] : 0));
                }
                d += (int) a;
                np += (int) a;
                op += (int) a;
                System.arraycopy(p, x, out, np, (int) b);
                x += (int) b;
                np += (int) b;
                op += (int) s;
            }
            return out;
        }

        static int i32(byte[] b, int o) {
            return (b[o] & 255) << 24 | (b[o + 1] & 255) << 16 | (b[o + 2] & 255) << 8 | b[o + 3] & 255;
        }

        static long off(byte[] b, int o) {
            // bsdiff stores 8 little-endian bytes, sign in the top bit
            long r = 0;
            for (int i = 7; i >= 0; i--) {
                r = r << 8 | (b[o + i] & (i == 7 ? 127 : 255));
            }
            return (b[o + 7] & 128) != 0 ? -r : r;
        }
    }
}
