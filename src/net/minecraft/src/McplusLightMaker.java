package net.minecraft.src;

import java.util.Arrays;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * mcplus: the light of new land, worked out once and whole on other threads. Vanilla lights blocks one at a time while
 * land is decorated, skips what lies beside chunks that don't exist yet (black patches), and never works out the
 * lava the generator puts in caves; mending that afterwards on the server thread cost a lot, and sent every chunk up to
 * nine times. Now decoration changes no light at all. Once nothing can be put in a chunk any more (the four chunks whose
 * decoration reaches into it and into its neighbours are done), its sky and block light are flooded from scratch over
 * the 3 x 3 chunks round it, which is as far as light can come from, and put in on the server thread. Blocks that changed
 * meanwhile (water running, sand falling; Chunk.mcplusLightEdited) are then updated one by one as usual; if there were very
 * many it is worked out again. Players get the chunk after that (EntityPlayerMP).
 * One of these per dimension; used by the server thread.
 */
final class McplusLightMaker {
    /** Self-test. */
    static final AtomicInteger made = new AtomicInteger(), again = new AtomicInteger(), sentAgain = new AtomicInteger();
    static final java.util.concurrent.atomic.AtomicLong nanos = new java.util.concurrent.atomic.AtomicLong();

    private static final int W = 48;
    private static final byte[] OPACITY = new byte[4096];
    private static final byte[] GLOW = new byte[4096];

    static {
        for (int id = 0; id < 4096; id++) {
            int glow = Block.lightValue[id], op = Block.lightOpacity[id];
            if (op >= 15 && glow > 0 || op < 1) {
                op = 1;
            }
            OPACITY[id] = (byte)Math.min(op, 15);
            GLOW[id] = (byte)glow;
        }
    }

    /** A thread's working space: columns of 256, x * 48 + z. */
    private static final class Space {
        final byte[] opacity = new byte[W * W << 8];
        final byte[] light = new byte[W * W << 8];
        final int[] height = new int[W * W];
        int[] queue = new int[1 << 16];
        int end;

        void raise(int i, int v) {
            if (v > this.light[i]) {
                this.light[i] = (byte)v;
                if (v > 1) {
                    if (this.end == this.queue.length) {
                        this.queue = Arrays.copyOf(this.queue, this.end * 2);
                    }
                    this.queue[this.end++] = i;
                }
            }
        }

        void flood() {
            for (int n = 0; n < this.end; n++) {
                int i = this.queue[n], v = this.light[i];
                int y = i & 255, z = (i >> 8) % W, x = (i >> 8) / W;
                if (y > 0) {
                    this.raise(i - 1, v - this.opacity[i - 1]);
                }
                if (y < 255) {
                    this.raise(i + 1, v - this.opacity[i + 1]);
                }
                if (z > 0) {
                    this.raise(i - 256, v - this.opacity[i - 256]);
                }
                if (z < W - 1) {
                    this.raise(i + 256, v - this.opacity[i + 256]);
                }
                if (x > 0) {
                    this.raise(i - (W << 8), v - this.opacity[i - (W << 8)]);
                }
                if (x < W - 1) {
                    this.raise(i + (W << 8), v - this.opacity[i + (W << 8)]);
                }
            }
            this.end = 0;
        }
    }

    private static final ThreadLocal<Space> SPACE = ThreadLocal.withInitial(Space::new);

    private final class Job implements Runnable {
        final Chunk chunk;
        final Chunk[] around;
        final int[] edits = new int[9];
        final int tries;
        final boolean sky;
        byte[][] blockLight, skyLight;

        Job(Chunk chunk, Chunk[] around, int tries) {
            this.chunk = chunk;
            this.around = around;
            this.tries = tries;
            for (int n = 0; n < 9; n++) {
                this.edits[n] = around[n].mcplusLightEdits;
                around[n].mcplusLightJobs++;
            }
            this.sky = !McplusLightMaker.this.world.provider.hasNoSky;
        }

        @Override
        public void run() {
            long t0 = System.nanoTime();
            try {
                this.work(SPACE.get());
            } catch (Throwable t) { // blocks changed under it in an unlucky moment: once more
                this.blockLight = null;
                SPACE.get().end = 0;
            }
            nanos.addAndGet(System.nanoTime() - t0);
            made.incrementAndGet();
            McplusLightMaker.this.done.add(this);
        }

        private void work(Space s) {
            Arrays.fill(s.opacity, (byte)1);
            Arrays.fill(s.light, (byte)0);
            s.end = 0;
            for (int n = 0; n < 9; n++) {
                Chunk c = this.around[n];
                int x0 = n / 3 * 16, z0 = n % 3 * 16;
                ExtendedBlockStorage[] st = c.getBlockStorageArray();
                for (int sy = 0; sy < 16; sy++) {
                    ExtendedBlockStorage e = st[sy];
                    if (e == null) {
                        continue;
                    }
                    byte[] lsb = e.getBlockLSBArray();
                    NibbleArray msb = e.getBlockMSBArray();
                    for (int i = 0; i < 4096; i++) {
                        int id = lsb[i] & 255;
                        if (msb != null) {
                            id |= msb.get(i & 15, i >> 8, i >> 4 & 15) << 8;
                        }
                        if (id != 0) {
                            int at = ((x0 + (i & 15)) * W + z0 + (i >> 4 & 15)) << 8 | sy << 4 | i >> 8;
                            s.opacity[at] = OPACITY[id];
                            if (GLOW[id] > 0) {
                                s.raise(at, GLOW[id]);
                            }
                        }
                    }
                }
                for (int i = 0; i < 256; i++) {
                    s.height[(x0 + (i & 15)) * W + z0 + (i >> 4)] = c.heightMap[i];
                }
            }
            s.flood();
            this.blockLight = this.take(s);
            if (!this.sky) {
                return;
            }
            for (int i = 0; i < W * W; i++) {
                int h = Math.min(256, Math.max(0, s.height[i]));
                Arrays.fill(s.light, i << 8, (i << 8) + h, (byte)0);
                Arrays.fill(s.light, (i << 8) + h, i + 1 << 8, (byte)15);
            }
            for (int x = 0; x < W; x++) {
                for (int z = 0; z < W; z++) {
                    int i = x * W + z, h = s.height[i];
                    if (h > 0 && h <= 256) {
                        s.raise((i << 8) + h - 1, 15 - s.opacity[(i << 8) + h - 1]);
                    }
                    // out of this column's open sky into the covered parts beside it
                    if (x > 0) {
                        this.into(s, h, i - W);
                    }
                    if (x < W - 1) {
                        this.into(s, h, i + W);
                    }
                    if (z > 0) {
                        this.into(s, h, i - 1);
                    }
                    if (z < W - 1) {
                        this.into(s, h, i + 1);
                    }
                }
            }
            s.flood();
            this.skyLight = this.take(s);
        }

        private void into(Space s, int open, int col) {
            int top = Math.min(256, s.height[col]);
            for (int y = Math.max(0, open); y < top; y++) {
                s.raise((col << 8) + y, 15 - s.opacity[(col << 8) + y]);
            }
        }

        /** The middle chunk's part, in the form chunks keep it. */
        private byte[][] take(Space s) {
            byte[][] out = new byte[16][];
            ExtendedBlockStorage[] st = this.chunk.getBlockStorageArray();
            for (int sy = 0; sy < 16; sy++) {
                if (st[sy] == null) {
                    continue;
                }
                byte[] d = out[sy] = new byte[2048];
                for (int i = 0; i < 4096; i++) {
                    int v = s.light[((16 + (i & 15)) * W + 16 + (i >> 4 & 15)) << 8 | sy << 4 | i >> 8];
                    d[i >> 1] |= (i & 1) == 0 ? v : v << 4;
                }
            }
            return out;
        }
    }

    /** The blocks that changed since a job began: where, and whose chunk. */
    private static int[][] changed(Job j) {
        int[][] out = new int[9][];
        for (int n = 0; n < 9; n++) {
            Chunk c = j.around[n];
            if (c.mcplusLightEdits > j.edits[n]) {
                out[n] = Arrays.copyOfRange(c.mcplusLightEdited, j.edits[n], c.mcplusLightEdits);
            }
            if (--c.mcplusLightJobs == 0) {
                c.mcplusLightEdits = 0;
                c.mcplusLightEdited = null;
            }
        }
        return out;
    }

    private final WorldServer world;
    private final ChunkProviderServer chunks;
    private final ConcurrentLinkedQueue<Job> done = new ConcurrentLinkedQueue<Job>();

    McplusLightMaker(WorldServer world, ChunkProviderServer chunks) {
        this.world = world;
        this.chunks = chunks;
    }

    static boolean on() {
        return !McplusLight.DISABLED;
    }

    /** This chunk was decorated, or loaded already decorated: that may complete some around it. */
    void around(int cx, int cz) {
        if (!on()) {
            return;
        }
        for (int x = cx - 1; x <= cx + 2; x++) {
            for (int z = cz - 1; z <= cz + 2; z++) {
                if (this.chunks.chunkExists(x, z)) {
                    this.consider(this.chunks.provideChunk(x, z));
                }
            }
        }
    }

    private void consider(Chunk c) {
        if (c.mcplusLightFixed || c.mcplusLighting) {
            return;
        }
        for (int x = c.xPosition - 2; x <= c.xPosition + 1; x++) {
            for (int z = c.zPosition - 2; z <= c.zPosition + 1; z++) {
                if (!this.chunks.chunkExists(x, z) || !this.chunks.provideChunk(x, z).isTerrainPopulated) {
                    return;
                }
            }
        }
        this.start(c, 0);
    }

    private void start(Chunk c, int tries) {
        Chunk[] around = new Chunk[9];
        for (int n = 0; n < 9; n++) {
            int x = c.xPosition + n / 3 - 1, z = c.zPosition + n % 3 - 1;
            if (!this.chunks.chunkExists(x, z)) {
                c.mcplusLighting = false;
                return; // unloaded meanwhile: asked for again when it comes back
            }
            around[n] = this.chunks.provideChunk(x, z);
        }
        c.mcplusLighting = true;
        Job j = new Job(c, around, tries);
        McplusGenPool.background(j);
    }

    /** Every tick, and while the world starts: puts finished light in. */
    void finish() {
        long end = System.nanoTime() + 5000000L;
        Job j;
        while (System.nanoTime() < end && (j = this.done.poll()) != null) {
            Chunk c = j.chunk;
            c.mcplusLighting = false;
            int[][] edited = changed(j);
            int edits = 0;
            for (int[] e : edited) {
                edits += e == null ? 0 : e.length;
            }
            if (!this.chunks.chunkExists(c.xPosition, c.zPosition) || this.chunks.provideChunk(c.xPosition, c.zPosition) != c) {
                continue;
            }
            if (j.tries < 3 && (j.blockLight == null || edits > 300)) {
                again.incrementAndGet();
                this.start(c, j.tries + 1);
                continue;
            }
            if (j.blockLight == null) {
                continue;
            }
            int changed = 0; // sections to send again
            ExtendedBlockStorage[] st = c.getBlockStorageArray();
            for (int sy = 0; sy < 16; sy++) {
                if (st[sy] == null || j.blockLight[sy] == null) {
                    continue;
                }
                if (!Arrays.equals(st[sy].getBlocklightArray().data, j.blockLight[sy])) {
                    changed |= 1 << sy;
                    st[sy].setBlocklightArray(new NibbleArray(j.blockLight[sy], 4));
                }
                if (j.sky && !Arrays.equals(st[sy].getSkylightArray().data, j.skyLight[sy])) {
                    changed |= 1 << sy;
                    st[sy].setSkylightArray(new NibbleArray(j.skyLight[sy], 4));
                }
            }
            for (int n = 0; n < 9; n++) {
                for (int i = 0; edited[n] != null && i < edited[n].length; i++) {
                    int at = edited[n][i];
                    changed = 0xFFFF;
                    this.world.updateAllLightTypes(j.around[n].xPosition * 16 + (at & 15), at >> 8, j.around[n].zPosition * 16 + (at >> 4 & 15));
                }
            }
            c.mcplusLightDone();
            if (changed != 0) {
                this.world.getPlayerManager().mcplusResendChunk(c.xPosition, c.zPosition, changed);
            }
        }
    }
}
