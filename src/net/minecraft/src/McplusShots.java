package net.minecraft.src;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import org.lwjgl.opengl.GL11;

/**
 * mcplus: the screenshot gallery's files and pictures. Pictures load on a background thread (newest request first,
 * so the ones on screen come before the ones scrolled past), read at a reduced size so even 4x isometric shots load
 * quickly, and become textures on the main thread. Deleting moves a picture to the Recycle Bin.
 */
final class McplusShots {
    static final int THUMB = 320;
    static final int FULL = 4096;

    /** A picture at one size: its texture once loaded. */
    static final class Pic {
        final File file;
        final int max;
        volatile BufferedImage img;
        volatile boolean failed;
        int tex = -1;
        /** The file's own size. */
        volatile int w, h;
        long usedFrame;

        Pic(File file, int max) {
            this.file = file;
            this.max = max;
        }
    }

    private static final Map<String, Pic> CACHE = new HashMap<String, Pic>();
    private static final ArrayDeque<Pic> QUEUE = new ArrayDeque<Pic>();
    private static Thread worker;
    static long frame;

    private McplusShots() {
    }

    static File dir(Minecraft mc) {
        return new File(mc.mcDataDir, "screenshots");
    }

    /** Every picture in the screenshots folder, newest first. */
    static List<File> list(Minecraft mc) {
        File[] fs = dir(mc).listFiles();
        List<File> out = new ArrayList<File>();
        if (fs == null) {
            return out;
        }
        for (File f : fs) {
            String n = f.getName().toLowerCase();
            if (f.isFile() && (n.endsWith(".png") || n.endsWith(".jpg"))) {
                out.add(f);
            }
        }
        final Map<File, Long> time = new HashMap<File, Long>();
        for (File f : out) {
            time.put(f, f.lastModified());
        }
        java.util.Collections.sort(out, (a, b) -> {
            int c = Long.compare(time.get(b), time.get(a));
            return c != 0 ? c : b.getName().compareTo(a.getName());
        });
        return out;
    }

    static String base(File f) {
        String n = f.getName();
        int dot = n.lastIndexOf('.');
        return dot > 0 ? n.substring(0, dot) : n;
    }

    private static String ext(File f) {
        String n = f.getName();
        int dot = n.lastIndexOf('.');
        return dot > 0 ? n.substring(dot) : ".png";
    }

    /** The picture at this size (asked for if not loading yet). */
    static synchronized Pic get(File f, int max) {
        String key = f.getPath() + "|" + max;
        Pic p = CACHE.get(key);
        if (p == null) {
            p = new Pic(f, max);
            CACHE.put(key, p);
            QUEUE.addLast(p);
            if (worker == null) {
                worker = new Thread(McplusShots::work, "Screenshot gallery");
                worker.setDaemon(true);
                worker.start();
            }
            McplusShots.class.notifyAll();
        }
        p.usedFrame = frame;
        return p;
    }

    private static void work() {
        while (true) {
            Pic p;
            synchronized (McplusShots.class) {
                while (QUEUE.isEmpty()) {
                    try {
                        McplusShots.class.wait();
                    } catch (InterruptedException e) {
                        return;
                    }
                }
                p = QUEUE.pollLast(); // the latest asked for: what's on screen now
                if (frame - p.usedFrame > 30 && p.max == THUMB) {
                    CACHE.remove(p.file.getPath() + "|" + p.max); // scrolled past before it loaded: ask again later
                    continue;
                }
            }
            try {
                p.img = read(p);
                if (p.img == null) {
                    p.failed = true;
                }
            } catch (Throwable e) {
                p.failed = true;
            }
        }
    }

    /** Reads every n-th pixel to about twice the size wanted, then scales smoothly down to it. */
    private static BufferedImage read(Pic p) throws Exception {
        ImageInputStream in = ImageIO.createImageInputStream(p.file);
        if (in == null) {
            return null;
        }
        try {
            Iterator<ImageReader> it = ImageIO.getImageReaders(in);
            if (!it.hasNext()) {
                return null;
            }
            ImageReader r = it.next();
            r.setInput(in);
            int w = r.getWidth(0);
            int h = r.getHeight(0);
            p.w = w;
            p.h = h;
            ImageReadParam param = r.getDefaultReadParam();
            int s = Math.max(1, Math.max(w, h) / (p.max == THUMB ? p.max * 2 : p.max)); // small copies: read at twice the size, then smoothed
            param.setSourceSubsampling(s, s, 0, 0);
            BufferedImage src = r.read(0, param);
            r.dispose();
            int sw = src.getWidth();
            int sh = src.getHeight();
            float k = Math.min(1.0F, p.max / (float) Math.max(sw, sh));
            int tw = Math.max(1, Math.round(sw * k));
            int th = Math.max(1, Math.round(sh * k));
            BufferedImage out = new BufferedImage(tw, th, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = out.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.drawImage(src, 0, 0, tw, th, null);
            g.dispose();
            return out;
        } finally {
            in.close();
        }
    }

    /** Main thread: binds the picture's texture (making it from the loaded picture first); false until loaded. */
    static boolean bind(Pic p) {
        if (p.tex < 0) {
            BufferedImage img = p.img;
            if (img == null) {
                return false;
            }
            p.tex = TextureUtil.glGenTextures();
            TextureUtil.uploadTextureImage(p.tex, img);
            p.img = null;
        }
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, p.tex);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL11.GL_CLAMP);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL11.GL_CLAMP);
        return true;
    }

    /** Draws the bound picture into the rectangle (x, y, w, h) using its part (u0, v0)-(u1, v1). */
    static void quad(double x, double y, double w, double h, double u0, double v0, double u1, double v1) {
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        Tessellator t = Tessellator.instance;
        t.startDrawingQuads();
        t.addVertexWithUV(x, y + h, 0.0, u0, v1);
        t.addVertexWithUV(x + w, y + h, 0.0, u1, v1);
        t.addVertexWithUV(x + w, y, 0.0, u1, v0);
        t.addVertexWithUV(x, y, 0.0, u0, v0);
        t.draw();
    }

    /** Frees thumbnails not drawn for a while (a big folder would otherwise fill the graphics card). */
    static synchronized void trim() {
        frame++;
        for (Iterator<Pic> it = CACHE.values().iterator(); it.hasNext();) {
            Pic p = it.next();
            if (frame - p.usedFrame > 120 && (p.tex >= 0 || p.img != null || p.failed)) {
                free(p);
                it.remove();
            }
        }
    }

    private static void free(Pic p) {
        if (p.tex >= 0) {
            GL11.glDeleteTextures(p.tex);
            p.tex = -1;
        }
        p.img = null;
    }

    /** Leaving the gallery: everything freed. */
    static synchronized void freeAll() {
        for (Pic p : CACHE.values()) {
            free(p);
        }
        CACHE.clear();
        QUEUE.clear();
    }

    /** A file changed (renamed, deleted): its pictures are forgotten. */
    static synchronized void forget(File f) {
        for (Iterator<Pic> it = CACHE.values().iterator(); it.hasNext();) {
            Pic p = it.next();
            if (p.file.equals(f)) {
                free(p);
                it.remove();
            }
        }
    }

    /** To the Recycle Bin (Java 9+ desktop call, else Windows' own); true once the file is gone. */
    static boolean recycle(File f) {
        forget(f);
        try {
            if (java.awt.Desktop.isDesktopSupported()) {
                java.awt.Desktop d = java.awt.Desktop.getDesktop();
                Class<?> action = Class.forName("java.awt.Desktop$Action");
                @SuppressWarnings({"unchecked", "rawtypes"})
                Object trash = Enum.valueOf((Class) action, "MOVE_TO_TRASH");
                if ((Boolean) d.getClass().getMethod("isSupported", action).invoke(d, trash)) {
                    d.getClass().getMethod("moveToTrash", File.class).invoke(d, f);
                }
            }
        } catch (Throwable e) {
            // Java 8: no such call
        }
        if (f.exists() && System.getProperty("os.name", "").toLowerCase().contains("win")) {
            try {
                String path = f.getAbsolutePath().replace("'", "''");
                Process pr = new ProcessBuilder("powershell", "-NoProfile", "-NonInteractive", "-Command",
                    "Add-Type -AssemblyName Microsoft.VisualBasic; [Microsoft.VisualBasic.FileIO.FileSystem]::DeleteFile('" + path
                        + "', 'OnlyErrorDialogs', 'SendToRecycleBin')").redirectErrorStream(true).start();
                pr.getInputStream().close();
                pr.waitFor();
            } catch (Throwable e) {
                // left in place
            }
        }
        return !f.exists();
    }

    /** A copy beside it, "name (copy).png", "name (copy 2).png", ...; null if it couldn't. */
    static File duplicate(File f) {
        String b = base(f);
        String e = ext(f);
        File to = new File(f.getParentFile(), b + " (copy)" + e);
        for (int i = 2; to.exists(); i++) {
            to = new File(f.getParentFile(), b + " (copy " + i + ")" + e);
        }
        try {
            java.nio.file.Files.copy(f.toPath(), to.toPath());
            return to;
        } catch (Exception ex) {
            return null;
        }
    }

    /** Why a new name can't be used, or null if it can. */
    static String badName(File f, String name) {
        String n = name.trim();
        if (n.isEmpty()) {
            return "Type a name";
        }
        for (char c : n.toCharArray()) {
            if ("\\/:*?\"<>|".indexOf(c) >= 0 || c < 32) {
                return "A name can't have \\ / : * ? \" < > |";
            }
        }
        File to = new File(f.getParentFile(), n + ext(f));
        if (to.exists() && !to.equals(f) && !to.getName().equalsIgnoreCase(f.getName())) {
            return "There's already a screenshot called that";
        }
        return null;
    }

    /** Renames; the new file, or null if it couldn't. */
    static File rename(File f, String name) {
        File to = new File(f.getParentFile(), name.trim() + ext(f));
        forget(f);
        return f.renameTo(to) ? to : null;
    }

    static List<File> copyOf(List<File> l) {
        return new ArrayList<File>(Arrays.asList(l.toArray(new File[0])));
    }
}
