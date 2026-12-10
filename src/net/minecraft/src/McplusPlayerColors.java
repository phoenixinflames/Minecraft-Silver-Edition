package net.minecraft.src;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.ByteArrayInputStream;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import net.minecraft.server.MinecraftServer;

/**
 * mcplus: a colour for every player, like the console editions: their name tag has a frame in that colour and
 * their arrow on maps is drawn in it. The hosting game hands out colours as players join (the first free one,
 * so the host is green) and tells every player ("MCPLUS|Colors"). Map arrows keep vanilla's icon on the wire;
 * the colours of a map update's icons follow it in "MCPLUS|MapCol" (vanilla clients ignore both). On other
 * servers every client picks the same colour from the name.
 */
final class McplusPlayerColors {
    static final String CHANNEL = "MCPLUS|Colors";
    static final String MAP_CHANNEL = "MCPLUS|MapCol";
    static final int[] PALETTE = {0x55E055, 0xFF5555, 0x5599FF, 0xFFE040, 0xE060FF, 0x40E0E0, 0xFF9930, 0xF0F0F0};

    /** Server: name (lower case) -> colour, for players online. */
    private static final Map<String, Integer> assigned = new HashMap<String, Integer>();
    /** Client: what the server last said, name (lower case) -> colour. */
    private static Map<String, Integer> known = new HashMap<String, Integer>();
    private static NetClientHandler knownFrom;
    /** Client: per map ("map_<n>"), the colour of each icon in order (-1 none). */
    private static final Map<String, byte[]> mapColors = new HashMap<String, byte[]>();

    private McplusPlayerColors() {}

    // ---- server side ----

    private static synchronized int assign(String name) {
        String k = name.toLowerCase();
        Integer c = assigned.get(k);
        if (c == null) {
            boolean[] used = new boolean[PALETTE.length];
            for (Integer u : assigned.values()) {
                used[u] = true;
            }
            int pick = -1;
            for (int i = 0; i < used.length && pick < 0; i++) {
                if (!used[i]) {
                    pick = i;
                }
            }
            c = pick >= 0 ? pick : (k.hashCode() & 0x7FFFFFFF) % PALETTE.length;
            assigned.put(k, c);
        }
        return c;
    }

    /** A player joined or left: (re)assign and tell everyone. */
    static void playersChanged(ServerConfigurationManager m) {
        synchronized (McplusPlayerColors.class) {
            Map<String, Boolean> online = new HashMap<String, Boolean>();
            for (Object o : m.playerEntityList) {
                online.put(((EntityPlayerMP) o).getCommandSenderName().toLowerCase(), Boolean.TRUE);
            }
            for (Iterator<String> it = assigned.keySet().iterator(); it.hasNext(); ) {
                if (!online.containsKey(it.next())) {
                    it.remove();
                }
            }
        }
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        DataOutputStream o = new DataOutputStream(b);
        try {
            o.writeShort(m.playerEntityList.size());
            for (Object p : m.playerEntityList) {
                String n = ((EntityPlayerMP) p).getCommandSenderName();
                o.writeUTF(n);
                o.writeByte(assign(n));
            }
        } catch (IOException e) {
            return;
        }
        m.sendPacketToAllPlayers(new Packet250CustomPayload(CHANNEL, b.toByteArray()));
    }

    /** After a map's icon update went to a player: the colours of its icons, in the same order. */
    static void afterMapPacket(EntityPlayerMP to, ItemStack stack, Packet p) {
        if (!(p instanceof Packet131MapData) || ((Packet131MapData) p).itemData.length < 1 || ((Packet131MapData) p).itemData[0] != 1
            || stack == null || stack.itemID != Item.map.itemID || MinecraftServer.getServer() == null || MinecraftServer.getServer().isDedicatedServer()) {
            return;
        }
        MapData d = Item.map.getMapData(stack, to.worldObj);
        if (d == null) {
            return;
        }
        byte[] out = new byte[2 + d.playersVisibleOnMap.size()];
        out[0] = (byte) (stack.getItemDamage() >> 8);
        out[1] = (byte) stack.getItemDamage();
        int i = 2;
        for (Object k : d.playersVisibleOnMap.keySet()) {
            String name = (String) k;
            out[i++] = (byte) (name.startsWith("frame-") || MinecraftServer.getServer().getConfigurationManager().getPlayerForUsername(name) == null ? -1 : assign(name));
        }
        to.playerNetServerHandler.sendPacketToPlayer(new Packet250CustomPayload(MAP_CHANNEL, out));
    }

    // ---- client side ----

    static void receive(NetClientHandler from, byte[] data) {
        Map<String, Integer> m = new HashMap<String, Integer>();
        try {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(data));
            for (int n = in.readShort(); n > 0; n--) {
                m.put(in.readUTF().toLowerCase(), in.readByte() & 7);
            }
        } catch (IOException e) {
            return;
        }
        known = m;
        knownFrom = from;
    }

    static void receiveMap(byte[] data) {
        if (data.length >= 2) {
            byte[] c = new byte[data.length - 2];
            System.arraycopy(data, 2, c, 0, c.length);
            synchronized (mapColors) {
                mapColors.put("map_" + ((data[0] & 255) << 8 | data[1] & 255), c);
            }
        }
    }

    /** The colour (0xRRGGBB) of a player on this connection. */
    static int of(String name) {
        Minecraft mc = Minecraft.getMinecraft();
        Integer c = mc.getNetHandler() != null && mc.getNetHandler() == knownFrom ? known.get(name.toLowerCase()) : null;
        return PALETTE[c != null ? c : (name.toLowerCase().hashCode() & 0x7FFFFFFF) % PALETTE.length];
    }

    /** The colour of a map's n-th icon, or -1 to draw it as it is. */
    static int mapIcon(MapData d, int n) {
        byte[] c;
        synchronized (mapColors) {
            c = mapColors.get(d.mapName);
        }
        return c == null || n >= c.length || c[n] < 0 ? -1 : PALETTE[c[n] & 7];
    }
}
