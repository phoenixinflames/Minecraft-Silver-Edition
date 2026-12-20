package net.minecraft.src;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * mcplus client-side sky light repair. The server can only fix a chunk's light (McplusLight) once a
 * 5x5 area around it exists, so chunks near the edge of the view arrive with dark patches under
 * overhangs and only got fixed when you walked closer. Every chunk the client receives is queued
 * here; once its four side neighbours are present, a flood fill raises any sky light that is darker
 * than its surroundings allow. It only ever brightens, and only changes what the client displays.
 * When a repair brightens a chunk's edge, the neighbour on that side is queued again so the light
 * keeps spreading across chunk borders.
 *
 * The main thread copies the chunk's blocks and sky light out (plain array copies), the flood fill runs on a
 * background thread, and the main thread then raises just the cells it found.
 */
public final class McplusClientLight {
    static final boolean OFF = Boolean.getBoolean("mcplus.noclientlight");
    static int repaired;
    static long nanos;

    private static final LinkedHashSet<Long> queue = new LinkedHashSet<Long>();
    private static final HashSet<Long> running = new HashSet<Long>();
    private static final ConcurrentLinkedQueue<Job> done = new ConcurrentLinkedQueue<Job>();
    private static ExecutorService worker;
    private static int epoch; // bumped when the world changes, so old results are dropped
    // directions: 0 +x, 1 -x, 2 +y, 3 -y, 4 +z, 5 -z
    private static final int[] DX = {1, -1, 0, 0, 0, 0};
    private static final int[] DY = {0, 0, 1, -1, 0, 0};
    private static final int[] DZ = {0, 0, 0, 0, 1, -1};
    private static final int[] SIDES = {0, 1, 4, 5};
    private static final int N = 16 * 16 * 256;
    private static final int MAX_RUNNING = 8;

    // the worker's buffers (one worker thread)
    private static final byte[] light = new byte[N];
    private static final byte[] opac = new byte[N];
    private static final int[] ring = new int[1 << 16];
    private static final boolean[] inq = new boolean[N];
    private static int head;
    private static int size;

    private McplusClientLight() {}

    static String stats() {
        return "client light repairs: " + repaired + (repaired > 0 ? ", avg " + nanos / repaired / 1000 + " us" : "") + ", queued " + queue.size() + (OFF ? " (OFF)" : "");
    }

    private static long key(int cx, int cz) {
        return ((long) cx << 32) | (cz & 0xFFFFFFFFL);
    }

    /** A chunk arrived: repair it and its neighbours (which may now get light from this side). */
    public static void chunkReceived(int cx, int cz) {
        if (McplusLight.DISABLED || OFF) {
            return;
        }
        queue.add(key(cx, cz));
        queue.add(key(cx + 1, cz));
        queue.add(key(cx - 1, cz));
        queue.add(key(cx, cz + 1));
        queue.add(key(cx, cz - 1));
    }

    public static void clear() {
        queue.clear();
        running.clear();
        done.clear();
        epoch++;
    }

    private static Chunk loaded(World w, int cx, int cz) {
        Chunk c = w.getChunkFromChunkCoords(cx, cz);
        return c == null || c instanceof EmptyChunk ? null : c;
    }

    /** What the worker needs from one chunk and its side neighbours, copied on the main thread. */
    private static final class Job implements Runnable {
        final int cx;
        final int cz;
        final int epoch;
        final Chunk chunk;
        final int h;
        final byte[][] lsb = new byte[16][];
        final byte[][] msb = new byte[16][];
        final byte[][] sky = new byte[16][];
        final int[] heights = new int[256];
        /** Neighbour sky light along each side (index by SIDES position), y * 16 + t. */
        final byte[][] edge = new byte[4][];
        /** Result: cell index << 4 | new light. */
        int[] changes;
        int changeCount;
        long nanos;

        Job(Chunk c, Chunk[] n, int epoch) {
            this.cx = c.xPosition;
            this.cz = c.zPosition;
            this.epoch = epoch;
            this.chunk = c;
            int h = Math.min(256, c.getTopFilledSegment() + 16);
            for (Chunk nc : n) {
                if (nc != null) {
                    h = Math.max(h, Math.min(256, nc.getTopFilledSegment() + 16));
                }
            }
            this.h = h;
            ExtendedBlockStorage[] st = c.getBlockStorageArray();
            for (int sy = 0; sy < (h >> 4); sy++) {
                ExtendedBlockStorage s = st[sy];
                if (s != null) {
                    this.lsb[sy] = s.getBlockLSBArray().clone();
                    this.msb[sy] = s.getBlockMSBArray() == null ? null : s.getBlockMSBArray().data.clone();
                    this.sky[sy] = s.getSkylightArray().data.clone();
                }
            }
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    this.heights[z << 4 | x] = c.getHeightValue(x, z);
                }
            }
            for (int k = 0; k < 4; k++) {
                int side = SIDES[k];
                Chunk nc = n[side];
                ExtendedBlockStorage[] nst = nc.getBlockStorageArray();
                byte[] e = new byte[h * 16];
                for (int y = 0; y < h; y++) {
                    ExtendedBlockStorage ns = nst[y >> 4];
                    for (int t = 0; t < 16; t++) {
                        int nx = DX[side] != 0 ? (DX[side] > 0 ? 0 : 15) : t;
                        int nz = DX[side] != 0 ? t : (DZ[side] > 0 ? 0 : 15);
                        e[y << 4 | t] = (byte) (ns != null ? skyGet(ns.getSkylightArray().data, (y & 15) << 8 | nz << 4 | nx)
                            : nc.getSavedLightValue(EnumSkyBlock.Sky, nx, y, nz));
                    }
                }
                this.edge[k] = e;
            }
        }

        @Override
        public void run() {
            long t0 = System.nanoTime();
            try {
                flood(this);
            } catch (Throwable t) {
                this.changeCount = 0;
            }
            this.nanos = System.nanoTime() - t0;
            done.add(this);
        }
    }

    /** Called every client tick: applies finished repairs and starts new ones. */
    public static void tick(World w) {
        if (w.provider.hasNoSky) {
            return;
        }
        ArrayList<Long> requeue = new ArrayList<Long>();
        Job j;
        long end = System.nanoTime() + 3000000L;
        while (System.nanoTime() < end && (j = done.poll()) != null) {
            long k = key(j.cx, j.cz);
            running.remove(k);
            if (j.epoch != epoch || loaded(w, j.cx, j.cz) != j.chunk) {
                continue;
            }
            repaired++;
            nanos += j.nanos;
            int sides = apply(j);
            if (sides != 0) {
                w.markBlockRangeForRenderUpdate(j.cx * 16 - 1, 0, j.cz * 16 - 1, j.cx * 16 + 16, 256, j.cz * 16 + 16);
                for (int d : SIDES) {
                    if ((sides & 1 << d) != 0) {
                        requeue.add(key(j.cx + DX[d], j.cz + DZ[d]));
                    }
                }
            }
        }
        if (!queue.isEmpty() && running.size() < MAX_RUNNING) {
            if (worker == null) {
                worker = Executors.newSingleThreadExecutor(r -> {
                    Thread t = new Thread(r, "Client light repair");
                    t.setDaemon(true);
                    t.setPriority(Thread.NORM_PRIORITY - 1);
                    return t;
                });
            }
            Iterator<Long> it = queue.iterator();
            while (it.hasNext() && running.size() < MAX_RUNNING && System.nanoTime() < end) {
                long k = it.next();
                if (running.contains(k)) {
                    continue; // stays queued: repaired again once the current run is applied
                }
                int cx = (int) (k >> 32);
                int cz = (int) k;
                Chunk c = loaded(w, cx, cz);
                if (c == null || c.mcplusLightFixed) {
                    it.remove();
                    continue;
                }
                Chunk[] n = {loaded(w, cx + 1, cz), loaded(w, cx - 1, cz), null, null, loaded(w, cx, cz + 1), loaded(w, cx, cz - 1)};
                if (n[0] == null || n[1] == null || n[4] == null || n[5] == null) {
                    continue; // wait for the neighbours; stays queued
                }
                it.remove();
                running.add(k);
                worker.execute(new Job(c, n, epoch));
            }
        }
        queue.addAll(requeue);
    }

    private static int skyGet(byte[] d, int i) {
        int b = d[i >> 1];
        return (i & 1) == 0 ? b & 15 : b >> 4 & 15;
    }

    private static void skySet(byte[] d, int i, int v) {
        int j = i >> 1;
        d[j] = (byte) ((i & 1) == 0 ? d[j] & 0xF0 | v : d[j] & 0x0F | v << 4);
    }

    private static void push(int i) {
        if (!inq[i]) {
            inq[i] = true;
            ring[(head + size) & 0xFFFF] = i;
            size++;
        }
    }

    /**
     * Raises the found cells in the live chunk (main thread). Cells that became opaque since the copy are left
     * alone. Returns a bit set: bit d (0, 1, 4, 5) if border cells on that side got brighter, bit 2 if anything
     * changed at all.
     */
    private static int apply(Job j) {
        ExtendedBlockStorage[] st = j.chunk.getBlockStorageArray();
        int sides = 0;
        for (int c = 0; c < j.changeCount; c++) {
            int v = j.changes[c];
            int i = v >>> 4;
            int l = v & 15;
            ExtendedBlockStorage s = st[i >> 12];
            if (s == null) {
                continue;
            }
            int x = i & 15;
            int z = (i >> 4) & 15;
            int y = i >> 8;
            byte[] d = s.getSkylightArray().data;
            int li = i & 4095;
            if (l <= skyGet(d, li) || Block.lightOpacity[s.getExtBlockID(x, y & 15, z)] >= 15) {
                continue;
            }
            skySet(d, li, l);
            sides |= 4;
            if (x == 15) {
                sides |= 1;
            } else if (x == 0) {
                sides |= 2;
            }
            if (z == 15) {
                sides |= 16;
            } else if (z == 0) {
                sides |= 32;
            }
        }
        return sides;
    }

    /** Raise-only sky light flood fill inside one chunk, seeded from the sky and the side neighbours (worker). */
    private static void flood(Job job) {
        int h = job.h;
        int cells = h << 8;
        int[] heights = job.heights;
        for (int sy = 0; sy < (h >> 4); sy++) {
            byte[] lsb = job.lsb[sy];
            int base = sy << 12;
            if (lsb == null) {
                for (int i = 0; i < 4096; i++) {
                    opac[base + i] = 1;
                    light[base + i] = (byte) (((sy << 4) | (i >> 8)) >= heights[i & 255] ? 15 : 0);
                }
                continue;
            }
            byte[] msb = job.msb[sy];
            byte[] sky = job.sky[sy];
            for (int i = 0; i < 4096; i++) {
                int id = lsb[i] & 255;
                if (msb != null) {
                    int b = msb[i >> 1];
                    id |= ((i & 1) == 0 ? b & 15 : b >> 4 & 15) << 8;
                }
                int o = Block.lightOpacity[id];
                opac[base + i] = (byte) (o < 1 ? 1 : o > 15 ? 15 : o); // byte: 255 would overflow to -1
                int sb = sky[i >> 1];
                int l = (i & 1) == 0 ? sb & 15 : sb >> 4 & 15;
                if (o == 0 && l < 15 && ((sy << 4) | (i >> 8)) >= heights[i & 255]) {
                    l = 15;
                }
                light[base + i] = (byte) l;
            }
        }
        head = 0;
        size = 0;
        // seed only where light is inconsistent: a cell that could brighten a neighbour
        for (int i = 0; i < cells; i++) {
            int l = light[i];
            if (l <= 1) {
                continue;
            }
            int x = i & 15;
            int z = (i >> 4) & 15;
            if (x < 15 && light[i + 1] < l - opac[i + 1] || x > 0 && light[i - 1] < l - opac[i - 1]
                || z < 15 && light[i + 16] < l - opac[i + 16] || z > 0 && light[i - 16] < l - opac[i - 16]
                || i >= 256 && light[i - 256] < l - opac[i - 256] || i + 256 < cells && light[i + 256] < l - opac[i + 256]) {
                push(i);
            }
        }
        // seeds from the four side neighbours
        for (int k = 0; k < 4; k++) {
            int side = SIDES[k];
            byte[] e = job.edge[k];
            for (int y = 0; y < h; y++) {
                for (int t = 0; t < 16; t++) {
                    int x = DX[side] != 0 ? (DX[side] > 0 ? 15 : 0) : t;
                    int z = DX[side] != 0 ? t : (DZ[side] > 0 ? 15 : 0);
                    int i = y << 8 | z << 4 | x;
                    if (opac[i] >= 15) {
                        continue;
                    }
                    int cand = e[y << 4 | t] - opac[i];
                    if (cand > light[i]) {
                        light[i] = (byte) cand;
                        push(i);
                    }
                }
            }
        }
        job.changeCount = 0;
        if (size == 0) {
            return;
        }
        while (size > 0) {
            int i = ring[head];
            head = (head + 1) & 0xFFFF;
            size--;
            inq[i] = false;
            int l = light[i];
            if (l <= 1) {
                continue;
            }
            int x = i & 15;
            int z = (i >> 4) & 15;
            int y = i >> 8;
            for (int d = 0; d < 6; d++) {
                int ax = x + DX[d];
                int ay = y + DY[d];
                int az = z + DZ[d];
                if (ax < 0 || ax > 15 || az < 0 || az > 15 || ay < 0 || ay >= h) {
                    continue;
                }
                int j = ay << 8 | az << 4 | ax;
                if (opac[j] >= 15) {
                    continue;
                }
                int cand = l - opac[j];
                if (cand > light[j]) {
                    light[j] = (byte) cand;
                    push(j);
                }
            }
        }
        // list the cells that ended brighter than the copy
        int[] out = new int[64];
        int n = 0;
        for (int sy = 0; sy < (h >> 4); sy++) {
            byte[] sky = job.sky[sy];
            if (sky == null) {
                continue; // no section to write into
            }
            int base = sy << 12;
            for (int i = 0; i < 4096; i++) {
                int l = light[base + i];
                if (l > skyGet(sky, i)) {
                    if (n == out.length) {
                        int[] b = new int[n * 2];
                        System.arraycopy(out, 0, b, 0, n);
                        out = b;
                    }
                    out[n++] = (base + i) << 4 | l;
                }
            }
        }
        job.changes = out;
        job.changeCount = n;
    }
}
