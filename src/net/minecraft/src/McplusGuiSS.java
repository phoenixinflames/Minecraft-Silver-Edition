package net.minecraft.src;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GLContext;

/**
 * mcplus: crisp menus at half-step GUI scales (1.5, 2.5, 3.5...). At those, one GUI pixel would be 3.5 screen
 * pixels, so letters drawn pixel by pixel come out uneven and thin. Instead the HUD and menus are drawn into a
 * buffer twice the window's size (one GUI pixel = exactly 7 buffer pixels) and shrunk back by plain pixel picking (sharp). The
 * world is copied in first by plain pixel doubling, so shrinking gives it back unchanged.
 */
public final class McplusGuiSS {
    private static int fbo;
    private static int colorRb;
    private static int depthRb;
    private static int width;
    private static int height;
    private static int displayW;
    private static int displayH;
    private static boolean active;
    private static boolean broken;

    private McplusGuiSS() {}

    /** Before the HUD and menus: switch to the big buffer when the GUI scale is a half step. */
    static void begin(Minecraft mc) {
        GL11.glViewport(0, 0, mc.displayWidth, mc.displayHeight);
        ScaledResolution sr = new ScaledResolution(mc.gameSettings, mc.displayWidth, mc.displayHeight);
        if (sr.mcplusScale() == sr.getScaleFactor() || broken || mc.displayWidth <= 0 || mc.displayHeight <= 0) {
            return;
        }
        if (!GLContext.getCapabilities().OpenGL30) {
            broken = true;
            return;
        }
        int w = mc.displayWidth * 2;
        int h = mc.displayHeight * 2;
        if (fbo == 0 || w != width || h != height) {
            free();
            int max = GL11.glGetInteger(GL30.GL_MAX_RENDERBUFFER_SIZE);
            if (w > max || h > max || !create(w, h)) {
                return;
            }
        }
        McplusMsaa.end(); // multisampled buffers can only be copied at the same size, so finish the world first
        displayW = mc.displayWidth;
        displayH = mc.displayHeight;
        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, 0);
        GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, fbo);
        GL30.glBlitFramebuffer(0, 0, displayW, displayH, 0, 0, w, h, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo);
        GL11.glViewport(0, 0, w, h);
        GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
        active = true;
    }

    /** After the HUD and menus: shrink them back onto the window. */
    static void end() {
        if (!active) {
            return;
        }
        active = false;
        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, fbo);
        GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, 0);
        // nearest, not smoothing: every GUI pixel stays sharp (3 or 4 screen pixels wide instead of a soft edge)
        GL30.glBlitFramebuffer(0, 0, width, height, 0, 0, displayW, displayH, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, 0);
        GL11.glViewport(0, 0, displayW, displayH);
    }

    /** A window-pixel size or position in the buffer being drawn to (for glViewport and glScissor in menus). */
    static int px(int v) {
        return active ? v * 2 : v;
    }

    static void viewport(int x, int y, int w, int h) {
        GL11.glViewport(px(x), px(y), px(w), px(h));
    }

    private static boolean create(int w, int h) {
        width = w;
        height = h;
        fbo = GL30.glGenFramebuffers();
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo);
        colorRb = GL30.glGenRenderbuffers();
        GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, colorRb);
        GL30.glRenderbufferStorage(GL30.GL_RENDERBUFFER, GL11.GL_RGBA8, w, h);
        GL30.glFramebufferRenderbuffer(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL30.GL_RENDERBUFFER, colorRb);
        depthRb = GL30.glGenRenderbuffers();
        GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, depthRb);
        GL30.glRenderbufferStorage(GL30.GL_RENDERBUFFER, GL30.GL_DEPTH24_STENCIL8, w, h);
        GL30.glFramebufferRenderbuffer(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_STENCIL_ATTACHMENT, GL30.GL_RENDERBUFFER, depthRb);
        GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, 0);
        int status = GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, 0);
        if (status != GL30.GL_FRAMEBUFFER_COMPLETE) {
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
}
