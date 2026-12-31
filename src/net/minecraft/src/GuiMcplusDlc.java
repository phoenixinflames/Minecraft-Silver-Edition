package net.minecraft.src;

import java.util.HashMap;
import java.util.Map;
import org.lwjgl.opengl.GL11;

/**
 * mcplus: Downloadable Content, from the title screen. Like the console editions' store, in the Players menu's look:
 * every pack a row with its icon, name, maker and state. Choosing one downloads it from its maker's page and makes
 * it work here (McplusDlc), or switches it on once it's installed.
 */
public class GuiMcplusDlc extends GuiScreen {
    private static final int W = 300;
    private static final int ROW = 40;
    private final GuiScreen parent;
    private int py;
    private int panelH;
    private int rows;
    private int scroll;
    private final Map<String, ResourceLocation> icons = new HashMap<String, ResourceLocation>();

    public GuiMcplusDlc(GuiScreen parent) {
        this.parent = parent;
    }

    @Override
    public void initGui() {
        this.buttonList.clear();
        McplusDlc.refresh(this.mc);
        McplusDlc.fetchIcons(this.mc);
        int n = McplusDlc.ENTRIES.size();
        this.rows = Math.max(1, Math.min(n, (this.height - 88) / ROW));
        this.scroll = Math.max(0, Math.min(this.scroll, n - this.rows));
        this.panelH = 38 + this.rows * ROW + 4;
        this.py = Math.max(4, (this.height - this.panelH - 30) / 2);
        int x = (this.width - W) / 2 + 10;
        for (int i = 0; i < this.rows; i++) {
            this.buttonList.add(new Row(i, x, this.py + 28 + i * ROW, W - 20));
        }
        this.buttonList.add(new GuiButton(200, (this.width - W) / 2, this.py + this.panelH + 6, W, 20, I18n.getString("gui.done")));
    }

    @Override
    protected void actionPerformed(GuiButton b) {
        if (b.id == 200) {
            this.mc.displayGuiScreen(this.parent);
        } else if (b instanceof Row) {
            McplusDlc.Entry e = ((Row) b).entry();
            if (e.state == McplusDlc.State.INSTALLED) {
                // switched on in Resource Packs; here it can be fetched and made again
                this.again = e;
                this.mc.displayGuiScreen(new GuiYesNo(this, "Download " + e.title + " again?", "It is downloaded and converted from scratch, and replaces the one you have.", 0));
            } else if (e.state != McplusDlc.State.WORKING) {
                McplusDlc.install(this.mc, e);
            }
        }
    }

    /** The installed pack asked about. */
    private McplusDlc.Entry again;

    @Override
    public void confirmClicked(boolean yes, int id) {
        if (yes) {
            McplusDlc.install(this.mc, this.again);
        }
        this.mc.displayGuiScreen(this);
    }

    @Override
    protected void keyTyped(char c, int key) {
        if (key == 1) {
            this.mc.displayGuiScreen(this.parent);
        }
    }

    /** One pack up (-1) or down (1); false at the end of the list. */
    private boolean scrollBy(int by) {
        int s = this.scroll + by;
        if (s < 0 || s > McplusDlc.ENTRIES.size() - this.rows) {
            return false;
        }
        this.scroll = s;
        return true;
    }

    @Override
    void mcplusScroll(int notches) {
        this.scrollBy(-Integer.signum(notches));
    }

    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        int w = org.lwjgl.input.Mouse.getEventDWheel();
        if (w != 0) {
            this.mcplusScroll(w);
        }
    }

    /** Up on the first row shown and down on the last bring the next pack in, until the list ends. */
    @Override
    boolean mcplusPadButton(int b) {
        if (b != McplusController.UP && b != McplusController.DOWN || !McplusController.pointing(this)) {
            return false;
        }
        GuiButton edge = (GuiButton) this.buttonList.get(b == McplusController.UP ? 0 : this.rows - 1);
        float y = McplusController.cursorY();
        if (y >= edge.yPosition && y < edge.yPosition + edge.height && this.scrollBy(b == McplusController.UP ? -1 : 1)) {
            McplusUiSound.focus(this.mc);
            return true;
        }
        return false;
    }

    @Override
    public void updateScreen() {
        McplusDlc.refresh(this.mc);
    }

    @Override
    Object[] mcplusPrompts() {
        return new Object[] {McplusController.A, "Select", McplusController.B, "Back"};
    }

    @Override
    public void drawScreen(int mx, int my, float partial) {
        this.drawDefaultBackground();
        int px = (this.width - W) / 2;
        McplusConsoleUi.panel(px, this.py, W, this.panelH);
        this.fontRenderer.drawString("Downloadable Content", px + 10, this.py + 11, McplusConsoleUi.TEXT);
        super.drawScreen(mx, my, partial);
        if (this.scroll > 0) {
            McplusConsoleUi.arrow(px + W / 2, this.py + 22, -1, McplusConsoleUi.ARROW);
        }
        if (this.scroll + this.rows < McplusDlc.ENTRIES.size()) {
            McplusConsoleUi.arrow(px + W / 2, this.py + 29 + this.rows * ROW, 1, McplusConsoleUi.ARROW);
        }
        McplusConsoleUi.centred(this.fontRenderer, "Downloaded from Modrinth, or Mojang for the old game's pictures, and set up on this computer.", 0, this.width,
            this.py + this.panelH + 32, 0x909090);
    }

    /** The pack's icon (fetched from its maker's page), or null until it's here. */
    private ResourceLocation icon(McplusDlc.Entry e) {
        ResourceLocation r = this.icons.get(e.file);
        if (r == null) {
            java.io.File f = McplusDlc.iconFile(this.mc, e);
            if (!f.exists()) {
                return null;
            }
            try {
                r = this.mc.getTextureManager().getDynamicTextureLocation("mcplusdlc", new DynamicTexture(javax.imageio.ImageIO.read(f)));
            } catch (Exception ex) {
                return null;
            }
            this.icons.put(e.file, r);
        }
        return r;
    }

    /** Self-test: scrolled all the way down. */
    boolean testAtEnd() {
        return this.scroll == McplusDlc.ENTRIES.size() - this.rows;
    }

    private final class Row extends GuiButton {
        Row(int id, int x, int y, int w) {
            super(id, x, y, w, ROW - 2, "");
        }

        McplusDlc.Entry entry() {
            return McplusDlc.ENTRIES.get(GuiMcplusDlc.this.scroll + this.id);
        }

        @Override
        public void drawButton(Minecraft mc, int mx, int my) {
            if (!this.drawButton) {
                return;
            }
            boolean over = McplusConsoleUi.row(this, mx, my);
            McplusDlc.Entry e = this.entry();
            int ix = this.xPosition + 4, iy = this.yPosition + 3;
            ResourceLocation ic = GuiMcplusDlc.this.icon(e);
            Gui.drawRect(ix - 1, iy - 1, ix + 33, iy + 33, 0xFF000000);
            if (ic != null) {
                McplusConsoleUi.picture(mc, ic, ix, iy, 32);
            } else {
                Gui.drawRect(ix, iy, ix + 32, iy + 32, 0xFF3A3A3A);
                McplusConsoleUi.centred(mc.fontRenderer, "DLC", ix, 32, iy + 12, 0xB0B0B0);
            }
            GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
            int tx = ix + 38;
            mc.fontRenderer.drawStringWithShadow(e.title, tx, this.yPosition + 5, over ? McplusConsoleUi.NAME_LIT : 0xFFFFFF);
            mc.fontRenderer.drawStringWithShadow(mc.fontRenderer.trimStringToWidth((e.author.equals("Built in") ? "" : "by ") + e.author + " - " + e.about, this.width - 46), tx, this.yPosition + 16, 0xB8B8B8);
            String state;
            int colour = 0xE0B040;
            switch (e.state) {
                case WORKING:
                    state = e.status + (e.percent >= 0 ? " " + e.percent + "%" : "");
                    break;
                case FAILED:
                    state = e.status + " (choose to try again)";
                    colour = 0xFF7070;
                    break;
                case OUTDATED:
                    state = "Update available: choose to update";
                    colour = 0xE0B040;
                    break;
                case INSTALLED:
                    state = !e.status.isEmpty() ? e.status : "Installed (choose to download again)";
                    colour = 0x80FF80;
                    break;
                default:
                    state = "Choose to download";
                    colour = 0xE0E0E0;
            }
            mc.fontRenderer.drawStringWithShadow(mc.fontRenderer.trimStringToWidth(state, this.width - 46), tx, this.yPosition + 27, colour);
        }
    }
}
