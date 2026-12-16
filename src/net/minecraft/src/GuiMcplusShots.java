package net.minecraft.src;

import java.io.File;
import java.util.List;
import org.lwjgl.Sys;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

/**
 * mcplus: Screenshots, from the title screen: every picture in the screenshots folder in a grid, newest first, each a
 * small copy with its name under it. Menu Style Java looks like the world list (dirt, a dark list area, buttons along
 * the bottom); Menu Style LCE puts the grid in a console window. Choosing a picture opens it (GuiMcplusShotView).
 * Controller: D-pad/left stick choose, A open, X delete, Y rename, B back.
 */
public class GuiMcplusShots extends GuiScreen {
    private static final int GAP = 6;
    private static final int NAME_H = 14;
    private final GuiScreen parent;
    private List<File> files;
    /** The chosen picture (-1: none). Kept between visits so coming back from a picture leaves it chosen. */
    static int chosen = -1;
    /** Self-test: the LCE look with a world open. */
    static boolean forceLce;
    private float scroll;
    private float scrollTarget;
    private long lastNanos;
    private boolean lce;
    private int left, right, top, bottom;
    private int cols, cellW, cellH;
    private GuiButton open, rename, delete;
    private String message;
    private long messageAt;
    /** The picture under the mouse last frame (-1: none), so a click opens what was drawn as pointed at. */
    private int hover = -1;
    /** The keyboard or a right-click chose last (the chosen picture is lit even with the mouse elsewhere). */
    private boolean keyNav;
    /** Controller: which of the buttons below is chosen (-1: a picture is). */
    private int btn = -1;
    private boolean draggingBar;
    /** Laid out for a controller (room for the prompts above the buttons). */
    private boolean padLayout;
    private int lastMx = -1, lastMy = -1;
    private static final int BAR_W = 12;
    private static final int KNOB_H = 15;

    public GuiMcplusShots(GuiScreen parent) {
        this.parent = parent;
    }

    @Override
    public void initGui() {
        this.buttonList.clear();
        this.files = McplusShots.list(this.mc);
        this.lce = McplusConsoleUi.lce() && (this.mc.theWorld == null || forceLce);
        this.layout(McplusController.padInUse());
        int bx = this.width / 2 - 154;
        int by = this.height - 52;
        this.buttonList.add(this.open = new GuiButton(1, bx, by, 100, 20, "View"));
        this.buttonList.add(this.rename = new GuiButton(2, bx + 104, by, 100, 20, "Rename"));
        this.buttonList.add(this.delete = new GuiButton(3, bx + 208, by, 100, 20, "Delete"));
        this.buttonList.add(new GuiButton(4, bx, by + 24, 150, 20, "Open Folder"));
        this.buttonList.add(new GuiButton(5, bx + 158, by + 24, 150, 20, I18n.getString("gui.done")));
        chosen = Math.max(-1, Math.min(chosen, this.files.size() - 1));
        if (chosen < 0 && !this.files.isEmpty() && McplusController.padInUse()) {
            chosen = 0;
        }
        this.reveal(false);
        this.scroll = this.scrollTarget;
    }

    /** Sizes the grid; with a controller it leaves a line above the buttons for the prompts. */
    private void layout(boolean pad) {
        this.padLayout = pad;
        int room = 0; // the same size with a controller: its prompts sit at the bottom beside the buttons
        if (this.lce) {
            // the window: the grid, then the scroll bar on its right, the whole centred
            int half = Math.min(this.width / 2 - 26, 230);
            this.left = this.width / 2 - half - 6;
            this.right = this.width / 2 + half - 6;
            this.top = 36;
            this.bottom = this.height - 66 - room;
        } else {
            this.left = Math.max(8, this.width / 2 - 260);
            this.right = this.width - this.left;
            this.top = 32;
            this.bottom = this.height - 64 - room;
        }
        int w = this.right - this.left - GAP;
        this.cols = Math.max(2, Math.min(6, w / 110));
        this.cellW = w / this.cols;
        this.cellH = (this.cellW - GAP) * 9 / 16 + NAME_H + GAP;
    }

    /** The scroll bar: x, width, and the knob's height. */
    private int barX() {
        return this.lce ? this.right + 4 : this.right + 2;
    }

    private int barW() {
        return this.lce ? BAR_W : 6;
    }

    private int knobH() {
        int h = this.bottom - this.top;
        return this.lce ? KNOB_H : Math.max(16, (int) (h * (float) h / (h + this.maxScroll())));
    }

    /** The list was changed elsewhere (a picture renamed, copied or deleted): read the folder again. */
    void reload(File keep) {
        this.files = McplusShots.list(this.mc);
        if (keep != null) {
            chosen = this.files.indexOf(keep);
        }
        chosen = Math.max(-1, Math.min(chosen, this.files.size() - 1));
    }

    /** The viewer moved to another picture: it's the chosen one here too. */
    void choose(int i) {
        chosen = i;
        this.reveal(false);
    }

    /** Self-test: the controller's chosen button (-1: a picture). */
    int padButton() {
        return this.btn;
    }

    /** Self-test: how far the grid is scrolled. */
    float scrollNow() {
        return this.scroll;
    }

    List<File> files() {
        return this.files;
    }

    void say(String m) {
        this.message = m;
        this.messageAt = System.currentTimeMillis();
    }

    private File current() {
        return chosen >= 0 && chosen < this.files.size() ? this.files.get(chosen) : null;
    }

    private int rows() {
        return (this.files.size() + this.cols - 1) / this.cols;
    }

    private float maxScroll() {
        return Math.max(0, this.rows() * this.cellH + GAP - (this.bottom - this.top));
    }

    /** Scrolls the chosen picture into view. */
    private void reveal(boolean smooth) {
        if (chosen < 0) {
            return;
        }
        int y = chosen / this.cols * this.cellH;
        if (y < this.scrollTarget) {
            this.scrollTarget = y;
        } else if (y + this.cellH + GAP > this.scrollTarget + (this.bottom - this.top)) {
            this.scrollTarget = y + this.cellH + GAP - (this.bottom - this.top);
        }
        this.scrollTarget = Math.max(0.0F, Math.min(this.scrollTarget, this.maxScroll()));
        if (!smooth) {
            this.scroll = this.scrollTarget;
        }
    }

    /** The picture at screen position (x, y), or -1. */
    private int at(int x, int y) {
        if (x < this.left + GAP || x >= this.right || y < this.top || y >= this.bottom) {
            return -1;
        }
        int c = (x - this.left - GAP) / this.cellW;
        int r = (int) ((y - this.top - GAP + this.scroll) / this.cellH);
        if (c >= this.cols || y - this.top - GAP + this.scroll < 0) {
            return -1;
        }
        int i = r * this.cols + c;
        return i < this.files.size() ? i : -1;
    }

    private void view() {
        if (this.current() != null) {
            this.mc.displayGuiScreen(new GuiMcplusShotView(this, chosen));
        }
    }

    void askDelete() {
        File f = this.current();
        if (f != null) {
            this.mc.displayGuiScreen(new GuiYesNo(this, "Delete this screenshot?", "\"" + McplusShots.base(f) + "\" will be moved to the Recycle Bin.",
                "Delete", I18n.getString("gui.cancel"), 0));
        }
    }

    @Override
    public void confirmClicked(boolean yes, int id) {
        File f = this.current();
        if (yes && f != null) {
            if (McplusShots.recycle(f)) {
                this.reload(null);
                this.say("Moved to the Recycle Bin");
            } else {
                this.say("Couldn't delete it");
            }
        }
        this.mc.displayGuiScreen(this);
    }

    private void askRename() {
        File f = this.current();
        if (f != null) {
            this.mc.displayGuiScreen(new GuiMcplusShotRename(this, f));
        }
    }

    /** From the rename box: the new name was used. */
    void renamed(File to) {
        this.reload(to);
        if (to == null) {
            this.say("Couldn't rename it");
        }
    }

    @Override
    protected void actionPerformed(GuiButton b) {
        switch (b.id) {
            case 1:
                this.view();
                break;
            case 2:
                this.askRename();
                break;
            case 3:
                this.askDelete();
                break;
            case 4:
                File d = McplusShots.dir(this.mc);
                d.mkdirs();
                Sys.openURL("file://" + d.getAbsolutePath());
                break;
            case 5:
                this.back();
                break;
        }
    }

    private void back() {
        McplusShots.freeAll();
        this.mc.displayGuiScreen(this.parent);
    }

    /** Controller: the buttons as a grid (View, Rename, Delete over Open Folder, Done). */
    private static final int[][] BTN_MOVE = {
        // left, right, up, down (the D-pad stays on the buttons; the left stick chooses pictures)
        {-1, 1, -1, 3}, {0, 2, -1, 3}, {1, -1, -1, 4}, {-1, 4, 0, -1}, {3, -1, 2, -1}};

    private void moveButtons(int dc, int dr) {
        int[] m = BTN_MOVE[this.btn];
        int to = dc < 0 ? m[0] : dc > 0 ? m[1] : dr < 0 ? m[2] : m[3];
        if (to == -2) {
            this.btn = -1;
            if (chosen < 0 && !this.files.isEmpty()) {
                chosen = Math.max(0, this.files.size() - 1);
            }
            this.reveal(true);
        } else if (to >= 0) {
            this.btn = to;
        } else {
            return;
        }
        McplusUiSound.focus(this.mc);
    }

    /** The D-pad: the buttons below (from a picture it goes to the first button that can be used). */
    private void dpad(int dc, int dr) {
        if (this.btn < 0) {
            this.btn = this.current() != null ? 0 : 3;
            McplusUiSound.focus(this.mc);
            return;
        }
        this.moveButtons(dc, dr);
    }

    @Override
    boolean mcplusOwnSticks() {
        return true; // the left stick chooses pictures, the D-pad buttons
    }

    private void move(int dc, int dr) {
        if (this.btn >= 0) {
            this.moveButtons(dc, dr);
            return;
        }
        if (this.files.isEmpty()) {
            return;
        }
        if (chosen >= 0 && !this.shown(chosen)) {
            chosen = this.firstShown(); // scrolled away with the stick: start from what's on screen
            McplusUiSound.focus(this.mc);
            return;
        }
        if (chosen < 0) {
            chosen = 0;
        } else {
            int c = chosen % this.cols + dc;
            int r = chosen / this.cols + dr;
            if (c < 0 || c >= this.cols || r < 0) {
                return;
            }
            int i = r * this.cols + c;
            if (dr > 0 && r >= this.rows()) {
                return;
            }
            if (i >= this.files.size()) {
                if (dr <= 0) {
                    return;
                }
                i = this.files.size() - 1; // down into a short last row: its last picture
            }
            chosen = i;
        }
        McplusUiSound.focus(this.mc);
        this.reveal(true);
    }

    /** Is picture i (at least half) on screen? */
    private boolean shown(int i) {
        int y = i / this.cols * this.cellH;
        return y + this.cellH / 2 >= this.scroll && y + this.cellH / 2 <= this.scroll + (this.bottom - this.top);
    }

    private int firstShown() {
        int r = (int) Math.ceil(Math.max(0.0F, this.scroll - this.cellH / 2) / this.cellH);
        return Math.min(this.files.size() - 1, r * this.cols);
    }

    @Override
    protected void keyTyped(char c, int key) {
        if (key == Keyboard.KEY_LEFT || key == Keyboard.KEY_RIGHT || key == Keyboard.KEY_UP || key == Keyboard.KEY_DOWN) {
            this.keyNav = true;
            this.btn = -1;
        }
        if (key == Keyboard.KEY_ESCAPE) {
            this.back();
        } else if (key == Keyboard.KEY_LEFT) {
            this.move(-1, 0);
        } else if (key == Keyboard.KEY_RIGHT) {
            this.move(1, 0);
        } else if (key == Keyboard.KEY_UP) {
            this.move(0, -1);
        } else if (key == Keyboard.KEY_DOWN) {
            this.move(0, 1);
        } else if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) {
            this.view();
        } else if (key == Keyboard.KEY_DELETE) {
            this.askDelete();
        } else if (key == Keyboard.KEY_F2) {
            this.askRename();
        }
    }

    @Override
    protected void mouseClicked(int x, int y, int button) {
        super.mouseClicked(x, y, button);
        int i = this.at(x, y);
        if (i >= 0 && button == 0 && !GuiScreen.mcplusPadClicking) {
            chosen = i;
            McplusUiSound.press(this.mc);
            this.view(); // choosing a picture opens it
        } else if (i >= 0 && button == 1) {
            chosen = i;
            this.keyNav = true;
            McplusUiSound.focus(this.mc);
        } else if (button == 0 && this.maxScroll() > 0 && x >= this.barX() - 2 && x < this.barX() + this.barW() + 2 && y >= this.top && y < this.bottom) {
            this.draggingBar = true; // the scroll bar: drag it (a click jumps it there)
        }
    }

    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        int w = Mouse.getEventDWheel();
        if (w != 0) {
            this.scrollTarget = Math.max(0.0F, Math.min(this.scrollTarget - Integer.signum(w) * this.cellH * 0.6F, this.maxScroll()));
        }
    }

    // ---- controller ----

    @Override
    boolean mcplusOverlay() {
        return true; // the grid is chosen with the D-pad here (no cursor, no outline)
    }

    @Override
    boolean mcplusPadButton(int button) {
        switch (button) {
            case McplusController.UP:
                this.dpad(0, -1);
                return true;
            case McplusController.DOWN:
                this.dpad(0, 1);
                return true;
            case McplusController.LEFT:
                this.dpad(-1, 0);
                return true;
            case McplusController.RIGHT:
                this.dpad(1, 0);
                return true;
            case McplusController.A:
                if (this.btn >= 0) {
                    GuiButton b = (GuiButton) this.buttonList.get(this.btn);
                    if (b.enabled) {
                        McplusUiSound.press(this.mc);
                        this.actionPerformed(b);
                    }
                    return true;
                }
                if (this.current() != null) {
                    McplusUiSound.press(this.mc);
                    this.view();
                }
                return true;
            case McplusController.X:
                if (this.current() != null) {
                    McplusUiSound.press(this.mc);
                    this.askDelete();
                }
                return true;
            case McplusController.Y:
                if (this.current() != null) {
                    McplusUiSound.press(this.mc);
                    this.askRename();
                }
                return true;
            case McplusController.B:
                McplusUiSound.back(this.mc);
                this.back();
                return true;
        }
        return false;
    }

    @Override
    boolean mcplusOwnsBottom() {
        return true;
    }

    @Override
    boolean mcplusPadCursor() {
        return false; // no pointer here (so no Free/Lock Cursor prompt)
    }

    @Override
    int mcplusPromptUp() {
        return 22; // at the bottom, level with the lower buttons (left and right of them)
    }

    @Override
    Object[] mcplusPrompts() {
        if (this.files.isEmpty()) {
            return new Object[] {McplusController.B, "Back"};
        }
        return new Object[] {McplusController.A, "Select", McplusController.B, "Back", McplusController.X, "Delete", McplusController.Y, "Rename"};
    }

    // ---- drawing ----

    @Override
    public void updateScreen() {
        boolean any = this.current() != null;
        // View is only for the controller (the mouse opens a picture by clicking it): Rename and Delete fill its room
        boolean pad = McplusController.padInUse();
        int bx = this.width / 2 - 154;
        this.open.drawButton = pad;
        this.rename.xPosition = pad ? bx + 104 : bx;
        this.delete.xPosition = pad ? bx + 208 : bx + 158;
        this.rename.width = this.delete.width = pad ? 100 : 150;
        this.open.enabled = any;
        this.rename.enabled = any;
        this.delete.enabled = any;
    }

    /** Dirt like the world list's, tinted (0x202020 for the list area). */
    private void dirt(int x0, int y0, int x1, int y1, int tint, float off) {
        Tessellator t = Tessellator.instance;
        this.mc.getTextureManager().bindTexture(Gui.optionsBackground);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        float s = 32.0F;
        t.startDrawingQuads();
        t.setColorOpaque_I(tint);
        t.addVertexWithUV(x0, y1, 0.0, x0 / s, (y1 + off) / s);
        t.addVertexWithUV(x1, y1, 0.0, x1 / s, (y1 + off) / s);
        t.addVertexWithUV(x1, y0, 0.0, x1 / s, (y0 + off) / s);
        t.addVertexWithUV(x0, y0, 0.0, x0 / s, (y0 + off) / s);
        t.draw();
    }

    @Override
    public void drawScreen(int mx, int my, float partial) {
        McplusShots.trim();
        long now = System.nanoTime();
        float dt = this.lastNanos == 0L ? 0.016F : Math.min(0.1F, (now - this.lastNanos) / 1.0E9F);
        this.lastNanos = now;
        this.scrollTarget = Math.max(0.0F, Math.min(this.scrollTarget, this.maxScroll()));
        this.scroll += (this.scrollTarget - this.scroll) * (1.0F - (float) Math.exp(-dt * 16.0F));
        if (Math.abs(this.scrollTarget - this.scroll) < 0.3F) {
            this.scroll = this.scrollTarget;
        }
        boolean padNow = McplusController.padInUse();
        if (padNow != this.padLayout) {
            this.layout(padNow);
        }
        if (McplusController.inUse()) {
            int step = McplusController.stickStep();
            if (step >= 0) {
                this.btn = -1; // the stick: back to the pictures
                this.move(step == McplusController.LEFT ? -1 : step == McplusController.RIGHT ? 1 : 0,
                    step == McplusController.UP ? -1 : step == McplusController.DOWN ? 1 : 0);
            }
        }
        if (padNow) {
            float ry = McplusController.rightY();
            if (ry != 0.0F) {
                this.scrollTarget = Math.max(0.0F, Math.min(this.scrollTarget + ry * Math.abs(ry) * 700.0F * dt, this.maxScroll()));
            }
        } else {
            this.btn = -1;
        }
        if (this.draggingBar) {
            if (Mouse.isButtonDown(0)) {
                int h = this.bottom - this.top - this.knobH();
                float frac = (my - this.top - this.knobH() / 2.0F) / Math.max(1, h);
                this.scrollTarget = Math.max(0.0F, Math.min(1.0F, frac)) * this.maxScroll();
                this.scroll = this.scrollTarget;
            } else {
                this.draggingBar = false;
            }
        }
        String title = "Screenshot Gallery";
        if (this.lce) {
            this.drawDefaultBackground();
            McplusConsoleUi.panel(this.left - 10, this.top - 26, this.right - this.left + 32, this.bottom - this.top + 36);
            McplusConsoleUi.slot(this.left - 1, this.top - 1, this.right - this.left + 2, this.bottom - this.top + 2, McplusConsoleUi.SLOT);
            this.fontRenderer.drawString(title, this.width / 2 - this.fontRenderer.getStringWidth(title) / 2, this.top - 17, McplusConsoleUi.TEXT);
        } else {
            this.dirt(0, 0, this.width, this.height, 0x404040, 0.0F);
            this.dirt(0, this.top, this.width, this.bottom, 0x202020, this.scroll);
            this.drawCenteredString(this.fontRenderer, title, this.width / 2, 16, 0xFFFFFF);
        }

        boolean pad = McplusController.padInUse();
        this.hover = pad || this.draggingBar ? -1 : this.at(mx, my);
        if (this.hover >= 0 && (mx != this.lastMx || my != this.lastMy)) {
            this.keyNav = false; // the mouse chooses again
        }
        this.lastMx = mx;
        this.lastMy = my;
        ScaledResolution sr = new ScaledResolution(this.mc.gameSettings, this.mc.displayWidth, this.mc.displayHeight);
        double f = sr.mcplusScale();
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        GL11.glScissor(0, McplusGuiSS.px((int) (this.mc.displayHeight - this.bottom * f)), McplusGuiSS.px(this.mc.displayWidth),
            McplusGuiSS.px((int) ((this.bottom - this.top) * f)));
        int first = Math.max(0, (int) (this.scroll / this.cellH) * this.cols);
        for (int i = first; i < this.files.size(); i++) {
            int x = this.left + GAP + i % this.cols * this.cellW;
            int y = this.top + GAP + i / this.cols * this.cellH - Math.round(this.scroll);
            if (y > this.bottom) {
                break;
            }
            this.cell(i, x, y, i == chosen && this.btn < 0 && (pad || this.keyNav && this.hover < 0) || i == this.hover);
        }
        GL11.glDisable(GL11.GL_SCISSOR_TEST);
        if (!this.lce) {
            // the world list's shadows at the list's top and bottom edges
            this.drawGradientRect(0, this.top, this.width, this.top + 4, 0xFF000000, 0x00000000);
            this.drawGradientRect(0, this.bottom - 4, this.width, this.bottom, 0x00000000, 0xFF000000);
        }
        if (this.files.isEmpty()) {
            String s = "No screenshots yet. Press F2 in game (or use Isometric Screenshot in the pause menu).";
            int c = this.lce ? McplusConsoleUi.NAME : 0x808080;
            this.drawCenteredString(this.fontRenderer, s, this.width / 2, (this.top + this.bottom) / 2 - 4, c);
        }
        this.bar();
        if (pad && this.btn >= 0) {
            // the controller's chosen button lights up like the mouse were on it
            GuiButton b = (GuiButton) this.buttonList.get(this.btn);
            mx = b.xPosition + b.width / 2;
            my = b.yPosition + b.height / 2;
        } else if (pad) {
            mx = -1;
            my = -1;
        }
        super.drawScreen(mx, my, partial);
        String m = McplusScreenshotClip.take();
        if (m != null) {
            this.say(EnumChatFormatting.func_110646_a(m));
        }
        if (this.message != null) {
            long age = System.currentTimeMillis() - this.messageAt;
            if (age < 2500L) {
                int a = age > 2000L ? (int) (255 * (2500L - age) / 500L) : 255;
                if (a > 8) {
                    this.drawCenteredString(this.fontRenderer, this.message, this.width / 2, this.bottom + 4, 0xFFFFFF | a << 24);
                }
            }
        }
    }

    /** The scroll bar. LCE: like the creative menu's (a sunken track, a raised knob, yellow arrows where there's more). */
    private void bar() {
        float max = this.maxScroll();
        int h = this.bottom - this.top;
        int bx = this.barX();
        if (this.lce) {
            McplusConsoleUi.slot(bx, this.top, BAR_W, h, 0xFF8B8B8B);
            if (max <= 0) {
                return;
            }
            int ky = this.top + Math.round((h - KNOB_H) * this.scroll / max);
            McplusConsoleUi.panel(bx, ky, BAR_W, KNOB_H);
            if (this.scroll > 0.5F) {
                McplusConsoleUi.arrow(bx + 6, this.top - 6, -1, McplusConsoleUi.ARROW);
            }
            if (this.scroll < max - 0.5F) {
                McplusConsoleUi.arrow(bx + 6, this.bottom + 2, 1, McplusConsoleUi.ARROW);
            }
            return;
        }
        if (max <= 0) {
            return;
        }
        // Java: the world list's bar (black track, grey knob with a light edge)
        int kh = this.knobH();
        int ky = this.top + Math.round((h - kh) * this.scroll / max);
        drawRect(bx, this.top, bx + 6, this.bottom, 0xFF000000);
        drawRect(bx, ky, bx + 6, ky + kh, 0xFF808080);
        drawRect(bx, ky, bx + 5, ky + kh - 1, 0xFFC0C0C0);
    }

    /** One picture: its small copy and its name under it; lit when chosen or pointed at. */
    private void cell(int i, int x, int y, boolean lit) {
        File f = this.files.get(i);
        int w = this.cellW - GAP;
        int h = w * 9 / 16;
        if (lit) {
            if (this.lce) {
                GuiSlot.mcplusButton(this.mc, x - 3, y - 3, w + 6, h + NAME_H + 4, true);
            } else {
                drawRect(x - 2, y - 2, x + w + 2, y + h + NAME_H + 1, 0xFF808080);
                drawRect(x - 1, y - 1, x + w + 1, y + h + NAME_H, 0xFF000000);
            }
        }
        drawRect(x, y, x + w, y + h, 0xFF000000);
        McplusShots.Pic p = McplusShots.get(f, McplusShots.THUMB);
        if (McplusShots.bind(p)) {
            fit(p, x, y, w, h);
        } else {
            String s = p.failed ? "Can't open" : "Loading...";
            this.drawCenteredString(this.fontRenderer, s, x + w / 2, y + h / 2 - 4, 0x707070);
        }
        String name = McplusShots.base(f);
        if (this.fontRenderer.getStringWidth(name) > w - 4) {
            name = this.fontRenderer.trimStringToWidth(name, w - 4 - this.fontRenderer.getStringWidth("...")) + "...";
        }
        int c = lit ? (this.lce ? McplusConsoleUi.NAME_LIT : 0xFFFFFF) : this.lce ? 0xFFFFFF : 0xA0A0A0;
        this.fontRenderer.drawStringWithShadow(name, x + (w - this.fontRenderer.getStringWidth(name)) / 2, y + h + 3, c);
    }

    /** The bound picture fitted inside (x, y, w, h), keeping its shape. */
    static void fit(McplusShots.Pic p, double x, double y, double w, double h) {
        double pw = Math.max(1, p.w), ph = Math.max(1, p.h);
        double k = Math.min(w / pw, h / ph);
        double dw = pw * k, dh = ph * k;
        McplusShots.quad(x + (w - dw) / 2, y + (h - dh) / 2, dw, dh, 0, 0, 1, 1);
    }

    @Override
    public void onGuiClosed() {
        // pictures are freed in back(); opening a picture or the rename box keeps them
    }
}
