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
 * mcplus: the isometric screenshot fog. A pass over the finished world: each pixel's place on the ground comes from
 * the depth buffer (linear in the orthographic view), and it fades into the fog colour by how far it is from the
 * middle of the loaded world, and fully at the edge of the loaded world at 100% (so the edges never show).
 */
final class McplusIsoFog {
    private static boolean broken;
    private static int program;
    private static int depthTex;
    private static int depthMsTex;
    private static int depthFbo;
    private static int texW;
    private static int texH;
    private static int uBox, uClip, uRot, uDist, uRect, uRange, uEdge, uFog;
    private static final FloatBuffer M = BufferUtils.createFloatBuffer(9);

    private McplusIsoFog() {
    }

    static void apply(Minecraft mc, float r, float g, float b) {
        McplusIso.endWorld();
        float f = McplusIso.fog / 100.0F;
        if (f <= 0.0F || broken || mc.displayWidth <= 0 || mc.displayHeight <= 0) {
            return;
        }
        if (program == 0 && !create()) {
            return;
        }
        int w = McplusShaderWorld.width(mc);
        int h = McplusShaderWorld.height(mc);
        size(w, h);
        int ms = McplusShaderWorld.sampledFbo();
        if (ms != 0) {
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, depthFbo);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, ms);
            GL30.glBlitFramebuffer(0, 0, w, h, 0, 0, w, h, GL11.GL_DEPTH_BUFFER_BIT, GL11.GL_NEAREST);
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, ms);
        } else {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, depthTex);
            GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, w, h);
        }
        McplusShaders.begin();
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glColorMask(true, true, true, false);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, ms != 0 ? depthMsTex : depthTex);
        GL20.glUseProgram(program);
        GL20.glUniform4f(uBox, (float) McplusIso.boxL, (float) McplusIso.boxR, (float) McplusIso.boxB, (float) McplusIso.boxT);
        GL20.glUniform2f(uClip, 1.0F, (float) (McplusIso.dist * 2.0));
        GL20.glUniform1f(uDist, (float) McplusIso.dist);
        // eye -> world (relative to the centre point): the transpose of rotate(pitch, x) * rotate(yaw + 180, y)
        double a = Math.toRadians(McplusIso.pitch);
        double c = Math.toRadians(McplusIso.yaw + 180.0F);
        float ca = (float) Math.cos(a), sa = (float) Math.sin(a), cc = (float) Math.cos(c), sc = (float) Math.sin(c);
        // R = Rx * Ry, rows: (cc, 0, sc), (sa*sc, ca, -sa*cc), (-ca*sc, sa, ca*cc); given row by row, read as R^T
        M.clear();
        M.put(cc).put(0.0F).put(sc).put(sa * sc).put(ca).put(-sa * cc).put(-ca * sc).put(sa).put(ca * cc).flip();
        GL20.glUniformMatrix3(uRot, false, M);
        float x0 = (float) (McplusIso.areaX0 - McplusIso.cx);
        float z0 = (float) (McplusIso.areaZ0 - McplusIso.cz);
        float x1 = (float) (McplusIso.areaX1 - McplusIso.cx);
        float z1 = (float) (McplusIso.areaZ1 - McplusIso.cz);
        GL20.glUniform4f(uRect, x0, z0, x1, z1);
        float half = Math.max(16.0F, Math.min(McplusIso.areaX1 - McplusIso.areaX0, McplusIso.areaZ1 - McplusIso.areaZ0) / 2.0F);
        GL20.glUniform3f(uRange, half * (1.4F - 0.8F * f), half * (2.0F - 1.0F * f), 6.0F + 26.0F * f);
        GL20.glUniform1f(uEdge, f);
        GL20.glUniform3f(uFog, r, g, b);
        McplusShaders.quad();
        GL20.glUseProgram(0);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
        GL11.glColorMask(true, true, true, true);
        McplusShaders.end();
        McplusShaderWorld.resume();
    }

    private static void size(int w, int h) {
        if (w == texW && h == texH) {
            return;
        }
        texW = w;
        texH = h;
        int prev = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, depthTex);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL14.GL_DEPTH_COMPONENT24, w, h, 0, GL11.GL_DEPTH_COMPONENT, GL11.GL_UNSIGNED_INT, (java.nio.ByteBuffer) null);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, depthMsTex);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_DEPTH24_STENCIL8, w, h, 0, GL30.GL_DEPTH_STENCIL, GL30.GL_UNSIGNED_INT_24_8, (java.nio.ByteBuffer) null);
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, depthFbo);
        GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_STENCIL_ATTACHMENT, GL11.GL_TEXTURE_2D, depthMsTex, 0);
        GL11.glDrawBuffer(GL11.GL_NONE);
        GL11.glReadBuffer(GL11.GL_NONE);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, prev);
    }

    private static int depthTexture() {
        int t = McplusShaders.texture();
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, GL11.GL_NONE);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
        return t;
    }

    private static boolean create() {
        if (!GLContext.getCapabilities().OpenGL30) {
            broken = true;
            return false;
        }
        program = McplusShaders.program(McplusShaders.FULLSCREEN_VS,
            "uniform sampler2D depth; uniform vec4 box; uniform vec2 clip; uniform mat3 rot; uniform float dist;\n"
            + "uniform vec4 rect; uniform vec3 range; uniform float edgeAmt; uniform vec3 fogCol;\n"
            + "void main() {\n"
            + "  vec2 uv = gl_TexCoord[0].st;\n"
            + "  float d = texture2D(depth, uv).r;\n"
            + "  if (d >= 1.0) { gl_FragColor = vec4(fogCol, 0.0); return; }\n" // nothing drawn: already the fog colour
            + "  vec3 e = vec3(mix(box.x, box.y, uv.x), mix(box.z, box.w, uv.y), dist - (clip.x + d * (clip.y - clip.x)));\n"
            + "  vec3 p = rot * e;\n"
            + "  float f = smoothstep(range.x, range.y, length(p.xz - (rect.xy + rect.zw) * 0.5));\n"
            + "  float edge = min(min(p.x - rect.x, rect.z - p.x), min(p.z - rect.y, rect.w - p.z));\n"
            + "  f = max(f, edgeAmt * (1.0 - smoothstep(0.0, range.z, edge)));\n"
            + "  gl_FragColor = vec4(fogCol, f);\n"
            + "}", "Isometric fog");
        if (program == 0) {
            broken = true;
            return false;
        }
        GL20.glUseProgram(program);
        GL20.glUniform1i(GL20.glGetUniformLocation(program, "depth"), 0);
        uBox = GL20.glGetUniformLocation(program, "box");
        uClip = GL20.glGetUniformLocation(program, "clip");
        uRot = GL20.glGetUniformLocation(program, "rot");
        uDist = GL20.glGetUniformLocation(program, "dist");
        uRect = GL20.glGetUniformLocation(program, "rect");
        uRange = GL20.glGetUniformLocation(program, "range");
        uEdge = GL20.glGetUniformLocation(program, "edgeAmt");
        uFog = GL20.glGetUniformLocation(program, "fogCol");
        GL20.glUseProgram(0);
        depthTex = depthTexture();
        depthMsTex = depthTexture();
        depthFbo = GL30.glGenFramebuffers();
        return true;
    }
}
