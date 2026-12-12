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
    private static final int FRAMES = Integer.getInteger("mcplus.framesahead", 3);
    private static final GLSync[] FENCES = new GLSync[Math.max(1, FRAMES)];
    private static int next;
    private static Boolean supported;
    /** Time spent waiting in the last frame (ns), for the debug output. */
    static long waitedNs;

    private McplusFrameLimit() {}

    /** Right after the buffer swap. */
    static void afterSwap() {
        waitedNs = 0L;
        if (supported == null) {
            supported = GLContext.getCapabilities().OpenGL32 && FRAMES > 0;
        }
        if (!supported) {
            return;
        }
        FENCES[next] = GL32.glFenceSync(GL32.GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
        next = (next + 1) % FENCES.length;
        GLSync old = FENCES[next];
        if (old != null) {
            long t0 = System.nanoTime();
            GL32.glClientWaitSync(old, GL32.GL_SYNC_FLUSH_COMMANDS_BIT, 500000000L);
            GL32.glDeleteSync(old);
            FENCES[next] = null;
            waitedNs = System.nanoTime() - t0;
        }
    }
}
