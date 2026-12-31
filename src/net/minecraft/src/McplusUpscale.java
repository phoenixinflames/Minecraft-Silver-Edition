package net.minecraft.src;

import java.nio.ByteBuffer;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

/**
 * mcplus: FSR Upscaling. With shaders the world is drawn smaller, enlarged along its edges (EASU) and sharpened (RCAS).
 * The two shaders are AMD FidelityFX Super Resolution 1.0's, rewritten for this version of OpenGL. Its licence (MIT):
 *
 * Copyright (c) 2021 Advanced Micro Devices, Inc. All rights reserved.
 * Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated
 * documentation files (the "Software"), to deal in the Software without restriction, including without limitation the
 * rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to permit
 * persons to whom the Software is furnished to do so, subject to the following conditions:
 * The above copyright notice and this permission notice shall be included in all copies or substantial portions of the
 * Software.
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE
 * WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR
 * COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR
 * OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */
final class McplusUpscale {
    static final String[] NAMES = {"OFF", "FSR 1 Ultra Quality", "FSR 1 Quality", "FSR 1 Balanced", "FSR 1 Performance", "GSR 2 Native", "GSR 2 Quality", "GSR 2 Balanced", "GSR 2 Performance"};
    private static final int[] PERCENT = {100, 77, 67, 59, 50, 100, 67, 59, 50};
    static final int GSR = 5;
    static final String[] KINDS = {"OFF", "GSR 2", "FSR 1"}, FSR_STEPS = {"Performance", "Balanced", "Quality", "Ultra Quality"}, GSR_STEPS = {"Performance", "Balanced", "Quality", "Native"};

    /** 0 off, 1 GSR 2, 2 FSR 1 (the option's number has the quality in it too). */
    static int kind() {
        return McplusOptions.upscaling <= 0 || McplusOptions.upscaling >= PERCENT.length ? 0 : McplusOptions.upscaling >= GSR ? 1 : 2;
    }

    /** Quality from 0 (Performance) to 3; Quality at first. */
    static int step() {
        return kind() == 0 ? 2 : 3 - (McplusOptions.upscaling - 1) % 4;
    }

    static void choose(int kind, int step) {
        McplusOptions.upscaling = kind == 0 ? 0 : (kind == 1 ? GSR : 1) + 3 - step;
    }

    static String stepName() {
        return (kind() == 1 ? GSR_STEPS : FSR_STEPS)[step()] + " (" + PERCENT[McplusOptions.upscaling] + "%)";
    }
    /** 0 the small picture, 1 the enlarged one. */
    private static final int[] tex = new int[2], fbo = new int[2];
    private static int easu, rcas, smallW, smallH, bigW, bigH;
    private static boolean broken, deep;

    private McplusUpscale() {}

    /** The isometric picture is taken in tiles, each would be sharpened at its edges: that keeps the Render Scale. */
    static boolean on() {
        return McplusOptions.upscaling > 0 && McplusOptions.upscaling < PERCENT.length && !McplusIso.active && !broken
            && (McplusOptions.upscaling != GSR || temporal());
    }

    /** Frames build on each other (GSR 2): the camera moves by part of a pixel each frame and Silver Shaders draw what moved. Other packs don't, they get FSR 1 of the same size. (True in isometric mode too, which only doesn't use it: or the shaders would be made anew on the way in and out.) */
    static boolean temporal() {
        return (TEMPORAL || McplusOptions.upscaling >= GSR && McplusOptions.upscaling < PERCENT.length && McplusOptions.shaderPack.equals(McplusShaderPack.BUILT_IN) && !gsrBroken
            && org.lwjgl.opengl.GLContext.getCapabilities().OpenGL40);
    }

    /** The self-test's: movement and all without the upscaler. */
    private static final boolean TEMPORAL = Boolean.getBoolean("mcplus.temporal");
    private static boolean gsrBroken;

    // ---- GSR 2: Snapdragon Game Super Resolution 2 (resources/mcplus/gsr2_*.fsh, licence there)

    /** 0 and 1: the last result and this one, taking turns; 2: how far each pixel moved. */
    private static final int[] gTex = new int[3], gFbo = new int[3];
    private static int convert, upscale, gSmallW, gSmallH, gBigW, gBigH, turn, still;
    private static boolean forget = true;
    private static final java.nio.FloatBuffer MATRIX = org.lwjgl.BufferUtils.createFloatBuffer(16);

    /** What was drawn up to now is of no use for the next frame. */
    static void forget() {
        forget = true;
    }

    private static int load(String name) {
        try (java.io.InputStream in = McplusUpscale.class.getResourceAsStream("/mcplus/gsr2_" + name + ".fsh")) {
            return McplusShaders.program(VS, new String(org.apache.commons.io.IOUtils.toByteArray(in), "UTF-8"), "GSR 2 " + name);
        } catch (Exception e) {
            return 0;
        }
    }

    private static boolean programs() {
        if (convert == 0) {
            convert = load("convert");
            upscale = load("upscale");
            gsrBroken |= convert == 0 || upscale == 0;
        }
        return !gsrBroken;
    }

    /** Ready for these sizes, or gsrBroken (then it is FSR 1 from the next frame on). */
    private static boolean gsr() {
        if (!programs()) {
            return false;
        }
        if (gSmallW != smallW || gSmallH != smallH || gBigW != bigW || gBigH != bigH) {
            gSmallW = smallW;
            gSmallH = smallH;
            gBigW = bigW;
            gBigH = bigH;
            forget = true;
            int was = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            for (int i = 0; i < 3; i++) {
                if (gTex[i] == 0) {
                    gTex[i] = McplusShaders.texture();
                    gFbo[i] = GL30.glGenFramebuffers();
                }
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, gTex[i]);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA16F, i == 2 ? smallW : bigW, i == 2 ? smallH : bigH, 0, GL11.GL_RGBA, GL11.GL_FLOAT, (ByteBuffer) null);
                GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, gFbo[i]);
                GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, gTex[i], 0);
                gsrBroken |= GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE;
            }
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, was);
        }
        return !gsrBroken;
    }

    private static void uniform(int program, String name, float x, float y) {
        GL20.glUniform2f(GL20.glGetUniformLocation(program, name), x, y);
    }

    private static void uniform(int program, String name, float x) {
        GL20.glUniform1f(GL20.glGetUniformLocation(program, name), x);
    }

    private static void sampler(int program, String name, int unit, int texture) {
        GL13.glActiveTexture(GL13.GL_TEXTURE0 + unit);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        GL20.glUniform1i(GL20.glGetUniformLocation(program, name), unit);
    }

    /** Both passes; returns the picture at the window's size. depth, moved: this frame's, small. */
    private static int gsr(int depth, int moved) {
        boolean nothing = forget || McplusShaderWorld.fresh;
        forget = false;
        float[] now = McplusShaderWorld.value("gbufferModelView"), was = McplusShaderWorld.value("gbufferPreviousModelView"), step = McplusShaderWorld.value("silverStep");
        float off = Math.abs(step[0]) + Math.abs(step[1]) + Math.abs(step[2]);
        for (int i = 0; i < 16; i++) {
            off += Math.abs(now[i] - was[i]);
        }
        still = off < 1.0E-5F ? still + 1 : 0;
        float[] go = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, step[0], step[1], step[2], 1};
        float[] toPrevious = McplusShaderWorld.times(McplusShaderWorld.times(McplusShaderWorld.value("gbufferPreviousProjection"), was),
            McplusShaderWorld.times(go, McplusShaderWorld.times(McplusShaderWorld.value("gbufferModelViewInverse"), McplusShaderWorld.value("gbufferProjectionInverse"))));

        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, gFbo[2]);
        GL11.glViewport(0, 0, smallW, smallH);
        GL20.glUseProgram(convert);
        sampler(convert, "InputVelocity", 1, moved);
        sampler(convert, "InputDepth", 0, depth);
        MATRIX.clear();
        MATRIX.put(toPrevious).flip();
        GL20.glUniformMatrix4(GL20.glGetUniformLocation(convert, "clipToPrevClip"), false, MATRIX);
        uniform(convert, "renderSize", smallW, smallH);
        uniform(convert, "renderSizeRcp", 1.0F / smallW, 1.0F / smallH);
        uniform(convert, "cameraFovAngleHor", 1.0F / McplusShaderWorld.value("gbufferProjection")[0]);
        McplusShaders.quad();

        turn ^= 1;
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, gFbo[turn]);
        GL11.glViewport(0, 0, bigW, bigH);
        GL20.glUseProgram(upscale);
        sampler(upscale, "PrevOutput", 2, gTex[turn ^ 1]);
        sampler(upscale, "MotionDepthClipAlphaBuffer", 1, gTex[2]);
        sampler(upscale, "InputColor", 0, tex[0]);
        uniform(upscale, "renderSize", smallW, smallH);
        uniform(upscale, "outputSize", bigW, bigH);
        uniform(upscale, "renderSizeRcp", 1.0F / smallW, 1.0F / smallH);
        uniform(upscale, "jitterOffset", McplusShaderWorld.nudgeX, McplusShaderWorld.nudgeY);
        uniform(upscale, "scaleRatio", bigW / (float) smallW, (float) Math.min(20.0, Math.pow(bigW * (double) bigH / (smallW * (double) smallH), 3.0)));
        uniform(upscale, "minLerpContribution", still > 5 ? 0.3F : 0.0F);
        uniform(upscale, "reset", nothing ? 1.0F : 0.0F);
        McplusShaders.quad();
        return gTex[turn];
    }

    /** The size shaders draw the world at, in percent of the window's. */
    static int scale() {
        return on() ? PERCENT[McplusOptions.upscaling] : McplusOptions.shaderQuality;
    }

    private static boolean fsr() {
        if (easu == 0) {
            easu = McplusShaders.program(VS, EASU, "FSR upscaling");
            rcas = McplusShaders.program(VS, RCAS, "FSR sharpening");
            broken |= easu == 0 || rcas == 0;
        }
        return !broken;
    }

    /** All programs made while the world loads: switching to another upscaler stood still for half a second. */
    static void warm() {
        fsr();
        if (org.lwjgl.opengl.GLContext.getCapabilities().OpenGL40) {
            programs();
        }
    }

    /** What the finished small picture (w x h) is to be drawn into, or -1 when that can't be done. */
    static int begin(int w, int h, int toW, int toH) {
        if (!fsr()) {
            return -1;
        }
        if (w != smallW || h != smallH || toW != bigW || toH != bigH || deep != temporal()) {
            deep = temporal();
            smallW = w;
            smallH = h;
            bigW = toW;
            bigH = toH;
            int was = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            for (int i = 0; i < 2; i++) {
                if (tex[i] == 0) {
                    tex[i] = McplusShaders.texture();
                    fbo[i] = GL30.glGenFramebuffers();
                }
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, tex[i]);
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, temporal() ? GL30.GL_RGBA16F : GL11.GL_RGBA8, i == 0 ? w : toW, i == 0 ? h : toH, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
                GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo[i]);
                GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, tex[i], 0);
                broken |= GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE;
            }
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, was);
        }
        return broken ? -1 : fbo[0];
    }

    /** The small picture, antialiased first (GSR 2 does that itself), onto the window (bound to target). depth, moved: of the same frame. */
    static void finish(int target, int depth, int moved) {
        boolean gsr = temporal() && moved != 0 && gsr();
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo[0]);
        if (gsr) {
            McplusPostAA.skip();
        } else {
            McplusPostAA.applySmall(smallW, smallH, fbo[0]);
        }
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, target);
        McplusShaders.begin();
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glViewport(0, 0, bigW, bigH);
        int big = tex[1];
        if (gsr) {
            big = gsr(depth, moved);
            for (int i = 2; i >= 0; i--) {
                GL13.glActiveTexture(GL13.GL_TEXTURE0 + i);
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
            }
        } else {
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo[1]);
            pass(easu, tex[0], smallW, smallH);
        }
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, target);
        GL20.glUseProgram(rcas);
        uniform(rcas, "grain", gsr ? 1.0F / 255.0F : 0.0F);
        pass(rcas, big, bigW, bigH);
        GL20.glUseProgram(0);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
        McplusShaders.end();
    }

    private static void pass(int program, int from, int w, int h) {
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, from);
        GL20.glUseProgram(program);
        GL20.glUniform2f(GL20.glGetUniformLocation(program, "size"), w, h);
        McplusShaders.quad();
    }

    private static final String VS = "#version 120\n" + McplusShaders.FULLSCREEN_VS;

    private static final String EASU = "#version 120\n"
        + "uniform sampler2D tex; uniform vec2 size;\n"
        + "vec3 at(vec2 p) { return texture2D(tex, (p + 0.5) / size).rgb; }\n"
        + "float luma(vec3 c) { return c.b * 0.5 + (c.r * 0.5 + c.g); }\n"
        // which way the edge runs round one of the four nearest pixels, and how clear it is
        + "void look(inout vec2 dir, inout float len, float w, float a, float b, float c, float d, float e) {\n"
        + "  float x = d - b, y = e - a;\n"
        + "  float lx = clamp(abs(x) / max(max(abs(d - c), abs(c - b)), 0.00001), 0.0, 1.0);\n"
        + "  float ly = clamp(abs(y) / max(max(abs(e - c), abs(c - a)), 0.00001), 0.0, 1.0);\n"
        + "  dir += vec2(x, y) * w; len += (lx * lx + ly * ly) * w;\n"
        + "}\n"
        + "void tap(inout vec3 all, inout float sum, vec2 off, vec2 dir, vec2 len, float lob, float clp, vec3 c) {\n"
        + "  vec2 v = vec2(dot(off, dir), dot(off, vec2(-dir.y, dir.x))) * len;\n"
        + "  float d2 = min(dot(v, v), clp), b = 0.4 * d2 - 1.0, a = lob * d2 - 1.0;\n"
        + "  b *= b; a *= a; b = 1.5625 * b - 0.5625;\n"
        + "  all += c * (b * a); sum += b * a;\n"
        + "}\n"
        + "void main() {\n"
        + "  vec2 p = gl_TexCoord[0].st * size - 0.5, o = floor(p); p -= o;\n"
        + "  vec3 b = at(o + vec2(0.0, -1.0)), c = at(o + vec2(1.0, -1.0)), e = at(o + vec2(-1.0, 0.0)), f = at(o), g = at(o + vec2(1.0, 0.0)), h = at(o + vec2(2.0, 0.0));\n"
        + "  vec3 i = at(o + vec2(-1.0, 1.0)), j = at(o + vec2(0.0, 1.0)), k = at(o + vec2(1.0, 1.0)), l = at(o + vec2(2.0, 1.0)), n = at(o + vec2(0.0, 2.0)), q = at(o + vec2(1.0, 2.0));\n"
        + "  float fL = luma(f), gL = luma(g), jL = luma(j), kL = luma(k);\n"
        + "  vec2 dir = vec2(0.0); float len = 0.0;\n"
        + "  look(dir, len, (1.0 - p.x) * (1.0 - p.y), luma(b), luma(e), fL, gL, jL);\n"
        + "  look(dir, len, p.x * (1.0 - p.y), luma(c), fL, gL, luma(h), kL);\n"
        + "  look(dir, len, (1.0 - p.x) * p.y, fL, luma(i), jL, kL, luma(n));\n"
        + "  look(dir, len, p.x * p.y, gL, jL, kL, luma(l), luma(q));\n"
        + "  float r = dot(dir, dir);\n"
        + "  dir = r < 1.0 / 32768.0 ? vec2(1.0, 0.0) : dir / sqrt(r);\n"
        + "  len *= 0.5; len *= len;\n"
        + "  float stretch = 1.0 / max(abs(dir.x), abs(dir.y));\n"
        + "  vec2 len2 = vec2(1.0 + (stretch - 1.0) * len, 1.0 - 0.5 * len);\n"
        + "  float lob = 0.5 - 0.29 * len, clp = 1.0 / lob, sum = 0.0;\n"
        + "  vec3 all = vec3(0.0);\n"
        + "  tap(all, sum, vec2(0.0, -1.0) - p, dir, len2, lob, clp, b); tap(all, sum, vec2(1.0, -1.0) - p, dir, len2, lob, clp, c);\n"
        + "  tap(all, sum, vec2(-1.0, 1.0) - p, dir, len2, lob, clp, i); tap(all, sum, vec2(0.0, 1.0) - p, dir, len2, lob, clp, j);\n"
        + "  tap(all, sum, -p, dir, len2, lob, clp, f); tap(all, sum, vec2(-1.0, 0.0) - p, dir, len2, lob, clp, e);\n"
        + "  tap(all, sum, vec2(1.0, 1.0) - p, dir, len2, lob, clp, k); tap(all, sum, vec2(2.0, 1.0) - p, dir, len2, lob, clp, l);\n"
        + "  tap(all, sum, vec2(2.0, 0.0) - p, dir, len2, lob, clp, h); tap(all, sum, vec2(1.0, 0.0) - p, dir, len2, lob, clp, g);\n"
        + "  tap(all, sum, vec2(1.0, 2.0) - p, dir, len2, lob, clp, q); tap(all, sum, vec2(0.0, 2.0) - p, dir, len2, lob, clp, n);\n"
        + "  gl_FragColor = vec4(clamp(all / sum, min(min(f, g), min(j, k)), max(max(f, g), max(j, k))), 1.0);\n"
        + "}";

    private static final String RCAS = "#version 120\n"
        + "uniform sampler2D tex; uniform vec2 size; uniform float grain;\n"
        + "void main() {\n"
        + "  vec2 uv = gl_TexCoord[0].st, x = vec2(1.0 / size.x, 0.0), y = vec2(0.0, 1.0 / size.y);\n"
        + "  vec3 e = texture2D(tex, uv).rgb, b = texture2D(tex, uv - y).rgb, d = texture2D(tex, uv - x).rgb, f = texture2D(tex, uv + x).rgb, h = texture2D(tex, uv + y).rgb;\n"
        + "  vec3 lo = min(min(b, d), min(f, h)), hi = max(max(b, d), max(f, h));\n"
        + "  vec3 l = max(-min(lo, e) / max(4.0 * hi, 0.00001), (1.0 - max(hi, e)) / min(4.0 * lo - 4.0, -0.00001));\n"
        + "  float lobe = max(-0.1875, min(max(l.r, max(l.g, l.b)), 0.0)) * 0.87;\n" // (0.87: 0.2 stops softer than the most)
        + "  gl_FragColor = vec4((lobe * (b + d + f + h) + e) / (4.0 * lobe + 1.0)\n"
        + "    + grain * (fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715)))) - 0.5), 1.0);\n" // (what the frames together smoothed away: no steps in the fog)
        + "}";
}
