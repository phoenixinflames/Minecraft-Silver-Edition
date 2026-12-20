package net.minecraft.src;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * mcplus: builds chunk meshes on background threads.
 *
 * The main thread makes a ChunkCache for the chunk (and copies its biomes), a build thread runs the
 * normal block renderers into its own Tessellator, which records the vertices instead of drawing,
 * and the main thread later replays them into the chunk's display list (OpenGL only works there).
 *
 * 1.6.4 block code was never written for threads. Some blocks change their own shape fields while
 * being drawn (stairs, fences, doors, slabs...) and the game also uses those fields for collisions,
 * and tile entities live in world maps. Those blocks are "unsafe": the build thread only notes where
 * they are, and the main thread draws them into the same display list during the upload.
 */
public final class McplusChunkBuilder {
    /** Build threads have their own Tessellator (Tessellator.mcplusGet() returns it). */
    static final class Worker extends Thread {
        final Tessellator tess = Tessellator.mcplusNewWorker();

        Worker(Runnable r, String name) {
            super(r, name);
            this.setDaemon(true);
            this.setPriority(Thread.NORM_PRIORITY - 1);
        }
    }

    /** One chunk section build. Filled in on a build thread, applied on the main thread. */
    static final class Job implements Runnable {
        final WorldRenderer wr;
        final ChunkCache cache;
        final int x;
        final int y;
        final int z;
        final int version;
        final int generation;
        @SuppressWarnings("unchecked")
        final List<int[]>[] segments = new List[] {new ArrayList<int[]>(), new ArrayList<int[]>(), new ArrayList<int[]>()};
        final int[][] deferred = new int[3][];
        final int[] deferredCount = new int[3];
        final boolean[] drew = new boolean[3];
        /** Vertex buffer contents per pass, packed here instead of on the main thread (null: display lists). */
        final McplusChunkVbo.Packed[] packed = new McplusChunkVbo.Packed[3];
        final boolean vbo;
        /** The chunk's corner in its render list, where the vertex buffer places it. */
        final int clipX, clipY, clipZ;
        int[] tileEntities = new int[0];
        int tileEntityCount;
        boolean lit;
        long vis = McplusVisGraph.ALL;
        Throwable error;

        Job(WorldRenderer wr, ChunkCache cache, int version) {
            this.wr = wr;
            this.cache = cache;
            this.x = wr.posX;
            this.y = wr.posY;
            this.z = wr.posZ;
            this.version = version;
            this.generation = McplusChunkBuilder.generation;
            this.vbo = McplusChunkVbo.on();
            this.clipX = wr.posXClip;
            this.clipY = wr.posYClip;
            this.clipZ = wr.posZClip;
        }

        @Override
        public void run() {
            long t0 = System.nanoTime();
            try {
                this.build();
            } catch (Throwable t) {
                this.error = t;
            }
            buildNanos.addAndGet(System.nanoTime() - t0);
            builds.incrementAndGet();
            finished.add(this);
        }

        private void build() {
            Tessellator t = ((Worker) Thread.currentThread()).tess;
            RenderBlocks rb = new RenderBlocks(this.cache);
            rb.mcplusOffThread = true;
            Chunk.isLit = false;
            try {
                int passes = 1; // the passes blocks here use (known after the first)
                for (int pass = 0; pass < 3; pass++) {
                    if ((passes >> pass & 1) == 0) {
                        continue;
                    }
                    boolean started = false;
                    boolean drew = false;
                    t.mcplusCapture = this.segments[pass];
                    for (int by = this.y; by < this.y + 16; by++) {
                        for (int bz = this.z; bz < this.z + 16; bz++) {
                            for (int bx = this.x; bx < this.x + 16; bx++) {
                                int id = this.cache.getBlockId(bx, by, bz);
                                if (id <= 0) {
                                    continue;
                                }
                                if (!started) {
                                    started = true;
                                    t.startDrawingQuads();
                                    t.setTranslation(-this.x, -this.y, -this.z);
                                }
                                Block b = Block.blocksList[id];
                                if (b == null) {
                                    continue;
                                }
                                if (pass == 0 && b.hasTileEntity()) {
                                    this.addTileEntity(bx, by, bz);
                                }
                                if (b.getRenderBlockPass() != pass) {
                                    passes |= 1 << b.getRenderBlockPass();
                                } else if (UNSAFE[id]) {
                                    this.defer(pass, bx, by, bz);
                                } else {
                                    drew |= rb.renderBlockByRenderType(b, bx, by, bz);
                                }
                            }
                        }
                    }
                    if (started) {
                        t.draw();
                        t.setTranslation(0.0, 0.0, 0.0);
                    }
                    this.drew[pass] = drew;
                    if (this.vbo) {
                        this.packed[pass] = McplusChunkVbo.pack(this.segments[pass], this.clipX, this.clipY, this.clipZ, this.cache, this.x, this.y, this.z, pass == 0);
                    }
                }
            } finally {
                t.mcplusCapture = null;
                if (t.mcplusIsDrawing()) {
                    t.mcplusAbort();
                }
            }
            this.lit = Chunk.isLit;
            this.vis = McplusVisGraph.compute(this.cache, this.x, this.y, this.z);
        }

        private void defer(int pass, int bx, int by, int bz) {
            int[] a = this.deferred[pass];
            int n = this.deferredCount[pass];
            if (a == null || n + 3 > a.length) {
                int[] b = new int[a == null ? 48 : a.length * 2];
                if (a != null) {
                    System.arraycopy(a, 0, b, 0, n);
                }
                a = b;
                this.deferred[pass] = a;
            }
            a[n] = bx;
            a[n + 1] = by;
            a[n + 2] = bz;
            this.deferredCount[pass] = n + 3;
        }

        private void addTileEntity(int bx, int by, int bz) {
            if (this.tileEntityCount + 3 > this.tileEntities.length) {
                this.tileEntities = java.util.Arrays.copyOf(this.tileEntities, Math.max(24, this.tileEntities.length * 2));
            }
            this.tileEntities[this.tileEntityCount++] = bx;
            this.tileEntities[this.tileEntityCount++] = by;
            this.tileEntities[this.tileEntityCount++] = bz;
        }
    }

    /** Blocks that must be drawn on the main thread (see class comment). */
    static final boolean[] UNSAFE = new boolean[4096];

    static {
        for (int id = 0; id < 4096; id++) {
            Block b = Block.blocksList[id];
            if (b == null) {
                continue;
            }
            boolean unsafe = b.hasTileEntity();
            try {
                Method m1 = b.getClass().getMethod("setBlockBoundsBasedOnState", IBlockAccess.class, int.class, int.class, int.class);
                Method m2 = b.getClass().getMethod("setBlockBoundsForItemRender");
                unsafe |= m1.getDeclaringClass() != Block.class || m2.getDeclaringClass() != Block.class;
                // drawn from their own render bounds, never the Block's (RenderBlocks.mcplusOffThread)
                Class<?> c = b.getClass();
                int type = b.getRenderType();
                if (!b.hasTileEntity() && (c == BlockFence.class && type == 11 || c == BlockPane.class && type == 18
                    || c == BlockVine.class && type == 20 || c == BlockSnow.class && type == 0
                    || b instanceof BlockTorch && type == 2 || b instanceof BlockRailBase && type == 9
                    || c == BlockLilyPad.class && type == 23 || c == BlockCocoa.class && type == 28)) {
                    unsafe = false;
                }
            } catch (Exception e) {
                unsafe = true;
            }
            switch (b.getRenderType()) {
                case 0: // standard cube
                case 1: // crossed squares (flowers, grass, saplings)
                case 4: // liquids
                case 6: // crops
                case 13: // cactus
                case 31: // logs
                case 39: // quartz pillars
                case 11: // fences
                case 18: // panes and iron bars
                case 20: // vines
                case 2: // torches
                case 9: // rails
                case 23: // lily pads
                case 28: // cocoa
                    break;
                default:
                    unsafe = true;
            }
            UNSAFE[id] = unsafe;
        }
    }

    static volatile int generation;
    static final AtomicLong buildNanos = new AtomicLong();
    static final AtomicInteger builds = new AtomicInteger();
    private static final ConcurrentLinkedQueue<Job> finished = new ConcurrentLinkedQueue<Job>();
    private static ExecutorService pool;
    private static int threads;
    private static int inFlight;

    private McplusChunkBuilder() {}

    static boolean enabled() {
        return McplusOptions.threadedChunks;
    }

    private static void start() {
        if (pool != null) {
            return;
        }
        int cores = Runtime.getRuntime().availableProcessors();
        threads = Math.max(1, Math.min(4, (cores - 2) / 2));
        final AtomicInteger n = new AtomicInteger();
        pool = new ThreadPoolExecutor(threads, threads, 30L, TimeUnit.SECONDS, new LinkedBlockingQueue<Runnable>(), new ThreadFactory() {
            @Override
            public Thread newThread(Runnable r) {
                return new Worker(r, "Chunk Builder " + n.incrementAndGet());
            }
        });
    }

    static int threadCount() {
        return threads;
    }

    /** How many more chunks can be handed out now. */
    static boolean canSubmit() {
        start();
        return inFlight < threads * 3;
    }

    /** Jobs the builders can still take now. */
    static int freeSlots() {
        start();
        return threads * 3 - inFlight;
    }

    static int inFlight() {
        return inFlight;
    }

    /**
     * Hands a chunk to a build thread (main thread). Returns false if it was built here instead
     * (empty chunks, which need no work).
     */
    static boolean submit(WorldRenderer wr) {
        start();
        byte m = 1;
        ChunkCache cache = new ChunkCache(wr.worldObj, wr.posX - m, wr.posY - m, wr.posZ - m, wr.posX + 16 + m, wr.posY + 16 + m, wr.posZ + 16 + m, m);
        cache.mcplusCutY = McplusIso.cutY; // isometric screenshots' Layer
        if (cache.extendedLevelsInChunkCache()) {
            wr.needsUpdate = true;
            wr.updateRenderer(); // nothing to draw: the normal path clears it at once
            return false;
        }
        cache.mcplusPrepareBiomes(Math.max(0, McplusBiomeBlend.radius()));
        int version = wr.mcplusBeginBuild();
        wr.needsUpdate = false;
        inFlight++;
        pool.execute(new Job(wr, cache, version));
        return true;
    }

    /** Puts finished chunks into their display lists until the deadline (main thread). Returns how many. */
    static int uploadFinished(RenderGlobal rg, long deadline) {
        int done = 0;
        Job j;
        while ((j = finished.poll()) != null) {
            inFlight--;
            WorldRenderer wr = j.wr;
            boolean current = j.generation == generation && wr.worldObj != null && wr.posX == j.x && wr.posY == j.y && wr.posZ == j.z
                && wr.mcplusBuildVersion() == j.version;
            if (current) {
                if (j.error != null) {
                    System.err.println("[mcplus] chunk build failed, retrying on the main thread: " + j.error);
                    wr.needsUpdate = true;
                    rg.mcplusRequeue(wr);
                } else {
                    wr.mcplusApplyBuild(j);
                    done++;
                }
            }
            if (System.nanoTime() > deadline && done > 0) {
                break;
            }
        }
        return done;
    }

    /** All in-flight results are thrown away (renderers reloaded, world changed, textures reloaded). */
    static void cancelAll() {
        generation++;
    }
}
