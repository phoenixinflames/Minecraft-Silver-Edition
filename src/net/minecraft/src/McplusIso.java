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
    static float zoom = 40.0F, targetZoom = 40.0F;
    /** Time of day shown (client only), or -1 for the world's own. */
    static long time = -1L;
    static int fog = 100;
    static boolean showPlayer = true;
    static int scale = 2;
    /** Layer: blocks from this height up are left out of the chunk meshes (and clipped), or MAX_VALUE. */
    static volatile int cutY = Integer.MAX_VALUE;
    /** The lightmap needs remaking once more after leaving (Time of Day while the game is paused). */
    static boolean relight;

    /** Screenshots are taken with every light traced (Silver Shaders only). */
    static boolean rayTraced;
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
    /** The edge's sides: x0, z0, x1, z1, bottom, top, 1 for water. */
    private static float[] walls = new float[0];
    private static int wallCount;
    private static int wallsAge = 1000;
    /** The colour of the sea's sides. */
    private static int sea;

    private McplusIso() {
    }

    static void enter(Minecraft mc) {
        if (active) {
            return;
        }
        active = true;
        oldPerspective = mc.gameSettings.thirdPersonView;
        cover(mc);
        reset(mc);
        int half = McplusWorldTypes.borderHalf(mc.theWorld);
        if (half > 0) {
            zoom = targetZoom = Math.min(maxZoom(mc), half * 0.8F); // the whole island in view
        }
        layerOn = false;
        cut(mc, open(mc));
        time = -1L;
        wallsAge = 1000;
        applyPlayer(mc);
    }

    /** True while the player has been moved to the middle of a size world for the screenshot (only when it can't all be seen from where they are). */
    static boolean moved;
    private static double[] backPos;
    private static int oldChunks;
    /** Sea shown round a size world, in blocks. */
    private static final int SEA = 32;

    /**
     * Size worlds: enough of the world loaded to show all of it. The player stays put and the draw distance only goes
     * up if it has to, so nothing that is loaded is thrown away (leaving keeps the bigger grid, see RenderGlobal.mcplusKeepFor).
     */
    private static void cover(Minecraft mc) {
        int half = McplusWorldTypes.borderHalf(mc.theWorld);
        oldChunks = mc.gameSettings.mcplusRenderChunks;
        IntegratedServer server = mc.getIntegratedServer();
        if (half <= 0 || server == null || server.getConfigurationManager().playerEntityList.isEmpty()) {
            return;
        }
        double off = Math.max(Math.abs(mc.thePlayer.posX), Math.abs(mc.thePlayer.posZ));
        int need = (int) Math.ceil((half + SEA + off) / 16.0) + 1;
        if (need > 32 && off > 16.0) {
            EntityPlayerMP sp = (EntityPlayerMP) server.getConfigurationManager().playerEntityList.get(0);
            WorldServer ws = server.worldServerForDimension(sp.dimension);
            backPos = new double[] {sp.posX, sp.posY, sp.posZ};
            double y = sp.dimension == -1 ? sp.posY : ws.getTopSolidOrLiquidBlock(0, 0) + 1.0;
            sp.playerNetServerHandler.setPlayerLocation(0.5, y, 0.5, sp.rotationYaw, sp.rotationPitch);
            mc.thePlayer.setPosition(0.5, y, 0.5);
            moved = true;
            need = (int) Math.ceil((half + SEA) / 16.0) + 1;
        }
        if (need > oldChunks) {
            mc.gameSettings.mcplusRenderChunks = Math.max(Math.min(32, need), Math.min(32, mc.renderGlobal.mcplusGridRadius()));
            mc.gameSettings.sendSettingsToServer(); // a host sends chunks that far
        }
    }

    private static void uncover(Minecraft mc) {
        if (mc.gameSettings.mcplusRenderChunks != oldChunks) {
            mc.gameSettings.mcplusRenderChunks = oldChunks;
            mc.gameSettings.sendSettingsToServer(); // a host sends chunks that far
            if (mc.renderGlobal.mcplusGridRadius() <= 16) { // a bigger one costs more than loading again
                mc.renderGlobal.mcplusKeepFor = oldChunks;
            }
        }
        if (!moved) {
            return;
        }
        moved = false;
        IntegratedServer server = mc.getIntegratedServer();
        if (server != null && !server.getConfigurationManager().playerEntityList.isEmpty()) {
            EntityPlayerMP sp = (EntityPlayerMP) server.getConfigurationManager().playerEntityList.get(0);
            sp.playerNetServerHandler.setPlayerLocation(backPos[0], backPos[1], backPos[2], sp.rotationYaw, sp.rotationPitch);
            mc.thePlayer.setPosition(backPos[0], backPos[1], backPos[2]);
        }
    }

    static void exit(Minecraft mc) {
        if (!active) {
            return;
        }
        active = false;
        stopTracing();
        uncover(mc);
        time = -1L;
        relight = true;
        captureWanted = false;
        mc.gameSettings.thirdPersonView = oldPerspective;
        layerOn = false;
        cut(mc, Integer.MAX_VALUE); // the cut-away blocks back
    }

    /** The Layer button is on (cutY can be set without it in the Nether). */
    private static boolean layerOn;
    /** The Nether's roof of netherrack starts about here: left out, so the whole Nether can be seen. */
    static final int NETHER_ROOF = 83;

    /** Where blocks are left out from with Layer off. */
    private static int open(Minecraft mc) {
        return mc.theWorld != null && mc.theWorld.provider.dimensionId == -1 ? NETHER_ROOF : Integer.MAX_VALUE;
    }

    private static void cut(Minecraft mc, int y) {
        if (y != cutY) {
            int from = Math.min(y, cutY) - 1;
            cutY = y;
            wallsAge = 1000;
            mc.renderGlobal.mcplusRemakeAbove(from); // only the sections that change, and they stay until they're remade
        }
    }

    /** Centred on the player, facing the way they look (nearest diagonal), isometric, default zoom. */
    static void reset(Minecraft mc) {
        EntityLivingBase e = mc.thePlayer;
        boolean whole = McplusWorldTypes.borderHalf(mc.theWorld) > 0;
        cx = whole ? 0.0 : e.posX;
        cy = whole && mc.theWorld.provider.dimensionId == 0 ? 64.0 : e.posY;
        cz = whole ? 0.0 : e.posZ;
        float y = Math.round((e.rotationYaw - 45.0F) / 90.0F) * 90.0F + 45.0F;
        yaw = targetYaw = y;
        pitch = targetPitch = ISO_TILT;
        zoom = targetZoom = Math.min(40.0F, maxZoom(mc));
    }

    static void applyPlayer(Minecraft mc) {
        mc.gameSettings.thirdPersonView = showPlayer ? 1 : 0; // the player is drawn only outside first person
    }

    static boolean layer() {
        return layerOn;
    }

    /** Layer on: cut from the ceiling over the player's head (in the open: nothing). */
    static void setLayer(Minecraft mc, boolean on) {
        int cut = open(mc);
        if (on) {
            EntityLivingBase e = mc.thePlayer;
            int x = MathHelper.floor_double(e.posX);
            int z = MathHelper.floor_double(e.posZ);
            int feet = MathHelper.floor_double(e.boundingBox.minY);
            for (int y = feet + 1; y < Math.min(cut, feet + 40); y++) { // nothing over the player's head: nothing cut
                Block b = Block.blocksList[mc.theWorld.getBlockId(x, y, z)];
                if (b != null && b.blockMaterial.blocksMovement() && b.blockMaterial != Material.leaves) {
                    cut = y;
                    break;
                }
            }
        }
        layerOn = cut != open(mc);
        cut(mc, cut);
    }

    /** Blocks from the player to the edge of the loaded world. */
    static float radius(Minecraft mc) {
        return Math.max(2, mc.gameSettings.mcplusRenderChunks) * 16.0F;
    }

    static float maxZoom(Minecraft mc) {
        return radius(mc);
    }

    static void zoomBy(Minecraft mc, float factor) {
        targetZoom = Math.max(3.0F, Math.min(maxZoom(mc), targetZoom * factor));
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
        int half = McplusWorldTypes.borderHalf(mc.theWorld);
        double mx = half > 0 ? 0.0 : e.posX, mz = half > 0 ? 0.0 : e.posZ;
        double lim = half > 0 ? half * 1.4 : radius(mc) - 8.0;
        double dx = cx - mx;
        double dz = cz - mz;
        double d = Math.sqrt(dx * dx + dz * dz);
        if (d > lim) {
            cx = mx + dx * lim / d;
            cz = mz + dz * lim / d;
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
        zoom = Math.abs(targetZoom / zoom - 1.0F) < 0.001F ? targetZoom : zoom + (targetZoom - zoom) * Math.min(1.0F, dt * 20.0F);
        if (Math.abs(targetYaw - yaw) < 0.01F) {
            yaw = targetYaw;
        }
        if (Math.abs(targetPitch - pitch) < 0.01F) {
            pitch = targetPitch;
        }
    }

    /** Instead of EntityRenderer's perspective camera. */
    static void camera(Minecraft mc, float partial) {
        double away = Math.max(Math.abs(cx - mc.renderViewEntity.posX), Math.abs(cz - mc.renderViewEntity.posZ));
        dist = radius(mc) + away + 320.0;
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
        if (wallCount > 0) { // nothing outside the clean edge: mobs, chests (the chunks are left out by inside())
            plane(GL11.GL_CLIP_PLANE0 + 1, 1.0, 0.0, ex - cropX0 * 16 + 0.02);
            plane(GL11.GL_CLIP_PLANE0 + 2, -1.0, 0.0, cropX1 * 16 + 16 - ex + 0.02);
            plane(GL11.GL_CLIP_PLANE0 + 3, 0.0, 1.0, ez - cropZ0 * 16 + 0.02);
            plane(GL11.GL_CLIP_PLANE0 + 4, 0.0, -1.0, cropZ1 * 16 + 16 - ez + 0.02);
        }
        if (cutY != Integer.MAX_VALUE) { // mobs, chests, particles above the cut too (the chunk meshes leave the blocks out)
            java.nio.DoubleBuffer plane = BufferUtils.createDoubleBuffer(4);
            plane.put(0.0).put(-1.0).put(0.0).put(cutY - ey + 0.02).flip(); // (a hair over the cut: faces right on it came and went)
            GL11.glClipPlane(GL11.GL_CLIP_PLANE0, plane);
            GL11.glEnable(GL11.GL_CLIP_PLANE0);
        }
    }

    /** End of the world pass (before the fog pass and the GUI). */
    static void endWorld() {
        for (int i = 0; i < 5; i++) {
            GL11.glDisable(GL11.GL_CLIP_PLANE0 + i);
        }
    }

    private static void plane(int which, double x, double z, double d) {
        java.nio.DoubleBuffer b = BufferUtils.createDoubleBuffer(4);
        b.put(x).put(0.0).put(z).put(d).flip();
        GL11.glClipPlane(which, b);
        GL11.glEnable(which);
    }

    /** The chunks shown (first and last, both ways): a clean square without the ragged edge where chunks are still missing. */
    private static int cropX0 = Integer.MIN_VALUE, cropZ0 = Integer.MIN_VALUE, cropX1 = Integer.MAX_VALUE, cropZ1 = Integer.MAX_VALUE;

    /** Whether a chunk section is in the part shown. */
    static boolean inside(WorldRenderer r) {
        int x = r.posX >> 4, z = r.posZ >> 4;
        return x >= cropX0 && x <= cropX1 && z >= cropZ0 && z <= cropZ1;
    }

    private static boolean loaded(WorldClient w, int x, int z) {
        return !w.getChunkFromChunkCoords(x, z).isEmpty();
    }

    private static boolean line(WorldClient w, int x0, int z0, int x1, int z1) {
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                if (!loaded(w, x, z)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static void crop(Minecraft mc, int[] grid) {
        WorldClient w = mc.theWorld;
        // a chunk at the very edge isn't built until the ones round it are there
        int x0 = grid[0] + 1, z0 = grid[1] + 1, x1 = grid[2] - 1, z1 = grid[3] - 1;
        int px = MathHelper.floor_double(mc.thePlayer.posX) >> 4, pz = MathHelper.floor_double(mc.thePlayer.posZ) >> 4, r = mc.gameSettings.mcplusRenderChunks - 1;
        int half = McplusWorldTypes.borderHalf(w), n = half > 0 ? (half + SEA) / 16 : 1 << 20;
        x0 = Math.max(x0, Math.max(px - r, -n));
        z0 = Math.max(z0, Math.max(pz - r, -n));
        x1 = Math.min(x1, Math.min(px + r, n - 1));
        z1 = Math.min(z1, Math.min(pz + r, n - 1));
        for (int i = 0; i < 4 && x1 - x0 > 4 && z1 - z0 > 4; i++) { // rows that aren't all there
            x0 += line(w, x0, z0, x0, z1) ? 0 : 1;
            x1 -= line(w, x1, z0, x1, z1) ? 0 : 1;
            z0 += line(w, x0, z0, x1, z0) ? 0 : 1;
            z1 -= line(w, x0, z1, x1, z1) ? 0 : 1;
        }
        cropX0 = x0;
        cropZ0 = z0;
        cropX1 = x1;
        cropZ1 = z1;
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

    private static boolean shown(WorldClient w, int x, int z) {
        return x >= cropX0 && z >= cropZ0 && x <= cropX1 && z <= cropZ1 && loaded(w, x, z);
    }

    /** One block's side of the edge: black up to the top of the ground, the colour of water from there to the sea's surface. */
    private static void side(WorldClient w, int x, int z, float x0, float z0, float x1, float z1) {
        Chunk c = w.getChunkFromChunkCoords(x >> 4, z >> 4);
        int y = Math.min(255, Math.min(c.getTopFilledSegment() + 15, cutY == Integer.MAX_VALUE ? 255 : cutY - 1));
        Material m = null;
        for (; y > 0; y--) {
            Block b = Block.blocksList[c.getBlockID(x & 15, y, z & 15)];
            m = b == null ? Material.air : b.blockMaterial;
            if (m.isLiquid() || m.blocksMovement() && m != Material.leaves && m != Material.wood) {
                break;
            }
        }
        float top = y;
        if (m == Material.water) {
            top = y + 0.86F;
            while (y > 0 && w.getBlockMaterial(x, y, z) == Material.water) {
                y--;
            }
            addWall(x0, z0, x1, z1, y + 1.0F, top, true);
            top = y + 1.0F;
        }
        addWall(x0, z0, x1, z1, 0.0F, top, false);
    }

    private static void addWall(float x0, float z0, float x1, float z1, float bottom, float top, boolean water) {
        if (top <= bottom) {
            return;
        }
        if (wallCount * 7 + 7 > walls.length) {
            walls = java.util.Arrays.copyOf(walls, Math.max(1792, walls.length * 2));
        }
        int i = wallCount++ * 7;
        walls[i] = x0;
        walls[i + 1] = z0;
        walls[i + 2] = x1;
        walls[i + 3] = z1;
        walls[i + 4] = bottom;
        walls[i + 5] = top;
        walls[i + 6] = water ? 1.0F : 0.0F;
    }

    /** Deep water as seen from above: the water picture's average colour, darker, by the light of the day. */
    private static int seaColour(Minecraft mc) {
        long r = 0L, g = 0L, b = 0L;
        int n = 0;
        try {
            for (int c : ((TextureAtlasSprite) Block.waterStill.getIcon(1, 0)).getFrameTextureData(0)) {
                r += c >> 16 & 255;
                g += c >> 8 & 255;
                b += c & 255;
                n++;
            }
        } catch (RuntimeException e) {
            n = 0; // no picture to ask
        }
        if (n == 0) {
            return 0x2032B2;
        }
        float k = 0.73F * mc.theWorld.getSunBrightness(1.0F) / n;
        return (int) (r * k) << 16 | (int) (g * k) << 8 | (int) (b * k);
    }

    /** The loaded area's edge: a black wall over every column side facing unloaded land, up to under the top block. */
    private static void buildWalls(Minecraft mc) {
        WorldClient w = mc.theWorld;
        int[] grid = mc.renderGlobal.mcplusGridChunks();
        wallCount = 0;
        if (grid == null) {
            return;
        }
        crop(mc, grid);
        sea = seaColour(mc);
        int ax0 = Integer.MAX_VALUE, az0 = Integer.MAX_VALUE, ax1 = Integer.MIN_VALUE, az1 = Integer.MIN_VALUE;
        final float e = 0.004F;
        for (int x = grid[0]; x <= grid[2]; x++) {
            for (int z = grid[1]; z <= grid[3]; z++) {
                if (!shown(w, x, z)) {
                    continue;
                }
                ax0 = Math.min(ax0, x * 16);
                az0 = Math.min(az0, z * 16);
                ax1 = Math.max(ax1, x * 16 + 16);
                az1 = Math.max(az1, z * 16 + 16);
                int bx = x * 16;
                int bz = z * 16;
                for (int i = 0; i < 16; i++) {
                    if (!shown(w, x - 1, z)) {
                        side(w, bx, bz + i, bx - e, bz + i, bx - e, bz + i + 1);
                    }
                    if (!shown(w, x + 1, z)) {
                        side(w, bx + 15, bz + i, bx + 16 + e, bz + i, bx + 16 + e, bz + i + 1);
                    }
                    if (!shown(w, x, z - 1)) {
                        side(w, bx + i, bz, bx + i, bz - e, bx + i + 1, bz - e);
                    }
                    if (!shown(w, x, z + 1)) {
                        side(w, bx + i, bz + 15, bx + i, bz + 16 + e, bx + i + 1, bz + 16 + e);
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
        int deep = (sea >> 16 & 255) / 4 << 16 | (sea >> 8 & 255) / 4 << 8 | (sea & 255) / 4; // the far side, seen through the water: dark like the sea floor
        double lookX = -Math.sin(Math.toRadians(yaw)), lookZ = Math.cos(Math.toRadians(yaw));
        for (int i = 0; i < wallCount; i++) {
            int k = i * 7;
            boolean far = walls[k] == walls[k + 2] ? walls[k] * 2.0F > areaX0 + areaX1 == lookX > 0.0 : walls[k + 1] * 2.0F > areaZ0 + areaZ1 == lookZ > 0.0;
            t.setColorOpaque_I(walls[k + 6] == 0.0F ? 0 : far ? deep : sea);
            double x0 = walls[k] - ex;
            double z0 = walls[k + 1] - ez;
            double x1 = walls[k + 2] - ex;
            double z1 = walls[k + 3] - ez;
            double y0 = walls[k + 4] - ey;
            double y1 = walls[k + 5] - ey;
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

    /** Draws the world (this tile of it) and reads the picture. */
    private static void grab(EntityRenderer er, Minecraft mc, float partial, int[] got) {
        int w = mc.displayWidth, h = mc.displayHeight;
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
                grab(er, mc, partial, got);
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
        save(mc, img, n);
    }

    private static void save(Minecraft mc, final BufferedImage img, final int n) {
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

    // ---- ray traced pictures: lamps are known for 128 blocks round one place only, so first it is written down in which
    // piece of the world each pixel is, then the picture is drawn once for each piece with lamps, and its pixels are taken from that

    /** Blocks in a piece each way; light reaches 15 further. */
    private static final int PIECE = 80;
    /** The middle of the piece being traced, or null. */
    static double[] traced;
    static Shot shot;

    static final class Shot {
        BufferedImage img;
        int n, w, h, tile, next, quality;
        float partial;
        double[] camera;
        /** Which piece each pixel is in, as a place in the list; 0 none. */
        short[] piece;
        final java.util.List<int[]> pieces = new java.util.ArrayList<int[]>();
        final java.util.List<java.util.BitSet> tilesOf = new java.util.ArrayList<java.util.BitSet>();
        final java.util.Map<Integer, Integer> index = new java.util.HashMap<Integer, Integer>();
    }

    private static double[] view() {
        return new double[] {cx, cy, cz, yaw, pitch, zoom, targetYaw, targetPitch, time};
    }

    private static void view(double[] v) {
        cx = v[0];
        cy = v[1];
        cz = v[2];
        yaw = (float) v[3];
        pitch = (float) v[4];
        zoom = targetZoom = (float) v[5];
        targetYaw = (float) v[6];
        targetPitch = (float) v[7];
        time = (long) v[8];
    }

    /** Starts a picture with every light traced: the most rays, no distance limits, the finest shadows, drawn larger than it is shown. */
    static void startTracing(Minecraft mc, float partial) {
        Shot s = new Shot();
        s.n = scale;
        s.w = mc.displayWidth;
        s.h = mc.displayHeight;
        s.partial = partial;
        s.camera = view();
        try {
            s.img = new BufferedImage(s.w * s.n, s.h * s.n, BufferedImage.TYPE_INT_RGB);
            s.piece = new short[s.w * s.n * s.h * s.n];
        } catch (OutOfMemoryError e) {
            done = "\u00a7cNot enough memory for a picture this big: try a smaller size";
            return;
        }
        s.pieces.add(null);
        s.tilesOf.add(null);
        s.quality = McplusOptions.shaderQuality;
        McplusOptions.shaderQuality = 150;
        McplusShaderPack.OVERRIDE = new String[] {"SHADOWS", "true", "SOFT_SHADOWS", "true", "shadowMapResolution", "8192.0", "CAST_LIGHT", "true", "RAY_QUALITY", "4", "MOB_RAYS", "true", "HELD_RAYS", "true",
            "rayDistance", "1000000.0", "lightClump", "0.0"};
        McplusShaderWorld.changed();
        shot = s;
    }

    /** Ends it (done or not): the player's own settings again. */
    static void stopTracing() {
        if (shot != null) {
            McplusOptions.shaderQuality = shot.quality;
            McplusShaderPack.OVERRIDE = null;
            McplusShaderWorld.changed();
            shot = null;
            traced = null;
        }
    }

    /** How far it is, for the screen. */
    static String tracing() {
        return shot.next == 0 ? "Ray tracing..." : "Ray tracing... " + shot.next * 100 / shot.pieces.size() + "%";
    }

    /** One step of the picture. */
    static void trace(EntityRenderer er, Minecraft mc) {
        Shot s = shot;
        if (mc.displayWidth != s.w || mc.displayHeight != s.h || !McplusShaderWorld.on()) {
            stopTracing();
            done = "\u00a7cThe window or the shaders changed: no screenshot taken";
            return;
        }
        double[] was = view();
        view(s.camera);
        if (pixels == null || pixels.capacity() < s.w * s.h) {
            pixels = BufferUtils.createIntBuffer(s.w * s.h);
        }
        int[] got = new int[s.w * s.h], out = ((DataBufferInt) s.img.getRaster().getDataBuffer()).getData();
        int wide = s.w * s.n;
        tiles = s.n;
        try {
            if (s.next == 0) { // without the lamps' rays, and where everything is
                for (int i = 0; i < s.n * s.n; i++) {
                    tile = s.tile = i;
                    grab(er, mc, s.partial, got);
                    for (int y = 0; y < s.h; y++) {
                        System.arraycopy(got, (s.h - 1 - y) * s.w, out, ((s.n - 1 - i / s.n) * s.h + y) * wide + i % s.n * s.w, s.w);
                    }
                }
                s.next = 1;
                return;
            }
            long until = System.nanoTime() + 300000000L;
            while (s.next < s.pieces.size() && System.nanoTime() < until) {
                int k = s.next++;
                int[] p = s.pieces.get(k);
                traced = new double[] {(p[0] + 0.5) * PIECE, (p[1] + 0.5) * PIECE, (p[2] + 0.5) * PIECE};
                McplusCastLight.fill(mc.theWorld, traced[0], traced[1], traced[2]);
                if (McplusCastLight.lampCount == 0 && McplusDynamicLight.count == 0) {
                    continue;
                }
                for (int i = s.tilesOf.get(k).nextSetBit(0); i >= 0; i = s.tilesOf.get(k).nextSetBit(i + 1)) {
                    tile = i;
                    grab(er, mc, s.partial, got);
                    int at = (s.n - 1 - i / s.n) * s.h * wide + i % s.n * s.w;
                    for (int y = 0; y < s.h; y++) {
                        for (int x = 0; x < s.w; x++) {
                            int o = at + y * wide + x;
                            if (s.piece[o] == k) {
                                out[o] = got[(s.h - 1 - y) * s.w + x];
                            }
                        }
                    }
                }
            }
        } finally {
            tile = -1;
            tiles = 1;
            traced = null;
            view(was);
        }
        if (s.next >= s.pieces.size()) {
            stopTracing();
            save(mc, s.img, s.n);
        }
    }

    /** The world is drawn (w x h, into the samples or fbo): in the first step, which piece each pixel is in. */
    static void places(int samples, int fbo, int w, int h) {
        Shot s = shot;
        if (s == null || s.next != 0 || tile < 0) {
            return;
        }
        java.nio.FloatBuffer depth = BufferUtils.createFloatBuffer(w * h);
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, samples != 0 ? McplusShaderFx.depthOf(samples, w, h) : fbo);
        GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
        GL11.glReadPixels(0, 0, w, h, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, depth);
        float[] m = McplusShaderWorld.times(McplusShaderWorld.value("gbufferModelViewInverse"), McplusShaderWorld.value("gbufferProjectionInverse")), eye = McplusShaderWorld.value("cameraPosition");
        int at = (s.n - 1 - tile / s.n) * s.h * s.w * s.n + tile % s.n * s.w;
        for (int y = 0; y < s.h; y++) {
            int from = Math.min(h - 1, (int) ((s.h - 1 - y + 0.5F) * h / s.h)) * w;
            float ny = 1.0F - (y + 0.5F) * 2.0F / s.h;
            for (int x = 0; x < s.w; x++) {
                float d = depth.get(from + Math.min(w - 1, (int) ((x + 0.5F) * w / s.w)));
                if (d >= 1.0F) {
                    continue;
                }
                float nx = (x + 0.5F) * 2.0F / s.w - 1.0F, nz = d * 2.0F - 1.0F;
                int px = MathHelper.floor_double((m[0] * nx + m[4] * ny + m[8] * nz + m[12] + eye[0]) / PIECE);
                int py = MathHelper.floor_double((m[1] * nx + m[5] * ny + m[9] * nz + m[13] + eye[1]) / PIECE);
                int pz = MathHelper.floor_double((m[2] * nx + m[6] * ny + m[10] * nz + m[14] + eye[2]) / PIECE);
                int k = (px & 4095) << 16 | (pz & 4095) << 4 | py & 15; // (the 1024 blocks shown at most)
                Integer i = s.index.get(k);
                if (i == null) {
                    s.index.put(k, i = s.pieces.size());
                    s.pieces.add(new int[] {px, py, pz});
                    s.tilesOf.add(new java.util.BitSet());
                }
                s.piece[at + y * s.w * s.n + x] = (short) (int) i;
                s.tilesOf.get(i).set(tile);
            }
        }
    }
}
