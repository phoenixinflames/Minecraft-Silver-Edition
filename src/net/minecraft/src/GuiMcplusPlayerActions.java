package net.minecraft.src;

import net.minecraft.server.MinecraftServer;

/**
 * mcplus: what you can do to one player from the Players menu, like the console editions' host options:
 * game mode, admin (op), kick and ban. These are sent as the normal commands, so on someone else's server
 * they work only if you're allowed to use them there; the host of a LAN/e4mc world always may.
 */
public class GuiMcplusPlayerActions extends GuiScreen {
    private static final String[] MODES = {"Survival", "Creative", "Adventure"};
    private static final int W = 220;
    private final GuiScreen parent;
    private final String name;
    /** Game mode and admin as last set here (used when the server can't be asked: not hosting). */
    private int mode = -1;
    private boolean madeAdmin;
    private int py;

    public GuiMcplusPlayerActions(GuiScreen parent, String name) {
        this.parent = parent;
        this.name = name;
    }

    private boolean self() {
        return this.name.equals(this.mc.thePlayer.getCommandSenderName());
    }

    private boolean isHost() {
        return this.name.equalsIgnoreCase(String.valueOf(GuiMcplusPlayers.host()));
    }

    /** The player's game mode if this game hosts the world (or it's you), else what was last set here. */
    private int mode() {
        MinecraftServer s = MinecraftServer.getServer();
        if (s != null && s.getConfigurationManager() != null) {
            EntityPlayerMP p = s.getConfigurationManager().getPlayerForUsername(this.name);
            if (p != null) {
                return p.theItemInWorldManager.getGameType().getID();
            }
        }
        if (this.self()) {
            return this.mc.playerController.isInCreativeMode() ? 1 : 0;
        }
        return this.mode;
    }

    private boolean admin() {
        return MinecraftServer.getServer() != null ? GuiMcplusPlayers.admin(this.name) : this.madeAdmin;
    }

    @Override
    public void initGui() {
        this.buttonList.clear();
        int h = 52 + 4 * 24 + 12;
        this.py = Math.max(4, (this.height - h - 14) / 2);
        int x = this.width / 2 - 100;
        int y = this.py + 50;
        this.buttonList.add(new GuiButton(0, x, y, ""));
        this.buttonList.add(new GuiButton(1, x, y + 24, ""));
        this.buttonList.add(new GuiButton(2, x, y + 48, 98, 20, "Kick"));
        this.buttonList.add(new GuiButton(3, x + 102, y + 48, 98, 20, "Ban"));
        this.buttonList.add(new GuiButton(200, x, y + 80, I18n.getString("gui.back"))); // last, a little apart like Save and Quit
        this.labels();
    }

    private void labels() {
        int m = this.mode();
        ((GuiButton) this.buttonList.get(0)).displayString = "Game Mode: " + (m >= 0 && m < 3 ? MODES[m] : "Change");
        ((GuiButton) this.buttonList.get(1)).displayString = this.admin() ? "Remove Admin" : "Make Admin";
        boolean other = !this.self() && !this.isHost();
        ((GuiButton) this.buttonList.get(1)).enabled = other;
        ((GuiButton) this.buttonList.get(2)).enabled = other;
        ((GuiButton) this.buttonList.get(3)).enabled = other;
    }

    @Override
    public void updateScreen() {
        this.labels(); // commands take a tick on the server
    }

    @Override
    protected void actionPerformed(GuiButton b) {
        if (!b.enabled) {
            return;
        }
        switch (b.id) {
            case 0: {
                int next = (Math.max(0, this.mode()) + 1) % 3;
                this.mode = next;
                this.command("/gamemode " + next + " " + this.name);
                break;
            }
            case 1:
                this.madeAdmin = !this.admin();
                this.command((this.madeAdmin ? "/op " : "/deop ") + this.name);
                break;
            case 2:
                this.mc.displayGuiScreen(new GuiYesNo(this, "Kick " + this.name + "?", "They can join again.", 2));
                break;
            case 3:
                this.mc.displayGuiScreen(new GuiYesNo(this, "Ban " + this.name + "?", "They can't join again until pardoned (/pardon).", 3));
                break;
            case 200:
                this.mc.displayGuiScreen(this.parent);
                break;
        }
    }

    @Override
    public void confirmClicked(boolean yes, int id) {
        if (yes) {
            this.command((id == 2 ? "/kick " : "/ban ") + this.name);
            this.mc.displayGuiScreen(this.parent);
        } else {
            this.mc.displayGuiScreen(this);
        }
    }

    private void command(String c) {
        this.mc.thePlayer.sendChatMessage(c);
    }

    @Override
    protected void keyTyped(char c, int key) {
        if (key == 1) {
            this.mc.displayGuiScreen(this.parent);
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
        int h = 52 + 4 * 24 + 12;
        McplusConsoleUi.panel(px, this.py, W, h);
        GuiMcplusPlayers.face(this.mc, this.name, this.width / 2 - 12, this.py + 8, 24);
        String title = this.name + (this.isHost() ? " (Host)" : this.admin() ? " (Admin)" : "");
        this.fontRenderer.drawString(title, (this.width - this.fontRenderer.getStringWidth(title)) / 2, this.py + 36, McplusConsoleUi.TEXT);
        super.drawScreen(mx, my, partial);
        if (McplusController.inUse()) {
            McplusController.drawPromptsFit(this.mc, this.width / 2, this.py + h + 5, this.width, this.height,
                McplusController.A, "Select", McplusController.B, "Back");
        }
    }
}
