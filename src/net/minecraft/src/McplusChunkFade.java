package net.minecraft.src;

import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

/**
 * mcplus: newly loaded chunks fade in instead of popping in. A chunk that is still fading is drawn
 * after the finished ones, with its alpha multiplied by a constant on the lightmap texture unit
 * (fixed-function "combine"), so solid blocks blend over the sky/terrain behind them and water fades
 * too. Rebuilds of chunks already on screen (placing blocks, light changes) never fade.
 * Chunks leaving the render distance fade out: the renderer hands its display lists to a "ghost" that
 * keeps drawing them where they were, fading away, and takes spare lists for its new place.
 */
public final class McplusChunkFade {
    private static final FloatBuffer COLOR = GLAllocation.createDirectFloatBuffer(16);

    private McplusChunkFade() {}

    /** A chunk that left the render distance, still drawn while it fades out. */
    private static final class Ghost {
        final int base;
        final int x, y, z;
        final boolean[] has;
        final long start = Minecraft.getSystemTime();

        Ghost(int base, int x, int y, int z, boolean[] has) {
            this.base = base;
            this.x = x;
            this.y = y;
            this.z = z;
            this.has = has;
        }

        float alpha() {
            long d = durationMs();
            return d <= 0L ? 0.0F : 1.0F - (Minecraft.getSystemTime() - this.start) / (float) d;
        }
    }

    private static final List<Ghost> GHOSTS = new ArrayList<Ghost>();
    /** Display lists (3 each) made for renderers whose own went to a ghost; FREE are the unused ones. */
    private static final List<Integer> EXTRA = new ArrayList<Integer>();
    private static final List<Integer> FREE = new ArrayList<Integer>();

    /** This frame the player is somewhere else: nothing fades out, every renderer keeps its lists. */
    static boolean jumped;

    /** A renderer moves away from a chunk it was showing: its lists become a fading ghost; returns its new lists. */
    static int ghost(int base, int x, int y, int z, boolean solid, boolean translucent, boolean glass) {
        GHOSTS.add(new Ghost(base, x, y, z, new boolean[] {solid, translucent, glass}));
        if (FREE.isEmpty()) {
            int b = GLAllocation.generateDisplayLists(3);
            EXTRA.add(b);
            return b;
        }
        return FREE.remove(FREE.size() - 1);
    }

    /** All renderers were remade (new world, render distance): they use their original lists again. */
    static void reset() {
        GHOSTS.clear();
        FREE.clear();
        FREE.addAll(EXTRA);
    }

    private static void alpha(float a) {
        COLOR.clear();
        COLOR.put(1.0F).put(1.0F).put(1.0F).put(a).flip();
        GL11.glTexEnv(GL11.GL_TEXTURE_ENV, GL11.GL_TEXTURE_ENV_COLOR, COLOR);
        // cut-outs (grass, flowers, leaves) are cut at alpha 0.1: scale that with the fade, or they'd vanish
        // until the fade is nearly done and then pop in
        GL11.glAlphaFunc(GL11.GL_GREATER, 0.1F * a);
        McplusColorLight.fade(a);
        McplusShaderWorld.fade(a);
    }

    private static void drawOne(int list, int x, int y, int z, float a, double vx, double vy, double vz) {
        alpha(a);
        GL11.glPushMatrix();
        GL11.glTranslatef((float) (x - vx), (float) (y - vy), (float) (z - vz));
        McplusChunkVbo.draw(list);
        GL11.glPopMatrix();
    }

    private static float ease(float a) {
        a = Math.max(0.0F, Math.min(1.0F, a));
        return a * a * (3.0F - 2.0F * a);
    }

    /** Solid chunks equally far into their fade, in one go (one by one they cost a tenth of a frame when flying). */
    private static final class Batch {
        int x, y, z, level, n;
        int[] ids = new int[64];
    }

    /** Steps a fade is drawn in. */
    private static final int LEVELS = 32;
    private static final List<Batch> BATCHES = new ArrayList<Batch>();
    private static int batches;

    private static void batch(int list, int x, int y, int z, float a) {
        int level = Math.max(1, Math.round(a * LEVELS));
        Batch b = null;
        for (int i = 0; i < batches && b == null; i++) {
            Batch c = BATCHES.get(i);
            if (c.level == level && c.x == x && c.y == y && c.z == z) {
                b = c;
            }
        }
        if (b == null) {
            if (batches == BATCHES.size()) {
                BATCHES.add(new Batch());
            }
            b = BATCHES.get(batches++);
            b.x = x;
            b.y = y;
            b.z = z;
            b.level = level;
            b.n = 0;
        }
        if (b.n == b.ids.length) {
            b.ids = java.util.Arrays.copyOf(b.ids, b.n * 2);
        }
        b.ids[b.n++] = list;
    }

    private static void drawSolid(List<WorldRenderer> fading, boolean ghosts, double vx, double vy, double vz, boolean faded) {
        batches = 0;
        for (WorldRenderer wr : fading) {
            int list = wr.getGLCallListForPass(0);
            if (list >= 0) {
                batch(list, wr.posXMinus, wr.posYMinus, wr.posZMinus, faded ? ease(wr.mcplusFade()) : 1.0F);
            }
        }
        for (Ghost g : ghosts ? GHOSTS : java.util.Collections.<Ghost>emptyList()) {
            if (g.has[0]) {
                batch(g.base, g.x, g.y, g.z, faded ? ease(g.alpha()) : 1.0F);
            }
        }
        for (int i = 0; i < batches; i++) {
            Batch b = BATCHES.get(i);
            alpha(b.level / (float) LEVELS);
            GL11.glPushMatrix();
            GL11.glTranslatef((float) (b.x - vx), (float) (b.y - vy), (float) (b.z - vz));
            McplusChunkVbo.drawAll(java.nio.IntBuffer.wrap(b.ids), 0, b.n);
            GL11.glPopMatrix();
        }
    }

    private static void drawAll(List<WorldRenderer> fading, boolean ghosts, int pass, double vx, double vy, double vz, boolean faded) {
        if (pass == 0) {
            drawSolid(fading, ghosts, vx, vy, vz, faded);
            return;
        }
        for (WorldRenderer wr : fading) {
            int list = wr.getGLCallListForPass(pass);
            if (list >= 0) {
                drawOne(list, wr.posXMinus, wr.posYMinus, wr.posZMinus, faded ? ease(wr.mcplusFade()) : 1.0F, vx, vy, vz);
            }
        }
        for (Ghost g : ghosts ? GHOSTS : java.util.Collections.<Ghost>emptyList()) {
            if (g.has[pass]) {
                drawOne(g.base + pass, g.x, g.y, g.z, faded ? ease(g.alpha()) : 1.0F, vx, vy, vz);
            }
        }
    }

    /** Drops ghosts that finished fading (their lists become spare); true if any are left to draw. */
    static boolean hasGhosts() {
        GHOSTS.removeIf(g -> g.alpha() <= 0.0F && FREE.add(g.base)); // (one by one took 5 ms after a teleport)
        return !GHOSTS.isEmpty();
    }

    /** Until when chunks appear at once (everything fading at once washed the land out). */
    private static long noFadeUntil;

    /** A world just opened or the player jumped far: chunks appear at once for 2.5 s. */
    static void holdFades() {
        noFadeUntil = Minecraft.getSystemTime() + 2500L;
    }

    /** When a chunk showing for the first time starts fading in, or 0 for at once. */
    static long startFor(WorldRenderer wr) {
        if (durationMs() <= 0L) {
            return 0L;
        }
        long now = Minecraft.getSystemTime();
        if (now < noFadeUntil) {
            return 0L;
        }
        EntityLivingBase e = Minecraft.getMinecraft().renderViewEntity;
        if (e != null && wr.distanceToEntitySquared(e) < 32.0F * 32.0F) {
            return 0L; // right around the player: no see-through land underfoot
        }
        return now;
    }

    private static final long SMOOTH = Long.getLong("mcplus.fade", 750L);

    /** Fade length in ms for the current setting (0 = off). */
    static long durationMs() {
        return McplusOptions.chunkFade == 0 || !McplusShaderWorld.gameFog() ? 0L : McplusOptions.chunkFade == 1 ? 300L : SMOOTH;
    }

    /** Draws the chunks that are still fading in, for one render pass (0 solid, 1 translucent, 2 glass). */
    static void draw(Minecraft mc, List<WorldRenderer> fading, boolean ghosts, int pass, double partial, double vx, double vy, double vz) {
        mc.entityRenderer.enableLightmap(partial);
        OpenGlHelper.setActiveTexture(OpenGlHelper.lightmapTexUnit);
        GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL11.GL_TEXTURE_ENV_MODE, GL13.GL_COMBINE);
        GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL13.GL_COMBINE_RGB, GL11.GL_MODULATE);
        GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL13.GL_SOURCE0_RGB, GL13.GL_PREVIOUS);
        GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL13.GL_OPERAND0_RGB, GL11.GL_SRC_COLOR);
        GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL13.GL_SOURCE1_RGB, GL11.GL_TEXTURE);
        GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL13.GL_OPERAND1_RGB, GL11.GL_SRC_COLOR);
        GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL13.GL_COMBINE_ALPHA, GL11.GL_MODULATE);
        GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL13.GL_SOURCE0_ALPHA, GL13.GL_PREVIOUS);
        GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL13.GL_OPERAND0_ALPHA, GL11.GL_SRC_ALPHA);
        GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL13.GL_SOURCE1_ALPHA, GL13.GL_CONSTANT);
        GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL13.GL_OPERAND1_ALPHA, GL11.GL_SRC_ALPHA);
        McplusChunkVbo.begin();
        if (pass == 0) {
            // depth first (full alpha so cut-outs like leaves still cut), so only the front surface blends:
            // otherwise a half-faded chunk shows its own hidden insides
            GL11.glColorMask(false, false, false, false);
            drawAll(fading, ghosts, pass, vx, vy, vz, false);
            GL11.glColorMask(true, true, true, true);
            GL11.glEnable(GL11.GL_BLEND);
            if (McplusShaderWorld.drawing()) {
                McplusShaderWorld.fadeBlend();
            } else {
                GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            }
        }
        drawAll(fading, ghosts, pass, vx, vy, vz, true);
        McplusShaderWorld.fade(1.0F);
        GL11.glAlphaFunc(GL11.GL_GREATER, 0.1F);
        if (pass == 0) {
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL11.glDisable(GL11.GL_BLEND);
        }
        McplusChunkVbo.end();
        GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL11.GL_TEXTURE_ENV_MODE, GL11.GL_MODULATE);
        OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
        mc.entityRenderer.disableLightmap(partial);
    }
}
