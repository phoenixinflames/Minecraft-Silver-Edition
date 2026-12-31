package net.minecraft.src;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GLContext;

/**
 * mcplus: antialiasing. Each frame is drawn into an off-screen multisampled framebuffer and then
 * resolved onto the window. Unlike a multisampled window this can be switched on, off or between
 * 2x/4x/8x at any time without restarting.
 */
public final class McplusMsaa {
    private static int fbo;
    private static int colorRb;
    private static int depthRb;
    private static int width;
    private static int height;
    private static int samples;
    private static int maxSamples = -1;
    private static boolean broken;
    private static boolean active;

    private McplusMsaa() {}

    /** Before the frame: draw into the multisampled buffer if antialiasing is on. */
    static void begin(int w, int h) {
        int want = McplusOptions.antialiasing;
        if (want <= 0 || broken || McplusShaderWorld.on() // (a pack has its own buffers)
            || w <= 0 || h <= 0) {
            if (fbo != 0) {
                free();
            }
            return;
        }
        if (maxSamples < 0) {
            maxSamples = GLContext.getCapabilities().OpenGL30 ? GL11.glGetInteger(GL30.GL_MAX_SAMPLES) : 0;
            if (maxSamples < 2) {
                broken = true;
                Minecraft.getMinecraft().getLogAgent().logWarning("Antialiasing is not supported by this graphics driver");
                return;
            }
        }
        want = Math.min(want, maxSamples);
        if (fbo == 0 || w != width || h != height || want != samples) {
            free();
            if (!create(w, h, want)) {
                return;
            }
        }
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo);
        active = true;
    }

    /** After the frame: resolve the samples onto the window. */
    static void end() {
        if (!active) {
            return;
        }
        active = false;
        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, fbo);
        GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, 0);
        GL30.glBlitFramebuffer(0, 0, width, height, 0, 0, width, height, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, 0);
    }

    private static boolean create(int w, int h, int n) {
        width = w;
        height = h;
        samples = n;
        fbo = GL30.glGenFramebuffers();
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo);
        colorRb = GL30.glGenRenderbuffers();
        GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, colorRb);
        GL30.glRenderbufferStorageMultisample(GL30.GL_RENDERBUFFER, n, GL11.GL_RGBA8, w, h);
        GL30.glFramebufferRenderbuffer(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL30.GL_RENDERBUFFER, colorRb);
        depthRb = GL30.glGenRenderbuffers();
        GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, depthRb);
        GL30.glRenderbufferStorageMultisample(GL30.GL_RENDERBUFFER, n, GL30.GL_DEPTH24_STENCIL8, w, h);
        GL30.glFramebufferRenderbuffer(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_STENCIL_ATTACHMENT, GL30.GL_RENDERBUFFER, depthRb);
        GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, 0);
        int status = GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, 0);
        if (status != GL30.GL_FRAMEBUFFER_COMPLETE) {
            Minecraft.getMinecraft().getLogAgent().logWarning("Antialiasing framebuffer incomplete (" + status + "), turning it off");
            free();
            broken = true;
            return false;
        }
        return true;
    }

    private static void free() {
        if (fbo != 0) {
            GL30.glDeleteFramebuffers(fbo);
            GL30.glDeleteRenderbuffers(colorRb);
            GL30.glDeleteRenderbuffers(depthRb);
        }
        fbo = 0;
        colorRb = 0;
        depthRb = 0;
    }

    /** The multisampled buffer being drawn into, or 0 (drawing to the window). */
    static int activeFbo() {
        return active ? fbo : 0;
    }

    /** Samples actually in use (0 when off), for the self-test. */
    static int activeSamples() {
        return fbo != 0 ? samples : 0;
    }
}
