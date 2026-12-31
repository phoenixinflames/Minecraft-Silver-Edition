package net.minecraft.src;

import org.lwjgl.opengl.GL32;
import org.lwjgl.opengl.GLContext;
import org.lwjgl.opengl.GLSync;

/**
 * mcplus: never more than a couple of frames queued for the graphics card. With shared chunk buffers the game
 * hands frames over much faster than the card draws a full render 32 view; the driver let a long queue build up
 * and then held one frame for 100-280 ms while it caught up (flying over new land). A fence after each frame and a
 * wait for an earlier one keeps the queue short; it costs nothing while the card keeps up. Every queued frame is input
 * delay, so the queue holds about QUEUE_NS of them: many short frames (at most FRAMES), but only one once they take long.
 */
final class McplusFrameLimit {
    private static final int FRAMES = Integer.getInteger("mcplus.framesahead", 8);
    /** Fewer with VSync: every queued frame there is a whole monitor refresh of input delay. */
    private static final int VSYNC_FRAMES = 2;
    private static final double QUEUE_NS = Integer.getInteger("mcplus.queuems", 6) * 1.0E6;
    private static double frameNs = 1.0E7;
    private static long lastNs;
    private static final java.util.ArrayDeque<GLSync> FENCES = new java.util.ArrayDeque<GLSync>();
    private static final boolean LATER = !"false".equals(System.getProperty("mcplus.later"));
    static final boolean EARLY = Boolean.getBoolean("mcplus.earlySwap"); // (for tests: the old order)
    private static final double SPARE = Double.parseDouble(System.getProperty("mcplus.spare", "2.0")) * 1.0E6;
    private static final boolean TICKS = !"false".equals(System.getProperty("mcplus.tickahead"));
    private static final boolean CARD = !"false".equals(System.getProperty("mcplus.cardfirst"));
    static double laterNs;
    private static Boolean supported;
    /** Time spent waiting in the last frame (ns), for the debug output. */
    static long waitedNs;

    private McplusFrameLimit() {}

    private static long nextNs, leadNs, workFrom;
    private static Thread fineSleep;

    /**
     * The frame rate limit: frames are shown on an even beat. The wait comes before a frame is made, so that it sees the
     * latest mouse; it ends as much too early as frames took lately, and {@link #beforeSwap} waits for the rest. (LWJGL's
     * own wait alone left each frame as early or late as its work happened to take, 1 to 2 ms at 120.)
     */
    static void sync(int fps, boolean vsync) {
        if (fineSleep == null) {
            fineSleep = new Thread("Minecraft Silver fine sleep") { // while this sleeps Windows wakes others within a millisecond
                public void run() {
                    while (true) {
                        try {
                            Thread.sleep(Long.MAX_VALUE);
                        } catch (InterruptedException e) {
                            // sleeps on
                        }
                    }
                }
            };
            fineSleep.setDaemon(true);
            fineSleep.start();
        }
        long gap = 1000000000L / fps, now = System.nanoTime();
        nextNs += gap;
        if (nextNs < now - gap || nextNs > now + gap) {
            nextNs = now; // too late to catch up, or the limit has just come on
        }
        waitFor(vsync ? nextNs : nextNs - Math.min(gap, leadNs + 500000L));
        workFrom = vsync ? 0L : System.nanoTime();
    }

    /** This frame waits for its beat in {@link #beforeSwap}. */
    static boolean paced() {
        return workFrom != 0L;
    }

    static void beforeSwap() {
        if (workFrom != 0L) {
            // a screen with adaptive sync shows a frame when the graphics card is done with it, not when it is handed over:
            // that has to be even, so the card finishes first where there is time left
            long left = nextNs - System.nanoTime();
            if (CARD && left > 0L && supported == Boolean.TRUE) {
                GLSync done = GL32.glFenceSync(GL32.GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
                GL32.glClientWaitSync(done, GL32.GL_SYNC_FLUSH_COMMANDS_BIT, left);
                GL32.glDeleteSync(done);
            }
            leadNs = Math.max(System.nanoTime() - workFrom, leadNs - leadNs / 100L);
            workFrom = 0L;
            waitFor(nextNs);
        }
    }

    private static void waitFor(long until) {
        long now = System.nanoTime();
        try {
            while (until - now > 2000000L) {
                Thread.sleep(1L);
                now = System.nanoTime();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        while (System.nanoTime() < until) {
            Thread.yield();
        }
    }

    /** Right after the buffer swap. */
    static void afterSwap(boolean vsync) {
        waitedNs = 0L;
        if (supported == null) {
            supported = GLContext.getCapabilities().OpenGL32 && FRAMES > 0;
        }
        if (!supported) {
            return;
        }
        FENCES.add(GL32.glFenceSync(GL32.GL_SYNC_GPU_COMMANDS_COMPLETE, 0));
        long t0 = System.nanoTime();
        frameNs += (Math.min(1.0E8, t0 - lastNs) - frameNs) * 0.05;
        lastNs = t0;
        int ahead = vsync ? VSYNC_FRAMES : Math.max(1, Math.min(FRAMES - 1, (int) (QUEUE_NS / frameNs)));
        boolean waited = FENCES.size() > ahead;
        while (FENCES.size() > ahead) {
            GLSync old = FENCES.poll();
            // at most 50 ms: when the window gains or loses focus the driver can hold old frames back, and
            // waiting the full half second each time froze the game (and the pointer over it) on every alt-tab
            GL32.glClientWaitSync(old, GL32.GL_SYNC_FLUSH_COMMANDS_BIT, 50000000L);
            GL32.glDeleteSync(old);
        }
        waitedNs = System.nanoTime() - t0;
        // The graphics card is what takes long: a frame begun now would only stand in the queue, with a mouse position that
        // gets old there. So it begins later, by about as long as it would have stood. (Measured by the wait that is left:
        // when that is gone the start moves back at once, so the card never runs dry for long.)
        if (vsync || !waited || ahead > 1 || frameNs < 3.0E6 || frameNs > 5.0E7) {
            laterNs = 0.0;
            return;
        }
        double left = waitedNs - SPARE;
        laterNs = Math.max(0.0, Math.min(frameNs * 0.6, laterNs + (left > 0.0 ? left * 0.15 : left * 0.6)));
        if (LATER && laterNs > 2.0E5) {
            // The game's tick (20 a second) comes first in a frame: that one begins so much earlier, or it would be late each time.
            Timer t = Minecraft.getMinecraft().timer;
            waitFor(System.nanoTime() + (long) (TICKS && t.mcplusTickBefore(System.nanoTime() + (long) laterNs) ? laterNs - t.mcplusTickNs : laterNs));
        }
    }
}
