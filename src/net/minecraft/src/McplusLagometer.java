package net.minecraft.src;

import org.lwjgl.opengl.GL11;

/** mcplus: frame time graph (Other > Lagometer, shown with F3) and the small FPS counter. */
public final class McplusLagometer {
    private static final long[] frames = new long[240];
    private static int pos;
    private static long last;

    private McplusLagometer() {}

    /** Called once per frame. */
    public static void frame() {
        long now = System.nanoTime();
        if (last != 0) {
            frames[pos] = now - last;
            pos = (pos + 1) % frames.length;
        }
        last = now;
    }

    public static void drawHud(Minecraft mc, FontRenderer font, int w, int h) {
        if (McplusOptions.overlay >= 1 && !mc.gameSettings.showDebugInfo) {
            font.drawStringWithShadow(Minecraft.mcplusFps() + " fps", 2, 2, 0xFFFFFF);
        }
        if (McplusOptions.overlay < 2) {
            return;
        }
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        Tessellator t = Tessellator.instance;
        t.startDrawingQuads();
        int base = h - 1;
        int scale = Math.max(1, h / 4); // pixels for 1/30 s
        for (int i = 0; i < frames.length; i++) {
            long ns = frames[(pos + i) % frames.length];
            if (ns == 0) {
                continue;
            }
            int bar = (int) Math.min(h / 2, ns * scale / 33333333L);
            int c = ns < 16666667L ? 0x40C040 : ns < 33333333L ? 0xE0C040 : 0xE04040; // under 60, under 30, slower
            t.setColorRGBA_I(c, 200);
            t.addVertex(i, base - bar, 0.0);
            t.addVertex(i, base, 0.0);
            t.addVertex(i + 1, base, 0.0);
            t.addVertex(i + 1, base - bar, 0.0);
        }
        // 60 and 30 fps guide lines
        for (int k = 1; k <= 2; k++) {
            int y = base - scale * k / 2;
            t.setColorRGBA_I(0xFFFFFF, 90);
            t.addVertex(0, y, 0.0);
            t.addVertex(0, y + 1, 0.0);
            t.addVertex(frames.length, y + 1, 0.0);
            t.addVertex(frames.length, y, 0.0);
        }
        t.draw();
        GL11.glEnable(GL11.GL_TEXTURE_2D);
    }
}
