package net.minecraft.src;

import org.lwjgl.opengl.GL11;

/**
 * mcplus: Beta Chests: a chest as a whole block, from the pictures of the chest's own model (so any texture pack's), where a
 * side is 14 pixels wide and 15 high: some in the middle are shown twice. Drawn where ModelChest is: y goes down, the front is at z 0.
 */
final class McplusBetaChest {
    /** From, to in the picture, from, to on the chest. */
    private static final int[][] FOURTEEN = {{0, 4, 0, 4}, {4, 5, 4, 6}, {5, 9, 6, 10}, {9, 10, 10, 12}, {10, 14, 12, 16}};
    private static final int[][] THIRTY = {{0, 9, 0, 9}, {9, 10, 9, 11}, {10, 20, 11, 21}, {20, 21, 21, 23}, {21, 30, 23, 32}};
    /** Down a side: the lid's 5 rows, then the box's 10 (they start 19 further down in the picture). */
    private static final int[][] DOWN = {{14, 19, 0, 5}, {33, 37, 5, 9}, {37, 38, 9, 11}, {38, 43, 11, 16}};

    private McplusBetaChest() {}

    /** With the chest's picture bound. */
    static void draw(boolean large) {
        int w = large ? 32 : 16, pw = large ? 30 : 14, tex = large ? 128 : 64;
        int[][] wide = large ? THIRTY : FOURTEEN;
        GL11.glPushMatrix();
        GL11.glScalef(0.0625F, 0.0625F, 0.0625F);
        Tessellator t = Tessellator.instance;
        t.startDrawingQuads();
        face(t, tex, 0, 0, 0, 1, 0, 0, 0, 1, 0, 14, 0, wide, DOWN); // front
        face(t, tex, w, 0, 16, -1, 0, 0, 0, 1, 0, 28 + pw, 0, wide, DOWN); // back
        face(t, tex, w, 0, 0, 0, 0, 1, 0, 1, 0, 14 + pw, 0, FOURTEEN, DOWN);
        face(t, tex, 0, 0, 16, 0, 0, -1, 0, 1, 0, 0, 0, FOURTEEN, DOWN);
        face(t, tex, 0, 0, 16, 1, 0, 0, 0, 0, -1, 14, 0, wide, FOURTEEN); // top
        face(t, tex, 0, 16, 0, 1, 0, 0, 0, 0, 1, 14 + pw, 19, wide, FOURTEEN); // bottom
        t.setNormal(0.0F, 0.0F, -1.0F); // the lock, a quarter of a pixel in front
        quad(t, tex, w / 2 - 1, 3, -0.25F, 1, 0, 0, 0, 1, 0, 1, 1, new int[] {0, 2, 0, 2}, new int[] {0, 4, 0, 4});
        t.draw();
        GL11.glPopMatrix();
    }

    /** From the corner x, y, z along u and v (whose picture starts at pu, pv). */
    private static void face(Tessellator t, int tex, float x, float y, float z, int ux, int uy, int uz, int vx, int vy, int vz, int pu, int pv, int[][] us, int[][] vs) {
        t.setNormal(vy * uz - vz * uy, vz * ux - vx * uz, vx * uy - vy * ux);
        for (int[] v : vs) {
            for (int[] u : us) {
                quad(t, tex, x, y, z, ux, uy, uz, vx, vy, vz, pu, pv, u, v);
            }
        }
    }

    private static void quad(Tessellator t, int tex, float x, float y, float z, int ux, int uy, int uz, int vx, int vy, int vz, int pu, int pv, int[] u, int[] v) {
        for (int i = 0; i < 4; i++) {
            int a = i > 1 ? 1 : 0, b = i == 1 || i == 2 ? 1 : 0, du = u[2 + a], dv = v[2 + b];
            t.addVertexWithUV(x + ux * du + vx * dv, y + uy * du + vy * dv, z + uz * du + vz * dv, (pu + u[a]) / (double) tex, (pv + v[b]) / 64.0);
        }
    }
}
