package net.minecraft.src;

import org.lwjgl.opengl.GL11;

/** mcplus: drawing pieces shared by the console-style screens (crafting, creative). */
final class McplusConsoleUi {
    /** Missing ingredient (and a result you can't make yet): red like the console editions. */
    static final int MISSING = 0xFFD13A3A;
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

    static final int FILL = 0xFFC6C6C6;
    /** Inside the crafting menu's two lower boxes: a little darker than the panel. */
    static final int INSET = 0xFFA8A8A8;
    private static final int BLACK = 0xFF000000;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int SHADE = 0xFF555555;

    /** Raised light-grey panel shaped like vanilla's container backgrounds: black edge with rounded corners, white bevel top left, dark bevel bottom right. */
    static void panel(int x, int y, int w, int h) {
        shape(x, y, w, h, true, WHITE, FILL, SHADE);
    }

    /** A sunken box (dark line top left, white bottom right), like a big slot. */
    static void inset(int x, int y, int w, int h) {
        slot(x, y, w, h, INSET);
    }

    /**
     * Vanilla's panel, pixel for pixel: corners rounded by 2 pixels on the left and 3 on the right at the top (the
     * other way round at the bottom). Without a bottom the sides run straight down to y + h (tabs).
     */
    private static void shape(int x, int y, int w, int h, boolean bottom, int hi, int fill, int lo) {
        int r = x + w;
        int b = y + h;
        int body = bottom ? b - 3 : b;
        Gui.drawRect(x + 2, y, r - 3, y + 1, BLACK);
        Gui.drawRect(x + 1, y + 1, x + 2, y + 2, BLACK);
        Gui.drawRect(x + 2, y + 1, r - 3, y + 2, hi);
        Gui.drawRect(r - 3, y + 1, r - 2, y + 2, BLACK);
        Gui.drawRect(x, y + 2, x + 1, body, BLACK);
        Gui.drawRect(x + 1, y + 2, r - 3, y + 3, hi);
        Gui.drawRect(r - 3, y + 2, r - 2, y + 3, fill);
        Gui.drawRect(r - 2, y + 2, r - 1, y + 3, BLACK);
        Gui.drawRect(x + 1, y + 3, x + 3, body, hi);
        Gui.drawRect(x + 3, y + 3, r - 3, body, fill);
        Gui.drawRect(x + 3, y + 3, x + 4, y + 4, hi);
        Gui.drawRect(r - 3, y + 3, r - 1, body, lo);
        Gui.drawRect(r - 1, y + 3, r, bottom ? b - 2 : b, BLACK);
        if (bottom) {
            Gui.drawRect(r - 4, b - 4, r - 3, b - 3, lo);
            Gui.drawRect(x + 1, b - 3, x + 2, b - 2, BLACK);
            Gui.drawRect(x + 2, b - 3, x + 3, b - 2, fill);
            Gui.drawRect(x + 3, b - 3, r - 1, b - 2, lo);
            Gui.drawRect(x + 2, b - 2, x + 3, b - 1, BLACK);
            Gui.drawRect(x + 3, b - 2, r - 2, b - 1, lo);
            Gui.drawRect(r - 2, b - 2, r - 1, b - 1, BLACK);
            Gui.drawRect(x + 3, b - 1, r - 2, b, BLACK);
        }
    }

    /** Sunken item slot. */
    static void slot(int x, int y, int size, int fill) {
        slot(x, y, size, size, fill);
    }

    /** Vanilla's slot: dark line along the top and left, white along the bottom and right, the two other corners in the fill. */
    static void slot(int x, int y, int w, int h, int fill) {
        Gui.drawRect(x, y, x + w - 1, y + 1, 0xFF373737);
        Gui.drawRect(x, y + 1, x + 1, y + h - 1, 0xFF373737);
        Gui.drawRect(x + 1, y + h - 1, x + w, y + h, WHITE);
        Gui.drawRect(x + w - 1, y + 1, x + w, y + h - 1, WHITE);
        Gui.drawRect(x + w - 1, y, x + w, y + 1, fill);
        Gui.drawRect(x, y + h - 1, x + 1, y + h, fill);
        Gui.drawRect(x + 1, y + 1, x + w - 1, y + h - 1, fill);
    }

    /** A whole picture scaled into a square. */
    static void picture(Minecraft mc, ResourceLocation r, int x, int y, int size) {
        picture(mc, r, x, y, size, false);
    }

    /** Text centred in the width w starting at x, without a shadow (dark text on a console panel). */
    static void centred(FontRenderer fr, String s, int x, int w, int y, int colour) {
        fr.drawString(s, x + (w - fr.getStringWidth(s)) / 2, y, colour);
    }

    /** A picture fitted into a size x size square; `smoothUp` also smooths it when drawn larger than the file. */
    static void picture(Minecraft mc, ResourceLocation r, int x, int y, int size, boolean smoothUp) {
        picture(mc, r, x, y, size, size, smoothUp);
    }

    static void picture(Minecraft mc, ResourceLocation r, int x, int y, int w, int h) {
        picture(mc, r, x, y, w, h, false);
    }

    private static void picture(Minecraft mc, ResourceLocation r, int x, int y, int w, int h, boolean smoothUp) {
        mc.getTextureManager().bindTexture(r);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR); // smooth when drawn smaller than the file
        if (smoothUp) {
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        }
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        Tessellator t = Tessellator.instance;
        t.startDrawingQuads();
        t.addVertexWithUV(x, y + h, 0.0, 0.0, 1.0);
        t.addVertexWithUV(x + w, y + h, 0.0, 1.0, 1.0);
        t.addVertexWithUV(x + w, y, 0.0, 1.0, 0.0);
        t.addVertexWithUV(x, y, 0.0, 0.0, 0.0);
        t.draw();
    }

    /** Small pixel arrow pointing up (dir -1) or down (1), centred on x. */
    static final int ARROW = 0xFFF2D21C;

    /** A list row like the Players menu's: slot fill, lighter with a dark line above and below when pointed at. Returns whether it is. */
    static boolean row(GuiButton b, int mx, int my) {
        boolean over = mx >= b.xPosition && my >= b.yPosition && mx < b.xPosition + b.width && my < b.yPosition + b.height;
        b.field_82253_i = over;
        // like the console editions: each row a stone button, the chosen one blue (its text then yellow: NAME_LIT)
        GuiSlot.mcplusButton(Minecraft.getMinecraft(), b.xPosition, b.yPosition, b.width, b.height, over && b.enabled);
        return over;
    }

    /** Text on a chosen (blue) row, and on one not chosen. */
    static final int NAME_LIT = 0xFFFFA0;
    static final int NAME = 0xE0E0E0;
    /** Lesser dark text on a light panel (notes, hints). */
    static final int TEXT_DIM = 0x606060;

    /** A rename window (Rename World, Rename Screenshot) with Menu Style LCE: its height, and its top (centred). */
    static final int RENAME_H = 132;

    static int renameTop(int height) {
        return (height - RENAME_H) / 2;
    }

    /** The rename window: title, the label over the name box; the box and the two buttons sit inside it. */
    static void renameWindow(FontRenderer fr, int width, int height, String title, String label) {
        int y = renameTop(height);
        panel(width / 2 - 112, y, 224, RENAME_H);
        centred(fr, title, width / 2 - 100, 200, y + 9, TEXT);
        fr.drawString(label, width / 2 - 100, y + 30, TEXT_DIM);
    }

    /** Menu Style LCE (Misc): menus without a world, Controls and Button Mapping in the console look. */
    static boolean lce() {
        return McplusOptions.menuPanorama;
    }

    /** An LCE row: one wide stone button with its name on the left (blue and yellow when lit). */
    static void buttonRow(Minecraft mc, int x, int y, int w, String name, boolean lit) {
        GuiSlot.mcplusButton(mc, x, y, w, 20, lit);
        mc.fontRenderer.drawStringWithShadow(name, x + 6, y + 6, lit ? NAME_LIT : NAME);
    }

    static void arrow(int x, int y, int dir, int color) {
        for (int r = 0; r < 4; r++) {
            int w = dir < 0 ? r : 3 - r;
            Gui.drawRect(x - w, y + r, x + w + 1, y + r + 1, color);
        }
    }

    /** The console editions' little yellow "!" in the corner of a slot. */
    static void badge(int x, int y) {
        Gui.drawRect(x, y, x + 8, y + 9, BLACK);
        Gui.drawRect(x + 1, y + 1, x + 7, y + 8, ARROW);
        Gui.drawRect(x + 3, y + 2, x + 5, y + 5, BLACK);
        Gui.drawRect(x + 3, y + 6, x + 5, y + 7, BLACK);
    }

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

    /** The console editions' pixel-art wooden block (our picture), for building blocks. */
    private static final ResourceLocation WOOD_BLOCK = new ResourceLocation("textures/mcplus/structures_block.png");

    /** A category icon fitted into a size x size square centred on (cx, cy). Building blocks show a wooden block. */
    static void icon(Minecraft mc, ResourceLocation r, int cx, int cy, int size) {
        if (r.getResourcePath().endsWith("crafting/structures.png")) {
            picture(mc, WOOD_BLOCK, cx - size / 2, cy - size / 2, size);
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

    /** Left edge of tab c of n spread over the whole width of a panel (the last one ends at its right edge). */
    static int tabLeft(int x, int w, int n, int c) {
        return x + c * w / n;
    }

    /**
     * A panel with tabs along its top (the panel's top edge at y + TAB_H), side by side across its whole width
     * with rounded tops; the chosen one is taller, in the panel's colours, and opens into it.
     */
    static void tabs(Minecraft mc, ResourceLocation[] icons, int chosen, int x, int y, int w, int h) {
        int n = icons.length;
        tabs(n, TAB_H, chosen, x, y, w, h);
        // every icon the same size, centred in the part of its tab that shows
        for (int c = 0; c < n; c++) {
            int tx = tabLeft(x, w, n, c);
            int tw = tabLeft(x, w, n, c + 1) - tx;
            int size = Math.min(TAB_H - 10, tw - 10);
            icon(mc, icons[c], tx + tw / 2, c == chosen ? y + TAB_H / 2 + 1 : y + TAB_H / 2 + 2, size);
        }
    }

    /** The same without pictures, the tabs this high. */
    static void tabs(int n, int tabH, int chosen, int x, int y, int w, int h) {
        for (int c = 0; c < n; c++) {
            if (c != chosen) {
                int tx = tabLeft(x, w, n, c);
                shape(tx, y + 2, tabLeft(x, w, n, c + 1) - tx, tabH - 2, false, 0xFFD0D0D0, 0xFFA1A1A1, 0xFF5A5A5A);
            }
        }
        panel(x, y + tabH, w, h - tabH);
        int sx = tabLeft(x, w, n, chosen);
        int sr = tabLeft(x, w, n, chosen + 1);
        shape(sx, y, sr - sx, tabH, false, WHITE, FILL, SHADE);
        // where the tab meets the panel: no edge, its bevels run on into the panel's
        for (int j = 0; j < 3; j++) {
            int ry = y + tabH + j;
            Gui.drawRect(sx + 1, ry, sr - 1, ry + 1, FILL);
            Gui.drawRect(sx + 1, ry, sx + 3, ry + 1, WHITE);
            Gui.drawRect(sx, ry, sx + 1, ry + 1, sx == x || j == 0 ? BLACK : WHITE);
            if (sr == x + w) {
                Gui.drawRect(sr - 3, ry, sr - 1, ry + 1, SHADE);
            }
            Gui.drawRect(sr - 1, ry, sr, ry + 1, sr == x + w || j == 0 ? BLACK : WHITE);
        }
    }
}
