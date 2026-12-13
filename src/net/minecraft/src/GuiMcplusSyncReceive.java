package net.minecraft.src;

/**
 * mcplus: World Sync's Receive World screen (Select World > Receive World). While it is open this device takes
 * worlds sent to it (each still asked with Accept / Decline) and tells the others it is ready; it also leads to
 * getting a world from another device.
 */
public class GuiMcplusSyncReceive extends GuiScreen {
    private static final int W = 300;
    private static final int H = 112;
    private final GuiScreen parent;
    private int py;
    private int ticks;

    public GuiMcplusSyncReceive(GuiScreen parent) {
        this.parent = parent;
    }

    @Override
    public void initGui() {
        McplusWorldSync.Node n = McplusSyncUi.node();
        if (n != null) {
            n.setReceiving(true);
        }
        this.buttonList.clear();
        this.py = Math.max(4, (this.height - H - 54) / 2);
        int y = this.py + H + 6;
        this.buttonList.add(new GuiButton(1, this.width / 2 - 154, y, 150, 20, "Get from a Device"));
        this.buttonList.add(new GuiButton(2, this.width / 2 + 4, y, 150, 20, "Rename This Device"));
        this.buttonList.add(new GuiButton(200, this.width / 2 - 75, y + 24, 150, 20, "Done"));
        ((GuiButton) this.buttonList.get(0)).enabled = n != null;
    }

    @Override
    public void onGuiClosed() {
        // any other screen (the Accept question too) ends receive mode; coming back starts it again
        McplusWorldSync.Node n = McplusSyncUi.node();
        if (n != null) {
            n.setReceiving(false);
        }
    }

    @Override
    public void updateScreen() {
        this.ticks++;
    }

    @Override
    protected void actionPerformed(GuiButton b) {
        if (b.id == 1) {
            this.mc.displayGuiScreen(new GuiMcplusSync(this, null, null));
        } else if (b.id == 2) {
            this.mc.displayGuiScreen(new GuiMcplusSyncRename(this));
        } else if (b.id == 200) {
            this.mc.displayGuiScreen(this.parent);
        }
    }

    @Override
    protected void keyTyped(char c, int key) {
        if (key == 1) {
            this.mc.displayGuiScreen(this.parent);
        }
    }

    @Override
    public void drawScreen(int mx, int my, float partial) {
        McplusConsoleUi.background(this);
        int px = (this.width - W) / 2;
        McplusConsoleUi.panel(px, this.py, W, H);
        McplusWorldSync.Node n = McplusSyncUi.node();
        int cx = this.width / 2;
        this.centre("Receive World", cx, this.py + 10, McplusConsoleUi.TEXT);
        if (n == null) {
            this.centre("World Sync is off (Options > Misc Settings).", cx, this.py + 46, McplusConsoleUi.TEXT);
        } else {
            String dots = "...".substring(0, this.ticks / 10 % 4);
            this.centre("Waiting for a world" + dots, cx, this.py + 30, McplusConsoleUi.TEXT);
            this.drawCenteredString(this.fontRenderer, n.name, cx, this.py + 48, 0xFFFF55);
            this.centre("On your other device, choose a world in", cx, this.py + 68, 0x606060);
            this.centre("Singleplayer, press Send World and pick", cx, this.py + 78, 0x606060);
            this.centre("\"" + n.name + "\". You'll be asked to accept it.", cx, this.py + 88, 0x606060);
        }
        super.drawScreen(mx, my, partial);
    }

    private void centre(String s, int cx, int y, int colour) {
        this.fontRenderer.drawString(s, cx - this.fontRenderer.getStringWidth(s) / 2, y, colour);
    }
}
