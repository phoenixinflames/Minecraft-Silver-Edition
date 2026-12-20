package net.minecraft.src;

import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

/**
 * mcplus: the console editions' Players menu: everyone in the world with their skin's face, the host and
 * admins marked, and ping. Choosing someone opens what you can do to them (GuiMcplusPlayerActions).
 * Opened by its own key (Players Menu, P) or pad button; if that's the same as the player list's,
 * it replaces the hold-to-see list.
 */
public class GuiMcplusPlayers extends GuiScreen {
    private static final int ROW = 30;
    private static final Set<String> asked = new HashSet<String>();
    private final List<String> names = new ArrayList<String>();
    private int scroll;
    private int rows;
    private int py;
    private int panelH;
    /** Both Players screens are this big (at least), like the console editions' one panel. */
    static final int W = 240;
    static final int MIN_H = 170;
    /** Room above the panel for the Host Options button. */
    static final int HOST_GAP = 26;

    /** The panel's top: panel plus (when shown) the Host Options button above it, centred, clear of the prompts. */
    static int panelTop(int height, int h, boolean hostButton) {
        int gap = hostButton ? HOST_GAP : 0;
        return Math.max(4 + gap, (height - 14 - h - gap) / 2 + gap);
    }

    /** The panel's height for content this tall: at least MIN_H, at most what fits. */
    static int panelHeight(int height, int content, boolean hostButton) {
        return Math.max(content, Math.min(MIN_H, maxPanelHeight(height, hostButton)));
    }

    /** The tallest panel that fits above the prompts (and below the Host Options button). */
    private static int maxPanelHeight(int height, boolean hostButton) {
        return height - 22 - (hostButton ? HOST_GAP : 0);
    }

    /** The rules of the world this game hosts (single player or open to LAN), or null when someone else hosts. */
    static GameRules hostRules(Minecraft mc) {
        MinecraftServer s = MinecraftServer.getServer();
        if (s == null || s.isDedicatedServer() || s.worldServers == null || s.worldServers.length == 0 || s.worldServers[0] == null
            || !mc.thePlayer.getCommandSenderName().equalsIgnoreCase(String.valueOf(s.getServerOwner()))) {
            return null;
        }
        return s.worldServers[0].getGameRules();
    }

    @Override
    public void initGui() {
        this.buttonList.clear();
        this.names.clear();
        for (Object o : this.mc.thePlayer.sendQueue.playerInfoList) {
            this.names.add(((GuiPlayerInfo) o).name);
        }
        if (this.names.isEmpty()) {
            this.names.add(this.mc.thePlayer.getCommandSenderName());
        }
        boolean host = hostRules(this.mc) != null;
        this.rows = Math.max(1, Math.min(this.names.size(), (maxPanelHeight(this.height, host) - 38) / ROW));
        this.scroll = Math.max(0, Math.min(this.scroll, this.names.size() - this.rows));
        this.panelH = panelHeight(this.height, 38 + this.rows * ROW, host);
        this.py = panelTop(this.height, this.panelH, host);
        int x = (this.width - W) / 2 + 10;
        if (host) {
            // like the console editions: Host Options is its own button above the players
            this.buttonList.add(new GuiButton(300, (this.width - W) / 2, this.py - HOST_GAP, W, 20, "Host Options"));
        }
        for (int i = 0; i < this.rows; i++) {
            this.buttonList.add(new Row(i, x, this.py + 28 + i * ROW, W - 20, this.names.get(this.scroll + i)));
        }
    }

    @Override
    public void updateScreen() {
        // someone joined or left: rebuild the list
        List<?> now = this.mc.thePlayer.sendQueue.playerInfoList;
        boolean same = now.size() == this.names.size() || now.isEmpty() && this.names.size() == 1;
        for (int i = 0; same && i < now.size(); i++) {
            same = ((GuiPlayerInfo) now.get(i)).name.equals(this.names.get(i));
        }
        if (!same) {
            this.initGui();
        }
    }

    @Override
    protected void actionPerformed(GuiButton b) {
        if (b instanceof Row) {
            this.mc.displayGuiScreen(new GuiMcplusPlayerActions(this, ((Row) b).name));
        } else if (b.id == 300) {
            this.mc.displayGuiScreen(new GuiMcplusHostOptions(this));
        }
    }

    @Override
    protected void keyTyped(char c, int key) {
        if (key == 1 || key == this.mc.gameSettings.keyBindPlayers.keyCode || key == this.mc.gameSettings.keyBindInventory.keyCode) {
            this.mc.displayGuiScreen(null);
            this.mc.setIngameFocus();
        }
    }

    @Override
    void mcplusScroll(int notches) {
        int s = Math.max(0, Math.min(this.names.size() - this.rows, this.scroll - Integer.signum(notches)));
        if (s != this.scroll) {
            this.scroll = s;
            this.initGui();
        }
    }

    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        int w = Mouse.getEventDWheel();
        if (w != 0) {
            this.mcplusScroll(w);
        }
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    @Override
    public void drawDefaultBackground() {
        McplusConsoleUi.background(this);
    }

    @Override
    public void drawScreen(int mx, int my, float partial) {
        this.drawDefaultBackground();
        int px = (this.width - W) / 2;
        McplusConsoleUi.panel(px, this.py, W, this.panelH);
        // like the console editions: the headings sit on the left in dark grey
        this.fontRenderer.drawString(I18n.getString("mcplus.players.title"), px + 10, this.py + 11, McplusConsoleUi.TEXT);
        int listEnd = this.py + 28 + this.rows * ROW;
        super.drawScreen(mx, my, partial);
        if (this.scroll > 0) {
            McplusConsoleUi.arrow(px + W - 14, this.py + 14, -1, McplusConsoleUi.ARROW);
        }
        if (this.scroll + this.rows < this.names.size()) {
            McplusConsoleUi.arrow(px + W - 14, listEnd + 1, 1, McplusConsoleUi.ARROW);
        }
        if (McplusController.inUse()) {
            McplusController.drawPromptsFit(this.mc, this.width / 2, this.py + this.panelH + 5, this.width, this.height,
                McplusController.A, "Select", McplusController.B, "Back");
        }
    }

    /** The host (owner of this world) on an integrated server, else null. */
    static String host() {
        MinecraftServer s = MinecraftServer.getServer();
        return s != null && !s.isDedicatedServer() ? s.getServerOwner() : McplusRoles.host();
    }

    /** Whether someone is an admin: known when this game hosts or the host told us (else false). */
    static boolean admin(String name) {
        MinecraftServer s = MinecraftServer.getServer();
        if (s == null || s.getConfigurationManager() == null) {
            return McplusRoles.admin(name);
        }
        return s.getConfigurationManager().getOps().contains(name.trim().toLowerCase());
    }

    /** The skin to show for a name: the player's own, someone's in view, or downloaded by name. */
    static ResourceLocation skin(Minecraft mc, String name) {
        if (name.equals(mc.thePlayer.getCommandSenderName())) {
            return mc.thePlayer.getLocationSkin();
        }
        for (Object o : mc.theWorld.playerEntities) {
            if (o instanceof AbstractClientPlayer && ((AbstractClientPlayer) o).getCommandSenderName().equals(name)) {
                return ((AbstractClientPlayer) o).getLocationSkin();
            }
        }
        McplusSkins.Look look = McplusSkins.of(name);
        if (look != null) {
            return look.skin;
        }
        ResourceLocation r = AbstractClientPlayer.getLocationSkin(name);
        if (asked.add(name)) {
            AbstractClientPlayer.getDownloadImageSkin(r, name);
        }
        return r;
    }

    /** A skin's face (with its hat layer) as a square picture. */
    static void face(Minecraft mc, String name, int x, int y, int size) {
        face(mc, name, x, y, size, 1.0F);
    }

    static void face(Minecraft mc, String name, int x, int y, int size, float alpha) {
        mc.getTextureManager().bindTexture(skin(mc, name));
        GL11.glColor4f(1.0F, 1.0F, 1.0F, alpha);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        Tessellator t = Tessellator.instance;
        double texH = McplusSkinModels.boundSkinSquare() ? 64.0 : 32.0; // modern skins are 64x64
        for (int layer = 0; layer < 2; layer++) {
            double u = (layer == 0 ? 8 : 40) / 64.0;
            double v = 8 / texH;
            double dv = 8 / texH;
            t.startDrawingQuads();
            t.addVertexWithUV(x, y + size, 0.0, u, v + dv);
            t.addVertexWithUV(x + size, y + size, 0.0, u + 0.125, v + dv);
            t.addVertexWithUV(x + size, y, 0.0, u + 0.125, v);
            t.addVertexWithUV(x, y, 0.0, u, v);
            t.draw();
        }
    }

    /** One player: face, name, Host/Admin tag and ping bars. */
    private static final class Row extends GuiButton {
        final String name;

        Row(int id, int x, int y, int w, String name) {
            super(id, x, y, w, ROW - 2, name);
            this.name = name;
        }

        @Override
        public void drawButton(Minecraft mc, int mx, int my) {
            if (!this.drawButton) {
                return;
            }
            boolean over = McplusConsoleUi.row(this, mx, my);
            // a slightly smaller face with a black outline, like the console editions
            int fy = this.yPosition + (this.height - 14) / 2;
            Gui.drawRect(this.xPosition + 6, fy - 1, this.xPosition + 21, fy + 15, 0xFF000000);
            face(mc, this.name, this.xPosition + 7, fy, 13);
            int ty = this.yPosition + (this.height - 8) / 2;
            mc.fontRenderer.drawStringWithShadow(this.name, this.xPosition + 30, ty, over ? McplusConsoleUi.NAME_LIT : 0xFFFFFF);
            String tag = this.name.equalsIgnoreCase(String.valueOf(host())) ? "Host" : admin(this.name) ? "Admin" : null;
            if (tag != null) {
                mc.fontRenderer.drawStringWithShadow(tag, this.xPosition + this.width - 22 - mc.fontRenderer.getStringWidth(tag), ty, 0xFFE0B020);
            }
            // ping bars, like the player list's
            int ping = 0;
            for (Object o : mc.thePlayer.sendQueue.playerInfoList) {
                if (((GuiPlayerInfo) o).name.equals(this.name)) {
                    ping = ((GuiPlayerInfo) o).responseTime;
                }
            }
            int bars = ping < 0 ? 5 : ping < 150 ? 0 : ping < 300 ? 1 : ping < 600 ? 2 : ping < 1000 ? 3 : 4;
            if (McplusLag.lagging(ping)) {
                McplusLag.icon(this.xPosition + this.width - 16, ty);
                return;
            }
            mc.getTextureManager().bindTexture(Gui.icons);
            GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
            this.zLevel = 100.0F;
            this.drawTexturedModalRect(this.xPosition + this.width - 15, ty, 0, 176 + bars * 8, 10, 8);
            this.zLevel = 0.0F;
        }
    }
}
