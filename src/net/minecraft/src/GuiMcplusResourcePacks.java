package net.minecraft.src;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

/**
 * mcplus: resource pack screen with stacking, like newer versions. Two lists: Available on the left, Selected on the
 * right (top of the list wins). Drag a pack between or within the lists to move it; a plain click moves it to the
 * other list. Menus & HUD says whether packs may change those too. With a controller: hold A on a pack and move to drag it, or tap A. Changes apply on Done.
 */
public class GuiMcplusResourcePacks extends GuiScreen {
    private static final int ROW = 36;
    private final GuiScreen parent;
    private final List<ResourcePackRepositoryEntry> available = new ArrayList<ResourcePackRepositoryEntry>();
    /** Highest priority first, as shown. */
    private final List<ResourcePackRepositoryEntry> selected = new ArrayList<ResourcePackRepositoryEntry>();
    private final float[] scroll = new float[2];
    private int refresh;
    private boolean face = McplusOptions.packInterface;
    private static ResourceLocation defaultIcon;
    private String defaultDesc = "";

    private ResourcePackRepositoryEntry held;
    private int heldFrom = -1;
    private int pressX;
    private int pressY;
    private boolean dragging;
    private int mouseX;
    private int mouseY;

    public GuiMcplusResourcePacks(GuiScreen parent) {
        this.parent = parent;
    }

    @Override
    public void initGui() {
        this.buttonList.clear();
        int bw = Math.min(150, (this.width - 24) / 3), x = this.width / 2 - bw / 2;
        this.buttonList.add(new GuiButton(6, x - bw - 4, this.height - 28, bw, 20, this.faceLabel()));
        this.buttonList.add(new GuiButton(5, x, this.height - 28, bw, 20, bw < 150 ? "Open Folder" : I18n.getString("resourcePack.openFolder")));
        this.buttonList.add(new GuiButton(200, x + bw + 4, this.height - 28, bw, 20, I18n.getString("gui.done")));
        if (this.selected.isEmpty() && this.available.isEmpty()) {
            ResourcePackRepository repo = this.mc.getResourcePackRepository();
            repo.updateRepositoryEntriesAll();
            List cur = repo.getRepositoryEntries();
            for (int i = cur.size() - 1; i >= 0; i--) {
                this.selected.add((ResourcePackRepositoryEntry) cur.get(i));
            }
            this.sync();
            try {
                ResourcePack d = repo.rprDefaultResourcePack;
                if (defaultIcon == null) {
                    defaultIcon = this.mc.getTextureManager().getDynamicTextureLocation("texturepackicon", new DynamicTexture(d.getPackImage()));
                }
                PackMetadataSection m = (PackMetadataSection) d.getPackMetadata(repo.rprMetadataSerializer, "pack");
                this.defaultDesc = m == null ? "" : m.getPackDescription();
            } catch (Exception e) {
                // no icon
            }
        }
    }

    private String faceLabel() {
        return "Menus & HUD: " + (this.face ? "Pack" : "Default");
    }

    /** Matches the lists to the packs folder (files added, removed or changed). */
    private void sync() {
        List all = this.mc.getResourcePackRepository().getRepositoryEntriesAll();
        List<ResourcePackRepositoryEntry> sel = new ArrayList<ResourcePackRepositoryEntry>();
        for (ResourcePackRepositoryEntry e : this.selected) {
            ResourcePackRepositoryEntry now = byName(all, e.getResourcePackName());
            if (now != null && !sel.contains(now)) {
                sel.add(now);
            }
        }
        this.selected.clear();
        this.selected.addAll(sel);
        this.available.clear();
        for (Object o : all) {
            ResourcePackRepositoryEntry e = (ResourcePackRepositoryEntry) o;
            if (byName(this.selected, e.getResourcePackName()) == null) {
                this.available.add(e);
            }
        }
        if (this.held != null) {
            ResourcePackRepositoryEntry now = byName(all, this.held.getResourcePackName());
            if (now == null) {
                this.held = null;
                this.dragging = false;
            } else {
                this.held = now;
            }
        }
    }

    private static ResourcePackRepositoryEntry byName(List l, String name) {
        for (Object o : l) {
            if (((ResourcePackRepositoryEntry) o).getResourcePackName().equals(name)) {
                return (ResourcePackRepositoryEntry) o;
            }
        }
        return null;
    }

    // ---- layout ----

    private int panelW() {
        return Math.min(200, this.width / 2 - 24);
    }

    /** Two separate panels (each drawn 7 past its list) with a gap between them. */
    private int panelX(int side) {
        return side == 0 ? this.width / 2 - 12 - this.panelW() : this.width / 2 + 12;
    }

    private int top() {
        return 52;
    }

    private int bottom() {
        return this.height - 44;
    }

    private List<ResourcePackRepositoryEntry> list(int side) {
        return side == 0 ? this.available : this.selected;
    }

    /** Rows in a list (Selected also shows Default at the bottom). */
    private int rows(int side) {
        return this.list(side).size() + (side == 1 ? 1 : 0);
    }

    private float maxScroll(int side) {
        return Math.max(0, this.rows(side) * ROW - (this.bottom() - this.top()));
    }

    private int rowY(int side, int i) {
        return this.top() + i * ROW - (int) this.scroll[side];
    }

    private int sideAt(int x, int y) {
        if (y < this.top() - 14 || y >= this.bottom()) {
            return -1;
        }
        for (int s = 0; s < 2; s++) {
            if (x >= this.panelX(s) && x < this.panelX(s) + this.panelW()) {
                return s;
            }
        }
        return -1;
    }

    /** The pack row under a point, or -1. */
    private int rowAt(int side, int y) {
        if (y < this.top() || y >= this.bottom()) {
            return -1;
        }
        int i = (y - this.top() + (int) this.scroll[side]) / ROW;
        return i >= 0 && i < this.list(side).size() ? i : -1;
    }

    /** Where a pack dropped at y lands in the Selected list. */
    private int insertAt(int y) {
        int i = (y - this.top() + (int) this.scroll[1] + ROW / 2) / ROW;
        return Math.max(0, Math.min(this.selected.size(), i));
    }

    // ---- input ----

    @Override
    protected void mouseClicked(int x, int y, int button) {
        super.mouseClicked(x, y, button);
        if (button != 0) {
            return;
        }
        int side = this.sideAt(x, y);
        if (side < 0) {
            return;
        }
        int r = this.rowAt(side, y);
        if (r < 0) {
            return;
        }
        this.held = this.list(side).get(r);
        this.heldFrom = side;
        this.pressX = x;
        this.pressY = y;
        this.dragging = false;
    }

    @Override
    protected void mouseMovedOrUp(int x, int y, int button) {
        super.mouseMovedOrUp(x, y, button);
        if (button != 0 || this.held == null) {
            return;
        }
        ResourcePackRepositoryEntry e = this.held;
        this.held = null;
        if (!this.dragging) {
            // a click: over to the other list (to the top of Selected)
            if (this.heldFrom == 0) {
                this.available.remove(e);
                this.selected.add(0, e);
            } else {
                this.selected.remove(e);
                this.available.add(e);
            }
            McplusUiSound.press(this.mc);
            return;
        }
        this.dragging = false;
        int side = this.sideAt(x, y);
        if (side == 1) {
            int at = this.insertAt(y);
            int old = this.selected.indexOf(e);
            if (old >= 0 && old < at) {
                at--;
            }
            this.selected.remove(e);
            this.available.remove(e);
            this.selected.add(Math.min(at, this.selected.size()), e);
        } else if (side == 0 && this.heldFrom == 1) {
            this.selected.remove(e);
            this.available.add(e);
        }
        McplusUiSound.press(this.mc);
    }

    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        int w = Mouse.getEventDWheel();
        if (w != 0) {
            this.scrollBy(Integer.signum(w));
        }
    }

    @Override
    void mcplusScroll(int notches) {
        this.scrollBy(notches);
    }

    private void scrollBy(int notches) {
        int side = this.sideAt(this.mouseX, this.mouseY);
        if (side < 0) {
            side = this.mouseX < this.width / 2 ? 0 : 1;
        }
        this.scroll[side] = Math.max(0.0F, Math.min(this.scroll[side] - notches * ROW, this.maxScroll(side)));
    }

    @Override
    void mcplusNavTargets(List<int[]> targets) {
        for (int s = 0; s < 2; s++) {
            for (int i = 0; i < this.list(s).size(); i++) {
                int y = this.rowY(s, i);
                if (y + ROW / 2 > this.top() && y + ROW / 2 < this.bottom()) {
                    targets.add(new int[]{this.panelX(s) + this.panelW() / 2, y + ROW / 2, this.panelX(s), y, this.panelW(), ROW - 2});
                }
            }
        }
    }

    /** A pack row lights up itself (blue), so the pad draws no outline round it. */
    @Override
    boolean mcplusLightsItself(int x, int y) {
        int side = this.sideAt(x, y);
        return side >= 0 && this.rowAt(side, y) >= 0;
    }

    /** Left and right go across to the other list (the same row, or its last), never down to the buttons. */
    @Override
    boolean mcplusPadButton(int button) {
        if (button != McplusController.LEFT && button != McplusController.RIGHT) {
            return false;
        }
        int x = (int) McplusController.cursorX(), y = (int) McplusController.cursorY();
        int side = this.sideAt(x, y);
        int row = side < 0 ? -1 : this.rowAt(side, y);
        if (row < 0) {
            return false;
        }
        int to = button == McplusController.LEFT ? 0 : 1;
        if (to != side && !this.list(to).isEmpty()) {
            int r = Math.min(row, this.list(to).size() - 1);
            int ry = this.rowY(to, r);
            if (ry < this.top()) {
                this.scroll[to] -= this.top() - ry;
            } else if (ry + ROW > this.bottom()) {
                this.scroll[to] += ry + ROW - this.bottom();
            }
            ry = this.rowY(to, r);
            McplusController.pointAt(this, new int[] {this.panelX(to) + this.panelW() / 2, ry + ROW / 2, this.panelX(to), ry, this.panelW(), ROW - 2});
            McplusUiSound.focus(this.mc);
        }
        return true;
    }

    @Override
    protected void keyTyped(char c, int key) {
        if (key == 1) {
            this.done();
            return;
        }
        super.keyTyped(c, key);
    }

    @Override
    protected void actionPerformed(GuiButton b) {
        if (b.id == 5) {
            openFolder(this.mc.getResourcePackRepository().getDirResourcepacks());
        } else if (b.id == 6) {
            this.face = !this.face;
            b.displayString = this.faceLabel();
        } else if (b.id == 200) {
            this.done();
        }
    }

    private void done() {
        List<ResourcePackRepositoryEntry> stack = new ArrayList<ResourcePackRepositoryEntry>();
        for (int i = this.selected.size() - 1; i >= 0; i--) {
            stack.add(this.selected.get(i));
        }
        ResourcePackRepository repo = this.mc.getResourcePackRepository();
        List cur = repo.getRepositoryEntries();
        boolean same = cur.size() == stack.size();
        for (int i = 0; same && i < stack.size(); i++) {
            same = cur.get(i).equals(stack.get(i));
        }
        boolean faced = this.face != McplusOptions.packInterface;
        McplusOptions.packInterface = this.face;
        this.mc.displayGuiScreen(this.parent);
        if (!same || faced || McplusDlc.packsChanged(this.mc)) { // mcplus: a pack replaced on disk loads again too
            repo.mcplusSetEntries(stack, this.mc.gameSettings);
            this.mc.refreshResources();
        }
    }

    static void openFolder(File dir) {
        String p = dir.getAbsolutePath();
        try {
            if (Util.getOSType() == EnumOS.WINDOWS) {
                Runtime.getRuntime().exec(new String[]{"explorer.exe", p});
                return;
            }
            if (Util.getOSType() == EnumOS.MACOS) {
                Runtime.getRuntime().exec(new String[]{"/usr/bin/open", p});
                return;
            }
            Runtime.getRuntime().exec(new String[]{"xdg-open", p});
        } catch (Exception e) {
            org.lwjgl.Sys.openURL("file://" + p);
        }
    }

    @Override
    public void updateScreen() {
        if (++this.refresh >= 40) {
            this.refresh = 0;
            this.mc.getResourcePackRepository().updateRepositoryEntriesAll();
            this.sync();
        }
    }

    // ---- drawing ----

    @Override
    public void drawScreen(int mx, int my, float partial) {
        this.mouseX = mx;
        this.mouseY = my;
        if (this.held != null && !this.dragging && (Math.abs(mx - this.pressX) > 3 || Math.abs(my - this.pressY) > 3)) {
            this.dragging = true;
        }
        if (this.dragging) {
            // scroll while dragging near the ends of a list
            int side = this.sideAt(mx, my);
            if (side >= 0) {
                if (my < this.top() + 12) {
                    this.scroll[side] = Math.max(0.0F, this.scroll[side] - 4.0F);
                } else if (my > this.bottom() - 12) {
                    this.scroll[side] = Math.min(this.maxScroll(side), this.scroll[side] + 4.0F);
                }
            }
        }
        for (int s = 0; s < 2; s++) {
            this.scroll[s] = Math.max(0.0F, Math.min(this.scroll[s], this.maxScroll(s)));
        }
        this.drawDefaultBackground();
        this.drawCenteredString(this.fontRenderer, I18n.getString("resourcePack.title"), this.width / 2, 8, 0xFFFFFF);
        String hint = McplusController.padInUse() ? "Hold A on a pack and move it, or tap A to switch lists" : "Drag packs to add, remove or reorder them. Top pack wins.";
        this.drawCenteredString(this.fontRenderer, hint, this.width / 2, 19, 0x909090);
        for (int s = 0; s < 2; s++) {
            this.drawPanel(s, mx, my);
        }
        if (this.dragging && this.held != null) {
            int target = this.sideAt(mx, my);
            if (target == 1) {
                int ly = this.rowY(1, this.insertAt(my)) - 1;
                if (ly >= this.top() - 1 && ly <= this.bottom()) {
                    drawRect(this.panelX(1) + 2, ly - 1, this.panelX(1) + this.panelW() - 2, ly + 1, 0xFFFFFFFF);
                }
            }
            GL11.glPushMatrix();
            GL11.glTranslatef(0.0F, 0.0F, 300.0F);
            int x = mx - this.panelW() / 2;
            int y = my - ROW / 2;
            GuiSlot.mcplusButton(this.mc, x, y, this.panelW(), ROW - 2, true);
            this.drawEntry(this.held, null, null, x + 2, y + 1, this.panelW() - 4, true, true);
            GL11.glPopMatrix();
        }
        super.drawScreen(mx, my, partial);
    }

    /**
     * LCE look, like the Players and Commands menus: each list on its own light grey panel with its heading in dark
     * grey, every pack a stone button (blue with yellow text when pointed at).
     */
    private void drawPanel(int side, int mx, int my) {
        int x0 = this.panelX(side);
        int x1 = x0 + this.panelW();
        int top = this.top();
        int bottom = this.bottom();
        McplusConsoleUi.panel(x0 - 7, top - 22, this.panelW() + 14, bottom - top + 29);
        String title = side == 0 ? "Available" : "Selected";
        this.fontRenderer.drawString(title, x0 + 1, top - 14, McplusConsoleUi.TEXT);
        boolean dropHere = this.dragging && this.sideAt(mx, my) == side;
        if (dropHere) {
            drawRect(x0 - 2, top - 2, x1 + 2, bottom + 2, 0x30000000);
        }
        ScaledResolution sr = new ScaledResolution(this.mc.gameSettings, this.mc.displayWidth, this.mc.displayHeight);
        double f = sr.mcplusScale();
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        GL11.glScissor(McplusGuiSS.px((int) (x0 * f)), McplusGuiSS.px((int) (this.mc.displayHeight - bottom * f)), McplusGuiSS.px((int) ((x1 - x0) * f)),
            McplusGuiSS.px((int) ((bottom - top) * f)));
        List<ResourcePackRepositoryEntry> l = this.list(side);
        for (int i = 0; i < l.size(); i++) {
            int y = this.rowY(side, i);
            if (y + ROW < top || y > bottom) {
                continue;
            }
            ResourcePackRepositoryEntry e = l.get(i);
            boolean ghost = this.dragging && e == this.held;
            boolean lit = !this.dragging && mx >= x0 && mx < x1 && my >= y && my < y + ROW - 2 && my >= top && my < bottom;
            GuiSlot.mcplusButton(this.mc, x0, y, x1 - x0, ROW - 2, lit);
            this.drawEntry(e, null, null, x0 + 2, y + 1, this.panelW() - 4, !ghost, lit);
        }
        if (side == 1) {
            int y = this.rowY(1, l.size());
            if (y + ROW >= top && y <= bottom) {
                GuiSlot.mcplusButton(this.mc, x0, y, x1 - x0, ROW - 2, false);
                this.drawEntry(null, "Default", this.defaultDesc, x0 + 2, y + 1, this.panelW() - 4, false, false);
            }
        } else if (l.isEmpty()) {
            McplusConsoleUi.centred(this.fontRenderer, "No other packs", x0, x1 - x0, top + 10, McplusConsoleUi.TEXT_DIM);
        }
        GL11.glDisable(GL11.GL_SCISSOR_TEST);
        float max = this.maxScroll(side);
        if (max > 0) {
            int h = bottom - top;
            int bar = Math.max(16, h * h / (h + (int) max));
            int by = top + (int) ((h - bar) * this.scroll[side] / max);
            drawRect(x1 + 2, by, x1 + 4, by + bar, 0xFF555555);
        }
    }

    private void drawEntry(ResourcePackRepositoryEntry e, String name, String desc, int x, int y, int w, boolean bright, boolean lit) {
        GL11.glColor4f(1.0F, 1.0F, 1.0F, bright ? 1.0F : 0.5F);
        GL11.glEnable(GL11.GL_BLEND);
        if (e != null) {
            e.bindTexturePackIcon(this.mc.getTextureManager());
            name = e.getResourcePackName();
            desc = e.getTexturePackDescription();
        } else if (defaultIcon != null) {
            this.mc.getTextureManager().bindTexture(defaultIcon);
        }
        Tessellator t = Tessellator.instance;
        t.startDrawingQuads();
        t.setColorRGBA_F(1.0F, 1.0F, 1.0F, bright ? 1.0F : 0.5F);
        t.addVertexWithUV(x, y + 32, 0.0, 0.0, 1.0);
        t.addVertexWithUV(x + 32, y + 32, 0.0, 1.0, 1.0);
        t.addVertexWithUV(x + 32, y, 0.0, 1.0, 0.0);
        t.addVertexWithUV(x, y, 0.0, 0.0, 0.0);
        t.draw();
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        int tw = w - 38;
        if (name.endsWith(".zip")) {
            name = name.substring(0, name.length() - 4);
        }
        int nameColour = lit ? McplusConsoleUi.NAME_LIT : bright ? 0xFFFFFF : 0xB0B0B0;
        this.fontRenderer.drawStringWithShadow(this.fontRenderer.trimStringToWidth(name, tw), x + 36, y + 2, nameColour);
        List lines = this.fontRenderer.listFormattedStringToWidth(desc == null ? "" : desc, tw);
        String note = e == null ? "" : e.mcplusFormatNote();
        int max = note.isEmpty() ? 2 : 1;
        for (int i = 0; i < max && i < lines.size(); i++) {
            this.fontRenderer.drawStringWithShadow((String) lines.get(i), x + 36, y + 12 + 10 * i, 0xB8B8B8);
        }
        if (!note.isEmpty()) {
            this.fontRenderer.drawStringWithShadow(this.fontRenderer.trimStringToWidth(note, tw), x + 36, y + 22, 0xE0B040);
        }
    }

    // ---- self-test ----

    /** For .rp=1: the lists as text. */
    String describe() {
        StringBuilder b = new StringBuilder("available ");
        for (ResourcePackRepositoryEntry e : this.available) {
            b.append('[').append(e.getResourcePackName()).append(']');
        }
        b.append(", selected ");
        for (ResourcePackRepositoryEntry e : this.selected) {
            b.append('[').append(e.getResourcePackName()).append(']');
        }
        return b.toString();
    }

    /** For .rp=1: pretend mouse drag from one list row to a point. */
    void testDrag(int fromSide, int row, int toX, int toY) {
        int y = this.rowY(fromSide, row) + ROW / 2;
        int x = this.panelX(fromSide) + this.panelW() / 2;
        this.mouseClicked(x, y, 0);
        this.dragging = toX >= 0; // -1 = a plain click
        this.mouseMovedOrUp(toX, toY, 0);
    }

    int testPanelX(int side) {
        return this.panelX(side) + this.panelW() / 2;
    }

    int testRowY(int side, int row) {
        return this.rowY(side, row) + ROW / 2;
    }
}
