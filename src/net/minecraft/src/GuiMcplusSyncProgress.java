package net.minecraft.src;

import java.util.List;

/** mcplus: a World Sync transfer in progress (bar, megabytes), then how it went. */
public class GuiMcplusSyncProgress extends GuiScreen {
    private static final int W = 300;
    private final GuiScreen back;
    final McplusWorldSync.Transfer transfer;
    private GuiButton button;
    private int py;

    public GuiMcplusSyncProgress(GuiScreen back, McplusWorldSync.Transfer t) {
        this.back = back;
        this.transfer = t;
    }

    @Override
    public void initGui() {
        this.buttonList.clear();
        this.py = (this.height - 110) / 2;
        this.button = new GuiButton(200, this.width / 2 - 75, this.py + 80, 150, 20, this.transfer.finished ? "Done" : "Cancel");
        this.buttonList.add(this.button);
    }

    @Override
    public void updateScreen() {
        this.button.displayString = this.transfer.finished ? "Done" : "Cancel";
    }

    @Override
    protected void actionPerformed(GuiButton b) {
        if (!this.transfer.finished) {
            this.transfer.cancel();
            return;
        }
        this.mc.displayGuiScreen(this.back); // opening it again lists the world that arrived
    }

    @Override
    protected void keyTyped(char c, int key) {
        if (key == 1) {
            this.actionPerformed(this.button);
        }
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    @Override
    public void drawScreen(int mx, int my, float partial) {
        McplusConsoleUi.background(this);
        McplusWorldSync.Transfer t = this.transfer;
        int px = (this.width - W) / 2;
        McplusConsoleUi.panel(px, this.py, W, 110);
        String title = (t.incoming ? "Getting \"" + t.world + "\" from " : "Sending \"" + t.world + "\" to ") + t.device;
        title = this.fontRenderer.trimStringToWidth(title, W - 20);
        McplusConsoleUi.centred(this.fontRenderer, title, px, W, this.py + 10, McplusConsoleUi.TEXT);
        int bx = px + 20, by = this.py + 30, bw = W - 40;
        McplusConsoleUi.slot(bx, by, bw, 12, 0xFF8B8B8B);
        int fill = t.finished ? (t.ok ? bw - 2 : (int) ((bw - 2) * (t.percent() / 100.0))) : (int) ((bw - 2) * (t.percent() / 100.0));
        drawRect(bx + 1, by + 1, bx + 1 + fill, by + 11, t.finished && !t.ok ? 0xFFB84A4A : 0xFF5DAA4A);
        String status;
        if (t.finished) {
            status = t.ok ? "Done!" : "It didn't work.";
        } else if (t.total > 0 && t.done > 0) {
            status = t.waiting ? t.message : McplusWorldSync.sizeText(t.done) + " of " + McplusWorldSync.sizeText(t.total) + " (" + t.percent() + "%)";
        } else {
            status = t.message.isEmpty() ? "Connecting..." : t.message;
        }
        McplusConsoleUi.centred(this.fontRenderer, status, px, W, by + 17, McplusConsoleUi.TEXT);
        if (t.finished && !t.message.isEmpty()) {
            List<?> l = this.fontRenderer.listFormattedStringToWidth(t.message, W - 24);
            for (int i = 0; i < Math.min(2, l.size()); i++) {
                String s = (String) l.get(i);
                McplusConsoleUi.centred(this.fontRenderer, s, px, W, by + 29 + i * 10, t.ok ? McplusConsoleUi.TEXT : 0x8A2020);
            }
        }
        super.drawScreen(mx, my, partial);
    }
}
