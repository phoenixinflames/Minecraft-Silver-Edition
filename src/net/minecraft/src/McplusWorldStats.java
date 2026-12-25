package net.minecraft.src;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * mcplus: achievements and statistics belong to a player in a world (as from 1.7), not to the computer. The world's
 * game keeps them in stats/&lt;player&gt;.dat, sends them as you join ("MCPLUS|Stats", ignored by vanilla), and your game,
 * which is where 1.6.4 counts them, reports what changed. Without this on the other side the old file is used.
 * Someone who played in the world before this existed starts with what their old file holds; new players start empty.
 */
final class McplusWorldStats {
    static final String CHANNEL = "MCPLUS|Stats";

    private McplusWorldStats() {}

    // ---- the world's side (server thread) ----

    private static File file(EntityPlayerMP p) {
        File data = p.mcServer.worldServers[0].getSaveHandler().getMapFileFromName("x");
        return data == null ? null : new File(new File(data.getParentFile().getParentFile(), "stats"), p.getCommandSenderName() + ".dat");
    }

    static void joined(EntityPlayerMP p) {
        File f = file(p);
        if (f == null) {
            return;
        }
        Map<Integer, Integer> m = new HashMap<Integer, Integer>();
        boolean old = f.isFile();
        if (old) {
            try {
                int[] a = CompressedStreamTools.readCompressed(new FileInputStream(f)).getIntArray("Stats");
                for (int i = 0; i + 1 < a.length; i += 2) {
                    m.put(a[i], a[i + 1]);
                }
            } catch (Exception e) { // left alone: not used, and not written over
                System.out.println("[mcplus] can't read " + f + ": " + e);
                return;
            }
        }
        p.playerNetServerHandler.mcplusStats = m;
        ByteBuffer b = ByteBuffer.allocate(1 + m.size() * 8);
        b.put((byte) (!old && p.mcplusPlayedBefore ? 1 : 0));
        for (Map.Entry<Integer, Integer> e : m.entrySet()) {
            b.putInt(e.getKey()).putInt(e.getValue());
        }
        p.playerNetServerHandler.sendPacketToPlayer(new Packet250CustomPayload(CHANNEL, b.array()));
    }

    static void fromClient(NetServerHandler net, byte[] data) {
        if (net.mcplusStats == null) {
            return;
        }
        ByteBuffer b = ByteBuffer.wrap(data);
        while (b.remaining() >= 8) {
            int id = b.getInt(), n = b.getInt();
            if (n > 0 && StatList.getOneShotStat(id) != null) {
                net.mcplusStats.put(id, n);
                net.mcplusStatsChanged = true;
            }
        }
    }

    /** With the player's own data: autosave, leaving, closing the world. */
    static void save(EntityPlayerMP p) {
        NetServerHandler net = p.playerNetServerHandler;
        File f = net == null || !net.mcplusStatsChanged ? null : file(p);
        if (f == null) {
            return;
        }
        int[] a = new int[net.mcplusStats.size() * 2];
        int i = 0;
        for (Map.Entry<Integer, Integer> e : net.mcplusStats.entrySet()) {
            a[i++] = e.getKey();
            a[i++] = e.getValue();
        }
        NBTTagCompound t = new NBTTagCompound();
        t.setIntArray("Stats", a);
        try {
            f.getParentFile().mkdirs();
            File tmp = new File(f.getPath() + ".tmp");
            CompressedStreamTools.writeCompressed(t, new FileOutputStream(tmp));
            Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING);
            net.mcplusStatsChanged = false;
        } catch (IOException e) {
            System.out.println("[mcplus] can't save " + f + ": " + e);
        }
    }

    // ---- the player's side ----

    /** This world's numbers; null: the old file's. The server's thread adds to it too (Packet200 isn't queued). */
    static volatile Map<StatBase, Integer> here;
    private static final Set<StatBase> CHANGED = ConcurrentHashMap.newKeySet();
    private static volatile boolean soon;
    private static int ticks;

    /** Games started, worlds made and the like: about the computer, not a world. */
    static boolean general(StatBase s) {
        return s.statId >= 1000 && s.statId <= 1004;
    }

    static void leave() {
        here = null;
        CHANGED.clear();
    }

    static void receive(byte[] data, Map<StatBase, Integer> oldFile) {
        CHANGED.clear();
        Map<StatBase, Integer> m = new ConcurrentHashMap<StatBase, Integer>();
        ByteBuffer b = ByteBuffer.wrap(data);
        boolean playedBefore = b.hasRemaining() && b.get() == 1;
        while (b.remaining() >= 8) {
            StatBase s = StatList.getOneShotStat(b.getInt());
            int n = b.getInt();
            if (s != null) {
                m.put(s, n);
            }
        }
        if (playedBefore) {
            for (Map.Entry<StatBase, Integer> e : oldFile.entrySet()) {
                if (!general(e.getKey())) {
                    m.put(e.getKey(), e.getValue());
                    CHANGED.add(e.getKey());
                }
            }
        }
        here = m;
    }

    static void add(Map<StatBase, Integer> m, StatBase s, int n) {
        m.merge(s, n, Integer::sum);
        CHANGED.add(s);
        soon |= s.isAchievement();
    }

    /** Every client tick: what changed, once a second, an achievement at once. */
    static void tick(Minecraft mc) {
        Map<StatBase, Integer> m = here;
        if (m == null || mc.thePlayer == null || !soon && ++ticks < 20 || CHANGED.isEmpty()) {
            return;
        }
        soon = false;
        ticks = 0;
        List<StatBase> l = new ArrayList<StatBase>(CHANGED);
        ByteBuffer b = ByteBuffer.allocate(Math.min(l.size(), 4000) * 8); // a packet holds 32767 bytes
        for (StatBase s : l) {
            if (!b.hasRemaining()) {
                break;
            }
            CHANGED.remove(s); // before reading it: a change from now on is sent next time
            Integer n = m.get(s);
            b.putInt(s.statId).putInt(n == null ? 0 : n);
        }
        mc.thePlayer.sendQueue.addToSendQueue(new Packet250CustomPayload(CHANNEL, b.array()));
    }
}
