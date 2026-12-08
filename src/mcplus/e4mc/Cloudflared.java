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
    private static final String SHA256_WINDOWS_AMD64 = "59b12880b24af581cf5b1013db601c7d843b9b097e9c78aa5957c7f39f741885";
    private static final String SHA256_WINDOWS_386 = "e00a9e9fed12f8a8f5703539c4662750dd5472d35c16dcbbdc5869f3fe5e238b";

    private static File binary;
    private static final Map<String, Integer> clientPorts = new ConcurrentHashMap<String, Integer>();
    private static final Map<String, Process> clientProcs = new ConcurrentHashMap<String, Process>();

    private Cloudflared() {}

    /** Finds or downloads cloudflared.exe. Blocking; call off the main thread. */
    public static synchronized File binary() throws Exception {
        if (binary != null && binary.isFile()) {
            return binary;
        }
        String os = System.getProperty("os.name").toLowerCase(Locale.ROOT);
        if (!os.contains("win")) {
            throw new IllegalStateException("cloudflared auto-download is only set up for Windows in this build");
        }
        String path = System.getenv("PATH");
        if (path != null) {
            for (String dir : path.split(File.pathSeparator)) {
                File f = new File(dir, "cloudflared.exe");
                if (f.isFile()) {
                    return binary = f;
                }
            }
        }
        String localAppData = System.getenv("LOCALAPPDATA");
        File dir = new File(localAppData != null ? localAppData : System.getProperty("user.home"), "e4mc-retro");
        dir.mkdirs();
        boolean x64 = System.getProperty("os.arch").contains("64");
        String asset = x64 ? "cloudflared-windows-amd64.exe" : "cloudflared-windows-386.exe";
        String expected = x64 ? SHA256_WINDOWS_AMD64 : SHA256_WINDOWS_386;
        File target = new File(dir, "cloudflared-" + VERSION + ".exe");
        if (target.isFile() && expected.equals(sha256(target))) {
            return binary = target;
        }
        E4mc.log("downloading cloudflared " + VERSION + " (one time, ~60 MB)");
        E4mc.chat("§7Downloading Cloudflare tunnel helper (one time)...");
        Path tmp = Files.createTempFile(dir.toPath(), "cloudflared-", ".tmp");
        try {
            try (InputStream in = new URL("https://github.com/cloudflare/cloudflared/releases/download/" + VERSION + "/" + asset).openStream();
                 OutputStream out = Files.newOutputStream(tmp)) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) != -1) {
                    out.write(buf, 0, n);
                }
            }
            String actual = sha256(tmp.toFile());
            if (!expected.equalsIgnoreCase(actual)) {
                throw new SecurityException("cloudflared checksum mismatch: " + actual);
            }
            Files.move(tmp, target.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(tmp);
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
                    drain(proc, Pattern.compile("https://([a-zA-Z0-9-]+\\.trycloudflare\\.com)"), host -> {
                        if (address == null) {
                            address = PREFIX + host;
                            state = State.STARTED;
                            E4mc.onAddressReady(this, address, true);
                        }
                    }, "cloudflared-host");
                    if (!proc.waitFor(40, TimeUnit.SECONDS) && address == null) {
                        throw new IllegalStateException("cloudflared gave no address within 40 s");
                    }
                    if (address == null && state == State.STARTING) {
                        throw new IllegalStateException("cloudflared exited with code " + proc.exitValue());
                    }
                } catch (Throwable e) {
                    E4mc.log("cloudflared host failed: " + e);
                    if (state == State.STARTING) {
                        kill(proc);
                        state = State.UNHEALTHY;
                        E4mc.onSessionFailed(this, false);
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
