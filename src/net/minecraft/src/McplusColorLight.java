package net.minecraft.src;

import java.nio.FloatBuffer;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GLContext;

/**
 * Coloured block light (option Graphics > Coloured Lighting), on the client only: servers and other players are
 * unchanged.
 *
 * Next to vanilla's one block light value, each block also gets a red, green and blue light level (0-15, packed in
 * Chunk.mcplusRgb per 16x16x16 section, only where some light is). They spread exactly like vanilla's block light
 * (each step loses max(1, opacity) per channel), from light sources with a colour each: a torch's blue spreads 10
 * blocks where its red spreads 14, so its light is white-yellow close by and turns orange further away. A white
 * source has the same level in all three, which is vanilla's block light again.
 *
 * Chunks keep vanilla's smooth light: when a chunk is packed into a vertex buffer, each vertex's vanilla block
 * light is split into red, green and blue by the colour of the light around that corner, and the terrain
 * shader looks each channel up in vanilla's light map on its own. With only white light that is exactly
 * vanilla's picture. Needs vertex buffers (Performance > Vertex Buffers) and OpenGL 2.0.
 *
 * The levels are worked out on the main thread: when a chunk arrives (its own light sources, plus light already
 * next to it), when a block that glows or blocks light changes (everything within 15 blocks is worked out
 * again), and when the server resends a chunk with different blocks.
 */
final class McplusColorLight {
    private McplusColorLight() {}

    /** Light given off per block id: red | green << 4 | blue << 8 (0 = none). */
    private static final int[] EMIT = new int[4096];
    private static boolean tableBuilt;

    private static void colour(int id, float r, float g, float b) {
        int l = Block.lightValue[id];
        EMIT[id] = l <= 0 ? 0 : Math.round(l * r) | Math.round(l * g) << 4 | Math.round(l * b) << 8;
    }

    /** Like colour, with a level of our own above vanilla's (the light reaches further and is brighter). */
    private static void colour(int id, int level, float r, float g, float b) {
        EMIT[id] = Math.round(level * r) | Math.round(level * g) << 4 | Math.round(level * b) << 8;
    }

    /** A block's light colour (red | green << 4 | blue << 8), for dynamic lights from held/dropped blocks. */
    static int emitColour(int id) {
        buildTable();
        return EMIT[id];
    }

    private static void buildTable() {
        if (tableBuilt) {
            return;
        }
        tableBuilt = true;
        for (int id = 1; id < 4096; id++) {
            int l = Block.lightValue[id];
            EMIT[id] = l <= 0 ? 0 : l | l << 4 | l << 8; // white unless listed below
        }
        colour(Block.torchWood.blockID, 1.0F, 0.91F, 0.74F);
        colour(Block.fire.blockID, 1.0F, 0.75F, 0.45F);
        colour(Block.lavaMoving.blockID, 1.0F, 0.7F, 0.4F);
        colour(Block.lavaStill.blockID, 1.0F, 0.7F, 0.4F);
        colour(Block.furnaceBurning.blockID, 15, 1.0F, 0.86F, 0.68F); // over vanilla's 13: brighter
        colour(Block.glowStone.blockID, 1.0F, 0.92F, 0.7F);
        colour(Block.pumpkinLantern.blockID, 1.0F, 0.66F, 0.3F);
        colour(Block.redstoneLampActive.blockID, 1.0F, 0.88F, 0.62F);
        // redstone: a level or two over vanilla's and a paler red
        colour(Block.torchRedstoneActive.blockID, 9, 1.0F, 0.5F, 0.45F);
        colour(Block.oreRedstoneGlowing.blockID, 11, 1.0F, 0.54F, 0.49F);
        colour(Block.redstoneRepeaterActive.blockID, 11, 1.0F, 0.5F, 0.45F);
        colour(Block.redstoneComparatorActive.blockID, 11, 1.0F, 0.5F, 0.45F);
        colour(Block.portal.blockID, 15, 0.68F, 0.15F, 1.0F); // vanilla 11: stronger, deeper purple (blue alone looks dark)
        colour(Block.endPortal.blockID, 0.55F, 0.9F, 0.85F);
        colour(Block.beacon.blockID, 0.8F, 1.0F, 1.0F);
        colour(Block.enderChest.blockID, 0.55F, 0.9F, 0.85F);
        colour(Block.dragonEgg.blockID, 0.7F, 0.3F, 1.0F);
        colour(Block.brewingStand.blockID, 1.0F, 0.92F, 0.7F);
    }

    // ---- which mode chunks are packed and drawn in

    private static boolean gl20;
    private static boolean failed;
    private static volatile boolean pack;

    /** A new client world (main thread): checks what the card can do. */
    static void worldStarted() {
        gl20 = GLContext.getCapabilities().OpenGL20;
        buildTable();
        update();
    }

    /** Whether chunks are packed with coloured light; read on chunk builder threads. */
    static boolean packing() {
        return pack;
    }

    static boolean enabled() {
        return McplusOptions.colouredLight && gl20 && !failed && McplusChunkVbo.on();
    }

    /** Whether chunks are drawn through our terrain shader (coloured light and/or dynamic lights). */
    static boolean shader() {
        return gl20 && !failed && McplusChunkVbo.on() && (pack || McplusDynamicLight.on());
    }

    /** After the option or Vertex Buffers changed (main thread). */
    static void update() {
        boolean was = pack;
        pack = enabled();
        Minecraft mc = Minecraft.getMinecraft();
        if (pack && !was && mc.theWorld != null) {
            seedAll(mc.theWorld);
        } else if (!pack && was && mc.theWorld != null) {
            dropAll(mc.theWorld);
        }
    }

    // ---- light levels

    private static World world;
    private static Chunk lastChunk;
    private static int lastCx = Integer.MIN_VALUE, lastCz;
    private static int[] qx = new int[4096], qy = new int[4096], qz = new int[4096];
    private static int qn;
    private static int minX, minY, minZ, maxX, maxY, maxZ;
    static long nanos, seedNanos, refillNanos, changeNanos;
    static int seeds, refills, changeBoxes, recomputes;

    static void clear() {
        world = null;
        lastChunk = null;
        lastCx = Integer.MIN_VALUE;
    }

    private static Chunk chunk(int cx, int cz) {
        if (cx == lastCx && cz == lastCz) {
            return lastChunk;
        }
        Chunk c = world.getChunkFromChunkCoords(cx, cz);
        if (c == null || c instanceof EmptyChunk) {
            c = null;
        }
        lastCx = cx;
        lastCz = cz;
        lastChunk = c;
        return c;
    }

    private static int get(int x, int y, int z) {
        if (y < 0 || y > 255) {
            return 0;
        }
        Chunk c = chunk(x >> 4, z >> 4);
        if (c == null || c.mcplusRgb == null) {
            return 0;
        }
        short[] s = c.mcplusRgb[y >> 4];
        return s == null ? 0 : s[(y & 15) << 8 | (z & 15) << 4 | (x & 15)];
    }

    /** Sets a level (the chunk is loaded and y in range). */
    private static void set(Chunk c, int x, int y, int z, int v) {
        if (c.mcplusRgb == null) {
            if (v == 0) {
                return;
            }
            c.mcplusRgb = new short[16][];
        }
        short[] s = c.mcplusRgb[y >> 4];
        if (s == null) {
            if (v == 0) {
                return;
            }
            s = c.mcplusRgb[y >> 4] = new short[4096];
        }
        s[(y & 15) << 8 | (z & 15) << 4 | (x & 15)] = (short) v;
    }

    private static void push(int x, int y, int z) {
        if (qn == qx.length) {
            qx = java.util.Arrays.copyOf(qx, qn * 2);
            qy = java.util.Arrays.copyOf(qy, qn * 2);
            qz = java.util.Arrays.copyOf(qz, qn * 2);
        }
        qx[qn] = x;
        qy[qn] = y;
        qz[qn] = z;
        qn++;
    }

    private static void touched(int x, int y, int z) {
        if (x < minX) minX = x;
        if (y < minY) minY = y;
        if (z < minZ) minZ = z;
        if (x > maxX) maxX = x;
        if (y > maxY) maxY = y;
        if (z > maxZ) maxZ = z;
    }

    private static void startChanges(World w) {
        if (world != w) {
            clear();
            world = w;
        }
        lastCx = Integer.MIN_VALUE;
        qn = 0;
        minX = minY = minZ = Integer.MAX_VALUE;
        maxX = maxY = maxZ = Integer.MIN_VALUE;
    }

    /** Spreads the queued levels, then asks for the changed area to be rebuilt. */
    private static void finishChanges() {
        for (int i = 0; i < qn; i++) {
            int x = qx[i], y = qy[i], z = qz[i];
            int v = get(x, y, z);
            if ((v & 0xEEE) == 0) {
                continue; // every channel 1 or 0: nothing to pass on
            }
            spread(v, x - 1, y, z);
            spread(v, x + 1, y, z);
            spread(v, x, y - 1, z);
            spread(v, x, y + 1, z);
            spread(v, x, y, z - 1);
            spread(v, x, y, z + 1);
        }
        qn = 0;
        if (maxX >= minX) {
            world.markBlockRangeForRenderUpdate(minX - 1, minY - 1, minZ - 1, maxX + 1, maxY + 1, maxZ + 1);
        }
    }

    private static void spread(int v, int x, int y, int z) {
        if (y < 0 || y > 255) {
            return;
        }
        Chunk c = chunk(x >> 4, z >> 4);
        if (c == null) {
            return;
        }
        int op = Block.lightOpacity[c.getBlockID(x & 15, y, z & 15)];
        if (op < 1) {
            op = 1;
        }
        int r = (v & 15) - op, g = (v >> 4 & 15) - op, b = (v >> 8 & 15) - op;
        if (r <= 0 && g <= 0 && b <= 0) {
            return;
        }
        int cur = get(x, y, z);
        int nr = Math.max(cur & 15, r), ng = Math.max(cur >> 4 & 15, g), nb = Math.max(cur >> 8 & 15, b);
        int nv = nr | ng << 4 | nb << 8;
        if (nv != cur) {
            set(c, x, y, z, nv);
            touched(x, y, z);
            push(x, y, z);
        }
    }

    /** Puts a block's own light in and queues it to spread. */
    private static void emit(Chunk c, int x, int y, int z, int e) {
        int cur = get(x, y, z);
        int nv = Math.max(cur & 15, e & 15) | Math.max(cur >> 4 & 15, e >> 4 & 15) << 4 | Math.max(cur >> 8 & 15, e >> 8 & 15) << 8;
        if (nv != cur) {
            set(c, x, y, z, nv);
            touched(x, y, z);
        }
        push(x, y, z);
    }

    /** Queues every light source of a chunk inside the given y range (sections with no block light are skipped). */
    private static void seedSources(Chunk c, int x0, int y0, int z0, int x1, int y1, int z1) {
        ExtendedBlockStorage[] st = c.getBlockStorageArray();
        int bx = c.xPosition << 4, bz = c.zPosition << 4;
        for (int sy = Math.max(0, y0 >> 4); sy <= Math.min(15, y1 >> 4); sy++) {
            ExtendedBlockStorage s = st[sy];
            if (s == null || !anyLight(s)) {
                continue;
            }
            int ya = Math.max(y0, sy << 4), yb = Math.min(y1, (sy << 4) + 15);
            for (int y = ya; y <= yb; y++) {
                for (int z = Math.max(z0, bz); z <= Math.min(z1, bz + 15); z++) {
                    for (int x = Math.max(x0, bx); x <= Math.min(x1, bx + 15); x++) {
                        int e = EMIT[s.getExtBlockID(x & 15, y & 15, z & 15)];
                        if (e != 0) {
                            emit(c, x, y, z, e);
                        }
                    }
                }
            }
        }
    }

    private static boolean anyLight(ExtendedBlockStorage s) {
        NibbleArray n = s.getBlocklightArray();
        if (n == null) {
            return true;
        }
        byte[] d = n.data;
        for (int i = 0; i < d.length; i++) {
            if (d[i] != 0) {
                return true;
            }
        }
        return false;
    }

    /** A hash of each section's blocks. */
    private static int[] hash(Chunk c) {
        int[] h = new int[16];
        ExtendedBlockStorage[] st = c.getBlockStorageArray();
        for (int i = 0; i < 16; i++) {
            ExtendedBlockStorage s = st[i];
            if (s != null && !s.isEmpty()) {
                h[i] = java.util.Arrays.hashCode(s.getBlockLSBArray()) * 31 + (s.getBlockMSBArray() == null ? 0 : java.util.Arrays.hashCode(s.getBlockMSBArray().data)) + 1;
            }
        }
        return h;
    }

    /** Chunks that arrived and aren't worked out yet (at most 2 ms of them a frame: they come 60 a tick). */
    private static final java.util.LinkedHashSet<Chunk> arrived = new java.util.LinkedHashSet<Chunk>();
    private static World arrivedWorld;

    /** A chunk arrived from the server, new or resent (main thread). */
    static void chunkFilled(World w, Chunk c) {
        if (!pack || c == null) {
            return;
        }
        if (arrivedWorld != w) {
            arrived.clear();
            arrivedWorld = w;
        }
        arrived.add(c);
    }

    private static void runArrived(long deadline) {
        java.util.Iterator<Chunk> it = arrived.iterator();
        while (it.hasNext() && System.nanoTime() < deadline) {
            Chunk c = it.next();
            it.remove();
            if (arrivedWorld.getChunkFromChunkCoords(c.xPosition, c.zPosition) == c) {
                process(arrivedWorld, c);
            }
        }
    }

    private static void process(World w, Chunk c) {
        long t0 = System.nanoTime();
        int[] h = hash(c);
        // resent: which sections have other blocks now (light-only resends change none)
        int lo = 16, hi = -1;
        if (c.mcplusRgbSeeded) {
            for (int i = 0; i < 16; i++) {
                if (h[i] != c.mcplusRgbHash[i]) {
                    lo = Math.min(lo, i);
                    hi = i;
                }
            }
            if (hi < 0) {
                return;
            }
        }
        boolean refill = c.mcplusRgbSeeded;
        int y0 = Math.max(0, (lo << 4) - 15), y1 = Math.min(255, (hi << 4) + 30);
        if (refill) {
            // no coloured light around the changed sections: the new blocks can only add light, as in a new chunk
            startChanges(w);
            boolean dark = true;
            for (int dx = -1; dx <= 1 && dark; dx++) {
                for (int dz = -1; dz <= 1 && dark; dz++) {
                    Chunk n = chunk(c.xPosition + dx, c.zPosition + dz);
                    if (n != null && n.mcplusRgb != null) {
                        for (int sy = y0 >> 4; sy <= y1 >> 4 && dark; sy++) {
                            dark = n.mcplusRgb[sy] == null;
                        }
                    }
                }
            }
            refill = !dark;
        }
        c.mcplusRgbSeeded = true;
        c.mcplusRgbHash = h;
        int bx = c.xPosition << 4, bz = c.zPosition << 4;
        if (refill) {
            recompute(w, bx - 15, y0, bz - 15, bx + 30, y1, bz + 30);
            refills++;
            refillNanos += System.nanoTime() - t0;
        } else {
            startChanges(w);
            seedSources(c, bx, 0, bz, bx + 15, 255, bz + 15);
            // light already in the neighbours flows in
            inflowColumn(bx - 1, bz, bx - 1, bz + 15);
            inflowColumn(bx + 16, bz, bx + 16, bz + 15);
            inflowColumn(bx, bz - 1, bx + 15, bz - 1);
            inflowColumn(bx, bz + 16, bx + 15, bz + 16);
            finishChanges();
            seeds++;
            seedNanos += System.nanoTime() - t0;
        }
        nanos += System.nanoTime() - t0;
    }

    /** Queues the lit cells of a one-block-wide wall of columns. */
    private static void inflowColumn(int x0, int z0, int x1, int z1) {
        Chunk c = chunk(x0 >> 4, z0 >> 4);
        if (c == null || c.mcplusRgb == null) {
            return;
        }
        for (int sy = 0; sy < 16; sy++) {
            short[] s = c.mcplusRgb[sy];
            if (s == null) {
                continue;
            }
            for (int y = sy << 4; y < (sy << 4) + 16; y++) {
                for (int z = z0; z <= z1; z++) {
                    for (int x = x0; x <= x1; x++) {
                        if (s[(y & 15) << 8 | (z & 15) << 4 | (x & 15)] != 0) {
                            push(x, y, z);
                        }
                    }
                }
            }
        }
    }

    /** A block changed on the client (main thread); only called when its glow or opacity changed. */
    static void blockChanged(World w, int x, int y, int z) {
        if (!pack || y < 0 || y > 255) {
            return;
        }
        startChanges(w);
        Chunk c = chunk(x >> 4, z >> 4);
        if (c == null) {
            return;
        }
        // no light here, none next to it and the new block gives none: nothing can change
        if (EMIT[c.getBlockID(x & 15, y, z & 15)] == 0 && get(x, y, z) == 0 && get(x - 1, y, z) == 0 && get(x + 1, y, z) == 0
            && get(x, y - 1, z) == 0 && get(x, y + 1, z) == 0 && get(x, y, z - 1) == 0 && get(x, y, z + 1) == 0) {
            return;
        }
        if (pendingWorld != w) {
            pendingN = 0;
            pendingWorld = w;
        }
        if (pendingN == pending.length) {
            pending = java.util.Arrays.copyOf(pending, pendingN * 2);
        }
        pending[pendingN++] = new int[] {x, y, z};
    }

    private static int[][] pending = new int[64][];
    private static int pendingN;
    private static World pendingWorld;
    /** Most blocks worked out again in one go when nearby changes are merged (a 60x60x60 box). */
    private static final long MERGE_CELLS = 216000L;

    /**
     * Once a frame (main thread): works out the light around the block changes since the last frame. A change can
     * only alter light within 15 blocks of it; changes close together share one box, so building or an explosion
     * is worked out once instead of once per block.
     */
    static void runPending() {
        if (!arrived.isEmpty()) {
            if (!pack || arrivedWorld != Minecraft.getMinecraft().theWorld) {
                arrived.clear();
            } else {
                runArrived(System.nanoTime() + 2000000L);
            }
        }
        if (pendingN == 0) {
            return;
        }
        if (!pack || pendingWorld == null || pendingWorld != Minecraft.getMinecraft().theWorld) {
            pendingN = 0;
            return;
        }
        long t0 = System.nanoTime();
        boolean[] done = new boolean[pendingN];
        for (int i = 0; i < pendingN; i++) {
            if (done[i]) {
                continue;
            }
            int[] p = pending[i];
            int x0 = p[0] - 15, y0 = p[1] - 15, z0 = p[2] - 15, x1 = p[0] + 15, y1 = p[1] + 15, z1 = p[2] + 15;
            for (int j = i + 1; j < pendingN; j++) {
                if (done[j]) {
                    continue;
                }
                int[] q = pending[j];
                int a0 = Math.min(x0, q[0] - 15), b0 = Math.min(y0, q[1] - 15), c0 = Math.min(z0, q[2] - 15);
                int a1 = Math.max(x1, q[0] + 15), b1 = Math.max(y1, q[1] + 15), c1 = Math.max(z1, q[2] + 15);
                if ((long) (a1 - a0 + 1) * (b1 - b0 + 1) * (c1 - c0 + 1) <= MERGE_CELLS) {
                    x0 = a0; y0 = b0; z0 = c0; x1 = a1; y1 = b1; z1 = c1;
                    done[j] = true;
                }
            }
            recompute(pendingWorld, x0, Math.max(0, y0), z0, x1, Math.min(255, y1), z1);
            changeBoxes++;
        }
        changeNanos += System.nanoTime() - t0;
        pendingN = 0;
        java.util.Arrays.fill(pending, null);
        nanos += System.nanoTime() - t0;
    }

    /**
     * Works out a box again: clears it, puts back its light sources and lets the light around the box flow back
     * in. Light from outside can't depend on what is inside: the box reaches 15 past whatever changed.
     */
    private static void recompute(World w, int x0, int y0, int z0, int x1, int y1, int z1) {
        startChanges(w);
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) {
            for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) {
                Chunk c = chunk(cx, cz);
                if (c == null) {
                    continue;
                }
                if (c.mcplusRgb != null) {
                    for (int sy = y0 >> 4; sy <= y1 >> 4; sy++) {
                        short[] s = c.mcplusRgb[sy];
                        if (s == null) {
                            continue;
                        }
                        for (int y = Math.max(y0, sy << 4); y <= Math.min(y1, (sy << 4) + 15); y++) {
                            for (int z = Math.max(z0, cz << 4); z <= Math.min(z1, (cz << 4) + 15); z++) {
                                for (int x = Math.max(x0, cx << 4); x <= Math.min(x1, (cx << 4) + 15); x++) {
                                    int i = (y & 15) << 8 | (z & 15) << 4 | (x & 15);
                                    if (s[i] != 0) {
                                        s[i] = 0;
                                        touched(x, y, z);
                                    }
                                }
                            }
                        }
                    }
                }
                seedSources(c, x0, y0, z0, x1, y1, z1);
            }
        }
        // the shell just outside the box
        for (int y = y0; y <= y1; y++) {
            for (int z = z0; z <= z1; z++) {
                inflowCell(x0 - 1, y, z);
                inflowCell(x1 + 1, y, z);
            }
            for (int x = x0; x <= x1; x++) {
                inflowCell(x, y, z0 - 1);
                inflowCell(x, y, z1 + 1);
            }
        }
        for (int z = z0; z <= z1; z++) {
            for (int x = x0; x <= x1; x++) {
                inflowCell(x, y0 - 1, z);
                inflowCell(x, y1 + 1, z);
            }
        }
        finishChanges();
        recomputes++;
    }

    private static void inflowCell(int x, int y, int z) {
        if (get(x, y, z) != 0) {
            push(x, y, z);
        }
    }

    private static void seedAll(World w) {
        if (!(w.getChunkProvider() instanceof ChunkProviderClient)) {
            return;
        }
        for (Object o : ((ChunkProviderClient) w.getChunkProvider()).mcplusLoaded()) {
            process(w, (Chunk) o);
        }
    }

    private static void dropAll(World w) {
        if (!(w.getChunkProvider() instanceof ChunkProviderClient)) {
            return;
        }
        for (Object o : ((ChunkProviderClient) w.getChunkProvider()).mcplusLoaded()) {
            Chunk c = (Chunk) o;
            c.mcplusRgb = null;
            c.mcplusRgbSeeded = false;
        }
        arrived.clear();
    }

    // ---- packing (chunk builder threads)

    /** Self-test: a block's levels (red | green << 4 | blue << 8). */
    static int levelAt(World w, int x, int y, int z) {
        if (world != w) {
            clear();
            world = w;
        }
        lastCx = Integer.MIN_VALUE;
        return get(x, y, z);
    }

    private static int vanillaAt(ChunkCache cache, int x, int y, int z) {
        if (y < 0 || y > 255) {
            return 0;
        }
        Chunk c = cache.mcplusChunkAt(x >> 4, z >> 4);
        return c == null ? 0 : c.getSavedLightValue(EnumSkyBlock.Block, x & 15, y, z & 15);
    }

    private static int at(ChunkCache cache, int x, int y, int z) {
        if (y < 0 || y > 255) {
            return 0;
        }
        Chunk c = cache.mcplusChunkAt(x >> 4, z >> 4);
        short[][] a = c == null ? null : c.mcplusRgb;
        short[] s = a == null ? null : a[y >> 4];
        return s == null ? 0 : s[(y & 15) << 8 | (z & 15) << 4 | (x & 15)];
    }

    /**
     * A vertex's light word for the terrain shader: block | sky << 8 (vanilla's levels, 0-240) | the light's colour
     * << 16 (red 5, green 6, blue 5 bits), from vanilla's packed light (block in the low half, sky in the high half)
     * and the colour of the light at the vertex (the most of each channel in the 8 blocks around that corner). The
     * shader looks vanilla's brightness up once and multiplies its block-light part by the colour: giving each
     * channel its own lower level instead exaggerated every colour, as vanilla's light map darkens fast.
     */
    /**
     * Glowing blocks lit like the stone around them: smooth lighting and coloured light on their faces instead of the
     * flat untinted full light other glowing blocks keep. Lit redstone ore glows only a little and is mostly stone, so
     * it showed as a flat white-lit square inside its own red light. A lit furnace is stone too: only its flames glow,
     * and it stood out cold grey among warm lit blocks.
     */
    static boolean litLikeStone(int id) {
        return id == Block.oreRedstoneGlowing.blockID || id == Block.furnaceBurning.blockID;
    }

    /** Marks a glowing block's own faces in the light word (Tessellator.mcplusGlow); taken out before use. */
    static final int GLOW = 0x8000;
    /** White in the light word's colour half (5-6-5 bits). */
    private static final int WHITE = 0xFFFF;

    static int vertexLight(ChunkCache cache, float x, float y, float z, int vanilla) {
        boolean glow = (vanilla & GLOW) != 0;
        vanilla &= ~GLOW;
        int bl = vanilla & 0xFFFF;
        int sky = vanilla >>> 16 & 0xFF;
        if (bl > 240) {
            bl = 240;
        }
        if (bl == 0 || cache == null || glow) {
            // glow: a glowing block's own faces stay as vanilla (vanilla's light map darkens fast below full
            // light, so even a slight tint made lava look dull)
            return bl | sky << 8 | WHITE << 16;
        }
        int x0 = MathHelper.floor_float(x - 0.5F), y0 = MathHelper.floor_float(y - 0.5F), z0 = MathHelper.floor_float(z - 0.5F);
        int r = 0, g = 0, b = 0;
        for (int i = 0; i < 8; i++) {
            int v = at(cache, x0 + (i & 1), y0 + (i >> 1 & 1), z0 + (i >> 2));
            r = Math.max(r, v & 15);
            g = Math.max(g, v >> 4 & 15);
            b = Math.max(b, v >> 8 & 15);
        }
        int m = Math.max(r, Math.max(g, b));
        if (m == 0) {
            return bl | sky << 8 | WHITE << 16; // not worked out (yet): white, as vanilla
        }
        float hr = hue(r, m), hg = hue(g, m), hb = hue(b, m);
        // lights stronger than vanilla's (portals): brighter by as much as our level is above vanilla's
        int v = 0;
        for (int i = 0; i < 8; i++) {
            v = Math.max(v, vanillaAt(cache, x0 + (i & 1), y0 + (i >> 1 & 1), z0 + (i >> 2)));
        }
        if (m > v) {
            bl = v == 0 ? m * 12 : Math.min(240, bl * m / v);
        }
        int hue = Math.round(hr * 31.0F) << 11 | Math.round(hg * 63.0F) << 5 | Math.round(hb * 31.0F);
        return bl | sky << 8 | hue << 16;
    }

    /**
     * How much of a channel there is (0-1) where the brightest has level m. Every channel loses one level per
     * block, so the gap between them stays what it was at the light (nearly always level 14-15): reading the gap
     * against 15 keeps the light's own colour at every distance (reading c / m made it ever more coloured further
     * out).
     */
    private static float hue(int c, int m) {
        // dim lights (redstone torch 7, ore 9) measured against their own level near them, else they barely tint
        float h = 1.0F - (m - c) / (float) Math.max(m, 10);
        return h < 0.0F ? 0.0F : h;
    }

    // ---- coloured light on mobs, players, block entities, the hand and particles (main thread)

    private static int whiteTex;
    private static boolean tinting;
    private static final FloatBuffer TINT = org.lwjgl.BufferUtils.createFloatBuffer(4);
    private static final float[] tmp = new float[3], tmpDyn = new float[3];

    /**
     * The colour (each 0-1) coloured light gives something at x, y, z with vanilla light `packed` (block | sky << 16):
     * the block light's hue, weighed by how much of its brightness comes from block light rather than the sky.
     * False when white.
     */
    private static boolean tintFor(World w, double x, double y, double z, int packed, float[] out) {
        if (w == null || !(pack || McplusDynamicLight.count > 0)) {
            return false;
        }
        int m = 0;
        float cr = 0.0F, cg = 0.0F, cb = 0.0F;
        if (pack) {
            if (world != w) {
                clear();
                world = w;
            }
            // the most of each channel in the 8 blocks around the point, as chunk corners do
            int bx = MathHelper.floor_double(x - 0.5), by = MathHelper.floor_double(y - 0.5), bz = MathHelper.floor_double(z - 0.5);
            int r = 0, g = 0, b = 0;
            for (int i = 0; i < 8; i++) {
                int v = get(bx + (i & 1), by + (i >> 1 & 1), bz + (i >> 2));
                r = Math.max(r, v & 15);
                g = Math.max(g, v >> 4 & 15);
                b = Math.max(b, v >> 8 & 15);
            }
            m = Math.max(r, Math.max(g, b));
            if (m > 0) {
                cr = hue(r, m) * m;
                cg = hue(g, m) * m;
                cb = hue(b, m) * m;
            }
        }
        // dynamic lights' colours, weighed by their level here, as the terrain shader does
        float ws = m + McplusDynamicLight.sample(x, y, z, tmpDyn);
        if (ws <= 0.0F) {
            return false;
        }
        cr = (cr + tmpDyn[0]) / ws;
        cg = (cg + tmpDyn[1]) / ws;
        cb = (cb + tmpDyn[2]) / ws;
        int block = (packed & 0xFFFF) >> 4, sky = packed >>> 20;
        float[] t = w.provider.lightBrightnessTable;
        float bb = t[Math.min(15, block)] * 1.5F;
        float sb = t[Math.min(15, sky)] * (w.getSunBrightness(1.0F) * 0.95F + 0.05F);
        if (bb <= 0.0F) {
            return false;
        }
        // as on terrain: only what block light adds over the sky's light takes the colour (none in daylight)
        float lit = Math.min(1.0F, bb + sb);
        float wt = Math.max(0.0F, lit - Math.min(1.0F, sb)) / lit;
        float pw = 2.0F * McplusOptions.colourIntensity;
        out[0] = 1.0F - wt * (1.0F - (float) Math.pow(Math.max(cr, 0.001F), pw));
        out[1] = 1.0F - wt * (1.0F - (float) Math.pow(Math.max(cg, 0.001F), pw));
        out[2] = 1.0F - wt * (1.0F - (float) Math.pow(Math.max(cb, 0.001F), pw));
        return out[0] < 0.995F || out[1] < 0.995F || out[2] < 0.995F;
    }

    /**
     * The light an entity's tint is weighed by: what it is drawn with, except for paintings and item frames, whose
     * light vanilla reads from just above their top edge (often the ceiling, which is dark, so they took no colour);
     * for those the block at their middle.
     */
    static int tintLight(Entity e, int drawn, double x, double y, double z) {
        if (!(e instanceof EntityHanging)) {
            return drawn;
        }
        int v = e.worldObj.getLightBrightnessForSkyBlocks(MathHelper.floor_double(x), MathHelper.floor_double(y), MathHelper.floor_double(z), 0);
        return McplusDynamicLight.brighten(v, x, y, z);
    }

    /** The colour coloured light gives a point with light `packed`, into out; false when white. */
    static boolean tintColour(World w, double x, double y, double z, int packed, float[] out) {
        return tintFor(w, x, y, z, packed, out);
    }

    /** Self-test: the tint a hanging entity gets ("white" or r/g/b), with its light read our way or vanilla's. */
    static String tintDebug(Entity e, boolean ours) {
        double y = e.posY + e.height * 0.5;
        int drawn = McplusDynamicLight.brighten(e.getBrightnessForRender(1.0F), e.posX, y, e.posZ);
        float[] o = new float[3];
        if (!tintFor(e.worldObj, e.posX, y, e.posZ, ours ? tintLight(e, drawn, e.posX, e.posY, e.posZ) : drawn, o)) {
            return "white (block light " + ((ours ? tintLight(e, drawn, e.posX, e.posY, e.posZ) : drawn) >> 4 & 15) + ")";
        }
        return String.format("%.2f/%.2f/%.2f", o[0], o[1], o[2]);
    }

    /**
     * Before a mob, player, block entity or the hand is drawn: texture unit 2 multiplies everything drawn after
     * the light map by the light's colour (a 1x1 white texture combined with a constant colour), so it works for
     * every renderer whatever colours it sets itself. tintOff afterwards.
     */
    static void tintAt(World w, double x, double y, double z, int packed) {
        if (!tintFor(w, x, y, z, packed, tmp)) {
            tintOff();
            return;
        }
        OpenGlHelper.setActiveTexture(GL13.GL_TEXTURE2);
        if (whiteTex == 0) {
            whiteTex = GL11.glGenTextures();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, whiteTex);
            java.nio.ByteBuffer px = org.lwjgl.BufferUtils.createByteBuffer(4);
            px.put((byte) -1).put((byte) -1).put((byte) -1).put((byte) -1).flip();
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, 1, 1, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, px);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        }
        if (!tinting) {
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, whiteTex);
            GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL11.GL_TEXTURE_ENV_MODE, GL13.GL_COMBINE);
            GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL13.GL_COMBINE_RGB, GL11.GL_MODULATE);
            GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL13.GL_SOURCE0_RGB, GL13.GL_PREVIOUS);
            GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL13.GL_OPERAND0_RGB, GL11.GL_SRC_COLOR);
            GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL13.GL_SOURCE1_RGB, GL13.GL_CONSTANT);
            GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL13.GL_OPERAND1_RGB, GL11.GL_SRC_COLOR);
            GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL13.GL_COMBINE_ALPHA, GL11.GL_REPLACE);
            GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL13.GL_SOURCE0_ALPHA, GL13.GL_PREVIOUS);
            GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL13.GL_OPERAND0_ALPHA, GL11.GL_SRC_ALPHA);
            tinting = true;
        }
        TINT.clear();
        TINT.put(tmp[0]).put(tmp[1]).put(tmp[2]).put(1.0F).flip();
        GL11.glTexEnv(GL11.GL_TEXTURE_ENV, GL11.GL_TEXTURE_ENV_COLOR, TINT);
        OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
    }

    static void tintOff() {
        if (!tinting) {
            return;
        }
        tinting = false;
        OpenGlHelper.setActiveTexture(GL13.GL_TEXTURE2);
        GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL11.GL_TEXTURE_ENV_MODE, GL11.GL_MODULATE);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
    }

    /** Before a particle is drawn: its vertex colours are multiplied by the light's colour. */
    static void tintParticle(Tessellator t, Entity p, int packed) {
        if (tintFor(p.worldObj, p.posX, p.posY, p.posZ, packed, tmp)) {
            t.mcplusTint = true;
            t.mcplusTintR = tmp[0];
            t.mcplusTintG = tmp[1];
            t.mcplusTintB = tmp[2];
        }
    }

    // ---- drawing (main thread)

    private static final String VS = "#version 120\n"
        + "uniform int rgb; uniform float intensity; uniform int dn; uniform vec4 dl[16]; uniform vec3 dc[16];\n"
        + "varying vec2 uv; varying vec4 col; varying vec2 lit; varying vec3 hue; varying float fogc;\n"
        + "void main() {\n"
        + "  vec4 eye = gl_ModelViewMatrix * gl_Vertex;\n"
        + "  gl_Position = gl_ProjectionMatrix * eye;\n"
        + "  uv = (gl_TextureMatrix[0] * gl_MultiTexCoord0).xy;\n"
        + "  col = gl_Color;\n"
        + "  vec2 l = mod(gl_MultiTexCoord1.xy + 65536.0, 65536.0);\n" // two signed shorts back to unsigned
        + "  if (rgb != 0) {\n" // block | sky << 8, colour 5-6-5
        + "    lit = vec2(mod(l.x, 256.0), floor(l.x / 256.0));\n"
        + "    hue = vec3(floor(l.y / 2048.0) / 31.0, mod(floor(l.y / 32.0), 64.0) / 63.0, mod(l.y, 32.0) / 31.0);\n"

        + "  } else {\n"
        + "    lit = l;\n" // vanilla's light: block, sky
        + "    hue = vec3(1.0);\n"
        + "  }\n"
        // colour strength: the colour raised to 2 x Colour Intensity (0 white, 100% squared, 150% cubed...)
        + "  float pw = 2.0 * intensity;\n"
        + "  hue = pow(max(hue, vec3(0.001)), vec3(pw));\n"
        // dynamic lights: level minus distance; the colour is every light's colour weighed by its level here
        // (switching to the brightest one's made blotches where they meet)
        + "  vec3 acc = hue * lit.x; float ws = lit.x;\n"
        + "  for (int i = 0; i < 16; i++) {\n"
        + "    if (i >= dn) break;\n"
        + "    float d = min(dl[i].w - distance(eye.xyz, dl[i].xyz), 15.0) * 16.0;\n"
        + "    if (d > 0.0) { acc += pow(max(dc[i], vec3(0.001)), vec3(pw)) * d; ws += d; lit.x = max(lit.x, d); }\n"
        + "  }\n"
        + "  hue = ws > 0.0 ? acc / ws : vec3(1.0);\n"
        + "  lit.x = min(lit.x, 240.0);\n"
        + "  fogc = abs(eye.z);\n"
        + "}\n";

    private static final String FS = "#version 120\n"
        + "uniform sampler2D tex; uniform sampler2D lightmap; uniform int fogMode; uniform float fade;\n"
        + "varying vec2 uv; varying vec4 col; varying vec2 lit; varying vec3 hue; varying float fogc;\n"
        + "void main() {\n"
        // vanilla's light map (across by block light, down by sky light); what block light adds over the sky's
        // light alone takes the light's colour
        + "  float s = (lit.y + 8.0) / 256.0;\n"
        + "  vec3 l = texture2D(lightmap, vec2((lit.x + 8.0) / 256.0, s)).rgb;\n"
        + "  vec3 sky = texture2D(lightmap, vec2(8.0 / 256.0, s)).rgb;\n"
        + "  l -= max(vec3(0.0), l - sky) * (1.0 - hue);\n"
        + "  vec4 c = texture2D(tex, uv) * col * vec4(l, 1.0);\n"
        + "  c.a *= fade;\n"
        + "  if (fogMode != 0) {\n"
        + "    float f = fogMode == 1 ? (gl_Fog.end - fogc) * gl_Fog.scale\n"
        + "      : fogMode == 2 ? exp(-gl_Fog.density * fogc) : exp(-gl_Fog.density * gl_Fog.density * fogc * fogc);\n"
        + "    c.rgb = mix(gl_Fog.color.rgb, c.rgb, clamp(f, 0.0, 1.0));\n"
        + "  }\n"
        + "  gl_FragColor = c;\n"
        + "}\n";

    private static int program;
    private static int uFog, uFade, uRgb, uIntensity, uDn, uDl, uDc;
    private static final FloatBuffer DL = org.lwjgl.BufferUtils.createFloatBuffer(16 * 4), DC = org.lwjgl.BufferUtils.createFloatBuffer(16 * 3);
    private static boolean bound;

    /** Before chunks are drawn from vertex buffers. */
    static void beginDraw() {
        if (!shader()) {
            return;
        }
        if (program == 0) {
            program = McplusShaders.program(VS, FS, "coloured light");
            if (program == 0) {
                failed = true;
                pack = false;
                Minecraft.getMinecraft().renderGlobal.mcplusReloadLater();
                return;
            }
            GL20.glUseProgram(program);
            GL20.glUniform1i(GL20.glGetUniformLocation(program, "tex"), 0);
            GL20.glUniform1i(GL20.glGetUniformLocation(program, "lightmap"), 1);
            uFog = GL20.glGetUniformLocation(program, "fogMode");
            uFade = GL20.glGetUniformLocation(program, "fade");
            uRgb = GL20.glGetUniformLocation(program, "rgb");
            uIntensity = GL20.glGetUniformLocation(program, "intensity");
            uDn = GL20.glGetUniformLocation(program, "dn");
            uDl = GL20.glGetUniformLocation(program, "dl");
            uDc = GL20.glGetUniformLocation(program, "dc");
        }
        GL20.glUseProgram(program);
        dynSet = -1;
        GL20.glUniform1i(uRgb, pack ? 1 : 0);
        GL20.glUniform1f(uIntensity, McplusOptions.colourIntensity);
        // dynamic lights into eye space: the modelview here is the camera's (render lists add their own offset)
        int n = McplusDynamicLight.count;
        if (n > 0) {
            // the camera matrix read once a frame by ActiveRenderInfo (another glGet here made the driver wait)
            FloatBuffer MV = ActiveRenderInfo.modelview;
            DL.clear();
            DC.clear();
            float[] L = McplusDynamicLight.lights;
            for (int i = 0; i < n; i++) {
                float x = (float) (L[i * 7] - RenderManager.renderPosX), y = (float) (L[i * 7 + 1] - RenderManager.renderPosY),
                    z = (float) (L[i * 7 + 2] - RenderManager.renderPosZ);
                for (int r = 0; r < 3; r++) {
                    DL.put(MV.get(r) * x + MV.get(4 + r) * y + MV.get(8 + r) * z + MV.get(12 + r));
                }
                DL.put(L[i * 7 + 3]);
                DC.put(L[i * 7 + 4]).put(L[i * 7 + 5]).put(L[i * 7 + 6]);
            }
            DL.flip();
            DC.flip();
            GL20.glUniform4(uDl, DL);
            GL20.glUniform3(uDc, DC);
        }
        dynN = n;
        dynOn = n > 0; // per chunk from here on: see dynamicLights
        GL20.glUniform1i(uDn, 0);
        dynSet = 0;
        if (n > 0) {
            // chunks (16 cubed, centre to corner under 14) a light can reach: within level + 14 of its centre
            float[] L = McplusDynamicLight.lights;
            for (int i = 0; i < n; i++) {
                float r = L[i * 7 + 3] + 14.0F;
                reach[i * 4] = L[i * 7];
                reach[i * 4 + 1] = L[i * 7 + 1];
                reach[i * 4 + 2] = L[i * 7 + 2];
                reach[i * 4 + 3] = r * r;
            }
        }
        int mode = 0;
        if (GL11.glIsEnabled(GL11.GL_FOG)) {
            int m = GL11.glGetInteger(GL11.GL_FOG_MODE);
            mode = m == GL11.GL_LINEAR ? 1 : m == GL11.GL_EXP ? 2 : 3;
        }
        GL20.glUniform1i(uFog, mode);
        GL20.glUniform1f(uFade, 1.0F);
        bound = true;
    }

    private static int dynN;
    private static boolean dynOn;
    private static int dynSet = -1;
    private static final float[] reach = new float[16 * 4];

    /**
     * Turns the shader's dynamic lights on (for chunks within their reach) or off. Returns whether there are any
     * this frame (main thread).
     */
    static boolean dynamicLights(boolean on) {
        if (!bound || !dynOn) {
            return false;
        }
        int v = on ? dynN : 0;
        if (v != dynSet) {
            GL20.glUniform1i(uDn, v);
            dynSet = v;
        }
        return true;
    }

    /** Whether a chunk with this world corner is within some dynamic light's reach. */
    static boolean inDynamicReach(int wx, int wy, int wz) {
        float cx = wx + 8.0F, cy = wy + 8.0F, cz = wz + 8.0F;
        for (int i = 0; i < dynN; i++) {
            float dx = cx - reach[i * 4], dy = cy - reach[i * 4 + 1], dz = cz - reach[i * 4 + 2];
            if (dx * dx + dy * dy + dz * dz < reach[i * 4 + 3]) {
                return true;
            }
        }
        return false;
    }

    static void endDraw() {
        if (bound) {
            GL20.glUseProgram(0);
            bound = false;
        }
    }

    /** Chunk fade-in: the alpha of the chunk about to be drawn. */
    static void fade(float a) {
        if (bound) {
            GL20.glUniform1f(uFade, a);
        }
    }
}
