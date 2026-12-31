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
 * fogged and the fog changed as you turned; against a sunset that showed as a hard line. Here the card draws no
 * distance fog at all (defer), and after the terrain, entities and water one pass over the screen works out each
 * pixel's real distance from the depth buffer and fades it into a fog colour that follows the sunset glow in the direction of that pixel (the same glow the sky has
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
    private static boolean broken;
    private static boolean haveSky;
    private static boolean haveSkyColor;
    private static int skyTex;
    private static float shownEdge;
    private static long lastEdgeNanos;
    private static int uUseSky;
    private static int uPx;
    private static final FloatBuffer MATRIX = BufferUtils.createFloatBuffer(16);

    private McplusSkyFog() {}

    /** Smooth fog for this frame: option on, a sky drawn, fog not OFF, and the graphics card can do it. */
    static boolean smooth(Minecraft mc) {
        return McplusOptions.skyFog && !broken && McplusShaderWorld.gameFog() && !McplusOptions.fogOff()
            && mc.theWorld != null && mc.displayWidth > 0 && mc.displayHeight > 0
            && !mc.gameSettings.anaglyph && !McplusIso.active;
    }

    /** The world is being drawn and the fog pass is still to come. */
    private static boolean deferring;
    /** This frame's fog, noted instead of drawn; none in water and lava or when blind (those stay as they are). */
    private static boolean noted;
    private static float start, end;

    static void beginWorld(Minecraft mc) {
        noted = false;
        deferring = smooth(mc) && (program != 0 || create());
    }

    /** EntityRenderer.setupFog has just set linear distance fog: take it over, so nothing is fogged until the pass. */
    static void defer() {
        if (deferring) {
            start = GL11.glGetFloat(GL11.GL_FOG_START);
            end = GL11.glGetFloat(GL11.GL_FOG_END);
            noted = true;
            GL11.glFogf(GL11.GL_FOG_START, 1.0E6F);
            GL11.glFogf(GL11.GL_FOG_END, 2.0E6F);
        }
    }

    static boolean deferred() {
        return deferring && noted;
    }

    /** Right after the sky and the clouds drawn before the terrain: remember the depth (what to leave alone). */
    static void captureSky(Minecraft mc) {
        haveSky = false;
        if (!smooth(mc) || (program == 0 && !create())) {
            return;
        }
        size(McplusShaderWorld.width(mc), McplusShaderWorld.height(mc));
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
        size(McplusShaderWorld.width(mc), McplusShaderWorld.height(mc));
        copyColor(skyTex);
        haveSkyColor = true;
    }

    /** The sunset's glow: strongest towards the sun on the horizon, fading all the way round and up, through purple where it meets the night's blue. */
    private static final String DUSK = "uniform vec3 sunDir; uniform vec3 upDir; uniform vec4 glow; uniform vec3 between;\n"
        + "vec4 dusk(vec3 dir) {\n"
        + "  float t = dot(dir, sunDir) * 0.5 + 0.5;\n"
        + "  float g = glow.a * t * t * pow(max(1.0 - abs(dot(dir, upDir)), 0.0), 1.5);\n"
        + "  return vec4(mix(between, glow.rgb, smoothstep(0.1, 0.85, g)), g);\n"
        + "}\n";
    private static int duskProgram, uDuskInv;
    private static final int[] DUSK_AT = new int[4], FOG_AT = new int[4];

    private static void places(int program, int[] at) {
        String[] names = {"sunDir", "upDir", "glow", "between"};
        for (int i = 0; i < 4; i++) {
            at[i] = GL20.glGetUniformLocation(program, names[i]);
        }
    }

    /** The glow's values into the program in use: mv the camera's matrix, sky what it glows over. */
    private static void duskValues(int[] at, float[] mv, float[] sunset, float strength, float sunX, float r, float g, float b) {
        GL20.glUniform3f(at[0], mv[0] * sunX, mv[1] * sunX, mv[2] * sunX); // view-space direction of world (sunX, 0, 0)
        GL20.glUniform3f(at[1], mv[4], mv[5], mv[6]);                      // and of world up
        if (sunset == null) {
            GL20.glUniform4f(at[2], 0.0F, 0.0F, 0.0F, 0.0F);
            return;
        }
        GL20.glUniform4f(at[2], sunset[0], sunset[1], sunset[2], sunset[3] * strength);
        GL20.glUniform3f(at[3], (sunset[0] + r) * 0.5F, (sunset[1] + g) * 0.35F, Math.max((sunset[2] + b) * 0.5F, sunset[0] * 0.5F));
    }

    private static float[] matrix(int which) {
        MATRIX.clear();
        GL11.glGetFloat(which, MATRIX);
        float[] m = new float[16];
        MATRIX.get(m);
        MATRIX.rewind();
        return m;
    }

    private static float sunSide(WorldClient world, float partial) {
        return MathHelper.sin(world.getCelestialAngleRadians(partial)) > 0.0F ? -1.0F : 1.0F;
    }

    /** Draws the sunset's glow on the sky in place of vanilla's fan of triangles (while the sky is drawn); false when that should do it. */
    static boolean dusk(Minecraft mc, float[] sunset, float partial) {
        if (!smooth(mc) || program == 0 && !create()) {
            return false;
        }
        float[] mv = matrix(GL11.GL_MODELVIEW_MATRIX);
        matrix(GL11.GL_PROJECTION_MATRIX);
        float[] inv = invert(MATRIX);
        if (inv == null) {
            return false;
        }
        if (mc.renderViewEntity.isInsideOfMaterial(Material.lava)) {
            return true; // nothing shines through
        }
        EntityRenderer er = mc.entityRenderer;
        McplusShaders.begin();
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glColorMask(true, true, true, false);
        GL20.glUseProgram(duskProgram);
        MATRIX.clear();
        MATRIX.put(inv).flip();
        GL20.glUniformMatrix4(uDuskInv, false, MATRIX);
        duskValues(DUSK_AT, mv, sunset, 1.0F, sunSide(mc.theWorld, partial), er.fogColorRed, er.fogColorGreen, er.fogColorBlue);
        McplusShaders.quad();
        GL20.glUseProgram(0);
        McplusShaders.end();
        McplusShaderWorld.resume();
        return true;
    }

    private static final float[] SKY = new float[3];
    private static World skyWorld;
    private static long skyNanos;

    /** A biome's sky colour (red, green, blue, 0-1); with Smooth Sky Transitions it glides to a new biome's over a few seconds. */
    static float[] biomeSky(World w, int rgb) {
        float[] c = {(rgb >> 16 & 0xFF) / 255.0F, (rgb >> 8 & 0xFF) / 255.0F, (rgb & 0xFF) / 255.0F};
        if (!w.isRemote || !McplusOptions.smoothSky) {
            return c;
        }
        long now = System.nanoTime();
        float k = w != skyWorld ? 1.0F : 1.0F - (float) Math.exp((skyNanos - now) / 2.5E9);
        skyWorld = w;
        skyNanos = now;
        for (int i = 0; i < 3; i++) {
            SKY[i] += (c[i] - SKY[i]) * k;
            c[i] = SKY[i];
        }
        return c;
    }

    private static boolean world(Minecraft mc) {
        return mc.theWorld.provider.isSurfaceWorld() && mc.gameSettings.renderDistance < 2;
    }

    /** After the terrain, entities and water: fade them by their real distance into the dusk-aware fog colour. */
    static void apply(Minecraft mc, float farPlane, float fogR, float fogG, float fogB, float partial) {
        boolean ours = deferred();
        deferring = false;
        if (!haveSky || !ours || end <= start) {
            haveSky = false;
            haveSkyColor = false;
            return; // in water or lava, or blind
        }
        haveSky = false;
        // the land fades into the sky's colours, but nearer fog (the Nether, the End, the void near bedrock) and
        // short render distances, which have no sky, use the plain fog colour
        boolean sky = haveSkyColor && world(mc);
        float open = sky ? Math.max(0.0F, Math.min(1.0F, (end / farPlane - 0.5F) / 0.4F)) : 0.0F;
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
        float[] mv = matrix(GL11.GL_MODELVIEW_MATRIX);
        copyColor(sceneTex);
        copyDepth(1);

        McplusShaders.begin();
        GL11.glColorMask(true, true, true, true);
        boolean ms = McplusShaderWorld.sampledFbo() != 0;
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
        // and by the land actually there: while far chunks are still arriving the fog pulls in to them, then
        // glides back out, so the last loaded water or land never stops half faded against the sky
        EntityLivingBase cam = mc.renderViewEntity;
        float found = cam == null || open <= 0.0F ? edge : Math.max(48.0F, mc.renderGlobal.mcplusLoadedEdge(cam.posX, cam.posZ));
        long now = System.nanoTime();
        float dt = lastEdgeNanos == 0L ? 1.0F : Math.min(1.0F, (now - lastEdgeNanos) / 1.0E9F);
        lastEdgeNanos = now;
        float want = Math.min(edge, found);
        if (shownEdge <= 0.0F || want < shownEdge) {
            shownEdge = want; // closer at once (no half-faded edge ever shows)
        } else {
            shownEdge = Math.min(want, shownEdge + Math.max(8.0F, (want - shownEdge) * 2.0F) * dt);
        }
        edge = shownEdge;
        GL20.glUniform2f(uRange2, start * edge / end, edge);
        float reach = McplusOptions.cloudChunks() * 16.0F; // the clouds' own fog (EntityRenderer.renderCloudsCheck)
        if (reach > farPlane && open > 0.0F) {
            GL20.glUniform2f(uCloudRange, reach * McplusOptions.fogStart(), reach);
        } else {
            GL20.glUniform2f(uCloudRange, start, end);
        }
        GL20.glUniform3f(uFog, fogR, fogG, fogB);
        duskValues(FOG_AT, mv, world(mc) ? sunset : null, open, sunSide(world, partial), fogR, fogG, fogB);
        GL20.glUniform1f(uUseSky, open);
        if (DEBUG && ++debugFrames % 400 == 0) {
            dump(skyTex, "skyfog-" + debugFrames / 400 + "-sky" + (haveSkyColor ? "" : "-none") + ".png");
            dump(sceneTex, "skyfog-" + debugFrames / 400 + "-scene.png");
        }
        haveSkyColor = false;
        GL20.glUniform2f(uPx, 1.0F / texW, 1.0F / texH);
        GL11.glColorMask(true, true, true, !McplusShaderWorld.drawing); // (alpha marks what glows)
        McplusShaders.quad();
        GL20.glUseProgram(0);

        bind(3, 0);
        bind(2, 0);
        bind(1, 0);
        bind(0, 0);
        McplusShaders.end();
        McplusShaderWorld.resume();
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
        int ms = McplusShaderWorld.sampledFbo();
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
        int ms = McplusShaderWorld.sampledFbo();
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
        int t = McplusShaders.texture();
        if (depth) {
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, GL11.GL_NONE);
        }
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
        return t;
    }

    private static boolean create() {
        if (!GLContext.getCapabilities().OpenGL30) {
            return fail("needs OpenGL 3.0");
        }
        program = McplusShaders.program(McplusShaders.FULLSCREEN_VS,
            "uniform sampler2D scene; uniform sampler2D depth; uniform sampler2D skyDepth; uniform sampler2D skyCol;\n"
            + "uniform float useSky; uniform vec2 px;\n"
            // A screen has only 256 steps of each colour, which show as bands in soft fades that slide when the view
            // turns: the sky is smoothed over the edges between two steps, and everything gets less than a step of grain.
            + "float grain(vec2 p) { return fract(52.9829189 * fract(dot(p, vec2(0.06711056, 0.00583715)))); }\n"
            + "vec4 out1(vec3 c) { return vec4(clamp(c + (grain(gl_FragCoord.xy) - 0.5) / 255.0, 0.0, 1.0), 1.0); }\n"
            + "vec3 soft(sampler2D t, vec2 uv) {\n"
            + "  vec3 c = texture2D(t, uv).rgb, sum = c;\n"
            + "  float a = grain(gl_FragCoord.yx + 17.0) * 6.2831853, n = 1.0;\n"
            + "  for (int i = 0; i < 4; i++) {\n"
            + "    float b = a + float(i) * 2.3999632;\n"
            + "    vec3 s = texture2D(t, uv + vec2(cos(b), sin(b)) * (float(i) + 0.5) * 7.0 * px).rgb;\n"
            + "    vec3 d = abs(s - c);\n"
            + "    if (max(d.r, max(d.g, d.b)) < 0.006) { sum += s; n += 1.0; }\n"
            + "  }\n"
            + "  return sum / n;\n"
            + "}\n"
            + "uniform mat4 invProj; uniform mat4 proj; uniform vec3 fogCol; uniform vec2 range2; uniform vec2 cloudRange;\n"
            + DUSK
            + "const float LOW = 0.06;\n" // below this height (about 3.4 degrees) the sky copy is not the real sky
            // The sky in direction dir. Near and under the horizon the sky copy shows vanilla's background and lower
            // sky plane, not the sky, so there it takes the sky a little above the horizon in the same compass
            // direction (a band that the far land and the empty space under the horizon both melt into).
            + "vec3 skyAt(vec3 dir, vec2 uv) {\n"
            + "  vec4 g = dusk(dir);\n"
            + "  vec3 guess = mix(fogCol, g.rgb, g.a);\n"
            + "  if (useSky <= 0.0) return guess;\n"
            + "  float e = dot(dir, upDir);\n"
            + "  if (e >= LOW) return mix(guess, soft(skyCol, uv), useSky);\n"
            + "  vec3 hz = dir - e * upDir;\n"
            + "  float l = length(hz);\n"
            + "  if (l < 0.001) return guess;\n"
            + "  vec3 s = hz / l * sqrt(1.0 - LOW * LOW) + upDir * LOW;\n"
            + "  vec4 c = proj * vec4(s * 100.0, 1.0);\n"
            + "  if (c.w <= 0.0) return guess;\n"
            + "  vec2 at = c.xy / c.w * 0.5 + 0.5, su = clamp(at, vec2(0.001), vec2(0.999)), off = abs(at - su);\n"
            // further down it turns into the plain fog and glow: all of the band's streaks would meet in one point
            // under the feet (seen where there is no ground: the void); the same where the band is off the screen
            + "  float band = smoothstep(-0.7, 0.0, e) * (1.0 - smoothstep(0.0, 0.4, max(off.x, off.y)));\n"
            + "  return mix(guess, soft(skyCol, su), useSky * band);\n"
            + "}\n"
            + "void main() {\n"
            + "  vec2 uv = gl_TexCoord[0].st;\n"
            + "  float d = texture2D(depth, uv).r;\n"
            + "  vec3 c = texture2D(scene, uv).rgb;\n"
            + "  vec4 v = invProj * vec4(uv * 2.0 - 1.0, d * 2.0 - 1.0, 1.0);\n"
            + "  vec3 p = v.xyz / v.w;\n"
            + "  vec3 dir = normalize(p);\n"
            + "  vec2 ours = range2;\n"
            + "  if (d >= texture2D(skyDepth, uv).r) {\n" // nothing drawn here since the sky and clouds
            + "    if (d < 1.0) ours = cloudRange;\n" // a cloud: fade it into the sky too
            + "    else {\n"
            + "    if (useSky < 0.5) discard;\n"
            + "    if (dot(dir, upDir) >= LOW) { gl_FragColor = out1(soft(scene, uv)); return; }\n" // real sky
            // empty space low down: the sky band, keeping the sun, moon and stars drawn on top since the copy
            + "    vec3 copy = texture2D(skyCol, uv).rgb;\n"
            + "    gl_FragColor = out1(skyAt(dir, uv) + max(c - copy, 0.0));\n"
            + "    return;\n"
            + "    }\n"
            + "  }\n"
            + "  float fr = clamp((length(p) - ours.x) / (ours.y - ours.x), 0.0, 1.0);\n" // the real distance
            + "  fr = max(fr, fr * fr * (3.0 - 2.0 * fr));\n" // eased, so the last stretch fades softly
            + "  if (fr <= 0.0) discard;\n"
            + "  vec3 o = mix(c, skyAt(dir, uv), fr);\n"
            + "  gl_FragColor = out1(o);\n"
            + "}", "Smooth fog");
        duskProgram = McplusShaders.program(McplusShaders.FULLSCREEN_VS, DUSK + "uniform mat4 invProj;\n"
            + "void main() {\n"
            + "  vec4 v = invProj * vec4(gl_TexCoord[0].st * 2.0 - 1.0, 1.0, 1.0);\n"
            + "  gl_FragColor = dusk(normalize(v.xyz / v.w));\n"
            + "}", "Sunset glow");
        if (program == 0 || duskProgram == 0) {
            program = 0;
            return fail("shader did not compile");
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
        places(program, FOG_AT);
        places(duskProgram, DUSK_AT);
        uDuskInv = GL20.glGetUniformLocation(duskProgram, "invProj");
        uUseSky = GL20.glGetUniformLocation(program, "useSky");
        uPx = GL20.glGetUniformLocation(program, "px");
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

    private static boolean fail(String why) {
        broken = true;
        Minecraft.getMinecraft().getLogAgent().logWarning("Fog Style Smooth " + why + "; using Classic fog");
        return false;
    }

    /** 4x4 inverse (column-major, as OpenGL gives it); null if it has none. */
    static float[] invert(FloatBuffer b) {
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
