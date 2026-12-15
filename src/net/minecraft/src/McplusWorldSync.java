package net.minecraft.src;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.InterfaceAddress;
import java.net.MulticastSocket;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.zip.CRC32;

/**
 * mcplus: World Sync. Copies single player worlds between the player's own devices (a PC and a Steam Deck, say)
 * over the home network, with no accounts or cloud. Each game with the option on announces itself on the local
 * network every 2 seconds (UDP multicast and broadcast, like Open to LAN) and answers on a TCP port:
 * LIST (its worlds with when they were last played), PUSH (someone offers a world: the player is asked first)
 * and PULL (someone fetches a world the player asked for on their side). A world that arrives replaces the old
 * copy only after the old copy has been moved to backups/; a different world with the same folder name gets a
 * new folder. Only devices on the local network (private addresses) are listened to.
 *
 * A Node is one device. The game runs one (`get`); the self-test runs extra ones with their own folders.
 */
final class McplusWorldSync {
    static final int UDP_PORT = 4447;
    static final String GROUP = "224.0.2.60";
    static final int PROTOCOL = 2;
    private static final String MAGIC = "MCSE-SYNC";
    private static final long PEER_TIMEOUT = 8000L;
    private static final int MAX_FILES = 200000;

    private McplusWorldSync() {}

    /** What a node needs from whoever runs it (the game, or the self-test's fake devices). */
    interface Host {
        File saves();

        File backups();

        /** Is this world open (being played) here right now? */
        boolean isOpen(String folder);

        /**
         * Someone offers a world. Call `offer.answer(yes)` once, from any thread, within two minutes; until
         * then the sender waits. The world's folder is not open here (that was checked).
         */
        void offered(Offer offer);

        /** A transfer to or from this device began (to show its progress). */
        void started(Transfer t);

        /** The worlds on this device changed (one arrived). Called on the network thread. */
        void changed();

        /** Just before a world folder is moved (to let go of files the game still holds open). */
        void beforeMove();
    }

    /** One world as a device lists it. */
    static final class World {
        String folder;
        String name;
        long lastPlayed;
        long seed;
        long size;
        boolean open;

        World copy() {
            World w = new World();
            w.folder = this.folder;
            w.name = this.name;
            w.lastPlayed = this.lastPlayed;
            w.seed = this.seed;
            w.size = this.size;
            return w;
        }

        @Override
        public String toString() {
            return this.folder + " (" + this.name + ", played " + this.lastPlayed + ")";
        }
    }

    /** Another device seen on the network. */
    static final class Peer {
        final String id;
        volatile String name;
        volatile InetAddress addr;
        /** Every address it has been heard from (a computer with several network adapters can be heard on an
         *  address that can't be reached, such as an unplugged adapter's 169.254 one): tried in turn. */
        final Set<InetAddress> addrs = ConcurrentHashMap.newKeySet();
        volatile int port;
        volatile long seen;
        /** Its worlds, as last listed (null until then). */
        volatile List<World> worlds;
        volatile long listed;
        /** A background list of its worlds is under way (so a slow device doesn't get asked again meanwhile). */
        volatile boolean busy;
        /** Its Receive World screen is open: it takes worlds sent to it. */
        volatile boolean receiving;

        Peer(String id) {
            this.id = id;
        }
    }

    /** A world being sent or received. */
    static final class Transfer {
        final String world;
        final String device;
        final boolean incoming;
        volatile long done;
        volatile long total;
        volatile boolean finished;
        volatile boolean ok;
        volatile boolean cancel;
        volatile String message = "";
        /** Folder the world ended up in (incoming). */
        volatile String folder;
        /** Where the old copy went in backups (incoming, when one was replaced). */
        volatile String backup;
        volatile Socket socket;

        Transfer(String world, String device, boolean incoming) {
            this.world = world;
            this.device = device;
            this.incoming = incoming;
        }

        void finish(boolean ok, String message) {
            this.ok = ok;
            this.message = message;
            this.finished = true;
        }

        void cancel() {
            this.cancel = true;
            Socket s = this.socket;
            if (s != null) {
                try {
                    s.close();
                } catch (IOException ignored) {
                }
            }
        }

        int percent() {
            return this.total <= 0 ? 0 : (int) Math.min(100L, this.done * 100L / this.total);
        }
    }

    /** A world someone wants to send here, waiting for the player's answer. */
    static final class Offer {
        final String device;
        final World world;
        /** A world with this folder already here: same world (replaced, old one backed up) or another (kept). */
        final boolean replaces;
        final boolean otherWorld;
        private final CountDownLatch latch = new CountDownLatch(1);
        private volatile boolean yes;

        Offer(String device, World world, boolean replaces, boolean otherWorld) {
            this.device = device;
            this.world = world;
            this.replaces = replaces;
            this.otherWorld = otherWorld;
        }

        void answer(boolean yes) {
            this.yes = yes;
            this.latch.countDown();
        }

        boolean await() throws InterruptedException {
            return this.latch.await(120, TimeUnit.SECONDS) && this.yes;
        }
    }

    // ---- the game's own node

    private static Node node;

    /** The game's node while World Sync is on (started on first use), else null. */
    static synchronized Node get() {
        return node;
    }

    static synchronized void setRunning(boolean on, Host host, String name) {
        if (on && node == null) {
            Node n = new Node(name, host);
            try {
                n.start();
                node = n;
            } catch (IOException e) {
                System.out.println("[World Sync] could not start: " + e);
                n.stop();
            }
        } else if (!on && node != null) {
            node.stop();
            node = null;
        }
    }

    /** This computer's name as others see it ("steamdeck" reads "Steam Deck"). */
    static String deviceName() {
        String n = System.getenv("COMPUTERNAME");
        if (n == null || n.isEmpty()) {
            n = System.getenv("HOSTNAME");
        }
        if (n == null || n.isEmpty()) {
            try {
                n = InetAddress.getLocalHost().getHostName();
            } catch (IOException e) {
                n = null;
            }
        }
        if (n == null || n.isEmpty() || n.equals("localhost")) {
            n = System.getProperty("os.name", "Computer");
        }
        int dot = n.indexOf('.');
        if (dot > 0) {
            n = n.substring(0, dot);
        }
        if (n.equalsIgnoreCase("steamdeck")) {
            return "Steam Deck";
        }
        return n.length() > 32 ? n.substring(0, 32) : n;
    }

    // ---- worlds on disk

    /** Starts a background thread that doesn't keep the game open. */
    static void daemon(String name, Runnable r) {
        Thread t = new Thread(r, name);
        t.setDaemon(true);
        t.start();
    }

    /** The files of a world to send and their total size. */
    static long filesAndSize(File dir, List<String> out) {
        files(dir, "", out);
        long n = 0;
        for (String f : out) {
            n += new File(dir, f).length();
        }
        return n;
    }

    /** The worlds in a saves folder, newest first. */
    static List<World> listWorlds(File saves, Host host) {
        List<World> out = new ArrayList<World>();
        File[] dirs = saves.listFiles();
        if (dirs == null) {
            return out;
        }
        for (File d : dirs) {
            if (!d.isDirectory() || d.getName().startsWith(".")) {
                continue;
            }
            World w = readWorld(d, true);
            if (w != null) {
                w.open = host != null && host.isOpen(w.folder);
                out.add(w);
            }
        }
        Collections.sort(out, (a, b) -> Long.compare(b.lastPlayed, a.lastPlayed));
        return out;
    }

    /** What level.dat said, per world folder, while level.dat is unchanged (the size: -1 until needed). */
    private static final Map<String, Object[]> READ = new ConcurrentHashMap<String, Object[]>();

    /** Name, last played and seed from level.dat; null when it isn't a world. */
    static World readWorld(File dir) {
        return readWorld(dir, false);
    }

    /** The same, with the folder's size too when `sized` (a walk of the whole world the first time). */
    static World readWorld(File dir, boolean sized) {
        File dat = new File(dir, "level.dat");
        long stamp = dat.lastModified() ^ dat.length() << 40; // the world was saved again when level.dat changes
        if (stamp == 0L || !dat.isFile()) {
            return null;
        }
        String key = dir.getAbsolutePath();
        Object[] c = READ.get(key);
        if (c == null || (Long) c[0] != stamp) {
            try {
                NBTTagCompound data = CompressedStreamTools.readCompressed(new FileInputStream(dat)).getCompoundTag("Data");
                World w = new World();
                w.folder = dir.getName();
                w.name = data.getString("LevelName");
                if (w.name == null || w.name.isEmpty()) {
                    w.name = w.folder;
                }
                w.lastPlayed = data.getLong("LastPlayed");
                w.seed = data.getLong("RandomSeed");
                w.size = -1L;
                c = new Object[] {stamp, w};
                READ.put(key, c);
            } catch (Exception e) {
                return null;
            }
        }
        World w = (World) c[1];
        if (sized && w.size < 0L) {
            w.size = size(dir);
        }
        return w.copy();
    }

    private static long size(File f) {
        if (f.isFile()) {
            return f.length();
        }
        long n = 0;
        File[] fs = f.listFiles();
        if (fs != null) {
            for (File c : fs) {
                n += size(c);
            }
        }
        return n;
    }

    /** Files of a world to send (relative paths with '/'), without the lock file. */
    static void files(File root, String prefix, List<String> out) {
        File[] fs = root.listFiles();
        if (fs == null) {
            return;
        }
        for (File f : fs) {
            String rel = prefix.isEmpty() ? f.getName() : prefix + "/" + f.getName();
            if (f.isDirectory()) {
                files(f, rel, out);
            } else if (!rel.equals("session.lock")) {
                out.add(rel);
            }
        }
    }

    /**
     * Worlds a peer has a newer copy of: same folder and seed as one here, played later (by more than a few
     * seconds, for clocks that are a little apart), and not open on either side.
     */
    static List<World> newerThere(List<World> mine, List<World> theirs) {
        List<World> out = new ArrayList<World>();
        if (theirs == null) {
            return out;
        }
        for (World t : theirs) {
            for (World m : mine) {
                if (m.folder.equals(t.folder) && m.seed == t.seed && t.lastPlayed > m.lastPlayed + 5000L && !t.open && !m.open) {
                    out.add(t);
                }
            }
        }
        return out;
    }

    static String sizeText(long bytes) {
        if (bytes < 1024L * 1024L) {
            return Math.max(1L, bytes / 1024L) + " KB";
        }
        double mb = bytes / (1024.0 * 1024.0);
        return mb < 100.0 ? String.format("%.1f MB", mb) : String.format("%.0f MB", mb);
    }

    /** "5 minutes ago", "yesterday 18:20", or a date. */
    static String whenText(long time) {
        long ago = System.currentTimeMillis() - time;
        if (ago < 90000L) {
            return "just now";
        }
        if (ago < 3600000L) {
            return ago / 60000L + " minutes ago";
        }
        if (ago < 86400000L * 2) {
            long h = ago / 3600000L;
            return h == 1 ? "an hour ago" : h + " hours ago";
        }
        return new SimpleDateFormat("d MMM yyyy, HH:mm").format(new Date(time));
    }

    // ---- one device

    static final class Node {
        final String id = Long.toHexString(new java.util.Random().nextLong() & Long.MAX_VALUE);
        final String name;
        final Host host;
        final Map<String, Peer> peers = new ConcurrentHashMap<String, Peer>();
        private volatile boolean running;
        /** Worlds sent here are taken (still asked) only while this is on: the Receive World screen. */
        volatile boolean receiving;
        /** Worlds arriving here right now (not to be opened meanwhile). */
        final Set<String> arriving = Collections.synchronizedSet(new HashSet<String>());
        private final Object wake = new Object();

        /** Receive mode on/off, told to the other devices at once. */
        void setReceiving(boolean on) {
            if (this.receiving != on) {
                this.receiving = on;
                synchronized (this.wake) {
                    this.wake.notifyAll();
                }
            }
        }
        private ServerSocket server;
        private MulticastSocket udp;

        Node(String name, Host host) {
            this.name = name;
            this.host = host;
        }

        int port() {
            return this.server == null ? -1 : this.server.getLocalPort();
        }

        void start() throws IOException {
            this.running = true;
            this.server = new ServerSocket(0);
            this.udp = new MulticastSocket(null);
            this.udp.setReuseAddress(true);
            this.udp.bind(new InetSocketAddress(UDP_PORT));
            this.udp.setBroadcast(true);
            this.udp.setTimeToLive(2);
            InetAddress group = InetAddress.getByName(GROUP);
            boolean joined = false;
            for (NetworkInterface ni : interfaces()) {
                try {
                    this.udp.joinGroup(new InetSocketAddress(group, UDP_PORT), ni);
                    joined = true;
                } catch (IOException ignored) {
                }
            }
            if (!joined) {
                this.udp.joinGroup(group);
            }
            this.thread("World Sync server", this::acceptLoop);
            this.thread("World Sync listen", this::listenLoop);
            this.thread("World Sync announce", this::announceLoop);
        }

        void stop() {
            // tell the others at once, so this device drops off their lists now rather than in 8 seconds
            if (this.running && this.udp != null && this.cachedNis != null) {
                byte[] b = (MAGIC + "\n" + PROTOCOL + "\n" + this.id + "\n0\nBYE").getBytes(StandardCharsets.UTF_8);
                try {
                    InetAddress group = InetAddress.getByName(GROUP);
                    for (NetworkInterface ni : this.cachedNis) {
                        try {
                            this.udp.setNetworkInterface(ni);
                            this.udp.send(new DatagramPacket(b, b.length, group, UDP_PORT));
                        } catch (IOException ignored) {
                        }
                    }
                } catch (IOException ignored) {
                }
            }
            this.running = false;
            try {
                if (this.server != null) {
                    this.server.close();
                }
            } catch (IOException ignored) {
            }
            if (this.udp != null) {
                this.udp.close();
            }
        }

        private void thread(String n, Runnable r) {
            daemon(n, r);
        }

        /** Network interfaces to announce on and listen to: up, with an IPv4 address, loopback included (same-PC tests). */
        private static List<NetworkInterface> interfaces() {
            List<NetworkInterface> out = new ArrayList<NetworkInterface>();
            try {
                Enumeration<NetworkInterface> e = NetworkInterface.getNetworkInterfaces();
                while (e != null && e.hasMoreElements()) {
                    NetworkInterface ni = e.nextElement();
                    try {
                        if (!ni.isUp()) {
                            continue;
                        }
                        for (InterfaceAddress a : ni.getInterfaceAddresses()) {
                            if (a.getAddress() instanceof java.net.Inet4Address) {
                                out.add(ni);
                                break;
                            }
                        }
                    } catch (SocketException ignored) {
                    }
                }
            } catch (SocketException ignored) {
            }
            return out;
        }

        /** Only the home network: private, link-local and this computer's own addresses. */
        static boolean local(InetAddress a) {
            return a.isSiteLocalAddress() || a.isLinkLocalAddress() || a.isLoopbackAddress();
        }

        // -- discovery

        private void announceLoop() {
            int round = 0;
            while (this.running) {
                try {
                    String msg = MAGIC + "\n" + PROTOCOL + "\n" + this.id + "\n" + this.server.getLocalPort() + "\n" + (this.receiving ? "R" : "-") + "\n" + this.name;
                    byte[] b = msg.getBytes(StandardCharsets.UTF_8);
                    InetAddress group = InetAddress.getByName(GROUP);
                    // the interface list can change (Wi-Fi coming back): look again every 15 rounds
                    List<NetworkInterface> nis = round++ % 15 == 0 || cachedNis == null ? (cachedNis = interfaces()) : cachedNis;
                    for (NetworkInterface ni : nis) {
                        try {
                            this.udp.setNetworkInterface(ni);
                            this.udp.send(new DatagramPacket(b, b.length, group, UDP_PORT));
                        } catch (IOException ignored) {
                        }
                        for (InterfaceAddress a : ni.getInterfaceAddresses()) {
                            if (a.getBroadcast() != null) {
                                try {
                                    this.udp.send(new DatagramPacket(b, b.length, a.getBroadcast(), UDP_PORT));
                                } catch (IOException ignored) {
                                }
                            }
                        }
                    }
                    long now = System.currentTimeMillis();
                    this.peers.values().removeIf(p -> now - p.seen > PEER_TIMEOUT);
                    synchronized (this.wake) {
                        this.wake.wait(2000L);
                    }
                } catch (InterruptedException e) {
                    return;
                } catch (Exception e) {
                    if (!this.running) {
                        return;
                    }
                }
            }
        }

        private List<NetworkInterface> cachedNis;

        private void listenLoop() {
            byte[] buf = new byte[1024];
            while (this.running) {
                try {
                    DatagramPacket p = new DatagramPacket(buf, buf.length);
                    this.udp.receive(p);
                    if (!local(p.getAddress())) {
                        continue;
                    }
                    String[] l = new String(p.getData(), 0, p.getLength(), StandardCharsets.UTF_8).split("\n", 6);
                    if (l.length < 5 || !l[0].equals(MAGIC) || !l[1].equals(String.valueOf(PROTOCOL)) || l[2].equals(this.id)) {
                        continue;
                    }
                    if (l[3].equals("0") && l[4].equals("BYE")) {
                        this.peers.remove(l[2]);
                        continue;
                    }
                    if (l.length < 6) {
                        continue;
                    }
                    boolean recv = l[4].equals("R");
                    l[4] = l[5]; // the name
                    Peer peer = this.peers.get(l[2]);
                    boolean fresh = peer == null;
                    if (fresh) {
                        // the same device restarted (a new id): forget the old entry
                        for (Peer old : this.peers.values()) {
                            if (old.addr != null && old.addr.equals(p.getAddress()) && old.name.equals(l[4])) {
                                this.peers.remove(old.id);
                            }
                        }
                    }
                    if (fresh) {
                        peer = new Peer(l[2]);
                    }
                    peer.name = l[4].length() > 40 ? l[4].substring(0, 40) : l[4];
                    peer.port = Integer.parseInt(l[3]);
                    peer.receiving = recv;
                    // the same device seen on several interfaces: prefer a home network address (192.168...) over a
                    // link-local (169.254...) or loopback one; the others stay as fallbacks
                    if (peer.addrs.size() < 16) {
                        peer.addrs.add(p.getAddress());
                    }
                    if (peer.addr == null || rank(p.getAddress()) < rank(peer.addr)) {
                        peer.addr = p.getAddress();
                    }
                    peer.seen = System.currentTimeMillis();
                    if (fresh) {
                        this.peers.put(peer.id, peer);
                    }
                } catch (Exception e) {
                    if (!this.running) {
                        return;
                    }
                }
            }
        }

        /** Devices seen in the last few seconds, by name. */
        List<Peer> peers() {
            List<Peer> out = new ArrayList<Peer>(this.peers.values());
            Collections.sort(out, (a, b) -> a.name.compareToIgnoreCase(b.name));
            return out;
        }

        // -- asking others

        /** How good an address is to connect to: lower is better. */
        static int rank(InetAddress a) {
            return a.isSiteLocalAddress() ? 0 : a.isLoopbackAddress() ? 1 : 2;
        }

        /** Connects to the device's best address, then its other addresses; the one that works is kept. */
        private Socket connect(Peer p) throws IOException {
            List<InetAddress> tries = new ArrayList<InetAddress>();
            InetAddress best = p.addr;
            if (best != null) {
                tries.add(best);
            }
            List<InetAddress> rest = new ArrayList<InetAddress>(p.addrs);
            rest.remove(best);
            Collections.sort(rest, (a, b) -> rank(a) - rank(b));
            tries.addAll(rest);
            IOException first = null;
            for (InetAddress a : tries) {
                Socket s = new Socket();
                try {
                    s.connect(new InetSocketAddress(a, p.port), a == best ? 4000 : 2500);
                    s.setSoTimeout(30000);
                    p.addr = a;
                    return s;
                } catch (IOException e) {
                    try {
                        s.close();
                    } catch (IOException ignored) {
                    }
                    System.out.println("[mcplus] World Sync: " + p.name + " not reached at " + a.getHostAddress() + ":" + p.port + " (" + e + ")");
                    if (first == null) {
                        first = e;
                    }
                }
            }
            throw first != null ? first : new java.net.ConnectException("no address");
        }

        private static DataOutputStream out(Socket s) throws IOException {
            return new DataOutputStream(new BufferedOutputStream(s.getOutputStream(), 65536));
        }

        private static DataInputStream in(Socket s) throws IOException {
            return new DataInputStream(new BufferedInputStream(s.getInputStream(), 65536));
        }

        private void hello(DataOutputStream o, String cmd) throws IOException {
            o.writeUTF(MAGIC);
            o.writeInt(PROTOCOL);
            o.writeUTF(cmd);
            o.writeUTF(this.id);
            o.writeUTF(this.name);
        }

        /** Asks a device for its worlds (blocking, a second or so). Also stored on the peer. */
        List<World> list(Peer p) throws IOException {
            Socket s = this.connect(p);
            try {
                DataOutputStream o = out(s);
                this.hello(o, "LIST");
                o.flush();
                DataInputStream i = in(s);
                int n = i.readInt();
                if (n < 0 || n > 10000) {
                    throw new IOException("bad list");
                }
                List<World> ws = new ArrayList<World>();
                for (int k = 0; k < n; k++) {
                    ws.add(readMeta(i));
                }
                p.worlds = ws;
                p.listed = System.currentTimeMillis();
                return ws;
            } finally {
                s.close();
            }
        }

        /** Sends a world from here to a device (blocking; run it on its own thread). */
        void push(Peer p, String folder, Transfer t) {
            File dir = new File(this.host.saves(), folder);
            World w = readWorld(dir);
            if (w == null) {
                t.finish(false, "That world could not be read.");
                return;
            }
            if (this.host.isOpen(folder)) {
                t.finish(false, "Close the world before sending it.");
                return;
            }
            try {
                Socket s = this.connect(p);
                t.socket = s;
                try {
                    DataOutputStream o = out(s);
                    DataInputStream i = in(s);
                    this.hello(o, "PUSH");
                    List<String> fs = new ArrayList<String>();
                    w.size = filesAndSize(dir, fs);
                    writeMeta(o, w);
                    o.flush();
                    t.message = "Waiting for " + p.name + " to accept...";
                    s.setSoTimeout(130000); // the other player has two minutes to answer
                    if (!i.readBoolean()) {
                        t.finish(false, i.readUTF());
                        return;
                    }
                    s.setSoTimeout(30000);
                    t.message = "";
                    t.total = w.size;
                    sendFiles(dir, fs, o, t);
                    o.flush();
                    s.setSoTimeout(120000); // the receiver moves folders and checks before answering
                    boolean ok = i.readBoolean();
                    t.finish(ok, i.readUTF());
                } finally {
                    s.close();
                }
            } catch (IOException e) {
                t.finish(false, t.cancel ? "Cancelled." : failText(p, e));
            }
        }

        /** Why a connection to a device failed, in plain words. */
        static String failText(Peer p, IOException e) {
            if (e instanceof java.net.ConnectException || e instanceof java.net.SocketTimeoutException && e.getMessage() != null && e.getMessage().contains("connect")) {
                return "Couldn't reach " + p.name + ": check the Wi-Fi and its firewall.";
            }
            return "The connection was lost (" + e.getMessage() + ").";
        }

        /** Fetches a world from a device (blocking; run it on its own thread). */
        void pull(Peer p, String folder, Transfer t) {
            if (this.host.isOpen(folder)) {
                t.finish(false, "Close the world here first.");
                return;
            }
            try {
                this.arriving.add(folder);
                Socket s;
                try {
                    s = this.connect(p);
                } catch (IOException e) {
                    this.arriving.remove(folder);
                    throw e;
                }
                t.socket = s;
                try {
                    DataOutputStream o = out(s);
                    DataInputStream i = in(s);
                    this.hello(o, "PULL");
                    o.writeUTF(folder);
                    o.flush();
                    if (!i.readBoolean()) {
                        t.finish(false, i.readUTF());
                        return;
                    }
                    World w = readMeta(i);
                    if (!w.folder.equals(folder)) {
                        t.finish(false, "The other device sent a different world.");
                        return;
                    }
                    String msg = this.receive(w, p.name, i, t);
                    t.finish(msg == null, msg == null ? this.arrived(w, t) : msg);
                } finally {
                    s.close();
                    this.arriving.remove(folder);
                }
            } catch (IOException e) {
                t.finish(false, t.cancel ? "Cancelled." : failText(p, e));
            }
        }

        private String arrived(World w, Transfer t) {
            if (t.folder != null && !t.folder.equals(w.folder)) {
                return "Saved as a new world (\"" + t.folder + "\"): a different world here has that folder name.";
            }
            return t.backup != null ? "Your old copy is in the backups folder." : "It's in your world list now.";
        }

        // -- answering others

        private void acceptLoop() {
            while (this.running) {
                try {
                    final Socket s = this.server.accept();
                    if (!local(s.getInetAddress())) {
                        s.close();
                        continue;
                    }
                    daemon("World Sync connection", () -> this.serve(s));
                } catch (IOException e) {
                    if (!this.running) {
                        return;
                    }
                }
            }
        }

        private void serve(Socket s) {
            try {
                s.setSoTimeout(30000);
                DataInputStream i = in(s);
                DataOutputStream o = out(s);
                if (!i.readUTF().equals(MAGIC) || i.readInt() != PROTOCOL) {
                    return;
                }
                String cmd = i.readUTF();
                i.readUTF(); // their id
                String from = i.readUTF();
                if (from.length() > 40) {
                    from = from.substring(0, 40);
                }
                if (cmd.equals("LIST")) {
                    List<World> ws = listWorlds(this.host.saves(), this.host);
                    o.writeInt(ws.size());
                    for (World w : ws) {
                        writeMeta(o, w);
                    }
                    o.flush();
                } else if (cmd.equals("PUSH")) {
                    this.servePush(s, i, o, from);
                } else if (cmd.equals("PULL")) {
                    this.servePull(s, i, o, from);
                }
            } catch (Exception e) {
                // dropped connection or nonsense: nothing to do
            } finally {
                try {
                    s.close();
                } catch (IOException ignored) {
                }
            }
        }

        private void servePush(Socket s, DataInputStream i, DataOutputStream o, String from) throws IOException {
            World w = readMeta(i);
            if (!safeName(w.folder)) {
                no(o, "That world's folder name isn't allowed here.");
                return;
            }
            if (this.host.isOpen(w.folder)) {
                no(o, "That world is open on " + this.name + ". Leave it there first.");
                return;
            }
            if (!this.receiving) {
                no(o, this.name + " isn't ready to receive. On " + this.name + ", open Singleplayer > Receive World.");
                return;
            }
            World here = readWorld(new File(this.host.saves(), w.folder));
            Offer offer = new Offer(from, w, here != null && here.seed == w.seed, here != null && here.seed != w.seed);
            this.host.offered(offer);
            boolean yes;
            try {
                yes = offer.await();
            } catch (InterruptedException e) {
                yes = false;
            }
            if (!yes) {
                no(o, this.name + " said no.");
                return;
            }
            if (this.host.isOpen(w.folder)) {
                no(o, "That world was opened on " + this.name + " meanwhile.");
                return;
            }
            this.arriving.add(w.folder);
            String msg;
            Transfer t = new Transfer(w.name, from, true);
            try {
                o.writeBoolean(true);
                o.flush();
                t.socket = s;
                this.host.started(t);
                msg = this.receive(w, from, i, t);
                t.finish(msg == null, msg == null ? this.arrived(w, t) : msg);
            } finally {
                this.arriving.remove(w.folder);
            }
            o.writeBoolean(msg == null);
            o.writeUTF(msg == null ? (t.folder.equals(w.folder) ? "The world is now on " + this.name + "." : "The world is now on " + this.name + " as \"" + t.folder + "\" (a different world there had that folder name).") : msg);
            o.flush();
        }

        private void servePull(Socket s, DataInputStream i, DataOutputStream o, String from) throws IOException {
            String folder = i.readUTF();
            File dir = new File(this.host.saves(), folder);
            World w = safeName(folder) ? readWorld(dir) : null;
            if (w == null) {
                no(o, "That world isn't on " + this.name + " any more.");
                return;
            }
            if (this.host.isOpen(folder)) {
                no(o, "That world is being played on " + this.name + " right now.");
                return;
            }
            List<String> fs = new ArrayList<String>();
            w.size = filesAndSize(dir, fs);
            o.writeBoolean(true);
            writeMeta(o, w);
            Transfer t = new Transfer(w.name, from, false);
            t.socket = s;
            t.total = w.size;
            this.host.started(t);
            try {
                sendFiles(dir, fs, o, t);
                o.flush();
                t.finish(true, "Sent to " + from + ".");
            } catch (IOException e) {
                t.finish(false, "The connection was lost.");
                throw e;
            }
        }

        private static void no(DataOutputStream o, String why) throws IOException {
            o.writeBoolean(false);
            o.writeUTF(why);
            o.flush();
        }

        // -- files

        private static void sendFiles(File dir, List<String> fs, DataOutputStream o, Transfer t) throws IOException {
            byte[] buf = new byte[65536];
            CRC32 crc = new CRC32();
            for (String f : fs) {
                if (t.cancel) {
                    throw new IOException("cancelled");
                }
                File file = new File(dir, f);
                long len = file.length();
                o.writeBoolean(true);
                o.writeUTF(f);
                o.writeLong(len);
                crc.reset();
                long left = len;
                InputStream in = new FileInputStream(file);
                try {
                    while (left > 0) {
                        int n = in.read(buf, 0, (int) Math.min(buf.length, left));
                        if (n < 0) {
                            // the file got shorter while being sent: fill with zeros so the stream stays in step
                            n = (int) Math.min(buf.length, left);
                            java.util.Arrays.fill(buf, 0, n, (byte) 0);
                        }
                        o.write(buf, 0, n);
                        crc.update(buf, 0, n);
                        left -= n;
                        t.done += n;
                    }
                } finally {
                    in.close();
                }
                o.writeLong(crc.getValue());
            }
            o.writeBoolean(false);
        }

        /**
         * Reads a world's files into a hidden folder in saves, then puts it in place (the old copy of the same
         * world moved to backups first). Returns null when it worked, else why not.
         */
        private String receive(World w, String from, DataInputStream i, Transfer t) throws IOException {
            if (!safeName(w.folder)) {
                return "That world's folder name isn't allowed.";
            }
            File saves = this.host.saves();
            saves.mkdirs();
            File tmp = new File(saves, ".mcse-incoming-" + Long.toHexString(System.nanoTime()));
            if (!tmp.mkdirs()) {
                return "Couldn't make a folder in saves.";
            }
            String root = tmp.getCanonicalPath() + File.separator;
            t.total = w.size;
            byte[] buf = new byte[65536];
            CRC32 crc = new CRC32();
            boolean done = false;
            try {
                int count = 0;
                while (i.readBoolean()) {
                    if (++count > MAX_FILES) {
                        return "Too many files.";
                    }
                    String rel = i.readUTF();
                    long len = i.readLong();
                    File f = new File(tmp, rel.replace('/', File.separatorChar));
                    if (!safePath(rel) || !f.getCanonicalPath().startsWith(root) || len < 0) {
                        return "The other device sent a file name that isn't allowed (" + rel + ").";
                    }
                    f.getParentFile().mkdirs();
                    crc.reset();
                    OutputStream out = new BufferedOutputStream(new FileOutputStream(f), 65536);
                    try {
                        long left = len;
                        while (left > 0) {
                            if (t.cancel) {
                                return "Cancelled.";
                            }
                            int n = i.read(buf, 0, (int) Math.min(buf.length, left));
                            if (n < 0) {
                                return "The connection was lost.";
                            }
                            out.write(buf, 0, n);
                            crc.update(buf, 0, n);
                            left -= n;
                            t.done += n;
                        }
                    } finally {
                        out.close();
                    }
                    if (i.readLong() != crc.getValue()) {
                        return "A file arrived damaged (" + rel + "). Try again.";
                    }
                }
                if (readWorld(tmp) == null) {
                    return "What arrived isn't a world.";
                }
                String msg = this.install(tmp, w, t);
                done = msg == null;
                return msg;
            } finally {
                READ.remove(tmp.getAbsolutePath());
                if (!done) {
                    deleteTree(tmp);
                }
            }
        }

        /** Puts an arrived world in place. Null when done. */
        private synchronized String install(File tmp, World w, Transfer t) {
            File saves = this.host.saves();
            if (this.host.isOpen(w.folder)) {
                return "That world was opened here meanwhile.";
            }
            String folder = w.folder;
            File target = new File(saves, folder);
            World here = readWorld(target);
            this.host.beforeMove();
            if (target.exists() && (here == null || here.seed != w.seed)) {
                // a different world (or something that isn't one) has this folder name: keep both
                int n = 2;
                while (new File(saves, w.folder + "-" + n).exists()) {
                    n++;
                }
                folder = w.folder + "-" + n;
                target = new File(saves, folder);
            } else if (target.exists()) {
                File backups = this.host.backups();
                backups.mkdirs();
                File b = new File(backups, w.folder + " " + new SimpleDateFormat("yyyy-MM-dd HH.mm.ss").format(new Date()));
                int n = 2;
                while (b.exists()) {
                    b = new File(backups, b.getName() + " " + n++);
                }
                if (!moveDir(target, b)) {
                    return "Couldn't move your copy to the backups folder (is something using it?). Nothing was changed.";
                }
                t.backup = b.getName();
            }
            if (!moveDir(tmp, target)) {
                return "Couldn't put the world in the saves folder.";
            }
            new File(target, "session.lock").delete();
            t.folder = folder;
            READ.remove(target.getAbsolutePath());
            this.host.changed();
            return null;
        }

        private static boolean moveDir(File from, File to) {
            if (from.renameTo(to)) {
                return true;
            }
            // another drive: copy, then remove the original
            try {
                java.nio.file.Path src = from.toPath(), dst = to.toPath();
                java.nio.file.Files.walkFileTree(src, new java.nio.file.SimpleFileVisitor<java.nio.file.Path>() {
                    @Override
                    public java.nio.file.FileVisitResult preVisitDirectory(java.nio.file.Path d, java.nio.file.attribute.BasicFileAttributes a) throws IOException {
                        java.nio.file.Files.createDirectories(dst.resolve(src.relativize(d)));
                        return java.nio.file.FileVisitResult.CONTINUE;
                    }

                    @Override
                    public java.nio.file.FileVisitResult visitFile(java.nio.file.Path f, java.nio.file.attribute.BasicFileAttributes a) throws IOException {
                        java.nio.file.Files.copy(f, dst.resolve(src.relativize(f)));
                        return java.nio.file.FileVisitResult.CONTINUE;
                    }
                });
                deleteTree(from);
                return true;
            } catch (IOException e) {
                deleteTree(to);
                return false;
            }
        }

        static void deleteTree(File f) {
            File[] fs = f.listFiles();
            if (fs != null) {
                for (File c : fs) {
                    deleteTree(c);
                }
            }
            f.delete();
        }
    }

    /** A world folder name: one plain name, nothing that climbs out of saves. */
    static boolean safeName(String s) {
        return s != null && !s.isEmpty() && s.length() <= 120 && safePath(s) && s.indexOf('/') < 0 && !s.startsWith(".");
    }

    /** A relative path inside a world: no climbing up, no drive letters or absolute paths. */
    static boolean safePath(String s) {
        if (s == null || s.isEmpty() || s.length() > 400 || s.startsWith("/") || s.indexOf('\\') >= 0 || s.indexOf(':') >= 0 || s.indexOf('\0') >= 0) {
            return false;
        }
        for (String part : s.split("/", -1)) {
            if (part.isEmpty() || part.equals(".") || part.equals("..") || part.trim().isEmpty() || part.endsWith(".") || part.endsWith(" ")) {
                return false;
            }
        }
        return true;
    }

    static void writeMeta(DataOutputStream o, World w) throws IOException {
        o.writeUTF(w.folder);
        o.writeUTF(w.name);
        o.writeLong(w.lastPlayed);
        o.writeLong(w.seed);
        o.writeLong(w.size);
        o.writeBoolean(w.open);
    }

    static World readMeta(DataInputStream i) throws IOException {
        World w = new World();
        w.folder = i.readUTF();
        w.name = i.readUTF();
        w.lastPlayed = i.readLong();
        w.seed = i.readLong();
        w.size = i.readLong();
        w.open = i.readBoolean();
        return w;
    }
}
