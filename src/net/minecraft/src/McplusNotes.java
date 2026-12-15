package net.minecraft.src;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import net.minecraft.server.MinecraftServer;

/**
 * mcplus: one page of notes per world (coordinates and the like), in data/mcplus-notes.txt. Everyone in the world
 * reads it; the host and admins may change it. The host's game keeps the file and sends it to whoever asks
 * ("MCPLUS|Notes", ignored by vanilla).
 */
final class McplusNotes {
    static final String CHANNEL = "MCPLUS|Notes";
    static final int MAX = 4000;
    private static final int ASK = 0, SAVE = 1;

    private McplusNotes() {}

    // ---- server side (integrated server only) ----

    private static File file(MinecraftServer s) {
        File f = s.worldServers[0].getSaveHandler().getMapFileFromName("mcplus-notes");
        return f == null ? null : new File(f.getParentFile(), "mcplus-notes.txt");
    }

    static String read(MinecraftServer s) {
        File f = file(s);
        if (f == null || !f.isFile()) {
            return "";
        }
        try {
            String t = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).replace("\r", "");
            return t.length() > MAX ? t.substring(0, MAX) : t;
        } catch (IOException e) {
            System.out.println("[mcplus] can't read " + f + ": " + e);
            return "";
        }
    }

    private static boolean mayEdit(MinecraftServer s, EntityPlayerMP p) {
        String name = p.getCommandSenderName();
        return name.equalsIgnoreCase(s.getServerOwner())
            || s.getConfigurationManager().getOps().contains(name.trim().toLowerCase());
    }

    static void fromClient(EntityPlayerMP p, byte[] data) {
        MinecraftServer s = p.mcServer;
        if (s.isDedicatedServer()) {
            return;
        }
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(data))) {
            int what = in.readByte();
            if (what == SAVE && mayEdit(s, p)) {
                String t = in.readUTF();
                File f = file(s);
                if (f == null || t.length() > MAX) {
                    return;
                }
                f.getParentFile().mkdirs();
                Files.write(f.toPath(), t.getBytes(StandardCharsets.UTF_8));
                for (Object o : s.getConfigurationManager().playerEntityList) {
                    send((EntityPlayerMP) o, t, mayEdit(s, (EntityPlayerMP) o));
                }
            } else if (what == ASK) {
                send(p, read(s), mayEdit(s, p));
            }
        } catch (IOException e) {
            System.out.println("[mcplus] notes: " + e);
        }
    }

    private static void send(EntityPlayerMP to, String text, boolean canEdit) {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (DataOutputStream o = new DataOutputStream(b)) {
            o.writeBoolean(canEdit);
            o.writeUTF(text);
        } catch (IOException e) {
            return;
        }
        to.playerNetServerHandler.sendPacketToPlayer(new Packet250CustomPayload(CHANNEL, b.toByteArray()));
    }

    // ---- client side ----

    static void ask(Minecraft mc) {
        toServer(mc, ASK, null);
    }

    static void save(Minecraft mc, String text) {
        toServer(mc, SAVE, text);
    }

    private static void toServer(Minecraft mc, int what, String text) {
        if (mc.getNetHandler() == null) {
            return;
        }
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (DataOutputStream o = new DataOutputStream(b)) {
            o.writeByte(what);
            if (text != null) {
                o.writeUTF(text);
            }
        } catch (IOException e) {
            return;
        }
        mc.getNetHandler().addToSendQueue(new Packet250CustomPayload(CHANNEL, b.toByteArray()));
    }

    static void receive(Minecraft mc, byte[] data) {
        GuiScreen s = mc.currentScreen instanceof GuiMcplusKeyboard ? ((GuiMcplusKeyboard) mc.currentScreen).parent : mc.currentScreen;
        if (!(s instanceof GuiMcplusNotes)) {
            return;
        }
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(data))) {
            boolean canEdit = in.readBoolean();
            ((GuiMcplusNotes) s).loaded(in.readUTF(), canEdit);
        } catch (IOException e) {
            // ignore a broken packet
        }
    }
}
