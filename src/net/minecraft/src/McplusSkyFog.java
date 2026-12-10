package net.minecraft.src;

import java.nio.FloatBuffer;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GLContext;

/**
 * mcplus: Fog Style Smooth (option Sky & Effects > Fog Style; Classic is vanilla's fog).
 *
 * Vanilla fog fades everything towards one colour, and on most graphics cards it goes by the distance straight
 * ahead rather than the real distance, so at the sides of the screen the edge of the loaded chunks was only half
 * fogged; against a sunset that showed as a hard line. Here, after the terrain, entities and water, one pass over
 * the screen works out each pixel's real distance from the depth buffer, takes vanilla's fog back out and fades the
 * pixel into a fog colour that follows the sunset glow in the direction of that pixel (the same glow the sky has
 * there), so far land melts into the dusk sky. Pixels nothing was drawn on after the sky and the clouds below them
 * (depth unchanged since then) are left alone. With Smooth the fog colour itself no longer takes the glow from the
 * way you face (EntityRenderer.updateFogColor) and the sky's glow continues below the horizon (RenderGlobal).
 */
public final class McplusSkyFog {
    private static int program;
    private static int sceneTex;
    private static final int[] depthTex = new int[2];   // DEPTH_COMPONENT24, copied from the window's buffer
    private static final int[] depthMsTex = new int[2]; // DEPTH24_STENCIL8, blitted from the antialiasing buffer
    private static final int[] depthFbo = new int[2];
    private static int copyFbo;
    private static int texW;
    private static int texH;
    private static int uInvProj;
    private static int uProj;
    private static int uRange2;
    private static int uCloudRange;
    private static int uFog;
    private static int uRange;
    private static int uSun;
    private static int uUp;
    private static int uGlow;
    private static boolean broken;
    private static boolean haveSky;
    private static boolean haveSkyColor;
    private static int skyTex;
    private static int uUseSky;
    private static final FloatBuffer MATRIX = BufferUtils.createFloatBuffer(16);

    private McplusSkyFog() {}

    /** Smooth fog for this frame: option on, a sky drawn, fog not OFF, and the graphics card can do it. */
    static boolean smooth(Minecraft mc) {
        return McplusOptions.skyFog && !broken && McplusOptions.fog != 3 && mc.gameSettings.renderDistance < 2
            && mc.theWorld != null && mc.theWorld.provider.isSurfaceWorld() && mc.displayWidth > 0 && mc.displayHeight > 0
            && !mc.gameSettings.anaglyph;
    }

    /** Right after the sky and the clouds drawn before the terrain: remember the depth (what to leave alone). */
    static void captureSky(Minecraft mc) {
        haveSky = false;
        if (!smooth(mc) || (program == 0 && !create())) {
            return;
        }
        size(mc.displayWidth, mc.displayHeight);
        copyDepth(0);
        haveSky = true;
    }

    /**
     * In the sky drawing, after the sky and its sunset glow but before the sun, moon and stars: the colour each
     * direction's sky has, which far terrain fades into exactly (no line where the land ends, no stars through it).
     */
    static void captureSkyColor(Minecraft mc) {
        haveSkyColor = false;
        if (!smooth(mc) || (program == 0 && !create())) {
            return;
        }
        size(mc.displayWidth, mc.displayHeight);
        copyColor(skyTex);
        haveSkyColor = true;
    }

    /** After the terrain, entities and water: fade them by their real distance into the dusk-aware fog colour. */
    static void apply(Minecraft mc, float farPlane, float fogR, float fogG, float fogB, float partial) {
        if (!haveSky || !smooth(mc)) {
            return;
        }
        haveSky = false;
        if (GL11.glGetInteger(GL11.GL_FOG_MODE) != GL11.GL_LINEAR) {
            return; // water and lava use another kind of fog
        }
        float start = GL11.glGetFloat(GL11.GL_FOG_START);
        float end = GL11.glGetFloat(GL11.GL_FOG_END);
        if (end < farPlane * 0.9F || end <= start) {
            return; // blindness, void fog near bedrock: much nearer fog, leave it as it is
        }
        MATRIX.clear();
        GL11.glGetFloat(GL11.GL_PROJECTION_MATRIX, MATRIX);
        float[] projM = new float[16];
        MATRIX.get(projM);
        MATRIX.rewind();
        float[] inv = invert(MATRIX);
        if (inv == null) {
            return;
        }
        // the sunset glow: its colour and strength, and where it is (towards the sun on the horizon), in view space
        WorldClient world = mc.theWorld;
        float[] sunset = world.provider.calcSunriseSunsetColors(world.getCelestialAngle(partial), partial);
        float sunX = MathHelper.sin(world.getCelestialAngleRadians(partial)) > 0.0F ? -1.0F : 1.0F;
        MATRIX.clear();
        GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX, MATRIX);
        float[] mv = new float[16];
        MATRIX.get(mv);
        float rain = 1.0F - world.getRainStrength(partial) * 0.5F;
        int w = mc.displayWidth;
        int h = mc.displayHeight;
        copyColor(sceneTex);
        copyDepth(1);

        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glPushMatrix();
        GL11.glLoadIdentity();
        GL11.glOrtho(0, 1, 0, 1, -1, 1);
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glPushMatrix();
        GL11.glLoadIdentity();
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDepthMask(false);
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glDisable(GL11.GL_ALPHA_TEST);
        GL11.glDisable(GL11.GL_FOG);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glColorMask(true, true, true, true);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        boolean ms = McplusMsaa.activeFbo() != 0;
        bind(3, ms ? depthMsTex[0] : depthTex[0]);
        bind(2, ms ? depthMsTex[1] : depthTex[1]);
        bind(1, skyTex);
        bind(0, sceneTex);

        GL20.glUseProgram(program);
        MATRIX.clear();
        MATRIX.put(inv).flip();
        GL20.glUniformMatrix4(uInvProj, false, MATRIX);
        MATRIX.clear();
        MATRIX.put(projM).flip();
        GL20.glUniformMatrix4(uProj, false, MATRIX);
        // fully faded by the edge of the loaded land (the far plane reaches further, for the clouds)
        float edge = Math.min(end, mc.gameSettings.mcplusRenderChunks * 16.0F - 8.0F);
        GL20.glUniform2f(uRange2, start * edge / end, edge);
        float reach = McplusOptions.cloudDistance * 16.0F; // the clouds' own fog (EntityRenderer.renderCloudsCheck)
        if (reach > farPlane) {
            GL20.glUniform2f(uCloudRange, reach * McplusOptions.fogStart(), reach);
        } else {
            GL20.glUniform2f(uCloudRange, start, end);
        }
        GL20.glUniform3f(uFog, fogR, fogG, fogB);
        GL20.glUniform2f(uRange, start, end);
        GL20.glUniform3f(uSun, mv[0] * sunX, mv[1] * sunX, mv[2] * sunX); // view-space direction of world (sunX, 0, 0)
        GL20.glUniform3f(uUp, mv[4], mv[5], mv[6]);                      // and of world up
        GL20.glUniform1f(uUseSky, haveSkyColor ? 1.0F : 0.0F);
        if (DEBUG && ++debugFrames % 400 == 0) {
            dump(skyTex, "skyfog-" + debugFrames / 400 + "-sky" + (haveSkyColor ? "" : "-none") + ".png");
            dump(sceneTex, "skyfog-" + debugFrames / 400 + "-scene.png");
        }
        haveSkyColor = false;
        if (sunset != null) {
            GL20.glUniform4f(uGlow, sunset[0] * rain, sunset[1] * rain, sunset[2] * rain, sunset[3]);
        } else {
            GL20.glUniform4f(uGlow, 0.0F, 0.0F, 0.0F, 0.0F);
        }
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

        bind(3, 0);
        bind(2, 0);
        bind(1, 0);
        bind(0, 0);
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glPopMatrix();
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glPopMatrix();
        GL11.glPopAttrib();
    }

    private static final boolean DEBUG = Boolean.getBoolean("mcplus.debugskyfog");
    private static int debugFrames;

    /** -Dmcplus.debugskyfog=true: a texture to run/ as a picture. */
    private static void dump(int tex, String name) {
        java.nio.ByteBuffer b = BufferUtils.createByteBuffer(texW * texH * 4);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, tex);
        GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, b);
        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(texW, texH, java.awt.image.BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < texH; y++) {
            for (int x = 0; x < texW; x++) {
                int i = ((texH - 1 - y) * texW + x) * 4;
                img.setRGB(x, y, (b.get(i) & 255) << 16 | (b.get(i + 1) & 255) << 8 | b.get(i + 2) & 255);
            }
        }
        try {
            javax.imageio.ImageIO.write(img, "png", new java.io.File(Minecraft.getMinecraft().mcDataDir, name));
        } catch (java.io.IOException e) {
            e.printStackTrace();
        }
    }

    private static void bind(int unit, int tex) {
        GL13.glActiveTexture(GL13.GL_TEXTURE0 + unit);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, tex);
        if (unit == 0) {
            return;
        }
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
    }

    /** What has been drawn so far into a colour texture (resolving the antialiasing samples if on). */
    private static void copyColor(int tex) {
        int ms = McplusMsaa.activeFbo();
        if (ms != 0) {
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, copyFbo);
            GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, tex, 0);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, ms);
            GL30.glBlitFramebuffer(0, 0, texW, texH, 0, 0, texW, texH, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, ms);
        } else {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, tex);
            GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, texW, texH);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
        }
    }

    /** The depth buffer so far into depth texture i (0: after the sky, 1: after the water). */
    private static void copyDepth(int i) {
        int ms = McplusMsaa.activeFbo();
        if (ms != 0) {
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, depthFbo[i]);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, ms);
            GL30.glBlitFramebuffer(0, 0, texW, texH, 0, 0, texW, texH, GL11.GL_DEPTH_BUFFER_BIT, GL11.GL_NEAREST);
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, ms);
        } else {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, depthTex[i]);
            GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, texW, texH);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
        }
    }

    /** Textures the size of the window. */
    private static void size(int w, int h) {
        if (w == texW && h == texH) {
            return;
        }
        texW = w;
        texH = h;
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, skyTex);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, w, h, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (java.nio.ByteBuffer) null);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, sceneTex);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, w, h, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (java.nio.ByteBuffer) null);
        int prev = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
        for (int i = 0; i < 2; i++) {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, depthTex[i]);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL14.GL_DEPTH_COMPONENT24, w, h, 0, GL11.GL_DEPTH_COMPONENT, GL11.GL_UNSIGNED_INT, (java.nio.ByteBuffer) null);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, depthMsTex[i]);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_DEPTH24_STENCIL8, w, h, 0, GL30.GL_DEPTH_STENCIL, GL30.GL_UNSIGNED_INT_24_8, (java.nio.ByteBuffer) null);
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, depthFbo[i]);
            GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_STENCIL_ATTACHMENT, GL11.GL_TEXTURE_2D, depthMsTex[i], 0);
            GL11.glDrawBuffer(GL11.GL_NONE);
            GL11.glReadBuffer(GL11.GL_NONE);
        }
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, prev);
    }

    private static int texture(boolean depth) {
        int t = GL11.glGenTextures();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, t);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12_CLAMP);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12_CLAMP);
        if (depth) {
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, GL11.GL_NONE);
        }
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
        return t;
    }

    private static final int GL12_CLAMP = 0x812F; // GL_CLAMP_TO_EDGE

    private static boolean create() {
        if (!GLContext.getCapabilities().OpenGL30) {
            return fail("needs OpenGL 3.0");
        }
        int vs = shader(GL20.GL_VERTEX_SHADER,
            "void main() { gl_TexCoord[0] = gl_MultiTexCoord0; gl_Position = gl_ModelViewProjectionMatrix * gl_Vertex; }");
        int fs = shader(GL20.GL_FRAGMENT_SHADER,
            "uniform sampler2D scene; uniform sampler2D depth; uniform sampler2D skyDepth; uniform sampler2D skyCol;\n"
            + "uniform float useSky;\n"
            + "uniform mat4 invProj; uniform mat4 proj; uniform vec3 fogCol; uniform vec2 range; uniform vec2 range2; uniform vec2 cloudRange;\n"
            + "uniform vec3 sunDir; uniform vec3 upDir; uniform vec4 glow;\n"
            + "const float LOW = 0.06;\n" // below this height (about 3.4 degrees) the sky copy is not the real sky
            // The sky in direction dir. Near and under the horizon the sky copy shows vanilla's background and lower
            // sky plane, not the sky, so there it takes the sky a little above the horizon in the same compass
            // direction (a band that the far land and the empty space under the horizon both melt into).
            + "vec3 skyAt(vec3 dir, vec2 uv) {\n"
            + "  float h = clamp(dot(dir, sunDir), 0.0, 1.0);\n"
            + "  float g = glow.a * h * h * (3.0 - 2.0 * h) * clamp(1.0 - abs(dot(dir, upDir)) * 2.5, 0.0, 1.0);\n"
            + "  vec3 guess = mix(fogCol, glow.rgb, g);\n"
            + "  if (useSky < 0.5) return guess;\n"
            + "  float e = dot(dir, upDir);\n"
            + "  if (e >= LOW) return texture2D(skyCol, uv).rgb;\n"
            + "  vec3 hz = dir - e * upDir;\n"
            + "  float l = length(hz);\n"
            + "  if (l < 0.001) return guess;\n"
            + "  vec3 s = hz / l * sqrt(1.0 - LOW * LOW) + upDir * LOW;\n"
            + "  vec4 c = proj * vec4(s * 100.0, 1.0);\n"
            + "  if (c.w <= 0.0) return guess;\n"
            + "  vec2 su = clamp(c.xy / c.w * 0.5 + 0.5, vec2(0.001), vec2(0.999));\n"
            + "  return texture2D(skyCol, su).rgb;\n"
            + "}\n"
            + "void main() {\n"
            + "  vec2 uv = gl_TexCoord[0].st;\n"
            + "  float d = texture2D(depth, uv).r;\n"
            + "  vec3 c = texture2D(scene, uv).rgb;\n"
            + "  vec4 v = invProj * vec4(uv * 2.0 - 1.0, d * 2.0 - 1.0, 1.0);\n"
            + "  vec3 p = v.xyz / v.w;\n"
            + "  vec3 dir = normalize(p);\n"
            + "  vec2 vr = range;\n" // vanilla's fog on this pixel
            + "  vec2 ours = range2;\n"
            + "  if (d >= texture2D(skyDepth, uv).r) {\n" // nothing drawn here since the sky and clouds
            + "    if (d < 1.0) { vr = cloudRange; ours = cloudRange; }\n" // a cloud: fade it into the sky too
            + "    else {\n"
            + "    if (useSky < 0.5 || dot(dir, upDir) >= LOW) discard;\n" // real sky
            // empty space low down: the sky band, keeping the sun, moon and stars drawn on top since the copy
            + "    vec3 copy = texture2D(skyCol, uv).rgb;\n"
            + "    gl_FragColor = vec4(clamp(skyAt(dir, uv) + max(c - copy, 0.0), 0.0, 1.0), 1.0);\n"
            + "    return;\n"
            + "    }\n"
            + "  }\n"
            + "  float fp = clamp((-p.z - vr.x) / (vr.y - vr.x), 0.0, 1.0);\n" // vanilla's fog (distance ahead)
            + "  float fr = clamp((length(p) - ours.x) / (ours.y - ours.x), 0.0, 1.0);\n" // the real distance
            + "  fr = fr * fr * (3.0 - 2.0 * fr);\n" // eased, so the last stretch fades softly
            + "  fr = max(fr, fp);\n"
            + "  if (fr <= 0.0) discard;\n"
            + "  float k = fp < 0.999 ? (1.0 - fr) / (1.0 - fp) : 0.0;\n"
            + "  vec3 o = (c - fp * fogCol) * k + skyAt(dir, uv) * fr;\n"
            + "  gl_FragColor = vec4(clamp(o, 0.0, 1.0), 1.0);\n"
            + "}");
        if (vs == 0 || fs == 0) {
            return fail("shader did not compile");
        }
        program = GL20.glCreateProgram();
        GL20.glAttachShader(program, vs);
        GL20.glAttachShader(program, fs);
        GL20.glLinkProgram(program);
        if (GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) == GL11.GL_FALSE) {
            GL20.glDeleteProgram(program);
            program = 0;
            return fail("shader did not link");
        }
        GL20.glUseProgram(program);
        GL20.glUniform1i(GL20.glGetUniformLocation(program, "scene"), 0);
        GL20.glUniform1i(GL20.glGetUniformLocation(program, "depth"), 2);
        GL20.glUniform1i(GL20.glGetUniformLocation(program, "skyCol"), 1);
        GL20.glUniform1i(GL20.glGetUniformLocation(program, "skyDepth"), 3);
        uInvProj = GL20.glGetUniformLocation(program, "invProj");
        uProj = GL20.glGetUniformLocation(program, "proj");
        uRange2 = GL20.glGetUniformLocation(program, "range2");
        uCloudRange = GL20.glGetUniformLocation(program, "cloudRange");
        uFog = GL20.glGetUniformLocation(program, "fogCol");
        uRange = GL20.glGetUniformLocation(program, "range");
        uSun = GL20.glGetUniformLocation(program, "sunDir");
        uUp = GL20.glGetUniformLocation(program, "upDir");
        uGlow = GL20.glGetUniformLocation(program, "glow");
        uUseSky = GL20.glGetUniformLocation(program, "useSky");
        GL20.glUseProgram(0);
        sceneTex = texture(false);
        skyTex = texture(false);
        copyFbo = GL30.glGenFramebuffers();
        for (int i = 0; i < 2; i++) {
            depthTex[i] = texture(true);
            depthMsTex[i] = texture(true);
            depthFbo[i] = GL30.glGenFramebuffers();
        }
        texW = texH = 0;
        return true;
    }

    private static int shader(int type, String src) {
        int s = GL20.glCreateShader(type);
        GL20.glShaderSource(s, src);
        GL20.glCompileShader(s);
        if (GL20.glGetShaderi(s, GL20.GL_COMPILE_STATUS) == GL11.GL_FALSE) {
            Minecraft.getMinecraft().getLogAgent().logWarning("Smooth fog shader: " + GL20.glGetShaderInfoLog(s, 1000));
            GL20.glDeleteShader(s);
            return 0;
        }
        return s;
    }

    private static boolean fail(String why) {
        broken = true;
        Minecraft.getMinecraft().getLogAgent().logWarning("Fog Style Smooth " + why + "; using Classic fog");
        return false;
    }

    /** 4x4 inverse (column-major, as OpenGL gives it); null if it has none. */
    private static float[] invert(FloatBuffer b) {
        double[] m = new double[16];
        for (int i = 0; i < 16; i++) {
            m[i] = b.get(i);
        }
        double[] inv = new double[16];
        inv[0] = m[5] * m[10] * m[15] - m[5] * m[11] * m[14] - m[9] * m[6] * m[15] + m[9] * m[7] * m[14] + m[13] * m[6] * m[11] - m[13] * m[7] * m[10];
        inv[4] = -m[4] * m[10] * m[15] + m[4] * m[11] * m[14] + m[8] * m[6] * m[15] - m[8] * m[7] * m[14] - m[12] * m[6] * m[11] + m[12] * m[7] * m[10];
        inv[8] = m[4] * m[9] * m[15] - m[4] * m[11] * m[13] - m[8] * m[5] * m[15] + m[8] * m[7] * m[13] + m[12] * m[5] * m[11] - m[12] * m[7] * m[9];
        inv[12] = -m[4] * m[9] * m[14] + m[4] * m[10] * m[13] + m[8] * m[5] * m[14] - m[8] * m[6] * m[13] - m[12] * m[5] * m[10] + m[12] * m[6] * m[9];
        inv[1] = -m[1] * m[10] * m[15] + m[1] * m[11] * m[14] + m[9] * m[2] * m[15] - m[9] * m[3] * m[14] - m[13] * m[2] * m[11] + m[13] * m[3] * m[10];
        inv[5] = m[0] * m[10] * m[15] - m[0] * m[11] * m[14] - m[8] * m[2] * m[15] + m[8] * m[3] * m[14] + m[12] * m[2] * m[11] - m[12] * m[3] * m[10];
        inv[9] = -m[0] * m[9] * m[15] + m[0] * m[11] * m[13] + m[8] * m[1] * m[15] - m[8] * m[3] * m[13] - m[12] * m[1] * m[11] + m[12] * m[3] * m[9];
        inv[13] = m[0] * m[9] * m[14] - m[0] * m[10] * m[13] - m[8] * m[1] * m[14] + m[8] * m[2] * m[13] + m[12] * m[1] * m[10] - m[12] * m[2] * m[9];
        inv[2] = m[1] * m[6] * m[15] - m[1] * m[7] * m[14] - m[5] * m[2] * m[15] + m[5] * m[3] * m[14] + m[13] * m[2] * m[7] - m[13] * m[3] * m[6];
        inv[6] = -m[0] * m[6] * m[15] + m[0] * m[7] * m[14] + m[4] * m[2] * m[15] - m[4] * m[3] * m[14] - m[12] * m[2] * m[7] + m[12] * m[3] * m[6];
        inv[10] = m[0] * m[5] * m[15] - m[0] * m[7] * m[13] - m[4] * m[1] * m[15] + m[4] * m[3] * m[13] + m[12] * m[1] * m[7] - m[12] * m[3] * m[5];
        inv[14] = -m[0] * m[5] * m[14] + m[0] * m[6] * m[13] + m[4] * m[1] * m[14] - m[4] * m[2] * m[13] - m[12] * m[1] * m[6] + m[12] * m[2] * m[5];
        inv[3] = -m[1] * m[6] * m[11] + m[1] * m[7] * m[10] + m[5] * m[2] * m[11] - m[5] * m[3] * m[10] - m[9] * m[2] * m[7] + m[9] * m[3] * m[6];
        inv[7] = m[0] * m[6] * m[11] - m[0] * m[7] * m[10] - m[4] * m[2] * m[11] + m[4] * m[3] * m[10] + m[8] * m[2] * m[7] - m[8] * m[3] * m[6];
        inv[11] = -m[0] * m[5] * m[11] + m[0] * m[7] * m[9] + m[4] * m[1] * m[11] - m[4] * m[3] * m[9] - m[8] * m[1] * m[7] + m[8] * m[3] * m[5];
        inv[15] = m[0] * m[5] * m[10] - m[0] * m[6] * m[9] - m[4] * m[1] * m[10] + m[4] * m[2] * m[9] + m[8] * m[1] * m[6] - m[8] * m[2] * m[5];
        double det = m[0] * inv[0] + m[1] * inv[4] + m[2] * inv[8] + m[3] * inv[12];
        if (Math.abs(det) < 1e-12) {
            return null;
        }
        float[] out = new float[16];
        for (int i = 0; i < 16; i++) {
            out[i] = (float) (inv[i] / det);
        }
        return out;
    }
}
