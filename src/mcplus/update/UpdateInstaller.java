package mcplus.update;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Enumeration;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Installs a downloaded release into a Prism instance once the game has closed.
 * <p>
 * Started by the game (McplusUpdater) as its own small Java process, from a copy of this class outside
 * the game jar, with the game holding the other end of its standard input: when the game exits, the
 * input ends and the install starts (on Windows the running game's jar can't be replaced).
 * <p>
 * Only the release's own files are written: mmc-pack.json, patches/*.json, libraries/minecraft-se-*.jar
 * and licenses/*.txt. The minecraft folder (worlds, settings, screenshots, resource packs) and
 * instance.cfg (Prism's memory and Java settings) are never touched. Old minecraft-se-*.jar files are
 * removed afterwards.
 * <p>
 * Usage: java -cp &lt;dir&gt; mcplus.update.UpdateInstaller &lt;release zip&gt; &lt;instance folder&gt; [nowait]
 */
public final class UpdateInstaller {
    private static PrintStream log = System.out;

    private UpdateInstaller() {}

    public static void main(String[] args) throws Exception {
        File zip = new File(args[0]);
        File instance = new File(args[1]);
        log("update helper started for " + instance);
        if (args.length < 3 || !"nowait".equals(args[2])) {
            // the game holds our input open; it ends when the game closes (or is killed)
            InputStream in = System.in;
            try {
                while (in.read() >= 0) {
                    // nothing is sent; just wait
                }
            } catch (IOException ignored) {
            }
            log("game closed");
        }
        long until = System.currentTimeMillis() + 180000L;
        String error = null;
        while (System.currentTimeMillis() < until) {
            try {
                install(zip, instance);
                log("update installed");
                if (!zip.delete()) {
                    zip.deleteOnExit();
                }
                return;
            } catch (IOException e) {
                // usually the old jar is still locked for a moment after the game closes
                error = e.toString();
                Thread.sleep(1000L);
            }
        }
        log("update failed: " + error);
        System.exit(1);
    }

    /** The release files the installer may write, or null for anything else in the zip. */
    static String target(String name) {
        if (name.contains("..") || name.contains("\\") || name.startsWith("/")) {
            return null;
        }
        if (name.equals("mmc-pack.json")) {
            return name;
        }
        String[] p = name.split("/");
        if (p.length != 2) {
            return null;
        }
        if (p[0].equals("patches") && p[1].endsWith(".json")
            || p[0].equals("libraries") && p[1].startsWith("minecraft-se-") && p[1].endsWith(".jar")
            || p[0].equals("licenses") && p[1].endsWith(".txt")) {
            return name;
        }
        return null;
    }

    static void install(File zipFile, File instance) throws IOException {
        if (!new File(instance, "mmc-pack.json").isFile()) {
            throw new IOException("not a Prism instance: " + instance);
        }
        List<String> jars = new ArrayList<String>();
        try (ZipFile z = new ZipFile(zipFile)) {
            // order: game jar first, then the files that point to it, the pack list last
            List<ZipEntry> first = new ArrayList<ZipEntry>();
            List<ZipEntry> middle = new ArrayList<ZipEntry>();
            ZipEntry pack = null;
            for (Enumeration<? extends ZipEntry> en = z.entries(); en.hasMoreElements();) {
                ZipEntry e = en.nextElement();
                String t = e.isDirectory() ? null : target(e.getName());
                if (t == null) {
                    continue;
                }
                if (t.startsWith("libraries/")) {
                    first.add(e);
                    jars.add(t.substring("libraries/".length()));
                } else if (t.equals("mmc-pack.json")) {
                    pack = e;
                } else {
                    middle.add(e);
                }
            }
            if (jars.isEmpty() || pack == null) {
                throw new IOException("the download is not a Minecraft Silver Edition release");
            }
            first.addAll(middle);
            first.add(pack);
            for (ZipEntry e : first) {
                File out = new File(instance, e.getName());
                out.getParentFile().mkdirs();
                File tmp = new File(out.getParentFile(), out.getName() + ".new");
                try (InputStream in = z.getInputStream(e)) {
                    Files.copy(in, tmp.toPath(), StandardCopyOption.REPLACE_EXISTING);
                }
                try {
                    Files.move(tmp.toPath(), out.toPath(), StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException ex) {
                    tmp.delete();
                    throw ex;
                }
                log("wrote " + e.getName());
            }
        }
        File[] libs = new File(instance, "libraries").listFiles();
        if (libs != null) {
            for (File f : libs) {
                String n = f.getName();
                if (n.startsWith("minecraft-se-") && n.endsWith(".jar") && !jars.contains(n)) {
                    log((f.delete() ? "removed " : "could not remove ") + "libraries/" + n);
                }
            }
        }
    }

    private static void log(String s) {
        log.println(new SimpleDateFormat("HH:mm:ss").format(new Date()) + " " + s);
        log.flush();
    }
}
