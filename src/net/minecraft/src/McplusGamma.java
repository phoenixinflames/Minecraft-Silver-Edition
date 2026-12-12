package net.minecraft.src;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GLContext;

/**
 * mcplus: screen gamma like the console editions' Gamma slider. The finished frame (world and menus) is copied
 * into a texture and drawn back through a small shader. Brighter lifts the mid tones and the blacks a little (washed
 * out, like LCE), with no extra colour; darker lowers the mid tones gently. At the middle setting nothing is done.
 */
public final class McplusGamma {
    private static int program;
    private static int texture;
    private static int texW;
    private static int texH;
    private static int uGamma;
    private static int uLift;
    private static boolean broken;

    private McplusGamma() {}

    /** The exponent for a slider value 0..1 (0.5 = none): 0 darkens (1.6), 1 brightens (0.57). */
    static float exponent(float v) {
        return v >= 0.5F ? 1.0F / (1.0F + (v - 0.5F) * 1.5F) : 1.0F + (0.5F - v) * 1.2F;
    }

    /** After the frame: apply the gamma to what is on screen. */
    static void apply(int w, int h) {
        float v = McplusOptions.screenGamma;
        if (Math.abs(v - 0.5F) < 0.01F || broken || w <= 0 || h <= 0) {
            return;
        }
        if (program == 0 && !create()) {
            return;
        }
        McplusShaders.begin();
        GL11.glViewport(0, 0, w, h);
        OpenGlHelper.setActiveTexture(OpenGlHelper.lightmapTexUnit);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
        GL11.glEnable(GL11.GL_TEXTURE_2D);

        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        if (w != texW || h != texH) {
            texW = w;
            texH = h;
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGB8, w, h, 0, GL11.GL_RGB, GL11.GL_UNSIGNED_BYTE, (java.nio.ByteBuffer) null);
        }
        GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, w, h);

        float g = exponent(v);
        GL20.glUseProgram(program);
        GL20.glUniform1f(uGamma, g);
        GL20.glUniform1f(uLift, v > 0.5F ? (v - 0.5F) * 0.3F : 0.0F); // up to 15% lift of the blacks
        McplusShaders.quad();
        GL20.glUseProgram(0);

        GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
        McplusShaders.end();
    }

    private static boolean create() {
        if (!GLContext.getCapabilities().OpenGL20) {
            return fail("Gamma needs OpenGL 2.0");
        }
        program = McplusShaders.program(McplusShaders.FULLSCREEN_VS,
            "uniform sampler2D tex; uniform float gamma; uniform float lift;\n"
            + "void main() {\n"
            + "  vec3 c = pow(texture2D(tex, gl_TexCoord[0].st).rgb, vec3(gamma));\n"
            + "  gl_FragColor = vec4(clamp(mix(c, vec3(1.0), lift), 0.0, 1.0), 1.0);\n"
            + "}", "Gamma");
        if (program == 0) {
            return fail("Gamma shader did not compile");
        }
        GL20.glUseProgram(program);
        GL20.glUniform1i(GL20.glGetUniformLocation(program, "tex"), 0);
        uGamma = GL20.glGetUniformLocation(program, "gamma");
        uLift = GL20.glGetUniformLocation(program, "lift");
        GL20.glUseProgram(0);
        texture = McplusShaders.texture();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
        texW = texH = 0;
        return true;
    }

    private static boolean fail(String why) {
        broken = true;
        Minecraft.getMinecraft().getLogAgent().logWarning(why + "; the Gamma setting does nothing");
        return false;
    }
}
