package mcplus.e4mc;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.src.GuiScreen;
import net.minecraft.src.Minecraft;

/**
 * Glue between the game and e4mc: "Open to LAN" also publishes the world on a
 * public address, so friends can join without port forwarding.
 *
 * Backends (backend=auto starts both at once; the first with an address wins and the other is stopped, so a
 * relay that is down no longer delays the address by its time-outs):
 *  1. e4mc relay ("quiclime") - gives a normal address anyone can join with any 1.6.4 client.
 *  2. Cloudflare quick tunnel - gives a cloudflared://... address; joiners need this game build.
 */
public final class E4mc {
    public static final class Config {
        public boolean enabled = true;
        /** auto, quiclime or cloudflared */
        public String backend = "auto";
        public boolean useBroker = true;
        /** e4mc-retro broker: its relays understand 1.6.4 connections (the modern e4mc relays do not). */
        public String brokerUrl = "https://broker.e4mc.xhyrom.dev/getBestRelay";
        public String relayHost = "de-fra1.rl.e4mc.xhyrom.dev";
        public int relayPort = 25575;
    }

    public static Config config = new Config();

    /** Host World services (McplusOptions.hostService): Auto tries e4mc and Cloudflare at once, the first that works wins. */
    public static final int SERVICE_AUTO = 0, SERVICE_CLOUDFLARE = 1, SERVICE_E4MC = 2, SERVICE_E4MC_RETRO = 3;
    public static final String[] SERVICE_NAMES = {"Auto", "Cloudflare", "e4mc", "e4mc Retro"};
    /** The main e4mc service: its relays need the newer-Minecraft handshake (preface), so joiners need this game. */
    public static final String MAIN_BROKER = "https://broker.e4mc.link/getBestRelay";
    public static volatile int localPort;
    /** The backend in use, once one has an address. */
    private static HostSession session;
    /** Backends started and still trying for an address. */
    private static List<HostSession> racing = new ArrayList<HostSession>();
    private static final ConcurrentLinkedQueue<String> pendingChat = new ConcurrentLinkedQueue<String>();
    private static boolean shutdownHookAdded;

    private E4mc() {}

    public static void log(String msg) {
        System.out.println("[e4mc] " + msg);
    }

    /**
     * Joining a world hosted on the main e4mc service (*.e4mc.link): its relays find the world from the newer
     * Minecraft's first message (a handshake naming the address), which 1.6.4 doesn't send. So this game sends one
     * first; the host's game (QuiclimeSession) drops it before the 1.6.4 server sees it. Other addresses: nothing.
     */
    public static void preface(java.net.Socket s, String host, int port) throws java.io.IOException {
        if (host == null || !host.toLowerCase(Locale.ROOT).endsWith(".e4mc.link")) {
            return;
        }
        java.io.ByteArrayOutputStream p = new java.io.ByteArrayOutputStream();
        p.write(0); // handshake
        varInt(p, 763);
        byte[] h = host.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        varInt(p, h.length);
        p.write(h, 0, h.length);
        p.write(port >> 8 & 0xFF);
        p.write(port & 0xFF);
        varInt(p, 2); // login
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        varInt(out, p.size());
        p.writeTo(out);
        s.getOutputStream().write(out.toByteArray());
        s.getOutputStream().flush();
    }

    private static void varInt(java.io.ByteArrayOutputStream o, int v) {
        while ((v & ~0x7F) != 0) {
            o.write(v & 0x7F | 0x80);
            v >>>= 7;
        }
        o.write(v);
    }

    /** Thread-safe: the message is shown on the next client tick. */
    public static void chat(String msg) {
        pendingChat.add(msg);
    }

    public static void loadConfig(File gameDir) {
        File f = new File(gameDir, "config/e4mc.properties");
        Properties p = new Properties();
        if (f.exists()) {
            try (InputStream in = new FileInputStream(f)) {
                p.load(in);
            } catch (Exception e) {
                log("could not read " + f + ": " + e);
            }
        }
        Config c = new Config();
        c.enabled = Boolean.parseBoolean(p.getProperty("enabled", String.valueOf(c.enabled)));
        c.backend = p.getProperty("backend", c.backend).trim().toLowerCase(Locale.ROOT);
        c.useBroker = Boolean.parseBoolean(p.getProperty("useBroker", String.valueOf(c.useBroker)));
        c.brokerUrl = p.getProperty("brokerUrl", c.brokerUrl).trim();
        c.relayHost = p.getProperty("relayHost", c.relayHost).trim();
        try {
            c.relayPort = Integer.parseInt(p.getProperty("relayPort", String.valueOf(c.relayPort)).trim());
        } catch (NumberFormatException ignored) {
        }
        config = c;
        if (!f.exists()) {
            p.setProperty("enabled", String.valueOf(c.enabled));
            p.setProperty("backend", c.backend);
            p.setProperty("useBroker", String.valueOf(c.useBroker));
            p.setProperty("brokerUrl", c.brokerUrl);
            p.setProperty("relayHost", c.relayHost);
            p.setProperty("relayPort", String.valueOf(c.relayPort));
            f.getParentFile().mkdirs();
            try (OutputStream out = new FileOutputStream(f)) {
                p.store(out, "Online LAN hosting (e4mc). enabled=false turns it off. backend: auto, quiclime or cloudflared");
            } catch (Exception e) {
                log("could not write " + f + ": " + e);
            }
        }
    }

    /** Self-tests stay off the internet unless they test hosting itself. */
    private static final boolean OFFLINE_TEST = System.getProperty("mcplus.autotest") != null && System.getProperty("mcplus.autotest.e4mc") == null
        && System.getProperty("mcplus.autotest.host") == null && System.getProperty("mcplus.opt.hostService") == null;

    /** Called after the integrated server opened its LAN port. */
    public static synchronized void onLanOpened(int port) {
        localPort = port;
        if (OFFLINE_TEST) {
            return;
        }
        if (!config.enabled) {
            log("disabled in config/e4mc.properties");
            return;
        }
        chat("§7Getting an address so friends outside your network can join too...");
        open(port);
    }

    /** Which try of getting back online this is (0: not trying), and a number that changes when hosting is stopped. */
    private static int retry;
    private static int epoch;

    /** Auto's first choice (e4mc) while Cloudflare waits its turn. */
    private static HostSession preferred;

    /** e4mc failed, or has no address after 10 s: Cloudflare joins in, and the first with an address wins. */
    private static synchronized void fallBack(HostSession from) {
        if (preferred != from) {
            return;
        }
        preferred = null;
        if (session == null) {
            start(new Cloudflared.HostTunnel());
        }
    }

    private static synchronized void open(int port) {
        stop();
        failReason = null;
        int svc = net.minecraft.src.McplusOptions.hostService; // Multiplayer Settings > Host World Service
        if (svc == SERVICE_E4MC_RETRO) {
            start(new QuiclimeSession(config.brokerUrl));
        }
        if (svc == SERVICE_AUTO || svc == SERVICE_E4MC) {
            HostSession main = new QuiclimeSession(MAIN_BROKER);
            if (svc == SERVICE_AUTO) {
                preferred = main;
                Thread t = new Thread(() -> {
                    try {
                        Thread.sleep(10000L);
                    } catch (InterruptedException e) {
                        return;
                    }
                    fallBack(main);
                }, "e4mc-fallback");
                t.setDaemon(true);
                t.start();
            }
            start(main);
        }
        if (svc == SERVICE_CLOUDFLARE) {
            start(new Cloudflared.HostTunnel());
        }
        if (!shutdownHookAdded) {
            shutdownHookAdded = true;
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                stop();
                Cloudflared.stopClients();
            }, "e4mc-shutdown"));
        }
    }

    private static void start(HostSession s) {
        log("starting " + s.getClass().getSimpleName());
        racing.add(s);
        s.startAsync();
    }

    /** Why the Cloudflare tunnel last failed, shown if nothing else works either. */
    static volatile String failReason;

    static synchronized void onSessionFailed(HostSession failed, boolean wasStarted) {
        if (racing.remove(failed)) {
            log("backend " + failed.getClass().getSimpleName() + " failed");
            failed.stop();
            fallBack(failed);
            if (!racing.isEmpty() || session != null) {
                return; // another backend is still trying
            }
        } else if (failed != session) {
            return; // an old session that was replaced or stopped
        }
        if (wasStarted && session == failed) {
            session = null;
            retry = 1;
        }
        if (retry > 0 && retry <= 8) {
            if (retry == 1) {
                chat("§eOnline hosting lost its connection. Getting a new address...");
            }
            final int mine = ++epoch;
            final long wait = Math.min(60L, 2L << retry) * 1000L;
            retry++;
            Thread t = new Thread(() -> {
                try {
                    Thread.sleep(wait);
                } catch (InterruptedException e) {
                    return;
                }
                synchronized (E4mc.class) {
                    if (epoch == mine && localPort != 0) {
                        int r = retry;
                        open(localPort);
                        retry = r;
                    }
                }
            }, "e4mc-retry");
            t.setDaemon(true);
            t.start();
            return;
        }
        retry = 0;
        chat("§cCouldn't open your world online right now" + (failReason == null ? "" : " (" + failReason + ")")
                + ". LAN still works; try /e4mc restart later.");
    }

    static void onAddressReady(HostSession s, String address, boolean needsThisBuild) {
        synchronized (E4mc.class) {
            if (session == null && racing.remove(s)) {
                session = s; // first with an address: stop the others
                retry = 0;
                for (HostSession other : racing) {
                    other.stop();
                }
                racing.clear();
            }
            if (s != session) {
                return;
            }
        }
        log("public address: " + address);
        chat("§aPlayers anywhere can now join with this address:");
        chat("  §f" + address + " §7(copied - just paste it)");
        chat(needsThisBuild
            ? "§7They go to Multiplayer > Direct Connect and paste it. They need this same game, and it can take a minute to start working."
            : "§7They go to Multiplayer > Direct Connect and paste it.");
        try {
            GuiScreen.setClipboardString(address);
        } catch (Throwable ignored) {
        }
    }

    public static synchronized void stop() {
        epoch++;
        retry = 0;
        preferred = null;
        for (HostSession other : racing) {
            other.stop();
        }
        racing.clear();
        if (session != null) {
            HostSession s = session;
            session = null;
            s.stop();
        }
    }

    public static synchronized boolean restart() {
        if (localPort == 0) {
            return false;
        }
        onLanOpened(localPort);
        return true;
    }

    public static synchronized String status() {
        if (session == null) {
            return racing.isEmpty() ? "not running" : "starting";
        }
        return session.state() == HostSession.State.STARTED ? "online at " + session.address() : session.state().name().toLowerCase(Locale.ROOT);
    }

    /** Called once per client tick on the main thread. */
    public static void clientTick(Minecraft mc) {
        if (pendingChat.isEmpty() || mc.ingameGUI == null) {
            return;
        }
        String msg;
        while ((msg = pendingChat.poll()) != null) {
            mc.ingameGUI.getChatGUI().printChatMessage(msg);
        }
    }
}
