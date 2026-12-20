/*
 * Based on e4mc Retro's CloudflaredWrapper (https://github.com/xhyrom/e4mc-retro, Apache-2.0).
 * Uses Cloudflare's free "quick tunnels" (cloudflared). The binary is downloaded from
 * Cloudflare's official GitHub release and verified against a pinned SHA-256.
 */
package mcplus.e4mc;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class Cloudflared {
    public static final String PREFIX = "cloudflared://";
    private static final String VERSION = "2026.3.0";
    private static File binary;
    private static final Map<String, Integer> clientPorts = new ConcurrentHashMap<String, Integer>();
    private static final Map<String, Process> clientProcs = new ConcurrentHashMap<String, Process>();

    private Cloudflared() {}

    /** Release file name and its SHA-256 for this system, or null if Cloudflare has none. */
    static String[] asset(String os, String arch) {
        os = os.toLowerCase(Locale.ROOT);
        arch = arch.toLowerCase(Locale.ROOT);
        boolean arm64 = arch.equals("aarch64") || arch.equals("arm64");
        boolean x64 = arch.equals("amd64") || arch.equals("x86_64");
        boolean x86 = arch.equals("x86") || arch.equals("i386") || arch.equals("i686");
        boolean arm = arch.startsWith("arm") && !arm64;
        if (os.startsWith("mac") || os.contains("darwin")) {
            if (arm64) return new String[] {"cloudflared-darwin-arm64.tgz", "2aae4f69b0fc1c671b8353b4f594cbd902cd1e360c8eed2b8cad4602cb1546fb"};
            if (x64) return new String[] {"cloudflared-darwin-amd64.tgz", "0f30140c4a5e213d22f951ef4c964cac5fb6a5f061ba6eba5ea932999f7c0394"};
        } else if (os.startsWith("win")) {
            if (x86) return new String[] {"cloudflared-windows-386.exe", "e00a9e9fed12f8a8f5703539c4662750dd5472d35c16dcbbdc5869f3fe5e238b"};
            // Windows on ARM runs the 64-bit Intel build.
            if (x64 || arm64) return new String[] {"cloudflared-windows-amd64.exe", "59b12880b24af581cf5b1013db601c7d843b9b097e9c78aa5957c7f39f741885"};
        } else if (os.contains("linux")) {
            if (x64) return new String[] {"cloudflared-linux-amd64", "4a9e50e6d6d798e90fcd01933151a90bf7edd99a0a55c28ad18f2e16263a5c30"};
            if (arm64) return new String[] {"cloudflared-linux-arm64", "0755ba4cbab59980e6148367fcf53a8f3ec85a97deefd63c2420cf7850769bee"};
            if (arm) return new String[] {"cloudflared-linux-arm", "ca16ed5253373846f7d366d591669d0e868e0724e35599abad2c8b2bc2340cfa"};
            if (x86) return new String[] {"cloudflared-linux-386", "7d59f6ef7b4c255edd88187c74d2b4ecd895b6f5c4aca2cae0c4411eacebcbbd"};
        }
        return null;
    }

    /** Finds or downloads the cloudflared program. Blocking; call off the main thread. */
    public static synchronized File binary() throws Exception {
        if (binary != null && binary.isFile()) {
            return binary;
        }
        String os = System.getProperty("os.name");
        boolean windows = os.toLowerCase(Locale.ROOT).startsWith("win");
        String path = System.getenv("PATH");
        if (path != null) {
            for (String dir : path.split(File.pathSeparator)) {
                File f = new File(dir, windows ? "cloudflared.exe" : "cloudflared");
                if (f.isFile() && (windows || f.canExecute())) {
                    return binary = f;
                }
            }
        }
        String[] asset = asset(os, System.getProperty("os.arch"));
        if (asset == null) {
            throw new IllegalStateException("Cloudflare has no tunnel helper for " + os + " " + System.getProperty("os.arch"));
        }
        String localAppData = System.getenv("LOCALAPPDATA");
        File dir = new File(localAppData != null ? localAppData : System.getProperty("user.home"), "e4mc-retro");
        dir.mkdirs();
        boolean tgz = asset[0].endsWith(".tgz");
        File target = new File(dir, "cloudflared-" + VERSION + (windows ? ".exe" : ""));
        // macOS comes as an archive: keep it next to the program, and check that.
        File download = tgz ? new File(dir, "cloudflared-" + VERSION + ".tgz") : target;
        if (!download.isFile() || !asset[1].equals(sha256(download))) {
            E4mc.log("downloading cloudflared " + VERSION + " " + asset[0] + " (one time)");
            E4mc.chat("§7Downloading Cloudflare tunnel helper (one time)...");
            Path tmp = Files.createTempFile(dir.toPath(), "cloudflared-", ".tmp");
            try {
                try (InputStream in = new URL("https://github.com/cloudflare/cloudflared/releases/download/" + VERSION + "/" + asset[0]).openStream();
                     OutputStream out = Files.newOutputStream(tmp)) {
                    byte[] buf = new byte[65536];
                    int n;
                    while ((n = in.read(buf)) != -1) {
                        out.write(buf, 0, n);
                    }
                }
                String actual = sha256(tmp.toFile());
                if (!asset[1].equalsIgnoreCase(actual)) {
                    throw new SecurityException("cloudflared checksum mismatch: " + actual);
                }
                Files.move(tmp, download.toPath(), StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(tmp);
            }
        }
        if (tgz) {
            Process tar = new ProcessBuilder("tar", "-xzf", download.getAbsolutePath(), "-C", dir.getAbsolutePath(), "cloudflared").start();
            if (!tar.waitFor(60, TimeUnit.SECONDS) || tar.exitValue() != 0) {
                throw new IllegalStateException("could not unpack " + download.getName());
            }
            Files.move(new File(dir, "cloudflared").toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
        if (!windows && !target.setExecutable(true)) {
            throw new IllegalStateException("could not mark " + target + " as runnable");
        }
        return binary = target;
    }

    private static String sha256(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        try (InputStream in = Files.newInputStream(f.toPath())) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) != -1) {
                md.update(buf, 0, n);
            }
        }
        StringBuilder sb = new StringBuilder();
        for (byte b : md.digest()) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }

    private static void drain(final Process p, final Pattern pattern, final java.util.function.Consumer<String> onMatch, String name) {
        Thread t = new Thread(() -> {
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                String line;
                while ((line = r.readLine()) != null) {
                    if (pattern != null) {
                        Matcher m = pattern.matcher(line);
                        if (m.find()) {
                            onMatch.accept(m.group(1));
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        }, name);
        t.setDaemon(true);
        t.start();
    }

    /** Whether a name can be looked up (tries for up to `ms`). */
    private static boolean resolves(String host, long ms) throws InterruptedException {
        long end = System.currentTimeMillis() + ms;
        while (true) {
            try {
                java.net.InetAddress.getAllByName(host);
                return true;
            } catch (java.net.UnknownHostException e) {
                if (System.currentTimeMillis() >= end) {
                    return false;
                }
                Thread.sleep(2000L);
            }
        }
    }

    /** A failure in a few plain words, for chat. */
    private static String reason(Throwable e) {
        if (e instanceof IllegalStateException && String.valueOf(e.getMessage()).contains("doesn't exist")) {
            return "Cloudflare's address didn't work";
        }
        if (e instanceof java.net.UnknownHostException || e instanceof java.net.ConnectException
                || e instanceof java.net.SocketTimeoutException) {
            return "couldn't download the Cloudflare helper, check your internet";
        }
        String m = e.getMessage();
        if (m == null) {
            return e.getClass().getSimpleName();
        }
        return m.length() > 90 ? m.substring(0, 90) + "..." : m;
    }

    static void kill(Process p) {
        if (p != null && p.isAlive()) {
            p.destroy();
            try {
                if (!p.waitFor(2, TimeUnit.SECONDS)) {
                    p.destroyForcibly();
                }
            } catch (InterruptedException e) {
                p.destroyForcibly();
            }
        }
    }

    /** Host side: a quick tunnel to the local LAN port. */
    static final class HostTunnel implements HostSession {
        private volatile State state = State.STARTING;
        private volatile String address;
        private volatile Process proc;

        @Override
        public void startAsync() {
            Thread t = new Thread(() -> {
                try {
                    ProcessBuilder pb = new ProcessBuilder(binary().getAbsolutePath(), "tunnel", "--no-autoupdate",
                        "--url", "tcp://127.0.0.1:" + E4mc.localPort);
                    pb.redirectErrorStream(true);
                    if (state == State.STOPPING || state == State.STOPPED) {
                        return;
                    }
                    proc = pb.start();
                    final String[] found = new String[1];
                    drain(proc, Pattern.compile("https://([a-zA-Z0-9-]+\\.trycloudflare\\.com)"), host -> {
                        if (found[0] == null) {
                            found[0] = host;
                        }
                    }, "cloudflared-host");
                    long end = System.currentTimeMillis() + 40000L;
                    while (found[0] == null && proc.isAlive() && System.currentTimeMillis() < end) {
                        Thread.sleep(100L);
                    }
                    if (found[0] == null) {
                        if (state != State.STARTING) {
                            return;
                        }
                        throw new IllegalStateException(proc.isAlive() ? "cloudflared gave no address within 40 s"
                            : "cloudflared exited with code " + proc.exitValue());
                    }
                    // Cloudflare sometimes hands out a name it never puts in DNS: nobody could join, so don't show it
                    if (!resolves(found[0], 30000L)) {
                        throw new IllegalStateException("Cloudflare's address " + found[0] + " doesn't exist on the internet");
                    }
                    if (state != State.STARTING) {
                        return;
                    }
                    address = PREFIX + found[0];
                    state = State.STARTED;
                    E4mc.onAddressReady(this, address, true);
                } catch (Throwable e) {
                    E4mc.log("cloudflared host failed: " + e);
                    E4mc.failReason = reason(e);
                    if (state == State.STARTING) {
                        kill(proc);
                        state = State.UNHEALTHY;
                        E4mc.onSessionFailed(this, false);
                    }
                } finally {
                    if (state != State.STARTED) {
                        kill(proc); // stopped while the program was starting: stop() had nothing to end yet, and it ran on
                    }
                }
            }, "cloudflared-start");
            t.setDaemon(true);
            t.start();
        }

        @Override
        public void stop() {
            state = State.STOPPING;
            kill(proc);
            state = State.STOPPED;
        }

        @Override
        public State state() {
            return state;
        }

        @Override
        public String address() {
            return address;
        }
    }

    /**
     * Client side: turns "cloudflared://host" into a local proxy address. Called
     * from ServerAddress parsing (connect thread / server-list ping threads).
     */
    public static String rewriteAddress(String addr) {
        if (addr == null || !addr.trim().toLowerCase(Locale.ROOT).startsWith(PREFIX)) {
            return addr;
        }
        String host = addr.trim().substring(PREFIX.length()).replaceAll("/+$", "");
        if (host.isEmpty()) {
            return addr;
        }
        try {
            Integer port = clientPorts.get(host);
            Process existing = clientProcs.get(host);
            if (port == null || existing == null || !existing.isAlive()) {
                synchronized (Cloudflared.class) {
                    int p;
                    try (ServerSocket s = new ServerSocket(0)) {
                        p = s.getLocalPort();
                    }
                    ProcessBuilder pb = new ProcessBuilder(binary().getAbsolutePath(), "access", "tcp",
                        "--hostname", host, "--url", "127.0.0.1:" + p);
                    pb.redirectErrorStream(true);
                    Process proc = pb.start();
                    drain(proc, null, null, "cloudflared-client");
                    clientPorts.put(host, p);
                    clientProcs.put(host, proc);
                    port = p;
                    waitForPort(p, 10000);
                }
            }
            return "127.0.0.1:" + port;
        } catch (Exception e) {
            E4mc.log("could not start cloudflared client proxy: " + e);
            return addr;
        }
    }

    private static void waitForPort(int port, long timeoutMs) throws InterruptedException {
        long end = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < end) {
            try (java.net.Socket s = new java.net.Socket()) {
                s.connect(new java.net.InetSocketAddress("127.0.0.1", port), 300);
                return;
            } catch (Exception e) {
                Thread.sleep(200);
            }
        }
    }

    public static void stopClients() {
        for (Process p : clientProcs.values()) {
            kill(p);
        }
        clientProcs.clear();
        clientPorts.clear();
    }
}
