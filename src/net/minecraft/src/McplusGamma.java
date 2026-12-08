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
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glPushMatrix();
        GL11.glLoadIdentity();
        GL11.glOrtho(0, 1, 0, 1, -1, 1);
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glPushMatrix();
        GL11.glLoadIdentity();
        GL11.glViewport(0, 0, w, h);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glDisable(GL11.GL_ALPHA_TEST);
        GL11.glDisable(GL11.GL_FOG);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glDepthMask(false);
        OpenGlHelper.setActiveTexture(OpenGlHelper.lightmapTexUnit);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);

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
        GL11.glBegin(GL11.GL_QUADS);
        GL11.glTexCoord2f(0, 0);
        GL11.glVertex2f(0, 0);
        GL11.glTexCoord2f(1, 0);
        GL11.glVertex2f(1, 0);
        GL11.glTexCoord2f(1, 1);
        GL11.glVertex2f(1, 1);
        GL11.glTexCoord2f(0, 1);
        GL11.glVertex2f(0, 1);
        GL11.glEnd();
        GL20.glUseProgram(0);

        GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glPopMatrix();
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glPopMatrix();
        GL11.glPopAttrib();
    }

    private static boolean create() {
        if (!GLContext.getCapabilities().OpenGL20) {
            return fail("Gamma needs OpenGL 2.0");
        }
        int vs = shader(GL20.GL_VERTEX_SHADER,
            "void main() { gl_TexCoord[0] = gl_MultiTexCoord0; gl_Position = gl_ModelViewProjectionMatrix * gl_Vertex; }");
        int fs = shader(GL20.GL_FRAGMENT_SHADER,
            "uniform sampler2D tex; uniform float gamma; uniform float lift;\n"
            + "void main() {\n"
            + "  vec3 c = pow(texture2D(tex, gl_TexCoord[0].st).rgb, vec3(gamma));\n"
            + "  gl_FragColor = vec4(clamp(mix(c, vec3(1.0), lift), 0.0, 1.0), 1.0);\n"
            + "}");
        if (vs == 0 || fs == 0) {
            return fail("Gamma shader did not compile");
        }
        program = GL20.glCreateProgram();
        GL20.glAttachShader(program, vs);
        GL20.glAttachShader(program, fs);
        GL20.glLinkProgram(program);
        if (GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) == GL11.GL_FALSE) {
            GL20.glDeleteProgram(program);
            program = 0;
            return fail("Gamma shader did not link");
        }
        GL20.glUseProgram(program);
        GL20.glUniform1i(GL20.glGetUniformLocation(program, "tex"), 0);
        uGamma = GL20.glGetUniformLocation(program, "gamma");
        uLift = GL20.glGetUniformLocation(program, "lift");
        GL20.glUseProgram(0);
        texture = GL11.glGenTextures();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL11.GL_CLAMP);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL11.GL_CLAMP);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
        texW = texH = 0;
        return true;
    }

    private static int shader(int type, String src) {
        int s = GL20.glCreateShader(type);
        GL20.glShaderSource(s, src);
        GL20.glCompileShader(s);
        if (GL20.glGetShaderi(s, GL20.GL_COMPILE_STATUS) == GL11.GL_FALSE) {
            Minecraft.getMinecraft().getLogAgent().logWarning("Gamma shader: " + GL20.glGetShaderInfoLog(s, 1000));
            GL20.glDeleteShader(s);
            return 0;
        }
        return s;
    }

    private static boolean fail(String why) {
        broken = true;
        Minecraft.getMinecraft().getLogAgent().logWarning(why + "; the Gamma setting does nothing");
        return false;
    }
}
