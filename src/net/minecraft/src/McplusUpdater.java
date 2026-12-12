package net.minecraft.src;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Enumeration;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * mcplus: checks GitHub for a newer release when the game starts (Misc > Check for Updates) and installs
 * one into the Prism instance the game runs from. The download is checked, then mcplus.update.UpdateInstaller
 * runs as its own process and writes the files once the game has closed, keeping the minecraft folder
 * (worlds, settings) and instance.cfg. Pressing the button when up to date reinstalls the current release.
 */
final class McplusUpdater {
    static final String REPO = "phoenixinflames/Minecraft-Silver-Edition";
    private static final String API = "https://api.github.com/repos/" + REPO + "/releases/latest";
    private static final String DOWNLOADS = "https://github.com/" + REPO + "/releases/download/";
    static final String PAGE = "https://github.com/" + REPO + "/releases/latest";

    enum State { OFF, CHECKING, FAILED, LATEST, NEWER }
    enum Install { NONE, DOWNLOADING, READY, FAILED }

    static volatile State state = State.OFF;
    static volatile String latest;
    /** The latest release's description on GitHub (its changelog, markdown), or null. */
    static volatile String notes;
    private static volatile String zipUrl;
    static volatile Install install = Install.NONE;
    static volatile float progress;
    static volatile String installError;
    /** The helper process waits for this pipe to close (the game exiting); kept so it stays open. */
    private static Process helper;
    private static OutputStream helperPipe;

    private McplusUpdater() {}

    /** At startup: look for a newer release in the background. */
    static void check() {
        if (!McplusOptions.checkUpdates || state == State.CHECKING) {
            return;
        }
        state = State.CHECKING;
        Thread t = new Thread(McplusUpdater::fetchLatest, "Update check");
        t.setDaemon(true);
        t.start();
    }

    private static void fetchLatest() {
        try {
            HttpURLConnection c = open(System.getProperty("mcplus.update.api", API));
            JsonObject o;
            try (InputStreamReader r = new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8)) {
                o = new JsonParser().parse(r).getAsJsonObject();
            }
            String tag = o.get("tag_name").getAsString();
            String url = null;
            for (JsonElement e : o.getAsJsonArray("assets")) {
                String n = e.getAsJsonObject().get("name").getAsString();
                String u = e.getAsJsonObject().get("browser_download_url").getAsString();
                if (n.startsWith("Minecraft-Silver-Edition") && n.endsWith(".zip") && u.startsWith(DOWNLOADS)) { // with or without a version (1.1 had one)
                    url = u;
                }
            }
            if (url == null) {
                throw new IOException("the latest release has no instance zip");
            }
            latest = tag.replaceFirst("^[vV]", "");
            JsonElement body = o.get("body");
            notes = body == null || body.isJsonNull() ? null : body.getAsString();
            zipUrl = url;
            // self-tests can pretend to be an older version
            state = compare(latest, System.getProperty("mcplus.update.current", mcplus.Tweaks.VERSION)) > 0 ? State.NEWER : State.LATEST;
            System.out.println("[mcplus] update check: latest release " + latest + ", this is " + mcplus.Tweaks.VERSION + " (" + state + ")");
        } catch (Throwable e) {
            state = State.FAILED;
            System.out.println("[mcplus] update check failed: " + e);
        }
    }

    /** Version numbers compared part by part (1.10 is newer than 1.9). */
    static int compare(String a, String b) {
        String[] x = a.split("[^0-9]+");
        String[] y = b.split("[^0-9]+");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = i < x.length && !x[i].isEmpty() ? Integer.parseInt(x[i]) : 0;
            int q = i < y.length && !y[i].isEmpty() ? Integer.parseInt(y[i]) : 0;
            if (p != q) {
                return p < q ? -1 : 1;
            }
        }
        return 0;
    }

    /** The Prism instance folder the game runs from, or null (run from elsewhere: no installing). */
    static File instance(Minecraft mc) {
        String forced = System.getProperty("mcplus.update.instance");
        File d = forced != null ? new File(forced) : mc.mcDataDir.getAbsoluteFile().getParentFile();
        return d != null && new File(d, "mmc-pack.json").isFile() && new File(d, "patches/mcplus.json").isFile() ? d : null;
    }

    /** Downloads the latest release and starts the installer, which finishes when the game closes. */
    static void startInstall(final Minecraft mc) {
        final File inst = instance(mc);
        final String url = zipUrl;
        if (inst == null || url == null || install == Install.DOWNLOADING || install == Install.READY) {
            return;
        }
        install = Install.DOWNLOADING;
        progress = 0.0F;
        Thread t = new Thread(() -> {
            try {
                File dir = new File(inst, ".mcse-update");
                dir.mkdirs();
                File part = new File(dir, "download.part");
                File zip = new File(dir, "release.zip");
                HttpURLConnection c = open(url);
                long total = c.getContentLengthLong();
                try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(part)) {
                    byte[] b = new byte[65536];
                    long done = 0;
                    for (int n; (n = in.read(b)) > 0;) {
                        out.write(b, 0, n);
                        done += n;
                        progress = total > 0 ? (float) done / total : 0.0F;
                    }
                }
                Files.move(part.toPath(), zip.toPath(), StandardCopyOption.REPLACE_EXISTING);
                verify(zip);
                startHelper(zip, inst);
                install = Install.READY;
            } catch (Throwable e) {
                installError = e.getMessage() != null ? e.getMessage() : e.toString();
                install = Install.FAILED;
                System.out.println("[mcplus] update download failed: " + e);
            }
        }, "Update download");
        t.setDaemon(true);
        t.start();
    }

    /** The zip must be a real instance: the game jar, its component and the pack list. */
    private static void verify(File zip) throws IOException {
        boolean jar = false, comp = false, pack = false;
        try (ZipFile z = new ZipFile(zip)) {
            for (Enumeration<? extends ZipEntry> en = z.entries(); en.hasMoreElements();) {
                String n = en.nextElement().getName();
                jar |= n.startsWith("libraries/minecraft-se-") && n.endsWith(".jar");
                comp |= n.equals("patches/mcplus.json");
                pack |= n.equals("mmc-pack.json");
            }
        }
        if (!jar || !comp || !pack) {
            throw new IOException("the download is not a Minecraft Silver Edition release");
        }
    }

    /** Copies the installer class out of the game jar (which it replaces) and starts it. */
    private static void startHelper(File zip, File inst) throws IOException {
        File dir = Files.createTempDirectory("mcse-update").toFile();
        File cls = new File(dir, "mcplus/update/UpdateInstaller.class");
        cls.getParentFile().mkdirs();
        try (InputStream in = mcplus.update.UpdateInstaller.class.getResourceAsStream("UpdateInstaller.class")) {
            if (in == null) {
                throw new IOException("the installer is missing from the game");
            }
            Files.copy(in, cls.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
        File bin = new File(System.getProperty("java.home"), "bin");
        File java = new File(bin, "javaw.exe");
        if (!java.isFile()) {
            java = new File(bin, System.getProperty("os.name").startsWith("Windows") ? "java.exe" : "java");
        }
        ProcessBuilder pb = new ProcessBuilder(java.getPath(), "-cp", dir.getPath(), "mcplus.update.UpdateInstaller", zip.getPath(), inst.getPath());
        File log = new File(inst, "mcse-update.log");
        pb.redirectOutput(ProcessBuilder.Redirect.appendTo(log));
        pb.redirectError(ProcessBuilder.Redirect.appendTo(log));
        helper = pb.start();
        helperPipe = helper.getOutputStream();
        System.out.println("[mcplus] update helper started, installs when the game closes (log: " + log + ")");
    }

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(15000);
        c.setRequestProperty("User-Agent", "Minecraft-Silver-Edition-Updater");
        c.setInstanceFollowRedirects(true);
        int code = c.getResponseCode();
        if (code != 200) {
            throw new IOException("GitHub answered " + code);
        }
        return c;
    }
}
