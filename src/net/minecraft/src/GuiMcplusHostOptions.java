package net.minecraft.src;

/**
 * mcplus: the console editions' Host Options: world rules the host ticks on and off, set straight on the
 * server's GameRules. Opened from the Players menu's Host Options button (only when this game hosts).
 * Only the tick box lights up when chosen (blue), its label turns yellow, like the console editions.
 */
public class GuiMcplusHostOptions extends GuiScreen {
    /** {game rule, label} */
    private static final String[][] RULES = {
        {"keepInventory", "Keep Inventory"}, {"doFireTick", "Fire Spreads"}, {"mobGriefing", "Mob Griefing"},
        {"doMobSpawning", "Mobs Spawn"}, {"doDaylightCycle", "Daylight Cycle"}, {"naturalRegeneration", "Natural Regeneration"},
        {"doMobLoot", "Mob Loot"}, {"doTileDrops", "Tile Drops"}};
    private static final int BOX = 14;
    private static final int ROW = 21;
    private final GuiScreen parent;
    private int py;
    private int panelH;

    public GuiMcplusHostOptions(GuiScreen parent) {
        this.parent = parent;
    }

    @Override
    public void initGui() {
        this.buttonList.clear();
        this.panelH = GuiMcplusPlayers.panelHeight(this.height, 20 + RULES.length * ROW, false);
        this.py = GuiMcplusPlayers.panelTop(this.height, this.panelH, false);
        int x = (this.width - GuiMcplusPlayers.W) / 2 + 12;
        int y = this.py + 12 + (this.panelH - 20 - RULES.length * ROW) / 2;
        for (int i = 0; i < RULES.length; i++) {
            this.buttonList.add(new Tick(i, x, y + i * ROW, GuiMcplusPlayers.W - 24, RULES[i][0], RULES[i][1]));
        }
    }

    @Override
    public void updateScreen() {
        if (GuiMcplusPlayers.hostRules(this.mc) == null) {
            this.mc.displayGuiScreen(this.parent); // no longer hosting
        }
    }

    @Override
    protected void actionPerformed(GuiButton b) {
        GameRules r = GuiMcplusPlayers.hostRules(this.mc);
        if (r != null && b instanceof Tick) {
            String rule = ((Tick) b).rule;
            r.setOrCreateGameRule(rule, String.valueOf(!r.getGameRuleBooleanValue(rule)));
        }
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
    boolean mcplusLightsItself(int x, int y) {
        return true; // the chosen box turns blue: no outline
    }

    @Override
    public void drawScreen(int mx, int my, float partial) {
        this.drawDefaultBackground();
        McplusConsoleUi.panel((this.width - GuiMcplusPlayers.W) / 2, this.py, GuiMcplusPlayers.W, this.panelH);
        super.drawScreen(mx, my, partial);
        if (McplusController.inUse()) {
            McplusController.drawPromptsFit(this.mc, this.width / 2, this.py + this.panelH + 5, this.width, this.height,
                McplusController.A, "Select", McplusController.B, "Back");
        }
    }

    /**
     * A console tick box: sunken grey box (blue when chosen) with a bright yellow tick, outlined in white,
     * reaching from the inside's left side to its right side.
     */
    private static void tickBox(int x, int y, boolean on, boolean lit) {
        Gui.drawRect(x, y, x + BOX, y + BOX, 0xFF373737);
        Gui.drawRect(x + 1, y + 1, x + BOX, y + BOX, 0xFFFFFFFF);
        Gui.drawRect(x + 1, y + 1, x + BOX - 1, y + BOX - 1, lit ? 0xFF8C96D2 : McplusConsoleUi.SLOT);
        if (on) {
            tick(x, y, 1, 0xFFFFFFFF); // the white outline: the same strokes one pixel bigger all round
            tick(x, y, 0, 0xFFFFF000);
        }
    }

    /** Two 2 px strokes inside the box (1..13): (1,5) down to (5,9), then up to (13,1); grown by g, kept inside. */
    private static void tick(int x, int y, int g, int colour) {
        for (int i = 0; i <= 4; i++) {
            square(x, y, 1 + i, 5 + i, g, colour);
        }
        for (int i = 1; i <= 7; i++) {
            square(x, y, 4 + i, 9 - i, g, colour);
        }
    }

    private static void square(int x, int y, int sx, int sy, int g, int colour) {
        Gui.drawRect(x + Math.max(1, sx - g), y + Math.max(1, sy - g), x + Math.min(BOX - 1, sx + 2 + g), y + Math.min(BOX - 1, sy + 2 + g), colour);
    }

    /** One rule: its tick box and label; only the box lights up when chosen. */
    private static final class Tick extends GuiButton {
        final String rule;

        Tick(int id, int x, int y, int w, String rule, String label) {
            super(id, x, y, w, BOX, label);
            this.rule = rule;
        }

        @Override
        public void drawButton(Minecraft mc, int mx, int my) {
            if (!this.drawButton) {
                return;
            }
            boolean over = mx >= this.xPosition && my >= this.yPosition && mx < this.xPosition + this.width && my < this.yPosition + this.height;
            this.field_82253_i = over;
            GameRules r = GuiMcplusPlayers.hostRules(mc);
            tickBox(this.xPosition, this.yPosition, r != null && r.getGameRuleBooleanValue(this.rule), over);
            int tx = this.xPosition + BOX + 5;
            int ty = this.yPosition + (BOX - 8) / 2 + 1;
            if (over) {
                mc.fontRenderer.drawStringWithShadow(this.displayString, tx, ty, 0xFFFF55);
            } else {
                mc.fontRenderer.drawString(this.displayString, tx, ty, McplusConsoleUi.TEXT);
            }
        }
    }
}
