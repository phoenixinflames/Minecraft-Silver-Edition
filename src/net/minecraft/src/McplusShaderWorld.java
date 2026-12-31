package net.minecraft.src;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import javax.imageio.ImageIO;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.ARBDepthClamp;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL31;
import org.lwjgl.opengl.GLContext;

/**
 * mcplus: draws the world with a shader pack (McplusShaderPack). EntityRenderer.renderWorld calls the steps:
 * begin, camera (the shadow map, then the pack's own picture buffers instead of the window), use(...) before each kind
 * of thing, solidsDone (the hand and the deferred passes), finish (composite and final passes onto the window).
 *
 * What keeps it quick: only the buffers, copies and passes the pack really uses exist; buffers are swapped, never
 * copied; a program's values are set once a frame; the shadow map is drawn at most 60 times a second (between, the pack
 * is told where the map was made from, so shadows still sit exactly right), with only the faces that look at the light
 * and without sections that lie under the ground all round.
 */
final class McplusShaderWorld {
    private static McplusShaderPack pack;
    /** The name asked for when pack was loaded or failed to; null = look again. */
    private static String loaded;
    /** True between begin and finish. */
    static boolean drawing;
    /** The shadow map is being drawn. */
    static boolean inShadow;
    /** For the options screen: why the last pack didn't load, or how many of its programs didn't. */
    static String problem = "";

    private static int w, h, frame;
    private static int current = -1;
    private static McplusShaderPack.Program bound;
    private static int boundFbo;

    private McplusShaderWorld() {}

    /** A pack is loaded: chunks carry what shaders need, and features shaders replace are off. */
    static boolean on() {
        return pack != null;
    }

    static McplusShaderPack pack() {
        return pack;
    }

    /** Shaders on or off (the K key and the Shaders button). */
    static void toggle() {
        if (McplusOptions.shaderPack.isEmpty()) {
            McplusOptions.shaderPack = McplusOptions.shaderChoice;
        } else {
            McplusOptions.shaderChoice = McplusOptions.shaderPack;
            McplusOptions.shaderPack = "";
        }
        changed();
        McplusOptions.save();
    }

    /** The pack to use; shaders stay on or off. */
    static void choose(String name) {
        McplusOptions.shaderChoice = name;
        if (!McplusOptions.shaderPack.isEmpty()) {
            McplusOptions.shaderPack = name;
        }
    }

    /** The world has the game's own sky and distance fog: no pack is on, or Silver Shaders. */
    static boolean gameFog() {
        return pack == null || pack.ours;
    }

    /** Land drawn next is this far into its fade (McplusChunkFade); solid blocks blend by it (their alpha marks what glows). */
    static void fade(float a) {
        if (drawing && !inShadow && bound != null) {
            GL14.glBlendColor(0.0F, 0.0F, 0.0F, a);
            if (bound.fade >= 0) {
                GL20.glUniform1f(bound.fade, a);
            }
        }
    }

    /** Solid blocks blend by fade() from here on, only into the picture. */
    static void fadeBlend() {
        GL11.glBlendFunc(GL11.GL_CONSTANT_ALPHA, GL11.GL_ONE_MINUS_CONSTANT_ALPHA);
        if (motion) {
            GL30.glDisablei(GL11.GL_BLEND, 1);
        }
    }

    static boolean drawing() {
        return drawing;
    }

    /** The multisampled buffer the world is being drawn into, or 0. */
    static int sampledFbo() {
        return drawing ? sampled[0] : McplusMsaa.activeFbo();
    }

    /** The size of the picture the world is being drawn into. */
    static int width(Minecraft mc) {
        return drawing ? w : mc.displayWidth;
    }

    static int height(Minecraft mc) {
        return drawing ? h : mc.displayHeight;
    }

    /** Where the program in use wants the number of dynamic lights, or -1. */
    static int lightCount() {
        return drawing && !inShadow && bound != null ? bound.lightCount : -1;
    }

    /** How strong coloured light's colours are: Silver Shaders have their own setting. */
    static float colourIntensity() {
        return drawing ? VALUES.get("silverIntensity")[0] : McplusOptions.colourIntensity;
    }

    /** What is drawn next with the game's own shape and picture (mobs, items, the hand) is a light itself, or not. */
    static void glow(boolean on) {
        if (drawing) {
            float[] t = McplusColorLight.shown;
            GL20.glVertexAttrib4f(McplusChunkVbo.TINT, t[0], t[1], t[2], on ? 2.0F : 1.0F);
        }
    }

    /** A mob's glowing eyes come next, added to what is there. */
    static void eyes() {
        if (drawing && !inShadow) {
            use(McplusShaderPack.EYES);
            if (gameFog()) {
                GL14.glBlendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ZERO, GL11.GL_ONE_MINUS_SRC_ALPHA); // (alpha marks what glows)
            }
        }
    }

    private static int beforeFlames;

    /** The flames over the screen of one who burns: added to the picture and marked for bloom, in lava more in its colour. */
    static boolean flamesOverlay(boolean inLava) {
        if (!drawing || inShadow || !gameFog()) {
            return false;
        }
        beforeFlames = current;
        use(McplusShaderPack.EYES);
        GL14.glBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glColor4f(1.0F, inLava ? 0.6F : 0.85F, inLava ? 0.25F : 0.6F, inLava ? 0.4F : 0.75F);
        return true;
    }

    static void flamesOverlayDone() {
        use(beforeFlames);
    }

    /** How the shine on enchanted things is added to them. */
    static void glintBlend() {
        if (drawing && !inShadow && gameFog()) {
            GL14.glBlendFuncSeparate(GL11.GL_SRC_COLOR, GL11.GL_ONE, GL11.GL_ZERO, GL11.GL_ONE_MINUS_SRC_ALPHA); // (alpha marks what glows)
        } else {
            GL11.glBlendFunc(GL11.GL_SRC_COLOR, GL11.GL_ONE);
        }
    }

    /** Ray Traced Lights are on, with this setting of theirs. */
    static boolean rays(String setting) {
        return drawing && gameFog() && pack != null && pack.samplers.contains("silverBlocks") && pack.options.get(setting).value.equals("true");
    }

    /** Silver Shaders' Natural Water Colour, 0-1. */
    static float naturalWater() {
        return pack == null ? 0.0F : pack.number("naturalWater", 0.0F) / 100.0F;
    }

    /** How green and murky swamps' water is, 0-1. */
    static float swampWater() {
        return pack == null ? 0.0F : pack.number("swampWater", 100.0F) / 100.0F;
    }

    /** Silver Shaders draw the world: held light falls off their way. */
    static boolean softHeld() {
        return drawing && gameFog();
    }

    /** The clock the shine of enchantments moves by: slower with Silver Shaders, where it is much brighter and so looked hurried. */
    static float glintSpeed() {
        return drawing && gameFog() ? 0.4F : 1.0F;
    }

    /** How far the shine on an item has moved, once round in this many milliseconds. */
    static float glintTurn(int ms) {
        long round = (long) (ms / glintSpeed());
        return Minecraft.getSystemTime() % round / (float) round * 8.0F;
    }

    /** Nether portals are there: marks them for bloom (draw: draws what is see-through once more; only alpha is written, only portals come through). */
    static void portals(Runnable draw) {
        mark(1, McplusShaderPack.WATER);
        GL11.glColorMask(false, false, false, true);
        GL11.glBlendFunc(GL11.GL_ONE, GL11.GL_ZERO);
        draw.run();
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glColorMask(true, true, true, false);
        mark(0, McplusShaderPack.WATER);
    }

    /** What blocks and lamps are round the camera is needed: for Ray Traced Lights, or for Silver Shaders' light fog and dust without them. */
    private static boolean blocks() {
        return pack != null && (pack.samplers.contains("silverBlocks") || pack.number("lightDust", 0.0F) > 0.0F || pack.number("lightFog", 0.0F) > 0.0F
            || pack.number("netherHaze", 0.0F) > 0.0F && Minecraft.getMinecraft().theWorld != null && Minecraft.getMinecraft().theWorld.provider.dimensionId == -1);
    }

    /** Lamps are traced this frame. */
    static boolean traces() {
        return drawing && !inShadow && !McplusIso.active && McplusCastLight.lampCount > 0 && pack.samplers.contains("silverBlocks");
    }

    static float rayDistance() {
        return pack.number("rayDistance", 48.0F);
    }

    /** Before the land: how far away the near blocks are, so that rays are followed for what is seen only, not for what is behind it. */
    static void near(Runnable draw) {
        softTex = 0;
        boolean half = sampled[0] == 0; // (with MSAA there is no depth to read yet)
        int sw = half ? Math.max(1, w / 2) : w, sh = half ? Math.max(1, h / 2) : h;
        boolean soft = pack.number("lampSoft", 0.0F) > 0.0F && McplusShaderFx.softReady(sw, sh, 0);
        if (soft) {
            // Lamp Shadow Softness: the lamps' light at each pixel into a picture of its own, evened out there, for the land to look up
            mark(2, McplusShaderPack.TERRAIN);
            McplusShaderFx.softBegin(true);
            GL11.glViewport(0, 0, sw, sh);
            GL11.glColorMask(false, false, false, false);
            draw.run();
            GL11.glColorMask(true, true, true, true);
            mark(half ? 4 : 3, McplusShaderPack.TERRAIN);
            GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_DEPTH_BUFFER_BIT);
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            GL11.glDisable(GL11.GL_BLEND);
            GL11.glDepthMask(false);
            GL11.glDepthFunc(GL11.GL_EQUAL);
            draw.run();
            GL11.glPopAttrib();
            GL20.glUseProgram(0);
            McplusShaders.begin();
            softTex = McplusShaderFx.even(sw, sh, half);
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, boundFbo);
            McplusShaders.end();
            GL11.glViewport(0, 0, w, h);
            bind(DEPTH2, softTex);
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
        }
        mark(2, McplusShaderPack.TERRAIN);
        GL11.glColorMask(false, false, false, false);
        draw.run();
        GL11.glColorMask(true, true, true, true);
        if (soft && half) {
            GL20.glUseProgram(0);
            McplusShaders.begin();
            softTex = McplusShaderFx.spread(depth[0], w, h, times(VALUES.get("gbufferModelViewInverse"), VALUES.get("gbufferProjectionInverse")), VALUES.get("silverCamera"));
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, boundFbo);
            McplusShaders.end();
            GL11.glViewport(0, 0, w, h);
            bind(DEPTH2, softTex);
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
        }
        mark(0, McplusShaderPack.TERRAIN);
    }

    private static int softTex;

    private static void mark(int on, int kind) {
        set("silverMark", on);
        if (bound != null) {
            bound.stamp = -1;
        }
        bound = null;
        use(kind);
    }

    /** Flame particles come next, in a batch of their own so they can glow; or are done. */
    static void flames(boolean on) {
        if (!drawing || !gameFog()) {
            return;
        }
        glow(on);
        GL11.glColorMask(true, true, true, on || alphaOn);
        if (on) {
            GL14.glBlendFuncSeparate(GL11.GL_ONE, GL11.GL_ZERO, GL11.GL_ZERO, GL11.GL_ONE_MINUS_SRC_ALPHA);
        }
    }

    static void eyesDone() {
        if (current == McplusShaderPack.EYES && !inShadow) {
            use(McplusShaderPack.ENTITIES);
        }
    }

    private static int cloudTex;

    /** Where the clouds are, as RenderGlobal draws them, for their shadows. */
    private static void clouds(Minecraft mc, float partial, double x, double y, double z) {
        cloudTex = 0;
        if (!pack.samplers.contains("silverClouds")) {
            return;
        }
        if (!mc.gameSettings.shouldRenderClouds() || McplusIso.active || !mc.theWorld.provider.isSurfaceWorld()) {
            set("silverCloud", 0, 0, 0, 0);
            return;
        }
        boolean fancy = McplusOptions.clouds == 0;
        double cell = fancy ? 12.0 : 8.0, drift = ((double) mc.renderGlobal.cloudTickCounter + partial) * 0.03F;
        set("silverCloud", mod((x + drift) / cell, 256.0), mod(z / cell + (fancy ? 0.33 : 0.0), 256.0), mc.theWorld.provider.getCloudHeight() + 0.33 - y, cell);
        mc.getTextureManager().bindTexture(RenderGlobal.locationCloudsPng);
        cloudTex = mc.getTextureManager().getTexture(RenderGlobal.locationCloudsPng).getGlTextureId();
    }

    /** This frame's dynamic lights, from the camera (once they are known, before the land is drawn). */
    static void lights(Minecraft mc, float partial) {
        if (!drawing) {
            return;
        }
        if (pack.samplers.contains("silverBlocks")) {
            McplusCastLight.mobs(mc, partial, camX, camY, camZ, rays("MOB_RAYS"), rayDistance(), VALUES.get("silverMobs"), VALUES.get("silverMobBoxes"), VALUES.get("silverMobTurns"));
        }
        float[] at = VALUES.get("silverLights"), colour = VALUES.get("silverLightColours"), l = McplusDynamicLight.lights;
        for (int i = 0; i < McplusDynamicLight.count; i++) {
            at[i * 4] = (float) (l[i * 7] - camX);
            at[i * 4 + 1] = (float) (l[i * 7 + 1] - camY);
            at[i * 4 + 2] = (float) (l[i * 7 + 2] - camZ);
            at[i * 4 + 3] = l[i * 7 + 3];
            System.arraycopy(l, i * 7 + 4, colour, i * 3, 3);
        }
        if (McplusDynamicLight.count < 16) {
            at[McplusDynamicLight.count * 4 + 3] = 0.0F; // the end, for cast.glsl
        }
    }

    /** Night Window Rays: how strong, 0 by day. */
    private static float windowRays(World world, float partial) {
        return !rays("CAST_LIGHT") || McplusIso.active || world.provider.hasNoSky ? 0.0F : pack.number("windowLight", 0.0F) / 100.0F * Math.max(0.0F, Math.min(1.0F, 1.0F - (world.getSunBrightness(partial) - 0.2F) / 0.35F));
    }

    /** Global Illumination: keeps up with the lamps and the sun (their strength as light, the sun golden while it is low, as in world.fsh). */
    private static void bounce(World world, double x, double y, double z, float[] sun, float day, float partial) {
        McplusBounce.windows = windowRays(world, partial) > 0.0F;
        boolean want = rays("CAST_LIGHT") && !McplusIso.active && (pack.number("globalLight", 0.0F) > 0.0F || pack.number("windowLight", 0.0F) > 0.0F);
        if (want != McplusBounce.on) {
            McplusBounce.on = want;
            McplusCastLight.again();
        }
        if (!want) {
            return;
        }
        float up = sun[1], much = world.provider.hasNoSky ? 0.0F : Math.max(0.0F, Math.min(1.0F, up * 8.0F)) * (1.0F - 0.9F * world.getRainStrength(partial)), high = Math.max(0.0F, Math.min(1.0F, (up - 0.05F) / 0.45F));
        McplusBounce.update(world, x, y, z, new float[] {sun[0], sun[1], sun[2], 1.3F * much, (0.9F + 0.2F * high) * much, (0.45F + 0.5F * high) * much}, pack.number("rayLight", 100.0F) / 100.0F, pack.number("globalLight", 0.0F) > 0.0F);
    }

    /** One of the game's own passes used the texture units and the program: back to the pack's. */
    static void resume() {
        if (drawing) {
            shared();
            bound = null;
            use(current);
        }
    }

    /** Load the pack in the options again at the next frame. */
    static void changed() {
        asked = true;
    }

    private static boolean asked;
    /** How long the last change of settings held the game up, in milliseconds (for the self-test). */
    static double tuned;

    // ---- where samplers live (units 0 and 1 stay the game's own)

    static final int SHADOW1 = 5;
    private static final int NORMALS = 2, SPECULAR = 3, SHADOW0 = 4, DEPTH0 = 6, DEPTH1 = 11, DEPTH2 = 12, SHADOW_COLOUR = 13, NOISE = 15, LAST_UNIT = 28;

    /** The texture unit for a sampler, or -1 when it isn't one of ours. screen: for a full-screen pass. */
    static int unit(String n, boolean screen, boolean waterShadow) {
        switch (n) {
            case "texture":
            case "tex":
            case "gtexture":
                return 0;
            case "lightmap":
                return screen ? -1 : 1;
            case "normals":
                return screen ? -1 : NORMALS;
            case "specular":
                return screen ? -1 : SPECULAR;
            case "shadow":
                return waterShadow ? SHADOW1 : SHADOW0;
            case "watershadow":
            case "shadowtex0":
            case "shadowtex0HW":
                return SHADOW0;
            case "shadowtex1":
            case "shadowtex1HW":
                return SHADOW1;
            case "gdepthtex":
            case "depthtex0":
                return DEPTH0;
            case "depthtex1":
                return DEPTH1;
            case "silverBehind": // (what is behind water)
                return DEPTH1;
            case "silverSoft": // (Silver Shaders has no depthtex2)
            case "depthtex2":
                return DEPTH2;
            case "shadowcolor":
            case "shadowcolor0":
                return SHADOW_COLOUR;
            case "shadowcolor1":
                return SHADOW_COLOUR + 1;
            case "silverBlocks": // (Silver Shaders has one picture buffer: the units of buffers 4 to 7 are free)
                return McplusCastLight.UNIT;
            case "silverShapes":
                return McplusCastLight.UNIT + 1;
            case "silverCells":
                return McplusCastLight.UNIT + 2;
            case "silverLamps":
                return McplusCastLight.UNIT + 3;
            case "silverBounce":
                return McplusBounce.UNIT;
            case "silverKnown":
                return McplusCastLight.KNOWN;
            case "noisetex":
            case "silverClouds": // (Silver Shaders has no noise)
            case "silverGlow":
                return NOISE;
            default:
                int b = McplusShaderPack.buffer(n);
                return b < 0 ? -1 : bufferUnit(b, screen);
        }
    }

    private static int bufferUnit(int b, boolean screen) {
        return b < 4 ? screen ? b : 24 + b : b < 8 ? b + 3 : b + 8;
    }

    private static void bind(int unit, int tex) {
        GL13.glActiveTexture(GL13.GL_TEXTURE0 + unit);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, tex);
    }

    // ---- values programs can ask for

    private static final Map<String, float[]> VALUES = new HashMap<String, float[]>();

    static {
        for (String n : ("heldItemId heldBlockLightValue fogMode worldTime worldDay moonPhase frameCounter isEyeInWater hideGUI entityId blockEntityId frameTime "
            + "frameTimeCounter aspectRatio viewWidth viewHeight near far rainStrength wetness sunAngle shadowAngle eyeAltitude nightVision blindness screenBrightness "
            + "centerDepthSmooth playerMood darknessFactor darknessLightFactor heldItemId2 heldBlockLightValue2 fogDensity fogStart fogEnd instanceId silverSky silverIntensity silverCast silverMark silverFade silverHeat silverEye silverSharp silverWhole "
            + "godRays lightDust lightFog mist netherHaze motionBlur eyeAdapt ambientOcclusion bloom colouredLight naturalWater swampWater WARMTH VIBRANCE shadowMapResolution shadowDistance sunPathRotation rayDistance windowLight plainLight globalLight rayLight lightClump lampSoft dayLight nightLight dayGamma nightGamma waterClear cloudClear highClear silverSurface").split(" ")) {
            VALUES.put(n, new float[1]);
        }
        for (String n : "eyeBrightness eyeBrightnessSmooth atlasSize terrainTextureSize terrainIconSize".split(" ")) {
            VALUES.put(n, new float[2]);
        }
        for (String n : "sunPosition moonPosition shadowLightPosition upPosition fogColor skyColor cameraPosition previousCameraPosition silverCamera silverStep silverMoved".split(" ")) {
            VALUES.put(n, new float[3]);
        }
        VALUES.put("entityColor", new float[4]);
        VALUES.put("silverCloud", new float[4]);
        VALUES.put("silverDusk", new float[4]); // the colour of the sky where the sun rises or sets, and how strong it is
        VALUES.put("silverLights", new float[16 * 4]);
        VALUES.put("silverMobs", new float[12 * 4]);
        VALUES.put("silverMobBoxes", new float[144 * 4]);
        VALUES.put("silverMobTurns", new float[12 * 4]);
        VALUES.put("silverLightColours", new float[16 * 3]);
        VALUES.put("silverShadow", new float[4 * 16]); // from the camera to each shadow map
        VALUES.put("silverTexel", new float[4]); // how wide its pixels are, in blocks
        for (String n : "gbufferModelView gbufferProjection gbufferPreviousModelView gbufferPreviousProjection shadowModelView shadowProjection".split(" ")) {
            VALUES.put(n, new float[16]);
            VALUES.put(n + "Inverse", new float[16]);
        }
    }

    static float[] value(String name) {
        return VALUES.get(name);
    }

    private static void set(String name, double... v) {
        float[] to = VALUES.get(name);
        for (int i = 0; i < v.length; i++) {
            to[i] = (float) v[i];
        }
    }

    private static void setMatrix(String name, float[] m) {
        System.arraycopy(m, 0, VALUES.get(name), 0, 16);
        float[] inv = VALUES.get(name + "Inverse");
        if (inv != null) {
            FB.clear();
            FB.put(m).flip();
            float[] i = McplusSkyFog.invert(FB);
            if (i != null) {
                System.arraycopy(i, 0, inv, 0, 16);
            }
        }
    }

    private static final FloatBuffer FB = BufferUtils.createFloatBuffer(16);

    private static final FloatBuffer MANY = BufferUtils.createFloatBuffer(144 * 4);

    private static FloatBuffer many(float[] v) {
        MANY.clear();
        MANY.put(v).flip();
        return MANY;
    }

    /** Makes a program current, with this frame's values. */
    private static void program(McplusShaderPack.Program p) {
        GL20.glUseProgram(p == null ? 0 : p.id);
        if (p == null || p.stamp == frame) {
            return;
        }
        p.stamp = frame;
        for (McplusShaderPack.Uniform u : p.uniforms) {
            float[] v = u.value;
            switch (u.type) {
                case GL11.GL_FLOAT:
                    GL20.glUniform1f(u.at, v[0]);
                    break;
                case GL20.GL_FLOAT_VEC2:
                    GL20.glUniform2f(u.at, v[0], v[1]);
                    break;
                case GL20.GL_FLOAT_VEC3:
                    if (v.length > 3) {
                        GL20.glUniform3(u.at, many(v));
                        break;
                    }
                    GL20.glUniform3f(u.at, v[0], v[1], v[2]);
                    break;
                case GL20.GL_FLOAT_VEC4:
                    if (v.length > 4) {
                        GL20.glUniform4(u.at, many(v));
                        break;
                    }
                    GL20.glUniform4f(u.at, v[0], v[1], v[2], v[3]);
                    break;
                case GL11.GL_INT:
                case GL20.GL_BOOL:
                    GL20.glUniform1i(u.at, (int) v[0]);
                    break;
                case GL20.GL_INT_VEC2:
                    GL20.glUniform2i(u.at, (int) v[0], (int) v[1]);
                    break;
                case GL20.GL_FLOAT_MAT4:
                    if (v.length > 16) {
                        GL20.glUniformMatrix4(u.at, false, many(v));
                        break;
                    }
                    FB.clear();
                    FB.put(v).flip();
                    GL20.glUniformMatrix4(u.at, false, FB);
                    break;
                default:
            }
        }
    }

    // ---- loading

    /** Loads, changes or drops the pack when the option, or the dimension's own programs, ask for it (before a frame). */
    private static void check(Minecraft mc) {
        String want = McplusOptions.shaderPack;
        int dim = mc.theWorld.provider.dimensionId;
        if (asked) {
            asked = false;
            long t = System.nanoTime();
            if (pack == null || !want.equals(loaded) || !want.equals(McplusShaderPack.BUILT_IN) || !pack.retune()) {
                loaded = null;
            } else {
                shadowQuality = pack.samplers.contains("shadowtex0") && shadowRes != shadowRes() ? -1 : shadowQuality; // (made anew in begin)
                tuned = (System.nanoTime() - t) / 1.0E6;
            }
        }
        boolean other = !want.equals(loaded);
        if (!other && motion != McplusUpscale.temporal()) { // GSR 2 on or off: the same programs, other buffers (made in begin)
            motion = !motion;
            displayW = 0;
        }
        if (!other && (pack == null || pack.dirFor(dim).equals(pack.dir()))) {
            return;
        }
        boolean was = pack != null, shade = was && pack.is("oldLighting", false);
        int[] ids = was ? pack.blockIds : null;
        free();
        if (pack != null) {
            pack.free();
        }
        pack = null;
        loaded = want;
        motion = McplusUpscale.temporal();
        if (other) {
            problem = "";
        }
        if (!want.isEmpty()) {
            long t = System.nanoTime();
            int made = McplusShaderPack.made;
            try {
                if (!GLContext.getCapabilities().OpenGL30) {
                    throw new IOException("shaders need OpenGL 3.0");
                }
                McplusShaderPack p = new McplusShaderPack(want);
                p.compile(dim);
                if (p.all.isEmpty()) {
                    throw new IOException(p.firstError.isEmpty() ? "it has no shaders the game can use" : p.firstError);
                }
                pack = p;
                create(mc.displayWidth, mc.displayHeight);
                problem = p.errors == 0 ? "" : p.errors + " of its programs don't work here (see the log)";
                mc.getLogAgent().logInfo("Shaders: " + want + " on, " + p.all.size() + " programs (" + (McplusShaderPack.made - made) + " new)" + (p.errors > 0 ? ", " + p.errors + " failed" : "") + ", "
                    + (System.nanoTime() - t) / 1000000L + " ms");
                tuned = (System.nanoTime() - t) / 1.0E6;
            } catch (Exception e) {
                String why = e.getMessage() == null ? e.toString() : e.getMessage();
                problem = why.split("\n")[0];
                mc.getLogAgent().logWarning("Shaders: " + want + " doesn't work: " + why);
                free();
                if (pack != null) {
                    pack.free();
                }
                pack = null;
            }
            if (!problem.isEmpty() && mc.ingameGUI != null) {
                mc.ingameGUI.getChatGUI().printChatMessage("Shaders: " + want + ": " + problem);
            }
        }
        if (!blocks()) {
            McplusCastLight.free(); // (else what it knows stays good)
            McplusBounce.free();
        }
        if (was != (pack != null) || was && (shade != pack.is("oldLighting", false) || !Arrays.equals(ids, pack.blockIds))) {
            // chunks are laid out differently for shaders
            McplusChunkVbo.format(pack != null, pack == null ? null : pack.blockIds, pack != null && pack.is("oldLighting", false));
            McplusColorLight.update();
            mc.renderGlobal.loadRenderers();
        }
    }

    // ---- buffers

    private static final int COLOURS = 16;
    private static final int[][] tex = new int[COLOURS][2];
    /** Which of each buffer's two textures holds its picture now (bits). */
    private static int side;
    private static int used, mipped;
    private static final int[] depth = new int[3];
    private static final int[] shadowTex = new int[2], shadowColour = new int[2];
    private static int shadowFbo, shadowRes, noise, flat, dark;
    private static final int[] atlas = new int[2];
    private static boolean atlasStale;
    private static final Map<String, Integer> FBOS = new HashMap<String, Integer>();
    private static final IntBuffer DRAW = BufferUtils.createIntBuffer(16);
    private static final int[] FIRST = {0};
    private static final int[] pbo = new int[2];

    private static int format(String name, int otherwise, boolean noRgb) {
        if (name == null) {
            return otherwise;
        }
        if (noRgb && name.matches("RGB\\d.*")) {
            name = "RGBA" + name.substring(3);
        }
        for (Class<?> c : new Class<?>[] {GL11.class, GL30.class, GL31.class}) {
            try {
                return c.getField("GL_" + name).getInt(null);
            } catch (Exception e) {
                // not in this one
            }
        }
        return otherwise;
    }

    private static int texture(int format, int tw, int th, boolean isDepth, boolean linear) {
        int t = McplusShaders.texture();
        boolean whole = format >= GL30.GL_RGBA32UI && format <= GL30.GL_RGB8I || format >= GL30.GL_R8I && format <= GL30.GL_RG32UI; // integer formats
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, format, tw, th, 0, isDepth ? GL11.GL_DEPTH_COMPONENT : whole ? GL30.GL_RGBA_INTEGER : GL11.GL_RGBA,
            isDepth ? GL11.GL_UNSIGNED_INT : whole ? GL11.GL_INT : GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
        if (linear && !whole) {
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        }
        return t;
    }

    private static int displayW, displayH, quality, shadowQuality, antialiasing;
    /** Multisampled buffer (Antialiasing: MSAA) and its colour and depth; 0 without. */
    private static final int[] sampled = new int[3];

    /** Samples only work for packs that just draw the world and read the finished picture (Silver Shaders does). */
    private static void createSampled() {
        if (McplusOptions.antialiasing <= 0 || motion || used != 1 || !pack.deferred.isEmpty() || !pack.composite.isEmpty() || pbo[0] != 0 || pack.samplers.contains("gdepthtex")
            || pack.samplers.contains("depthtex0") || pack.samplers.contains("depthtex1") || pack.samplers.contains("depthtex2")) {
            return;
        }
        int n = Math.min(McplusOptions.antialiasing, GL11.glGetInteger(GL30.GL_MAX_SAMPLES));
        if (n < 2) {
            return;
        }
        sampled[0] = GL30.glGenFramebuffers();
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, sampled[0]);
        for (int i = 1; i < 3; i++) {
            sampled[i] = GL30.glGenRenderbuffers();
            GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, sampled[i]);
            GL30.glRenderbufferStorageMultisample(GL30.GL_RENDERBUFFER, n, i == 1 ? GL11.GL_RGBA8 : GL30.GL_DEPTH24_STENCIL8, w, h);
            GL30.glFramebufferRenderbuffer(GL30.GL_FRAMEBUFFER, i == 1 ? GL30.GL_COLOR_ATTACHMENT0 : GL30.GL_DEPTH_STENCIL_ATTACHMENT, GL30.GL_RENDERBUFFER, sampled[i]);
        }
        GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, 0);
        if (GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE) {
            freeSampled();
            Minecraft.getMinecraft().getLogAgent().logWarning("Shaders: no MSAA on this graphics card");
        }
    }

    private static void freeSampled() {
        if (sampled[0] != 0) {
            GL30.glDeleteFramebuffers(sampled[0]);
            GL30.glDeleteRenderbuffers(sampled[1]);
            GL30.glDeleteRenderbuffers(sampled[2]);
            Arrays.fill(sampled, 0);
        }
    }

    private static void create(int dw, int dh) throws IOException {
        free();
        displayW = dw;
        displayH = dh;
        quality = McplusUpscale.scale();
        McplusUpscale.forget();
        shadowQuality = McplusOptions.shadowQuality;
        antialiasing = McplusOptions.antialiasing;
        w = Math.max(1, dw * quality / 100);
        h = Math.max(1, dh * quality / 100);
        used = 1;
        mipped = 0;
        int swapped = 0;
        for (McplusShaderPack.Program p : pack.all) {
            boolean screen = pack.deferred.contains(p) || pack.composite.contains(p);
            if (p != pack.last && p != pack.shadow) {
                for (int d : p.draw) {
                    used |= 1 << d;
                    swapped |= screen ? 1 << d : 0;
                }
            }
            for (String s : p.samplers) {
                int b = McplusShaderPack.buffer(s);
                used |= b >= 0 ? 1 << b : 0;
            }
            mipped |= p.mips;
        }
        used &= motion || !gameFog() ? -1 : 1; // (how far things moved: only for GSR 2)
        int before = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        try {
            make(swapped, false);
            // some cards can't draw into three-channel formats
            for (int i = 0; i < COLOURS; i++) {
                if ((used >> i & 1) != 0 && !whole(new int[] {i})) {
                    freeBuffers();
                    make(swapped, true);
                    break;
                }
            }
            whole(FIRST);
            side = 0;
            depth[0] = depth[0] != 0 ? depth[0] : texture(GL14.GL_DEPTH_COMPONENT24, w, h, true, false);
            if (pack.samplers.contains("depthtex1") || pack.samplers.contains("silverBehind")) {
                depth[1] = texture(GL14.GL_DEPTH_COMPONENT24, w, h, true, false);
            }
            if (pack.samplers.contains("depthtex2")) {
                depth[2] = texture(GL14.GL_DEPTH_COMPONENT24, w, h, true, false);
            }
            if (pack.samplers.contains("noisetex")) {
                noise = noise();
            }
            flat = pixel(0xFF7F7FFF);
            dark = pixel(0);
            atlasStale = true;
            if (pack.uniformNames.contains("centerDepthSmooth")) {
                for (int i = 0; i < 2; i++) {
                    pbo[i] = GL15.glGenBuffers();
                    GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, pbo[i]);
                    GL15.glBufferData(GL21.GL_PIXEL_PACK_BUFFER, 4L, GL15.GL_STREAM_READ);
                }
                GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
            }
            createShadow();
            createSampled();
        } finally {
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, McplusMsaa.activeFbo());
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, before);
        }
    }

    private static void make(int swapped, boolean noRgb) {
        for (int i = 0; i < COLOURS; i++) {
            if ((used >> i & 1) == 0) {
                continue;
            }
            int f = format(pack.of(i, "Format"), GL11.GL_RGBA8, noRgb);
            for (int s = 0; s < 1 + (swapped >> i & 1); s++) {
                tex[i][s] = texture(f, w, h, false, true);
                if ((mipped >> i & 1) != 0) {
                    GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
                    GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);
                }
            }
        }
        depth[0] = texture(GL14.GL_DEPTH_COMPONENT24, w, h, true, false);
    }

    private static boolean whole(int[] draw) {
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo(draw, 0, true));
        return GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) == GL30.GL_FRAMEBUFFER_COMPLETE;
    }

    /** The framebuffer with these buffers' textures (of the given sides) in this order. */
    private static int fbo(int[] draw, int sides, boolean withDepth) {
        StringBuilder k = new StringBuilder(withDepth ? "d" : "");
        for (int d : draw) {
            k.append((char) ('A' + d * 2 + (sides >> d & 1)));
        }
        Integer f = FBOS.get(k.toString());
        if (f == null) {
            f = GL30.glGenFramebuffers();
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, f);
            DRAW.clear();
            for (int i = 0; i < draw.length; i++) {
                GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0 + i, GL11.GL_TEXTURE_2D, tex[draw[i]][sides >> draw[i] & 1], 0);
                DRAW.put(GL30.GL_COLOR_ATTACHMENT0 + i);
            }
            if (withDepth) {
                GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL11.GL_TEXTURE_2D, depth[0], 0);
            }
            DRAW.flip();
            GL20.glDrawBuffers(DRAW);
            GL11.glReadBuffer(GL30.GL_COLOR_ATTACHMENT0);
            FBOS.put(k.toString(), f);
        }
        return f;
    }

    private static int shadowRes() {
        return Math.max(256, Math.min(Math.min(8192, GL11.glGetInteger(GL11.GL_MAX_TEXTURE_SIZE)), (int) (pack.number("shadowMapResolution", 1024.0F) * (gameFog() ? 100 : McplusOptions.shadowQuality) / 100.0F))); // (Silver Shaders have Shadow Detail)
    }

    private static void createShadow() throws IOException {
        boolean asked = false;
        for (String s : pack.samplers) {
            asked |= s.startsWith("shadow");
        }
        shadowRes = 0;
        if (!asked) {
            return;
        }
        shadowRes = shadowRes();
        shadowFbo = GL30.glGenFramebuffers();
        boolean second = pack.samplers.contains("shadowtex1") || pack.samplers.contains("shadowtex1HW");
        for (int i = 0; i < (second ? 2 : 1); i++) {
            String n = "shadowtex" + i;
            shadowTex[i] = texture(GL14.GL_DEPTH_COMPONENT24, shadowRes, shadowRes, true, !pack.flag(n + "Nearest", pack.flag("shadow" + n.substring(6) + "Nearest", false)));
            if (pack.comparing.contains(n)) {
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, GL30.GL_COMPARE_REF_TO_TEXTURE);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_FUNC, GL11.GL_LEQUAL);
            }
        }
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, shadowFbo);
        GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL11.GL_TEXTURE_2D, shadowTex[0], 0);
        DRAW.clear();
        for (int i = 0; i < 2; i++) {
            if (pack.samplers.contains("shadowcolor" + i) || i == 0 && pack.samplers.contains("shadowcolor")) {
                shadowColour[i] = texture(format(pack.consts.get("shadowcolor" + i + "Format"), GL11.GL_RGBA8, true), shadowRes, shadowRes, false,
                    !pack.flag("shadowcolor" + i + "Nearest", false));
                GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0 + i, GL11.GL_TEXTURE_2D, shadowColour[i], 0);
            }
            DRAW.put(shadowColour[i] == 0 ? GL11.GL_NONE : GL30.GL_COLOR_ATTACHMENT0 + i);
        }
        DRAW.flip();
        GL20.glDrawBuffers(DRAW);
        GL11.glReadBuffer(GL11.GL_NONE);
        if (GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE) {
            throw new IOException("this graphics card can't make its shadow map");
        }
        shadowAt = 0L;
    }

    private static int noise() {
        int size = 256;
        ByteBuffer b = null;
        byte[] own = pack.noise();
        int nw = size, nh = size;
        try {
            BufferedImage im = own == null ? null : ImageIO.read(new ByteArrayInputStream(own));
            if (im != null) {
                nw = im.getWidth();
                nh = im.getHeight();
                b = rgba(im.getRGB(0, 0, nw, nh, null, 0, nw));
            }
        } catch (IOException e) {
            // made up below
        }
        if (b == null) {
            nw = nh = size = Math.max(1, Math.min(2048, (int) pack.number("noiseTextureResolution", 256.0F)));
            byte[] r = new byte[size * size * 4];
            new Random(0L).nextBytes(r);
            b = BufferUtils.createByteBuffer(r.length);
            b.put(r).flip();
        }
        int t = McplusShaders.texture();
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, nw, nh, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, b);
        for (int p : new int[] {GL11.GL_TEXTURE_WRAP_S, GL11.GL_TEXTURE_WRAP_T}) {
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, p, GL11.GL_REPEAT);
        }
        for (int p : new int[] {GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_TEXTURE_MAG_FILTER}) {
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, p, GL11.GL_LINEAR);
        }
        return t;
    }

    private static ByteBuffer rgba(int[] argb) {
        ByteBuffer b = BufferUtils.createByteBuffer(argb.length * 4);
        for (int p : argb) {
            b.put((byte) (p >> 16)).put((byte) (p >> 8)).put((byte) p).put((byte) (p >>> 24));
        }
        b.flip();
        return b;
    }

    private static int pixel(int argb) {
        int t = McplusShaders.texture();
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, 1, 1, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, rgba(new int[] {argb}));
        return t;
    }

    /** The block atlas was put together again: its normal and specular maps have to be too. */
    static void atlasChanged() {
        atlasStale = true;
        McplusCastLight.pictures = null;
    }

    /** The resource packs' block_n.png and block_s.png pictures laid out like the block atlas (only when both packs have them). */
    private static void atlases(Minecraft mc) {
        atlasStale = false;
        TextureMap map = (TextureMap) mc.getTextureManager().getTexture(TextureMap.locationBlocksTexture);
        for (int k = 0; k < 2; k++) {
            if (atlas[k] != 0) {
                GL11.glDeleteTextures(atlas[k]);
                atlas[k] = 0;
            }
            if (!pack.samplers.contains(k == 0 ? "normals" : "specular") || map.mcplusW == 0) {
                continue;
            }
            for (TextureAtlasSprite s : map.mcplusSprites()) {
                String n = s.getIconName();
                n = n.startsWith("mcplusctm/") ? n.substring(10) : "textures/blocks/" + n;
                try (InputStream in = mc.getResourceManager().getResource(new ResourceLocation("minecraft", n + (k == 0 ? "_n.png" : "_s.png"))).getInputStream()) {
                    BufferedImage im = ImageIO.read(in);
                    int sw = s.getIconWidth(), sh = s.getIconHeight(), iw = im.getWidth();
                    if (atlas[k] == 0) {
                        atlas[k] = McplusShaders.texture();
                        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, map.mcplusW, map.mcplusH, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
                        int f = GL30.glGenFramebuffers(), was = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
                        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, f);
                        GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, atlas[k], 0);
                        GL11.glClearColor(k == 0 ? 0.5F : 0.0F, k == 0 ? 0.5F : 0.0F, k == 0 ? 1.0F : 0.0F, k == 0 ? 1.0F : 0.0F);
                        GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
                        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, was);
                        GL30.glDeleteFramebuffers(f);
                    }
                    int[] px = new int[sw * sh];
                    for (int i = 0; i < px.length; i++) { // the first frame, at the block picture's size
                        px[i] = im.getRGB(i % sw * iw / sw, Math.min(im.getHeight() - 1, i / sw * iw / sw));
                    }
                    GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, s.getOriginX(), s.getOriginY(), sw, sh, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, rgba(px));
                } catch (Exception e) {
                    // most have none
                }
            }
        }
    }

    private static void freeBuffers() {
        for (int f : FBOS.values()) {
            GL30.glDeleteFramebuffers(f);
        }
        FBOS.clear();
        for (int[] t : tex) {
            drop(t);
        }
        drop(depth);
    }

    private static void drop(int[] textures) {
        for (int i = 0; i < textures.length; i++) {
            if (textures[i] != 0) {
                GL11.glDeleteTextures(textures[i]);
                textures[i] = 0;
            }
        }
    }

    private static void free() {
        freeBuffers();
        McplusShaderFx.free();
        freeSampled();
        drop(shadowTex);
        drop(shadowColour);
        drop(atlas);
        int[] one = {noise, flat, dark};
        drop(one);
        noise = flat = dark = 0;
        if (shadowFbo != 0) {
            GL30.glDeleteFramebuffers(shadowFbo);
            shadowFbo = 0;
        }
        for (int i = 0; i < 2; i++) {
            if (pbo[i] != 0) {
                GL15.glDeleteBuffers(pbo[i]);
                pbo[i] = 0;
            }
        }
        side = 0;
        displayW = 0;
    }

    // ---- the frame

    /** Before the world: true when a pack draws it. */
    static boolean begin(Minecraft mc) {
        drawing = false;
        check(mc);
        if (pack == null || mc.gameSettings.anaglyph || mc.displayWidth <= 0 || mc.displayHeight <= 0) {
            return false;
        }
        if (mc.displayWidth != displayW || mc.displayHeight != displayH || quality != McplusUpscale.scale() || shadowQuality != McplusOptions.shadowQuality
            || Math.max(0, antialiasing) != Math.max(0, McplusOptions.antialiasing)) {
            try {
                create(mc.displayWidth, mc.displayHeight);
            } catch (IOException e) {
                mc.getLogAgent().logWarning("Shaders: " + e.getMessage());
                McplusOptions.shaderPack = "";
                check(mc);
                return false;
            }
        }
        if (atlasStale) {
            int before = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            atlases(mc);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, before);
        }
        frame++;
        McplusShaderTest.markFrame();
        drawing = true;
        current = -1;
        bound = null;
        return true;
    }

    private static float partialNow;
    private static double camX, camY, camZ;
    private static long lastNanos, startNanos = System.nanoTime();
    private static float eyeUsed, wet, eyeBlock, eyeSky, centre;

    private static float towards(float now, float to, float halfTicks, float seconds) {
        return to + (now - to) * (float) Math.pow(0.5, seconds * 20.0F / Math.max(0.01F, halfTicks));
    }

    /** After the camera is set up (x, y, z: where it is): works out this frame's values, draws the shadow map and turns to the pack's buffers. */
    static void camera(Minecraft mc, float partial, double x, double y, double z, float farPlane) {
        WorldClient world = mc.theWorld;
        EntityLivingBase eye = mc.renderViewEntity;
        partialNow = partial;
        long now = System.nanoTime();
        float dt = lastNanos == 0L ? 0.05F : Math.min(1.0F, (now - lastNanos) / 1.0E9F);
        lastNanos = now;

        set("previousCameraPosition", camX, camY, camZ);
        set("silverStep", x - camX, y - camY, z - camZ);
        set("silverMoved", 0.0, 0.0, 0.0);
        set("silverSharp", motion ? Math.min(0.0, Math.log(quality / 100.0) / Math.log(2.0)) : 0.0); // block pictures as sharp as at the window's size
        int seen = mc.gameSettings.thirdPersonView * 31 + System.identityHashCode(world);
        fresh = seen != freshFor || frame != drawnFrame + 1 || Math.abs(x - camX) + Math.abs(y - camY) + Math.abs(z - camZ) > 8.0;
        freshFor = seen;
        drawnFrame = frame;
        set("cameraPosition", x, y, z);
        set("silverCamera", mod(x, 256.0), mod(y, 256.0), mod(z, 256.0)); // (small numbers keep their fraction)
        set("silverIntensity", gameFog() ? pack.number("colouredLight", 125.0F) / 100.0F : McplusOptions.colourIntensity);
        clouds(mc, partial, x, y, z);
        if (blocks()) {
            // (isometric: round the player only, it would look like a patch; its ray traced pictures bring their own)
            set("silverCast", McplusIso.active ? McplusIso.traced != null ? 1.0 : 0.0 : McplusCastLight.update(mc.theWorld, x, y, z, dt, rayDistance(), pack.number("lightClump", 2.0F), !pack.options.get("RAY_QUALITY").value.equals("1") && pack.options.get("SOFT_SHADOWS").value.equals("true"), pack.number("lampSoft", 0.0F) / 100.0F));
        }
        softTex = 0;
        camX = x;
        camY = y;
        camZ = z;
        System.arraycopy(VALUES.get("gbufferModelView"), 0, VALUES.get("gbufferPreviousModelView"), 0, 16);
        System.arraycopy(VALUES.get("gbufferProjection"), 0, VALUES.get("gbufferPreviousProjection"), 0, 16);
        float[] mv = new float[16], proj = new float[16];
        for (int i = 0; i < 16; i++) {
            mv[i] = ActiveRenderInfo.modelview.get(i);
            proj[i] = ActiveRenderInfo.projection.get(i);
        }
        setMatrix("gbufferModelView", mv);
        setMatrix("gbufferProjection", proj);

        // the sun goes round the pack's tilted path; the light is whichever of sun and moon is up
        float day = world.getCelestialAngle(partial), tilt = pack.number("sunPathRotation", 0.0F);
        float sunAngle = day < 0.75F ? day + 0.25F : day - 0.75F;
        boolean sunUp = sunAngle <= 0.5F;
        float[] turn = turn(-360.0F * day, tilt);
        float[] sun = {turn[1], turn[5], turn[9]}; // the way that ends up straight up
        set("sunAngle", sunAngle);
        set("shadowAngle", sunUp ? sunAngle : sunAngle - 0.5F);
        for (int i = 0; i < 3; i++) {
            float v = 100.0F * (mv[i] * sun[0] + mv[4 + i] * sun[1] + mv[8 + i] * sun[2]);
            VALUES.get("sunPosition")[i] = v;
            VALUES.get("moonPosition")[i] = -v;
            VALUES.get("shadowLightPosition")[i] = sunUp ? v : -v;
            VALUES.get("upPosition")[i] = 100.0F * mv[4 + i];
        }

        bounce(world, x, y, z, sun, day, partial);

        set("worldTime", world.getWorldTime() % 24000L);
        set("worldDay", world.getWorldTime() / 24000L);
        set("moonPhase", world.getMoonPhase());
        set("frameCounter", frame % 720720);
        set("frameTime", dt);
        set("frameTimeCounter", (now - startNanos) / 1000000L % 3600000L / 1000.0);
        set("silverFade", 1.0);
        set("viewWidth", w);
        set("viewHeight", h);
        set("aspectRatio", w / (double) h);
        set("near", 0.05);
        set("far", farPlane);
        float rain = world.getRainStrength(partial);
        wet = towards(wet, rain, rain > wet ? pack.number("wetnessHalflife", 600.0F) : pack.number("drynessHalflife", 200.0F), dt);
        set("rainStrength", rain);
        set("wetness", wet);
        int light = eye.getBrightnessForRender(partial);
        float half = pack.number("eyeBrightnessHalflife", 10.0F);
        eyeBlock = towards(eyeBlock, light & 0xFFFF, half, dt);
        eyeSky = towards(eyeSky, light >> 16, half, dt);
        set("eyeBrightness", light & 0xFFFF, light >> 16);
        set("eyeBrightnessSmooth", eyeBlock, eyeSky);
        // Eye Adaptation: the darker the picture, the more light the eyes let in, faster to bright than to dark. Outside at night hardly: nights stay dark.
        float day0 = Math.max(0.0F, Math.min(1.0F, (world.getSunBrightness(partial) - 0.2F) / 0.8F)), under = world.provider.hasNoSky ? 0.0F : (light >> 16) / 240.0F, adapt = pack.number("eyeAdapt", 0.0F) / 100.0F, want = 0.0F;
        if (adapt > 0.0F && McplusShaderFx.metered >= 0.0F) {
            float lum = Math.max(McplusShaderFx.metered, 0.004F); // (0.3-0.5: lit rooms and plain daylight, those stay as they are)
            want = Math.max(-0.3F, Math.min(1.5F, -0.8F * (float) (Math.log(lum / Math.max(0.3F, Math.min(0.5F, lum))) / Math.log(2.0))));
            want *= want > 0.0F ? 1.0F - 0.85F * under * (1.0F - day0) : 1.0F;
        }
        eyeUsed = fresh ? want : want + (eyeUsed - want) * (float) Math.exp(-dt / (want < eyeUsed ? 1.0F : 2.5F));
        set("silverEye", adapt * eyeUsed);
        set("eyeAltitude", y);
        int in = ActiveRenderInfo.getBlockIdAtEntityViewpoint(world, eye, partial);
        Material m = in == 0 ? Material.air : Block.blocksList[in].blockMaterial;
        set("isEyeInWater", McplusIso.active ? 0 : m == Material.water ? 1 : m == Material.lava ? 2 : 0);
        int top = MathHelper.floor_double(y);
        while (m == Material.water && top < y + 64.0 && world.getBlockMaterial(MathHelper.floor_double(x), top, MathHelper.floor_double(z)) == Material.water) {
            top++;
        }
        set("silverSurface", Math.max(0.05, top - 0.11 - y));
        set("fogMode", m.isLiquid() ? GL11.GL_EXP : GL11.GL_LINEAR);
        float[] dusk = world.provider.isSurfaceWorld() ? world.provider.calcSunriseSunsetColors(world.getCelestialAngle(partial), partial) : null;
        set("silverDusk", dusk == null ? new double[4] : new double[] {dusk[0], dusk[1], dusk[2], dusk[3] * (1.0F - world.getRainStrength(partial))});
        set("silverHeat", world.provider.dimensionId == -1 ? pack.number("netherHaze", 0.0F) / 50.0F : 0.0);
        set("silverSky", world.provider.isSurfaceWorld() ? 1 : 0); // (our own: 0 where there is no sky)
        PotionEffect night = eye.getActivePotionEffect(Potion.nightVision), blind = eye.getActivePotionEffect(Potion.blindness);
        set("nightVision", night == null ? 0 : Math.min(1.0, night.getDuration() / 200.0));
        set("blindness", blind == null ? 0 : Math.min(1.0, blind.getDuration() / 20.0));
        set("screenBrightness", mc.gameSettings.gammaSetting);
        set("hideGUI", mc.gameSettings.hideGUI ? 1 : 0);
        ItemStack held = mc.thePlayer.getHeldItem();
        set("heldItemId", held == null ? -1 : held.itemID);
        set("heldBlockLightValue", held == null ? 0 : McplusDynamicLight.itemLight(held));
        Vec3 sky = world.getSkyColor(eye, partial);
        set("skyColor", sky.xCoord, sky.yCoord, sky.zCoord);
        EntityRenderer er = mc.entityRenderer;
        set("fogColor", er.fogColorRed, er.fogColorGreen, er.fogColorBlue);
        set("fogEnd", farPlane);
        set("fogStart", farPlane * McplusOptions.fogStart());
        TextureMap map = (TextureMap) mc.getTextureManager().getTexture(TextureMap.locationBlocksTexture);
        set("atlasSize", map.mcplusW, map.mcplusH);
        set("terrainTextureSize", map.mcplusW, map.mcplusH);
        if (pbo[0] != 0) {
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, pbo[frame & 1]); // filled two frames ago: no waiting
            ONE.clear();
            GL15.glGetBufferSubData(GL21.GL_PIXEL_PACK_BUFFER, 0L, ONE);
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
            float d = ONE.get(0);
            centre = towards(centre, d >= 0.0F && d <= 1.0F ? d : 1.0F, pack.number("centerDepthHalflife", 1.0F), dt);
            set("centerDepthSmooth", centre);
        }
        noTint();

        // things drawn without their own block, tangent...
        GL20.glVertexAttrib4f(McplusChunkVbo.ENTITY, 0.0F, 0.0F, 0.0F, 0.0F);
        GL20.glVertexAttrib4f(McplusChunkVbo.TANGENT, 1.0F, 0.0F, 0.0F, 1.0F);
        GL20.glVertexAttrib4f(McplusChunkVbo.TINT, 1.0F, 1.0F, 1.0F, 1.0F);

        McplusShaderTest.mark(McplusShaderTest.SHADOW);
        shadow(mc, partial, turn, sunUp, sun, x, y, z);

        for (int i = 0; i < COLOURS; i++) {
            if ((used >> i & 1) == 0 || "false".equals(pack.of(i, "Clear"))) {
                continue;
            }
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, sampled[0] != 0 ? sampled[0] : fbo(new int[] {i}, side, false));
            float[] c = i == 0 ? new float[] {er.fogColorRed, er.fogColorGreen, er.fogColorBlue, 1.0F} : i == 1 ? new float[] {1, 1, 1, 1} : new float[4];
            String own = pack.of(i, "ClearColor");
            if (own != null && own.matches("vec4\\(\\s*[-\\d.f]+(\\s*,\\s*[-\\d.f]+){3}\\s*\\)")) {
                String[] v = own.replaceAll("vec4\\(|[\\sf)]", "").split(",");
                for (int k = 0; k < 4; k++) {
                    c[k] = Float.parseFloat(v[k]);
                }
            }
            GL11.glClearColor(c[0], c[1], c[2], c[3]);
            GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
        }
        shared();
        boundFbo = 0;
        use(-1);
        GL11.glDepthMask(true);
        GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
        GL11.glViewport(0, 0, w, h);
        warm(mc);
        nudged = motion && gameFog() && !McplusIso.active;
        if (!nudged) {
            McplusUpscale.forget();
        } else {
            nudgeX = halton(frame % 32 + 1, 2) - 0.5F;
            nudgeY = halton(frame % 32 + 1, 3) - 0.5F;
            GL11.glMatrixMode(GL11.GL_PROJECTION);
            GL11.glLoadIdentity();
            nudge();
            FB.clear();
            FB.put(proj).flip();
            GL11.glMultMatrix(FB);
            GL11.glMatrixMode(GL11.GL_MODELVIEW);
        }
    }

    // ---- frames that build on each other

    private static boolean motion;
    /** This frame's picture is moved by nudgeX, nudgeY of its pixels (gbufferProjection doesn't say so). */
    static boolean nudged;
    static float nudgeX, nudgeY;
    /** Nothing of the last frame is of use for this one. */
    static boolean fresh;
    private static int freshFor, drawnFrame, movedIn, movedAt;

    private static float halton(int i, int base) {
        float f = 1.0F, r = 0.0F;
        for (; i > 0; i /= base) {
            f /= base;
            r += f * (i % base);
        }
        return r;
    }

    /** The same for another projection (the hand's), before anything else is put on it. */
    static void nudge() {
        if (drawing && nudged) {
            GL11.glTranslatef(2.0F * nudgeX / w, 2.0F * nudgeY / h, 0.0F);
        }
    }

    /** An entity comes next, drawn at x, y, z in the world; null: it is done. */
    static void moves(Entity e, double x, double y, double z) {
        if (!drawing || inShadow || !motion || !gameFog()) {
            return;
        }
        use(McplusShaderPack.ENTITIES);
        if (bound == null) {
            return;
        }
        if (movedIn != bound.id) {
            movedIn = bound.id;
            movedAt = GL20.glGetUniformLocation(bound.id, "silverMoved");
        }
        boolean known = e != null && e.mcplusDrawnIn == frame - 1;
        GL20.glUniform3f(movedAt, known ? (float) (x - e.mcplusDrawnX) : 0.0F, known ? (float) (y - e.mcplusDrawnY) : 0.0F, known ? (float) (z - e.mcplusDrawnZ) : 0.0F);
        if (e != null) {
            e.mcplusDrawnIn = frame;
            e.mcplusDrawnX = x;
            e.mcplusDrawnY = y;
            e.mcplusDrawnZ = z;
        }
    }

    /** Self-test: this frame's picture, depth and movement (null unless they are drawn), from the graphics card. */
    static float[][] taken() {
        float[][] out = new float[3][];
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo(new int[] {0, 1}, side, true));
        for (int i = 0; i < 3; i++) {
            int n = i == 0 ? 3 : i == 1 ? 1 : 2;
            GL11.glReadBuffer(GL30.GL_COLOR_ATTACHMENT0 + (i == 2 ? 1 : 0));
            FloatBuffer b = BufferUtils.createFloatBuffer(w * h * n);
            GL11.glReadPixels(0, 0, w, h, i == 0 ? GL11.GL_RGB : i == 1 ? GL11.GL_DEPTH_COMPONENT : GL30.GL_RG, GL11.GL_FLOAT, b);
            b.get(out[i] = new float[w * h * n]);
        }
        GL11.glReadBuffer(GL30.GL_COLOR_ATTACHMENT0);
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, boundFbo);
        return out;
    }

    static int[] size() {
        return new int[] {w, h};
    }

    private static final FloatBuffer ONE = BufferUtils.createFloatBuffer(1);

    /** Puts everything programs may read on its unit. */
    private static void shared() {
        bind(NORMALS, atlas[0] != 0 ? atlas[0] : flat);
        bind(SPECULAR, atlas[1] != 0 ? atlas[1] : dark);
        bind(SHADOW0, shadowTex[0]);
        bind(SHADOW1, shadowTex[1]);
        bind(DEPTH0, depth[0]);
        bind(DEPTH1, depth[1]);
        bind(DEPTH2, depth[2] != 0 ? depth[2] : softTex != 0 ? softTex : dark);
        bind(SHADOW_COLOUR, shadowColour[0]);
        bind(SHADOW_COLOUR + 1, shadowColour[1]);
        bind(NOISE, cloudTex != 0 ? cloudTex : noise);
        for (int i = 0; i < COLOURS; i++) {
            if ((used >> i & 1) != 0) {
                bind(bufferUnit(i, false), tex[i][side >> i & 1]);
            }
        }
        McplusCastLight.bind();
        McplusBounce.bind();
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
    }

    /** What comes next (one of McplusShaderPack's kinds, -1 plain): its program and the buffers that draws into. */
    private static McplusShaderPack warmed;
    private static int warmAt;

    /**
     * Once after a pack is loaded: an empty square with each program, in each way it gets used. Drivers finish a shader
     * only when it is first drawn that way: the first torch in hand froze the game for a quarter of a second.
     */
    private static void warm(Minecraft mc) {
        if (warmed != pack) {
            warmAt = 0;
        }
        if (warmAt >= WAYS.length * 2 || !gameFog()) { // (only our own: the driver crashed on Complementary drawn in ways it never is)
            return;
        }
        warmed = pack;
        McplusUpscale.warm();
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_CURRENT_BIT);
        GL11.glPushMatrix();
        GL11.glScalef(0.0F, 0.0F, 0.0F);
        mc.getTextureManager().bindTexture(TextureMap.locationBlocksTexture);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_FOG);
        for (boolean one = mc.currentScreen != null, first = true; warmAt < WAYS.length * 2 && (first || !one); first = false) { // (a setting changed in a menu: a bit each frame)
            other = warmAt >= WAYS.length ? otherFbo() : 0;
            boundFbo = -1;
            String[] p = WAYS[warmAt++ % WAYS.length].split(" ");
            able(GL11.GL_ALPHA_TEST, p[1].contains("a"));
            able(GL11.GL_BLEND, p[1].contains("b"));
            able(GL11.GL_LIGHTING, p[1].contains("l"));
            for (int i = 2; i < p.length; i++) {
                int kind = Integer.parseInt(p[i]);
                if (pack.gbuffers[kind] != null) {
                    use(kind);
                    if (p[0].equals("list")) {
                        int list = GL11.glGenLists(1);
                        GL11.glNewList(list, GL11.GL_COMPILE);
                        speck("TN");
                        GL11.glEndList();
                        GL11.glCallList(list);
                        GL11.glDeleteLists(list, 1);
                    } else {
                        speck(p[0]);
                    }
                }
            }
        }
        other = 0;
        boundFbo = -1;
        GL11.glPopMatrix();
        GL11.glPopAttrib();
        // the 3D torch too, as it is held (shrunk to nothing): it needed a finish of its own
        for (int kind : warmAt < WAYS.length * 2 ? new int[0] : new int[] {McplusShaderPack.HAND, McplusShaderPack.ENTITIES}) {
            use(kind);
            warmTorch(mc);
        }
        alphaOn = true;
        GL11.glColorMask(true, true, true, true);
        use(-1);
    }

    /**
     * The ways things get drawn that a driver finishes a shader anew for (found with -Dmcplus.probe=true -Dmcplus.fresh=true): what
     * each corner has (T picture, B light, C colour, N the way it faces; list: a model), a alpha test, b blending, l lighting, the kinds.
     */
    private static final String[] WAYS = {"TN a 12 9 8", "TCN a 12 9 8", "TN ab 12 9 8", "T al 12 9 8", "list al 12 9 8", "TC al 12 9 8", "T bl 12 9", "TBC a 9 8",
        "list bl 11", "TBCN a 2", "TCN abl 2", "TBC ab 2 13", "TCN al 2", "TBCN ab 2", "T b 4"};

    /** While warming up: what is drawn into with GSR 2 when it is off, or without when it is on (drivers finish a shader for one picture or two), or 0. */
    private static int other;
    private static int warmFbo;

    private static int otherFbo() {
        if (motion) {
            return fbo(FIRST, side, true);
        }
        if (warmFbo == 0) {
            int was = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            warmFbo = GL30.glGenFramebuffers();
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, warmFbo);
            DRAW.clear();
            for (int i = 0; i < 2; i++) {
                GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0 + i, GL11.GL_TEXTURE_2D, texture(format(pack.of(i, "Format"), GL11.GL_RGBA8, false), 16, 16, false, true), 0);
                DRAW.put(GL30.GL_COLOR_ATTACHMENT0 + i);
            }
            GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL11.GL_TEXTURE_2D, texture(GL14.GL_DEPTH_COMPONENT24, 16, 16, true, false), 0);
            DRAW.flip();
            GL20.glDrawBuffers(DRAW);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, was);
        }
        return warmFbo;
    }

    private static void speck(String has) {
        Tessellator t = Tessellator.instance;
        t.startDrawingQuads();
        if (has.contains("B")) {
            t.setBrightness(0);
        }
        if (has.contains("C")) {
            t.setColorOpaque_I(0xFFFFFF);
        }
        if (has.contains("N")) {
            t.setNormal(0.0F, 1.0F, 0.0F);
        }
        for (int i = 0; i < 4; i++) {
            t.addVertexWithUV(0.0, 0.0, 0.0, 0.0, 0.0);
        }
        t.draw();
    }

    private static void able(int what, boolean on) {
        if (on) {
            GL11.glEnable(what);
        } else {
            GL11.glDisable(what);
        }
    }

    private static void warmTorch(Minecraft mc) {
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        GL11.glPushMatrix();
        GL11.glScalef(0.0F, 0.0F, 0.0F);
        mc.getTextureManager().bindTexture(TextureMap.locationBlocksTexture);
        GL11.glEnable(GL12.GL_RESCALE_NORMAL);
        mc.entityRenderer.enableLightmap(0.0);
        RenderHelper.enableStandardItemLighting();
        for (int way = 0; way < 4; way++) {
            able(GL11.GL_CULL_FACE, (way & 1) == 0);
            able(GL11.GL_BLEND, (way & 2) != 0);
            McplusHeldTorch.draw(mc, new RenderBlocks(mc.theWorld), mc.thePlayer, new ItemStack(Block.torchWood));
        }
        RenderHelper.disableStandardItemLighting();
        GL11.glPopMatrix();
        GL11.glPopAttrib();
    }

    static void use(int kind) {
        if (!drawing || inShadow) {
            return;
        }
        if (kind != current) {
            McplusShaderTest.mark(kind + 1);
        }
        current = kind;
        // Silver Shaders mark what glows in the picture's alpha: nothing see-through may write there
        boolean alpha = !gameFog() || kind < 0 || kind == McplusShaderPack.TERRAIN || kind == McplusShaderPack.BLOCK || kind == McplusShaderPack.ENTITIES
            || kind == McplusShaderPack.EYES || kind == McplusShaderPack.GLINT || kind == McplusShaderPack.HAND;
        if (alpha != alphaOn) {
            alphaOn = alpha;
            GL11.glColorMask(true, true, true, alpha);
        }
        McplusShaderPack.Program p = kind < 0 ? null : pack.gbuffers[kind];
        int f = other != 0 ? other : sampled[0] != 0 ? sampled[0] : fbo(p == null || !motion && gameFog() ? FIRST : p.draw, side, true);
        if (f != boundFbo) {
            boundFbo = f;
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, f);
        }
        if (p != bound || p == null) {
            bound = p;
            program(p);
        }
    }

    private static final java.util.Set<String> PROBED = new java.util.HashSet<String>();
    private static final boolean PROBE = Boolean.getBoolean("mcplus.probe");
    private static String probing;
    private static long probeAt;

    static void probe(String arrays) {
        if (!PROBE || !drawing && !inShadow) {
            return;
        }
        String k = (inShadow ? "shadow " : "") + "kind " + current + " " + arrays + (GL11.glIsEnabled(3008) ? " alpha" : "") + (GL11.glIsEnabled(3042) ? " blend" : "") + (GL11.glGetInteger(2900) == 7424 ? " flat" : " smooth")
            + (GL11.glIsEnabled(2884) ? " cull" : "") + (GL11.glIsEnabled(2912) ? " fog" : "") + (GL11.glIsEnabled(2896) ? " light" : "") + (GL11.glIsEnabled(2977) ? " norm" : "") + (GL11.glIsEnabled(32826) ? " resc" : "")
            + (GL11.glIsEnabled(3553) ? " tex" : "") + (GL11.glIsEnabled(32823) ? " poly" : "") + (GL11.glIsEnabled(2903) ? " colmat" : "") + (alphaOn ? " aOn" : "") + " df" + GL11.glGetInteger(2932) + (GL11.glIsEnabled(2929) ? "" : " nodepth");
        if (PROBED.add(k)) {
            GL11.glFinish();
            probing = k;
            probeAt = System.nanoTime();
        }
    }

    static void probed() {
        if (probing != null) {
            GL11.glFinish();
            System.out.println(String.format("PROBE %.1f ms %s [%s]", (System.nanoTime() - probeAt) / 1.0E6, probing, McplusHitch.label));
            probing = null;
        }
    }

    private static boolean alphaOn = true;

    static int using() {
        return current;
    }

    /**
     * Tessellator is about to draw: lines and plain colours, which have no texture, need the program for those.
     * Returns the kind to go back to afterwards, or -2 when nothing changed.
     */
    static int plain() {
        if (inShadow || current < 0 || current == McplusShaderPack.BASIC || current == McplusShaderPack.SKY_BASIC) {
            return -2;
        }
        int was = current;
        use(McplusShaderPack.BASIC);
        return was;
    }

    /** A mob's red flash or creeper's white: true when the program colours it (then the second drawing is not needed). */
    static boolean tint(float r, float g, float b, float a) {
        if (!drawing || inShadow || bound == null || bound.entityColor < 0) {
            return false;
        }
        set("entityColor", r, g, b, a);
        GL20.glUniform4f(bound.entityColor, r, g, b, a);
        return true;
    }

    static void noTint() {
        float[] c = VALUES.get("entityColor");
        if (c[3] != 0.0F) {
            c[3] = 0.0F;
            if (bound != null && bound.entityColor >= 0) {
                GL20.glUniform4f(bound.entityColor, c[0], c[1], c[2], 0.0F);
            }
        }
    }

    /** Something of the game's the pack does itself or doesn't want (shaders.properties). */
    static boolean off(String what) {
        return drawing && pack.off(what);
    }

    static float sunTilt() {
        return drawing ? pack.number("sunPathRotation", 0.0F) : 0.0F;
    }

    /** The pack makes real shadows, or its shadow map is being drawn: no round ones under mobs. */
    static boolean shadows() {
        return inShadow || drawing && shadowRes != 0;
    }

    private static void copyDepth(int i) {
        if (i == 1 && depth[1] != 0 && sampled[0] != 0) { // (samples can't be copied into a texture)
            int f = boundFbo, one = McplusShaderFx.single(sampled[0], w, h);
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, f);
            bind(DEPTH1, one);
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
        } else if (depth[i] != 0) {
            GL13.glActiveTexture(GL13.GL_TEXTURE0 + (i == 1 ? DEPTH1 : DEPTH2)); // where it is bound already
            GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, w, h);
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
        }
    }

    /** The land, mobs and particles behind water are there; the hand comes next. */
    static void beforeHand() {
        copyDepth(2);
        occlusionLater = VALUES.get("isEyeInWater")[0] == 0.0F && depth[1] != 0 && sampled[0] == 0;
        if (!occlusionLater) {
            occlusion(0);
        }
    }

    private static boolean occlusionLater;

    /** Water, glass and portals are drawn: corners are darkened now, so that they can be fainter behind those. */
    static void seeThroughDone() {
        if (occlusionLater) {
            occlusionLater = false;
            occlusion(depth[0]);
        }
    }

    private static void occlusion(int front) {
        float in = VALUES.get("isEyeInWater")[0], ao = gameFog() && !McplusIso.active ? pack.number("ambientOcclusion", 0.0F) / 100.0F * (in == 0.0F ? 1.0F : in == 1.0F ? 0.35F : 0.0F) : 0.0F; // (none in lava)
        if (ao > 0.0F) {
            use(-1);
            GL20.glUseProgram(0);
            McplusShaders.begin();
            McplusShaderFx.occlusion(front != 0 ? depth[1] : sampled[0] != 0 ? McplusShaderFx.single(sampled[0], w, h) : depth[0], front, sampled[0] != 0 ? sampled[0] : fbo(FIRST, side, false), w, h, VALUES.get("gbufferProjection"),
                VALUES.get("gbufferProjectionInverse"), ao, in == 0.0F ? 0.0F : GL11.glGetFloat(GL11.GL_FOG_DENSITY));
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, boundFbo); // popping the state sets the draw buffer it was saved with
            McplusShaders.end();
            resume();
        }
    }

    /** Light and mist in the air, over everything but the hand, labels and rain. */
    static void inTheAir() {
        air();
        smoke();
        lightFog();
        float dust = gameFog() && !McplusIso.active && VALUES.get("isEyeInWater")[0] == 0.0F && VALUES.get("blindness")[0] == 0.0F ? pack.number("lightDust", 0.0F) / 100.0F : 0.0F;
        if (dust > 0.0F) {
            use(McplusShaderPack.BASIC);
            McplusDust.draw(Minecraft.getMinecraft().theWorld, camX, camY, camZ, VALUES.get("gbufferModelViewInverse"), VALUES.get("frameTimeCounter")[0], dust);
        }
        motionBlur();
    }

    /** From a place round the camera to where it was on the screen a frame ago. */
    private static float[] back() {
        float[] s = VALUES.get("silverStep"), step = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, s[0], s[1], s[2], 1};
        return times(times(VALUES.get("gbufferPreviousProjection"), VALUES.get("gbufferPreviousModelView")), step);
    }

    /** Motion Blur: as long as a camera's picture of 1/60 second at 100%, whatever the frame rate. */
    private static void motionBlur() {
        float much = pack.number("motionBlur", 0.0F) / 100.0F, dt = VALUES.get("frameTime")[0];
        if (much == 0.0F || !gameFog() || McplusIso.active || fresh || dt <= 0.0F) {
            return;
        }
        float[] back = times(back(), times(VALUES.get("gbufferModelViewInverse"), VALUES.get("gbufferProjectionInverse")));
        use(-1);
        GL20.glUseProgram(0);
        McplusShaders.begin();
        McplusShaderFx.blur(sampled[0] != 0 ? McplusShaderFx.single(sampled[0], w, h) : depth[0], sampled[0] != 0 ? sampled[0] : fbo(FIRST, side, false), w, h, VALUES.get("gbufferProjectionInverse"), back, much * 0.0167F / dt);
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, boundFbo);
        McplusShaders.end();
        resume();
    }

    private static final float[] SPOT_HOW = new float[McplusShaderFx.SPOTS * 3];
    private static final float[] SPOT_AT = new float[McplusShaderFx.SPOTS * 4], SPOT_COLOUR = new float[McplusShaderFx.SPOTS * 3], SPOT_BEAM = new float[McplusShaderFx.SPOTS * 3];

    private static int spot(int n, double x, double y, double z, float far, float r, float g, float b, double bx, double by, double bz) {
        if (n == McplusShaderFx.SPOTS) {
            return n;
        }
        SPOT_AT[n * 4] = (float) (x - camX);
        SPOT_AT[n * 4 + 1] = (float) (y - camY);
        SPOT_AT[n * 4 + 2] = (float) (z - camZ);
        SPOT_AT[n * 4 + 3] = far;
        SPOT_COLOUR[n * 3] = r;
        SPOT_COLOUR[n * 3 + 1] = g;
        SPOT_COLOUR[n * 3 + 2] = b;
        SPOT_BEAM[n * 3] = (float) bx;
        SPOT_BEAM[n * 3 + 1] = (float) by;
        SPOT_BEAM[n * 3 + 2] = (float) bz;
        SPOT_HOW[n * 3] = 0.0F;
        SPOT_HOW[n * 3 + 1] = 1.6F;
        SPOT_HOW[n * 3 + 2] = far;
        return n + 1;
    }

    /** Light Fog: the ender dragon's eyes and mouth, End crystals, then the nearest lamps. */
    private static void lightFog() {
        float in = VALUES.get("isEyeInWater")[0], dust = gameFog() ? pack.number("lightFog", 0.0F) / 100.0F : 0.0F;
        if (dust == 0.0F && !(gameFog() && McplusChunkVbo.portals) || McplusIso.active || in > 1.0F || VALUES.get("blindness")[0] > 0.0F) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        float partial = partialNow;
        int n = 0;
        java.util.List<Entity> crystals = new java.util.ArrayList<Entity>();
        for (Object o : mc.theWorld.loadedEntityList) {
            if (dust == 0.0F) {
                break; // only nether portals
            }
            if (o instanceof EntityDragon && n + 3 <= McplusShaderFx.SPOTS && ((EntityDragon) o).deathTicks == 0) {
                EntityDragon d = (EntityDragon) o;
                EntityDragonPart head = d.dragonPartHead, body = d.dragonPartBody;
                double x = head.lastTickPosX + (head.posX - head.lastTickPosX) * partial, y = head.lastTickPosY + (head.posY - head.lastTickPosY) * partial, z = head.lastTickPosZ + (head.posZ - head.lastTickPosZ) * partial;
                double fx = head.posX - body.posX, fy = (head.posY - body.posY) * 0.5, fz = head.posZ - body.posZ, len = Math.sqrt(fx * fx + fy * fy + fz * fz);
                if (len < 0.1) {
                    continue;
                }
                fx /= len;
                fy /= len;
                fz /= len;
                double flat = Math.max(0.1, Math.sqrt(fx * fx + fz * fz)), sx = -fz / flat * 0.6, sz = fx / flat * 0.6;
                n = spot(n, x + sx - fx, y + 1.9, z + sz - fz, 44.0F, 1.6F * dust, 0.4F * dust, 2.2F * dust, fx, fy, fz);
                n = spot(n, x - sx - fx, y + 1.9, z - sz - fz, 44.0F, 1.6F * dust, 0.4F * dust, 2.2F * dust, fx, fy, fz);
                n = spot(n, x, y + 0.9, z, 26.0F, 1.8F * dust, 0.4F * dust, 1.8F * dust, fx, fy - 0.25, fz);
            } else if (o instanceof EntityEnderCrystal) {
                crystals.add((Entity) o);
            }
        }
        crystals.sort((a, b) -> Double.compare(a.getDistanceSq(camX, camY, camZ), b.getDistanceSq(camX, camY, camZ)));
        for (Entity e : crystals) {
            float much = (float) Math.max(0.0, Math.min(1.0, (160.0 - Math.sqrt(e.getDistanceSq(camX, camY, camZ))) / 32.0)) * dust;
            n = much > 0.0F ? spot(n, e.posX, e.posY + 1.2, e.posZ, 13.0F, 0.6F * much, 0.17F * much, 0.8F * much, 0.0, 0.0, 0.0) : n;
        }
        boolean traced = blocks() && VALUES.get("silverCast")[0] > 0.0F;
        if (traced) {
            int from = n;
            float[] back = VALUES.get("gbufferModelViewInverse"), proj = VALUES.get("gbufferProjection");
            boolean portals = dust == 0.0F;
            float day = VALUES.get("silverSky")[0] * eyeSky / 240.0F * Math.max(0.0F, Math.min(1.0F, (mc.theWorld.getSunBrightness(partial) - 0.2F) * 1.5F));
            n = McplusCastLight.fog(mc.theWorld, camX, camY, camZ, new float[] {-back[8], -back[9], -back[10]}, Math.atan(Math.sqrt(1.0 / (proj[0] * proj[0]) + 1.0 / (proj[5] * proj[5]))), in > 0.0F,
                SPOT_AT, SPOT_COLOUR, SPOT_HOW, SPOT_BEAM, rayDistance(), portals ? 0.15F : dust, n, McplusShaderFx.SPOTS, portals, Math.max(1.0, 2.0 * VALUES.get("silverIntensity")[0]), day);
            float beams = rays("CAST_LIGHT") ? pack.number("rayLight", 100.0F) / 100.0F : 1.0F;
            for (int i = from * 3; i < n * 3; i++) {
                SPOT_COLOUR[i] *= 0.65F * beams;
            }
        }
        if (n == 0) {
            return;
        }
        float[] inv = VALUES.get("gbufferModelViewInverse");
        use(-1);
        GL20.glUseProgram(0);
        McplusShaders.begin();
        McplusShaderFx.lightFog(sampled[0] != 0 ? McplusShaderFx.single(sampled[0], w, h) : depth[0], sampled[0] != 0 ? sampled[0] : fbo(FIRST, side, false), w, h,
            times(inv, VALUES.get("gbufferProjectionInverse")), VALUES.get("silverCamera"), n, SPOT_AT, SPOT_COLOUR, SPOT_BEAM, SPOT_HOW, traced);
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, boundFbo);
        McplusShaders.end();
        resume();
    }

    /** The camera is in water that Silver Shaders draw hazy. */
    static boolean underWater() {
        return on() && gameFog() && VALUES.get("isEyeInWater")[0] == 1.0F;
    }

    private static float room;

    /** A window's rays, which come and go slowly, as does what changes about them. */
    private static final class Ray {
        McplusBounce.Opening o;
        float level, r, g, b, far;
        boolean there;
    }

    private static final Map<java.util.List<Object>, Ray> RAYS = new HashMap<java.util.List<Object>, Ray>();

    /** The windows with rays, nearest first, as McplusShaderFx.smoke wants them; null: none. None from inside a room. */
    private static float[][] windows() {
        float dt = VALUES.get("frameTime")[0], in = McplusBounce.indoors(camX, camY, camZ), soon = fresh ? 1.0F : 1.0F - (float) Math.exp(-dt / 0.6F);
        room += (in - room) * soon;
        if (fresh) {
            RAYS.clear();
        }
        for (Ray l : RAYS.values()) {
            l.there = false;
        }
        for (McplusBounce.Opening o : McplusBounce.openings) {
            Ray l = RAYS.get(java.util.Arrays.<Object>asList(o.x, o.y, o.z, o.side));
            if (l == null) {
                RAYS.put(java.util.Arrays.<Object>asList(o.x, o.y, o.z, o.side), l = new Ray());
                l.r = o.r;
                l.g = o.g;
                l.b = o.b;
                l.far = o.far;
            }
            l.o = o;
            l.there = true;
            l.r += (o.r - l.r) * soon;
            l.g += (o.g - l.g) * soon;
            l.b += (o.b - l.b) * soon;
            l.far += (o.far - l.far) * soon;
        }
        float[] m = VALUES.get("gbufferModelViewInverse");
        java.util.List<Ray> near = new java.util.ArrayList<Ray>();
        for (java.util.Iterator<Ray> it = RAYS.values().iterator(); it.hasNext();) {
            Ray l = it.next();
            l.level = Math.max(0.0F, Math.min(1.0F, l.level + (l.there ? dt : -dt))); // (a second from nothing to all)
            if (!l.there && l.level == 0.0F) {
                it.remove();
                continue;
            }
            double x = l.o.x - camX, y = l.o.y - camY, z = l.o.z - camZ;
            if (x * x + y * y + z * z < 56.0 * 56.0 && -(x * m[8] + y * m[9] + z * m[10]) > -14.0) {
                near.add(l);
            }
        }
        if (near.isEmpty() || room > 0.99F) {
            return null;
        }
        near.sort((a, b) -> Double.compare(distance(a.o), distance(b.o)));
        int n = Math.min(near.size(), McplusShaderFx.WINDOWS);
        double most = near.size() > n ? Math.sqrt(distance(near.get(n).o)) : 56.0; // (the last ones grow from nothing)
        float[][] out = {new float[n * 4], new float[n * 4], new float[n * 4]};
        for (int i = 0; i < n; i++) {
            Ray l = near.get(i);
            McplusBounce.Opening o = l.o;
            float way = (float) Math.min(1.0, (most - Math.sqrt(distance(o))) / (most * 0.6)), top = Math.max(l.r, Math.max(l.g, l.b));
            float much = (1.0F - room) * way * way * (3.0F - 2.0F * way) * l.level * l.level * (3.0F - 2.0F * l.level) * Math.min(1.0F, (float) Math.sqrt(Math.sqrt(top))); // (many lamps in a room are little more than one)
            float[] at = {(float) (o.x - camX), (float) (o.y - camY), (float) (o.z - camZ), o.wide}, colour = {much * (float) Math.pow(l.r / top, 1.5), much * (float) Math.pow(l.g / top, 1.5), much * (float) Math.pow(l.b / top, 1.5), l.far};
            System.arraycopy(at, 0, out[0], i * 4, 4);
            System.arraycopy(colour, 0, out[1], i * 4, 4);
            out[2][i * 4 + (o.side < 2 ? 0 : o.side < 4 ? 2 : 1)] = o.side % 2 == 0 ? 1.0F : -1.0F;
            out[2][i * 4 + 3] = o.high;
        }
        return out;
    }

    private static double distance(McplusBounce.Opening o) {
        return (o.x - camX) * (o.x - camX) + (o.y - camY) * (o.y - camY) + (o.z - camZ) * (o.z - camZ);
    }

    /** Nether Smoke; in the overworld Night Window Rays. */
    private static void smoke() {
        World world = Minecraft.getMinecraft().theWorld;
        boolean nether = world.provider.dimensionId == -1;
        float much = nether ? pack.number("netherHaze", 0.0F) / 100.0F : windowRays(world, partialNow) * VALUES.get("silverCast")[0];
        float[][] windows = nether || much == 0.0F ? null : windows();
        if (much == 0.0F || !nether && windows == null || !gameFog() || McplusIso.active || VALUES.get("isEyeInWater")[0] != 0.0F || VALUES.get("blindness")[0] > 0.0F) {
            return;
        }
        use(-1);
        GL20.glUseProgram(0);
        McplusShaders.begin();
        McplusShaderFx.smoke(sampled[0] != 0 ? McplusShaderFx.single(sampled[0], w, h) : depth[0], sampled[0] != 0 ? sampled[0] : fbo(FIRST, side, false), w, h,
            times(VALUES.get("gbufferModelViewInverse"), VALUES.get("gbufferProjectionInverse")), VALUES.get("silverCamera"), new float[] {(float) mod(camX, 4096.0), (float) camY, (float) mod(camZ, 4096.0)}, VALUES.get("frameTimeCounter")[0], much, VALUES.get("silverCast")[0], rays("CAST_LIGHT") ? (float) Math.sqrt(pack.number("globalLight", 0.0F) / 100.0F) : 0.0F, windows);
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, boundFbo);
        McplusShaders.end();
        resume();
    }

    /** God rays and mist: what hangs in the air between the camera and the land. */
    private static void air() {
        float in = VALUES.get("isEyeInWater")[0], sunAngle = VALUES.get("sunAngle")[0], up = VALUES.get("shadowAngle")[0], dry = 1.0F - VALUES.get("rainStrength")[0];
        if (!gameFog() || McplusIso.active || in > 1.0F || VALUES.get("silverSky")[0] == 0.0F || VALUES.get("blindness")[0] > 0.0F) {
            return;
        }
        float high = Math.max(0.0F, Math.min(1.0F, Math.min(up / 0.03F, (0.5F - up) / 0.03F))); // gone when sun and moon change places
        float rays = shadowRes == 0 ? 0.0F : pack.number("godRays", 0.0F) / 100.0F * high * (0.2F + 0.8F * dry);
        float dawn = Math.max(0.0F, 1.0F - Math.abs(sunAngle > 0.5F ? sunAngle - 1.0F : sunAngle) / 0.09F);
        // by day a thin haze over far land
        float haze = in > 0.0F ? 0.0F : pack.number("mist", 0.0F) / 100.0F * dry * Math.min(1.0F, eyeSky / 160.0F) * Math.max(0.0F, Math.min(1.0F, sunAngle < 0.5F ? (float) Math.sin(sunAngle * Math.PI * 2.0) * 6.0F : 0.0F));
        float mist = in > 0.0F ? 0.0F : pack.number("mist", 0.0F) / 100.0F * Math.max(dawn, wet * dry * 0.7F) * Math.min(1.0F, eyeSky / 160.0F); // (none in caves)
        if (rays < 0.01F && mist < 0.01F && haze < 0.01F) {
            return;
        }
        float low = sunAngle < 0.5F ? Math.max(0.0F, 1.0F - (float) Math.sin(sunAngle * Math.PI * 2.0) * 2.0F) : 0.0F;
        float[] colour = in > 0.0F ? new float[] {0.4F, 0.66F, 0.95F} : sunAngle < 0.5F ? new float[] {1.0F, 0.9F - 0.3F * low, 0.72F - 0.4F * low} : new float[] {0.22F, 0.28F, 0.42F};
        float[] fog = VALUES.get("fogColor"), light = new float[3], l = VALUES.get("shadowLightPosition"), inv = VALUES.get("gbufferModelViewInverse");
        for (int i = 0; i < 3; i++) {
            light[i] = (inv[i] * l[0] + inv[4 + i] * l[1] + inv[8 + i] * l[2]) / 100.0F;
            colour[i] *= rays * (1.0F + low * 0.6F);
        }
        float[] at = {0.0F, 0.0F, 0.0F}, proj = VALUES.get("gbufferProjection"); // where the sun is on the screen
        if (in == 0.0F && sunAngle < 0.5F && l[2] < -1.0F) {
            float cw = -l[2];
            at = new float[] {(proj[0] * l[0] + proj[8] * l[2]) / cw * 0.5F + 0.5F, (proj[5] * l[1] + proj[9] * l[2]) / cw * 0.5F + 0.5F, dry * (0.45F + 0.55F * low) / Math.max(1.0F, (float) Math.pow(pack.number("godRays", 0.0F) / 50.0F, 0.25))}; // (above 50% the glow round the sun grows less than the beams, or it is blown out)
        }
        use(-1);
        GL20.glUseProgram(0);
        McplusShaders.begin();
        McplusShaderFx.air(sampled[0] != 0 ? McplusShaderFx.single(sampled[0], w, h) : depth[0], sampled[0] != 0 ? sampled[0] : fbo(FIRST, side, false), w, h,
            times(inv, VALUES.get("gbufferProjectionInverse")), VALUES.get("silverShadow"), VALUES.get("silverTexel"), shadowRes == 0 ? 0 : shadowTex[0], light, colour, fog, mist,
            VALUES.get("cameraPosition"), VALUES.get("frameTimeCounter")[0], in > 0.0F ? 56.0F : Math.min(96.0F, pack.number("shadowDistance", 96.0F) * 0.8F), in > 0.0F ? VALUES.get("silverSurface")[0] : 0.0F, at, in > 0.0F ? 0.0F : pack.number("lightDust", 0.0F) / 100.0F, haze,
            VALUES.get("skyColor"), sunAngle < 0.5F ? light : new float[] {-light[0], -light[1], -light[2]}, in > 0.0F ? new float[4] : VALUES.get("silverDusk"));
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, boundFbo);
        McplusShaders.end();
        resume();
    }

    /** Everything solid is drawn: the deferred passes, before water and glass. */
    static void solidsDone() {
        copyDepth(1);
        if (!pack.deferred.isEmpty()) {
            passes(pack.deferred);
            shared();
        }
        use(-1);
    }

    private static void passes(List<McplusShaderPack.Program> l) {
        GL20.glUseProgram(0);
        McplusShaders.begin();
        McplusIso.endWorld(); // no clip planes on the full-screen passes
        GL11.glColorMask(true, true, true, true);
        for (McplusShaderPack.Program p : l) {
            screen(p);
            int mask = 0;
            for (int d : p.draw) {
                mask |= 1 << d;
            }
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo(p.draw, side ^ mask, false));
            program(p);
            McplusShaders.quad();
            side ^= mask;
        }
        GL20.glUseProgram(0);
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, boundFbo); // popping the state sets the draw buffer it was saved with
        McplusShaders.end();
        bound = null;
        boundFbo = 0;
    }

    /** The picture buffers as they are now on the units full-screen programs read, with smaller copies where asked for. */
    private static void screen(McplusShaderPack.Program p) {
        for (int i = 0; i < COLOURS; i++) {
            if ((used >> i & 1) != 0) {
                bind(bufferUnit(i, true), tex[i][side >> i & 1]);
                if ((p.mips >> i & 1) != 0) {
                    GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
                }
            }
        }
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
    }

    /** The world is drawn: the composite passes, then the final one onto the window. */
    static void finish(Minecraft mc) {
        use(-1);
        McplusShaderTest.mark(McplusShaderTest.FINISH);
        McplusShaderTest.take();
        if (McplusIso.active) {
            McplusIso.places(sampled[0], sampled[0] != 0 ? 0 : fbo(FIRST, side, true), w, h);
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, boundFbo);
        }
        if (pbo[0] != 0) {
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, pbo[frame & 1]);
            GL11.glReadPixels(w / 2, h / 2, 1, 1, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, 0L);
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
        }
        if (!pack.composite.isEmpty()) {
            passes(pack.composite);
            use(-1);
        }
        if (sampled[0] != 0) {
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, sampled[0]);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, fbo(FIRST, side, true));
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, sampled[0]); // (making the other one binds both)
            GL30.glBlitFramebuffer(0, 0, w, h, 0, 0, w, h, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, sampled[0]);
        }
        McplusShaders.begin();
        GL11.glColorMask(true, true, true, true);
        if (pack.last != null && pack.samplers.contains("silverGlow") && pack.number("bloom", 0.0F) > 0.0F) {
            bind(NOISE, McplusShaderFx.glow(tex[0][side & 1], w, h));
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
        }
        if (gameFog() && !McplusIso.active && pack.number("eyeAdapt", 0.0F) > 0.0F) {
            McplusShaderFx.meter(tex[0][side & 1]);
        }
        int small = McplusUpscale.on() ? McplusUpscale.begin(w, h, mc.displayWidth, mc.displayHeight) : -1;
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, small >= 0 ? small : McplusMsaa.activeFbo());
        GL11.glViewport(0, 0, small >= 0 ? w : mc.displayWidth, small >= 0 ? h : mc.displayHeight);
        OpenGlHelper.setActiveTexture(OpenGlHelper.lightmapTexUnit);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        if (pack.last != null) {
            screen(pack.last);
            program(pack.last);
        } else {
            bind(0, tex[0][side & 1]);
        }
        McplusShaders.quad();
        GL20.glUseProgram(0);
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, boundFbo);
        McplusShaders.end();
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, McplusMsaa.activeFbo());
        if (small >= 0) {
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            McplusShaderTest.mark(McplusShaderTest.UPSCALE);
            McplusUpscale.finish(McplusMsaa.activeFbo(), depth[0], nudged ? tex[1][side >> 1 & 1] : 0);
        }
        McplusShaderTest.window();
        GL11.glViewport(0, 0, mc.displayWidth, mc.displayHeight);
        for (int i = 2; i < LAST_UNIT; i++) {
            bind(i, 0);
        }
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        McplusShaderTest.mark(McplusShaderTest.REST);
        drawing = false;
        current = -1;
        bound = null;
        boundFbo = 0;
    }

    // ---- the shadow map

    /** Longest time a shadow map is used for (the light moves slowly, and the camera's own movement is allowed for). */
    private static final long SHADOW_EVERY = Boolean.getBoolean("mcplus.everyshadow") ? 0L : 15000000L;
    private static long shadowAt;
    private static float[] shadowTurn = new float[16];
    private static double shadowX, shadowY, shadowZ;
    private static float shadowReach;
    static int shadowMaps, shadowSections; // for the self-test
    /** Self-test: the shadow map as if the player stood this far away (shadows must not change). */
    static double shadowMoved;

    /** World to light: the day's angle, then the pack's tilt (column by column, as OpenGL has it). */
    private static float[] turn(float angle, float tilt) {
        return times(rotation(angle, 2), rotation(tilt, 0));
    }

    /** Rotation by an angle in degrees about x (0) or z (2). */
    private static float[] rotation(float angle, int axis) {
        float c = (float) Math.cos(Math.toRadians(angle)), s = (float) Math.sin(Math.toRadians(angle));
        return axis == 0 ? new float[] {1, 0, 0, 0, 0, c, s, 0, 0, -s, c, 0, 0, 0, 0, 1} : new float[] {c, s, 0, 0, -s, c, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
    }

    static float[] times(float[] a, float[] b) {
        float[] o = new float[16];
        for (int c = 0; c < 4; c++) {
            for (int r = 0; r < 4; r++) {
                for (int k = 0; k < 4; k++) {
                    o[c * 4 + r] += a[k * 4 + r] * b[c * 4 + k];
                }
            }
        }
        return o;
    }

    private static double mod(double v, double by) {
        double r = v % by;
        return r < 0 ? r + by : r;
    }

    private static void load(int mode, float[] m) {
        GL11.glMatrixMode(mode);
        FB.clear();
        FB.put(m).flip();
        GL11.glLoadMatrix(FB);
    }

    private static void shadow(Minecraft mc, float partial, float[] turn, boolean sunUp, float[] sun, double x, double y, double z) {
        if (shadowRes == 0) {
            return;
        }
        float d = Math.max(8.0F, pack.number("shadowDistance", pack.number("shadowMapHalfPlane", 160.0F)));
        if (gameFog()) {
            shadows(mc, partial, turn, sunUp, sun, x, y, z, d);
            return;
        }
        double mx = x + shadowMoved, my = y, mz = z + shadowMoved * 0.6; // the middle of the map
        float back = 100.0F, far = 256.0F;
        boolean iso = McplusIso.active;
        if (iso) { // round the middle of the picture, as far as it shows
            mx = McplusIso.cx;
            my = McplusIso.cy;
            mz = McplusIso.cz;
            double tall = McplusIso.zoom / Math.max(0.3, Math.sin(Math.toRadians(McplusIso.pitch))), across = McplusIso.zoom * mc.displayWidth / (double) mc.displayHeight;
            d = (float) Math.min(600.0, Math.max(tall, across) * 1.25 + 16.0);
            back = d + 80.0F;
            far = d * 2.0F + 200.0F;
        }
        long now = System.nanoTime();
        boolean again = shadowAt == 0L || now - shadowAt >= SHADOW_EVERY || d != shadowReach || Math.abs(mx - shadowX) + Math.abs(my - shadowY) + Math.abs(mz - shadowZ) > 16.0;
        if (again) {
            shadowAt = now;
            // straight up becomes towards the light, some way off
            float[] t = times(rotation(90.0F, 0), sunUp ? turn : times(rotation(180.0F, 2), turn));
            t[14] -= back;
            shadowTurn = t;
            shadowX = mx;
            shadowY = my;
            shadowZ = mz;
            shadowReach = d;
        }
        // moved in whole steps, so shadow edges don't crawl as the player walks; from an older map's place when kept
        double step = Math.max(0.01, pack.number("shadowIntervalSize", 2.0F));
        float[] move = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, (float) (mod(shadowX, step) - step / 2 + x - shadowX), (float) (mod(shadowY, step) - step / 2 + y - shadowY),
            (float) (mod(shadowZ, step) - step / 2 + z - shadowZ), 1};
        float[] view = times(shadowTurn, move);
        float near = 0.05F;
        float[] proj = {1.0F / d, 0, 0, 0, 0, 1.0F / d, 0, 0, 0, 0, -2.0F / (far - near), 0, 0, 0, -(far + near) / (far - near), 1};
        setMatrix("shadowModelView", view);
        setMatrix("shadowProjection", proj);
        if (!again) {
            return;
        }
        fill(mc, partial, view, proj, d, far, iso ? 160.0F : Math.min(d, 48.0F), sunUp, sun, x, y, z, 0, 0, shadowRes);
    }

    // Silver Shaders: four maps in one picture, each twice as wide as the last and as fine as its part of the picture. They
    // are laid on the world, not on the player: moved by whole pixels only, so shadows stay as they are when the player moves.

    /** Half as wide as these parts of Shadow Distance. */
    private static final float[] PARTS = {0.09F, 0.2F, 0.45F, 1.0F};
    /** Blocks from the camera towards the light and away from it that a map holds (what is nearer the light counts too). */
    private static final float DEEP = 320.0F;
    private static final float[][] maps = new float[4][];
    private static final double[][] mapAt = new double[4][3];
    /** The light's way the maps have now, and the place it turns round: both stay for a moment, or edges would never be still. */
    private static float[] heldTurn;
    private static float heldAngle;
    private static double heldX, heldY, heldZ;
    private static int nextMap;
    private static boolean mapDue;

    private static int nextMap() {
        nextMap = nextMap + 1 & 3;
        return nextMap % 2 == 0 ? 1 : nextMap == 1 ? 2 : 3;
    }

    private static void shadows(Minecraft mc, float partial, float[] turn, boolean sunUp, float[] sun, double x, double y, double z, float d) {
        boolean iso = McplusIso.active;
        double mx = x + shadowMoved, my = y, mz = z + shadowMoved * 0.6; // the middle of the maps
        if (iso) { // one map round the middle of the picture, as far as it shows
            mx = McplusIso.cx;
            my = McplusIso.cy;
            mz = McplusIso.cz;
            double tall = McplusIso.zoom / Math.max(0.3, Math.sin(Math.toRadians(McplusIso.pitch))), across = McplusIso.zoom * mc.displayWidth / (double) mc.displayHeight;
            d = (float) Math.min(600.0, Math.max(tall, across) * 1.25 + 16.0);
        }
        long now = System.nanoTime();
        boolean all = iso || shadowAt == 0L || d != shadowReach || Math.abs(mx - shadowX) + Math.abs(my - shadowY) + Math.abs(mz - shadowZ) > 16.0;
        float angle = (float) Math.toDegrees(Math.atan2(turn[1], turn[5]));
        if (all || Math.abs(MathHelper.wrapAngleTo180_float(angle - heldAngle)) > 0.05F || Math.abs(mx - heldX) + Math.abs(my - heldY) + Math.abs(mz - heldZ) > 64.0) {
            heldAngle = angle;
            heldTurn = times(rotation(90.0F, 0), sunUp ? turn : times(rotation(180.0F, 2), turn)); // straight up becomes towards the light
            heldX = Math.floor(mx);
            heldY = Math.floor(my);
            heldZ = Math.floor(mz);
        }
        boolean[] again = new boolean[4];
        if (all || now - shadowAt >= SHADOW_EVERY) {
            // the near one every time, the others in turns: 1 2 1 3, a frame later each, or every few frames took longer than the rest
            for (int i = 0; i < (iso ? 1 : 4); i++) {
                again[i] = all || i == 0;
            }
            if (mapDue && !all) { // (few frames: the last one didn't get its turn)
                again[nextMap()] = true;
            }
            mapDue = !all;
            shadowAt = now;
            shadowX = mx;
            shadowY = my;
            shadowZ = mz;
            shadowReach = d;
        } else if (mapDue) {
            mapDue = false;
            again[nextMap()] = true;
        }
        float[] out = VALUES.get("silverShadow"), texel = VALUES.get("silverTexel");
        int wide = iso ? shadowRes : shadowRes / 2;
        for (int i = 0; i < 4; i++) {
            float size = iso ? d : d * PARTS[i];
            float px = 2.0F * size / wide;
            texel[i] = iso && i > 0 ? 0.0F : px;
            if (iso && i > 0) {
                continue;
            }
            if (again[i]) {
                float[] m = heldTurn.clone();
                double ax = mx - heldX, ay = my - heldY, az = mz - heldZ;
                for (int k = 0; k < 3; k++) {
                    double at = m[k] * ax + m[4 + k] * ay + m[8 + k] * az;
                    m[12 + k] = (float) -(k < 2 ? Math.floor(at / px) * px : at);
                }
                maps[i] = m;
                mapAt[i][0] = heldX;
                mapAt[i][1] = heldY;
                mapAt[i][2] = heldZ;
            }
            float[] move = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, (float) (x - mapAt[i][0]), (float) (y - mapAt[i][1]), (float) (z - mapAt[i][2]), 1};
            float[] view = times(maps[i], move), proj = {1.0F / size, 0, 0, 0, 0, 1.0F / size, 0, 0, 0, 0, -1.0F / DEEP, 0, 0, 0, 0, 1};
            System.arraycopy(times(proj, view), 0, out, i * 16, 16);
            if (again[i]) {
                setMatrix("shadowModelView", view);
                setMatrix("shadowProjection", proj);
                pack.shadow.stamp = -1; // (once more in this frame)
                fill(mc, partial, view, proj, size, DEEP, i == 3 ? 0.0F : iso ? 160.0F : Math.min(size * 1.5F, 48.0F), sunUp, sun, x, y, z, iso ? 0 : (i & 1) * wide, iso ? 0 : (i >> 1) * wide, wide);
            }
        }
        set("silverWhole", iso ? 1 : 0);
    }

    /** Draws a map of what the light sees into a part of the picture (px, py, wide). d: half as wide as this many blocks. */
    private static void fill(Minecraft mc, float partial, float[] view, float[] proj, float d, float far, float mobs, boolean sunUp, float[] sun, double x, double y, double z, int px, int py, int wide) {
        shadowMaps++;
        inShadow = true;
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glPushMatrix();
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glPushMatrix();
        try {
            McplusIso.endWorld();
            load(GL11.GL_PROJECTION, proj);
            load(GL11.GL_MODELVIEW, view);
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, shadowFbo);
            GL11.glViewport(px, py, wide, wide);
            GL11.glScissor(px, py, wide, wide);
            GL11.glEnable(GL11.GL_SCISSOR_TEST);
            if (gameFog() && GLContext.getCapabilities().GL_ARB_depth_clamp) {
                GL11.glEnable(ARBDepthClamp.GL_DEPTH_CLAMP); // what is nearer the light than the map reaches throws its shadow all the same
            }
            GL11.glColorMask(true, true, true, true);
            GL11.glDepthMask(true);
            GL11.glClearColor(1.0F, 1.0F, 1.0F, 1.0F);
            GL11.glClear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
            if (mc.theWorld.provider.isHellWorld) {
                return; // no sky, no sun
            }
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            GL11.glDepthFunc(GL11.GL_LEQUAL);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glDisable(GL11.GL_BLEND);
            GL11.glDisable(GL11.GL_FOG);
            GL11.glEnable(GL11.GL_ALPHA_TEST);
            GL11.glAlphaFunc(GL11.GL_GREATER, 0.1F);
            GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
            shared();
            program(pack.shadow);
            mc.entityRenderer.enableLightmap(partial);
            mc.getTextureManager().bindTexture(TextureMap.locationBlocksTexture);
            float up = sunUp ? 1.0F : -1.0F;
            List<WorldRenderer> near0 = sections(mc.renderGlobal, view, d, far, x, y, z);
            shadowSections = near0.size();
            terrain(near0, 0, x, y, z, sun[0] * up, sun[1] * up, sun[2] * up);
            if (mobs > 0.0F) {
                things(mc, partial, mobs, x, y, z);
            }
            if (warmed != pack && gameFog()) {
                warmTorch(mc);
            }
            if (shadowTex[1] != 0) { // without water and glass
                GL13.glActiveTexture(GL13.GL_TEXTURE0 + SHADOW1);
                GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, shadowRes, shadowRes);
                GL13.glActiveTexture(GL13.GL_TEXTURE0);
            }
            mc.getTextureManager().bindTexture(TextureMap.locationBlocksTexture);
            mc.entityRenderer.enableLightmap(partial);
            terrain(near0, 1, x, y, z, 0, 0, 0);
            terrain(near0, 2, x, y, z, 0, 0, 0);
            mc.entityRenderer.disableLightmap(partial);
        } finally {
            GL20.glUseProgram(0);
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, McplusMsaa.activeFbo());
            GL11.glMatrixMode(GL11.GL_PROJECTION);
            GL11.glPopMatrix();
            GL11.glMatrixMode(GL11.GL_MODELVIEW);
            GL11.glPopMatrix();
            GL11.glPopAttrib();
            inShadow = false;
        }
    }

    private static final List<WorldRenderer> SECTIONS = new ArrayList<WorldRenderer>();

    /** The chunk sections that can throw a shadow on the map. */
    private static List<WorldRenderer> sections(RenderGlobal rg, float[] view, float d, float far, double x, double y, double z) {
        SECTIONS.clear();
        WorldRenderer[] all = rg.worldRenderers;
        int wide = rg.renderChunksWide, tall = rg.renderChunksTall, deep = rg.renderChunksDeep;
        float reach = d + 14.0F; // (a section's middle to its corner)
        for (int cz = 0; cz < deep; cz++) {
            for (int cx = 0; cx < wide; cx++) {
                WorldRenderer first = all[cz * tall * wide + cx];
                double dx = first.posX + 8 - x, dz = first.posZ + 8 - z;
                double mx = first.posX + 8 - shadowX, mz = first.posZ + 8 - shadowZ;
                if (mx * mx + mz * mz > (reach + far) * (reach + far)) {
                    continue;
                }
                int ground = -1;
                for (int cy = 0; cy < tall; cy++) {
                    WorldRenderer r = all[(cz * tall + cy) * wide + cx];
                    if (r.skipRenderPass[0] && r.skipRenderPass[1] && r.skipRenderPass[2]) {
                        continue;
                    }
                    double dy = r.posY + 8 - y;
                    if (Math.abs(view[0] * dx + view[4] * dy + view[8] * dz + view[12]) > reach || Math.abs(view[1] * dx + view[5] * dy + view[9] * dz + view[13]) > reach) {
                        continue;
                    }
                    double off = view[2] * dx + view[6] * dy + view[10] * dz + view[14];
                    if (off > 14.0 && !gameFog() || off < -far - 14.0F) {
                        continue;
                    }
                    if (ground < 0) {
                        ground = ground(r.worldObj, r.posX >> 4, r.posZ >> 4);
                    }
                    if (r.posY + 16 <= ground && McplusIso.cutY == Integer.MAX_VALUE) {
                        continue; // caves: the ground above and all round already shades them
                    }
                    SECTIONS.add(r);
                }
            }
        }
        return SECTIONS;
    }

    private static World groundOf;
    private static final long[] groundAt = new long[128 * 128];
    private static final int[] groundUntil = new int[128 * 128];
    private static final short[] grounds = new short[128 * 128];

    /** The lowest open ground of a chunk and the eight round it (at most about a second old). */
    private static int ground(World world, int cx, int cz) {
        int i = (cz & 127) << 7 | cx & 127, now = (int) (System.nanoTime() / 1000000L);
        long key = (long) cx << 32 | cz & 0xFFFFFFFFL;
        if (world != groundOf) {
            groundOf = world;
            java.util.Arrays.fill(groundAt, Long.MIN_VALUE);
        }
        if (groundAt[i] != key || now - groundUntil[i] > 0) {
            groundAt[i] = key;
            groundUntil[i] = now + 700 + (i * 7919 & 511); // (not all at once)
            grounds[i] = (short) findGround(world, cx, cz);
        }
        return grounds[i];
    }

    private static int findGround(World world, int cx, int cz) {
        int low = 256;
        for (int i = 0; i < 9 && low > 0; i++) {
            int ax = cx + i % 3 - 1, az = cz + i / 3 - 1;
            low = Math.min(low, world.chunkExists(ax, az) ? world.getChunkFromChunkCoords(ax, az).heightMapMinimum : 0);
        }
        return low;
    }

    private static IntBuffer ids = BufferUtils.createIntBuffer(4096);

    /** Draws a pass of the sections; with a light direction only the faces that look towards it. */
    private static void terrain(List<WorldRenderer> l, int pass, double x, double y, double z, float lx, float ly, float lz) {
        McplusChunkVbo.begin();
        McplusChunkVbo.towards(lx, ly, lz);
        if (ids.capacity() < l.size()) {
            ids = BufferUtils.createIntBuffer(l.size() * 2);
        }
        // sections share a matrix per 1024 blocks of world: mostly one group, four at a corner
        boolean[] done = new boolean[l.size()];
        for (int i = 0; i < done.length; i++) {
            if (done[i]) {
                continue;
            }
            WorldRenderer a = l.get(i);
            ids.clear();
            for (int k = i; k < done.length; k++) {
                WorldRenderer b = l.get(k);
                if (!done[k] && b.posXMinus == a.posXMinus && b.posYMinus == a.posYMinus && b.posZMinus == a.posZMinus) {
                    done[k] = true;
                    if (!b.skipRenderPass[pass]) {
                        ids.put(b.mcplusList(pass));
                    }
                }
            }
            int n = ids.position();
            if (n > 0) {
                GL11.glPushMatrix();
                GL11.glTranslatef((float) (a.posXMinus - x), (float) (a.posYMinus - y), (float) (a.posZMinus - z));
                McplusChunkVbo.drawAll(ids, 0, n);
                GL11.glPopMatrix();
            }
        }
        McplusChunkVbo.fromCamera();
        McplusChunkVbo.end();
    }

    /** Mobs, the player (in first person too), chests and so on. */
    private static void things(Minecraft mc, float partial, float reach, double x, double y, double z) {
        TileEntityRenderer.instance.cacheActiveRenderInfo(mc.theWorld, mc.getTextureManager(), mc.fontRenderer, mc.renderViewEntity, partial);
        RenderManager.instance.cacheActiveRenderInfo(mc.theWorld, mc.getTextureManager(), mc.fontRenderer, mc.renderViewEntity, mc.pointedEntityLiving, mc.gameSettings, partial);
        RenderManager.renderPosX = TileEntityRenderer.staticPlayerX = x;
        RenderManager.renderPosY = TileEntityRenderer.staticPlayerY = y;
        RenderManager.renderPosZ = TileEntityRenderer.staticPlayerZ = z;
        List<?> l = mc.theWorld.getLoadedEntityList();
        for (int i = 0; i < l.size(); i++) {
            Entity e = (Entity) l.get(i);
            if (e.getDistanceSq(x, y, z) < reach * reach && !e.isInvisible() && !McplusSpectator.hides(e) && !(e instanceof EntityPlayer && ((EntityPlayer) e).isPlayerSleeping())) {
                RenderManager.instance.renderEntity(e, partial);
            }
        }
        RenderHelper.enableStandardItemLighting();
        List<?> t = mc.renderGlobal.tileEntities;
        for (int i = 0; i < t.size(); i++) {
            TileEntity e = (TileEntity) t.get(i);
            if (e.getDistanceFrom(x, y, z) < reach * reach) {
                TileEntityRenderer.instance.renderTileEntity(e, partial);
            }
        }
        RenderHelper.disableStandardItemLighting();
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glEnable(GL11.GL_ALPHA_TEST);
    }
}
