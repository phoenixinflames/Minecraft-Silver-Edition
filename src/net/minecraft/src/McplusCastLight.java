package net.minecraft.src;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL30;

/**
 * mcplus: Silver Shaders' Ray Traced Lights (cast.glsl, off by default): every pixel follows a ray to the lamps that
 * reach it, through pictures of the world kept here: the 128 blocks each way round the camera (which shape is where),
 * the shapes at 16 pixels to a block (fences, bars, stairs, leaves with their holes), and the strongest 8 lamps for
 * every 4 blocks. Blocks are read on the main thread a section at a time, nearest first and for at most about a
 * millisecond a frame; the lamps are sorted into their places on another thread. That thread also works out, for every
 * block next to something and each of its lamps, whether all of the block or none of it sees the lamp: only the blocks
 * at the edge of a shadow are left for the graphics card to follow rays from.
 */
final class McplusCastLight {
    /** The first of four texture units (see McplusShaderWorld.unit). */
    static final int UNIT = 7;
    /** The unit of silverKnown (Silver Shaders has no second shadow colour). */
    static final int KNOWN = 14;
    private static final int SHAPES = 1024, LAMPS = 8192, MANY = 64;
    static final int MOST_LAMPS = LAMPS;
    static final int PER_CELL = 8;
    /** Shapes from here on are plants: rays go through them, weakened (trace.glsl). */
    private static final int PLANTS = 768;
    /** The last four: paintings facing south, west, north and east; hardly any light gets through (trace.glsl). */
    private static final int PAINTINGS = SHAPES - 4;
    /** A nether portal shines further than its level of 15. */
    private static final float PORTAL = 18.0F;
    /** Half as wide as a furnace's fire, which shines forwards (WAY; seenFrom in cast.glsl). */
    private static final float MOUTH = 0.25F;
    private static final int WAY = 1 << 15;
    /** Numbers kept for a lamp: place, level, colour, half its size each way (4 bits each, eighths of a block). */
    private static final int SIZE = 8;
    /** What sees a lamp is lit from this many times as far as the game's light goes (left() in cast.glsl). */
    private static final float REACH = 1.34F;
    /** Nothing in the 4x4x4 blocks round this one. */
    private static final short EMPTY = (short) 0xFF00;
    private static final long BUDGET = 1000000L;

    private McplusCastLight() {}

    private static int blockTex, shapeTex, cellTex, lampTex, knownTex;
    /** The game's own block light round the camera, for the light fog (McplusShaderFx). */
    static int levelTex;
    private static final ByteBuffer LEVELS = BufferUtils.createByteBuffer(4096);
    private static final int[] levelHash = new int[512];
    private static World world;
    /** For each of the 8x8x8 sections (their place modulo 8): which is in it, whether to look again, what was in it and its lamps. */
    private static final long[] key = new long[512];
    private static final boolean[] stale = new boolean[512];
    private static final int[] hash = new int[512];
    private static final float[][] lamps = new float[512][];
    private static final float[] NONE = new float[0];
    private static boolean lampsChanged;
    private static int colours;
    private static float strength, clumped;
    /** Lamp Shadow Softness, 0 to 1. */
    private static volatile float soft;
    /** What is where, as in the picture (z, y, x: 7 bits each); written here, read on the lamps' thread, which runs again after every change. */
    private static final short[] blocks = new short[128 * 128 * 128];
    private static final int[] version = new int[512];
    static int shapesMade, lampCount; // for the self-test
    static long since; // when the last change came that isn't in the pictures yet
    static String late = "";

    // ---- keeping up with the world

    /** Blocks in this box changed (called with every redraw of a section). */
    static void changed(int x0, int y0, int z0, int x1, int y1, int z1) {
        if (blockTex == 0) {
            return;
        }
        for (int sx = x0 >> 4; sx <= x1 >> 4; sx++) {
            for (int sz = z0 >> 4; sz <= z1 >> 4; sz++) {
                for (int sy = Math.max(0, y0 >> 4); sy <= Math.min(15, y1 >> 4); sy++) {
                    int s = slot(sx, sy, sz);
                    if (key[s] == key(sx, sy, sz)) {
                        stale[s] = true;
                        since = since == 0L ? System.nanoTime() : since;
                    }
                }
            }
        }
    }

    private static int slot(int sx, int sy, int sz) {
        return sx & 7 | (sy & 7) << 3 | (sz & 7) << 6;
    }

    private static long key(int sx, int sy, int sz) {
        return (sx & 0x3FFFFFFL) << 32 | (sz & 0x3FFFFFFL) << 6 | sy + 16 & 63;
    }

    /** Once a frame: takes in what is new. Returns how much of the effect to show (it fades in once the near sections are there). */
    static float update(World w, double x, double y, double z, float seconds, float reach, float clump, boolean softer, float softness) {
        if (blockTex == 0) {
            create();
        }
        if (w != world) {
            world = w;
            Arrays.fill(key, -1L);
            Arrays.fill(lamps, null);
            strength = 0.0F;
        }
        int now = (McplusOptions.colouredLight ? 1 : 0) | (McplusOptions.oreLighting && McplusOptions.dynamicLights ? 2 : 0) | (softer ? 4 : 0);
        if (now != colours) {
            colours = now;
            Arrays.fill(stale, true);
        }
        if (pictures == null) {
            shapeByMask.clear();
            shapeByBlock.clear();
            pictures(); // (the block pictures changed: shapes with holes may have too)
            McplusBounce.forget();
            for (int d = 0; d < 4; d++) { // (a pixel thick, against the wall they hang on)
                java.util.BitSet m = new java.util.BitSet(4096);
                boolean alongX = (d & 1) == 0;
                int at = d == 0 || d == 3 ? 0 : 15;
                box(m, alongX ? 0 : at, 0, alongX ? at : 0, alongX ? 16 : at + 1, 16, alongX ? at + 1 : 16, null);
                picture(m, PAINTINGS + d);
            }
            Arrays.fill(key, -1L);
        }
        if (softness != soft) {
            soft = softness;
            Arrays.fill(stale, true); // (how large lamps behind bars count, and what is known of all)
            forget = lampsChanged = true;
        }
        if (clump != clumped) {
            clumped = clump;
            Arrays.fill(stale, true);
        }
        int x0 = MathHelper.floor_double((x - 56.0) / 16.0), y0 = MathHelper.floor_double((y - 56.0) / 16.0), z0 = MathHelper.floor_double((z - 56.0) / 16.0);
        long end = System.nanoTime() + (strength == 0.0F ? BUDGET * 4L : BUDGET);
        boolean near = false;
        GL11.glPushClientAttrib(GL11.GL_CLIENT_PIXEL_STORE_BIT);
        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
        GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
        GL13.glActiveTexture(GL13.GL_TEXTURE0 + UNIT);
        do {
            int bx = 0, by = 0, bz = 0;
            double best = Double.MAX_VALUE;
            near = false;
            for (int i = 0; i < 512; i++) {
                int sx = x0 + (i - x0 & 7), sy = y0 + ((i >> 3) - y0 & 7), sz = z0 + ((i >> 6) - z0 & 7);
                boolean missing = key[i] != key(sx, sy, sz);
                if (!missing && !stale[i]) {
                    continue;
                }
                double dx = sx * 16 + 8 - x, dy = sy * 16 + 8 - y, dz = sz * 16 + 8 - z, d = dx * dx + dy * dy + dz * dz;
                if (d > (reach + 30.0) * (reach + 30.0)) {
                    continue; // no ray gets there: 15 of light and half a section past the last pixel that is traced
                }
                near |= missing && d < 40.0 * 40.0;
                if (d < best) {
                    best = d;
                    bx = sx;
                    by = sy;
                    bz = sz;
                }
            }
            whole = best == Double.MAX_VALUE;
            if (whole) {
                break;
            }
            section(w, bx, by, bz);
        } while (System.nanoTime() < end);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        sortLamps();
        GL11.glPopClientAttrib();
        strength = near ? 0.0F : Math.min(1.0F, strength + seconds * 2.0F);
        return strength;
    }

    private static boolean whole;

    /** For one picture: all blocks and lamps round a place, however long it takes. */
    static void fill(World w, double x, double y, double z) {
        long end = System.nanoTime() + 20000000000L;
        do {
            update(w, x, y, z, 0.0F, 100.0F, 0.0F, true, 0.0F);
            if (whole && sorting) {
                try {
                    Thread.sleep(1L);
                } catch (InterruptedException e) {
                    return;
                }
            }
        } while ((!whole || lampsChanged || sorting || sorted != null) && System.nanoTime() < end);
    }

    private static final short[] ids = new short[4096];
    private static final ByteBuffer SECTION = BufferUtils.createByteBuffer(8192), SHAPE = BufferUtils.createByteBuffer(4096);
    private static float[] found = new float[SIZE * 256];
    private static int foundN;

    /** Whole blocks have what is brightest beside them, or the fog would be darker along every wall. */
    private static void levels(World w, ExtendedBlockStorage e, int sx, int sy, int sz, int slot, boolean first) {
        byte[] all = new byte[4096];
        for (int i = 0; e != null && i < 4096; i++) {
            int x = i & 15, y = i >> 4 & 15, z = i >> 8, v = e.getExtBlocklightValue(x, y, z);
            if (v == 0 && Block.opaqueCubeLookup[e.getExtBlockID(x, y, z)]) {
                for (int[] d : SIDES) {
                    int a = x + d[0], b = y + d[1], c = z + d[2];
                    v = Math.max(v, ((a | b | c) & ~15) == 0 ? e.getExtBlocklightValue(a, b, c) : w.getSavedLightValue(EnumSkyBlock.Block, (sx << 4) + a, (sy << 4) + b, (sz << 4) + c));
                }
            }
            all[i] = (byte) (v * 17);
        }
        int h = Arrays.hashCode(all);
        if (first || h != levelHash[slot]) {
            levelHash[slot] = h;
            LEVELS.clear();
            LEVELS.put(all).flip();
            GL11.glBindTexture(GL12.GL_TEXTURE_3D, levelTex);
            GL12.glTexSubImage3D(GL12.GL_TEXTURE_3D, 0, (sx & 7) << 4, (sy & 7) << 4, (sz & 7) << 4, 16, 16, 16, GL11.GL_RED, GL11.GL_UNSIGNED_BYTE, LEVELS);
        }
    }

    private static void section(World w, int sx, int sy, int sz) {
        int slot = slot(sx, sy, sz);
        boolean first = key[slot] != key(sx, sy, sz);
        key[slot] = key(sx, sy, sz);
        stale[slot] = false;
        foundN = 0;
        Arrays.fill(ids, (short) 0);
        ExtendedBlockStorage e = sy < 0 || sy > 15 || !w.chunkExists(sx, sz) ? null : w.getChunkFromChunkCoords(sx, sz).getBlockStorageArray()[sy];
        if (e != null && !e.isEmpty()) {
            for (int i = 0; i < 4096; i++) {
                int id = e.getExtBlockID(i & 15, i >> 8, i >> 4 & 15);
                if (id != 0) {
                    ids[i] = (short) block(w, id, sx << 4 | i & 15, sy << 4 | i >> 8, sz << 4 | i >> 4 & 15);
                }
            }
        }
        levels(w, e, sx, sy, sz, slot, first);
        if (McplusBounce.on) {
            McplusBounce.section(e == null || e.isEmpty() ? null : e, sx, sy, sz);
        }
        for (Object o : w.loadedEntityList) {
            if (o instanceof EntityPainting && !((EntityPainting) o).isDead) {
                painting((EntityPainting) o, sx << 4, sy << 4, sz << 4);
            }
        }
        for (int g = 0; g < 64; g++) {
            int at = (g >> 4) << 10 | (g >> 2 & 3) << 6 | (g & 3) << 2, any = 0;
            for (int i = 0; i < 64; i++) {
                any |= ids[at + ((i >> 4) << 8 | (i >> 2 & 3) << 4 | i & 3)];
            }
            for (int i = 0; any == 0 && i < 64; i++) {
                ids[at + ((i >> 4) << 8 | (i >> 2 & 3) << 4 | i & 3)] = EMPTY;
            }
        }
        float[] l = together();
        if (first || !Arrays.equals(l, lamps[slot])) {
            lampsChanged |= l.length > 0 || lamps[slot] != null && lamps[slot].length > 0;
            lamps[slot] = l;
        }
        int h = Arrays.hashCode(ids);
        if (!first && h == hash[slot]) {
            return;
        }
        hash[slot] = h;
        for (int i = 0; i < 4096; i++) {
            blocks[((sz & 7) << 4 | i >> 4 & 15) << 14 | ((sy & 7) << 4 | i >> 8) << 7 | (sx & 7) << 4 | i & 15] = ids[i] == EMPTY ? 0 : ids[i];
        }
        version[slot]++;
        lampsChanged = true;
        SECTION.clear();
        for (int z = 0; z < 16; z++) {
            for (int y = 0; y < 16; y++) {
                for (int x = 0; x < 16; x++) {
                    int v = ids[y << 8 | z << 4 | x];
                    SECTION.put((byte) v).put((byte) (v >> 8));
                }
            }
        }
        SECTION.flip();
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, blockTex);
        GL12.glTexSubImage3D(GL12.GL_TEXTURE_3D, 0, (sx & 7) << 4, (sy & 7) << 4, (sz & 7) << 4, 16, 16, 16, GL30.GL_RG, GL11.GL_UNSIGNED_BYTE, SECTION);
    }

    /** Hangs in front of a wall, or of the hole behind it. */
    private static void painting(EntityPainting p, int x0, int y0, int z0) {
        AxisAlignedBB a = p.boundingBox;
        for (int y = Math.max(y0, MathHelper.floor_double(a.minY + 0.1)); y < Math.min(y0 + 16, a.maxY - 0.1); y++) {
            for (int z = Math.max(z0, MathHelper.floor_double(a.minZ + 0.02)); z < Math.min(z0 + 16, a.maxZ - 0.02); z++) {
                for (int x = Math.max(x0, MathHelper.floor_double(a.minX + 0.02)); x < Math.min(x0 + 16, a.maxX - 0.02); x++) {
                    int i = (y - y0) << 8 | (z - z0) << 4 | x - x0;
                    ids[i] = ids[i] == 0 ? (short) (PAINTINGS + p.hangingDirection) : ids[i];
                }
            }
        }
    }

    /** One came or went. */
    static void painting(Entity e) {
        if (e instanceof EntityPainting) {
            AxisAlignedBB a = e.boundingBox;
            changed(MathHelper.floor_double(a.minX), MathHelper.floor_double(a.minY), MathHelper.floor_double(a.minZ), MathHelper.floor_double(a.maxX), MathHelper.floor_double(a.maxY), MathHelper.floor_double(a.maxZ));
        }
    }

    /** What a block is to a ray (0 nothing, 1 all of it, else its shape); a lamp is written down. */
    private static int block(World w, int id, int x, int y, int z) {
        Block b = Block.blocksList[id];
        if (b == null) {
            return 0;
        }
        int light = McplusColorLight.emitColour(id);
        if (light != 0) {
            lamp(w, b, id, light, x, y, z);
            if (Block.lightValue[id] > 0) {
                return 0; // its own light starts inside it
            }
        }
        if (Block.opaqueCubeLookup[id]) {
            return 1;
        }
        if ((b instanceof BlockFence || b instanceof BlockWall) && (lampBlock(w.getBlockId(x, y + 1, z)) || lampBlock(w.getBlockId(x, y - 1, z)))) {
            return 0; // the post a lamp stands or hangs on: so near to the middle of its light it would hide all below
        }
        Material m = b.blockMaterial;
        if (m.isLiquid() || m == Material.glass || m == Material.ice || m == Material.portal || m == Material.air) {
            return 0;
        }
        return shape(w, b, id, w.getBlockMetadata(x, y, z), x, y, z);
    }

    // ---- lamps

    private static boolean lampBlock(int id) {
        return Block.lightValue[id] > 0 && Block.blocksList[id] != null && Block.blocksList[id].renderAsNormalBlock();
    }

    private static final int[][] SIDES = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    private static void lamp(World w, Block b, int id, int light, int x, int y, int z) {
        if (id == Block.furnaceBurning.blockID) { // only its mouth glows
            int face = w.getBlockMetadata(x, y, z), i = face == 2 ? 5 : face == 3 ? 4 : face == 4 ? 1 : 0;
            int[] d = SIDES[i];
            if (!Block.opaqueCubeLookup[w.getBlockId(x + d[0], y, z + d[2])]) {
                found(x + 0.5 + d[0] * 0.53, y + 0.28, z + 0.5 + d[2] * 0.53, light, i + 1, true); // where the fire is
                found[foundN * SIZE - 1] = MOUTH;
            }
            return;
        }
        boolean cube = b.renderAsNormalBlock(), lava = b.blockMaterial == Material.lava;
        double px = x + 0.5, py = y + 0.5, pz = z + 0.5;
        if (cube || lava) {
            int open = 0, clear = 0;
            for (int i = 0; i < 6; i++) {
                int[] d = SIDES[i];
                int n = w.getBlockId(x + d[0], y + d[1], z + d[2]);
                if (!Block.opaqueCubeLookup[n] && n != id && !(lava && Block.blocksList[n] != null && Block.blocksList[n].blockMaterial == Material.lava)) {
                    open |= 1 << i;
                    clear |= lava || solid(n) ? 0 : 1 << i;
                } else if (n == id) {
                    clear |= 1 << i;
                }
            }
            boolean between = false; // blocks on two opposite sides, or on a side and slabs or stairs on the other: from its middle light would come out as if from a deep hole
            for (int i = 0; i < 6; i += 2) {
                between |= (open & clear) != 0 && (clear >> i & 3) == 0;
            }
            if (open == 0) {
                return;
            }
            if (Integer.bitCount(open) < 3 || between || Block.lightValue[id] == 0) { // set into a wall or the floor: the light is in front of each open side, or what is level with it would be dark
                boolean inside = false;
                for (int i = 0; i < 6; i++) {
                    if ((open >> i & 1) != 0) {
                        int[] d = SIDES[i];
                        int n = w.getBlockId(x + d[0], y + d[1], z + d[2]);
                        // behind trapdoors or bars the light stays in its block, or it would start in the middle of their wood: one for all such sides
                        if (!solid(n)) {
                            found(px + d[0] * 0.8, py + d[1] * 0.8, pz + d[2] * 0.8, light, i + 1, true);
                        } else if (!inside) {
                            inside = true;
                            found(px, py, pz, light, 7, true);
                        }
                    }
                }
                return;
            }
        } else if (b instanceof BlockTorch) {
            int at = w.getBlockMetadata(x, y, z);
            py = y + (at >= 1 && at <= 4 ? 0.9 : 0.7);
            px += at == 1 ? -0.12 : at == 2 ? 0.12 : 0.0; // (nearer the middle of its block than the flame, or a wall one block further back stays dark beside it)
            pz += at == 3 ? -0.12 : at == 4 ? 0.12 : 0.0;
        }
        found(px, py, pz, light, 0, cube || lava);
        if (id == Block.portal.blockID) {
            found[foundN * SIZE - SIZE + 3] = PORTAL;
        }
    }

    /** Something with wood, stone or iron in it, not air, water, plants or glass. */
    private static boolean solid(int id) {
        Block b = Block.blocksList[id];
        return b != null && !b.blockMaterial.isLiquid() && b.getRenderType() != 1 && b.blockMaterial.blocksMovement() && b.blockMaterial != Material.glass;
    }

    private static int[] sides = new int[256];

    /** side: 0, or 1 to 6 for a light in front of that side of its block (see SIDES), 7 for one that stays behind bars or trapdoors. block: as wide as a block, not a flame. */
    private static void found(double px, double py, double pz, int light, int side, boolean block) {
        int r = light & 15, g = light >> 4 & 15, bl = light >> 8 & 15, l = Math.max(r, Math.max(g, bl));
        if (foundN * SIZE + SIZE > found.length) {
            found = Arrays.copyOf(found, found.length * 2);
            sides = Arrays.copyOf(sides, sides.length * 2);
        }
        float[] f = {(float) px, (float) py, (float) pz, l, r / (float) l, g / (float) l, bl / (float) l, block ? 0.375F : 0.125F};
        sides[foundN] = side;
        System.arraycopy(f, 0, found, foundN++ * SIZE, SIZE);
    }

    private static long place(float[] f, int o) {
        return ((long) MathHelper.floor_float(f[o]) & 0xFFFFFFL) << 32 | (MathHelper.floor_float(f[o + 2]) & 0xFFFFFFL) << 8 | MathHelper.floor_float(f[o + 1]) & 255;
    }

    /**
     * Lights of the same kind next to each other (a wall of glowstone, a sea of lava, a row of torches) become one
     * larger light for up to 4 blocks each way: the same look for far fewer rays, and room for others among the 8 of a place.
     */
    private static float[] together() {
        if (foundN == 0) {
            return NONE;
        }
        Map<Long, List<Integer>> at = new HashMap<Long, List<Integer>>();
        for (int i = 0; i < foundN; i++) {
            at.computeIfAbsent(place(found, i * SIZE), k -> new ArrayList<Integer>()).add(i);
        }
        boolean[] done = new boolean[foundN];
        float[] out = new float[foundN * SIZE];
        boolean[] joined = new boolean[foundN];
        int n = 0;
        for (int first = 0; first < foundN; first++) {
            if (done[first]) {
                continue;
            }
            List<Integer> group = new ArrayList<Integer>();
            group.add(first);
            done[first] = true;
            float[] lo = Arrays.copyOfRange(found, first * SIZE, first * SIZE + 3), hi = lo.clone();
            // (Low follows one ray to a light: one close behind bars would leave everything behind the nearest bar dark)
            float most = (colours & 4) == 0 && fine(lo, 1) ? 1.1F : 3.1F;
            for (int g = 0; g < group.size(); g++) {
                int o = group.get(g) * SIZE;
                for (int d = 0; d < 6; d++) {
                    float[] next = {found[o] + SIDES[d][0], found[o + 1] + SIDES[d][1], found[o + 2] + SIDES[d][2]};
                    List<Integer> there = at.get(place(next, 0));
                    for (int i = 0; there != null && i < there.size(); i++) {
                        int c = there.get(i), p = c * SIZE;
                        boolean same = !done[c] && sides[c] == sides[first] && Math.abs(found[p] - next[0]) + Math.abs(found[p + 1] - next[1]) + Math.abs(found[p + 2] - next[2]) < 0.1F;
                        for (int k = 3; k < 7; k++) {
                            same &= found[p + k] == found[o + k];
                        }
                        for (int k = 0; k < 3; k++) {
                            same &= Math.max(hi[k], found[p + k]) - Math.min(lo[k], found[p + k]) < most;
                        }
                        if (same) {
                            done[c] = true;
                            group.add(c);
                            for (int k = 0; k < 3; k++) {
                                lo[k] = Math.min(lo[k], found[p + k]);
                                hi[k] = Math.max(hi[k], found[p + k]);
                            }
                        }
                    }
                }
            }
            float full = 1.0F;
            for (int k = 0; k < 3; k++) {
                full *= hi[k] - lo[k] + 1.0F;
            }
            float[] middle = {(lo[0] + hi[0]) / 2.0F, (lo[1] + hi[1]) / 2.0F, (lo[2] + hi[2]) / 2.0F};
            if (Math.round(full) != group.size()) { // an odd shape: its middle may be inside a wall, the light nearest to that isn't
                float best = 1.0E9F;
                int near = first;
                for (int i : group) {
                    float d = Math.abs(found[i * SIZE] - middle[0]) + Math.abs(found[i * SIZE + 1] - middle[1]) + Math.abs(found[i * SIZE + 2] - middle[2]);
                    if (d < best) {
                        best = d;
                        near = i;
                    }
                }
                middle = Arrays.copyOfRange(found, near * SIZE, near * SIZE + 3);
            }
            System.arraycopy(found, first * SIZE, out, n * SIZE, SIZE);
            int side = sides[first], size = 0;
            // near bars and fences no wider than one block, or their shadows are lost; a wall of light 3 blocks wide or more keeps its width, or each piece's sharp shadows cross
            boolean wall = (colours & 4) != 0 && Math.max(hi[0] - lo[0], Math.max(hi[1] - lo[1], hi[2] - lo[2])) > 1.9F;
            boolean close = fine(middle, 1);
            int widest = wall ? 15 : close && soft > 0.0F ? 0 : close || fine(middle, 3) ? 3 : 8;
            for (int k = 0; k < 3; k++) {
                float own = side > 0 && side < 7 && (side - 1) / 2 == k ? 0.0F : found[first * SIZE + 7]; // (in front of a side: flat)
                size |= Math.min(widest, Math.round((Math.min(middle[k] - lo[k], hi[k] - middle[k]) + own) * 8.0F)) << k * 4;
                out[n * SIZE + k] = middle[k] - (side > 0 && side < 7 && close && !wall ? SIDES[side - 1][k] * 0.25F : 0.0F); // (back from bars right in front, or only the nearest ones show)
            }
            joined[n] = group.size() > 1 || side > 0; // (those in front of a block's sides belong there)
            out[n++ * SIZE + 7] = size | (side < 7 ? side << 12 : 0) | (found[first * SIZE + 7] == MOUTH ? WAY : 0); // (sort takes the side out again)
        }
        return clumped > 0.0F ? clump(out, n, joined) : Arrays.copyOf(out, n * SIZE);
    }

    /**
     * Light Clumping: lights of the same kind up to that many blocks from the first one become one, where the one nearest
     * to their middle is (not walls and pools of light, joined already). Only where shadows come from changes: how bright places are is still the game's own light.
     */
    private static float[] clump(float[] l, int n, boolean[] joined) {
        boolean[] done = new boolean[n];
        float[] out = new float[n * SIZE];
        int m = 0;
        for (int i = 0; i < n; i++) {
            if (done[i]) {
                continue;
            }
            int[] group = new int[n];
            int g = 0;
            boolean alone = joined[i];
            float x = 0.0F, y = 0.0F, z = 0.0F;
            for (int k = i; k < n; k++) {
                int a = i * SIZE, b = k * SIZE;
                if (!done[k] && (k == i || !alone && !joined[k] && sees(l, group, g, b)) && l[a + 3] == l[b + 3] && l[a + 4] == l[b + 4] && l[a + 5] == l[b + 5] && l[a + 6] == l[b + 6] && far(l, b, l[a], l[a + 1], l[a + 2]) <= clumped + 0.6F) {
                    done[k] = true;
                    group[g++] = k;
                    x += l[b];
                    y += l[b + 1];
                    z += l[b + 2];
                }
            }
            int best = group[0];
            float spread = 0.0F;
            for (int k = 0; k < g; k++) {
                float d = far(l, group[k] * SIZE, x / g, y / g, z / g);
                spread += d / g;
                best = d < far(l, best * SIZE, x / g, y / g, z / g) ? group[k] : best;
            }
            System.arraycopy(l, best * SIZE, out, m * SIZE, SIZE);
            out[m++ * SIZE + 3] += spread; // (it reaches what the ones further out lit)
        }
        return Arrays.copyOf(out, m * SIZE);
    }

    /** No whole block is between a light and those of a group: round a corner each lights another wall. */
    private static boolean sees(float[] l, int[] group, int n, int o) {
        for (int i = 0; i < n; i++) {
            int a = group[i] * SIZE;
            for (float t = 0.05F; t < 1.0F; t += 0.05F) {
                int x = MathHelper.floor_float(l[a] + (l[o] - l[a]) * t) & 15, y = MathHelper.floor_float(l[a + 1] + (l[o + 1] - l[a + 1]) * t) & 15, z = MathHelper.floor_float(l[a + 2] + (l[o + 2] - l[a + 2]) * t) & 15;
                if (ids[y << 8 | z << 4 | x] == 1) {
                    return false;
                }
            }
        }
        return true;
    }

    private static float far(float[] l, int o, float x, float y, float z) {
        float dx = l[o] - x, dy = l[o + 1] - y, dz = l[o + 2] - z;
        return (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /** Something with a shape finer than a block is within this many blocks of this place (as far as the section being read goes). */
    private static boolean fine(float[] at, int r) {
        int x = MathHelper.floor_float(at[0]), y = MathHelper.floor_float(at[1]), z = MathHelper.floor_float(at[2]), sx = x & ~15, sy = y & ~15, sz = z & ~15;
        for (int i = 0; i < 343; i++) {
            int dx = i % 7 - 3, dy = i / 49 - 3, dz = i / 7 % 7 - 3, bx = x + dx - sx, by = y + dy - sy, bz = z + dz - sz;
            if (Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz))) <= r && (bx | by | bz) >= 0 && bx < 16 && by < 16 && bz < 16 && ids[by << 8 | bz << 4 | bx] > 1) {
                return true;
            }
        }
        return false;
    }

    // ---- mobs in the way

    /** How far each mob's shadow has faded in. */
    private static Map<Entity, Float> mobsShown = new HashMap<Entity, Float>();
    private static long mobsAt;

    private static final int MOBS = 12;
    /** Mobs, and carts and boats, throw shadows from lamps up to this many blocks away. */
    private static final double MOB_FAR = 40.0, CART_FAR = 20.0;

    /** The nearest mobs and players that some lamp or dynamic light shines on, for cast.glsl (silverMobs, silverMobBoxes, silverMobTurns). */
    static void mobs(Minecraft mc, float partial, double x, double y, double z, boolean on, float reach, float[] out, float[] boxes, float[] turns) {
        int n = 0;
        double[] mid = McplusIso.active ? McplusIso.traced : new double[] {x, y, z}; // the nearest to here
        if (on && mid != null) {
            final List<double[]> near = new ArrayList<double[]>();
            List<Entity> all = new ArrayList<Entity>();
            for (Object o : mc.theWorld.loadedEntityList) {
                Entity e = (Entity) o;
                boolean living = e instanceof EntityLivingBase;
                if (!living && !(e instanceof EntityMinecart) && !(e instanceof EntityBoat) || e.isInvisible() || e instanceof EntityPlayerSP && ((EntityPlayerSP) e).mcplusSpectator()) {
                    continue;
                }
                double dx = e.posX - mid[0], dy = e.posY - mid[1], dz = e.posZ - mid[2], d = dx * dx + dy * dy + dz * dz, far = McplusIso.active ? 64.0 : Math.min(reach, living ? MOB_FAR : CART_FAR);
                if (d > far * far) {
                    continue;
                }
                double feet = e.boundingBox.minY; // (posY is the eyes for the player here: above a doorway, where no light is)
                int bx = MathHelper.floor_double(e.posX), by = MathHelper.floor_double(feet + 0.5), bz = MathHelper.floor_double(e.posZ);
                if (mc.theWorld.getSavedLightValue(EnumSkyBlock.Block, bx, by, bz) > 0 || McplusDynamicLight.levelAt(e.posX, feet + 0.5, e.posZ) > 0.0F) {
                    near.add(new double[] {mobsShown.containsKey(e) ? d * 0.6 : d, all.size(), d}); // (who has a shadow keeps it when another is about as near)
                    all.add(e);
                }
            }
            near.sort((a, b) -> Double.compare(a[0], b[0]));
            // in a pen or a mob farm their shadows are one dark patch: the nearest two within 3 blocks of each other do
            for (int i = 0; i < near.size(); i++) {
                Entity e = all.get((int) near.get(i)[1]);
                int round = 0;
                for (int k = 0; k < i && round < 2; k++) {
                    round += all.get((int) near.get(k)[1]).getDistanceSqToEntity(e) < 9.0 ? 1 : 0;
                }
                if (round == 2 && !(e instanceof EntityPlayer)) {
                    near.remove(i--);
                } else if (i >= MOBS - 3) {
                    break;
                }
            }
            while (near.size() > MOBS - 3) {
                near.remove(near.size() - 1);
            }
            int stay = near.size();
            for (Entity e : mobsShown.keySet()) { // the others' shadows fade out, they don't just go
                boolean here = false;
                for (int i = 0; i < stay; i++) {
                    here |= all.get((int) near.get(i)[1]) == e;
                }
                if (!here && !e.isDead && e.worldObj == mc.theWorld && near.size() < MOBS) {
                    near.add(new double[] {0.0, all.size(), e.getDistanceSq(mid[0], mid[1], mid[2])});
                    all.add(e);
                }
            }
            Map<Entity, Float> now = new HashMap<Entity, Float>();
            float step = Math.min(0.1F, (System.nanoTime() - mobsAt) / 1.0E9F) * 2.5F;
            mobsAt = System.nanoTime();
            for (; n < Math.min(MOBS, near.size()); n++) {
                Entity e = all.get((int) near.get(n)[1]);
                EntityLivingBase mob = e instanceof EntityLivingBase ? (EntityLivingBase) e : null;
                float was = mob == null ? e.prevRotationYaw : mob.prevRenderYawOffset, is = mob == null ? e.rotationYaw : mob.renderYawOffset;
                float h = e.height, w = e.width, yaw = (was + MathHelper.wrapAngleTo180_float(is - was) * partial) * 0.017453292F;
                out[n * 4] = (float) (e.lastTickPosX + (e.posX - e.lastTickPosX) * partial - x);
                out[n * 4 + 1] = (float) (e.lastTickPosY + (e.posY - e.lastTickPosY) * partial - y - (mob == null || e instanceof EntityPlayerSP ? e.yOffset : 0.0F)) + h / 2.0F;
                out[n * 4 + 2] = (float) (e.lastTickPosZ + (e.posZ - e.lastTickPosZ) * partial - z);
                out[n * 4 + 3] = (float) Math.sqrt(h * h / 4.0F + w * w * 0.75F);
                if (mob == null) {
                    box(boxes, n * 48, 0.0F, w / 2.0F, -h / 2.0F, h / 2.0F, 0.0F, w / 2.0F, 0.0F, 0.0F);
                    boxes[n * 48 + 8] = boxes[n * 48 + 12] = 0.0F; // (no more boxes)
                } else {
                    pose(mob, partial, h, w, boxes, n * 48);
                }
                turns[n * 4] = MathHelper.cos(yaw);
                turns[n * 4 + 1] = MathHelper.sin(yaw);
                turns[n * 4 + 2] = mob == null ? 1.0F : 0.0F;
                // by day the sun is far stronger than any lamp; and they come and go slowly
                double off = Math.sqrt(near.get(n)[2]), far = McplusIso.active ? 1.0E9 : Math.min(reach, mob != null ? MOB_FAR : CART_FAR);
                float day = mc.theWorld.provider.hasNoSky ? 0.0F : mc.theWorld.getSavedLightValue(EnumSkyBlock.Sky, MathHelper.floor_double(e.posX), MathHelper.floor_double(e.boundingBox.minY + 0.5), MathHelper.floor_double(e.posZ)) / 15.0F
                    * Math.max(0.0F, Math.min(1.0F, (mc.theWorld.getSunBrightness(partial) - 0.2F) * 1.5F));
                Float was0 = mobsShown.get(e);
                float shown = McplusIso.active ? 1.0F : Math.min(1.0F, (was0 == null ? 0.0F : was0) + step);
                if (n >= stay) {
                    shown = Math.max(0.0F, was0 - step);
                }
                if (shown > 0.0F) {
                    now.put(e, shown);
                }
                turns[n * 4 + 3] = (e instanceof EntityPlayer ? 0.45F * (1.0F - day) : 0.85F * (1.0F - 0.6F * day)) * shown * (float) Math.max(0.0, Math.min(1.0, (far - off) / 10.0));
            }
            mobsShown = now;
        }
        if (n < MOBS) {
            out[n * 4 + 3] = 0.0F; // the end
        }
        mobCount = n;
    }

    static int mobCount; // for the self-test

    /** The six boxes of a mob, with its legs and arms where its walk has them. */
    private static void pose(EntityLivingBase e, float partial, float h, float w, float[] to, int o) {
        float much = Math.min(1.0F, e.prevLimbSwingAmount + (e.limbSwingAmount - e.prevLimbSwingAmount) * partial);
        if (e instanceof EntityPlayerSP && Minecraft.getMinecraft().gameSettings.thirdPersonView == 0) {
            much *= 0.3F; // (one's own legs, which one doesn't see, swung in and out of the light in front of one's feet)
        }
        float step = MathHelper.cos((e.limbSwing - e.limbSwingAmount * (1.0F - partial)) * 0.6662F) * much;
        if (e instanceof EntitySlime) { // (magma cubes too)
            for (int k = 0; k < 6; k++) {
                box(to, o + k * 8, 0.0F, w / 2.0F, -h / 2.0F, h / 2.0F, 0.0F, w / 2.0F, 0.0F, 0.0F);
            }
        } else if (h > w * 1.5F && !(e instanceof EntityCreeper)) { // stands up: pixels of a 32 high figure
            float p = h / 32.0F, m = h / 2.0F, hit = MathHelper.sin(e.getSwingProgress(partial) * (float) Math.PI) * 1.2F;
            boolean sneaks = e.isSneaking(), rides = e.isRiding(), reaches = e instanceof EntityZombie || e instanceof EntitySkeleton;
            float leg = rides ? 1.25F : step * 1.4F, back = sneaks ? -4.0F * p : 0.0F, hip = (sneaks ? 15.0F : 12.0F) * p - m, bend = (sneaks ? -0.4F : 0.0F) + (rides ? 0.6F : 0.0F); // (sneaking: up into the bent body, or light shines between)
            box(to, o, -2.0F * p, 2.0F * p, -m, hip, back, 2.0F * p, 12.0F * p - m, rides ? leg : -leg);
            box(to, o + 8, 2.0F * p, 2.0F * p, -m, hip, back, 2.0F * p, 12.0F * p - m, leg);
            box(to, o + 16, 0.0F, 4.0F * p, 12.0F * p - m, 24.0F * p - m, 0.0F, 2.0F * p, 24.0F * p - m, sneaks ? -0.5F : 0.0F);
            box(to, o + 24, -6.0F * p, 2.0F * p, 12.0F * p - m, 24.0F * p - m, 0.0F, 2.0F * p, 22.0F * p - m, (reaches ? 1.5F : step + bend) + hit);
            box(to, o + 32, 6.0F * p, 2.0F * p, 12.0F * p - m, 24.0F * p - m, 0.0F, 2.0F * p, 22.0F * p - m, reaches ? 1.5F : bend - step);
            box(to, o + 40, 0.0F, 4.0F * p, 24.0F * p - m, m, 0.0F, 4.0F * p, 0.0F, 0.0F);
        } else { // four legs: they go in pairs, corner to corner
            boolean creeper = e instanceof EntityCreeper;
            float m = h / 2.0F, legs = h * (creeper ? 0.23F : 0.4F) - m, x = w * 0.2F, z = w * (creeper ? 0.33F : 0.4F), t = w * 0.13F;
            for (int k = 0; k < 4; k++) {
                box(to, o + k * 8, (k & 1) == 0 ? -x : x, t, -m, legs, k < 2 ? z : -z, t, legs, (k == 0 || k == 3 ? step : -step) * 1.2F);
            }
            box(to, o + 32, 0.0F, w * (creeper ? 0.33F : 0.38F), legs, creeper ? h * 0.7F - m : h * 0.9F - m, 0.0F, w * (creeper ? 0.17F : 0.55F), 0.0F, 0.0F);
            box(to, o + 40, 0.0F, w * (creeper ? 0.33F : 0.25F), creeper ? h * 0.7F - m : h * 0.55F - m, m, creeper ? 0.0F : w * 0.7F, w * (creeper ? 0.33F : 0.25F), 0.0F, 0.0F);
        }
    }

    /** One box from the mob's middle: to its left, half its width, from and to which height, how far forward, half its depth; turned forward by angle round that height (joint). */
    private static void box(float[] to, int o, float x, float halfW, float y0, float y1, float z, float halfL, float joint, float angle) {
        to[o] = x - halfW;
        to[o + 1] = y0;
        to[o + 2] = z - halfL;
        to[o + 3] = joint;
        to[o + 4] = x + halfW;
        to[o + 5] = y1;
        to[o + 6] = z + halfL;
        to[o + 7] = MathHelper.clamp_float(angle, -1.5F, 1.5F);
    }

    /** What the other thread made: which lamps each cell has, and the lamps. */
    private static final class Sorted {
        ShortBuffer cells; // null: as they were
        FloatBuffer list;
        int slices; // which eighths of KNOWN_OUT are new
    }

    private static volatile Sorted sorted;
    private static volatile boolean sorting;

    private static void sortLamps() {
        Sorted done = sorted;
        if (done != null) {
            sorted = null;
            if (done.cells != null) {
                GL13.glActiveTexture(GL13.GL_TEXTURE0 + UNIT);
                GL11.glBindTexture(GL12.GL_TEXTURE_3D, cellTex);
                GL12.glTexSubImage3D(GL12.GL_TEXTURE_3D, 0, 0, 0, 0, 32 * PER_CELL, 32, 32, GL11.GL_RED, GL11.GL_UNSIGNED_SHORT, done.cells);
                GL13.glActiveTexture(GL13.GL_TEXTURE0 + UNIT + 3);
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, lampTex);
                GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 1024, LAMPS / 512, GL11.GL_RGBA, GL11.GL_FLOAT, done.list);
            }
            GL13.glActiveTexture(GL13.GL_TEXTURE0 + KNOWN);
            GL11.glBindTexture(GL12.GL_TEXTURE_3D, knownTex);
            ByteBuffer part = KNOWN_OUT.duplicate(); // (the lamps' thread still writes in KNOWN_OUT: a limit set there stopped it half way)
            for (int i = 0; i < 16; i++) {
                if ((done.slices >> i & 1) != 0) {
                    part.limit((i + 1) << 18).position(i << 18);
                    GL12.glTexSubImage3D(GL12.GL_TEXTURE_3D, 0, 0, 0, i * 8, 128, 128, 8, GL30.GL_RG, GL11.GL_UNSIGNED_BYTE, part);
                }
            }
            if (done.cells != null && since != 0L && McplusAutoTest.ENABLED) {
                late += String.format(java.util.Locale.ROOT, " %.0f (%.0f)", (System.nanoTime() - since) / 1.0E6, knownMs);
                since = 0L;
            }
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
        }
        if (!lampsChanged || sorting || sorted != null) { // (in this order: the thread hands over first)
            return;
        }
        lampsChanged = false;
        sorting = true;
        final float[][] in = lamps.clone(); // (the lists themselves never change)
        final long[] was = new long[512];
        for (int i = 0; i < 512; i++) {
            was[i] = key[i] * 31L + version[i];
        }
        final boolean all = forget;
        forget = false;
        Thread t = new Thread("Lamp light") {
            @Override
            public void run() {
                try {
                    Sorted last = sort(in, was, all);
                    while (sorted != null) { // (the first part still waits for the next frame)
                        Thread.sleep(1L);
                    }
                    sorted = last;
                } catch (InterruptedException e) {
                    lampsChanged = true;
                } finally {
                    sorting = false;
                }
            }
        };
        t.setDaemon(true);
        t.setPriority(Thread.NORM_PRIORITY - 1);
        t.start();
    }

    /** A cell is all behind a light in the block at, which shines this way (1, -1; 0: not along here). */
    private static boolean behind(int cell, int at, int way) {
        return way > 0 && cell * 4 + 4 <= at || way < 0 && cell * 4 > at;
    }

    /** (Only the lamps' thread uses them, one at a time.) */
    private static final short[] MANY_OF = new short[32 * 32 * 32 * MANY];
    private static final float[] POWER = new float[MANY_OF.length];

    private static Sorted sort(float[][] in, long[] was, boolean all) {
        Sorted out = new Sorted();
        out.cells = BufferUtils.createShortBuffer(32 * 32 * 32 * PER_CELL);
        out.list = BufferUtils.createFloatBuffer(LAMPS * 8);
        final short[] many = MANY_OF;
        final float[] power = POWER;
        Arrays.fill(many, (short) 0);
        Arrays.fill(power, 0.0F);
        boolean white = !McplusOptions.colouredLight; // (what they light is; their fog keeps their colour, or it was all white)
        out.list.position(8); // 0: no lamp
        int n = 1;
        for (float[] l : in) {
            for (int o = 0; l != null && o < l.length && n < LAMPS; o += SIZE, n++) { // shortcut: 8191 lamps, wider picture if a world ever has more in reach
                float x = l[o], y = l[o + 1], z = l[o + 2], level = l[o + 3];
                out.list.put(wrap(x)).put(wrap(y)).put(wrap(z)).put(level).put(white ? 1.0F : l[o + 4]).put(white ? 1.0F : l[o + 5]).put(white ? 1.0F : l[o + 6]).put((int) l[o + 7] & ((int) l[o + 7] >= WAY ? WAY - 1 : 4095));
                int side = (int) l[o + 7] >> 12 & 7; // set into a wall: nothing behind that sees it
                int[] out0 = side == 0 ? SIDES[0] : SIDES[side - 1];
                int lx = MathHelper.floor_float(x), ly = MathHelper.floor_float(y), lz = MathHelper.floor_float(z);
                float far = level * REACH + 3.5F; // (a cell's middle to its corner)
                for (int cx = (int) Math.floor((x - far) / 4.0F); cx <= (int) Math.floor((x + far) / 4.0F); cx++) {
                    for (int cy = (int) Math.floor((y - far) / 4.0F); cy <= (int) Math.floor((y + far) / 4.0F); cy++) {
                        for (int cz = (int) Math.floor((z - far) / 4.0F); cz <= (int) Math.floor((z + far) / 4.0F); cz++) {
                            if (side != 0 && (behind(cx, lx, out0[0]) || behind(cy, ly, out0[1]) || behind(cz, lz, out0[2]))) {
                                continue;
                            }
                            float dx = cx * 4 + 2 - x, dy = cy * 4 + 2 - y, dz = cz * 4 + 2 - z;
                            float p = far - (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
                            if (p > 0.0F) {
                                add(many, power, (((cz & 31) << 5 | cy & 31) << 5 | cx & 31) * MANY, n, p);
                            }
                        }
                    }
                }
            }
        }
        lampCount = n - 1;
        out.list.clear();
        long t0 = System.nanoTime();
        short[] cells = best(many, out.list, n, was, all);
        out.cells.put(cells).flip();
        Sorted rest = known(cells, out, was, all);
        cellsNow = cells;
        listNow = out.list;
        McplusBounce.changed = true;
        knownMs = (System.nanoTime() - t0) / 1.0E6;
        return rest;
    }

    private static final long[] bestFor = new long[32 * 32 * 32];
    private static final long[] bestOf = new long[32 * 32 * 32];

    /** The 8 lamps for each cell: of up to 64 strong enough, those first that something in it sees. (Lamps in the rooms round it took the places of its own torches.) */
    private static short[] best(short[] many, FloatBuffer list, int lampsN, long[] was, boolean all) {
        short[] cells = new short[32 * 32 * 32 * PER_CELL];
        long[] lampHash = new long[lampsN], round = new long[512];
        for (int i = 8; i < lampsN * 8; i++) {
            lampHash[i >> 3] = lampHash[i >> 3] * 1000003L + Float.floatToRawIntBits(list.get(i));
        }
        for (int s = 0; s < 512; s++) { // what is in the sections a lamp's way can lead through
            for (int i = 0; i < 125; i++) {
                round[s] = round[s] * 1000003L + was[slot((s & 7) + i % 5 - 2, (s >> 3 & 7) + i / 5 % 5 - 2, (s >> 6) + i / 25 - 2)];
            }
        }
        skip = -1;
        int[] spots = new int[64];
        for (int c = 0; c < bestFor.length; c++) {
            int n = 0;
            while (n < MANY && many[c * MANY + n] != 0) {
                n++;
            }
            if (n <= PER_CELL) {
                System.arraycopy(many, c * MANY, cells, c * PER_CELL, n);
                continue;
            }
            int cx = c & 31, cy = c >> 5 & 31, cz = c >> 10;
            long is = round[slot(cx >> 2, cy >> 2, cz >> 2)];
            for (int i = 0; i < n; i++) {
                is = is * 1000003L + lampHash[many[c * MANY + i] & 0xFFFF];
            }
            if (all || bestFor[c] != is) {
                int spotsN = 0;
                for (int i = 0; i < 64; i++) { // (in no order: all over the cell)
                    int k = i * 27 & 63, x = cx * 4 + (k & 3), y = cy * 4 + (k >> 2 & 3), z = cz * 4 + (k >> 4);
                    if (at(x, y, z) != 1 && (at(x + 1, y, z) | at(x - 1, y, z) | at(x, y + 1, z) | at(x, y - 1, z) | at(x, y, z + 1) | at(x, y, z - 1)) != 0) {
                        spots[spotsN++] = k;
                    }
                }
                int count = 0;
                long seen = 0L;
                int[] next = new int[spotsN];
                // the strongest each spot sees, those of the most spots first (a cell can hold parts of several rooms), then the second strongest of some...
                int[] votes = new int[n];
                for (int turn = 0; turn < 64 && count < PER_CELL; turn++) {
                    boolean more = false;
                    for (int k = 0; k < (turn == 0 ? spotsN : Math.min(spotsN, 8)) && count < PER_CELL; k++) {
                        float x = cx * 4 + (spots[k] & 3) + 0.5F, y = cy * 4 + (spots[k] >> 2 & 3) + 0.5F, z = cz * 4 + (spots[k] >> 4) + 0.5F;
                        while (next[k] < n) {
                            int i = next[k]++, o = (many[c * MANY + i] & 0xFFFF) * 8;
                            if (!stopped(x, y, z, x + near128(list.get(o) - x), y + near128(list.get(o + 1) - y), z + near128(list.get(o + 2) - z))) {
                                more = true;
                                if (turn == 0) {
                                    votes[i]++;
                                    break;
                                }
                                count += (seen >> i & 1L) == 0L ? 1 : 0;
                                seen |= 1L << i;
                                break;
                            }
                        }
                    }
                    for (int top = 0; turn == 0 && top >= 0 && count < PER_CELL;) {
                        top = -1;
                        for (int i = 0; i < n; i++) {
                            top = votes[i] > (top < 0 ? 0 : votes[top]) ? i : top;
                        }
                        if (top >= 0) {
                            votes[top] = 0;
                            seen |= 1L << top;
                            count++;
                        }
                    }
                    if (!more) {
                        break;
                    }
                }
                for (int i = 0; count < PER_CELL; i++) { // then the strongest of the rest
                    if ((seen >> i & 1L) == 0L) {
                        seen |= 1L << i;
                        count++;
                    }
                }
                bestFor[c] = is;
                bestOf[c] = seen;
            }
            for (int i = 0, k = 0; i < n; i++) {
                if ((bestOf[c] >> i & 1L) != 0L) {
                    cells[c * PER_CELL + k++] = many[c * MANY + i];
                }
            }
        }
        return cells;
    }

    // ---- what is known without a ray

    /** For every block two bits for each of its place's 8 lamps: 0 follow a ray, 1 all of it sees the lamp, 2 none of it does. */
    private static final ByteBuffer KNOWN_OUT = BufferUtils.createByteBuffer(128 * 128 * 128 * 2);
    private static final long[] knownFor = new long[32 * 32 * 32];
    private static volatile boolean forget = true;
    static double knownMs; // for the self-test
    static int knownLit, knownDark, knownEdge;

    /** Which lamps those bits are for. */
    private static final long[] knownLamps = new long[32 * 32 * 32 * PER_CELL];

    /**
     * Hands out over at once with a ray to follow for each new lamp, so that it has its shadows with the next frame; what this returns saves those rays again.
     * Until then what was known of the other lamps stays: a door that opened had rays followed everywhere round it, for some frames three times as long.
     */
    private static Sorted known(short[] cells, Sorted out, long[] was, boolean all) {
        int[] fresh = new int[knownFor.length];
        int freshN = 0;
        float[] l = new float[PER_CELL * 8];
        long[] lampIs = new long[PER_CELL];
        int lit = 0, dark = 0, edge = 0, later = 0;
        for (int c = 0; c < knownFor.length; c++) {
            int cx = (c & 31) << 2, cy = (c >> 5 & 31) << 2, cz = (c >> 10) << 2, n = 0;
            long is = 0L;
            float x0 = cx, y0 = cy, z0 = cz, x1 = cx + 4, y1 = cy + 4, z1 = cz + 4; // all that can be between this cell and its lamps
            for (; n < PER_CELL && cells[c * PER_CELL + n] != 0; n++) {
                int o = (cells[c * PER_CELL + n] & 0xFFFF) * 8;
                lampIs[n] = 1L;
                for (int k = 0; k < 8; k++) {
                    l[n * 8 + k] = out.list.get(o + k);
                    lampIs[n] = lampIs[n] * 1000003L + Float.floatToRawIntBits(l[n * 8 + k]);
                }
                is = is * 1000003L + lampIs[n];
                float lx = cx + near128(l[n * 8] - cx), ly = cy + near128(l[n * 8 + 1] - cy), lz = cz + near128(l[n * 8 + 2] - cz);
                x0 = Math.min(x0, lx - 2.0F);
                y0 = Math.min(y0, ly - 2.0F);
                z0 = Math.min(z0, lz - 2.0F);
                x1 = Math.max(x1, lx + 2.0F);
                y1 = Math.max(y1, ly + 2.0F);
                z1 = Math.max(z1, lz + 2.0F);
            }
            for (int sx = MathHelper.floor_float(x0) >> 4; n > 0 && sx <= MathHelper.floor_float(x1) >> 4; sx++) {
                for (int sy = MathHelper.floor_float(y0) >> 4; sy <= MathHelper.floor_float(y1) >> 4; sy++) {
                    for (int sz = MathHelper.floor_float(z0) >> 4; sz <= MathHelper.floor_float(z1) >> 4; sz++) {
                        is = is * 1000003L + was[slot(sx, sy, sz)];
                    }
                }
            }
            is = n == 0 ? 0L : is | 1L;
            if (!all && knownFor[c] == is) {
                continue;
            }
            knownFor[c] = is;
            later |= 1 << (cz >> 3);
            fresh[freshN++] = c;
            int[] had = new int[PER_CELL];
            boolean same = !all;
            for (int k = 0; k < PER_CELL; k++) {
                had[k] = -1;
                for (int i = 0; !all && k < n && i < PER_CELL; i++) {
                    had[k] = knownLamps[c * PER_CELL + i] == lampIs[k] ? i : had[k];
                }
                same &= k >= n || had[k] == k;
            }
            for (int k = 0; k < PER_CELL; k++) {
                knownLamps[c * PER_CELL + k] = k < n ? lampIs[k] : 0L;
            }
            if (same) {
                continue;
            }
            out.slices |= 1 << (cz >> 3);
            for (int i = 0; i < 64; i++) {
                int at = (cz + (i >> 4) << 14 | cy + (i >> 2 & 3) << 7 | cx + (i & 3)) * 2, was0 = bits(KNOWN_OUT.getShort(at)), now = 0;
                for (int k = 0; k < n; k++) {
                    now |= had[k] < 0 ? 0 : (was0 >> had[k] * 2 & 3) << k * 2;
                }
                KNOWN_OUT.putShort(at, (short) bits((short) now));
            }
        }
        if (all) {
            out.slices = later = 0xFFFF;
        }
        sorted = out;
        for (int f = 0; f < freshN; f++) {
            int c = fresh[f], cx = (c & 31) << 2, cy = (c >> 5 & 31) << 2, cz = (c >> 10) << 2, n = 0;
            for (; n < PER_CELL && cells[c * PER_CELL + n] != 0; n++) {
                for (int k = 0; k < 8; k++) {
                    l[n * 8 + k] = out.list.get((cells[c * PER_CELL + n] & 0xFFFF) * 8 + k);
                }
            }
            for (int i = 0; i < 64; i++) {
                int x = cx + (i & 3), y = cy + (i >> 2 & 3), z = cz + (i >> 4), bits = 0;
                skip = -1;
                skip = plants[at(x, y, z) & 1023] ? (z & 127) << 14 | (y & 127) << 7 | x & 127 : -1;
                if (n > 0 && at(x, y, z) == 0 && (skip >= 0 || at(x, y - 1, z) != 0 || (at(x + 1, y, z) | at(x - 1, y, z) | at(x, y + 1, z) | at(x, y, z + 1) | at(x, y, z - 1)) != 0)) {
                    for (int k = 0; k < n; k++) {
                        int o = k * 8, size = (int) l[o + 7] & 4095;
                        float lx = x + near128(l[o] - x), ly = y + near128(l[o + 1] - y), lz = z + near128(l[o + 2] - z);
                        float dx = lx - x - 0.5F, dy = ly - y - 0.5F, dz = lz - z - 0.5F, far = l[o + 3] * REACH + 1.0F;
                        if (dx * dx + dy * dy + dz * dz > far * far) {
                            continue; // its light ends before this
                        }
                        float least = (size == 0 ? 0.18F : 0.45F) * soft; // (somewhere() in cast.glsl)
                        float sx = Math.max(least, (size & 15) / 8.0F), sy = Math.max(least, (size >> 4 & 15) / 8.0F), sz = Math.max(least, (size >> 8) / 8.0F);
                        int v = clear(x, y, z, lx, ly, lz, sx, sy, sz) ? 1 : hidden(x, y, z, lx, ly, lz, sx, sy, sz) ? 2 : 0;
                        bits |= v << k * 2;
                        lit += v & 1;
                        dark += v >> 1;
                        edge += v == 0 ? 1 : 0;
                    }
                }
                KNOWN_OUT.putShort((z << 14 | y << 7 | x) * 2, (short) bits((short) bits));
            }
        }
        knownLit = lit;
        knownDark = dark;
        knownEdge = edge;
        Sorted rest = new Sorted();
        rest.slices = later;
        return rest;
    }

    private static volatile short[] cellsNow;
    private static volatile FloatBuffer listNow;

    /** For McplusBounce: the lamps an open block next to something sees: for each the way there, its light (not its screen colour) here, how far it is. */
    static int seen(int x, int y, int z, float[] to) {
        short[] cells = cellsNow;
        FloatBuffer list = listNow;
        if (cells == null || list == null) {
            return 0;
        }
        int c = (((z >> 2 & 31) << 5 | y >> 2 & 31) << 5 | x >> 2 & 31) * PER_CELL, v = bits(KNOWN_OUT.getShort(((z & 127) << 14 | (y & 127) << 7 | x & 127) * 2)), n = 0;
        for (int k = 0; k < PER_CELL && cells[c + k] != 0; k++) {
            int o = (cells[c + k] & 0xFFFF) * 8, is = v >> k * 2 & 3;
            if (is == 2) {
                continue;
            }
            float dx = near128(list.get(o) - x - 0.5F), dy = near128(list.get(o + 1) - y - 0.5F), dz = near128(list.get(o + 2) - z - 0.5F), d = Math.max(0.5F, (float) Math.sqrt(dx * dx + dy * dy + dz * dz));
            float l = Math.min(15.0F, list.get(o + 3) - d * 0.75F) / 15.0F;
            if (l <= 0.0F) {
                continue;
            }
            float b = l / ((1.0F - l) * 3.0F + 1.0F), p = b * b * (is == 1 ? 1.0F : 0.5F);
            to[n * 7] = dx / d;
            to[n * 7 + 1] = dy / d;
            to[n * 7 + 2] = dz / d;
            for (int i = 0; i < 3; i++) {
                float q = list.get(o + 4 + i);
                to[n * 7 + 3 + i] = q * q * p;
            }
            to[n++ * 7 + 6] = d;
        }
        return n;
    }

    /** For McplusBounce: the lamps near an open block, in the way or not: place, level, colour, half its size. Null: none. */
    static FloatBuffer lampsAt(int x, int y, int z, int[] which) {
        short[] cells = cellsNow;
        FloatBuffer list = listNow;
        int c = (((z >> 2 & 31) << 5 | y >> 2 & 31) << 5 | x >> 2 & 31) * PER_CELL;
        if (cells == null || list == null || cells[c] == 0) {
            return null;
        }
        for (int k = 0; k < PER_CELL; k++) {
            which[k] = cells[c + k] & 0xFFFF;
        }
        return list;
    }

    /** All blocks are read again. */
    static void again() {
        Arrays.fill(stale, true);
    }

    /** Self-test: places said to see nothing of a lamp from which it can be seen. */
    static String wrong(double px, double py, double pz) {
        String s = "";
        int bad = 0, all = 0;
        for (int i = 0; i < 48 * 48 * 24; i++) {
            int x = MathHelper.floor_double(px) + i % 48 - 24, z = MathHelper.floor_double(pz) + i / 48 % 48 - 24, y = MathHelper.floor_double(py) + i / 2304 - 12;
            int v = bits(KNOWN_OUT.getShort(((z & 127) << 14 | (y & 127) << 7 | x & 127) * 2));
            if (at(x, y, z) != 0 || v == 0) {
                continue;
            }
            int cell = ((z >> 2 & 31) << 5 | y >> 2 & 31) << 5 | x >> 2 & 31;
            for (float[] l : lamps) {
                for (int o = 0; l != null && o < l.length; o += SIZE) {
                    long is = 1L;
                    float[] f = {wrap(l[o]), wrap(l[o + 1]), wrap(l[o + 2]), l[o + 3], l[o + 4], l[o + 5], l[o + 6], (int) l[o + 7] & 4095};
                    for (float q : f) {
                        is = is * 1000003L + Float.floatToRawIntBits(q);
                    }
                    for (int k = 0; k < PER_CELL; k++) {
                        if (knownLamps[cell * PER_CELL + k] == is && (v >> k * 2 & 3) == 2) {
                            int seen = 0;
                            for (int p = 0; p < 125; p++) {
                                seen += stopped(x + 0.1F + p % 5 * 0.2F, y + 0.1F + p / 5 % 5 * 0.2F, z + 0.1F + p / 25 * 0.2F, x + near128(l[o] - x), y + near128(l[o + 1] - y), z + near128(l[o + 2] - z)) ? 0 : 1;
                            }
                            all++;
                            if (seen > 0 && bad++ < 12) {
                                s += " | " + x + " " + y + " " + z + " sees " + seen + "/125 of " + l[o] + " " + l[o + 1] + " " + l[o + 2] + " size " + (int) l[o + 7];
                            }
                        }
                    }
                }
            }
        }
        return bad + " of " + all + s;
    }

    /** The first four lamps' bits come first in memory. */
    private static int bits(short v) {
        return (KNOWN_OUT.order() == java.nio.ByteOrder.LITTLE_ENDIAN ? v : Short.reverseBytes(v)) & 0xFFFF;
    }

    private static int skip = -1; // the plant looked from

    private static int at(int x, int y, int z) {
        int i = (z & 127) << 14 | (y & 127) << 7 | x & 127;
        return i == skip ? 0 : blocks[i];
    }

    static float near128(float v) {
        return v - (float) Math.floor((v + 64.0F) / 128.0F) * 128.0F;
    }

    /** Nothing at all is in what lies between a block and a lamp (half as big as sx, sy, sz). */
    static boolean clear(int x, int y, int z, float lx, float ly, float lz, float sx, float sy, float sz) {
        int steps = 1 + 2 * (int) Math.max(Math.abs(lx - x), Math.max(Math.abs(ly - y), Math.abs(lz - z)));
        for (int i = 0; i < steps; i++) { // the block shrinks to the lamp on its way there
            float t = (float) i / steps, u = (i + 1.0F) / steps;
            int x0 = low(x, lx - sx, t, u), x1 = high(x, lx + sx, t, u), y0 = low(y, ly - sy, t, u), y1 = high(y, ly + sy, t, u), z0 = low(z, lz - sz, t, u), z1 = high(z, lz + sz, t, u);
            for (int bz = z0; bz <= z1; bz++) {
                for (int by = y0; by <= y1; by++) {
                    for (int bx = x0; bx <= x1; bx++) {
                        if (at(bx, by, bz) != 0) {
                            return false;
                        }
                    }
                }
            }
        }
        return true;
    }

    private static int low(int from, float to, float t, float u) {
        return MathHelper.floor_float(Math.min(from + (to - from) * t, from + (to - from) * u) + 0.001F);
    }

    private static int high(int from, float to, float t, float u) {
        return MathHelper.floor_float(Math.max(from + 1 + (to - from - 1) * t, from + 1 + (to - from - 1) * u) - 0.001F);
    }

    /** Whole blocks are between every corner of a block and the lamp (a gap one block wide is always found by one of them). */
    static boolean hidden(int x, int y, int z, float lx, float ly, float lz, float sx, float sy, float sz) {
        boolean wide = sx + sy + sz > 0.0F;
        for (int c = 0; c < 8; c++) {
            float ax = x + ((c & 1) == 0 ? 0.01F : 0.99F), ay = y + ((c & 2) == 0 ? 0.01F : 0.99F), az = z + ((c & 4) == 0 ? 0.01F : 0.99F);
            if (!stopped(ax, ay, az, lx, ly, lz)) {
                return false;
            }
            for (int k = 0; wide && k < 8; k++) {
                if (!stopped(ax, ay, az, lx + ((k & 1) == 0 ? -sx : sx), ly + ((k & 2) == 0 ? -sy : sy), lz + ((k & 4) == 0 ? -sz : sz))) {
                    return false;
                }
            }
        }
        for (int c = 0; c < 27; c++) { // past two corners only the middle of a block's side may see the lamp
            int cx = c % 3, cy = c / 3 % 3, cz = c / 9;
            if ((cx == 1 || cy == 1 || cz == 1) && !stopped(x + 0.01F + 0.49F * cx, y + 0.01F + 0.49F * cy, z + 0.01F + 0.49F * cz, lx, ly, lz)) {
                return false;
            }
        }
        return true;
    }

    private static boolean stopped(float ax, float ay, float az, float bx, float by, float bz) {
        float dx = bx - ax, dy = by - ay, dz = bz - az;
        int x = MathHelper.floor_float(ax), y = MathHelper.floor_float(ay), z = MathHelper.floor_float(az), gx = MathHelper.floor_float(bx), gy = MathHelper.floor_float(by), gz = MathHelper.floor_float(bz);
        int wx = dx < 0.0F ? -1 : 1, wy = dy < 0.0F ? -1 : 1, wz = dz < 0.0F ? -1 : 1;
        float ix = dx == 0.0F ? 1.0E9F : Math.abs(1.0F / dx), iy = dy == 0.0F ? 1.0E9F : Math.abs(1.0F / dy), iz = dz == 0.0F ? 1.0E9F : Math.abs(1.0F / dz);
        float nx = (wx > 0 ? x + 1 - ax : ax - x) * ix, ny = (wy > 0 ? y + 1 - ay : ay - y) * iy, nz = (wz > 0 ? z + 1 - az : az - z) * iz;
        for (int i = 0; i < 64; i++) {
            if (x == gx && y == gy && z == gz) {
                return false; // (what the lamp is in doesn't count)
            }
            if (at(x, y, z) == 1) {
                return true;
            }
            if (Math.min(nx, Math.min(ny, nz)) > 1.0F) {
                return false;
            }
            if (nx < ny && nx < nz) {
                x += wx;
                nx += ix;
            } else if (ny < nz) {
                y += wy;
                ny += iy;
            } else {
                z += wz;
                nz += iz;
            }
        }
        return false;
    }

    /** Light Fog is seen this far; past what the blocks' pictures hold it comes from farLamps. */
    private static final double FOG_FAR = 128.0;

    /** The lamps under the open sky further away, by section: one for each 8x8x8 blocks, as in lamps, then how strong its fog is. */
    private static final Map<Long, float[]> farLamps = new HashMap<Long, float[]>();
    private static int farAt;

    /** Looks through some of the sections round a place each frame. */
    private static void farLamps(World w, double x, double z) {
        int cx = MathHelper.floor_double(x) >> 4, cz = MathHelper.floor_double(z) >> 4;
        long end = System.nanoTime() + 80000L;
        for (int i = 0; i < 64 && (i == 0 || System.nanoTime() < end); i++) {
            farAt = (farAt + 1) % (17 * 17);
            int sx = cx + farAt % 17 - 8, sz = cz + farAt / 17 - 8;
            ExtendedBlockStorage[] all = w.chunkExists(sx, sz) ? w.getChunkFromChunkCoords(sx, sz).getBlockStorageArray() : null;
            for (int sy = 0; sy < 16; sy++) {
                float[] l = all == null || all[sy] == null || all[sy].isEmpty() ? null : farLamps(all[sy], sx << 4, sy << 4, sz << 4);
                if (l == null) {
                    farLamps.remove(key(sx, sy, sz));
                } else {
                    farLamps.put(key(sx, sy, sz), l);
                }
            }
        }
        if (farAt == 0) {
            farLamps.values().removeIf(l -> Math.abs(l[0] - x) > 160.0 || Math.abs(l[2] - z) > 160.0);
        }
    }

    private static float[] farLamps(ExtendedBlockStorage e, int x0, int y0, int z0) {
        byte[] low = e.getBlockLSBArray();
        float[][] cells = null;
        int n = 0;
        for (int i = 0; i < 4096; i++) {
            int id = low[i] & 255;
            if (id == 0 || Block.lightValue[id] <= 8 || McplusColorLight.emitColour(id) == 0) {
                continue;
            }
            int x = i & 15, y = i >> 8, z = i >> 4 & 15;
            if (e.getExtSkylightValue(x, y, z) == 0 && (y == 15 || e.getExtSkylightValue(x, y + 1, z) == 0)) {
                continue; // in a cave
            }
            cells = cells == null ? new float[8][] : cells;
            int k = x >> 3 | (y >> 3) << 1 | (z >> 3) << 2, c = McplusColorLight.emitColour(id), most = Math.max(c & 15, Math.max(c >> 4 & 15, c >> 8 & 15));
            if (cells[k] == null) {
                cells[k] = new float[] {0.0F, 0.0F, 0.0F, most, (float) (c & 15) / most, (float) (c >> 4 & 15) / most, (float) (c >> 8 & 15) / most, 0.0F, much(id)};
                n++;
            }
            cells[k][0] += x0 + x + 0.5F;
            cells[k][1] += y0 + y + 0.7F;
            cells[k][2] += z0 + z + 0.5F;
            cells[k][7]++;
        }
        float[] l = n == 0 ? null : new float[n * FAR_SIZE];
        for (int k = 0, o = 0; n > 0 && k < 8; k++) {
            if (cells[k] != null) {
                for (int i = 0; i < 3; i++) {
                    cells[k][i] /= cells[k][7];
                }
                System.arraycopy(cells[k], 0, l, o, FAR_SIZE);
                o += FAR_SIZE;
            }
        }
        return l;
    }

    private static final int FAR_SIZE = 9;

    /** A small flame has a halo; the light of a whole glowing block already fills the picture. */
    private static float much(int id) {
        return Block.blocksList[id] instanceof BlockTorch ? 0.8F : id == Block.fire.blockID || Block.blocksList[id].blockMaterial == Material.lava ? 2.6F : id == Block.portal.blockID ? 2.0F : 0.6F;
    }

    private static Shine shine(float[] l, int o, boolean far, boolean first) {
        long k = ((long) MathHelper.floor_float(l[o] * 4.0F) & 0x3FFFFFFL) << 38 | ((long) MathHelper.floor_float(l[o + 2] * 4.0F) & 0x3FFFFFFL) << 12 | MathHelper.floor_float(l[o + 1] * 4.0F) & 0x7FF | (far ? 0x800 : 0);
        Shine s = shining.get(k);
        if (s == null) {
            shining.put(k, s = new Shine());
            s.level = first ? 1.0F : 0.0F;
            s.much = far ? l[o + 8] : -1.0F;
        }
        s.far = far;
        s.lamp = l;
        s.o = o;
        s.round = shineRound;
        return s;
    }

    /**
     * The lamps nearest to a place whose surroundings are in the picture (look: which way it faces; wide: the angle from its middle
     * to its corner), for their light fog: from it, and how far they shine (4 numbers each), then their colour.
     * Returns how many. Each comes and goes slowly (Shine). wet: seen from under water, where only lamps in it count, as those
     * don't from outside.
     */
    static int fog(World w, double x, double y, double z, float[] look, double wide, boolean wet, float[] at, float[] colour, float[] how, float[] beam, float reach, float fog, int n, int most, boolean portals, double power, float day) {
        long now = System.nanoTime();
        float step = Math.min(0.1F, (now - shoneAt) / 1.0E9F) * 1.6F; // (0.6 s from nothing to all)
        boolean first = now - shoneAt > 1000000000L || shoneIn != w; // just come here or turned on: all there at once
        shoneAt = now;
        if (first) {
            shining.clear();
            farLamps.clear();
            shoneIn = w;
        }
        double cos = Math.cos(wide), sin = Math.sin(wide);
        shineRound++;
        double near0 = Math.min(56.0, reach + 16.0); // as far as all blocks and lamps are known
        for (float[] l : lamps) {
            for (int o = 0; l != null && o < l.length; o += SIZE) {
                double dx = l[o] - x, dy = l[o + 1] - y, dz = l[o + 2] - z;
                if (l[o + 3] < (portals ? PORTAL : 9.0F) || dx * dx + dy * dy + dz * dz >= near0 * near0) {
                    continue;
                }
                Shine s = shine(l, o, false, first);
                if (s.much < 0.0F) {
                    s.much = l[o + 3] == PORTAL ? 2.0F : 1.0F;
                    for (int i = -1; i < 6; i++) { // (its light may be in front of it)
                        int[] d = i < 0 ? new int[3] : SIDES[i];
                        int id = w.getBlockId(MathHelper.floor_float(l[o]) + d[0], MathHelper.floor_float(l[o + 1]) + d[1], MathHelper.floor_float(l[o + 2]) + d[2]);
                        if (id != 0 && Block.lightValue[id] > 8 && Block.blocksList[id] != null) {
                            s.much = much(id);
                            break;
                        }
                    }
                }
            }
        }
        if (!portals && !wet && !w.provider.hasNoSky) {
            farLamps(w, x, z);
            for (float[] l : farLamps.values()) {
                for (int o = 0; o < l.length; o += FAR_SIZE) {
                    double dx = l[o] - x, dy = l[o + 1] - y, dz = l[o + 2] - z, d = dx * dx + dy * dy + dz * dz;
                    if (d < FOG_FAR * FOG_FAR && d > (near0 - 12.0) * (near0 - 12.0)) {
                        shine(l, o, true, first);
                    }
                }
            }
        }
        java.util.List<Shine> seen = new ArrayList<Shine>();
        for (java.util.Iterator<Shine> it = shining.values().iterator(); it.hasNext();) {
            Shine s = it.next();
            float[] l = s.lamp;
            int o = s.o;
            double dx = l[o] - x, dy = l[o + 1] - y, dz = l[o + 2] - z, d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            s.away = d;
            s.to = s.round == shineRound ? faded(d, near0, s.far, w.provider.hasNoSky) : 0.0F; // (else it went out)
            double along = dx * look[0] + dy * look[1] + dz * look[2], r = l[o + 3] == PORTAL ? 12.0 : 10.0;
            if (d > r && Math.sqrt(Math.max(0.0, d * d - along * along)) * cos - along * sin > r) {
                s.level = s.to; // behind the player
            } else {
                int bx = MathHelper.floor_float(l[o]), by = MathHelper.floor_float(l[o + 1]), bz = MathHelper.floor_float(l[o + 2]);
                if (s.far || wet == (w.getBlockMaterial(bx, by, bz) == Material.water || w.getBlockMaterial(bx, by + 1, bz) == Material.water)) {
                    seen.add(s);
                }
            }
            if (s.level <= 0.0F && s.to <= 0.0F && s.round != shineRound) {
                it.remove();
            }
        }
        seen.sort((a, b) -> Double.compare(a.away, b.away));
        int few = most - n - 6; // the last places are for those on their way out
        float[] places = new float[seen.size() * 4]; // (side by side in memory, those lit only: towns have hundreds)
        int lit = 0;
        for (Shine s : seen) {
            if (s.level > 0.0F) {
                System.arraycopy(s.lamp, s.o, places, lit, 3);
                places[lit + 3] = s.level;
                lit += 4;
            }
        }
        for (int i = 0; i < seen.size(); i++) { // where many are close together each gives less: a wall full of torches was all fog
            Shine s = seen.get(i);
            if (i >= few && s.level <= 0.0F) {
                continue; // (not shown)
            }
            float near = 0.0F, x0 = s.lamp[s.o], y0 = s.lamp[s.o + 1], z0 = s.lamp[s.o + 2];
            for (int k = 0; k < lit; k += 4) {
                float dx = x0 - places[k], dy = y0 - places[k + 1], dz = z0 - places[k + 2], d = dx * dx + dy * dy + dz * dz;
                if (d < 100.0F) {
                    near += places[k + 3] * (1.0F - d / 100.0F);
                }
            }
            s.share = 1.0F / (float) Math.pow(Math.max(1.0F, near), s.far ? 0.5 : 1.0);
        }
        double cut = few > 0 && few < seen.size() ? seen.get(few).away : 0.0; // (each comes in from nothing with the way there, not all at once when it is among the nearest)
        for (int i = 0; i < seen.size(); i++) {
            Shine s = seen.get(i);
            float in = cut == 0.0 ? 1.0F : (float) Math.max(0.0, Math.min(1.0, (cut - s.away) / (cut * 0.5)));
            float to = i < few ? s.to * in * in * (3.0F - 2.0F * in) : 0.0F;
            s.level = s.level < to ? Math.min(to, s.level + step) : Math.max(to, s.level - step);
            if (s.level <= 0.0F || n >= most) {
                s.level = n >= most ? 0.0F : s.level;
                continue;
            }
            float[] l = s.lamp;
            int o = s.o;
            boolean portal = l[o + 3] == PORTAL;
            at[n * 4] = (float) (l[o] - x);
            at[n * 4 + 1] = (float) (l[o + 1] - y);
            at[n * 4 + 2] = (float) (l[o + 2] - z);
            at[n * 4 + 3] = portal ? 12.0F : 10.0F;
            how[n * 3] = s.far ? 0.0F : portal ? Block.lightValue[Block.portal.blockID] : l[o + 3]; // (its light in the game shows what is in its way)
            int side = s.far || (int) l[o + 7] < WAY ? 0 : (int) l[o + 7] >> 12 & 7; // (a furnace shines forwards)
            for (int k = 0; k < 3; k++) {
                beam[n * 3 + k] = side == 0 ? 0.0F : SIDES[side - 1][k] * 0.5F;
            }
            how[n * 3 + 1] = fog * s.much * s.share;
            how[n * 3 + 2] = portal ? 12.0F : 10.0F;
            // hardly to be seen in daylight; a portal is
            float much = s.level * s.level * (3.0F - 2.0F * s.level) * l[o + 3] / 15.0F * (portal ? 1.2F * (1.0F - 0.45F * day) : 1.0F - 0.85F * day);
            for (int k = 0; k < 3; k++) {
                colour[n * 3 + k] = (float) Math.pow(l[o + 4 + k], power) * much;
            }
            n++;
        }
        return n;
    }

    /** How much of a lamp's fog is seen so far away: less and less over the whole way, with the far lamps taking over from the near ones. */
    private static float faded(double d, double near0, boolean far, boolean alone) { // (alone: no far lamps there)
        double t = Math.max(0.0, Math.min(1.0, (FOG_FAR - d) / (FOG_FAR - 24.0))), over = Math.max(0.0, Math.min(1.0, (near0 - d) / (alone ? near0 * 0.75 : 12.0)));
        return (float) (t * t * (3.0 - 2.0 * t) * (far ? 1.0 - over : over));
    }

    /** A lamp's fog, which comes and goes slowly. */
    private static final class Shine {
        float[] lamp;
        int o, round;
        boolean far;
        float level, to, much, share;
        double away;
    }

    private static final Map<Long, Shine> shining = new HashMap<Long, Shine>();
    private static World shoneIn;
    private static long shoneAt;
    private static int shineRound;

    /** Self-test: the lamp nearest to a place, and what is there. */
    static String near(double x, double y, double z) {
        String s = "none";
        double best = 1.0E9;
        for (float[] l : lamps) {
            for (int o = 0; l != null && o < l.length; o += SIZE) {
                double d = Math.abs(l[o] - x) + Math.abs(l[o + 1] - y) + Math.abs(l[o + 2] - z);
                if (d < best) {
                    best = d;
                    s = l[o] + " " + l[o + 1] + " " + l[o + 2] + " level " + l[o + 3];
                }
            }
        }
        return s;
    }

    private static float wrap(float v) {
        return v - (float) Math.floor(v / 256.0F) * 256.0F;
    }

    private static void add(short[] cells, float[] power, int at, int lamp, float p) {
        int i = at + MANY;
        while (i > at && power[i - 1] < p) {
            i--;
        }
        if (i == at + MANY) {
            return;
        }
        System.arraycopy(cells, i, cells, i + 1, at + MANY - 1 - i);
        System.arraycopy(power, i, power, i + 1, at + MANY - 1 - i);
        cells[i] = (short) lamp;
        power[i] = p;
    }

    // ---- shapes

    private static final Map<Long, Integer> shapeByBlock = new HashMap<Long, Integer>();
    private static final Map<java.util.BitSet, Integer> shapeByMask = new HashMap<java.util.BitSet, Integer>();
    /** The block pictures' alpha; null: read them again. */
    static byte[] pictures;
    private static int atlasW, atlasH;

    private static void pictures() {
        TextureMap map = (TextureMap) Minecraft.getMinecraft().getTextureManager().getTexture(TextureMap.locationBlocksTexture);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        int was = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, map.getGlTextureId());
        atlasW = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
        atlasH = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
        ByteBuffer b = BufferUtils.createByteBuffer(atlasW * atlasH);
        GL11.glPushClientAttrib(GL11.GL_CLIENT_PIXEL_STORE_BIT);
        GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
        GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_ALPHA, GL11.GL_UNSIGNED_BYTE, b);
        GL11.glPopClientAttrib();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, was);
        pictures = new byte[atlasW * atlasH];
        b.get(pictures);
    }

    /** Whether a picture has a solid pixel at u, v (0-15). */
    private static boolean solid(Icon c, int u, int v) {
        if (c == null) {
            return true;
        }
        int x = (int) (c.getInterpolatedU(u + 0.5) * atlasW), y = (int) (c.getInterpolatedV(v + 0.5) * atlasH);
        return x < 0 || y < 0 || x >= atlasW || y >= atlasH || (pictures[y * atlasW + x] & 255) > 25;
    }

    private static int shape(World w, Block b, int id, int meta, int x, int y, int z) {
        long k = id << 4 | meta;
        int type = b.getRenderType();
        if (type == 6 || b instanceof BlockLadder) {
            return 0; // crops: a field of them is all edges, rays through it cost far more than their shadows show; ladders: combs of thin lines on the wall
        }
        if (type != 1 && type != 6 && b.blockMaterial != Material.leaves) { // most others look at what is next to them
            for (int[] d : SIDES) {
                k = k * 65599L * 31L + (w.getBlockId(x + d[0], y + d[1], z + d[2]) << 4 | w.getBlockMetadata(x + d[0], y + d[1], z + d[2]));
            }
        }
        Integer known = shapeByBlock.get(k);
        if (known != null) {
            return known;
        }
        java.util.BitSet m = new java.util.BitSet(4096);
        try {
            draw(m, w, b, type, meta, x, y, z);
        } catch (RuntimeException e) {
            m.clear(); // a block that can't say what it looks like throws no shadow
        }
        int s = m.isEmpty() ? 0 : m.cardinality() == 4096 ? 1 : store(m, type == 1);
        plants[s] |= type == 1 && s > 1;
        if (shapeByBlock.size() > 50000) {
            shapeByBlock.clear();
        }
        shapeByBlock.put(k, s);
        return s;
    }

    /** Shapes of plants: rays from them start past the plant itself. */
    private static final boolean[] plants = new boolean[SHAPES];

    private static int shapesN, plantsN;

    private static int store(java.util.BitSet m, boolean plant) {
        Integer known = shapeByMask.get(m);
        if (known != null) {
            return known;
        }
        if (shapeByMask.isEmpty()) {
            shapesN = 2;
            plantsN = PLANTS;
        }
        if ((plant ? plantsN : shapesN) >= (plant ? PAINTINGS : PLANTS)) {
            return 0; // shortcut: 766 different shapes and 252 plants, a deeper picture if that is ever too few
        }
        int s = plant ? plantsN++ : shapesN++;
        shapeByMask.put(m, s);
        shapesMade = shapeByMask.size();
        picture(m, s);
        return s;
    }

    private static void picture(java.util.BitSet m, int s) {
        // for each free pixel how many round it, each way, are free too (16: all): rays go over those in one step
        int[] free = new int[4096];
        for (int i = 0; i < 4096; i++) {
            free[i] = m.get(i) ? -1 : 16;
        }
        for (int back = 0; back < 2; back++) { // (there and back again gives the true distance)
            for (int k = 0; k < 4096; k++) {
                int i = back == 0 ? k : 4095 - k, x = i & 15, y = i >> 4 & 15, z = i >> 8;
                for (int o = 0; o < 27 && free[i] >= 0; o++) {
                    int nx = x + o % 3 - 1, ny = y + o / 3 % 3 - 1, nz = z + o / 9 - 1;
                    if ((nx | ny | nz) >= 0 && nx < 16 && ny < 16 && nz < 16) {
                        free[i] = Math.min(free[i], free[nz << 8 | ny << 4 | nx] + 1);
                    }
                }
            }
        }
        SHAPE.clear();
        for (int i = 0; i < 4096; i++) {
            SHAPE.put((byte) free[i]); // (solid: 255)
        }
        SHAPE.flip();
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, shapeTex);
        GL12.glTexSubImage3D(GL12.GL_TEXTURE_3D, 0, (s & 15) << 4, (s >> 4 & 15) << 4, s >> 8 << 4, 16, 16, 16, GL11.GL_RED, GL11.GL_UNSIGNED_BYTE, SHAPE);
    }

    /** Fills in a box (in pixels), where the picture seen along its thin side is solid. */
    private static void box(java.util.BitSet m, int x0, int y0, int z0, int x1, int y1, int z1, Icon c) {
        int dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
        for (int z = Math.max(0, z0); z < Math.min(16, z1); z++) {
            for (int y = Math.max(0, y0); y < Math.min(16, y1); y++) {
                for (int x = Math.max(0, x0); x < Math.min(16, x1); x++) {
                    if (dy <= dx && dy <= dz ? solid(c, x, z) : dx <= dz ? solid(c, z, 15 - y) : solid(c, x, 15 - y)) {
                        m.set(z << 8 | y << 4 | x);
                    }
                }
            }
        }
    }

    private static int px(double v) {
        return (int) Math.round(v * 16.0);
    }

    private static void draw(java.util.BitSet m, World w, Block b, int type, int meta, int x, int y, int z) {
        if (type == 1 || type == 6) { // plants: two crossed pictures
            Icon c = b.getIcon(2, meta);
            for (int i = 0; i < 16; i++) {
                for (int v = 0; v < 16; v++) {
                    if (solid(c, i, 15 - v)) {
                        for (int k = i; k < Math.min(16, i + 2); k++) { // (two wide, or rays slip through the corners)
                            m.set(i << 8 | v << 4 | k);
                            m.set(i << 8 | v << 4 | 15 - k);
                        }
                    }
                }
            }
        } else if (b.renderAsNormalBlock() || b.blockMaterial == Material.leaves) { // whole blocks with holes in their sides
            for (int i = 0; i < 6; i++) {
                Icon c = b.getIcon(i, meta);
                int[] d = SIDES[i < 4 ? i + 2 : i - 4];
                for (int far = 0; far < 16; far += 15) {
                    box(m, d[0] != 0 ? far : 0, d[1] != 0 ? far : 0, d[2] != 0 ? far : 0, d[0] != 0 ? far + 1 : 16, d[1] != 0 ? far + 1 : 16, d[2] != 0 ? far + 1 : 16, c);
                }
            }
        } else if (b instanceof BlockFence) {
            BlockFence f = (BlockFence) b;
            box(m, 6, 0, 6, 10, 16, 10, null);
            for (int[] d : SIDES) {
                if (d[1] == 0 && f.canConnectFenceTo(w, x + d[0], y, z + d[2])) {
                    for (int up = 6; up <= 12; up += 6) {
                        box(m, d[0] > 0 ? 8 : d[0] < 0 ? 0 : 7, up, d[2] > 0 ? 8 : d[2] < 0 ? 0 : 7, d[0] > 0 ? 16 : d[0] < 0 ? 8 : 9, up + 3, d[2] > 0 ? 16 : d[2] < 0 ? 8 : 9, null);
                    }
                }
            }
        } else if (b instanceof BlockFenceGate && (meta & 4) == 0) {
            boolean alongX = (meta & 1) == 0;
            for (int i = 0; i < 5; i++) { // two end posts, two rails, the middle
                int from = i == 0 ? 0 : i == 1 ? 14 : i == 4 ? 6 : 2, to = i == 0 ? 2 : i == 1 ? 16 : i == 4 ? 10 : 14, y0 = i < 2 ? 5 : i == 3 ? 12 : 6, y1 = i < 2 ? 16 : i == 2 ? 9 : 15;
                box(m, alongX ? from : 7, y0, alongX ? 7 : from, alongX ? to : 9, y1, alongX ? 9 : to, null);
            }
        } else {
            List<AxisAlignedBB> l = new ArrayList<AxisAlignedBB>();
            b.addCollisionBoxesToList(w, x, y, z, AxisAlignedBB.getBoundingBox(x, y, z, x + 1, y + 1, z + 1), l, null);
            boolean holes = b instanceof BlockPane || b instanceof BlockDoor || b instanceof BlockTrapDoor;
            for (AxisAlignedBB a : l) {
                int x0 = px(a.minX - x), y0 = px(a.minY - y), z0 = px(a.minZ - z), x1 = Math.max(x0 + 1, px(a.maxX - x)), y1 = Math.max(y0 + 1, px(a.maxY - y)), z1 = Math.max(z0 + 1, px(a.maxZ - z));
                box(m, x0, y0, z0, x1, y1, z1, !holes ? null : b instanceof BlockPane ? b.getIcon(2, meta) : b.getBlockTexture(w, x, y, z, x1 - x0 < z1 - z0 ? 4 : 2));
            }
        }
    }

    // ---- pictures on the graphics card

    private static int volume(int format, int w, int h, int d, int layout, int type, int wrap) {
        int t = GL11.glGenTextures();
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, t);
        GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        for (int p : new int[] {GL11.GL_TEXTURE_WRAP_S, GL11.GL_TEXTURE_WRAP_T, GL12.GL_TEXTURE_WRAP_R}) {
            GL11.glTexParameteri(GL12.GL_TEXTURE_3D, p, wrap);
        }
        GL12.glTexImage3D(GL12.GL_TEXTURE_3D, 0, format, w, h, d, 0, layout, type, (ByteBuffer) null);
        return t;
    }

    private static void create() {
        GL13.glActiveTexture(GL13.GL_TEXTURE0 + UNIT);
        blockTex = volume(GL30.GL_RG8, 128, 128, 128, GL30.GL_RG, GL11.GL_UNSIGNED_BYTE, GL11.GL_REPEAT);
        shapeTex = volume(GL30.GL_R8, 256, 256, SHAPES / 16, GL11.GL_RED, GL11.GL_UNSIGNED_BYTE, GL12.GL_CLAMP_TO_EDGE);
        knownTex = volume(GL30.GL_RG8, 128, 128, 128, GL30.GL_RG, GL11.GL_UNSIGNED_BYTE, GL11.GL_REPEAT);
        levelTex = volume(GL30.GL_R8, 128, 128, 128, GL11.GL_RED, GL11.GL_UNSIGNED_BYTE, GL11.GL_REPEAT);
        GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        forget = true;
        cellTex = volume(GL30.GL_R16, 32 * PER_CELL, 32, 32, GL11.GL_RED, GL11.GL_UNSIGNED_SHORT, GL11.GL_REPEAT);
        GL13.glActiveTexture(GL13.GL_TEXTURE0 + UNIT + 3);
        lampTex = McplusShaders.texture();
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA32F, 1024, LAMPS / 512, 0, GL11.GL_RGBA, GL11.GL_FLOAT, (ByteBuffer) null);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        world = null;
        pictures = null;
        Arrays.fill(lamps, null);
        lampsChanged = true;
    }

    /** Puts them on their units. */
    static void bind() {
        if (blockTex == 0) {
            return;
        }
        int[] t = {blockTex, shapeTex, cellTex};
        for (int i = 0; i < 3; i++) {
            GL13.glActiveTexture(GL13.GL_TEXTURE0 + UNIT + i);
            GL11.glBindTexture(GL12.GL_TEXTURE_3D, t[i]);
        }
        GL13.glActiveTexture(GL13.GL_TEXTURE0 + KNOWN);
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, knownTex);
        GL13.glActiveTexture(GL13.GL_TEXTURE0 + UNIT + 3);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, lampTex);
    }

    static void free() {
        for (int t : new int[] {blockTex, shapeTex, cellTex, lampTex, knownTex, levelTex}) {
            if (t != 0) {
                GL11.glDeleteTextures(t);
            }
        }
        blockTex = shapeTex = cellTex = lampTex = knownTex = levelTex = 0;
        world = null;
        sorted = null;
    }
}
