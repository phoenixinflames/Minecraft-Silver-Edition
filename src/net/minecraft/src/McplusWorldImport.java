package net.minecraft.src;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * mcplus: puts a copy of a world (its folder, or a .zip with one inside) in the saves folder. The original is never
 * touched, and a world already here is never replaced: the new one gets a number.
 */
final class McplusWorldImport {
    private static final int MAX_FILES = 200000;
    private static final long MAX_SIZE = 60L << 30;

    /** What happened: the new folder's name, or why it didn't work. */
    static final class Result {
        final String folder;
        final String error;

        Result(String folder, String error) {
            this.folder = folder;
            this.error = error;
        }
    }

    /** Bytes copied so far, for the screen. */
    volatile long done;
    volatile boolean cancel;

    Result add(File from, File saves) {
        saves.mkdirs();
        File tmp = new File(saves, ".mcse-incoming-" + Long.toHexString(System.nanoTime()));
        try {
            String name;
            if (from.isDirectory()) {
                File world = find(from, 3);
                if (world == null) {
                    return no("There is no world in \"" + from.getName() + "\" (no level.dat).");
                }
                String w = world.getCanonicalPath() + File.separator;
                if ((saves.getCanonicalPath() + File.separator).startsWith(w) || world.getCanonicalFile().getParentFile().equals(saves.getCanonicalFile())) {
                    return no("That world is already in your worlds.");
                }
                name = world.getName();
                String bad = tooNew(new FileInputStream(new File(world, "level.dat")));
                if (bad != null) {
                    return no(bad);
                }
                List<String> fs = new ArrayList<String>();
                McplusWorldSync.files(world, "", fs);
                for (String f : fs) {
                    this.copy(new FileInputStream(new File(world, f)), tmp, f);
                }
            } else if (from.getName().toLowerCase().endsWith(".zip")) {
                name = from.getName().substring(0, from.getName().length() - 4);
                ZipFile zip = new ZipFile(from);
                try {
                    String top = null; // the folder in the zip the world is in ("" or "name/")
                    ZipEntry level = null;
                    int n = 0;
                    for (Enumeration<? extends ZipEntry> e = zip.entries(); e.hasMoreElements();) {
                        ZipEntry z = e.nextElement();
                        String p = z.getName().replace('\\', '/');
                        if (++n > MAX_FILES) {
                            return no("That zip has too many files.");
                        }
                        if (p.equals("level.dat") || p.endsWith("/level.dat") && !p.startsWith("__MACOSX/")) {
                            String t = p.substring(0, p.length() - 9);
                            if (top == null || t.length() < top.length()) {
                                top = t;
                                level = z;
                            }
                        }
                    }
                    if (top == null) {
                        return no("There is no world in \"" + from.getName() + "\" (no level.dat).");
                    }
                    if (!top.isEmpty()) {
                        name = top.substring(top.lastIndexOf('/', top.length() - 2) + 1, top.length() - 1);
                    }
                    String bad = tooNew(zip.getInputStream(level));
                    if (bad != null) {
                        return no(bad);
                    }
                    for (Enumeration<? extends ZipEntry> e = zip.entries(); e.hasMoreElements();) {
                        ZipEntry z = e.nextElement();
                        String p = z.getName().replace('\\', '/');
                        if (z.isDirectory() || p.endsWith("/") || !p.startsWith(top)) {
                            continue;
                        }
                        String rel = p.substring(top.length());
                        if (!McplusWorldSync.safePath(rel)) {
                            return no("That zip has a file name that isn't allowed (" + rel + ").");
                        }
                        this.copy(zip.getInputStream(z), tmp, rel);
                    }
                } finally {
                    zip.close();
                }
            } else {
                return no("\"" + from.getName() + "\" isn't a world: use a world's folder or a .zip file.");
            }
            new File(tmp, "session.lock").delete();
            if (McplusWorldSync.readWorld(tmp) == null) {
                return no("That world's level.dat couldn't be read.");
            }
            name = name.replaceAll("[^\\p{L}\\p{N} ._()'!&+-]", "_").trim().replaceAll("^\\.+|[. ]+$", "");
            if (name.length() > 100) {
                name = name.substring(0, 100).trim();
            }
            if (name.isEmpty() || !McplusWorldSync.safeName(name)) {
                name = "Imported World";
            }
            String folder = name;
            for (int n = 2; new File(saves, folder).exists(); n++) {
                folder = name + "-" + n;
            }
            if (!tmp.renameTo(new File(saves, folder))) {
                return no("Couldn't put the world in the saves folder.");
            }
            return new Result(folder, null);
        } catch (IOException e) {
            return no(this.cancel ? "Cancelled." : "Couldn't copy that world (" + e.getMessage() + ").");
        } finally {
            if (tmp.exists()) {
                McplusWorldSync.Node.deleteTree(tmp);
            }
        }
    }

    private static Result no(String why) {
        return new Result(null, why);
    }

    /** The folder with a level.dat: this one, or the first inside it. */
    private static File find(File dir, int depth) {
        if (new File(dir, "level.dat").isFile()) {
            return dir;
        }
        File[] in = depth == 0 ? null : dir.listFiles();
        if (in != null) {
            for (File f : in) {
                File w = f.isDirectory() ? find(f, depth - 1) : null;
                if (w != null) {
                    return w;
                }
            }
        }
        return null;
    }

    /** Worlds saved by 1.9 and later say so; their blocks would be lost or wrong here. Null when fine. */
    private static String tooNew(InputStream in) throws IOException {
        try {
            NBTTagCompound d = CompressedStreamTools.readCompressed(in).getCompoundTag("Data");
            if (d.hasKey("DataVersion")) {
                String v = d.hasKey("Version") ? d.getCompoundTag("Version").getString("Name") : "";
                return "That world is from a newer Minecraft" + (v.isEmpty() ? "" : " (" + v + ")") + ", which 1.6.4 can't open.";
            }
            return null;
        } catch (RuntimeException e) {
            return "That world's level.dat couldn't be read.";
        } finally {
            in.close();
        }
    }

    private void copy(InputStream in, File dir, String rel) throws IOException {
        try {
            File f = new File(dir, rel.replace('/', File.separatorChar));
            f.getParentFile().mkdirs();
            OutputStream out = new BufferedOutputStream(new FileOutputStream(f), 65536);
            try {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) {
                    if (this.cancel) {
                        throw new IOException("cancelled");
                    }
                    if ((this.done += n) > MAX_SIZE) {
                        throw new IOException("too big");
                    }
                    out.write(buf, 0, n);
                }
            } finally {
                out.close();
            }
        } finally {
            in.close();
        }
    }
}
