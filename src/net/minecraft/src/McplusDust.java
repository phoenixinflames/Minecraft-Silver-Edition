package net.minecraft.src;

import org.lwjgl.opengl.GL11;

/** mcplus: Silver Shaders' Dust in Light: specks that drift in a box round the camera and show where lamps shine. */
final class McplusDust {
    private static final int MANY = 1200;
    /** The box is so many blocks wide; it wraps round the camera, faded out before its sides. */
    private static final double BOX = 16.0;
    private static final float[] PLACE = new float[MANY * 3], COLOUR = new float[MANY * 3], TINT = new float[3];
    private static int turn;

    static {
        java.util.Random r = new java.util.Random(164L);
        for (int i = 0; i < PLACE.length; i++) {
            PLACE[i] = r.nextFloat() * (float) BOX;
        }
    }

    private McplusDust() {}

    private static double near(double v, double camera) {
        v -= camera;
        return v - Math.floor(v / BOX + 0.5) * BOX;
    }

    /** view: from the camera's directions to the world's. */
    static void draw(World w, double x, double y, double z, float[] view, float time, float strength) {
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
        GL11.glDepthMask(false);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_ALPHA_TEST);
        GL11.glDisable(GL11.GL_CULL_FACE);
        Tessellator t = Tessellator.instance;
        t.startDrawingQuads();
        turn = turn + 1 & 7;
        for (int i = 0; i < MANY; i++) {
            float own = i * 0.618F;
            double dx = near(PLACE[i * 3] + Math.sin(time * 0.11 + own) * 0.9 + time * 0.03, x);
            double dy = near(PLACE[i * 3 + 1] + Math.sin(time * 0.17 + own * 1.7) * 0.4 - time * 0.02, y);
            double dz = near(PLACE[i * 3 + 2] + Math.cos(time * 0.13 + own * 1.3) * 0.9, z);
            if ((i & 7) == turn) {
                light(w, i * 3, x + dx, y + dy, z + dz);
            }
            float far = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            float a = strength * Math.min(1.0F, Math.max(0.0F, (7.8F - far) / 3.0F)) * Math.min(1.0F, Math.max(0.0F, (far - 0.4F) / 0.8F)) * (0.6F + 0.4F * MathHelper.sin(time * 0.8F + own * 5.0F));
            if (a < 0.01F || COLOUR[i * 3] < 0.01F) {
                continue;
            }
            float s = 0.008F + (i & 3) * 0.003F, rx = view[0] * s, ry = view[1] * s, rz = view[2] * s, ux = view[4] * s, uy = view[5] * s, uz = view[6] * s;
            t.setColorRGBA_F(COLOUR[i * 3], COLOUR[i * 3 + 1], COLOUR[i * 3 + 2], a);
            t.addVertex(dx - rx - ux, dy - ry - uy, dz - rz - uz);
            t.addVertex(dx + rx - ux, dy + ry - uy, dz + rz - uz);
            t.addVertex(dx + rx + ux, dy + ry + uy, dz + rz + uz);
            t.addVertex(dx - rx + ux, dy - ry + uy, dz - rz + uz);
        }
        t.draw();
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_ALPHA_TEST);
        GL11.glEnable(GL11.GL_CULL_FACE);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glDepthMask(true);
    }

    /** How brightly lamps shine on a speck (each looks again every eighth frame). */
    private static void light(World w, int to, double x, double y, double z) {
        int bx = MathHelper.floor_double(x), by = MathHelper.floor_double(y), bz = MathHelper.floor_double(z);
        int block = w.getSavedLightValue(EnumSkyBlock.Block, bx, by, bz);
        float much = Math.max(0, block - 8) / 7.0F; // (within about 6 blocks of a torch, as the haze)
        much *= w.getBlockMaterial(bx, by, bz).isLiquid() ? 0.0F : much;
        boolean tinted = much > 0.0F && McplusColorLight.tintColour(w, x, y, z, block << 4, TINT);
        COLOUR[to] = much * (tinted ? TINT[0] : 1.0F);
        COLOUR[to + 1] = much * (tinted ? TINT[1] : 0.93F);
        COLOUR[to + 2] = much * (tinted ? TINT[2] : 0.8F);
    }
}
