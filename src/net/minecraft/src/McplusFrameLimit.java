package net.minecraft.src;

import org.lwjgl.opengl.GL32;
import org.lwjgl.opengl.GLContext;
import org.lwjgl.opengl.GLSync;

/**
 * mcplus: never more than a couple of frames queued for the graphics card. With shared chunk buffers the game
 * hands frames over much faster than the card draws a full render 32 view; the driver let a long queue build up
 * and then held one frame for 100-280 ms while it caught up (flying over new land). A fence after each frame and a
 * wait for the one from FRAMES frames ago keeps the queue short; it costs nothing while the card keeps up.
 */
final class McplusFrameLimit {
    private static final int FRAMES = Integer.getInteger("mcplus.framesahead", 8);
    /** Fewer with VSync: every queued frame there is a whole monitor refresh of input delay. */
    private static final int VSYNC_FRAMES = 2;
    private static final java.util.ArrayDeque<GLSync> FENCES = new java.util.ArrayDeque<GLSync>();
    private static Boolean supported;
    /** Time spent waiting in the last frame (ns), for the debug output. */
    static long waitedNs;

    private McplusFrameLimit() {}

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
        int ahead = vsync ? VSYNC_FRAMES : FRAMES - 1;
        long t0 = System.nanoTime();
        while (FENCES.size() > ahead) {
            GLSync old = FENCES.poll();
            // at most 50 ms: when the window gains or loses focus the driver can hold old frames back, and
            // waiting the full half second each time froze the game (and the pointer over it) on every alt-tab
            GL32.glClientWaitSync(old, GL32.GL_SYNC_FLUSH_COMMANDS_BIT, 50000000L);
            GL32.glDeleteSync(old);
        }
        waitedNs = System.nanoTime() - t0;
    }
}
