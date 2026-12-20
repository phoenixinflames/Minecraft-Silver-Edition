package net.minecraft.src;

import net.minecraft.server.MinecraftServer;

/**
 * mcplus: what you can do to one player from the Players menu, like the console editions' host options:
 * game mode, admin (op), kick and ban, sent as the normal commands. In a hosted world (this game's host,
 * see McplusRoles) only what you may do is shown: the host does anything to anyone else, admins change
 * game modes and kick/ban ordinary players, others only look. On other servers everything is shown and
 * the server decides. With cheats off nobody teleports or changes a game mode.
 */
public class GuiMcplusPlayerActions extends GuiScreen {
    private static final int W = GuiMcplusPlayers.W; // the same size as the Players menu
    private int panelH;
    private final GuiScreen parent;
    private final String name;
    /** Game mode and admin as last set here (used when the server can't be asked: not hosting). */
    private int mode = -1;
    private boolean madeAdmin;
    private int py;
    /** Which buttons show (bits 1 game mode, 2 admin, 4 kick/ban, 8 teleport); the screen is rebuilt when it changes. */
    private int shown = -1;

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
            return this.mc.playerController.mcplusSpectator() ? 3 : this.mc.playerController.isInCreativeMode() ? 1 : 0;
        }
        return this.mode;
    }

    private boolean admin() {
        return MinecraftServer.getServer() != null ? GuiMcplusPlayers.admin(this.name) : this.madeAdmin;
    }

    /** What you may do to this player (see the class comment), plus teleporting to/from anyone else. */
    private int allowed() {
        int a = this.allowedNoTeleport();
        if (!McplusRoles.cheats()) {
            return a & ~1;
        }
        return this.mayTeleport() ? a | 8 : a;
    }

    /** Teleports are commands: the host, admins and anyone on someone else's server (it decides). */
    private boolean mayTeleport() {
        if (this.self()) {
            return false;
        }
        String me = this.mc.thePlayer.getCommandSenderName();
        MinecraftServer s = MinecraftServer.getServer();
        if (s != null) {
            return s.getConfigurationManager().isPlayerOpped(me);
        }
        return !McplusRoles.known() || McplusRoles.mayUseCommands(me);
    }

    private int allowedNoTeleport() {
        String me = this.mc.thePlayer.getCommandSenderName();
        boolean local = MinecraftServer.getServer() != null;
        boolean other = !this.self() && !this.isHost();
        if (!local && !McplusRoles.known()) {
            return other ? 7 : 1; // someone else's server: it decides
        }
        boolean meHost = me.equalsIgnoreCase(String.valueOf(GuiMcplusPlayers.host()));
        if (meHost) {
            return other ? 7 : 1;
        }
        boolean meAdmin = local ? MinecraftServer.getServer().getConfigurationManager().isPlayerOpped(me) : McplusRoles.mayUseCommands(me);
        if (!meAdmin) {
            return 0;
        }
        if (this.self()) {
            return 1;
        }
        return this.isHost() || this.admin() ? 0 : 1 | 4;
    }

    @Override
    public void initGui() {
        this.buttonList.clear();
        this.shown = this.allowed();
        int rows = Integer.bitCount(this.shown & 15);
        int content = 52 + Math.max(1, rows) * 24 + 32;
        boolean hostButton = GuiMcplusPlayers.hostRules(this.mc) != null; // sit where the Players panel sits
        this.panelH = GuiMcplusPlayers.panelHeight(this.height, content, hostButton);
        this.py = GuiMcplusPlayers.panelTop(this.height, this.panelH, hostButton);
        int x = this.width / 2 - 110;
        int y = this.py + 50;
        if ((this.shown & 8) != 0) {
            this.buttonList.add(new GuiButton(4, x, y, 108, 20, "Teleport to"));
            this.buttonList.add(new GuiButton(5, x + 112, y, 108, 20, "Bring here"));
            y += 24;
        }
        if ((this.shown & 1) != 0) {
            this.buttonList.add(new McplusStepSlider(0, x, y, 220) { // Game Mode: a slider
                @Override
                int choices() {
                    return McplusModeSlider.MODES.length;
                }

                @Override
                int index() {
                    return Math.max(0, McplusModeSlider.place(GuiMcplusPlayerActions.this.mode()));
                }

                @Override
                void select(int i) {
                    i = McplusModeSlider.mode(i);
                    GuiMcplusPlayerActions.this.mode = i;
                    GuiMcplusPlayerActions.this.command("/gamemode " + i + " " + GuiMcplusPlayerActions.this.name);
                }
            });
            y += 24;
        }
        if ((this.shown & 2) != 0) {
            this.buttonList.add(new GuiButton(1, x, y, 220, 20, ""));
            y += 24;
        }
        if ((this.shown & 4) != 0) {
            this.buttonList.add(new GuiButton(2, x, y, 108, 20, "Kick"));
            this.buttonList.add(new GuiButton(3, x + 112, y, 108, 20, "Ban"));
            y += 24;
        }
        if (rows == 0) {
            y += 24; // room for the note drawn instead
        }
        // Back last, at the panel's bottom like Save and Quit
        this.buttonList.add(new GuiButton(200, x, Math.max(y + 8, this.py + this.panelH - 32), 220, 20, I18n.getString("gui.back")));
        this.labels();
    }

    private void labels() {
        for (Object o : this.buttonList) {
            GuiButton b = (GuiButton) o;
            if (b.id == 0) {
                int m = McplusModeSlider.place(this.mode());
                b.displayString = "Game Mode: " + (m >= 0 ? McplusModeSlider.MODES[m] : "Change");
            } else if (b.id == 1) {
                b.displayString = this.admin() ? "Remove Admin" : "Make Admin";
            }
        }
    }

    @Override
    public void updateScreen() {
        if (this.allowed() != this.shown) {
            this.initGui(); // someone was made admin, or the roles arrived
        }
        this.labels(); // commands take a tick on the server
    }

    @Override
    protected void actionPerformed(GuiButton b) {
        if (!b.enabled) {
            return;
        }
        switch (b.id) {
            case 0: // the slider already did it
                break;
            case 1:
                this.madeAdmin = !this.admin();
                this.command((this.madeAdmin ? "/op " : "/deop ") + this.name);
                break;
            case 4:
                this.command("/tp " + this.name);
                this.mc.displayGuiScreen(null);
                break;
            case 5:
                this.command("/tp " + this.name + " " + this.mc.thePlayer.getCommandSenderName());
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
    boolean mcplusOwnsBottom() {
        return true; // Back sits at the bottom of the panel
    }

    @Override
    public void drawScreen(int mx, int my, float partial) {
        this.drawDefaultBackground();
        int px = (this.width - W) / 2;
        McplusConsoleUi.panel(px, this.py, W, this.panelH);
        if (this.buttonList.size() == 1) {
            String note = McplusRoles.cheats() ? "Only the host or an admin can do this." : "Cheats are off in this world.";
            this.fontRenderer.drawString(note, (this.width - this.fontRenderer.getStringWidth(note)) / 2, this.py + 56, McplusConsoleUi.TEXT);
        }
        GuiMcplusPlayers.face(this.mc, this.name, this.width / 2 - 12, this.py + 8, 24);
        String title = this.name + (this.isHost() ? " (Host)" : this.admin() ? " (Admin)" : "");
        this.fontRenderer.drawString(title, (this.width - this.fontRenderer.getStringWidth(title)) / 2, this.py + 36, McplusConsoleUi.TEXT);
        super.drawScreen(mx, my, partial);
        if (McplusController.inUse()) {
            McplusController.drawPromptsFit(this.mc, this.width / 2, this.py + this.panelH + 5, this.width, this.height,
                McplusController.A, "Select", McplusController.B, "Back");
        }
    }
}
