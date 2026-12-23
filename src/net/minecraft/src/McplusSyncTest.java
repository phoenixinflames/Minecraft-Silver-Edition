package net.minecraft.src;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.function.Consumer;

/**
 * mcplus: World Sync self-test (`.sync=1`): pretend devices with their own folders under run/synctest talk to
 * each other through the real network code: finding each other, listing, sending, getting, backups, a
 * different world with the same folder name, saying no, a world that is open, cancelling, and a device that
 * sends file names climbing out of the folder.
 */
final class McplusSyncTest {
    private McplusSyncTest() {}

    /** A device's folders and answers, for the test. */
    static final class FakeHost implements McplusWorldSync.Host {
        final File root;
        volatile boolean accept = true;
        final Set<String> open = new HashSet<String>();
        volatile int offers;

        FakeHost(File root) {
            this.root = root;
            this.saves().mkdirs();
        }

        @Override
        public File saves() {
            return new File(this.root, "saves");
        }

        @Override
        public File backups() {
            return new File(this.root, "backups");
        }

        @Override
        public boolean isOpen(String folder) {
            return this.open.contains(folder);
        }

        @Override
        public void offered(McplusWorldSync.Offer offer) {
            this.offers++;
            offer.answer(this.accept);
        }

        @Override
        public void started(McplusWorldSync.Transfer t) {
        }

        @Override
        public void changed() {
        }

        @Override
        public void beforeMove() {
        }
    }

    /** Writes a small world: level.dat plus region-like files of random bytes (sizes in KB). */
    static void makeWorld(File dir, String name, long seed, long lastPlayed, long fill, int... kb) throws IOException {
        dir.mkdirs();
        NBTTagCompound data = new NBTTagCompound();
        data.setString("LevelName", name);
        data.setLong("LastPlayed", lastPlayed);
        data.setLong("RandomSeed", seed);
        NBTTagCompound root = new NBTTagCompound();
        root.setCompoundTag("Data", data);
        FileOutputStream o = new FileOutputStream(new File(dir, "level.dat"));
        CompressedStreamTools.writeCompressed(root, o);
        o.close();
        String[] paths = {"region/r.0.0.mca", "region/r.-1.0.mca", "DIM-1/region/r.0.0.mca", "data/villages.dat", "players/Player.dat"};
        Random r = new Random(fill);
        for (int i = 0; i < kb.length && i < paths.length; i++) {
            File f = new File(dir, paths[i]);
            f.getParentFile().mkdirs();
            byte[] b = new byte[kb[i] * 1024];
            r.nextBytes(b);
            FileOutputStream fo = new FileOutputStream(f);
            fo.write(b);
            fo.close();
        }
        new FileOutputStream(new File(dir, "session.lock")).close();
    }

    /** Same files with the same bytes (the lock file aside)? Null when so, else the first difference. */
    static String compare(File a, File b) throws IOException {
        List<String> fa = new ArrayList<String>(), fb = new ArrayList<String>();
        McplusWorldSync.files(a, "", fa);
        McplusWorldSync.files(b, "", fb);
        java.util.Collections.sort(fa);
        java.util.Collections.sort(fb);
        if (!fa.equals(fb)) {
            return "files differ: " + fa + " vs " + fb;
        }
        for (String f : fa) {
            if (!Arrays.equals(read(new File(a, f)), read(new File(b, f)))) {
                return "contents differ: " + f;
            }
        }
        return null;
    }

    private static byte[] read(File f) throws IOException {
        return java.nio.file.Files.readAllBytes(f.toPath());
    }

    static McplusWorldSync.Peer waitPeer(McplusWorldSync.Node n, String id, long ms) throws InterruptedException {
        long end = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < end) {
            McplusWorldSync.Peer p = n.peers.get(id);
            if (p != null) {
                return p;
            }
            Thread.sleep(50L);
        }
        return null;
    }

    private static boolean leftovers(File saves) {
        File[] fs = saves.listFiles();
        if (fs != null) {
            for (File f : fs) {
                if (f.getName().startsWith(".mcse-incoming-")) {
                    return true;
                }
            }
        }
        return false;
    }

    private static McplusWorldSync.Transfer push(McplusWorldSync.Node from, McplusWorldSync.Peer to, String folder) {
        McplusWorldSync.Transfer t = new McplusWorldSync.Transfer(folder, to.name, false);
        from.push(to, folder, t);
        return t;
    }

    private static McplusWorldSync.Transfer pull(McplusWorldSync.Node into, McplusWorldSync.Peer from, String folder) {
        McplusWorldSync.Transfer t = new McplusWorldSync.Transfer(folder, from.name, true);
        into.pull(from, folder, t);
        return t;
    }

    /** The whole engine test. Every line goes to `out`; returns the number of failures. */
    static int run(File base, Consumer<String> out) {
        int[] fails = {0};
        Consumer<String> check = s -> {
            out.accept("  " + s);
            if (s.contains("FAIL")) {
                fails[0]++;
            }
        };
        McplusWorldSync.Node a = null, b = null;
        try {
            McplusWorldSync.Node.deleteTree(base);
            FakeHost ha = new FakeHost(new File(base, "pc")), hb = new FakeHost(new File(base, "deck"));
            a = new McplusWorldSync.Node("Test PC", ha);
            b = new McplusWorldSync.Node("Test Deck", hb);
            a.start();
            b.start();
            long t0 = System.currentTimeMillis();
            long now = t0 - 3600000L;
            makeWorld(new File(hb.saves(), "Alpha"), "Alpha World", 1L, now, 1, 3000, 500, 1000, 20, 5);
            makeWorld(new File(hb.saves(), "Beta"), "Beta World", 2L, now - 1000, 2, 800, 10);

            // Import World: a folder, a zip with the world inside a folder, and things that must be refused
            File imp = new File(base, "import"), saves = new File(base, "import-saves");
            makeWorld(new File(imp, "outer/Dropped"), "Dropped", 21L, now, 12, 300, 20);
            McplusWorldImport.Result r1 = new McplusWorldImport().add(new File(imp, "outer"), saves);
            McplusWorldImport.Result r2 = new McplusWorldImport().add(new File(imp, "outer/Dropped"), saves);
            check.accept("import a folder, twice: " + ("Dropped".equals(r1.folder) && "Dropped-2".equals(r2.folder)
                && compare(new File(imp, "outer/Dropped"), new File(saves, "Dropped-2")) == null ? "PASS" : "FAIL " + r1.error + " / " + r2.error));
            File zip = new File(imp, "My Map.zip"), bad = new File(imp, "bad.zip");
            for (File z : new File[] {zip, bad}) {
                java.util.zip.ZipOutputStream zo = new java.util.zip.ZipOutputStream(new FileOutputStream(z));
                List<String> fs = new ArrayList<String>();
                McplusWorldSync.files(new File(imp, "outer/Dropped"), "", fs);
                for (String f : fs) {
                    zo.putNextEntry(new java.util.zip.ZipEntry("The Map/" + f));
                    zo.write(read(new File(imp, "outer/Dropped/" + f)));
                }
                if (z == bad) {
                    zo.putNextEntry(new java.util.zip.ZipEntry("The Map/../../../evil.txt"));
                    zo.write(1);
                }
                zo.close();
            }
            McplusWorldImport.Result r3 = new McplusWorldImport().add(zip, saves);
            check.accept("import a zip: " + ("The Map".equals(r3.folder) && compare(new File(imp, "outer/Dropped"), new File(saves, "The Map")) == null ? "PASS" : "FAIL " + r3.error));
            McplusWorldImport.Result r4 = new McplusWorldImport().add(bad, saves), r5 = new McplusWorldImport().add(new File(saves, "Dropped"), saves);
            check.accept("bad zip and own world refused: " + (r4.folder == null && r5.folder == null && !new File(base, "evil.txt").exists() && saves.listFiles().length == 3
                ? "PASS (\"" + r4.error + "\" / \"" + r5.error + "\")" : "FAIL"));

            // finding each other
            McplusWorldSync.Peer pb = waitPeer(a, b.id, 9000L), pa = waitPeer(b, a.id, 9000L);
            check.accept("devices find each other: " + (pb != null && pa != null ? "PASS (" + (System.currentTimeMillis() - t0) + " ms, " + pb.addr.getHostAddress() + ")" : "FAIL"));
            if (pb == null || pa == null) {
                return fails[0];
            }
            check.accept("device name sent: " + (pb.name.equals("Test Deck") ? "PASS" : "FAIL " + pb.name));

            // listing
            List<McplusWorldSync.World> ws = a.list(pb);
            boolean listOk = ws.size() == 2 && ws.get(0).folder.equals("Alpha") && ws.get(0).name.equals("Alpha World") && ws.get(0).seed == 1L && ws.get(0).lastPlayed == now;
            check.accept("list of worlds: " + (listOk ? "PASS " + ws : "FAIL " + ws));
            // one-way network: this side can't reach the other, so it asks it to connect back
            a.testNoDirect = true;
            long c0 = System.currentTimeMillis();
            List<McplusWorldSync.World> back = a.list(pb), again = a.list(pb);
            check.accept("other device connects back when it can't be reached: " + (back.size() == 2 && again.size() == 2 && pb.callsBack
                ? "PASS (" + (System.currentTimeMillis() - c0) + " ms for two lists)" : "FAIL " + back + " " + again));
            a.testNoDirect = false;
            pb.callsBack = false;

            // sending only works while the receiver's Receive World screen is open
            McplusWorldSync.Transfer tr = push(b, pa, "Alpha");
            check.accept("refused while not receiving: " + (!tr.ok && tr.message.contains("isn't ready") && ha.offers == 0 ? "PASS (\"" + tr.message + "\")" : "FAIL " + tr.message));
            long r0 = System.currentTimeMillis();
            a.setReceiving(true);
            while (!pa.receiving && System.currentTimeMillis() - r0 < 3000L) {
                Thread.sleep(10L);
            }
            check.accept("receive mode seen by the other device: " + (pa.receiving ? "PASS (" + (System.currentTimeMillis() - r0) + " ms)" : "FAIL"));

            // sending a new world (the receiver says yes)
            long s0 = System.nanoTime();
            McplusWorldSync.Transfer t = push(b, pa, "Alpha");
            double secs = (System.nanoTime() - s0) / 1e9;
            String diff = compare(new File(hb.saves(), "Alpha"), new File(ha.saves(), "Alpha"));
            check.accept("send a world: " + (t.ok && diff == null && ha.offers == 1 && !new File(ha.saves(), "Alpha/session.lock").exists()
                ? String.format("PASS (%s in %.2f s; \"%s\")", McplusWorldSync.sizeText(t.done), secs, t.message) : "FAIL " + t.message + " " + diff));

            check.accept("sent world marked at the sender only: " + (pa.name.equals(McplusWorldSync.sentTo(new File(hb.saves(), "Alpha")))
                && McplusWorldSync.sentTo(new File(ha.saves(), "Alpha")) == null ? "PASS" : "FAIL"));

            // a newer copy there: found by the check, then sent; the old copy goes to backups
            makeWorld(new File(hb.saves(), "Alpha"), "Alpha World", 1L, now + 600000L, 7, 3000, 600, 1000, 20, 5);
            check.accept("mark gone once saved again: " + (McplusWorldSync.sentTo(new File(hb.saves(), "Alpha")) == null ? "PASS" : "FAIL"));
            List<McplusWorldSync.World> newer = McplusWorldSync.newerThere(McplusWorldSync.listWorlds(ha.saves(), ha), a.list(pb));
            check.accept("newer copy found: " + (newer.size() == 1 && newer.get(0).folder.equals("Alpha") ? "PASS" : "FAIL " + newer));
            byte[] oldRegion = read(new File(ha.saves(), "Alpha/region/r.0.0.mca"));
            McplusWorldSync.Transfer t2 = pull(a, pb, "Alpha");
            File[] backs = ha.backups().listFiles();
            boolean backed = backs != null && backs.length == 1 && backs[0].getName().startsWith("Alpha ")
                && Arrays.equals(oldRegion, read(new File(backs[0], "region/r.0.0.mca")));
            diff = compare(new File(hb.saves(), "Alpha"), new File(ha.saves(), "Alpha"));
            check.accept("get a newer copy, old one backed up: " + (t2.ok && diff == null && backed ? "PASS (backup " + backs[0].getName() + ")" : "FAIL " + t2.message + " " + diff + " backed " + backed));
            check.accept("fetched world marked at the other end, not here: " + (McplusWorldSync.sentTo(new File(hb.saves(), "Alpha")) != null
                && McplusWorldSync.sentTo(new File(ha.saves(), "Alpha")) == null ? "PASS" : "FAIL"));
            newer = McplusWorldSync.newerThere(McplusWorldSync.listWorlds(ha.saves(), ha), a.list(pb));
            check.accept("no longer newer after getting it: " + (newer.isEmpty() ? "PASS" : "FAIL " + newer));

            // getting a world that isn't here yet
            McplusWorldSync.Transfer t3 = pull(a, pb, "Beta");
            diff = compare(new File(hb.saves(), "Beta"), new File(ha.saves(), "Beta"));
            check.accept("get a world: " + (t3.ok && diff == null ? "PASS" : "FAIL " + t3.message + " " + diff));

            // a different world with the same folder name: kept, the new one goes next to it
            makeWorld(new File(ha.saves(), "Gamma"), "Mine", 5L, now, 3, 50);
            makeWorld(new File(hb.saves(), "Gamma"), "Theirs", 6L, now, 4, 60);
            McplusWorldSync.Transfer t4 = push(b, pa, "Gamma");
            McplusWorldSync.World mine = McplusWorldSync.readWorld(new File(ha.saves(), "Gamma"));
            McplusWorldSync.World added = McplusWorldSync.readWorld(new File(ha.saves(), "Gamma-2"));
            check.accept("same folder, other world kept: " + (t4.ok && mine != null && mine.seed == 5L && added != null && added.seed == 6L ? "PASS" : "FAIL " + t4.message));

            // the receiver says no
            makeWorld(new File(hb.saves(), "Delta"), "Delta", 8L, now, 5, 100);
            ha.accept = false;
            McplusWorldSync.Transfer t5 = push(b, pa, "Delta");
            ha.accept = true;
            check.accept("receiver says no: " + (!t5.ok && t5.message.contains("said no") && !new File(ha.saves(), "Delta").exists() && !leftovers(ha.saves())
                ? "PASS (\"" + t5.message + "\")" : "FAIL " + t5.message));

            // a world being played can't be fetched, nor replaced
            hb.open.add("Beta");
            McplusWorldSync.Transfer t6 = pull(a, pb, "Beta");
            hb.open.clear();
            ha.open.add("Alpha");
            McplusWorldSync.Transfer t7 = push(b, pa, "Alpha");
            ha.open.clear();
            check.accept("open worlds left alone: " + (!t6.ok && !t7.ok ? "PASS (\"" + t6.message + "\" / \"" + t7.message + "\")" : "FAIL " + t6.message + " / " + t7.message));

            // cancelling half way leaves nothing behind
            makeWorld(new File(hb.saves(), "Big"), "Big", 9L, now, 6, 40000, 40000);
            McplusWorldSync.Transfer t8 = new McplusWorldSync.Transfer("Big", "Test PC", false);
            final McplusWorldSync.Node bb = b;
            Thread th = new Thread(() -> bb.push(pa, "Big", t8));
            th.start();
            long w0 = System.currentTimeMillis();
            while (t8.done < 4000000L && !t8.finished && System.currentTimeMillis() - w0 < 10000L) {
                Thread.sleep(5L);
            }
            t8.cancel();
            th.join(10000L);
            Thread.sleep(500L);
            check.accept("cancel half way: " + (t8.finished && !t8.ok && !new File(ha.saves(), "Big").exists() && !leftovers(ha.saves())
                ? "PASS (stopped at " + McplusWorldSync.sizeText(t8.done) + ")" : "FAIL finished " + t8.finished + " " + t8.message + " leftovers " + leftovers(ha.saves())));

            // a big world, for the speed
            s0 = System.nanoTime();
            McplusWorldSync.Transfer t9 = push(b, pa, "Big");
            secs = (System.nanoTime() - s0) / 1e9;
            check.accept("send 80 MB: " + (t9.ok ? String.format("PASS (%.1f s, %.0f MB/s on this PC)", secs, t9.done / 1048576.0 / secs) : "FAIL " + t9.message));

            // a connection that breaks half way carries on by itself, both ways, without asking again
            makeWorld(new File(hb.saves(), "Cut"), "Cut", 10L, now, 8, 6000, 6000, 6000);
            int asked = ha.offers;
            McplusWorldSync.Node.testCut = 9000000L;
            McplusWorldSync.Transfer t10 = push(b, pa, "Cut");
            diff = compare(new File(hb.saves(), "Cut"), new File(ha.saves(), "Cut"));
            check.accept("send carries on after a lost connection: " + (t10.ok && diff == null && ha.offers == asked + 1 && McplusWorldSync.Node.testCut == 0L
                && !leftovers(ha.saves()) ? "PASS" : "FAIL " + t10.message + " " + diff));
            makeWorld(new File(hb.saves(), "Cut2"), "Cut2", 11L, now, 9, 6000, 6000, 6000);
            McplusWorldSync.Node.testCut = 9000000L;
            McplusWorldSync.Transfer t11 = pull(a, pb, "Cut2");
            diff = compare(new File(hb.saves(), "Cut2"), new File(ha.saves(), "Cut2"));
            check.accept("get carries on after a lost connection: " + (t11.ok && diff == null && McplusWorldSync.Node.testCut == 0L
                && !leftovers(ha.saves()) ? "PASS" : "FAIL " + t11.message + " " + diff));
            pa.resumes = false;

            // a device sending names that climb out of the saves folder
            check.accept("bad file name refused: " + evil(a, ha));
            check.accept("bad folder name refused: " + evilFolder(a, ha));
            // a device that closes the game drops off the list at once
            final McplusWorldSync.Node gone = b;
            b = null;
            gone.stop();
            long g0 = System.currentTimeMillis();
            while (a.peers.containsKey(gone.id) && System.currentTimeMillis() - g0 < 3000L) {
                Thread.sleep(20L);
            }
            check.accept("closed device leaves the list: " + (!a.peers.containsKey(gone.id) ? "PASS (" + (System.currentTimeMillis() - g0) + " ms)" : "FAIL"));
            check.accept("path checks: " + (McplusWorldSync.safePath("region/r.0.0.mca") && !McplusWorldSync.safePath("../x") && !McplusWorldSync.safePath("a/../../x")
                && !McplusWorldSync.safePath("C:/x") && !McplusWorldSync.safePath("/etc/x") && !McplusWorldSync.safePath("a\\..\\x") && !McplusWorldSync.safeName(".hidden")
                && McplusWorldSync.safeName("New World-") ? "PASS" : "FAIL"));
        } catch (Exception e) {
            check.accept("FAIL: " + e);
            e.printStackTrace();
        } finally {
            if (a != null) {
                a.stop();
            }
            if (b != null) {
                b.stop();
            }
        }
        return fails[0];
    }

    /** Connects to a node by hand and offers a world whose file climbs out of the folder. */
    private static String evil(McplusWorldSync.Node a, FakeHost ha) {
        File outside = new File(ha.root, "evil.txt");
        try {
            Socket s = new Socket();
            s.connect(new InetSocketAddress("127.0.0.1", a.port()), 3000);
            s.setSoTimeout(10000);
            DataOutputStream o = new DataOutputStream(s.getOutputStream());
            DataInputStream i = new DataInputStream(s.getInputStream());
            o.writeUTF("MCSE-SYNC");
            o.writeInt(McplusWorldSync.PROTOCOL);
            o.writeUTF("PUSH");
            o.writeUTF("evil");
            o.writeUTF("Evil Device");
            McplusWorldSync.World w = new McplusWorldSync.World();
            w.folder = "Evil";
            w.name = "Evil";
            w.size = 5;
            McplusWorldSync.writeMeta(o, w);
            o.flush();
            if (!i.readBoolean()) {
                return "FAIL (refused before the files: " + i.readUTF() + ")";
            }
            o.writeBoolean(true);
            o.writeUTF("../../evil.txt");
            o.writeLong(5);
            o.write("hello".getBytes());
            o.writeLong(0);
            o.writeBoolean(false);
            o.flush();
            boolean ok = i.readBoolean();
            String msg = i.readUTF();
            s.close();
            return !ok && !outside.exists() && !new File(ha.saves(), "Evil").exists() && !leftovers(ha.saves()) ? "PASS (\"" + msg + "\")" : "FAIL ok " + ok + " " + msg + " outside " + outside.exists();
        } catch (IOException e) {
            return !outside.exists() && !leftovers(ha.saves()) ? "PASS (connection dropped)" : "FAIL " + e;
        }
    }

    private static String evilFolder(McplusWorldSync.Node a, FakeHost ha) {
        int offersBefore = ha.offers;
        try {
            Socket s = new Socket();
            s.connect(new InetSocketAddress("127.0.0.1", a.port()), 3000);
            s.setSoTimeout(10000);
            DataOutputStream o = new DataOutputStream(s.getOutputStream());
            DataInputStream i = new DataInputStream(s.getInputStream());
            o.writeUTF("MCSE-SYNC");
            o.writeInt(McplusWorldSync.PROTOCOL);
            o.writeUTF("PUSH");
            o.writeUTF("evil");
            o.writeUTF("Evil Device");
            McplusWorldSync.World w = new McplusWorldSync.World();
            w.folder = "../evil";
            w.name = "Evil";
            McplusWorldSync.writeMeta(o, w);
            o.flush();
            boolean ok = i.readBoolean();
            String msg = i.readUTF();
            s.close();
            return !ok && ha.offers == offersBefore ? "PASS (\"" + msg + "\", not even asked)" : "FAIL";
        } catch (IOException e) {
            return "FAIL " + e;
        }
    }
}
