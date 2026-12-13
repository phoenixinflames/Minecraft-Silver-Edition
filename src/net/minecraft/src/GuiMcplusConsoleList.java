package net.minecraft.src;

import java.util.List;
import org.lwjgl.input.Mouse;

/**
 * mcplus: a console-style list menu (same panel and rows as the Players menu): a title, a scrolling list of
 * choices and, under it, what the selected one does. Used by the Commands menu.
 */
public class GuiMcplusConsoleList extends GuiScreen {
    private static final int W = 240;
    private static final int ROW = 22;
    private final GuiScreen parent;
    private final String title;
    private final List<McplusOption> entries;
    private int scroll;
    private int rows;
    private int py;
    private McplusOption hovered;

    public GuiMcplusConsoleList(GuiScreen parent, String title, List<McplusOption> entries) {
        this.parent = parent;
        this.title = title;
        this.entries = entries;
    }

    private int panelH() {
        return 34 + this.rows * ROW + 4 + 24; // the bottom strip shows the selected entry's description
    }

    @Override
    public void initGui() {
        this.buttonList.clear();
        this.rows = Math.max(1, Math.min(this.entries.size(), (this.height - 110) / ROW));
        this.scroll = Math.max(0, Math.min(this.scroll, this.entries.size() - this.rows));
        this.py = Math.max(4, (this.height - this.panelH() - 14) / 2);
        int x = (this.width - W) / 2 + 10;
        for (int i = 0; i < this.rows; i++) {
            this.buttonList.add(new Row(i, x, this.py + 30 + i * ROW, W - 20, this.entries.get(this.scroll + i)));
        }
    }

    @Override
    protected void actionPerformed(GuiButton b) {
        if (b instanceof Row) {
            ((Row) b).opt.click(this.mc, this, 1);
        }
    }

    @Override
    protected void keyTyped(char c, int key) {
        if (key == 1) {
            this.mc.displayGuiScreen(this.parent); // back one list (out of the menu from the first)
            if (this.parent == null) {
                this.mc.setIngameFocus();
            }
        }
    }

    @Override
    void mcplusScroll(int notches) {
        int s = Math.max(0, Math.min(this.entries.size() - this.rows, this.scroll - Integer.signum(notches)));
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
        return this.parent != null; // from the pause menu it stays paused; from its key the game runs on
    }

    @Override
    public void drawDefaultBackground() {
        McplusConsoleUi.background(this);
    }

    @Override
    public void drawScreen(int mx, int my, float partial) {
        this.drawDefaultBackground();
        int px = (this.width - W) / 2;
        int h = this.panelH();
        McplusConsoleUi.panel(px, this.py, W, h);
        this.fontRenderer.drawString(this.title, px + (W - this.fontRenderer.getStringWidth(this.title)) / 2, this.py + 10, McplusConsoleUi.TEXT);
        this.hovered = null;
        super.drawScreen(mx, my, partial);
        if (this.scroll > 0) {
            McplusConsoleUi.arrow(px + W / 2, this.py + 22, -1, McplusConsoleUi.ARROW);
        }
        if (this.scroll + this.rows < this.entries.size()) {
            McplusConsoleUi.arrow(px + W / 2, this.py + 34 + this.rows * ROW - 1, 1, McplusConsoleUi.ARROW);
        }
        if (this.hovered != null) {
            int y = this.py + 34 + this.rows * ROW + 6;
            String[] help = this.hovered.help;
            for (int i = 0; i < Math.min(2, help.length); i++) {
                String line = this.fontRenderer.trimStringToWidth(help[i == 1 ? help.length - 1 : 0], W - 20); // what it is, and what it runs
                this.fontRenderer.drawString(line, px + 10, y + i * 10, McplusConsoleUi.TEXT);
            }
        }
        if (McplusController.inUse()) {
            McplusController.drawPromptsFit(this.mc, this.width / 2, this.py + h + 5, this.width, this.height,
                McplusController.A, "Select", McplusController.B, "Back");
        }
    }

    /** One entry, drawn like a row of the Players menu (an arrow marks one that opens another list). */
    private final class Row extends GuiButton {
        final McplusOption opt;

        Row(int id, int x, int y, int w, McplusOption opt) {
            super(id, x, y, w, ROW - 2, opt.label);
            this.opt = opt;
        }

        @Override
        public void drawButton(Minecraft mc, int mx, int my) {
            if (!this.drawButton) {
                return;
            }
            boolean over = McplusConsoleUi.row(this, mx, my);
            if (over) {
                GuiMcplusConsoleList.this.hovered = this.opt;
            }
            mc.fontRenderer.drawStringWithShadow(this.opt.text(mc), this.xPosition + 8, this.yPosition + 6, over ? McplusConsoleUi.NAME_LIT : 0xFFFFFF);
            if (this.opt.pageOpen != null) {
                mc.fontRenderer.drawStringWithShadow(">", this.xPosition + this.width - 12, this.yPosition + 6, 0xFFE0B020);
            }
        }
    }
}
