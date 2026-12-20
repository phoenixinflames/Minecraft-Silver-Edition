package net.minecraft.src;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

/**
 * mcplus: a two-column options page built from McplusOption entries. Left click cycles forward,
 * right click backwards; hover for a description; scrolls with the mouse wheel when the page is
 * taller than the screen.
 */
public class GuiMcplusOptions extends GuiScreen {
    protected final GuiScreen parent;
    protected final String title;
    protected final List<McplusOption> options;
    private final List<OptButton> optButtons = new ArrayList<OptButton>();
    private float scroll;
    private float scrollTarget;
    private long lastNanos;
    private int hoverX;
    private int hoverY;
    private long hoverSince;

    public GuiMcplusOptions(GuiScreen parent, String title, List<McplusOption> options) {
        this.parent = parent;
        this.title = title;
        this.options = options;
    }

    public GuiMcplusOptions(GuiScreen parent, String title, McplusOption... options) {
        this(parent, title, Arrays.asList(options));
    }

    private int top() {
        return this.search != null ? 56 : 32;
    }

    /** The search box (only on pages that return searchRoots, i.e. the main Options menu). */
    private GuiTextField search;
    /** Text the search box starts with. */
    String mcplusSearchText = "";
    /** What is shown: the page's options, or the search results. */
    private List<McplusOption> shown;
    /** Every setting reachable from searchRoots, found once when the search is first used. */
    private List<McplusOption> searchAll;

    /** The options the search box looks through (with the pages they link to); null for no search box. */
    protected List<McplusOption> searchRoots() {
        return null;
    }

    private int bottom() {
        return this.height - 32 - mcplusPadLift();
    }

    private int contentHeight() {
        return Math.max(1, this.rows) * 24 - 4;
    }

    private int maxScroll() {
        return Math.max(0, this.contentHeight() - (this.bottom() - this.top()) + 4);
    }

    @Override
    public void initGui() {
        Keyboard.enableRepeatEvents(true);
        if (this.searchRoots() != null) {
            String text = this.search == null ? this.mcplusSearchText : this.search.getText();
            this.search = new GuiTextField(this.fontRenderer, this.width / 2 - 100, 28, 200, 20);
            this.search.mcplusBar = true;
            this.search.setMaxStringLength(40);
            this.search.setFocused(true);
            this.search.setText(text);
        }
        this.rebuild();
    }

    private void rebuild() {
        String q = this.search == null ? "" : this.search.getText().trim().toLowerCase();
        this.shown = q.isEmpty() ? this.options : this.searchResults(q);
        this.buttonList.clear();
        this.optButtons.clear();
        for (int i = 0; i < this.shown.size(); i++) {
            OptButton b = new OptButton(i, this.shown.get(i));
            this.optButtons.add(b);
            this.buttonList.add(b);
        }
        this.buttonList.add(this.done = new GuiButton(200, this.width / 2 - 100, this.height - 27, I18n.getString("gui.done")));
        this.layout();
        this.scroll = this.scrollTarget = Math.min(this.scrollTarget, this.maxScroll());
        this.layout();
    }

    private List<McplusOption> searchResults(String q) {
        if (this.searchAll == null) {
            this.searchAll = new ArrayList<McplusOption>();
            this.collect(this.searchRoots(), new HashSet<String>(), 0);
        }
        List<McplusOption> out = new ArrayList<McplusOption>();
        for (McplusOption o : this.searchAll) {
            if (o.label.toLowerCase().contains(q) || o.text(this.mc).toLowerCase().contains(q)) {
                out.add(o);
            }
        }
        return out;
    }

    private void collect(List<McplusOption> list, Set<String> seen, int depth) {
        for (McplusOption o : list) {
            if (seen.add(o.label)) {
                this.searchAll.add(o);
            }
            if (o.searchInside && depth < 4) {
                GuiScreen page = o.pageOpen.apply(this);
                if (page instanceof GuiMcplusOptions) {
                    this.collect(((GuiMcplusOptions) page).options, seen, depth + 1);
                }
            }
        }
    }

    @Override
    protected void keyTyped(char c, int key) {
        if (this.search != null && key != Keyboard.KEY_ESCAPE) {
            String before = this.search.getText();
            this.search.textboxKeyTyped(c, key);
            if (!before.equals(this.search.getText())) {
                this.scroll = this.scrollTarget = 0.0F;
                this.rebuild();
            }
            return;
        }
        super.keyTyped(c, key);
    }

    @Override
    public void updateScreen() {
        super.updateScreen();
        if (this.search != null) {
            this.search.updateCursorCounter();
        }
    }

    /** Sliders take half a row like other settings (vanilla's Options menu) instead of a whole row. */
    protected boolean slidersHalf;
    private GuiButton done;

    /** mcplus: rows used by the buttons (sliders, and labels too long for a half-width button, get a whole row). */
    private int rows;

    private void layout() {
        int areaTop = this.top();
        int areaBottom = this.bottom();
        int n = this.optButtons.size();
        int[] row = new int[n];
        int[] col = new int[n]; // 0 left, 1 right, 2 whole row, 4 one long button per row (Vertical Menus)
        int r = 0;
        int pending = -1; // a half-width entry still waiting for a partner
        boolean vert = McplusOptions.verticalMenus;
        for (int i = 0; i < n; i++) {
            OptButton b = this.optButtons.get(i);
            b.displayString = b.opt.text(this.mc);
            if (vert) {
                row[i] = r++;
                col[i] = 4;
                continue;
            }
            // sliders always: their text changes while dragging and the layout must not jump
            boolean wide = b.opt.wide || b.opt.isSlider() && !this.slidersHalf || !b.opt.isSlider() && this.fontRenderer.getStringWidth(b.displayString) > 140; // a slider's width never depends on its text
            if (pending >= 0 && (b.opt.newRow || wide && i == n - 1)) {
                row[pending] = r++; // alone: a long bar (only before a forced break or a last wide entry like Reset)
                col[pending] = 2;
                pending = -1;
            }
            if (wide) {
                // a waiting half entry stays waiting, so long bars never split a pair and lone ones end up last
                row[i] = r++;
                col[i] = 2;
            } else if (pending >= 0) {
                row[pending] = r;
                col[pending] = 0;
                row[i] = r++;
                col[i] = 1;
                pending = -1;
            } else {
                pending = i;
            }
        }
        if (pending >= 0) {
            row[pending] = r++;
            col[pending] = 2;
        }
        this.rows = r;
        // Done goes right under the options, a little apart (like Save and Quit), and the whole block is centred;
        // a page too tall for the screen scrolls between the title and Done at the bottom
        int floor = this.height - 4 - mcplusPadLift();
        boolean fits = this.contentHeight() + 32 <= floor - areaTop;
        int y0 = fits ? areaTop + (floor - areaTop - this.contentHeight() - 32) / 2
            : areaTop + Math.max(0, (areaBottom - areaTop - this.contentHeight()) / 2);
        if (this.done != null) {
            this.done.yPosition = fits ? y0 + this.contentHeight() + 12 : this.height - 27 - mcplusPadLift();
        }
        for (int i = 0; i < n; i++) {
            OptButton b = this.optButtons.get(i);
            int k = col[i];
            if (k == 4) {
                // long button like the pause menu (text that does not fit is drawn smaller)
                b.width = 200;
                b.xPosition = this.width / 2 - 100;
            } else {
                b.width = k == 2 ? 310 : 150;
                b.xPosition = this.width / 2 - 155 + (k == 1 ? 160 : 0);
            }
            b.yPosition = y0 + row[i] * 24 - Math.round(this.scroll);
            b.drawButton = b.yPosition >= areaTop - 2 && b.yPosition + 20 <= areaBottom + 2;
        }
    }

    @Override
    protected void actionPerformed(GuiButton b) {
        if (!b.enabled) {
            return;
        }
        if (b.id == 200) {
            this.mc.gameSettings.saveOptions();
            this.mc.displayGuiScreen(this.parent);
            return;
        }
        if (b instanceof OptButton && !((OptButton) b).opt.isSlider()) {
            this.clickOption(((OptButton) b).opt, isShiftKeyDown() ? -1 : 1); // shift-click goes backwards
        }
    }

    private void clickOption(McplusOption opt, int dir) {
        int guiScale = this.mc.gameSettings.guiScale;
        opt.click(this.mc, this, dir);
        if (this.mc.currentScreen != this) {
            return; // opened a sub-page
        }
        if (this.mc.gameSettings.guiScale != guiScale) {
            ScaledResolution sr = new ScaledResolution(this.mc.gameSettings, this.mc.displayWidth, this.mc.displayHeight);
            this.setWorldAndResolution(this.mc, sr.getScaledWidth(), sr.getScaledHeight());
        }
    }

    /** mcplus: the option whose info panel is open (controller X), or null. */
    private OptButton info;
    private int lastMx, lastMy;

    private OptButton hovered() {
        for (OptButton b : this.optButtons) {
            if (b.drawButton && this.lastMx >= b.xPosition && this.lastMy >= b.yPosition && this.lastMx < b.xPosition + b.width && this.lastMy < b.yPosition + 20) {
                return b;
            }
        }
        return null;
    }

    @Override
    boolean mcplusOverlay() {
        return this.info != null;
    }

    @Override
    Object[] mcplusPrompts() {
        if (this.info != null) {
            return new Object[] {McplusController.B, "Close"};
        }
        OptButton h = this.hovered();
        return h != null && h.opt.help.length > 0
            ? new Object[] {McplusController.A, "Select", McplusController.B, "Back", McplusController.X, "Info"}
            : new Object[] {McplusController.A, "Select", McplusController.B, "Back"};
    }

    @Override
    boolean mcplusPadButton(int button) {
        if (this.info != null) {
            if (button == McplusController.A || button == McplusController.B || button == McplusController.X) {
                this.info = null;
                McplusUiSound.back(this.mc);
            }
            return true;
        }
        if (button == McplusController.X) {
            OptButton h = this.hovered();
            if (h != null && h.opt.help.length > 0) {
                this.info = h;
                McplusUiSound.press(this.mc);
            }
            return true; // (Y = shift-click still steps an option backwards)
        }
        return false;
    }

    /** The option's full description in a large panel over the menu (controller X). */
    private void drawInfo() {
        int w = Math.min(300, this.width - 40);
        List<String> lines = new ArrayList<String>();
        for (String h : this.info.opt.help) {
            lines.addAll(this.fontRenderer.listFormattedStringToWidth(h, w - 24));
        }
        int h = 40 + lines.size() * 11;
        int x0 = (this.width - w) / 2;
        int y0 = Math.max(4, (this.height - h) / 2 - 8);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glPushMatrix();
        GL11.glTranslatef(0.0F, 0.0F, 450.0F);
        drawRect(0, 0, this.width, this.height, 0xA0000000);
        drawRect(x0 - 1, y0 - 1, x0 + w + 1, y0 + h + 1, 0xFF5028A0);
        drawRect(x0, y0, x0 + w, y0 + h, 0xF0100010);
        this.drawCenteredString(this.fontRenderer, this.info.opt.label, this.width / 2, y0 + 10, 0xFFFFFF);
        drawRect(x0 + 12, y0 + 23, x0 + w - 12, y0 + 24, 0x605028A0);
        int y = y0 + 30;
        for (String l : lines) {
            this.fontRenderer.drawStringWithShadow(l, x0 + 12, y, 0xD0D0D0);
            y += 11;
        }
        GL11.glPopMatrix();
        GL11.glEnable(GL11.GL_DEPTH_TEST);
    }

    @Override
    protected void mouseClicked(int x, int y, int button) {
        if (this.info != null) {
            this.info = null; // any click closes the info panel
            return;
        }
        if (this.search != null) {
            this.search.mouseClicked(x, y, button);
            this.search.setFocused(true); // always typing into it: the page has no other keys
        }
        if (button == 1) {
            for (OptButton b : this.optButtons) {
                if (b.drawButton && !b.opt.isSlider() && b.mousePressed(this.mc, x, y)) {
                    this.mc.sndManager.playSoundFX("random.click", 1.0F, 1.0F);
                    this.clickOption(b.opt, -1);
                    return;
                }
            }
        }
        super.mouseClicked(x, y, button);
    }

    @Override
    void mcplusScroll(int notches) {
        this.scrollTarget = Math.max(0, Math.min(this.maxScroll(), this.scrollTarget - notches * 24));
    }

    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) {
            this.scrollTarget = Math.max(0, Math.min(this.maxScroll(), this.scrollTarget - Integer.signum(wheel) * 24));
        }
    }

    @Override
    public void drawScreen(int mx, int my, float partial) {
        long now = System.nanoTime();
        float dt = this.lastNanos == 0 ? 0.0F : (now - this.lastNanos) / 1.0E9F;
        this.lastNanos = now;
        this.scroll += (this.scrollTarget - this.scroll) * (1.0F - (float) Math.exp(-dt * 16.0F));
        if (Math.abs(this.scrollTarget - this.scroll) < 0.5F) {
            this.scroll = this.scrollTarget;
        }
        this.layout();
        this.drawDefaultBackground();
        this.drawCenteredString(this.fontRenderer, this.title, this.width / 2, this.search != null ? 12 : 15, 0xFFFFFF);
        if (this.search != null) {
            this.search.drawTextBox();
            if (this.search.getText().isEmpty()) {
                this.fontRenderer.drawStringWithShadow("Search all settings...", this.width / 2 - 94, 34, 0x707070);
            } else if (this.shown.isEmpty()) {
                this.drawCenteredString(this.fontRenderer, "No settings found", this.width / 2, this.top() + 20, 0xA0A0A0);
            }
        }
        super.drawScreen(mx, my, partial);
        if (this.maxScroll() > 0) {
            int areaTop = this.top();
            int areaH = this.bottom() - areaTop;
            int barH = Math.max(16, areaH * areaH / (this.contentHeight() + 4));
            int barY = areaTop + Math.round((areaH - barH) * this.scroll / this.maxScroll());
            int bx = this.width / 2 + 160;
            drawRect(bx, areaTop, bx + 4, areaTop + areaH, 0x80000000);
            drawRect(bx, barY, bx + 4, barY + barH, 0xFFA0A0A0);
        }
        this.lastMx = mx;
        this.lastMy = my;
        if (this.info != null) {
            this.drawInfo();
            return;
        }
        // tooltip after hovering still for a moment (not with a controller: X shows the info panel instead)
        if (Math.abs(mx - this.hoverX) > 4 || Math.abs(my - this.hoverY) > 4) {
            this.hoverX = mx;
            this.hoverY = my;
            this.hoverSince = System.currentTimeMillis();
        }
        if (System.currentTimeMillis() - this.hoverSince > 600 && !McplusController.padInUse()) {
            for (OptButton b : this.optButtons) {
                if (b.drawButton && mx >= b.xPosition && my >= b.yPosition && mx < b.xPosition + b.width && my < b.yPosition + 20 && b.opt.help.length > 0) {
                    // next to the pointer, like item tooltips
                    List<String> lines = new ArrayList<String>();
                    lines.add(b.opt.label);
                    for (String h : b.opt.help) {
                        lines.addAll(this.fontRenderer.listFormattedStringToWidth("§7" + h, 220));
                    }
                    McplusGui.drawTooltip(this, this.fontRenderer, lines, mx, my, this.width, this.height); // at the pointer
                    break;
                }
            }
        }
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
        McplusOptions.save();
    }

    /** Cycle button or slider for one option. */
    private class OptButton extends GuiButton {
        final McplusOption opt;
        boolean dragging;

        OptButton(int index, McplusOption opt) {
            super(index, 0, 0, 150, 20, "");
            this.opt = opt;
        }

        @Override
        protected int getHoverState(boolean hover) {
            return this.opt.isSlider() ? 0 : super.getHoverState(hover);
        }

        /** Text too long for the button is drawn smaller instead of making the button wider. */
        @Override
        public void drawButton(Minecraft mc, int mx, int my) {
            if (!this.drawButton || mc.fontRenderer.getStringWidth(this.displayString) <= this.width - 8) {
                super.drawButton(mc, mx, my);
                return;
            }
            // the label is blanked while the button is drawn; dragging a slider (mouseDragged, called from inside) must not put it back
            this.blanking = true;
            this.displayString = "";
            super.drawButton(mc, mx, my);
            this.blanking = false;
            this.displayString = this.opt.text(mc);
            String text = this.displayString;
            boolean hover = mx >= this.xPosition && my >= this.yPosition && mx < this.xPosition + this.width && my < this.yPosition + this.height;
            int color = !this.enabled ? 0xA0A0A0 : hover && !this.opt.isSlider() ? 0xFFFFA0 : 0xE0E0E0;
            int tw = mc.fontRenderer.getStringWidth(text);
            float sc = Math.min(1.0F, (this.width - 8) / (float) tw);
            GL11.glPushMatrix();
            GL11.glTranslatef(this.xPosition + this.width / 2.0F, this.yPosition + 10.0F, 0.0F);
            GL11.glScalef(sc, sc, 1.0F);
            mc.fontRenderer.drawStringWithShadow(text, -tw / 2, -4, color);
            GL11.glPopMatrix();
        }

        private void setFromMouse(Minecraft mc, int mx) {
            float v = (float) (mx - (this.xPosition + 4)) / (this.width - 8);
            this.opt.setSlider(mc, Math.max(0.0F, Math.min(1.0F, v)));
            if (!this.blanking) {
                this.displayString = this.opt.text(mc);
            }
        }

        private boolean blanking;

        @Override
        protected void mouseDragged(Minecraft mc, int mx, int my) {
            if (!this.drawButton || !this.opt.isSlider()) {
                return;
            }
            if (this.dragging) {
                this.setFromMouse(mc, mx);
            }
            float v = this.opt.getSlider(mc);
            GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
            this.drawTexturedModalRect(this.xPosition + (int) (v * (this.width - 8)), this.yPosition, 0, 66, 4, 20);
            this.drawTexturedModalRect(this.xPosition + (int) (v * (this.width - 8)) + 4, this.yPosition, 196, 66, 4, 20);
        }

        @Override
        public boolean mousePressed(Minecraft mc, int mx, int my) {
            if (super.mousePressed(mc, mx, my)) {
                if (this.opt.isSlider()) {
                    this.setFromMouse(mc, mx);
                    this.dragging = true;
                }
                return true;
            }
            return false;
        }

        @Override
        float mcplusSliderValue(Minecraft mc) {
            return this.opt.isSlider() ? this.opt.getSlider(mc) : -1.0F;
        }

        @Override
        void mcplusSetSlider(Minecraft mc, float v) {
            this.opt.setSlider(mc, v);
            this.displayString = this.opt.text(mc);
        }

        @Override
        int mcplusSliderSteps() {
            return this.opt.steps;
        }

        @Override
        boolean mcplusSliderSound() {
            return this.opt.soundOnRelease();
        }

        @Override
        void mcplusSliderDone(Minecraft mc) {
            this.opt.sliderReleased(mc);
        }

        @Override
        public void mouseReleased(int mx, int my) {
            if (this.dragging) {
                this.dragging = false;
                this.opt.sliderReleased(GuiMcplusOptions.this.mc);
            }
        }
    }
}
