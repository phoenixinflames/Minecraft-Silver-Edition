package net.minecraft.src;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.server.MinecraftServer;

/**
 * mcplus: host and admins of a hosted (LAN / e4mc) world, like the console editions' host privileges.
 *
 * Admins are the server's ops: they may use commands and moderate other players, but not the host or
 * other admins, and only the host makes or removes admins. The host's game keeps the admin list in the
 * world (data/mcplus-admins.dat) and tells every player who the host and admins are ("MCPLUS|Roles",
 * ignored by vanilla clients), so their Players and Commands menus show only what they may do.
 */
final class McplusRoles {
    static final String CHANNEL = "MCPLUS|Roles";
    /** Commands nobody has with cheats off, admins included. */
    static final Set<String> CHEATS = new HashSet<String>(java.util.Arrays.asList("tp", "gamemode", "defaultgamemode", "spreadplayers", "ride"));

    /** What the server last told this client; only valid for the connection it came on. */
    private static NetClientHandler from;
    private static String host = "";
    private static boolean allCheats;
    private static boolean cheats;
    private static Set<String> admins = new HashSet<String>();

    private McplusRoles() {}

    // ---- server side (integrated server only) ----

    private static MinecraftServer hosted() {
        MinecraftServer s = MinecraftServer.getServer();
        return s != null && !s.isDedicatedServer() && s.getConfigurationManager() != null ? s : null;
    }

    private static File file(MinecraftServer s) {
        return s.worldServers != null && s.worldServers.length > 0 && s.worldServers[0] != null
            ? s.worldServers[0].getSaveHandler().getMapFileFromName("mcplus-admins") : null;
    }

    /** Reads the world's admins (when the world opens). */
    static void load(MinecraftServer s) {
        File f = file(s);
        if (f == null || !f.isFile()) {
            return;
        }
        try {
            for (String line : new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).split("\n")) {
                if (!line.trim().isEmpty()) {
                    s.getConfigurationManager().getOps().add(line.trim().toLowerCase());
                }
            }
        } catch (IOException e) {
            System.out.println("[mcplus] can't read " + f + ": " + e);
        }
    }

    /** The Host World settings this world was last hosted with ({game mode, cheats}), or null. */
    static String[] lastHosting() {
        MinecraftServer s = hosted();
        File f = s == null ? null : s.worldServers[0] == null ? null : s.worldServers[0].getSaveHandler().getMapFileFromName("mcplus-hosting");
        if (f == null || !f.isFile()) {
            return null;
        }
        try {
            String[] v = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).trim().split(" ");
            return v.length == 2 && (v[0].equals("survival") || v[0].equals("creative") || v[0].equals("adventure")) ? v : null;
        } catch (IOException e) {
            return null;
        }
    }

    /** Remembers the Host World settings with the world (see lastHosting). */
    static void saveHosting(String gameMode, boolean cheats) {
        MinecraftServer s = hosted();
        File f = s == null ? null : file(s);
        if (f != null) {
            f = new File(f.getParentFile(), "mcplus-hosting.dat");
            try {
                f.getParentFile().mkdirs();
                Files.write(f.toPath(), (gameMode + " " + cheats).getBytes(StandardCharsets.UTF_8));
            } catch (IOException e) {
                System.out.println("[mcplus] can't save " + f + ": " + e);
            }
        }
    }

    /** Admins changed: save them with the world and tell everyone. */
    static void changed() {
        MinecraftServer s = hosted();
        if (s == null) {
            return;
        }
        File f = file(s);
        if (f != null) {
            try {
                f.getParentFile().mkdirs();
                Files.write(f.toPath(), String.join("\n", new ArrayList<String>(s.getConfigurationManager().getOps())).getBytes(StandardCharsets.UTF_8));
            } catch (IOException e) {
                System.out.println("[mcplus] can't save " + f + ": " + e);
            }
        }
        send(null);
    }

    /** Sends the roles to one player, or everyone (null). */
    static void send(EntityPlayerMP to) {
        MinecraftServer s = hosted();
        if (s == null) {
            return;
        }
        ServerConfigurationManager m = s.getConfigurationManager();
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (DataOutputStream o = new DataOutputStream(b)) {
            o.writeUTF(String.valueOf(s.getServerOwner()));
            o.writeBoolean(m.mcplusCheatsForAll());
            List<String> ops = new ArrayList<String>(m.getOps());
            o.writeShort(ops.size());
            for (String n : ops) {
                o.writeUTF(n);
            }
            o.writeBoolean(m.mcplusCheats()); // versions before 1.10 don't look this far
        } catch (IOException e) {
            return;
        }
        Packet250CustomPayload p = new Packet250CustomPayload(CHANNEL, b.toByteArray());
        if (to != null) {
            to.playerNetServerHandler.sendPacketToPlayer(p);
        } else {
            m.sendPacketToAllPlayers(p);
        }
    }

    /** Whether someone may kick/ban/deop target: the host anyone else, admins only ordinary players. */
    static void checkModerate(ICommandSender sender, String target) {
        MinecraftServer s = hosted();
        if (s == null || !(sender instanceof EntityPlayerMP) || sender.getCommandSenderName().equalsIgnoreCase(s.getServerOwner())) {
            return;
        }
        if (target.equalsIgnoreCase(s.getServerOwner())) {
            throw new CommandException("The host can't be removed.");
        }
        if (s.getConfigurationManager().getOps().contains(target.trim().toLowerCase())) {
            throw new CommandException("Only the host can do that to an admin.");
        }
    }

    /** Only the host makes or removes admins. */
    static void checkHost(ICommandSender sender) {
        MinecraftServer s = hosted();
        if (s != null && sender instanceof EntityPlayerMP && !sender.getCommandSenderName().equalsIgnoreCase(s.getServerOwner())) {
            throw new CommandException("Only the host can change admins.");
        }
    }

    // ---- client side ----

    static void receive(NetClientHandler h, byte[] data) {
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(data))) {
            String hostName = in.readUTF();
            boolean all = in.readBoolean();
            Set<String> ops = new HashSet<String>();
            for (int i = in.readShort(); i > 0; i--) {
                ops.add(in.readUTF().toLowerCase());
            }
            cheats = in.available() == 0 || in.readBoolean();
            host = hostName;
            allCheats = all;
            admins = ops;
            from = h;
        } catch (IOException e) {
            // ignore a broken packet
        }
    }

    /** Whether the server told us the roles (a hosted world running this game). */
    static boolean known() {
        Minecraft mc = Minecraft.getMinecraft();
        return from != null && mc.getNetHandler() == from;
    }

    static String host() {
        return known() ? host : null;
    }

    static boolean admin(String name) {
        return known() && admins.contains(name.trim().toLowerCase());
    }

    /** Whether cheats are on in the world being played (someone else's server: unknown, so yes). */
    static boolean cheats() {
        MinecraftServer s = hosted();
        return s != null ? s.getConfigurationManager().mcplusCheats() : !known() || cheats;
    }

    /** Whether this player may use commands (host with cheats on, admin, or cheats for everyone). */
    static boolean mayUseCommands(String name) {
        return known() && (allCheats || cheats && name.equalsIgnoreCase(host) || admin(name));
    }
}
