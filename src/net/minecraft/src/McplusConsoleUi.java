package net.minecraft.src;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

/** mcplus: drawing pieces shared by the console-style screens (crafting, creative). */
final class McplusConsoleUi {
    /** Missing ingredient (and a result you can't make yet): red like the console editions. */
    static final int MISSING = 0xFFD86868;
    static final int SLOT = 0xFF8B8B8B;
    static final int TEXT = 0x404040;

    private McplusConsoleUi() {}

    /** Should menus look like the console editions? (option Console Crafting: with a controller / always / off) */
    static boolean on() {
        return McplusOptions.consoleCrafting == 1 || McplusOptions.consoleCrafting == 0 && McplusController.inUse();
    }

    /** Behind a console menu: only a light tint (the console editions leave the world bright behind their menus). */
    static void background(GuiScreen s) {
        if (s.mc.theWorld != null) {
            Gui.drawRect(0, 0, s.width, s.height, 0x38000000);
        } else {
            s.drawBackground(0);
        }
    }

    /** Raised light-grey panel with a black edge. */
    static void panel(int x, int y, int w, int h) {
        Gui.drawRect(x, y, x + w, y + h, 0xFF000000);
        Gui.drawRect(x + 1, y + 1, x + w - 1, y + h - 1, 0xFFC6C6C6);
        Gui.drawRect(x + 1, y + 1, x + w - 2, y + 3, 0xFFFFFFFF);
        Gui.drawRect(x + 1, y + 1, x + 3, y + h - 2, 0xFFFFFFFF);
        Gui.drawRect(x + 3, y + h - 3, x + w - 1, y + h - 1, 0xFF555555);
        Gui.drawRect(x + w - 3, y + 3, x + w - 1, y + h - 1, 0xFF555555);
    }

    /** Sunken item slot. */
    static void slot(int x, int y, int size, int fill) {
        slot(x, y, size, size, fill);
    }

    static void slot(int x, int y, int w, int h, int fill) {
        Gui.drawRect(x, y, x + w, y + h, 0xFF373737);
        Gui.drawRect(x + 1, y + 1, x + w, y + h, 0xFFFFFFFF);
        Gui.drawRect(x + 1, y + 1, x + w - 1, y + h - 1, fill);
    }

    /** A whole picture scaled into a square. */
    static void picture(Minecraft mc, ResourceLocation r, int x, int y, int size) {
        mc.getTextureManager().bindTexture(r);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR); // smooth when drawn smaller than the file
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        Tessellator t = Tessellator.instance;
        t.startDrawingQuads();
        t.addVertexWithUV(x, y + size, 0.0, 0.0, 1.0);
        t.addVertexWithUV(x + size, y + size, 0.0, 1.0, 1.0);
        t.addVertexWithUV(x + size, y, 0.0, 1.0, 0.0);
        t.addVertexWithUV(x, y, 0.0, 0.0, 0.0);
        t.draw();
    }

    /** Small pixel arrow pointing up (dir -1) or down (1), centred on x. */
    static final int ARROW = 0xFFF2D21C;

    /** A list row like the Players menu's: slot fill, lighter with a dark line above and below when pointed at. Returns whether it is. */
    static boolean row(GuiButton b, int mx, int my) {
        boolean over = mx >= b.xPosition && my >= b.yPosition && mx < b.xPosition + b.width && my < b.yPosition + b.height;
        b.field_82253_i = over;
        // dark rows so the white names stand out against the light panel; the chosen one lighter and green-tinted
        slot(b.xPosition, b.yPosition, b.width, b.height, over ? 0xFF4C664C : 0xFF3E3E3E);
        if (over) {
            Gui.drawRect(b.xPosition - 1, b.yPosition - 1, b.xPosition + b.width + 1, b.yPosition, 0xFF2A3A2A);
            Gui.drawRect(b.xPosition - 1, b.yPosition + b.height, b.xPosition + b.width + 1, b.yPosition + b.height + 1, 0xFF2A3A2A);
        }
        return over;
    }

    static void arrow(int x, int y, int dir, int color) {
        for (int r = 0; r < 4; r++) {
            int w = dir < 0 ? r : 3 - r;
            Gui.drawRect(x - w, y + r, x + w + 1, y + r + 1, color);
        }
    }

    /** The console editions' little yellow "!" in the corner of a slot. */
    static void badge(int x, int y) {
        Gui.drawRect(x, y, x + 7, y + 8, 0xFF000000);
        Gui.drawRect(x + 1, y + 1, x + 6, y + 7, ARROW);
        Gui.drawRect(x + 3, y + 2, x + 4, y + 5, 0xFF000000);
        Gui.drawRect(x + 3, y + 6, x + 4, y + 7, 0xFF000000);
    }

    /** Tabs along the top of a panel (the panel's top edge at y + 24): the chosen one raised and joined to it. */
    /** Height of the category tabs above a panel. */
    static final int TAB_H = 30;

    /**
     * Where the picture is in each category icon file (64x64, with different margins): x0, y0, x1, y1. Icons are
     * drawn by this box so they all come out the same size.
     */
    private static final java.util.Map<String, int[]> ICON_BOX = new java.util.HashMap<String, int[]>();

    static {
        String[] names = {"armour", "brewing", "decoration", "food", "materials", "mechanisms", "misc", "redstone_and_transport", "tools", "transport"};
        int[][] boxes = {{13, 15, 50, 48}, {16, 9, 47, 54}, {10, 12, 54, 50}, {9, 10, 54, 53}, {12, 12, 50, 50}, {12, 12, 52, 50},
            {14, 12, 49, 50}, {9, 10, 54, 54}, {8, 8, 55, 55}, {9, 8, 54, 54}};
        for (int i = 0; i < names.length; i++) {
            ICON_BOX.put("textures/mcplus/crafting/" + names[i] + ".png", boxes[i]);
        }
    }

    private static final ItemStack PLANKS = new ItemStack(Block.planks);
    private static final RenderItem ITEMS = new RenderItem();

    /** A category icon fitted into a size x size square centred on (cx, cy). Building blocks show a wooden block. */
    static void icon(Minecraft mc, ResourceLocation r, int cx, int cy, int size) {
        if (r.getResourcePath().endsWith("structures.png")) {
            float sc = size / 16.0F;
            GL11.glPushMatrix();
            GL11.glTranslatef(cx - size / 2.0F, cy - size / 2.0F, 0.0F);
            GL11.glScalef(sc, sc, 1.0F);
            RenderHelper.enableGUIStandardItemLighting();
            GL11.glEnable(GL12.GL_RESCALE_NORMAL);
            ITEMS.renderItemAndEffectIntoGUI(mc.fontRenderer, mc.getTextureManager(), PLANKS, 0, 0);
            RenderHelper.disableStandardItemLighting();
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glPopMatrix();
            return;
        }
        int[] b = ICON_BOX.get(r.getResourcePath());
        if (b == null) {
            picture(mc, r, cx - size / 2, cy - size / 2, size);
            return;
        }
        int bw = b[2] - b[0] + 1;
        int bh = b[3] - b[1] + 1;
        float sc = size / (float) Math.max(bw, bh);
        float w = bw * sc;
        float h = bh * sc;
        mc.getTextureManager().bindTexture(r);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        double u0 = b[0] / 64.0, v0 = b[1] / 64.0, u1 = (b[2] + 1) / 64.0, v1 = (b[3] + 1) / 64.0;
        double x0 = cx - w / 2.0, y0 = cy - h / 2.0;
        Tessellator t = Tessellator.instance;
        t.startDrawingQuads();
        t.addVertexWithUV(x0, y0 + h, 0.0, u0, v1);
        t.addVertexWithUV(x0 + w, y0 + h, 0.0, u1, v1);
        t.addVertexWithUV(x0 + w, y0, 0.0, u1, v0);
        t.addVertexWithUV(x0, y0, 0.0, u0, v0);
        t.draw();
    }

    static void tabs(Minecraft mc, ResourceLocation[] icons, int chosen, int tabX0, int tabW, int panelX, int y, int panelW, int panelH) {
        for (int c = 0; c < icons.length; c++) {
            if (c != chosen) {
                panel(tabX0 + c * tabW, y + 3, tabW - 1, TAB_H);
            }
        }
        panel(panelX, y + TAB_H, panelW, panelH - TAB_H);
        int stx = tabX0 + chosen * tabW;
        panel(stx, y, tabW - 1, TAB_H + 4);
        Gui.drawRect(stx + 3, y + TAB_H, stx + tabW - 4, y + TAB_H + 4, 0xFFC6C6C6);
        // every icon the same size, centred in the part of its tab that shows
        int size = Math.min(TAB_H - 10, tabW - 9);
        for (int c = 0; c < icons.length; c++) {
            int mid = c == chosen ? y + TAB_H / 2 : y + TAB_H / 2 + 2;
            icon(mc, icons[c], tabX0 + c * tabW + (tabW - 1) / 2, mid, size);
        }
    }
}
