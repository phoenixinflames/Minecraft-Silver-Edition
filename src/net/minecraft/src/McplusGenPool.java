package net.minecraft.src;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * mcplus: new land made on several threads. The shape of the land, its surface and its caves depend only on the seed and
 * the place, so a chunk's blocks and first sky light can be made anywhere, each thread with a generator and biome source of its
 * own. What touches other chunks stays on the server thread: where structures start, decoration, lighting and everything
 * after. PlayerManager asks for the nearest missing chunks ahead of time (want) and loads those that are ready;
 * ChunkProviderServer.loadChunk picks them up (take) and makes any other chunk itself, so nothing else has to know.
 * One of these per dimension; used by the server thread only.
 */
final class McplusGenPool {
    /** What a generator must offer to be used here. */
    interface Maker {
        /** The chunk with its terrain, surface, caves and biomes: the same for a given place, whichever thread and instance. */
        Chunk mcplusMake(int cx, int cz);

        /** Decides which structures start near this chunk (server thread, the world's own generator). */
        void mcplusStarts(int cx, int cz);

        /** A copy for another thread: use this biome source instead of the world's. */
        void mcplusOwn(WorldChunkManager m);
    }

    /** -Dmcplus.nogenpool=true: everything on the server thread (for comparison). */
    private static final boolean OFF = Boolean.getBoolean("mcplus.nogenpool");
    private static final int WAITING = 0, RUNNING = 1, DONE = 2, TAKEN = 3;

    private static ThreadPoolExecutor pool;
    private static volatile int threads;
    /** Self-test: chunks made by the pool, and time the server thread waited for one. */
    static final AtomicInteger made = new AtomicInteger();
    static volatile long waitNs;

    private final class Job implements Runnable {
        final int cx, cz;
        final AtomicInteger state = new AtomicInteger(WAITING);
        volatile Chunk chunk;
        long wanted;

        Job(int cx, int cz) {
            this.cx = cx;
            this.cz = cz;
        }

        @Override
        public void run() {
            if (!this.state.compareAndSet(WAITING, RUNNING)) {
                return;
            }
            try {
                Maker m = McplusGenPool.this.idle.poll();
                if (m == null) {
                    m = (Maker)McplusGenPool.this.world.provider.createChunkGenerator();
                    m.mcplusOwn(McplusGenPool.this.world.provider.mcplusNewManager());
                }
                this.chunk = m.mcplusMake(this.cx, this.cz);
                McplusGenPool.this.idle.add(m);
                made.incrementAndGet();
            } catch (Throwable t) {
                t.printStackTrace(); // the server thread makes this chunk again, with a crash report if it fails there too
            } finally {
                synchronized (this) {
                    this.state.set(DONE);
                    this.notifyAll();
                }
                McplusGenPool.this.busy.decrementAndGet();
            }
        }
    }

    private final WorldServer world;
    private final boolean usable;
    private final ConcurrentLinkedQueue<Maker> idle = new ConcurrentLinkedQueue<Maker>();
    private final Map<Long, Job> jobs = new HashMap<Long, Job>();
    private final AtomicInteger busy = new AtomicInteger();
    private long turn;

    McplusGenPool(WorldServer world, IChunkProvider generator) {
        this.world = world;
        this.usable = !OFF && generator instanceof Maker;
    }

    private static synchronized ThreadPoolExecutor pool() {
        if (pool == null) {
            int cores = Runtime.getRuntime().availableProcessors();
            threads = Math.max(1, Math.min(4, cores / 3));
            final AtomicInteger n = new AtomicInteger();
            pool = new ThreadPoolExecutor(threads, threads, 30L, TimeUnit.SECONDS, new LinkedBlockingQueue<Runnable>(), r -> {
                Thread t = new Thread(r, "Land Maker " + n.incrementAndGet());
                t.setDaemon(true);
                t.setPriority(Thread.NORM_PRIORITY - 1); // the game itself goes first
                return t;
            });
            pool.allowCoreThreadTimeOut(true);
        }
        return pool;
    }

    /** Other work for the same threads (McplusLightMaker). */
    static void background(Runnable r) {
        if (OFF) {
            r.run();
        } else {
            pool().execute(r);
        }
    }

    boolean usable() {
        return this.usable;
    }

    /** Whether more chunks can be asked for: few wait at a time, so the order stays nearest first while the player moves. */
    boolean room() {
        pool();
        return this.busy.get() < threads * 6 && this.jobs.size() < 160;
    }

    /** Asks for a chunk that has to be made. Returns whether it is ready. */
    boolean want(int cx, int cz) {
        long k = ChunkCoordIntPair.chunkXZ2Int(cx, cz);
        Job j = this.jobs.get(k);
        if (j == null) {
            if (!this.room()) {
                return false;
            }
            j = new Job(cx, cz);
            this.jobs.put(k, j);
            this.busy.incrementAndGet();
            pool().execute(j);
        }
        j.wanted = this.turn;
        return j.state.get() == DONE;
    }

    boolean asked(int cx, int cz) {
        return this.jobs.containsKey(ChunkCoordIntPair.chunkXZ2Int(cx, cz));
    }

    /** The chunk if it was asked for (waits if it is being made right now), or null: make it yourself. */
    Chunk take(int cx, int cz) {
        Job j = this.jobs.isEmpty() ? null : this.jobs.remove(ChunkCoordIntPair.chunkXZ2Int(cx, cz));
        if (j == null) {
            return null;
        }
        if (j.state.compareAndSet(WAITING, TAKEN)) {
            this.busy.decrementAndGet();
            return null;
        }
        if (j.state.get() != DONE) {
            long t = System.nanoTime();
            boolean interrupted = false;
            synchronized (j) {
                while (j.state.get() != DONE) {
                    try {
                        j.wait();
                    } catch (InterruptedException e) {
                        interrupted = true;
                    }
                }
            }
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
            waitNs += System.nanoTime() - t;
        }
        return j.chunk;
    }

    /** Once a tick: forgets chunks nobody has wanted for five seconds (the player turned back). */
    void tick() {
        if (++this.turn % 20 != 0 || this.jobs.isEmpty()) {
            return;
        }
        for (Iterator<Job> it = this.jobs.values().iterator(); it.hasNext();) {
            Job j = it.next();
            if (this.turn - j.wanted > 100L) {
                if (j.state.compareAndSet(WAITING, TAKEN)) {
                    this.busy.decrementAndGet();
                }
                it.remove();
            }
        }
    }

    /** Self-test: makes the chunks of an area here and on copies, and counts those that differ. */
    static int testDiffer(WorldServer w, int cx, int cz, int n) {
        Maker own = (Maker)w.provider.createChunkGenerator();
        Maker copy = (Maker)w.provider.createChunkGenerator();
        copy.mcplusOwn(w.provider.mcplusNewManager());
        int differ = 0;
        for (int x = 0; x < n; x++) {
            for (int z = 0; z < n; z++) {
                Chunk a = own.mcplusMake(cx + x, cz + z);
                Chunk b = copy.mcplusMake(cx + n - 1 - x, cz + n - 1 - z); // another order: no chunk may depend on the one before
                Chunk c = own.mcplusMake(cx + n - 1 - x, cz + n - 1 - z);
                a.setChunkModified();
                boolean same = java.util.Arrays.equals(b.getBiomeArray(), c.getBiomeArray()) && java.util.Arrays.equals(b.heightMap, c.heightMap);
                for (int s = 0; s < 16 && same; s++) {
                    ExtendedBlockStorage p = b.getBlockStorageArray()[s], q = c.getBlockStorageArray()[s];
                    same = p == null ? q == null : q != null && java.util.Arrays.equals(p.getBlockLSBArray(), q.getBlockLSBArray());
                }
                differ += same ? 0 : 1;
            }
        }
        return differ;
    }
}
