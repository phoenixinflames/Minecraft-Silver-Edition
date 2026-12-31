package net.minecraft.src;

import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

/**
 * mcplus: name tags. Drawn after the smooth fog pass instead of with the mobs: drawn with them, the fog pass treated
 * the see-through tag as whatever lay behind it (its background showed far terrain and parts of it faded or vanished).
 *
 * A tag can have several lines (the score under a name, a name too long for one line): they share one background and
 * one console frame. Tags face the screen exactly, whatever the camera does (view bobbing, riding, front view).
 */
final class McplusLabels {
    /** True while the world's mobs are drawn and the smooth fog will run after them. */
    static boolean collecting;
    /** Blocks for each of the font's pixels. */
    static final float SCALE = 0.016666668F * 1.6F;
    /** Longer lines than this (font pixels) wrap. */
    private static final int WRAP = 160;
    private static final FloatBuffer VIEW = BufferUtils.createFloatBuffer(16);
    private static final List<Object[]> queue = new ArrayList<Object[]>();

    private McplusLabels() {
    }

    /** Draws a tag at a camera-relative place now, or after the fog pass. Hidden: sneaking (no frame, behind walls out of sight). */
    static void label(FontRenderer font, EntityLivingBase e, String text, double x, double y, double z, boolean hidden) {
        if (McplusShaderWorld.inShadow) {
            return;
        }
        if (collecting) {
            queue.add(new Object[] {font, e, text, x, y, z, hidden});
        } else {
            draw(font, e, text, x, y, z, hidden);
        }
    }

    /** After the fog pass: draws the tags kept while the mobs were drawn. */
    static void flush() {
        collecting = false;
        if (queue.isEmpty()) {
            return;
        }
        for (Object[] q : queue) {
            draw((FontRenderer) q[0], (EntityLivingBase) q[1], (String) q[2], (Double) q[3], (Double) q[4], (Double) q[5], (Boolean) q[6]);
        }
        queue.clear();
        RenderHelper.disableStandardItemLighting(); // each tag turns lighting back on at its end
    }

    /**
     * Pushes a matrix that puts 0,0 at this camera-relative point, x to the right and y down the screen, flat to the
     * screen from any angle.
     */
    static void face(double x, double y, double z, float scale) {
        VIEW.clear();
        GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX, VIEW);
        double ex = VIEW.get(0) * x + VIEW.get(4) * y + VIEW.get(8) * z + VIEW.get(12);
        double ey = VIEW.get(1) * x + VIEW.get(5) * y + VIEW.get(9) * z + VIEW.get(13);
        double ez = VIEW.get(2) * x + VIEW.get(6) * y + VIEW.get(10) * z + VIEW.get(14);
        GL11.glPushMatrix();
        GL11.glLoadIdentity();
        GL11.glTranslated(ex, ey, ez);
        GL11.glScalef(scale, -scale, -scale);
    }

    /** The lines a tag's text is drawn as. */
    static List<String> lines(FontRenderer font, String text) {
        List<String> out = new ArrayList<String>();
        for (String part : text.split("\n")) {
            if (font.getStringWidth(part) <= WRAP) {
                out.add(part);
            } else {
                for (Object l : font.listFormattedStringToWidth(part, WRAP)) {
                    out.add(((String) l).trim());
                }
            }
        }
        return out;
    }

    private static void draw(FontRenderer font, EntityLivingBase e, String text, double x, double y, double z, boolean hidden) {
        List<String> lines = lines(font, text);
        int half = 0;
        for (String l : lines) {
            half = Math.max(half, font.getStringWidth(l) / 2);
        }
        int base = !hidden && text.equals("deadmau5") ? -10 : 0; // the last line's top
        int top = base - (lines.size() - 1) * 9;
        face(x, y, z, SCALE);
        GL11.glNormal3f(0.0F, 1.0F, 0.0F);
        GL11.glDisable(GL11.GL_LIGHTING);
        if (hidden) {
            GL11.glTranslatef(0.0F, 0.25F / SCALE, 0.0F);
        } else {
            GL11.glDisable(GL11.GL_DEPTH_TEST);
        }
        GL11.glDepthMask(false);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(770, 771);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        Tessellator t = Tessellator.instance;
        t.startDrawingQuads();
        t.setColorRGBA_F(0.0F, 0.0F, 0.0F, 0.25F);
        rect(t, -half - 1, top - 1, half + 1, base + 8);
        if (!hidden && e instanceof EntityPlayer && McplusOptions.consoleNameTags) {
            // a frame in the player's colour, like the console editions (same as their map arrow)
            t.setColorRGBA_I(McplusPlayerColors.of(e.getEntityName()), 200);
            int l = -half - 2, r = half + 2, u = top - 2, d = base + 9;
            rect(t, l, u, r, u + 1);
            rect(t, l, d - 1, r, d);
            rect(t, l, u + 1, l + 1, d - 1);
            rect(t, r - 1, u + 1, r, d - 1);
        }
        t.draw();
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        if (!hidden && e instanceof EntityPlayer && McplusLag.lagging(e.getEntityName())) {
            McplusLag.icon(-5.5, top - 13);
            GL11.glEnable(GL11.GL_BLEND);
        }
        text(font, lines, top, 553648127); // faint, through walls
        GL11.glDepthMask(true);
        if (!hidden) {
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            text(font, lines, top, -1);
        }
        GL11.glEnable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        GL11.glPopMatrix();
    }

    private static void text(FontRenderer font, List<String> lines, int y, int colour) {
        for (String l : lines) {
            font.drawString(l, -font.getStringWidth(l) / 2, y, colour);
            y += 9;
        }
    }

    private static void rect(Tessellator t, double x0, double y0, double x1, double y1) {
        t.addVertex(x0, y0, 0.0);
        t.addVertex(x0, y1, 0.0);
        t.addVertex(x1, y1, 0.0);
        t.addVertex(x1, y0, 0.0);
    }
}
