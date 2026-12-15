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

    /** Called after the integrated server opened its LAN port. */
    public static synchronized void onLanOpened(int port) {
        localPort = port;
        if (!config.enabled) {
            log("disabled in config/e4mc.properties");
            return;
        }
        stop();
        failReason = null;
        chat("§7Getting an address so friends outside your network can join too...");
        if (!"cloudflared".equals(config.backend)) {
            start("quiclime");
        }
        if (!"quiclime".equals(config.backend)) {
            start("cloudflared");
        }
        if (!shutdownHookAdded) {
            shutdownHookAdded = true;
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                stop();
                Cloudflared.stopClients();
            }, "e4mc-shutdown"));
        }
    }

    private static void start(String backend) {
        log("starting backend " + backend);
        HostSession s = "cloudflared".equals(backend) ? new Cloudflared.HostTunnel() : new QuiclimeSession(config.brokerUrl);
        racing.add(s);
        s.startAsync();
    }

    /** Why the Cloudflare tunnel last failed, shown if nothing else works either. */
    static volatile String failReason;

    static synchronized void onSessionFailed(HostSession failed, boolean wasStarted) {
        if (racing.remove(failed)) {
            log("backend " + failed.getClass().getSimpleName() + " failed");
            failed.stop();
            if (!racing.isEmpty() || session != null) {
                return; // another backend is still trying
            }
        } else if (failed != session) {
            return; // an old session that was replaced or stopped
        }
        chat(wasStarted
            ? "§eOnline hosting connection lost. Type /e4mc restart to reconnect."
            : "§cCouldn't open your world online right now" + (failReason == null ? "" : " (" + failReason + ")")
                + ". LAN still works; try /e4mc restart later.");
    }

    static void onAddressReady(HostSession s, String address, boolean needsThisBuild) {
        synchronized (E4mc.class) {
            if (session == null && racing.remove(s)) {
                session = s; // first with an address: stop the others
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
