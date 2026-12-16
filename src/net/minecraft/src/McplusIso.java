package net.minecraft.src;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.File;
import java.nio.Buffer;
import java.nio.IntBuffer;
import javax.imageio.ImageIO;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GLContext;

/**
 * mcplus: isometric screenshot mode (pause menu). An orthographic camera looks down at a point near the player
 * from a turnable angle; no HUD, hand, sky, clouds or weather, and every culling trick off so nothing pops out.
 * The underground at the edge of the loaded world is covered in black (no peeking at caves), fog fades out from
 * the middle of the view (`McplusIsoFog`), and Layer cuts away everything from the ceiling of the player's room up.
 * Screenshots are drawn in tiles (the ortho view cut into n x n pieces) so they can be bigger than the window.
 */
final class McplusIso {
    static final float ISO_TILT = 30.0F;
    static final float TOP_TILT = 90.0F;
    static final float STEP = 45.0F; // diagonal, head on, diagonal...
    static final int[] SCALES = {1, 2, 4};
    /** Time of Day choices (the /time words), -1 = the world's own. */
    static final long[] TIMES = {-1L, 1000L, 12000L, 13000L, 18000L};
    static final String[] TIME_NAMES = {"Default", "Day", "Sunset", "Night", "Midnight"};

    static volatile boolean active;
    /** The point in the middle of the view. */
    static double cx, cy, cz;
    /** Shown angles, easing towards the targets. */
    static float yaw, pitch, targetYaw, targetPitch;
    /** Half the view's height in blocks. */
    static float zoom = 40.0F;
    /** Time of day shown (client only), or -1 for the world's own. */
    static long time = -1L;
    static int fog = 100;
    static boolean showPlayer = true;
    static int scale = 2;
    /** Layer: blocks from this height up are left out of the chunk meshes (and clipped), or MAX_VALUE. */
    static volatile int cutY = Integer.MAX_VALUE;
    /** The lightmap needs remaking once more after leaving (Time of Day while the game is paused). */
    static boolean relight;

    static boolean captureWanted;
    static volatile boolean saving;
    /** A finished save's message, taken by the screen. */
    static volatile String done;

    /** This frame's ortho box and camera distance (for the fog pass). */
    static double boxL, boxR, boxB, boxT, dist;
    /** The loaded, drawn area in blocks (x0, z0, x1, z1). */
    static int areaX0, areaZ0, areaX1, areaZ1;

    private static int tile = -1;
    private static int tiles = 1;
    private static int oldPerspective;
    private static IntBuffer pixels;
    /** Black walls: x0, z0, x1, z1, top per column side. */
    private static float[] walls = new float[0];
    private static int wallCount;
    private static int wallsAge = 1000;

    private McplusIso() {
    }

    static void enter(Minecraft mc) {
        if (active) {
            return;
        }
        active = true;
        oldPerspective = mc.gameSettings.thirdPersonView;
        reset(mc);
        time = -1L;
        wallsAge = 1000;
        applyPlayer(mc);
    }

    static void exit(Minecraft mc) {
        if (!active) {
            return;
        }
        active = false;
        time = -1L;
        relight = true;
        captureWanted = false;
        mc.gameSettings.thirdPersonView = oldPerspective;
        if (cutY != Integer.MAX_VALUE) {
            cutY = Integer.MAX_VALUE;
            mc.renderGlobal.loadRenderers(); // the cut-away blocks back
        }
    }

    /** Centred on the player, facing the way they look (nearest diagonal), isometric, default zoom. */
    static void reset(Minecraft mc) {
        EntityLivingBase e = mc.thePlayer;
        cx = e.posX;
        cy = e.posY;
        cz = e.posZ;
        float y = Math.round((e.rotationYaw - 45.0F) / 90.0F) * 90.0F + 45.0F;
        yaw = targetYaw = y;
        pitch = targetPitch = ISO_TILT;
        zoom = Math.min(40.0F, maxZoom(mc));
    }

    static void applyPlayer(Minecraft mc) {
        mc.gameSettings.thirdPersonView = showPlayer ? 1 : 0; // the player is drawn only outside first person
    }

    static boolean layer() {
        return cutY != Integer.MAX_VALUE;
    }

    /** Layer on: cut from the ceiling over the player's head (in the open: nothing). */
    static void setLayer(Minecraft mc, boolean on) {
        int cut = Integer.MAX_VALUE;
        if (on) {
            EntityLivingBase e = mc.thePlayer;
            int x = MathHelper.floor_double(e.posX);
            int z = MathHelper.floor_double(e.posZ);
            int feet = MathHelper.floor_double(e.boundingBox.minY);
            cut = Integer.MAX_VALUE; // nothing over the player's head: nothing cut
            for (int y = feet + 1; y < Math.min(256, feet + 40); y++) {
                Block b = Block.blocksList[mc.theWorld.getBlockId(x, y, z)];
                if (b != null && b.blockMaterial.blocksMovement() && b.blockMaterial != Material.leaves) {
                    cut = y;
                    break;
                }
            }
        }
        if (cut != cutY) {
            cutY = cut;
            wallsAge = 1000;
            mc.renderGlobal.loadRenderers(); // remake the chunk meshes without the cut blocks
        }
    }

    /** Blocks from the player to the edge of the loaded world. */
    static float radius(Minecraft mc) {
        return Math.max(2, mc.gameSettings.mcplusRenderChunks) * 16.0F;
    }

    static float maxZoom(Minecraft mc) {
        return radius(mc);
    }

    static void zoomBy(Minecraft mc, float factor) {
        zoom = Math.max(3.0F, Math.min(maxZoom(mc), zoom * factor));
    }

    /** Moves the centre by screen amounts (fractions of the view's height; up = away from the camera). */
    static void pan(Minecraft mc, float right, float up) {
        double r = Math.toRadians(yaw);
        double fx = -Math.sin(r);
        double fz = Math.cos(r);
        // a step along the ground looks shorter the flatter the view
        double s = 2.0 * zoom;
        double ahead = up * s / Math.max(0.3, Math.sin(Math.toRadians(pitch)));
        cx += -Math.cos(r) * right * s + fx * ahead; // screen right is (-cos, -sin) on the ground
        cz += -Math.sin(r) * right * s + fz * ahead;
        // stay over the loaded world
        EntityLivingBase e = mc.thePlayer;
        double lim = radius(mc) - 8.0;
        double dx = cx - e.posX;
        double dz = cz - e.posZ;
        double d = Math.sqrt(dx * dx + dz * dz);
        if (d > lim) {
            cx = e.posX + dx * lim / d;
            cz = e.posZ + dz * lim / d;
        }
    }

    /** A step round (45 degrees: diagonal, head on, ...), lining back up with the steps after a free turn. */
    static void step(int dir) {
        float t = Math.round(targetYaw / STEP) * STEP;
        targetYaw = t == targetYaw || Math.signum(t - targetYaw) != dir ? t + dir * STEP : t;
    }

    static void tiltTo(float p) {
        targetPitch = Math.max(10.0F, Math.min(90.0F, p));
    }

    /** Every frame: the angles ease to their targets. */
    static void ease(float dt) {
        float k = Math.min(1.0F, dt * 12.0F);
        yaw += (targetYaw - yaw) * k;
        pitch += (targetPitch - pitch) * k;
        if (Math.abs(targetYaw - yaw) < 0.01F) {
            yaw = targetYaw;
        }
        if (Math.abs(targetPitch - pitch) < 0.01F) {
            pitch = targetPitch;
        }
    }

    /** Instead of EntityRenderer's perspective camera. */
    static void camera(Minecraft mc, float partial) {
        dist = radius(mc) + 320.0;
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glLoadIdentity();
        double h = zoom;
        double w = zoom * mc.displayWidth / (double) Math.max(1, mc.displayHeight);
        boxL = -w;
        boxR = w;
        boxB = -h;
        boxT = h;
        if (tile >= 0) {
            double tw = 2.0 * w / tiles;
            double th = 2.0 * h / tiles;
            boxL = -w + tile % tiles * tw;
            boxR = boxL + tw;
            boxB = -h + tile / tiles * th;
            boxT = boxB + th;
        }
        GL11.glOrtho(boxL, boxR, boxB, boxT, 1.0, dist * 2.0);
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glLoadIdentity();
        GL11.glTranslated(0.0, 0.0, -dist);
        GL11.glRotatef(pitch, 1.0F, 0.0F, 0.0F);
        GL11.glRotatef(yaw + 180.0F, 0.0F, 1.0F, 0.0F);
        // the world is drawn relative to the player: move it so the centre point is in the middle
        EntityLivingBase e = mc.renderViewEntity;
        double ex = e.lastTickPosX + (e.posX - e.lastTickPosX) * partial;
        double ey = e.lastTickPosY + (e.posY - e.lastTickPosY) * partial;
        double ez = e.lastTickPosZ + (e.posZ - e.lastTickPosZ) * partial;
        GL11.glTranslated(ex - cx, ey - cy, ez - cz);
        mc.renderGlobal.mcplusShowAll();
        if (layer()) { // mobs, chests, particles above the cut too (the chunk meshes leave the blocks out)
            java.nio.DoubleBuffer plane = BufferUtils.createDoubleBuffer(4);
            plane.put(0.0).put(-1.0).put(0.0).put(cutY - ey).flip();
            GL11.glClipPlane(GL11.GL_CLIP_PLANE0, plane);
            GL11.glEnable(GL11.GL_CLIP_PLANE0);
        }
    }

    /** End of the world pass (before the fog pass and the GUI). */
    static void endWorld() {
        GL11.glDisable(GL11.GL_CLIP_PLANE0);
    }

    /** At the end of EntityRenderer.setupFog: no GL fog (the fog pass does it, from the middle of the view). */
    static void fog(Minecraft mc) {
        float d = (float) (radius(mc) + 320.0);
        GL11.glFogi(GL11.GL_FOG_MODE, GL11.GL_LINEAR);
        GL11.glFogf(GL11.GL_FOG_START, d * 4.0F);
        GL11.glFogf(GL11.GL_FOG_END, d * 5.0F);
        if (GLContext.getCapabilities().GL_NV_fog_distance) {
            GL11.glFogi(34138, 34140);
        }
    }

    /** Chunk sections the renderer has around the player (chunk x0, z0, x1, z1), or null. */
    private static boolean shown(WorldClient w, int[] grid, int x, int z) {
        return x >= grid[0] && z >= grid[1] && x <= grid[2] && z <= grid[3] && !w.getChunkFromChunkCoords(x, z).isEmpty();
    }

    private static int wallTop(WorldClient w, int x, int z) {
        return Math.min(w.getTopSolidOrLiquidBlock(x, z) - 1, cutY == Integer.MAX_VALUE ? 256 : cutY - 1);
    }

    private static void addWall(float x0, float z0, float x1, float z1, int top) {
        if (top <= 0) {
            return;
        }
        if (wallCount * 5 + 5 > walls.length) {
            walls = java.util.Arrays.copyOf(walls, Math.max(1024, walls.length * 2));
        }
        int i = wallCount++ * 5;
        walls[i] = x0;
        walls[i + 1] = z0;
        walls[i + 2] = x1;
        walls[i + 3] = z1;
        walls[i + 4] = top;
    }

    /** The loaded area's edge: a black wall over every column side facing unloaded land, up to under the top block. */
    private static void buildWalls(Minecraft mc) {
        WorldClient w = mc.theWorld;
        int[] grid = mc.renderGlobal.mcplusGridChunks();
        wallCount = 0;
        if (grid == null) {
            return;
        }
        int ax0 = Integer.MAX_VALUE, az0 = Integer.MAX_VALUE, ax1 = Integer.MIN_VALUE, az1 = Integer.MIN_VALUE;
        final float e = 0.004F;
        for (int x = grid[0]; x <= grid[2]; x++) {
            for (int z = grid[1]; z <= grid[3]; z++) {
                if (!shown(w, grid, x, z)) {
                    continue;
                }
                ax0 = Math.min(ax0, x * 16);
                az0 = Math.min(az0, z * 16);
                ax1 = Math.max(ax1, x * 16 + 16);
                az1 = Math.max(az1, z * 16 + 16);
                int bx = x * 16;
                int bz = z * 16;
                for (int i = 0; i < 16; i++) {
                    if (!shown(w, grid, x - 1, z)) {
                        addWall(bx - e, bz + i, bx - e, bz + i + 1, wallTop(w, bx, bz + i));
                    }
                    if (!shown(w, grid, x + 1, z)) {
                        addWall(bx + 16 + e, bz + i, bx + 16 + e, bz + i + 1, wallTop(w, bx + 15, bz + i));
                    }
                    if (!shown(w, grid, x, z - 1)) {
                        addWall(bx + i, bz - e, bx + i + 1, bz - e, wallTop(w, bx + i, bz));
                    }
                    if (!shown(w, grid, x, z + 1)) {
                        addWall(bx + i, bz + 16 + e, bx + i + 1, bz + 16 + e, wallTop(w, bx + i, bz + 15));
                    }
                }
            }
        }
        if (ax0 != Integer.MAX_VALUE) {
            areaX0 = ax0;
            areaZ0 = az0;
            areaX1 = ax1;
            areaZ1 = az1;
        }
    }

    /** After the solid terrain: the black walls (fogged like everything else by the fog pass after). */
    static void drawWalls(Minecraft mc, float partial) {
        if (++wallsAge > 40) { // chunks arrive and get built for a while after opening
            wallsAge = 0;
            buildWalls(mc);
        }
        if (wallCount == 0) {
            return;
        }
        EntityLivingBase v = mc.renderViewEntity;
        double ex = v.lastTickPosX + (v.posX - v.lastTickPosX) * partial;
        double ey = v.lastTickPosY + (v.posY - v.lastTickPosY) * partial;
        double ez = v.lastTickPosZ + (v.posZ - v.lastTickPosZ) * partial;
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glDisable(GL11.GL_BLEND);
        Tessellator t = Tessellator.instance;
        t.startDrawingQuads();
        t.setColorOpaque_I(0);
        for (int i = 0; i < wallCount; i++) {
            int k = i * 5;
            double x0 = walls[k] - ex;
            double z0 = walls[k + 1] - ez;
            double x1 = walls[k + 2] - ex;
            double z1 = walls[k + 3] - ez;
            double y0 = -ey;
            double y1 = walls[k + 4] - ey;
            t.addVertex(x0, y0, z0);
            t.addVertex(x1, y0, z1);
            t.addVertex(x1, y1, z1);
            t.addVertex(x0, y1, z0);
        }
        t.draw();
        GL11.glEnable(GL11.GL_CULL_FACE);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }

    /** Before the frame's world is drawn: draws the world tile by tile and saves the picture (on a thread). */
    static void capture(EntityRenderer er, Minecraft mc, float partial) {
        captureWanted = false;
        if (saving) {
            return;
        }
        final int n = scale;
        int w = mc.displayWidth;
        int h = mc.displayHeight;
        final BufferedImage img;
        try {
            img = new BufferedImage(w * n, h * n, BufferedImage.TYPE_INT_RGB);
        } catch (OutOfMemoryError e) {
            done = "§cNot enough memory for a picture this big: try a smaller size";
            return;
        }
        int[] out = ((DataBufferInt) img.getRaster().getDataBuffer()).getData();
        if (pixels == null || pixels.capacity() < w * h) {
            pixels = BufferUtils.createIntBuffer(w * h);
        }
        int[] got = new int[w * h];
        tiles = n;
        try {
            for (int i = 0; i < n * n; i++) {
                tile = i;
                er.renderWorld(partial, 0L);
                McplusPostAA.apply(w, h);
                int ms = McplusMsaa.activeFbo();
                if (ms != 0) { // multisampled: resolve onto the window to read it
                    GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, ms);
                    GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, 0);
                    GL30.glBlitFramebuffer(0, 0, w, h, 0, 0, w, h, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
                    GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, 0);
                }
                GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
                ((Buffer) pixels).clear();
                GL11.glReadPixels(0, 0, w, h, GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, pixels);
                pixels.get(got, 0, w * h);
                if (ms != 0) {
                    GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, ms);
                }
                int ox = i % n * w;
                int oy = (n - 1 - i / n) * h;
                for (int y = 0; y < h; y++) { // GL rows go bottom up
                    System.arraycopy(got, (h - 1 - y) * w, out, (oy + y) * w * n + ox, w);
                }
            }
        } finally {
            tile = -1;
            tiles = 1;
        }
        File dir = new File(mc.mcDataDir, "screenshots");
        dir.mkdir();
        final File f = ScreenShotHelper.func_74290_a(dir);
        saving = true;
        Thread t = new Thread(() -> {
            try {
                ImageIO.write(img, "png", f);
                if (n == 1) {
                    McplusScreenshotClip.saved(f, img); // (big ones aren't kept in memory for copying)
                }
                done = "Saved screenshot as §n" + f.getName();
            } catch (Throwable e) {
                done = "§cFailed to save: " + e;
            } finally {
                saving = false;
            }
        }, "Isometric screenshot");
        t.start();
    }
}
