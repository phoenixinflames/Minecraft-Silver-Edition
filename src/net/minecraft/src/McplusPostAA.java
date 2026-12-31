package net.minecraft.src;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GLContext;

/**
 * mcplus: antialiasing done on the finished picture of the world (before the HUD), much cheaper than multisampling.
 * Both are our own shaders, written from the published descriptions of the techniques.
 * <ul>
 * <li>FXAA (McplusOptions.antialiasing == -1): one pass. Where the brightness changes sharply it finds which way the
 * edge runs, walks along it to both ends, and shifts the sample across the edge by how far the pixel is from the
 * nearer end (plus a little for single-pixel detail).</li>
 * <li>SMAA (== -2): three passes, in the style of morphological antialiasing. 1: edges between pixels whose brightness
 * differs clearly (and not much less than the strongest nearby difference). 2: for each edge, walk to both ends, see
 * which way the outline turns at each end (up, down or not at all) and so rebuild the slanted line the staircase stands
 * for; the area of each of the two pixels on the wrong side of that line is stored. 3: each pixel mixes in its
 * neighbours by those areas. Sharper than FXAA: only real staircases are touched.</li>
 * </ul>
 * Unlike multisampling these also smooth the cut-out edges of leaves, grass and flowers.
 */
public final class McplusPostAA {
    static final int FXAA = -1;
    static final int SMAA = -2;
    private static final int SEARCH = 16; // SMAA: pixels walked along an edge each way

    private static int fxaa;
    private static int smaaEdges;
    private static int smaaWeights;
    private static int smaaBlend;
    private static int sceneTex;
    private static int edgeTex;
    private static int weightTex;
    private static int edgeFbo;
    private static int weightFbo;
    private static int[] textures;
    private static int[] programs;
    private static boolean sceneLinear;
    private static int texW;
    private static int texH;
    private static boolean broken;
    static long lastNanos; // time of the last pass, for the self-test

    private McplusPostAA() {}

    static boolean on() {
        return (McplusOptions.antialiasing == FXAA || McplusOptions.antialiasing == SMAA) && !broken;
    }

    /** After the world (and the hand), before the HUD. */
    static void apply(int w, int h) {
        boolean done = small;
        small = false;
        if (!done) {
            apply(w, h, McplusMsaa.activeFbo()); // the window (multisampling is off with these)
        }
    }

    private static boolean small; // this frame's picture had it before it was enlarged

    /** This frame is smooth already. */
    static void skip() {
        small = true;
    }

    /** Before McplusUpscale enlarges the picture in target (bound). */
    static void applySmall(int w, int h, int target) {
        apply(w, h, target);
        small = true;
    }

    private static void apply(int w, int h, int target) {
        if (!on() || w <= 0 || h <= 0) {
            return;
        }
        if (fxaa == 0 && !create()) {
            return;
        }
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, target);
        long t0 = System.nanoTime();
        McplusShaders.begin();
        GL11.glViewport(0, 0, w, h);
        OpenGlHelper.setActiveTexture(OpenGlHelper.lightmapTexUnit);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
        GL11.glEnable(GL11.GL_TEXTURE_2D);

        if (w != texW || h != texH) {
            texW = w;
            texH = h;
            for (int t : textures) {
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, t);
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, w, h, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (java.nio.ByteBuffer) null);
            }
            for (int prog : programs) { // a program keeps its uniforms: the pixel size is set only when it changes
                GL20.glUseProgram(prog);
                GL20.glUniform2f(GL20.glGetUniformLocation(prog, "px"), 1.0F / w, 1.0F / h);
            }
        }
        boolean fx = McplusOptions.antialiasing == FXAA;
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, sceneTex);
        if (fx != sceneLinear) { // FXAA reads between pixels, SMAA exactly on them
            sceneLinear = fx;
            int f = fx ? GL11.GL_LINEAR : GL11.GL_NEAREST;
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, f);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, f);
        }
        GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, w, h);

        if (fx) {
            GL20.glUseProgram(fxaa);
            McplusShaders.quad();
        } else {
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, edgeFbo);
            GL20.glUseProgram(smaaEdges);
            McplusShaders.quad();

            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, weightFbo);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, edgeTex);
            GL20.glUseProgram(smaaWeights);
            McplusShaders.quad();

            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, target);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, sceneTex);
            OpenGlHelper.setActiveTexture(OpenGlHelper.lightmapTexUnit);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, weightTex);
            OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
            GL20.glUseProgram(smaaBlend);
            McplusShaders.quad();
            OpenGlHelper.setActiveTexture(OpenGlHelper.lightmapTexUnit);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
            OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
        }
        GL20.glUseProgram(0);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
        McplusShaders.end();
        lastNanos = System.nanoTime() - t0;
    }

    private static final String VS = "#version 120\n" + McplusShaders.FULLSCREEN_VS;
    private static final String LUMA = "float luma(vec3 c) { return dot(c, vec3(0.299, 0.587, 0.114)); }\n";

    private static final String FXAA_FS = "#version 120\n"
        + "uniform sampler2D tex; uniform vec2 px;\n" + LUMA
        + "float L(vec2 uv) { return luma(texture2D(tex, uv).rgb); }\n"
        + "void main() {\n"
        + "  vec2 uv = gl_TexCoord[0].st;\n"
        + "  vec3 cM = texture2D(tex, uv).rgb; float lM = luma(cM);\n"
        + "  float lN = L(uv + vec2(0.0, px.y)), lS = L(uv - vec2(0.0, px.y)), lE = L(uv + vec2(px.x, 0.0)), lW = L(uv - vec2(px.x, 0.0));\n"
        + "  float lMax = max(lM, max(max(lN, lS), max(lE, lW))), lMin = min(lM, min(min(lN, lS), min(lE, lW)));\n"
        + "  float range = lMax - lMin;\n"
        + "  if (range < max(0.0312, lMax * 0.125)) { gl_FragColor = vec4(cM, 1.0); return; }\n"
        + "  float lNE = L(uv + px), lSW = L(uv - px), lNW = L(uv + vec2(-px.x, px.y)), lSE = L(uv + vec2(px.x, -px.y));\n"
        // single-pixel detail: how far this pixel stands out from the average around it
        + "  float avg = (2.0 * (lN + lS + lE + lW) + lNE + lNW + lSE + lSW) / 12.0;\n"
        + "  float sub = smoothstep(0.0, 1.0, clamp(abs(avg - lM) / range, 0.0, 1.0)); sub = sub * sub * 0.75;\n"
        // which way the edge runs
        + "  float eH = abs(lNW + lSW - 2.0 * lW) + 2.0 * abs(lN + lS - 2.0 * lM) + abs(lNE + lSE - 2.0 * lE);\n"
        + "  float eV = abs(lNW + lNE - 2.0 * lN) + 2.0 * abs(lW + lE - 2.0 * lM) + abs(lSW + lSE - 2.0 * lS);\n"
        + "  bool horz = eH >= eV;\n"
        + "  float l1 = horz ? lS : lW, l2 = horz ? lN : lE;\n"
        + "  float g1 = abs(l1 - lM), g2 = abs(l2 - lM);\n"
        + "  float stepLen = horz ? px.y : px.x;\n"
        + "  float lEdge, grad;\n"
        + "  if (g1 >= g2) { stepLen = -stepLen; lEdge = 0.5 * (l1 + lM); grad = g1; } else { lEdge = 0.5 * (l2 + lM); grad = g2; }\n"
        + "  vec2 e = uv; if (horz) e.y += stepLen * 0.5; else e.x += stepLen * 0.5;\n"
        + "  vec2 dir = horz ? vec2(px.x, 0.0) : vec2(0.0, px.y);\n"
        + "  float gs = grad * 0.25;\n"
        // walk along the edge both ways until the brightness along it changes
        + "  vec2 p1 = e - dir, p2 = e + dir;\n"
        + "  float d1 = L(p1) - lEdge, d2 = L(p2) - lEdge;\n"
        + "  bool r1 = abs(d1) >= gs, r2 = abs(d2) >= gs;\n"
        + "  float q[12]; q[0]=1.0; q[1]=1.0; q[2]=1.0; q[3]=1.0; q[4]=1.0; q[5]=1.5; q[6]=2.0; q[7]=2.0; q[8]=2.0; q[9]=2.0; q[10]=4.0; q[11]=8.0;\n"
        + "  for (int i = 0; i < 12; i++) {\n"
        + "    if (r1 && r2) break;\n"
        + "    if (!r1) { p1 -= dir * q[i]; d1 = L(p1) - lEdge; r1 = abs(d1) >= gs; }\n"
        + "    if (!r2) { p2 += dir * q[i]; d2 = L(p2) - lEdge; r2 = abs(d2) >= gs; }\n"
        + "  }\n"
        + "  float dist1 = horz ? uv.x - p1.x : uv.y - p1.y, dist2 = horz ? p2.x - uv.x : p2.y - uv.y;\n"
        + "  bool near1 = dist1 < dist2;\n"
        + "  float off = 0.5 - min(dist1, dist2) / (dist1 + dist2);\n"
        + "  bool right = ((near1 ? d1 : d2) < 0.0) != (lM < lEdge);\n"
        + "  float fin = max(right ? off : 0.0, sub);\n"
        + "  vec2 f = uv; if (horz) f.y += fin * stepLen; else f.x += fin * stepLen;\n"
        + "  gl_FragColor = vec4(texture2D(tex, f).rgb, 1.0);\n"
        + "}";

    // pass 1: r = edge on this pixel's left side, g = edge on its top side
    private static final String EDGES_FS = "#version 120\n"
        + "uniform sampler2D tex; uniform vec2 px;\n" + LUMA
        + "float L(vec2 o) { return luma(texture2D(tex, (gl_FragCoord.xy + o) * px).rgb); }\n"
        + "void main() {\n"
        + "  float l = L(vec2(0.0)), lLeft = L(vec2(-1.0, 0.0)), lTop = L(vec2(0.0, 1.0));\n"
        + "  vec2 d = abs(l - vec2(lLeft, lTop));\n"
        + "  vec2 e = step(vec2(0.1), d);\n"
        + "  if (e.x + e.y == 0.0) { gl_FragColor = vec4(0.0); return; }\n"
        // a weak edge beside a much stronger one is texture detail, not an outline
        + "  vec2 m = max(d, abs(l - vec2(L(vec2(1.0, 0.0)), L(vec2(0.0, -1.0)))));\n"
        + "  m = max(m, abs(vec2(lLeft, lTop) - vec2(L(vec2(-2.0, 0.0)), L(vec2(0.0, 2.0)))));\n"
        + "  e *= step(max(m.x, m.y), 2.0 * d);\n"
        + "  gl_FragColor = vec4(e, 0.0, 0.0);\n"
        + "}";

    // pass 2: x = area of this pixel to take from the pixel above, y = area of the pixel above to take from this one,
    // z/w the same for the pixel to the left
    private static final String WEIGHTS_FS = "#version 120\n"
        + "uniform sampler2D tex; uniform vec2 px;\n"
        + "const int SEARCH = " + SEARCH + ";\n"
        + "vec2 E(float x, float y) { return texture2D(tex, (gl_FragCoord.xy + vec2(x, y)) * px).rg; }\n"
        // how the outline turns at an end: towards our side (-0.5), the neighbour's side (+0.5) or not at all
        + "float turn(float ours, float theirs) { return ours > 0.5 && theirs < 0.5 ? -0.5 : theirs > 0.5 && ours < 0.5 ? 0.5 : 0.0; }\n"
        // the rebuilt line runs from height a at the start (-n1) through 0 at the middle to height b at the end (n2 + 1);
        // returns the areas of this pixel ([0, 1]) below 0 (x) and above 0 (y)
        + "vec2 area(float n1, float n2, float a, float b) {\n"
        + "  float s = -n1, t = n2 + 1.0, m = 0.5 * (s + t), hw = m - s;\n"
        + "  float v = 0.0;\n"
        + "  float x0 = 0.0, x1 = clamp(m, 0.0, 1.0);\n"
        + "  if (x1 > x0) v += a / hw * ((m - x0) * (m - x0) - (m - x1) * (m - x1)) * 0.5;\n"
        + "  float w = 0.0;\n"
        + "  x0 = clamp(m, 0.0, 1.0); x1 = 1.0;\n"
        + "  if (x1 > x0) w += b / hw * ((x1 - m) * (x1 - m) - (x0 - m) * (x0 - m)) * 0.5;\n"
        + "  return vec2(max(-v, 0.0) + max(-w, 0.0), max(v, 0.0) + max(w, 0.0));\n"
        + "}\n"
        + "void main() {\n"
        + "  vec2 e = E(0.0, 0.0);\n"
        + "  vec4 o = vec4(0.0);\n"
        + "  if (e.y > 0.5) {\n" // top edge: walk left and right
        + "    float n1 = 0.0, n2 = 0.0;\n"
        + "    for (int i = 1; i <= SEARCH; i++) { if (E(-float(i), 0.0).g < 0.5) break; n1 = float(i); }\n"
        + "    for (int i = 1; i <= SEARCH; i++) { if (E(float(i), 0.0).g < 0.5) break; n2 = float(i); }\n"
        + "    float a = n1 < float(SEARCH) ? turn(E(-n1, 0.0).r, E(-n1, 1.0).r) : 0.0;\n"
        + "    float b = n2 < float(SEARCH) ? turn(E(n2 + 1.0, 0.0).r, E(n2 + 1.0, 1.0).r) : 0.0;\n"
        + "    o.xy = area(n1, n2, a, b);\n"
        + "  }\n"
        + "  if (e.x > 0.5) {\n" // left edge: walk down and up
        + "    float n1 = 0.0, n2 = 0.0;\n"
        + "    for (int i = 1; i <= SEARCH; i++) { if (E(0.0, -float(i)).r < 0.5) break; n1 = float(i); }\n"
        + "    for (int i = 1; i <= SEARCH; i++) { if (E(0.0, float(i)).r < 0.5) break; n2 = float(i); }\n"
        + "    float a = n1 < float(SEARCH) ? turn(E(0.0, -n1 - 1.0).g, E(-1.0, -n1 - 1.0).g) : 0.0;\n"
        + "    float b = n2 < float(SEARCH) ? turn(E(0.0, n2).g, E(-1.0, n2).g) : 0.0;\n"
        + "    o.zw = area(n1, n2, a, b);\n"
        + "  }\n"
        + "  gl_FragColor = o;\n"
        + "}";

    // pass 3: mix in the four neighbours by the stored areas
    private static final String BLEND_FS = "#version 120\n"
        + "uniform sampler2D tex; uniform sampler2D weights; uniform vec2 px;\n"
        + "vec3 C(float x, float y) { return texture2D(tex, (gl_FragCoord.xy + vec2(x, y)) * px).rgb; }\n"
        + "vec4 W(float x, float y) { return texture2D(weights, (gl_FragCoord.xy + vec2(x, y)) * px); }\n"
        + "void main() {\n"
        + "  vec4 w = W(0.0, 0.0);\n"
        + "  float up = w.x, left = w.z, down = W(0.0, -1.0).y, right = W(1.0, 0.0).w;\n"
        + "  float sum = up + left + down + right;\n"
        + "  vec3 c = C(0.0, 0.0);\n"
        + "  if (sum <= 0.0) { gl_FragColor = vec4(c, 1.0); return; }\n"
        + "  float k = sum > 1.0 ? 1.0 / sum : 1.0;\n"
        + "  vec3 mixed = c * (1.0 - sum * k) + (C(0.0, 1.0) * up + C(-1.0, 0.0) * left + C(0.0, -1.0) * down + C(1.0, 0.0) * right) * k;\n"
        + "  gl_FragColor = vec4(mixed, 1.0);\n"
        + "}";

    private static boolean create() {
        if (!GLContext.getCapabilities().OpenGL30) {
            return fail("FXAA/SMAA need OpenGL 3.0");
        }
        fxaa = McplusShaders.program(VS, FXAA_FS, "FXAA");
        smaaEdges = McplusShaders.program(VS, EDGES_FS, "SMAA edges");
        smaaWeights = McplusShaders.program(VS, WEIGHTS_FS, "SMAA weights");
        smaaBlend = McplusShaders.program(VS, BLEND_FS, "SMAA blend");
        if (fxaa == 0 || smaaEdges == 0 || smaaWeights == 0 || smaaBlend == 0) {
            fxaa = 0;
            return fail("FXAA/SMAA shaders did not compile");
        }
        programs = new int[] {fxaa, smaaEdges, smaaWeights, smaaBlend};
        for (int prog : programs) {
            GL20.glUseProgram(prog);
            GL20.glUniform1i(GL20.glGetUniformLocation(prog, "tex"), 0);
        }
        GL20.glUniform1i(GL20.glGetUniformLocation(smaaBlend, "weights"), 1);
        GL20.glUseProgram(0);
        sceneTex = McplusShaders.texture();
        edgeTex = McplusShaders.texture();
        weightTex = McplusShaders.texture();
        textures = new int[] {sceneTex, edgeTex, weightTex};
        for (int t : new int[] {edgeTex, weightTex}) { // framebuffers need storage to be complete
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, t);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, 16, 16, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (java.nio.ByteBuffer) null);
        }
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
        edgeFbo = fbo(edgeTex);
        weightFbo = fbo(weightTex);
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, McplusMsaa.activeFbo());
        if (edgeFbo == 0 || weightFbo == 0) {
            fxaa = 0;
            return fail("SMAA framebuffers incomplete");
        }
        texW = texH = 0; // sized on first use
        sceneLinear = false;
        return true;
    }

    private static int fbo(int tex) {
        int f = GL30.glGenFramebuffers();
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, f);
        GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, tex, 0);
        if (GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE) {
            return 0;
        }
        return f;
    }

    private static boolean fail(String why) {
        broken = true;
        Minecraft.getMinecraft().getLogAgent().logWarning(why + "; antialiasing is off");
        return false;
    }
}
