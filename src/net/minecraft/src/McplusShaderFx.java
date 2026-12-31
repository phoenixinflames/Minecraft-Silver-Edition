package net.minecraft.src;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;

/**
 * mcplus: two effects of Silver Shaders that need passes of their own, done here so MSAA keeps working (a pack's own
 * passes would turn it off): ambient occlusion from the depth buffer, and the picture of what glows that final.fsh
 * spreads out as bloom.
 */
final class McplusShaderFx {
    private static int aoProgram, putProgram, glowProgram;
    private static boolean broken;
    private static int fbo, aoTex, marksTex, marksW, marksH, glowTex, depthTex, depthFbo;
    private static int aoW, aoH, glowW, glowH, depthW, depthH;
    private static int uInv, uProj, uFull, uPutHalf, uPutInv, uStrength, uDensity, uStep;
    private static final FloatBuffer M = BufferUtils.createFloatBuffer(16);

    private McplusShaderFx() {}

    private static boolean ready() {
        if (glowProgram != 0 || broken) {
            return !broken;
        }
        String at = "uniform sampler2D depth; uniform mat4 inv;\n"
            + "vec3 at(vec2 uv) { vec4 v = inv * vec4(vec3(uv, texture2D(depth, uv).r) * 2.0 - 1.0, 1.0); return v.xyz / v.w; }\n";
        aoProgram = McplusShaders.program(McplusShaders.FULLSCREEN_VS, "#version 120\n" + at + "uniform mat4 proj; uniform vec2 full;\n"
            + "vec3 across(vec3 p, vec3 a, vec3 b) { return abs(a.z - p.z) < abs(b.z - p.z) ? a - p : p - b; }\n" // the side on the same face
            + "void main() {\n"
            + "  vec2 uv = (floor(gl_TexCoord[0].st / full) + 0.5) * full;\n"
            + "  vec3 p = at(uv);\n"
            + "  float away = -p.z;\n"
            + "  if (away > 64.0) { gl_FragColor = vec4(1.0, away, 0.0, 1.0); return; }\n"
            + "  vec3 n = normalize(cross(across(p, at(uv + vec2(full.x, 0.0)), at(uv - vec2(full.x, 0.0))), across(p, at(uv + vec2(0.0, full.y)), at(uv - vec2(0.0, full.y)))));\n"
            + "  vec2 cell = floor(mod(gl_FragCoord.xy, 4.0));\n"
            + "  float turn = mod(cell.x * 5.0 + cell.y * 7.0 + cell.x * cell.y * 3.0, 16.0) / 16.0;\n" // another turn for each pixel of a 4x4 tile, evened out after
            + "  vec2 r = min(vec2(proj[0][0], proj[1][1]) * 0.5 * 0.7 / away, vec2(0.12));\n" // 0.7 blocks
            + "  float sum = 0.0;\n"
            + "  for (int i = 0; i < 10; i++) {\n"
            + "    float f = (float(i) + 0.5 + turn * 0.5) / 10.5, a = (float(i) * 0.381966 + turn) * 6.2831853;\n"
            + "    vec3 v = at(uv + vec2(cos(a), sin(a)) * f * r) - p;\n"
            + "    float d = dot(v, v);\n"
            + "    sum += max(dot(v, n) - 0.015 - 0.003 * away, 0.0) / (d + 0.02) * max(1.0 - d / 0.5, 0.0);\n"
            + "  }\n"
            + "  float ao = max(1.0 - sum * 0.14, 0.0);\n"
            + "  gl_FragColor = vec4(mix(ao, 1.0, smoothstep(32.0, 64.0, away)), away, 0.0, 1.0);\n"
            + "}", "Ambient occlusion");
        putProgram = McplusShaders.program(McplusShaders.FULLSCREEN_VS, "#version 120\n" + at + "uniform sampler2D ao, marks, front; uniform vec2 halfPx; uniform float strength, density, through;\n"
            + "void main() {\n"
            + "  vec2 uv = gl_TexCoord[0].st;\n"
            + "  float away = -at(uv).z, sum = 0.0, weight = 0.0;\n"
            + "  if (away > 64.0) discard;\n"
            + "  vec2 corner = (floor(uv / halfPx - 0.5) - 0.5) * halfPx;\n"
            + "  for (int i = 0; i < 16; i++) {\n"
            + "    vec2 s = texture2D(ao, corner + vec2(mod(float(i), 4.0), floor(float(i) / 4.0)) * halfPx).rg;\n"
            + "    float w = max(1.0 - abs(s.g - away) / (0.15 + 0.03 * away), 0.0) + 0.0001;\n" // only from the same thing
            + "    sum += s.r * w;\n"
            + "    weight += w;\n"
            + "  }\n"
            + "  float dull = smoothstep(0.5, 0.7, texture2D(marks, uv).a);\n" // what glows stays bright behind trapdoors and bars (its alpha: world.fsh)
            + "  float much = strength;\n"
            + "  if (through > 0.5) {\n" // water or glass in front: fainter; the hand (nearer than anything else gets): none
            + "    vec4 v = inv * vec4(vec3(uv, texture2D(front, uv).r) * 2.0 - 1.0, 1.0);\n"
            + "    much *= (1.0 - 0.7 * smoothstep(0.02, 0.3, away + v.z / v.w)) * smoothstep(0.4, 0.8, away);\n"
            + "  }\n"
            + "  gl_FragColor = vec4(vec3(mix(1.0, sum / weight, much * dull * exp(-density * away))), 1.0);\n"
            + "}", "Ambient occlusion");
        glowProgram = McplusShaders.program(McplusShaders.FULLSCREEN_VS, "#version 120\nuniform sampler2D scene; uniform vec2 px;\n"
            + "vec3 g(vec2 uv) { vec4 c = texture2D(scene, uv); return c.rgb * (clamp((0.45 - c.a) / 0.3, 0.0, 1.0) + 1.5 * clamp((0.13 - c.a) / 0.1, 0.0, 1.0)); }\n"
            + "void main() {\n"
            + "  vec2 uv = gl_TexCoord[0].st;\n"
            + "  gl_FragColor = vec4((g(uv + px * 0.5) + g(uv - px * 0.5) + g(uv + vec2(px.x, -px.y) * 0.5) + g(uv + vec2(-px.x, px.y) * 0.5)) * 0.25, 1.0);\n"
            + "}", "Bloom");
        if (aoProgram == 0 || putProgram == 0 || glowProgram == 0) {
            broken = true;
            return false;
        }
        uInv = GL20.glGetUniformLocation(aoProgram, "inv");
        uProj = GL20.glGetUniformLocation(aoProgram, "proj");
        uFull = GL20.glGetUniformLocation(aoProgram, "full");
        uPutInv = GL20.glGetUniformLocation(putProgram, "inv");
        uPutHalf = GL20.glGetUniformLocation(putProgram, "halfPx");
        uStrength = GL20.glGetUniformLocation(putProgram, "strength");
        uDensity = GL20.glGetUniformLocation(putProgram, "density");
        uStep = GL20.glGetUniformLocation(glowProgram, "px");
        GL20.glUseProgram(putProgram);
        GL20.glUniform1i(GL20.glGetUniformLocation(putProgram, "ao"), 1);
        GL20.glUniform1i(GL20.glGetUniformLocation(putProgram, "front"), 2);
        GL20.glUniform1i(GL20.glGetUniformLocation(putProgram, "marks"), 0);
        GL20.glUseProgram(0);
        fbo = fbo == 0 ? GL30.glGenFramebuffers() : fbo;
        return true;
    }

    private static void matrix(int at, float[] m) {
        M.clear();
        M.put(m).flip();
        GL20.glUniformMatrix4(at, false, M);
    }

    private static void into(int tex, int w, int h) {
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo);
        GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, tex, 0);
        GL11.glViewport(0, 0, w, h);
    }

    /** Draws into two textures at once, until one(). */
    private static void both(int tex, int second, int w, int h) {
        into(tex, w, h);
        GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0 + 1, GL11.GL_TEXTURE_2D, second, 0);
        java.nio.IntBuffer b = BufferUtils.createIntBuffer(2);
        b.put(0, GL30.GL_COLOR_ATTACHMENT0).put(1, GL30.GL_COLOR_ATTACHMENT0 + 1);
        GL20.glDrawBuffers(b);
    }

    private static void one() {
        GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0 + 1, GL11.GL_TEXTURE_2D, 0, 0);
        GL20.glDrawBuffers(GL30.GL_COLOR_ATTACHMENT0);
    }

    /** A buffer with the samples' depth, one of them for each pixel. */
    static int depthOf(int sampled, int w, int h) {
        int was = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        single(sampled, w, h);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, was);
        return depthFbo;
    }

    /** The samples' depth as a texture. */
    static int single(int sampled, int w, int h) {
        if (depthTex == 0 || depthW != w || depthH != h) {
            depthTex = depthTex == 0 ? McplusShaders.texture() : depthTex;
            depthFbo = depthFbo == 0 ? GL30.glGenFramebuffers() : depthFbo;
            depthW = w;
            depthH = h;
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, depthTex);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_DEPTH24_STENCIL8, w, h, 0, GL30.GL_DEPTH_STENCIL, GL30.GL_UNSIGNED_INT_24_8, (ByteBuffer) null);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, GL11.GL_NONE);
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, depthFbo);
            GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_STENCIL_ATTACHMENT, GL11.GL_TEXTURE_2D, depthTex, 0);
            GL11.glDrawBuffer(GL11.GL_NONE);
            GL11.glReadBuffer(GL11.GL_NONE);
        }
        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, sampled);
        GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, depthFbo);
        GL30.glBlitFramebuffer(0, 0, w, h, 0, 0, w, h, GL11.GL_DEPTH_BUFFER_BIT, GL11.GL_NEAREST);
        return depthTex;
    }

    /**
     * Darkens corners and the ground round things in the picture drawn so far (between McplusShaders.begin and end).
     * density: of the water or lava the camera is in (0: none).
     * front: the depth with water and glass, 0 if depth is all there is.
     * depth: its depth texture; to: the buffer to darken, without that depth.
     */
    static void occlusion(int depth, int front, int to, int w, int h, float[] proj, float[] inv, float strength, float density) {
        if (!ready()) {
            return;
        }
        int hw = Math.max(1, w / 2), hh = Math.max(1, h / 2);
        if (aoTex == 0 || aoW != hw || aoH != hh) {
            aoTex = aoTex == 0 ? McplusShaders.texture() : aoTex;
            aoW = hw;
            aoH = hh;
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, aoTex);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RG16F, hw, hh, 0, GL11.GL_RGBA, GL11.GL_FLOAT, (ByteBuffer) null);
        }
        into(aoTex, hw, hh);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, depth);
        GL20.glUseProgram(aoProgram);
        matrix(uInv, inv);
        matrix(uProj, proj);
        GL20.glUniform2f(uFull, 1.0F / w, 1.0F / h);
        McplusShaders.quad();

        copy(to, w, h);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, marksTex);
        GL13.glActiveTexture(GL13.GL_TEXTURE1);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, aoTex);
        if (front != 0) {
            GL13.glActiveTexture(GL13.GL_TEXTURE2);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, front);
        }
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        GL20.glUseProgram(putProgram);
        u(putProgram, "through", front != 0 ? 1.0F : 0.0F);
        matrix(uPutInv, inv);
        GL20.glUniform2f(uPutHalf, 1.0F / hw, 1.0F / hh);
        GL20.glUniform1f(uStrength, strength);
        GL20.glUniform1f(uDensity, density);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_DST_COLOR, GL11.GL_ZERO);
        GL11.glColorMask(true, true, true, false);
        McplusShaders.quad();
        GL11.glColorMask(true, true, true, true);
        GL11.glDisable(GL11.GL_BLEND);
        GL20.glUseProgram(0);
    }

    /** The picture so far into marksTex; draws into the picture again after. */
    private static void copy(int to, int w, int h) {
        if (marksTex == 0 || marksW != w || marksH != h) {
            marksTex = marksTex == 0 ? McplusShaders.texture() : marksTex;
            marksW = w;
            marksH = h;
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, marksTex);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, w, h, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
        }
        into(marksTex, w, h);
        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, to);
        GL30.glBlitFramebuffer(0, 0, w, h, 0, 0, w, h, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, to);
        GL11.glViewport(0, 0, w, h);
    }

    // ---- motion blur

    private static int blurProgram;

    /** Smears the picture along the way the camera moved. back: from a place on the screen to where it was a frame ago; much: so many frames' way. */
    static void blur(int depth, int to, int w, int h, float[] inv, float[] back, float much) {
        if (!ready() || blurProgram < 0) {
            return;
        }
        if (blurProgram == 0) {
            blurProgram = McplusShaders.program(McplusShaders.FULLSCREEN_VS, "#version 120\nuniform sampler2D picture, depth; uniform mat4 inv, back; uniform float much; uniform vec2 size;\n"
                + "float world(vec2 uv) {\n" // 0 for the hand, which goes with the camera
                + "  vec4 v = inv * vec4(vec3(uv, texture2D(depth, uv).r) * 2.0 - 1.0, 1.0);\n"
                + "  return smoothstep(1.1, 1.4, length(v.xyz / v.w));\n"
                + "}\n"
                + "void main() {\n"
                + "  vec2 uv = gl_TexCoord[0].st;\n"
                + "  vec4 was = back * vec4(vec3(uv, texture2D(depth, uv).r) * 2.0 - 1.0, 1.0);\n"
                + "  vec2 way = (uv - was.xy / was.w * 0.5 - 0.5) * much;\n"
                + "  float own = world(uv), len = length(way * size);\n"
                + "  if (was.w <= 0.0 || own == 0.0 || len < 1.0) discard;\n"
                + "  way *= min(1.0, 0.06 * size.x / len);\n"
                + "  float grain = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715)))), weight = 0.001;\n"
                + "  vec3 sum = texture2D(picture, uv).rgb * weight;\n"
                + "  for (int i = 0; i < 12; i++) {\n"
                + "    vec2 at = uv + way * ((float(i) + grain) / 12.0 - 0.5);\n"
                + "    float w = world(at) * step(abs(at.x - 0.5), 0.5) * step(abs(at.y - 0.5), 0.5);\n"
                + "    sum += texture2D(picture, at).rgb * w;\n"
                + "    weight += w;\n"
                + "  }\n"
                + "  gl_FragColor = vec4(mix(texture2D(picture, uv).rgb, sum / weight, own), 1.0);\n"
                + "}", "Motion blur");
            if (blurProgram == 0) {
                blurProgram = -1;
                return;
            }
        }
        copy(to, w, h);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, marksTex);
        GL13.glActiveTexture(GL13.GL_TEXTURE1);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, depth);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        GL20.glUseProgram(blurProgram);
        GL20.glUniform1i(GL20.glGetUniformLocation(blurProgram, "depth"), 1);
        matrix(GL20.glGetUniformLocation(blurProgram, "inv"), inv);
        matrix(GL20.glGetUniformLocation(blurProgram, "back"), back);
        u(blurProgram, "much", much);
        u(blurProgram, "size", w, h);
        GL11.glColorMask(true, true, true, false);
        McplusShaders.quad();
        GL11.glColorMask(true, true, true, true);
        GL20.glUseProgram(0);
    }

    // ---- god rays and mist

    private static int airProgram, airPut, airTex, airShare, airW, airH;
    private static boolean airBroken;

    private static void u(int program, String name, float... v) {
        int at = GL20.glGetUniformLocation(program, name);
        if (v.length == 1) {
            GL20.glUniform1f(at, v[0]);
        } else if (v.length == 2) {
            GL20.glUniform2f(at, v[0], v[1]);
        } else if (v.length == 3) {
            GL20.glUniform3f(at, v[0], v[1], v[2]);
        } else {
            GL20.glUniform4f(at, v[0], v[1], v[2], v[3]);
        }
    }

    private static String file(String name) throws java.io.IOException {
        try (java.io.InputStream in = McplusShaderFx.class.getResourceAsStream("/mcplus/shaders/" + name)) {
            return new String(org.apache.commons.io.IOUtils.toByteArray(in), "UTF-8");
        }
    }

    private static boolean airReady() {
        if (airPut != 0 || airBroken) {
            return !airBroken;
        }
        try {
            String common = file("common.glsl"), ripples = common.substring(common.indexOf("float ripples("), common.indexOf("// How bright a colour is:")), horizon = common.substring(common.indexOf("vec3 horizon("), common.indexOf("// Less than one step"));
            airProgram = McplusShaders.program(McplusShaders.FULLSCREEN_VS, "#version 120\nuniform float shadowMapResolution;\n" + file("sunshadow.glsl") + ripples
                + "uniform sampler2D depth; uniform mat4 inv; uniform vec2 full; uniform vec3 light, eye; uniform float reach, mist, haze, time, water, rays, dust; uniform vec3 sunAt;\n"
                + "void main() {\n"
                + "  vec2 uv = (floor(gl_TexCoord[0].st / full) + 0.5) * full;\n"
                + "  vec4 v = inv * vec4(vec3(uv, texture2D(depth, uv).r) * 2.0 - 1.0, 1.0);\n"
                + "  bool cloud = v.w <= 0.0;\n" // (clouds are drawn further off than the land can be: that came out behind the camera)
                + "  if (cloud) v = inv * vec4(uv * 2.0 - 1.0, 0.9999, 1.0);\n"
                + "  vec3 p = v.xyz / v.w;\n"
                + "  float away = length(p), far = min(away, reach);\n"
                + "  vec3 dir = p / away;\n"
                + "  if (water > 0.0 && dir.y > 0.0) far = min(far, water / dir.y);\n" // no further than the water goes (water: how far up that is)
                + "  vec2 cell = floor(mod(gl_FragCoord.xy, 4.0));\n"
                + "  float turn = (mod(cell.x * 5.0 + cell.y * 7.0 + cell.x * cell.y * 3.0, 16.0) + 0.5) / 16.0;\n" // evened out over 4x4 pixels after
                + "  float lit = 0.0, low = 0.0;\n"
                + "  for (int i = 0; i < 12; i++) {\n"
                + "    vec3 at = dir * far * (float(i) + turn) / 12.0;\n"
                + "    if (rays > 0.0) {\n"
                + "      float s = sunlight(at, vec3(0.0), 0.05);\n"
                + "      if (water > 0.0 && s > 0.0) { vec3 w = at + eye; s *= 3.0 * exp(-0.035 * length(at)) * ripples((w.xz - light.xz / max(light.y, 0.2) * (w.y - 63.0)) * 0.22, time * 0.35); }\n"
                + "      if (dust > 0.0) { vec3 w = at + eye; s *= 1.0 + dust * (1.0 + 0.8 * sin(w.x * 0.9 + time * 0.25 + sin(w.z * 0.7)) * sin(w.y * 1.1 - time * 0.17 + sin(w.x * 0.6 + w.z * 0.5))); }\n" // Dust in Light
                + "      lit += s;\n"
                + "    }\n"
                + "    if (mist > 0.0) {\n"
                + "      vec3 w = at + eye;\n"
                + "      float patches = 0.7 + 0.3 * sin(w.x * 0.05 + time * 0.06 + sin(w.z * 0.037)) * sin(w.z * 0.043 - time * 0.04);\n"
                + "      low += patches * exp(-max(w.y - 63.0, 0.0) / 7.0) * smoothstep(50.0, 58.0, w.y);\n"
                + "    }\n"
                + "  }\n"
                + "  float ahead = max(dot(dir, light), 0.0), along = far / 12.0;\n"
                + "  float shine = water > 0.0 ? 0.5 + 0.6 * ahead * ahead : 0.07 + 0.7 * pow(ahead, 3.0) + 0.15 * pow(ahead, 24.0);\n" // most looking towards the light
                // a low sun behind far trees, further off than its shadows go: how much of the way to it on the screen is open sky
                + "  float open = 0.0;\n"
                + "  if (sunAt.z > 0.0 && ahead > 0.5) {\n"
                + "    vec2 on = (sunAt.xy - uv) / 18.0;\n"
                + "    for (int i = 0; i < 16; i++) { open += step(0.99999, texture2D(depth, clamp(uv + on * (float(i) + turn), 0.002, 0.998)).r); }\n"
                + "    open = open / 16.0 * (0.16 * pow(ahead, 4.0) + 0.3 * pow(ahead, 30.0)) * sunAt.z * mix(1.0, 0.35, smoothstep(100.0, 300.0, away));\n"
                + "    if (texture2D(depth, uv).r > 0.99999 || cloud) open += (0.09 * pow(ahead, 12.0) + 0.24 * pow(ahead, 80.0) + 0.5 * pow(ahead, 600.0)) * sunAt.z;\n"
                + "  }\n"
                + "  gl_FragData[1] = vec4(water > 0.0 ? 0.0 : lit / 12.0);\n"
                + "  gl_FragData[0] = vec4((1.0 - exp(-lit * along * (water > 0.0 ? 0.07 : 0.035))) * shine, away, 1.0 - exp(-low * along * 0.02 * mist - (texture2D(depth, uv).r > 0.99999 ? 0.0 : 0.0018 * haze * max(min(away, 400.0) - 24.0, 0.0))), open);\n"
                + "}", "God rays");
            airPut = McplusShaders.program(McplusShaders.FULLSCREEN_VS, "#version 120\n#extension GL_ARB_shader_texture_lod : enable\nuniform sampler2D depth, air, share; uniform mat4 inv; uniform vec2 halfPx; uniform vec3 colour, fog, sky, sun; uniform vec4 dusk; uniform float second;\n" + horizon
                + "void main() {\n"
                + "  vec2 uv = gl_TexCoord[0].st;\n"
                + "  vec4 v = inv * vec4(vec3(uv, texture2D(depth, uv).r) * 2.0 - 1.0, 1.0);\n"
                + "  float away = length(v.xyz / v.w), weight = 0.0;\n"
                + "  vec3 sum = vec3(0.0);\n"
                + "  vec2 first = uv / halfPx - 2.0, part = fract(first);\n"
                + "  for (int i = 0; i < 25; i++) {\n" // four pixels each way, cut off where they end: no squares
                + "    vec2 k = vec2(mod(float(i), 5.0), floor(float(i) / 5.0)), e = mix(vec2(1.0), 1.0 - part, vec2(equal(k, vec2(0.0)))) * mix(vec2(1.0), part, vec2(equal(k, vec2(4.0))));\n"
                + "    vec4 s = texture2D(air, (floor(first) + k + 0.5) * halfPx);\n"
                + "    float w = (max(1.0 - abs(s.g - away) / (0.5 + 0.15 * away), 0.0) + 0.0001) * e.x * e.y;\n"
                + "    sum += s.rba * w;\n"
                + "    weight += w;\n"
                + "  }\n"
                + "  sum /= weight;\n"
                + "  float grain = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715)))) - 0.5;\n" // or its slow fades show steps
                + "  vec3 c = second > 0.5 ? colour * 0.7 * (1.0 - exp(-(sum.x * (1.0 - 0.7 * smoothstep(0.55, 1.0, texture2DLod(share, uv, 7.0).r)) + sum.z) / 0.7)) : horizon(fog, sky, v.xyz / v.w, sun, dusk, 0.35) * sum.y;\n"
                + "  gl_FragColor = vec4(c + fract(grain + vec3(0.5, 0.83, 0.17)) * 1.6 / 255.0 - 0.8 / 255.0, second > 0.5 ? 1.0 : sum.y);\n"
                + "}", "God rays");
        } catch (java.io.IOException e) {
            airProgram = 0;
        }
        airBroken = airProgram == 0 || airPut == 0;
        return !airBroken;
    }

    /**
     * Adds what sunlight and mist do in the air to the picture (between McplusShaders.begin and end): twelve places on the way to
     * each second pixel are looked up in the shadow maps. inv: from the screen to the world, from the camera.
     */
    static void air(int depth, int to, int w, int h, float[] inv, float[] shadow, float[] texel, int shadowMap, float[] light, float[] colour, float[] fog, float mist, float[] eye, float time, float reach, float water, float[] sunAt, float dust, float haze, float[] sky, float[] sun, float[] dusk) {
        if (!ready() || !airReady()) {
            return;
        }
        int hw = Math.max(1, w / 2), hh = Math.max(1, h / 2);
        if (airTex == 0 || airW != hw || airH != hh) {
            airTex = airTex == 0 ? McplusShaders.texture() : airTex;
            airW = hw;
            airH = hh;
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, airTex);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA16F, hw, hh, 0, GL11.GL_RGBA, GL11.GL_FLOAT, (ByteBuffer) null);
            airShare = airShare == 0 ? McplusShaders.texture() : airShare; // how much of the air is in the sun, with smaller copies: in the open beams would only make the day pale
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, airShare);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_R16F, hw, hh, 0, GL11.GL_RED, GL11.GL_FLOAT, (ByteBuffer) null);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL, 7);
        }
        boolean rays = shadowMap != 0 && colour[0] + colour[1] + colour[2] > 0.0F;
        both(airTex, airShare, hw, hh);
        GL13.glActiveTexture(GL13.GL_TEXTURE1);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, shadowMap);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, depth);
        GL20.glUseProgram(airProgram);
        GL20.glUniform1i(GL20.glGetUniformLocation(airProgram, "shadowtex0"), 1);
        matrix(GL20.glGetUniformLocation(airProgram, "inv"), inv);
        FloatBuffer b = BufferUtils.createFloatBuffer(64);
        b.put(shadow).flip();
        GL20.glUniformMatrix4(GL20.glGetUniformLocation(airProgram, "silverShadow[0]"), false, b);
        u(airProgram, "silverTexel", texel);
        u(airProgram, "full", 1.0F / w, 1.0F / h);
        u(airProgram, "light", light);
        u(airProgram, "eye", (float) (eye[0] % 4096.0F), eye[1], (float) (eye[2] % 4096.0F));
        u(airProgram, "reach", reach);
        u(airProgram, "mist", mist);
        u(airProgram, "haze", haze);
        u(airProgram, "time", time);
        u(airProgram, "water", water);
        u(airProgram, "rays", rays ? 1.0F : 0.0F);
        u(airProgram, "sunAt", sunAt);
        u(airProgram, "dust", dust);
        McplusShaders.quad();

        one();
        GL13.glActiveTexture(GL13.GL_TEXTURE2);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, airShare);
        GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);

        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, to);
        GL11.glViewport(0, 0, w, h);
        GL13.glActiveTexture(GL13.GL_TEXTURE1);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, airTex);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        GL20.glUseProgram(airPut);
        GL20.glUniform1i(GL20.glGetUniformLocation(airPut, "air"), 1);
        GL20.glUniform1i(GL20.glGetUniformLocation(airPut, "share"), 2);
        matrix(GL20.glGetUniformLocation(airPut, "inv"), inv);
        u(airPut, "halfPx", 1.0F / hw, 1.0F / hh);
        u(airPut, "colour", colour);
        u(airPut, "fog", fog);
        u(airPut, "sky", sky);
        u(airPut, "sun", sun);
        u(airPut, "dusk", dusk);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glColorMask(true, true, true, false);
        if (mist > 0.0F || haze > 0.0F) {
            u(airPut, "second", 0.0F);
            McplusShaders.quad();
        }
        if (rays) { // the light on its own, never whiter than white: added to the bright sky it cut off one colour after the other
            GL11.glBlendFunc(GL11.GL_ONE_MINUS_DST_COLOR, GL11.GL_ONE);
            u(airPut, "second", 1.0F);
            McplusShaders.quad();
        }
        GL11.glColorMask(true, true, true, true);
        GL11.glDisable(GL11.GL_BLEND);
        GL20.glUseProgram(0);
    }

    // ---- the Nether's air

    private static int windowProgram, smokeProgram, smokeEvener, smokePut, smokeW, smokeH;
    private static final int[] smokeTex = new int[3];
    /** How many windows have rays at once. */
    static final int WINDOWS = 40;
    /**
     * Smoke, lit by the sea of lava: twelve places on the way to each third pixel. The light of
     * Global Illumination hangs in it (cast: how far the blocks are in, bounces: how strong). Over lava the picture shimmers.
     * windows: Night Window Rays instead (null: the smoke): at, colour, side of each.
     */
    static void smoke(int depth, int to, int w, int h, float[] inv, float[] camera, float[] eye, float time, float much, float cast, float bounces, float[][] windows) {
        if (!ready() || smokePut < 0) {
            return;
        }
        if (smokePut == 0) {
            String lumps = "float dot3(vec3 p) { p = fract(p * vec3(0.1031, 0.1030, 0.0973)); p += dot(p, p.yxz + 33.33); return fract((p.x + p.y) * p.z); }\n"
                + "float cloud(vec3 p) {\n" // 0 to 1, soft lumps a block apart
                + "  vec3 i = floor(p), f = p - i;\n"
                + "  f = f * f * (3.0 - 2.0 * f);\n"
                + "  vec4 a = vec4(dot3(i), dot3(i + vec3(1.0, 0.0, 0.0)), dot3(i + vec3(0.0, 1.0, 0.0)), dot3(i + vec3(1.0, 1.0, 0.0)));\n"
                + "  i.z += 1.0;\n"
                + "  a = mix(a, vec4(dot3(i), dot3(i + vec3(1.0, 0.0, 0.0)), dot3(i + vec3(0.0, 1.0, 0.0)), dot3(i + vec3(1.0, 1.0, 0.0))), f.z);\n"
                + "  a.xy = mix(a.xy, a.zw, f.y);\n"
                + "  return mix(a.x, a.y, f.x);\n"
                + "}\n";
            windowProgram = McplusShaders.program(McplusShaders.FULLSCREEN_VS, "#version 120\n"
                + "uniform sampler2D depth; uniform mat4 inv; uniform vec2 full; uniform vec3 eye; uniform float time, much; uniform int count;\n"
                + "uniform vec4 at[" + WINDOWS + "], colour[" + WINDOWS + "], side[" + WINDOWS + "];\n" // (at.w, side.w: half its width and height; colour.w: how far)
                + lumps
                + "void clip(float a, float b, inout float from, inout float to) {\n" // the part of the way where a + b * t is above 0
                + "  if (b > 0.00001) from = max(from, -a / b); else if (b < -0.00001) to = min(to, -a / b); else if (a < 0.0) to = -1.0;\n"
                + "}\n"
                + "void main() {\n"
                + "  vec2 uv = (floor(gl_TexCoord[0].st / full) + 0.5) * full;\n"
                + "  vec4 v = inv * vec4(vec3(uv, texture2D(depth, uv).r) * 2.0 - 1.0, 1.0);\n"
                + "  if (v.w <= 0.0) v = inv * vec4(uv * 2.0 - 1.0, 0.9999, 1.0);\n" // (clouds, see lightFog)
                + "  vec3 p = v.xyz / v.w, sum = vec3(0.0);\n"
                + "  float away = length(p);\n"
                + "  vec3 dir = p / away;\n"
                + "  for (int i = 0; i < " + WINDOWS + "; i++) {\n"
                + "    if (i >= count) break;\n"
                // a beam as wide as the window, a little wider the further it gets: s out of the wall, q across the beam, both straight lines over the way t
                + "    vec3 n = side[i].xyz, w = n.y != 0.0 ? vec3(1.0, 0.0, 0.0) : abs(n.zyx), h = n.y != 0.0 ? vec3(0.0, 0.0, 1.0) : vec3(0.0, 1.0, 0.0);\n"
                + "    float s0 = -dot(at[i].xyz, n), s1 = dot(dir, n), from = 0.0, to = away;\n"
                + "    vec3 a = -at[i].xyz - n * s0, b = dir - n * s1;\n"
                + "    vec2 q0 = vec2(dot(a, w), dot(a, h)), q1 = vec2(dot(b, w), dot(b, h)), size = vec2(at[i].w, side[i].w), r0 = size + 0.05 + 0.1 * s0;\n"
                + "    float r1 = 0.1 * s1;\n"
                + "    clip(s0, s1, from, to);\n"
                + "    clip(colour[i].w - s0, -s1, from, to);\n"
                + "    clip(r0.x - q0.x, r1 - q1.x, from, to); clip(r0.x + q0.x, r1 + q1.x, from, to);\n"
                + "    clip(r0.y - q0.y, r1 - q1.y, from, to); clip(r0.y + q0.y, r1 + q1.y, from, to);\n"
                + "    if (to <= from) continue;\n"
                + "    float lit = 0.0, ahead = dot(dir, n);\n"
                + "    for (int k = 0; k < 10; k++) {\n"
                + "      float t = mix(from, to, (float(k) + 0.5) / 10.0), s = s0 + s1 * t, left = max(1.0 - s / 10.0, 0.0);\n"
                + "      vec2 r = r0 + r1 * t, q = (q0 + q1 * t) / r, e = 1.0 - smoothstep(vec2(mix(0.88, 0.45, min(s / 8.0, 1.0))), vec2(1.0), abs(q));\n"
                + "      float streak = smoothstep(0.25, 0.75, cloud(vec3(q * size * 2.6, float(i) * 7.0 + time * 0.12)));\n" // the same all along the beam
                + "      float dust = cloud((dir * t + eye) * 0.5 + vec3(-time * 0.05, time * 0.03, time * 0.04));\n"
                + "      lit += e.x * e.y * left * sqrt(left) * size.x * size.y / (r.x * r.y) * (0.2 + 1.1 * streak) * (0.7 + 0.6 * dust) * smoothstep(0.5, 5.0, t);\n"
                + "    }\n"
                + "    sum += colour[i].rgb * lit * (to - from) / 10.0 * mix(1.0, 0.3, ahead * ahead);\n" // (seen from the front it would hide the window)
                + "  }\n"
                + "  sum *= much * 0.4;\n"
                + "  gl_FragData[0] = vec4(sum / (1.0 + max(sum.r, max(sum.g, sum.b)) * 5.0), 1.0);\n" // (one always sees through it)
                + "  gl_FragData[1] = vec4(min(away, 200.0), 0.0, 0.0, 1.0);\n"
                + "}", "Window rays");
            smokeProgram = McplusShaders.program(McplusShaders.FULLSCREEN_VS, "#version 120\n"
                + "uniform sampler2D depth; uniform mat4 inv; uniform vec2 full; uniform vec3 camera, eye; uniform float time, much, known, bounces; uniform sampler3D silverBounce;\n"
                + lumps
                + "void main() {\n"
                + "  vec2 uv = (floor(gl_TexCoord[0].st / full) + 0.5) * full;\n"
                + "  vec4 v = inv * vec4(vec3(uv, texture2D(depth, uv).r) * 2.0 - 1.0, 1.0);\n"
                + "  vec3 p = v.xyz / v.w;\n"
                + "  float away = length(p), far = min(away, 112.0), left = 1.0, heat = 0.0, was = 0.0;\n"
                + "  vec3 dir = p / away, sum = vec3(0.0);\n"
                + "  vec2 cell = floor(mod(gl_FragCoord.xy, 4.0)), half1 = floor(cell / 2.0), odd = mod(cell, 2.0);\n"
                + "  float turn = (4.0 * mod(odd.x * 2.0 + odd.y * 3.0, 4.0) + mod(half1.x * 2.0 + half1.y * 3.0, 4.0) + 0.5) / 16.0;\n"
                + "  vec3 air = vec3(0.0);\n"
                + "  for (int i = 0; i < 12; i++) {\n"
                + "    float q = (float(i) + turn) / 12.0, at = far * q * q, len = max(far * (2.0 * q) / 12.0, 0.02);\n" // (closer together near the camera)
                + "    vec3 here = dir * at, w = here + eye;\n"
                + "    float up = w.y - 31.5;\n"
                + "    if (up < 0.0) break;\n" // (under the sea of lava)
                + "    float lumps = cloud(w * 0.05 + vec3(time * 0.03, -time * 0.06, time * 0.02)) * 0.6 + cloud(w * 0.14 + vec3(-time * 0.05, -time * 0.13, time * 0.04)) * 0.4;\n" // it rises
                + "    float thick = much * (0.010 + 0.022 * exp(-up / 24.0) + 0.02 * exp(-up / 7.0)) * (0.8 + 0.7 * lumps) * smoothstep(1.0, 14.0, at);\n" // (clear close by: one has to see where to go)
                + "    float lit = exp(-up / 30.0), stays = exp(-thick * len);\n"
                + "    sum += left * (1.0 - stays) * mix(mix(vec3(0.42, 0.085, 0.022), vec3(1.0, 0.36, 0.08), lit * lit) * (0.5 + 0.5 * lit), vec3(1.15, 0.68, 0.12), 0.85 * exp(-up / 9.0));\n" // (yellow right over the lava)
                + "    left *= stays;\n"
                // the light the blocks round here throw back (Global Illumination's) hangs in the air: soft at windows and doors
                + "    if (bounces > 0.0 && at < 46.0) {\n"
                + "      vec4 b = texture3D(silverBounce, (here + camera) / vec3(128.0, 64.0, 128.0));\n"
                + "      vec3 l = b.rgb / max(b.a, 0.05) * smoothstep(0.0, 0.1, b.a);\n"
                + "      air += l * l * len * (1.0 - smoothstep(6.0, 46.0, at)) * (1.0 - smoothstep(6.0, 26.0, abs(here.y)));\n"
                + "    }\n"
                + "    heat += exp(-up / 2.5) * len * step(1.5, at) * (1.0 - smoothstep(24.0, 48.0, at));\n"
                + "  }\n"
                + "  float all = 1.0 - left, most = 0.25 + 0.3 * much, is = most * (1.0 - exp(-all / most));\n" // never so much that nothing else is seen
                + "  air *= bounces * known * much * 0.45;\n"
                + "  gl_FragData[0] = vec4(sum * is / max(all, 0.0001) + air / (1.0 + max(air.r, max(air.g, air.b)) * 3.0), 1.0 - is);\n"
                + "  gl_FragData[1] = vec4(min(away, 200.0), min(heat * 0.12, 1.0), 0.0, 1.0);\n"
                + "}", "Nether smoke");
            smokeEvener = McplusShaders.program(McplusShaders.FULLSCREEN_VS, "#version 120\nuniform sampler2D air, far; uniform vec2 part;\n"
                + "void main() {\n"
                + "  vec2 uv = gl_TexCoord[0].st;\n"
                + "  float near = texture2D(far, uv).r, weight = 0.0;\n"
                + "  vec4 sum = vec4(0.0);\n"
                + "  for (int i = 0; i < 25; i++) {\n" // 5x5 with half the weight at the sides: each of the 4x4 counts the same
                + "    vec2 k = vec2(mod(float(i), 5.0), floor(float(i) / 5.0)) - 2.0, e = 1.0 - 0.5 * step(1.5, abs(k));\n"
                + "    float w = (max(1.0 - abs(texture2D(far, uv + k * part).r - near) / (1.0 + 0.3 * near), 0.0) + 0.001) * e.x * e.y;\n"
                + "    sum += texture2D(air, uv + k * part) * w;\n"
                + "    weight += w;\n"
                + "  }\n"
                + "  gl_FragColor = sum / weight;\n"
                + "}", "Nether smoke");
            smokePut = McplusShaders.program(McplusShaders.FULLSCREEN_VS, "#version 120\nuniform sampler2D picture, depth, air, far; uniform mat4 inv; uniform vec2 part; uniform float time, much;\n"
                + "float dist(vec2 uv) { vec4 v = inv * vec4(vec3(uv, texture2D(depth, uv).r) * 2.0 - 1.0, 1.0); return length(v.xyz / v.w); }\n"
                + "void main() {\n"
                + "  vec2 uv = gl_TexCoord[0].st;\n"
                + "  float away = dist(uv), near = min(away, 200.0), weight = 0.0, heat = 0.0;\n"
                + "  vec4 sum = vec4(0.0);\n"
                + "  vec2 first = uv / part - 0.5, rest = fract(first);\n"
                + "  for (int i = 0; i < 20; i++) {\n" // the four round it, evened out already; where none of them is of the same thing, those round them
                + "    if (i == 4 && weight > 0.05) break;\n"
                + "    float j = float(i) - 4.0;\n"
                + "    vec2 k = i < 4 ? vec2(mod(float(i), 2.0), floor(float(i) / 2.0)) : vec2(mod(j, 4.0), floor(j / 4.0)) - 1.0, e = i < 4 ? mix(1.0 - rest, rest, k) : vec2(0.25), at = (floor(first) + k + 0.5) * part;\n"
                + "    vec2 f = texture2D(far, at).rg;\n"
                + "    float w = (max(1.0 - abs(f.r - near) / (0.5 + 0.15 * near), 0.0) + 0.001) * e.x * e.y;\n"
                + "    sum += texture2D(air, at) * w;\n"
                + "    heat += f.g * w;\n"
                + "    weight += w;\n"
                + "  }\n"
                + "  sum /= weight;\n"
                + "  heat *= much / weight;\n"
                + "  vec2 wave = vec2(sin(uv.y * 190.0 - time * 7.0 + sin(uv.x * 60.0 + time * 1.7) * 1.5), sin(uv.y * 130.0 - time * 9.0 + uv.x * 40.0) * 0.6) * heat * 0.0016;\n"
                + "  vec2 from = uv + wave;\n"
                + "  if (dist(from) < away - 1.5 || away < 1.5) from = uv;\n" // nothing nearer is pulled along
                + "  vec3 c = texture2D(picture, from).rgb * sum.a + sum.rgb;\n"
                + "  float grain = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715)))) - 0.5;\n"
                + "  gl_FragColor = vec4(c + grain / 255.0, 1.0);\n"
                + "}", "Nether smoke");
            if (windowProgram == 0 || smokeProgram == 0 || smokeEvener == 0 || smokePut == 0) {
                smokePut = -1;
                return;
            }
        }
        int sw = Math.max(1, w / (windows != null ? 4 : 3)), sh = Math.max(1, h / (windows != null ? 4 : 3));
        if (smokeTex[0] == 0 || smokeW != sw || smokeH != sh) {
            smokeW = sw;
            smokeH = sh;
            for (int i = 0; i < 3; i++) {
                smokeTex[i] = smokeTex[i] == 0 ? McplusShaders.texture() : smokeTex[i];
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, smokeTex[i]);
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, i != 1 ? GL30.GL_RGBA16F : GL30.GL_RG16F, sw, sh, 0, GL11.GL_RGBA, GL11.GL_FLOAT, (ByteBuffer) null);
            }
        }
        both(smokeTex[0], smokeTex[1], sw, sh);
        int program = windows != null ? windowProgram : smokeProgram;
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, depth);
        GL20.glUseProgram(program);
        matrix(GL20.glGetUniformLocation(program, "inv"), inv);
        u(program, "full", 1.0F / w, 1.0F / h);
        u(program, "camera", camera);
        u(program, "eye", eye);
        u(program, "time", time);
        u(program, "much", windows != null ? much : much * 2.0F);
        u(program, "known", cast);
        u(program, "bounces", bounces);
        GL20.glUniform1i(GL20.glGetUniformLocation(program, "silverBounce"), McplusBounce.UNIT);
        if (windows != null) {
            GL20.glUniform1i(GL20.glGetUniformLocation(program, "count"), windows[0].length / 4);
            String[] names = {"at[0]", "colour[0]", "side[0]"};
            for (int i = 0; i < 3; i++) {
                FloatBuffer b = BufferUtils.createFloatBuffer(windows[i].length);
                b.put(windows[i]).flip();
                GL20.glUniform4(GL20.glGetUniformLocation(program, names[i]), b);
            }
        }
        McplusShaders.quad();
        one();

        if (windows == null) { // (the windows' has no grain)
            into(smokeTex[2], sw, sh);
            GL20.glUseProgram(smokeEvener);
            GL20.glUniform1i(GL20.glGetUniformLocation(smokeEvener, "far"), 1);
            u(smokeEvener, "part", 1.0F / sw, 1.0F / sh);
            GL13.glActiveTexture(GL13.GL_TEXTURE1);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, smokeTex[1]);
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, smokeTex[0]);
            McplusShaders.quad();

        }
        int air = windows != null ? smokeTex[0] : smokeTex[2];
        copy(to, w, h);
        int[] t = {marksTex, depth, air, smokeTex[1]};
        String[] n = {"picture", "depth", "air", "far"};
        GL20.glUseProgram(smokePut);
        for (int i = 3; i >= 0; i--) {
            GL13.glActiveTexture(GL13.GL_TEXTURE0 + i);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, t[i]);
            GL20.glUniform1i(GL20.glGetUniformLocation(smokePut, n[i]), i);
        }
        matrix(GL20.glGetUniformLocation(smokePut, "inv"), inv);
        u(smokePut, "part", 1.0F / sw, 1.0F / sh);
        u(smokePut, "time", time);
        u(smokePut, "much", windows != null ? 0.0F : Math.min(1.0F, much * 2.0F));
        GL11.glColorMask(true, true, true, false);
        McplusShaders.quad();
        GL11.glColorMask(true, true, true, true);
        GL20.glUseProgram(0);
    }

    /** How many lights have shafts at once. */
    static final int SPOTS = 72;
    private static int spotProgram, spotEvener, spotPut, spotW, spotH;
    /** The fog and how far the land is; evened out. */
    private static final int[] spotTex = new int[2];
    private static boolean spotBroken;

    /**
     * The glow in the air round lights: for each fourth pixel a few places on the way through each
     * light's surroundings, weakened where the game's own light shows that something is in the way. at: from the camera, and how far it shines; colour;
     * beam: which way it shines (all 0: every way; half as long: a furnace, forwards). how: its light in the game (0: nothing is in its way), how strong it is and how far it reaches. trace: the picture of the game's light is there.
     */
    static void lightFog(int depth, int to, int w, int h, float[] inv, float[] camera, int n, float[] at, float[] colour, float[] beam, float[] how, boolean trace) {
        if (!ready() || spotBroken) {
            return;
        }
        if (spotPut == 0) {
                spotProgram = McplusShaders.program(McplusShaders.FULLSCREEN_VS, "#version 120\n"
                    + "uniform sampler3D levels; uniform sampler2D depth; uniform mat4 inv; uniform vec2 full; uniform vec3 camera; uniform int count; uniform float trace;\n"
                    + "uniform vec4 at[" + SPOTS + "]; uniform vec3 colour[" + SPOTS + "]; uniform vec3 beam[" + SPOTS + "]; uniform vec3 how[" + SPOTS + "]; \n"
                    + "void main() {\n"
                    + "  vec2 uv = (floor(gl_TexCoord[0].st / full) + 0.5) * full;\n"
                    + "  vec4 v = inv * vec4(vec3(uv, texture2D(depth, uv).r) * 2.0 - 1.0, 1.0);\n"
                    + "  bool cloud = v.w <= 0.0;\n" // (clouds are drawn further off than the land can be: that came out behind the camera)
                    + "  if (cloud) v = inv * vec4(uv * 2.0 - 1.0, 0.9999, 1.0);\n"
                    + "  vec3 p = v.xyz / v.w, sum = vec3(0.0);\n"
                    + "  float away = length(p);\n"
                    + "  vec3 dir = p / away;\n"
                    + "  vec2 cell = floor(mod(gl_FragCoord.xy, 4.0));\n"
                    + "  vec2 half1 = floor(cell / 2.0), odd = mod(cell, 2.0);\n"
                    + "  float turn = (4.0 * mod(odd.x * 2.0 + odd.y * 3.0, 4.0) + mod(half1.x * 2.0 + half1.y * 3.0, 4.0) + 0.5) / 16.0;\n" // each of 16 places once in 4x4 pixels, evened out over those after
                    + "  for (int i = 0; i < " + SPOTS + "; i++) {\n"
                    + "    if (i >= count) break;\n"
                    + "    vec3 s = at[i].xyz;\n"
                    + "    float r = at[i].w, along = dot(s, dir), off = dot(s, s) - along * along;\n"
                    + "    if (off >= r * r) continue;\n"
                    + "    float half0 = sqrt(r * r - off), from = max(along - half0, 0.0), len = min(along + half0, away - 0.05) - from;\n"
                    + "    if (len <= 0.0) continue;\n"
                    + "    if (dot(beam[i], beam[i]) > 0.5) {\n"
                    + "      float lit = 0.0;\n"
                    + "      for (int k = 0; k < 8; k++) {\n"
                    + "        vec3 d = s - dir * (from + len * (float(k) + turn) / 8.0);\n"
                    + "        float l = length(d), q = 1.0 - l / r;\n"
                    + "        lit += q * q * smoothstep(0.965, 0.997, dot(-d / max(l, 0.01), beam[i])) * min(1.0, 3.0 / (0.5 + l));\n"
                    + "      }\n"
                    + "      sum += colour[i] * lit * len / 8.0;\n"
                    + "      continue;\n"
                    + "    }\n"
                    // light thins out as 1 / (0.86 + l * l) from the lamp: places picked as often as they count, so that few are enough and none is a speck
                    + "    float h = sqrt(off + 0.86), a0 = atan((from - along) / h), a1 = atan((from + len - along) / h), away2 = dot(s, s), n = away2 < 400.0 ? 8.0 : 5.0;\n"
                    + "    float lit = 0.0;\n"
                    + "    for (int k = 0; k < 8; k++) {\n"
                    + "      if (float(k) >= n) break;\n"
                    + "      vec3 here = dir * (along + h * tan(mix(a0, a1, (float(k) + turn) / n))), d = s - here;\n"
                    + "      float l = length(d), q = max(1.0 - l / how[i].z, 0.0), v = q * q * q * (0.86 + l * l) / (1.4 + 0.45 * l * l);\n"
                    // where the game's light is weaker than it is so far from the lamp with nothing between, it had to go round something: the
                    // fog thins out over a few blocks there. Rays made hard streaks, which swung about with every step
                    + "      if (how[i].x > 0.0 && trace > 0.5) {\n"
                    + "        float level = texture3D(levels, (here + camera) / 128.0).r * 15.0;\n"
                    + "        v *= smoothstep(0.0, 3.0, level) * (1.0 - smoothstep(1.5, 6.0, how[i].x - abs(d.x) - abs(d.y) - abs(d.z) - level));\n"
                    + "      }\n"
                    + "      if (dot(beam[i], beam[i]) > 0.0) v *= smoothstep(-0.2, 0.7, dot(-d / max(l, 0.01), beam[i] * 2.0));\n"
                    + "      lit += v;\n"
                    + "    }\n"
                    + "    sum += colour[i] * lit * how[i].y * (a1 - a0) / (h * n);\n"
                    + "  }\n"
                    + "  gl_FragColor = vec4(sum, min(away, 140.0));\n" // (no lamp's light is further off: land there and the sky are the same)
                    + "}", "Light fog");
                spotEvener = McplusShaders.program(McplusShaders.FULLSCREEN_VS, "#version 120\nuniform sampler2D air; uniform vec2 px;\n"
                    + "void main() {\n"
                    + "  vec2 uv = gl_TexCoord[0].st;\n"
                    + "  float away = texture2D(air, uv).a, weight = 0.0;\n"
                    + "  vec4 sum = vec4(0.0);\n"
                    + "  for (int i = 0; i < 25; i++) {\n" // (0.01: thin things like the torch itself take a little from round them, or they are grainy) 5x5 with half the weight at the sides: each of the 4x4 counts the same
                    + "    vec2 k = vec2(mod(float(i), 5.0), floor(float(i) / 5.0)) - 2.0, e = 1.0 - 0.5 * step(1.5, abs(k));\n"
                    + "    vec4 s = texture2D(air, uv + k * px);\n"
                    + "    float w = (max(1.0 - abs(s.a - away) / (1.0 + 0.3 * away), 0.0) + 0.01) * e.x * e.y;\n"
                    + "    sum += s * w;\n"
                    + "    weight += w;\n"
                    + "  }\n"
                    + "  gl_FragColor = vec4(sum.rgb / weight, away);\n"
                    + "}", "Light fog");
                spotPut = McplusShaders.program(McplusShaders.FULLSCREEN_VS, "#version 120\nuniform sampler2D depth, air; uniform mat4 inv; uniform vec2 halfPx;\n"
                    + "void main() {\n"
                    + "  vec2 uv = gl_TexCoord[0].st;\n"
                    + "  vec4 v = inv * vec4(vec3(uv, texture2D(depth, uv).r) * 2.0 - 1.0, 1.0);\n"
                    + "  float away = min(length(v.xyz / v.w), 140.0), weight = 0.0;\n"
                    + "  vec3 sum = vec3(0.0);\n"
                    + "  vec2 first = uv / halfPx - 0.5, part = fract(first);\n"
                    + "  for (int i = 0; i < 20; i++) {\n" // (evened out already: the four round it are enough, unless none of them is of the same thing: a dark edge ran along pillars)
                    + "    if (i == 4 && weight > 0.05) break;\n"
                    + "    float j = float(i) - 4.0;\n"
                    + "    vec2 k = i < 4 ? vec2(mod(float(i), 2.0), floor(float(i) / 2.0)) : vec2(mod(j, 4.0), floor(j / 4.0)) - 1.0, e = i < 4 ? mix(1.0 - part, part, k) : vec2(0.25);\n"
                    + "    vec4 s = texture2D(air, (floor(first) + k + 0.5) * halfPx);\n"
                    + "    float w = (max(1.0 - abs(s.a - away) / (0.5 + 0.15 * away), 0.0) + 0.001) * e.x * e.y;\n"
                    + "    sum += s.rgb * w;\n"
                    + "    weight += w;\n"
                    + "  }\n"
                    + "  float grain = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715)))) - 0.5;\n"
                    + "  sum /= weight;\n"
                    + "  float most = max(max(sum.r, max(sum.g, sum.b)), 0.0001);\n"
                    + "  sum *= 0.45 * (1.0 - exp(-most / 0.45)) / most;\n" // (many lamps together never wash the picture out, and keep their colour)
                    + "  gl_FragColor = vec4(sum + (fract(grain + vec3(0.5, 0.83, 0.17)) - 0.5) * 1.6 / 255.0 * step(0.0005, max(sum.r, max(sum.g, sum.b))), 1.0);\n"
                    + "}", "Light fog");
            spotBroken = spotProgram == 0 || spotEvener == 0 || spotPut == 0;
            if (spotBroken) {
                return;
            }
        }
        int sw = Math.max(1, w / 2), sh = Math.max(1, h / 2);
        if (spotTex[0] == 0 || spotW != sw || spotH != sh) {
            spotW = sw;
            spotH = sh;
            for (int i = 0; i < 2; i++) {
                spotTex[i] = spotTex[i] == 0 ? McplusShaders.texture() : spotTex[i];
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, spotTex[i]);
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA16F, sw, sh, 0, GL11.GL_RGBA, GL11.GL_FLOAT, (ByteBuffer) null);
            }
        }
        into(spotTex[0], sw, sh);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, depth);
        GL20.glUseProgram(spotProgram);
        matrix(GL20.glGetUniformLocation(spotProgram, "inv"), inv);
        GL20.glUniform1i(GL20.glGetUniformLocation(spotProgram, "levels"), 1);
        GL13.glActiveTexture(GL13.GL_TEXTURE1);
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, McplusCastLight.levelTex);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        GL20.glUniform1i(GL20.glGetUniformLocation(spotProgram, "count"), n);
        u(spotProgram, "full", 1.0F / w, 1.0F / h);
        u(spotProgram, "camera", camera);
        u(spotProgram, "trace", trace ? 1.0F : 0.0F);
        FloatBuffer b = BufferUtils.createFloatBuffer(SPOTS * 4);
        b.put(at, 0, n * 4).flip();
        GL20.glUniform4(GL20.glGetUniformLocation(spotProgram, "at[0]"), b);
        b.clear();
        b.put(colour, 0, n * 3).flip();
        GL20.glUniform3(GL20.glGetUniformLocation(spotProgram, "colour[0]"), b);
        b.clear();
        b.put(beam, 0, n * 3).flip();
        GL20.glUniform3(GL20.glGetUniformLocation(spotProgram, "beam[0]"), b);
        b.clear();
        b.put(how, 0, n * 3).flip();
        GL20.glUniform3(GL20.glGetUniformLocation(spotProgram, "how[0]"), b);
        McplusShaders.quad();
        GL13.glActiveTexture(GL13.GL_TEXTURE1);
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, 0);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);

        // the 16 places evened out: over 4x4 of these pixels here, and between them when it is put into the picture
        // (nothing of earlier frames: the fog is nearer than the land behind it, so it trailed behind the view)
        GL20.glUseProgram(spotEvener);
        u(spotEvener, "px", 1.0F / sw, 1.0F / sh);
        into(spotTex[1], sw, sh);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, spotTex[0]);
        McplusShaders.quad();

        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, to);
        GL11.glViewport(0, 0, w, h);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, depth);
        GL13.glActiveTexture(GL13.GL_TEXTURE1);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, spotTex[1]);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        GL20.glUseProgram(spotPut);
        GL20.glUniform1i(GL20.glGetUniformLocation(spotPut, "air"), 1);
        matrix(GL20.glGetUniformLocation(spotPut, "inv"), inv);
        u(spotPut, "halfPx", 1.0F / sw, 1.0F / sh);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_ONE_MINUS_DST_COLOR, GL11.GL_ONE); // (never whiter than white)
        GL11.glColorMask(true, true, true, false);
        McplusShaders.quad();
        GL11.glColorMask(true, true, true, true);
        GL11.glDisable(GL11.GL_BLEND);
        GL20.glUseProgram(0);
    }

    private static int softProgram, evenProgram, packProgram, spreadProgram, spreadTex, spreadW, spreadH, softFbo, softDepth, softOwn = -1, softW, softH;
    /** Each pixel's lamp light and which face it is on; evened out half way; and in the end. */
    private static final int[] softTex = new int[4];

    /** The buffers for Lamp Shadow Softness. depth: the picture's own depth to share, 0 for one of its own. */
    static boolean softReady(int w, int h, int depth) {
        if (evenProgram == 0) {
            // 4x4 pixels of the same face, then 2x2 of those: each of the 64 points of a lamp once
            String same = "#version 120\nuniform sampler2D light, face; uniform vec2 px;\n"
                + "vec4 even(float n, float wide, float first) {\n"
                + "  vec2 uv = gl_TexCoord[0].st;\n"
                + "  vec4 f = texture2D(face, uv), own = texture2D(light, uv), sum = vec4(0.0);\n"
                + "  float weight = 0.0;\n"
                + "  if (f.a <= 0.0) discard;\n"
                + "  for (int i = 0; i < 16; i++) {\n"
                + "    vec2 k = vec2(mod(float(i), n), floor(float(i) / n));\n"
                + "    if (k.y >= n) break;\n"
                + "    vec2 at = uv + (first + k * wide) * px;\n"
                + "    vec4 g = texture2D(face, at);\n"
                + "    float off = abs(g.z - f.z);\n"
                + "    if (g.a > 0.0 && abs(g.x - f.x) + abs(g.y - f.y) < 0.1 && min(off, 8.0 - off) < 0.02 + 0.003 * f.a) { sum += texture2D(light, at); weight += 1.0; }\n"
                + "  }\n"
                + "  return weight > 0.0 ? sum / weight : own;\n"
                + "}\n";
            softProgram = McplusShaders.program(McplusShaders.FULLSCREEN_VS, same + "void main() { gl_FragColor = even(4.0, 1.0, -2.0); }", "Lamp shadow softness");
            String pack = "void main() {\n"
                + "  vec4 l = even(2.0, 4.0, -2.0);\n"
                + "  vec3 c = floor(clamp(l.gba, 0.0, 1.0) * 255.0 + 0.5);\n"
                + "  gl_FragColor = vec4(l.r, (c.r * 256.0 + c.g) / 65535.0, c.b / 255.0, min(texture2D(face, gl_TexCoord[0].st).a / 64.0, 1.0));\n" // (read in world.fsh)
                + "}";
            evenProgram = McplusShaders.program(McplusShaders.FULLSCREEN_VS, same + pack, "Lamp shadow softness");
            packProgram = McplusShaders.program(McplusShaders.FULLSCREEN_VS, same + pack.replace("even(2.0, 4.0, -2.0)", "even(1.0, 0.0, 0.0)"), "Lamp shadow softness");
            // rays for each fourth pixel only: each pixel takes the light of those of its own face round it; none: alpha 0, world.fsh follows its rays there
            spreadProgram = McplusShaders.program(McplusShaders.FULLSCREEN_VS, "#version 120\nuniform sampler2D light, face, depth; uniform vec2 px; uniform mat4 inv; uniform vec3 camera;\n"
                + "void main() {\n"
                + "  vec2 uv = gl_TexCoord[0].st, first = uv / px - 0.5, rest = fract(first);\n"
                + "  vec4 v = inv * vec4(vec3(uv, texture2D(depth, uv).r) * 2.0 - 1.0, 1.0);\n"
                + "  vec3 p = v.xyz / v.w, at0 = p + camera;\n"
                + "  float away = length(p), weight = 0.0;\n"
                + "  if (away > 63.0) discard;\n"
                + "  vec4 sum = vec4(0.0);\n"
                + "  for (int i = 0; i < 4; i++) {\n"
                + "    vec2 k = vec2(mod(float(i), 2.0), floor(float(i) / 2.0)), e = mix(1.0 - rest, rest, k), at = (floor(first) + k + 0.5) * px;\n"
                + "    vec4 f = texture2D(face, at);\n"
                + "    if (f.a <= 0.0 || abs(f.a - away) > 0.15 + 0.08 * away) continue;\n"
                + "    float near = step(abs(f.a - away), 0.3 + 0.01 * away), fits = near;\n" // (of another face, but right beside: better than nothing)
                + "    if (f.x < 8.0) {\n" // (plants: 9)
                + "      float down = step(2.0, f.x);\n"
                + "      vec2 xz = f.xy - 4.0 * down;\n"
                + "      vec3 n = vec3(xz.x, (1.0 - 2.0 * down) * sqrt(max(1.0 - dot(xz, xz), 0.0)), xz.y);\n"
                + "      float off = abs(mod(dot(n, at0), 8.0) - f.z);\n"
                + "      fits = step(min(off, 8.0 - off), 0.03 + 0.004 * away);\n"
                + "    }\n"
                + "    if (max(near, fits) < 0.5) continue;\n"
                + "    vec4 l = texture2D(light, at);\n"
                + "    float rg = floor(l.g * 65535.0 + 0.5), w = e.x * e.y * mix(0.0001, 1.0, fits) + 0.0001 * (0.1 + fits);\n"
                + "    sum += vec4(l.r, floor(rg / 256.0), mod(rg, 256.0), l.b * 255.0) * w;\n"
                + "    weight += w;\n"
                + "  }\n"
                + "  if (weight <= 0.0) discard;\n"
                + "  sum /= weight;\n"
                + "  vec3 c = floor(sum.gba + 0.5);\n"
                + "  gl_FragColor = vec4(sum.r, (c.r * 256.0 + c.g) / 65535.0, c.b / 255.0, away / 64.0);\n"
                + "}", "Lamp shadow softness");
            evenProgram = softProgram == 0 || evenProgram == 0 || packProgram == 0 || spreadProgram == 0 ? -1 : evenProgram;
        }
        if (evenProgram < 0) {
            return false;
        }
        if (softFbo == 0 || softW != w || softH != h || softOwn != depth) {
            freeSoft();
            softW = w;
            softH = h;
            softOwn = depth;
            int was = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D), before = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
            for (int i = 0; i < 4; i++) {
                softTex[i] = McplusShaders.texture();
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, i == 3 ? GL11.GL_RGBA16 : GL30.GL_RGBA16F, w, h, 0, GL11.GL_RGBA, GL11.GL_FLOAT, (ByteBuffer) null);
            }
            softFbo = GL30.glGenFramebuffers();
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, softFbo);
            java.nio.IntBuffer both = BufferUtils.createIntBuffer(2);
            for (int i = 0; i < 2; i++) {
                GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0 + i, GL11.GL_TEXTURE_2D, softTex[i], 0);
                both.put(i, GL30.GL_COLOR_ATTACHMENT0 + i);
            }
            GL20.glDrawBuffers(both);
            if (depth == 0) {
                softDepth = McplusShaders.texture();
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL14.GL_DEPTH_COMPONENT24, w, h, 0, GL11.GL_DEPTH_COMPONENT, GL11.GL_UNSIGNED_INT, (ByteBuffer) null);
            }
            GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL11.GL_TEXTURE_2D, depth == 0 ? softDepth : depth, 0);
            if (GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE) {
                evenProgram = -1;
            }
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, before);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, was);
        }
        return evenProgram > 0;
    }

    static void softBegin(boolean ownDepth) {
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, softFbo);
        GL11.glClearColor(0.0F, 0.0F, 0.0F, 0.0F);
        GL11.glClear(GL11.GL_COLOR_BUFFER_BIT | (ownDepth ? GL11.GL_DEPTH_BUFFER_BIT : 0));
    }

    /** From half the size (even, rough) to all pixels, whose depth is known by now (between McplusShaders.begin and end). */
    static int spread(int depth, int w, int h, float[] inv, float[] camera) {
        if (spreadTex == 0 || spreadW != w || spreadH != h) {
            spreadTex = spreadTex == 0 ? McplusShaders.texture() : spreadTex;
            spreadW = w;
            spreadH = h;
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, spreadTex);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA16, w, h, 0, GL11.GL_RGBA, GL11.GL_FLOAT, (ByteBuffer) null);
        }
        into(spreadTex, w, h);
        GL11.glClearColor(0.0F, 0.0F, 0.0F, 0.0F);
        GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
        GL20.glUseProgram(spreadProgram);
        int[] t = {softTex[3], softTex[1], depth};
        String[] n = {"light", "face", "depth"};
        for (int i = 2; i >= 0; i--) {
            GL13.glActiveTexture(GL13.GL_TEXTURE0 + i);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, t[i]);
            GL20.glUniform1i(GL20.glGetUniformLocation(spreadProgram, n[i]), i);
        }
        matrix(GL20.glGetUniformLocation(spreadProgram, "inv"), inv);
        u(spreadProgram, "camera", camera);
        u(spreadProgram, "px", 1.0F / softW, 1.0F / softH);
        McplusShaders.quad();
        GL20.glUseProgram(0);
        return spreadTex;
    }

    /** Evens out what was just drawn (between McplusShaders.begin and end); returns the picture world.fsh reads. rough: 4x4 places only. */
    static int even(int w, int h, boolean rough) {
        for (int i = 0; i < 2; i++) {
            int p = i == 0 ? softProgram : rough ? packProgram : evenProgram;
            if (fbo == 0) {
                fbo = GL30.glGenFramebuffers();
            }
            into(softTex[2 + i], w, h);
            GL11.glClearColor(0.0F, 0.0F, 0.0F, 0.0F);
            GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
            GL20.glUseProgram(p);
            GL20.glUniform1i(GL20.glGetUniformLocation(p, "face"), 1);
            u(p, "px", 1.0F / w, 1.0F / h);
            GL13.glActiveTexture(GL13.GL_TEXTURE1);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, softTex[1]);
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, softTex[i * 2]);
            McplusShaders.quad();
        }
        GL20.glUseProgram(0);
        return softTex[3];
    }

    private static void freeSoft() {
        for (int i = 0; i < 4; i++) {
            if (softTex[i] != 0) {
                GL11.glDeleteTextures(softTex[i]);
                softTex[i] = 0;
            }
        }
        if (softDepth != 0) {
            GL11.glDeleteTextures(softDepth);
        }
        if (softFbo != 0) {
            GL30.glDeleteFramebuffers(softFbo);
        }
        softDepth = softFbo = 0;
    }

    /** What glows in a finished picture (marked in its alpha, see world.fsh), at half size with smaller copies (between McplusShaders.begin and end). */
    static int glow(int scene, int w, int h) {
        if (!ready()) {
            return 0;
        }
        int hw = Math.max(1, w / 2), hh = Math.max(1, h / 2);
        if (glowTex == 0 || glowW != hw || glowH != hh) {
            glowTex = glowTex == 0 ? McplusShaders.texture() : glowTex;
            glowW = hw;
            glowH = hh;
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, glowTex);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_R11F_G11F_B10F, hw, hh, 0, GL11.GL_RGB, GL11.GL_FLOAT, (ByteBuffer) null);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL, 5);
        }
        into(glowTex, hw, hh);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, scene);
        GL20.glUseProgram(glowProgram);
        GL20.glUniform2f(uStep, 1.0F / w, 1.0F / h);
        McplusShaders.quad();
        GL20.glUseProgram(0);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, glowTex);
        GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
        return glowTex;
    }

    private static int meterProgram, meterTex, meterAt;
    private static final int[] meterPbo = new int[4];
    /** How bright the picture was a few frames ago (0-1, its middle counts most); below 0: not known. */
    static float metered = -1.0F;
    private static final FloatBuffer METER = BufferUtils.createFloatBuffer(4);

    /** Measures a finished picture for Eye Adaptation (between McplusShaders.begin and end); read back later, so that nothing waits. */
    static void meter(int scene) {
        if (meterProgram < 0 || !ready()) {
            return;
        }
        if (meterProgram == 0) {
            meterProgram = McplusShaders.program(McplusShaders.FULLSCREEN_VS, "#version 120\nuniform sampler2D scene;\n"
                + "void main() {\n"
                + "  vec2 uv = gl_TexCoord[0].st, c = uv * 2.0 - 1.0;\n"
                + "  float sum = 0.0, w = 0.15 + exp(-2.5 * dot(c, c));\n"
                + "  for (int i = 0; i < 4; i++) sum += log2(dot(clamp(texture2D(scene, uv + (vec2(mod(float(i), 2.0), floor(float(i) / 2.0)) - 0.5) / 64.0).rgb, 0.0, 1.0), vec3(0.299, 0.587, 0.114)) + 0.01);\n"
                + "  gl_FragColor = vec4(sum * 0.25 * w, w, 0.0, 1.0);\n"
                + "}", "Exposure");
            if (meterProgram == 0) {
                meterProgram = -1;
                return;
            }
            meterTex = McplusShaders.texture();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, meterTex);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RG16F, 32, 32, 0, GL11.GL_RGBA, GL11.GL_FLOAT, (ByteBuffer) null);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL, 5);
            for (int i = 0; i < meterPbo.length; i++) {
                meterPbo[i] = GL15.glGenBuffers();
                GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, meterPbo[i]);
                GL15.glBufferData(GL21.GL_PIXEL_PACK_BUFFER, 16L, GL15.GL_STREAM_READ);
            }
        }
        into(meterTex, 32, 32);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, scene);
        GL20.glUseProgram(meterProgram);
        McplusShaders.quad();
        GL20.glUseProgram(0);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, meterTex);
        GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
        GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, meterPbo[meterAt & 3]);
        GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 5, GL11.GL_RGBA, GL11.GL_FLOAT, 0L);
        meterAt++;
        if (meterAt >= 4) { // three frames old
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, meterPbo[meterAt & 3]);
            METER.clear();
            GL15.glGetBufferSubData(GL21.GL_PIXEL_PACK_BUFFER, 0L, METER);
            float v = (float) Math.pow(2.0, METER.get(0) / METER.get(1)) - 0.01F;
            metered = v >= 0.0F && v <= 1.0F ? v : metered;
        }
        GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
    }

    /** The pack is dropped or the window's size changes. */
    static void free() {
        freeSoft();
        for (int t : new int[] {aoTex, glowTex, depthTex, airTex, airShare}) {
            if (t != 0) {
                GL11.glDeleteTextures(t);
            }
        }
        if (depthFbo != 0) {
            GL30.glDeleteFramebuffers(depthFbo);
        }
        aoTex = glowTex = depthTex = airTex = airShare = depthFbo = 0;
    }
}
