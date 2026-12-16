package net.minecraft.src;

import java.io.File;
import java.util.List;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

/**
 * mcplus: one screenshot, big. Arrow buttons in the bottom corners go to the previous and next picture; between them
 * a row of buttons like the world list's: Copy to Clipboard, Duplicate, Rename, Delete, Back. Scroll (or the
 * triggers) zooms in where the mouse is, dragging (or the right stick) moves round the picture.
 */
public class GuiMcplusShotView extends GuiScreen {
    private static final float MAX_ZOOM = 8.0F;
    private final GuiMcplusShots grid;
    private int index;
    private File file;
    private boolean lce;
    private int ax0, ay0, ax1, ay1;
    private float zoom = 1.0F;
    /** The point of the picture (0..1 across and down) in the middle of the view. */
    private float u = 0.5F, v = 0.5F;
    private boolean dragging;
    /** The prompts start this far in from the screen's sides (just past the arrows). */
    private int gapL;
    private int lastX, lastY;
    private long lastNanos;
    private String message;
    private long messageAt;

    public GuiMcplusShotView(GuiMcplusShots grid, int index) {
        this.grid = grid;
        this.index = index;
    }

    @Override
    public void initGui() {
        this.buttonList.clear();
        this.lce = McplusConsoleUi.lce() && (this.mc.theWorld == null || GuiMcplusShots.forceLce);
        List<File> fs = this.grid.files();
        if (fs.isEmpty()) {
            this.mc.displayGuiScreen(this.grid);
            return;
        }
        this.index = Math.max(0, Math.min(this.index, fs.size() - 1));
        this.file = fs.get(this.index);
        this.ax0 = this.lce ? 14 : 4;
        this.ay0 = this.lce ? 30 : 20;
        this.ax1 = this.width - this.ax0;
        // two rows in the middle (Copy, Duplicate, Rename, Delete over a wide Back), arrows in the bottom corners;
        // the controller's prompts go in the gaps between them, so the picture is the same size either way
        this.ay1 = this.height - 50 - (this.lce ? 14 : 6);
        int by = this.height - 50;
        this.buttonList.add(new GuiButton(1, 6, by + 12, 20, 20, "<"));
        this.buttonList.add(new GuiButton(2, this.width - 26, by + 12, 20, 20, ">"));
        int bw = Math.max(56, Math.min(100, (this.width - 2 * 170 - 12) / 4));
        int x = (this.width - (bw * 4 + 12)) / 2;
        this.gapL = 30;
        String copy = this.fontRenderer.getStringWidth("Copy to Clipboard") + 8 <= bw ? "Copy to Clipboard" : "Copy";
        String[] names = {copy, "Duplicate", "Rename", "Delete"};
        for (int i = 0; i < 4; i++) {
            this.buttonList.add(new GuiButton(10 + i, x + i * (bw + 4), by, bw, 20, names[i]));
        }
        this.buttonList.add(new GuiButton(14, x, by + 24, bw * 4 + 12, 20, "Back"));
        this.arrows();
    }

    private void arrows() {
        int n = this.grid.files().size();
        ((GuiButton) this.buttonList.get(0)).enabled = this.index > 0;
        ((GuiButton) this.buttonList.get(1)).enabled = this.index < n - 1;
    }

    private void go(int dir) {
        List<File> fs = this.grid.files();
        int i = this.index + dir;
        if (i < 0 || i >= fs.size()) {
            return;
        }
        this.show(i);
        McplusUiSound.focus(this.mc);
    }

    private void show(int i) {
        List<File> fs = this.grid.files();
        this.index = i;
        this.file = fs.get(i);
        this.grid.choose(i);
        this.zoom = 1.0F;
        this.u = 0.5F;
        this.v = 0.5F;
        this.arrows();
    }

    void say(String m) {
        this.message = m;
        this.messageAt = System.currentTimeMillis();
    }

    /** After a rename or a delete: find our place in the folder again. */
    private void reload(File keep) {
        this.grid.reload(keep);
        List<File> fs = this.grid.files();
        if (fs.isEmpty()) {
            this.grid.say("No screenshots left");
            this.mc.displayGuiScreen(this.grid);
            return;
        }
        int i = keep != null ? fs.indexOf(keep) : -1;
        this.show(i >= 0 ? i : Math.min(this.index, fs.size() - 1));
    }

    @Override
    protected void actionPerformed(GuiButton b) {
        switch (b.id) {
            case 1:
                this.go(-1);
                break;
            case 2:
                this.go(1);
                break;
            case 10:
                McplusScreenshotClip.copy(this.file);
                break;
            case 11:
                File d = McplusShots.duplicate(this.file);
                if (d != null) {
                    this.grid.reload(this.file);
                    this.index = this.grid.files().indexOf(this.file);
                    this.arrows();
                    this.say("Copied as \"" + McplusShots.base(d) + "\"");
                } else {
                    this.say("Couldn't copy it");
                }
                break;
            case 12:
                this.mc.displayGuiScreen(new GuiMcplusShotRename(this, this.file));
                break;
            case 13:
                this.mc.displayGuiScreen(new GuiYesNo(this, "Delete this screenshot?",
                    "\"" + McplusShots.base(this.file) + "\" will be moved to the Recycle Bin.", "Delete", I18n.getString("gui.cancel"), 0));
                break;
            case 14:
                this.mc.displayGuiScreen(this.grid);
                break;
        }
    }

    @Override
    public void confirmClicked(boolean yes, int id) {
        this.mc.displayGuiScreen(this);
        if (yes) {
            if (McplusShots.recycle(this.file)) {
                this.reload(null);
                this.say("Moved to the Recycle Bin");
                this.grid.say("Moved to the Recycle Bin");
            } else {
                this.say("Couldn't delete it");
            }
        }
    }

    /** From the rename box. */
    void renamed(File to) {
        if (to == null) {
            this.say("Couldn't rename it");
            return;
        }
        this.reload(to);
    }

    @Override
    protected void keyTyped(char c, int key) {
        if (key == Keyboard.KEY_ESCAPE) {
            this.mc.displayGuiScreen(this.grid);
        } else if (key == Keyboard.KEY_LEFT) {
            this.go(-1);
        } else if (key == Keyboard.KEY_RIGHT) {
            this.go(1);
        } else if (key == Keyboard.KEY_DELETE) {
            this.actionPerformed((GuiButton) this.buttonList.get(5));
        } else if (key == Keyboard.KEY_F2) {
            this.actionPerformed((GuiButton) this.buttonList.get(4));
        } else if (key == Keyboard.KEY_C && GuiScreen.isCtrlKeyDown()) {
            this.actionPerformed((GuiButton) this.buttonList.get(2));
        }
    }

    // ---- zoom and moving round ----

    /** The picture's size on screen at zoom 1 (fitted into the view). */
    private float[] fitted() {
        McplusShots.Pic p = McplusShots.get(this.file, McplusShots.THUMB);
        float pw = Math.max(1, p.w), ph = Math.max(1, p.h);
        if (p.w <= 0) {
            pw = 16;
            ph = 9;
        }
        float aw = this.ax1 - this.ax0, ah = this.ay1 - this.ay0;
        float k = Math.min(aw / pw, ah / ph);
        return new float[] {pw * k, ph * k};
    }

    private void clamp() {
        this.zoom = Math.max(1.0F, Math.min(MAX_ZOOM, this.zoom));
        float[] f = this.fitted();
        float dw = f[0] * this.zoom, dh = f[1] * this.zoom;
        float hw = (this.ax1 - this.ax0) / (2.0F * dw), hh = (this.ay1 - this.ay0) / (2.0F * dh);
        this.u = hw >= 0.5F ? 0.5F : Math.max(hw, Math.min(1.0F - hw, this.u));
        this.v = hh >= 0.5F ? 0.5F : Math.max(hh, Math.min(1.0F - hh, this.v));
    }

    /** Zooms by k keeping the picture's point at (x, y) where it is. */
    private void zoomAt(float k, float x, float y) {
        float[] f = this.fitted();
        float cx = (this.ax0 + this.ax1) / 2.0F, cy = (this.ay0 + this.ay1) / 2.0F;
        float dw = f[0] * this.zoom, dh = f[1] * this.zoom;
        float pu = this.u + (x - cx) / dw, pv = this.v + (y - cy) / dh;
        this.zoom = Math.max(1.0F, Math.min(MAX_ZOOM, this.zoom * k));
        dw = f[0] * this.zoom;
        dh = f[1] * this.zoom;
        this.u = pu - (x - cx) / dw;
        this.v = pv - (y - cy) / dh;
        this.clamp();
    }

    private void moveBy(float dx, float dy) {
        float[] f = this.fitted();
        this.u -= dx / (f[0] * this.zoom);
        this.v -= dy / (f[1] * this.zoom);
        this.clamp();
    }

    private boolean inView(int x, int y) {
        return x >= this.ax0 && x < this.ax1 && y >= this.ay0 && y < this.ay1;
    }

    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        int w = Mouse.getEventDWheel();
        if (w != 0) {
            int x = Mouse.getEventX() * this.width / this.mc.displayWidth;
            int y = this.height - Mouse.getEventY() * this.height / this.mc.displayHeight - 1;
            this.zoomAt(w > 0 ? 1.25F : 0.8F, x, y);
        }
    }

    @Override
    protected void mouseClicked(int x, int y, int button) {
        super.mouseClicked(x, y, button);
        if (button == 0 && this.inView(x, y) && !GuiScreen.mcplusPadClicking) {
            this.dragging = true;
            this.lastX = x;
            this.lastY = y;
        }
    }

    @Override
    protected void mouseMovedOrUp(int x, int y, int button) {
        super.mouseMovedOrUp(x, y, button);
        if (button == 0) {
            this.dragging = false;
        }
    }

    // ---- controller ----

    @Override
    boolean mcplusPadButton(int button) {
        switch (button) {
            case McplusController.LB:
                this.go(-1);
                return true;
            case McplusController.RB:
                this.go(1);
                return true;
            case McplusController.B:
                McplusUiSound.back(this.mc);
                this.mc.displayGuiScreen(this.grid);
                return true;
        }
        return false;
    }

    @Override
    void mcplusScroll(int notches) {
        // the right stick moves round the picture instead
    }

    @Override
    boolean mcplusOwnsBottom() {
        return true;
    }

    @Override
    int mcplusPromptUp() {
        return 22;
    }

    @Override
    Object[] mcplusPrompts() {
        return null; // drawn by this screen in the gaps beside the buttons (prompts())
    }

    /** Prompt rows in the gap left of the buttons (left-aligned) or right of them (right-aligned). */
    private void promptRows(boolean right, Object[]... rows) {
        int y = this.height - 44;
        for (Object[] r : rows) {
            int w = 0;
            for (int j = 0; j + 1 < r.length; j += 2) {
                String l = (String) r[j + 1];
                w += 16 + (l.isEmpty() ? 2 : this.fontRenderer.getStringWidth(l) + 10);
            }
            McplusController.drawPrompts(this.mc, right ? this.width - this.gapL - w : this.gapL, y, r);
            y += 24;
        }
    }

    private void prompts() {
        if (this.zoom > 1.01F) {
            this.promptRows(false, new Object[] {McplusController.A, "Select", McplusController.B, "Back"},
                new Object[] {McplusController.STICK_R, "Move"});
        } else {
            this.promptRows(false, new Object[] {McplusController.A, "Select", McplusController.B, "Back"});
        }
        this.promptRows(true, new Object[] {McplusController.LB, "", McplusController.RB, "Previous / Next"},
            new Object[] {McplusController.LT, "", McplusController.RT, "Zoom"});
    }

    // ---- drawing ----

    @Override
    public void drawScreen(int mx, int my, float partial) {
        McplusShots.trim();
        long now = System.nanoTime();
        float dt = this.lastNanos == 0L ? 0.016F : Math.min(0.1F, (now - this.lastNanos) / 1.0E9F);
        this.lastNanos = now;
        if (this.dragging) {
            if (Mouse.isButtonDown(0)) {
                this.moveBy(mx - this.lastX, my - this.lastY);
                this.lastX = mx;
                this.lastY = my;
            } else {
                this.dragging = false;
            }
        }
        if (McplusController.inUse()) {
            float cx = (this.ax0 + this.ax1) / 2.0F, cy = (this.ay0 + this.ay1) / 2.0F;
            if (McplusController.held(McplusController.RT)) {
                this.zoomAt((float) Math.pow(3.0, dt), cx, cy);
            }
            if (McplusController.held(McplusController.LT)) {
                this.zoomAt((float) Math.pow(3.0, -dt), cx, cy);
            }
            float rx = McplusController.rightX(), ry = McplusController.rightY();
            if (rx != 0.0F || ry != 0.0F) {
                float sp = 400.0F * dt;
                this.moveBy(-rx * Math.abs(rx) * sp, -ry * Math.abs(ry) * sp);
            }
        }
        this.clamp();

        if (this.lce) {
            this.drawDefaultBackground();
            McplusConsoleUi.panel(this.ax0 - 10, this.ay0 - 24, this.ax1 - this.ax0 + 20, this.ay1 - this.ay0 + 34);
            McplusConsoleUi.slot(this.ax0 - 1, this.ay0 - 1, this.ax1 - this.ax0 + 2, this.ay1 - this.ay0 + 2, 0xFF1C1C1C);
        } else {
            Gui.drawRect(0, 0, this.width, this.height, 0xFF000000);
            this.drawGradientRect(0, 0, this.width, this.height, 0xFF141414, 0xFF0A0A0A);
        }
        String title = McplusShots.base(this.file) + "  (" + (this.index + 1) + " / " + this.grid.files().size() + ")";
        title = this.fontRenderer.trimStringToWidth(title, this.width - 20);
        if (this.lce) {
            this.fontRenderer.drawString(title, this.width / 2 - this.fontRenderer.getStringWidth(title) / 2, this.ay0 - 15, McplusConsoleUi.TEXT);
        } else {
            this.drawCenteredString(this.fontRenderer, title, this.width / 2, 6, 0xFFFFFF);
        }

        McplusShots.Pic full = McplusShots.get(this.file, McplusShots.FULL);
        McplusShots.Pic small = McplusShots.get(this.file, McplusShots.THUMB);
        McplusShots.Pic p = McplusShots.bind(full) ? full : McplusShots.bind(small) ? small : null;
        if (p != null) {
            float[] f = this.fitted();
            float dw = f[0] * this.zoom, dh = f[1] * this.zoom;
            float cx = (this.ax0 + this.ax1) / 2.0F, cy = (this.ay0 + this.ay1) / 2.0F;
            ScaledResolution sr = new ScaledResolution(this.mc.gameSettings, this.mc.displayWidth, this.mc.displayHeight);
            double s = sr.mcplusScale();
            GL11.glEnable(GL11.GL_SCISSOR_TEST);
            GL11.glScissor(McplusGuiSS.px((int) (this.ax0 * s)), McplusGuiSS.px((int) (this.mc.displayHeight - this.ay1 * s)),
                McplusGuiSS.px((int) ((this.ax1 - this.ax0) * s)), McplusGuiSS.px((int) ((this.ay1 - this.ay0) * s)));
            McplusShots.quad(cx - this.u * dw, cy - this.v * dh, dw, dh, 0, 0, 1, 1);
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
        } else {
            String s = full.failed && small.failed ? "This picture can't be opened" : "Loading...";
            this.drawCenteredString(this.fontRenderer, s, this.width / 2, (this.ay0 + this.ay1) / 2 - 4, 0x808080);
        }
        if (this.zoom > 1.01F) {
            String z = Math.round(this.zoom * 100) + "%";
            this.fontRenderer.drawStringWithShadow(z, this.ax1 - 4 - this.fontRenderer.getStringWidth(z), this.ay0 + 4, 0xFFFFFF);
        }
        // the next pictures start loading before they're asked for
        List<File> fs = this.grid.files();
        if (full.tex >= 0) {
            for (int d : new int[] {1, -1}) {
                int i = this.index + d;
                if (i >= 0 && i < fs.size()) {
                    McplusShots.get(fs.get(i), McplusShots.FULL);
                }
            }
        }

        super.drawScreen(mx, my, partial);
        if (McplusController.padInUse()) {
            this.prompts();
        }
        String m = McplusScreenshotClip.take();
        if (m != null) {
            this.say(EnumChatFormatting.func_110646_a(m).replace("Copied screenshot to clipboard: ", "Copied to clipboard: "));
        }
        if (this.message != null) {
            long age = System.currentTimeMillis() - this.messageAt;
            if (age < 2500L) {
                int a = age > 2000L ? (int) (255 * (2500L - age) / 500L) : 255;
                if (a > 8) {
                    String msg = this.message;
                    int w = this.fontRenderer.getStringWidth(msg);
                    int y = this.ay1 - 16;
                    Gui.drawRect(this.width / 2 - w / 2 - 4, y - 3, this.width / 2 + w / 2 + 4, y + 11, (a * 0xA0 / 255) << 24);
                    this.drawCenteredString(this.fontRenderer, msg, this.width / 2, y, 0xFFFFFF | a << 24);
                }
            }
        }
    }
}
