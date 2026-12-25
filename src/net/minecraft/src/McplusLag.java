package net.minecraft.src;

import org.lwjgl.opengl.GL11;

/**
 * mcplus: lagging players. The host counts keep-alives a player hasn't answered and tells everyone through the normal
 * ping packet (a ping of 3 seconds or more means "not answering"), so a lagging friend shows a symbol over their head
 * and in the player list and is waited for. Here too: the notice when the host itself goes quiet.
 */
final class McplusLag {
    /** A ping this high means the player isn't answering. */
    static final int LAGGING = 3000;

    private McplusLag() {
    }

    static boolean lagging(int ping) {
        return ping >= LAGGING;
    }

    static boolean lagging(String name) {
        EntityClientPlayerMP me = Minecraft.getMinecraft().thePlayer;
        if (me == null || me.sendQueue == null) {
            return false;
        }
        GuiPlayerInfo i = me.sendQueue.mcplusInfo(name);
        return i != null && lagging(i.responseTime);
    }

    /** Seconds since anything came from the server (0 while all is well, and in a world of one's own). */
    static int silence(Minecraft mc) {
        if (mc.thePlayer == null || mc.thePlayer.sendQueue == null) {
            return 0;
        }
        int s = mc.thePlayer.sendQueue.mcplusSilentTicks() / 20;
        return s >= 3 ? s : 0;
    }

    /** F3: how the connection is doing: a guest's own, or each guest's when hosting. */
    static java.util.List<String> lines(Minecraft mc) {
        java.util.List<String> l = new java.util.ArrayList<String>();
        if (mc.isSingleplayer()) {
            for (Object o : mc.getIntegratedServer().getConfigurationManager().playerEntityList.toArray()) {
                NetServerHandler h = ((EntityPlayerMP) o).playerNetServerHandler;
                if (h.netManager instanceof TcpConnection) {
                    int left = ((EntityPlayerMP) o).loadedChunks.size();
                    l.add(((EntityPlayerMP) o).getCommandSenderName() + ": ping " + h.mcplusPing() + " ms, sending " + ((TcpConnection) h.netManager).mcplusKbs(true) + " KB/s"
                        + (left > 0 ? ", " + left + " chunks to go" + (h.mcplusBehind() ? " (waiting for them)" : "") : ""));
                }
            }
        } else if (mc.thePlayer.sendQueue.mcplusKbs() >= 0) {
            GuiPlayerInfo i = mc.thePlayer.sendQueue.mcplusInfo(mc.thePlayer.getCommandSenderName());
            l.add("Ping " + (i == null ? "?" : i.responseTime + " ms") + ", receiving " + mc.thePlayer.sendQueue.mcplusKbs() + " KB/s"
                + (silence(mc) > 0 ? ", nothing for " + silence(mc) + " s" : ""));
        }
        return l;
    }

    /** The symbol, 11x9: signal bars going out, with a red cross. Colours only, the caller has textures off or on. */
    static void icon(double x, double y) {
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        Tessellator t = Tessellator.instance;
        t.startDrawingQuads();
        boolean lit = System.currentTimeMillis() / 500L % 2L == 0L;
        for (int i = 0; i < 4; i++) {
            int h = 2 + i * 2;
            rect(t, x + i * 3 - 0.5, y + 8.5 - h, 3, h + 1, 0x202020);
            rect(t, x + i * 3, y + 9 - h, 2, h, i == 0 && lit ? 0xFFFFFF : 0x808080);
        }
        for (int i = 0; i < 4; i++) {
            rect(t, x + i, y + i, 1.5, 1.5, 0xE03030);
            rect(t, x + 3 - i, y + i, 1.5, 1.5, 0xE03030);
        }
        t.draw();
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }

    private static void rect(Tessellator t, double x, double y, double w, double h, int rgb) {
        t.setColorOpaque_I(rgb);
        t.addVertex(x, y, 0.0);
        t.addVertex(x, y + h, 0.0);
        t.addVertex(x + w, y + h, 0.0);
        t.addVertex(x + w, y, 0.0);
    }

    /** On the HUD: the host isn't answering, and the game waits for it. */
    static void hud(Minecraft mc, int width) {
        int s = silence(mc);
        if (s == 0) {
            return;
        }
        String text = "Waiting for the Host... " + s + "s";
        int w = mc.fontRenderer.getStringWidth(text) + 16;
        int x = (width - w) / 2;
        Gui.drawRect(x - 4, 22, x + w + 4, 37, 0x90000000);
        icon(x, 25);
        mc.fontRenderer.drawStringWithShadow(text, x + 16, 26, 0xFFFFFF);
    }
}
