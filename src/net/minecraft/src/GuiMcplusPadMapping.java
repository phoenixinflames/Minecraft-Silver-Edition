package net.minecraft.src;

import java.util.List;
import org.lwjgl.input.Mouse;

/**
 * mcplus: Controller > Button Mapping. Each action shows its buttons; click it (or move there with
 * the D-pad and press A), then press a button: a new one is added, one already there is removed.
 * Delete/Backspace while waiting clears them all. Menu controls (A click, B back, D-pad, sticks) are fixed.
 */
public class GuiMcplusPadMapping extends GuiScreen {
    private static final int ROW = 22;
    private final GuiScreen parent;
    private int waiting = -1;
    private long waitStart;
    private float scroll;

    public GuiMcplusPadMapping(GuiScreen parent) {
        this.parent = parent;
    }

    private int top() {
        return 32;
    }

    /** mcplus: the bottom moves up clear of the controller's button prompts. */
    private int lift;

    private int bottom() {
        return this.height - (McplusConsoleUi.lce() ? 54 : 44) - this.lift; // LCE: room for the hint on two lines inside the panel
    }

    private int maxScroll() {
        return Math.max(0, McplusController.ACTIONS.length * ROW - (this.bottom() - this.top()) + 4);
    }

    /** mcplus: the part of a row you click: its button box, or with LCE menus the whole row. */
    private int rowX0() {
        return McplusConsoleUi.lce() ? this.width / 2 - 152 : this.width / 2 + 10;
    }

    private int rowX1() {
        return McplusConsoleUi.lce() ? this.width / 2 + 152 : this.width / 2 + 140;
    }

    @Override
    boolean mcplusLightsItself(int x, int y) {
        return McplusConsoleUi.lce() && y >= this.top() && y < this.bottom(); // LCE rows turn blue when chosen: no outline
    }

    private int rowY(int i) {
        return this.top() + 2 + i * ROW - (int) this.scroll;
    }

    @Override
    public void initGui() {
        this.buttonList.clear();
        this.lift = mcplusPadLift();
        this.buttonList.add(new GuiButton(1, this.width / 2 - 155, this.height - 26 - this.lift, 150, 20, "Reset Buttons"));
        this.buttonList.add(new GuiButton(0, this.width / 2 + 5, this.height - 26 - this.lift, 150, 20, I18n.getString("gui.done")));
    }

    @Override
    protected void actionPerformed(GuiButton b) {
        if (b.id == 0) {
            this.mc.displayGuiScreen(this.parent);
        } else if (b.id == 1) {
            for (int i = 0; i < McplusController.ACTIONS.length; i++) {
                McplusController.setBinding(i, defaultFor(i));
            }
            McplusOptions.save();
        }
    }

    private static int defaultFor(int action) {
        Object v = McplusOptions.defaultValue(McplusController.ACTIONS[action][0]);
        return v instanceof Integer ? (Integer) v : -1;
    }

    private void startWaiting(int i) {
        this.waiting = i;
        this.waitStart = System.currentTimeMillis();
        McplusController.captured = -1;
        McplusController.capturing = true;
    }

    private void stopWaiting() {
        this.waiting = -1;
        McplusController.capturing = false;
        McplusController.captured = -1;
    }

    @Override
    public void updateScreen() {
        if (this.waiting >= 0) {
            if (McplusController.captured >= 0) {
                McplusController.setMask(this.waiting, McplusController.mask(this.waiting) ^ 1 << McplusController.captured);
                McplusOptions.save();
                this.stopWaiting();
            } else if (System.currentTimeMillis() - this.waitStart > 6000L) {
                this.stopWaiting();
            }
        }
    }

    @Override
    public void onGuiClosed() {
        this.stopWaiting();
        McplusOptions.save();
    }

    @Override
    protected void keyTyped(char c, int key) {
        if (this.waiting >= 0) {
            if (key == 211 || key == 14) { // Delete / Backspace: no button
                McplusController.setBinding(this.waiting, -1);
                McplusOptions.save();
            }
            this.stopWaiting();
            return;
        }
        if (key == 1) {
            this.mc.displayGuiScreen(this.parent);
        }
    }

    @Override
    protected void mouseClicked(int x, int y, int button) {
        super.mouseClicked(x, y, button);
        if (this.waiting >= 0 || y < this.top() || y >= this.bottom()) {
            return;
        }
        for (int i = 0; i < McplusController.ACTIONS.length; i++) {
            int ry = this.rowY(i);
            if (x >= this.rowX0() && x < this.rowX1() && y >= ry && y < ry + 20) {
                this.startWaiting(i);
                return;
            }
        }
    }

    @Override
    void mcplusScroll(int notches) {
        this.scroll = Math.max(0, Math.min(this.maxScroll(), this.scroll - notches * ROW));
    }

    @Override
    void mcplusNavTargets(List<int[]> targets) {
        // rows in view, plus the next one past each edge so the D-pad can scroll on to it
        for (int i = 0; i < McplusController.ACTIONS.length; i++) {
            int ry = this.rowY(i);
            if (ry + 20 + ROW > this.top() && ry - ROW < this.bottom()) {
                targets.add(new int[] {(this.rowX0() + this.rowX1()) / 2, ry + 10, this.rowX0(), ry, this.rowX1() - this.rowX0(), 20, 2});
            }
        }
    }

    @Override
    int mcplusReveal(int y, int h) {
        float d = mcplusRevealDelta(y, h, this.top(), this.bottom());
        float old = this.scroll;
        this.scroll = Math.max(0, Math.min(this.maxScroll(), this.scroll + d));
        return (int) this.scroll - (int) old;
    }

    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        int w = Mouse.getEventDWheel();
        if (w != 0) {
            this.mcplusScroll(Integer.signum(w));
        }
    }

    @Override
    public void drawScreen(int mx, int my, float partial) {
        this.drawDefaultBackground();
        boolean lce = McplusConsoleUi.lce(); // mcplus: Menu Style LCE: a console panel with dark text
        String pad = McplusController.padName();
        String padText = pad == null ? "No controller connected" : pad;
        if (lce) {
            McplusConsoleUi.panel(this.width / 2 - 160, 4, 320, this.bottom() + 26 - 4);
            McplusConsoleUi.centred(this.fontRenderer, "Button Mapping", this.width / 2 - 160, 320, 12, McplusConsoleUi.TEXT);
            McplusConsoleUi.centred(this.fontRenderer, padText, this.width / 2 - 160, 320, 22, McplusConsoleUi.TEXT_DIM);
        } else {
            this.drawCenteredString(this.fontRenderer, "Button Mapping", this.width / 2, 12, 0xFFFFFF);
            this.drawCenteredString(this.fontRenderer, "§7" + padText, this.width / 2, 22, 0xFFFFFF);
        }
        for (int i = 0; i < McplusController.ACTIONS.length; i++) {
            int ry = this.rowY(i);
            if (ry < this.top() - 2 || ry + 20 > this.bottom() + 2) {
                continue;
            }
            int bx = this.width / 2 + 10;
            if (lce) {
                // LCE: each action is one wide button, its name on the left and its buttons on the right
                boolean lit = this.waiting == i || mx >= this.rowX0() && mx < this.rowX1() && my >= ry && my < ry + 20;
                McplusConsoleUi.buttonRow(this.mc, this.rowX0(), ry, this.rowX1() - this.rowX0(), McplusController.ACTIONS[i][1], lit);
                bx = this.rowX1() - 134;
            } else {
                this.fontRenderer.drawStringWithShadow(McplusController.ACTIONS[i][1], this.width / 2 - 150, ry + 6, 0xFFFFFF);
                boolean hover = mx >= bx && mx < bx + 130 && my >= ry && my < ry + 20;
                drawRect(bx, ry, bx + 130, ry + 20, this.waiting == i ? 0xC0606020 : hover ? 0xA0505050 : 0x80000000);
            }
            int m = McplusController.mask(i);
            int clash = 0;
            for (int j = 0; j < McplusController.ACTIONS.length; j++) {
                if (j != i) {
                    clash |= m & McplusController.mask(j);
                }
            }
            if (this.waiting == i && lce) {
                String s = "Press a button (again to remove)";
                this.fontRenderer.drawStringWithShadow(s, this.rowX1() - 6 - this.fontRenderer.getStringWidth(s), ry + 6, 0xFFFF55);
            } else if (this.waiting == i) {
                this.drawCenteredString(this.fontRenderer, "Press a button (again to remove)", bx + 65, ry + 6, 0xFFFF80);
            } else if (m == 0) {
                this.fontRenderer.drawStringWithShadow("§7None", bx + 6, ry + 6, 0xFFFFFF);
            } else if (Integer.bitCount(m) == 1) {
                int b = Integer.numberOfTrailingZeros(m);
                McplusController.drawButton(this.mc, b, bx + 4, ry + 2, 16);
                this.fontRenderer.drawStringWithShadow(McplusController.buttonName(b), bx + 24, ry + 6, clash != 0 ? 0xFF6060 : 0xFFFFFF);
            } else {
                int x = bx + 4;
                for (int b = 0; b < McplusController.COUNT; b++) {
                    if ((m >> b & 1) != 0) {
                        if ((clash >> b & 1) != 0) {
                            drawRect(x - 1, ry + 1, x + 17, ry + 19, 0xC0C03030);
                        }
                        McplusController.drawButton(this.mc, b, x, ry + 2, 16);
                        x += 20;
                    }
                }
            }
        }
        String hint = this.waiting >= 0 ? "Delete or Backspace: clear all buttons for this action"
            : "Several buttons can do the same thing. In menus: A click, B back, D-pad select, Select: stick jumps";
        if (lce) {
            List<String> lines = this.fontRenderer.listFormattedStringToWidth(hint, 300);
            for (int i = 0; i < lines.size() && i < 2; i++) {
                McplusConsoleUi.centred(this.fontRenderer, lines.get(i), this.width / 2 - 160, 320, this.bottom() + 4 + i * 10, McplusConsoleUi.TEXT_DIM);
            }
        } else {
            this.drawCenteredString(this.fontRenderer, "§7" + hint, this.width / 2, this.bottom() + 4, 0xFFFFFF);
        }
        super.drawScreen(mx, my, partial);
    }
}
