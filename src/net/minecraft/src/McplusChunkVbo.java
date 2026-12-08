package net.minecraft.src;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.List;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GLContext;

/**
 * mcplus: chunk meshes in vertex buffers instead of display lists. Display lists made the driver compile every
 * rebuilt chunk on the main thread (glEndList was over a quarter of the main thread's time while chunks
 * loaded); a buffer upload is a plain copy.
 *
 * Positions are stored relative to the corner of the chunk's render list (with vanilla's crack-hiding scale
 * already applied), so every chunk of a list is drawn at the list's matrix: a chunk is one bind and its draws.
 * Texture coordinates are 16-bit (the atlas sprites have a 16-texel border, so the rounding never shows),
 * which keeps a vertex at 24 bytes. The vertices are converted on the chunk builder threads.
 *
 * Meshes are kept under the chunk's display list id (list + pass), so everything that passes those ids
 * around (render lists, fading ghosts) keeps working; draw(id) replaces glCallList(id). Option: Performance >
 * Vertex Buffers (off = the old display lists).
 */
public final class McplusChunkVbo {
    private McplusChunkVbo() {}

    /** Vertex: 3 floats position, 2 shorts texture ((u - 0.5) * 65536), 4 bytes colour, 2 shorts lightmap. */
    static final int STRIDE = 24;
    private static final float UV = 65536.0F;
    private static final float FIX = 1.000001F; // vanilla's tiny scale around the chunk centre that hides cracks

    private static final class Mesh {
        int buffer;
        int vao; // holds the buffer's vertex pointers, so a draw is a bind and the draws
        int[] ranges = new int[3]; // mode, first, count, ...
        int rangeCount;
    }

    private static Mesh[] meshes = new Mesh[4096];
    private static ByteBuffer staging = GLAllocation.createDirectByteBuffer(1 << 20);
    private static boolean drawing;
    private static Boolean supported;
    private static boolean vaos;

    /** True when chunks go into vertex buffers (option on and the graphics card can). */
    public static boolean on() {
        if (supported == null) {
            supported = GLContext.getCapabilities().OpenGL15;
            vaos = GLContext.getCapabilities().OpenGL30 && !Boolean.getBoolean("mcplus.novao");
        }
        return McplusOptions.vertexBuffers && supported;
    }

    private static Mesh mesh(int id, boolean make) {
        if (id < 0) {
            return null;
        }
        if (id >= meshes.length) {
            if (!make) {
                return null;
            }
            Mesh[] n = new Mesh[Math.max(id + 1, meshes.length * 2)];
            System.arraycopy(meshes, 0, n, 0, meshes.length);
            meshes = n;
        }
        Mesh m = meshes[id];
        if (m == null && make) {
            m = meshes[id] = new Mesh();
        }
        return m;
    }

    /** A chunk pass's vertices in buffer format, made on any thread. */
    static final class Packed {
        int[] data;
        int ints;
        int[] ranges = new int[3]; // mode, first, count, ...
        int rangeCount;
        int verts;
        /** Where the chunk's corner sits in its render list (posXClip...). */
        int ox, oy, oz;

        boolean isEmpty() {
            return this.verts == 0;
        }

        boolean at(int x, int y, int z) {
            return this.ox == x && this.oy == y && this.oz == z;
        }
    }

    /** A texture coordinate as a signed short: (u - 0.5) * 65536 (glTexCoordPointer takes no unsigned types). */
    private static int uv(int floatBits) {
        int v = Math.round(Float.intBitsToFloat(floatBits) * UV) - 32768;
        return (v < -32768 ? -32768 : v > 32767 ? 32767 : v) & 0xFFFF;
    }

    /**
     * Converts captured Tessellator segments (its raw format, relative to the chunk's corner) into buffer format,
     * placed at ox, oy, oz inside the render list. Safe on chunk builder threads.
     */
    static Packed pack(List<int[]> segs, int ox, int oy, int oz) {
        Packed out = new Packed();
        out.ox = ox;
        out.oy = oy;
        out.oz = oz;
        int verts = 0;
        for (int[] s : segs) {
            verts += s[0];
        }
        int[] w = new int[verts * 6];
        // (p - 8) * FIX + 8 + offset, as vanilla's translate(8) scale(FIX) translate(-8) inside the list
        float bx = ox + 8.0F - 8.0F * FIX;
        float by = oy + 8.0F - 8.0F * FIX;
        float bz = oz + 8.0F - 8.0F * FIX;
        int p = 0;
        int first = 0;
        for (int[] s : segs) {
            int n = s[0];
            int flags = s[1];
            boolean color = (flags & 4) != 0;
            boolean light = (flags & 2) != 0;
            boolean tex = (flags & 1) != 0;
            for (int i = 0, o = 2; i < n; i++, o += 8) {
                w[p] = Float.floatToRawIntBits(Float.intBitsToFloat(s[o]) * FIX + bx);
                w[p + 1] = Float.floatToRawIntBits(Float.intBitsToFloat(s[o + 1]) * FIX + by);
                w[p + 2] = Float.floatToRawIntBits(Float.intBitsToFloat(s[o + 2]) * FIX + bz);
                w[p + 3] = tex ? uv(s[o + 3]) | uv(s[o + 4]) << 16 : 0;
                w[p + 4] = color ? s[o + 5] : -1;
                w[p + 5] = light ? s[o + 7] : 0x00F000F0;
                p += 6;
            }
            addRange(out, flags >> 8, first, n);
            first += n;
        }
        out.data = w;
        out.ints = p;
        out.verts = verts;
        return out;
    }

    private static void addRange(Packed m, int mode, int first, int n) {
        // one draw range per run of the same primitive type
        if (m.rangeCount > 0 && m.ranges[(m.rangeCount - 1) * 3] == mode
            && m.ranges[(m.rangeCount - 1) * 3 + 1] + m.ranges[(m.rangeCount - 1) * 3 + 2] == first) {
            m.ranges[(m.rangeCount - 1) * 3 + 2] += n;
            return;
        }
        if (m.ranges.length < (m.rangeCount + 1) * 3) {
            int[] r = new int[m.ranges.length * 2];
            System.arraycopy(m.ranges, 0, r, 0, m.ranges.length);
            m.ranges = r;
        }
        m.ranges[m.rangeCount * 3] = mode;
        m.ranges[m.rangeCount * 3 + 1] = first;
        m.ranges[m.rangeCount * 3 + 2] = n;
        m.rangeCount++;
    }

    /** a followed by b (both placed at the same corner). */
    static Packed join(Packed a, Packed b) {
        if (a == null || a.isEmpty()) {
            return b;
        }
        if (b == null || b.isEmpty()) {
            return a;
        }
        Packed out = new Packed();
        out.ox = a.ox;
        out.oy = a.oy;
        out.oz = a.oz;
        out.data = new int[a.ints + b.ints];
        System.arraycopy(a.data, 0, out.data, 0, a.ints);
        System.arraycopy(b.data, 0, out.data, a.ints, b.ints);
        out.ints = a.ints + b.ints;
        out.verts = a.verts + b.verts;
        for (int r = 0; r < a.rangeCount; r++) {
            addRange(out, a.ranges[r * 3], a.ranges[r * 3 + 1], a.ranges[r * 3 + 2]);
        }
        for (int r = 0; r < b.rangeCount; r++) {
            addRange(out, b.ranges[r * 3], b.ranges[r * 3 + 1] + a.verts, b.ranges[r * 3 + 2]);
        }
        return out;
    }

    /** Stores a chunk pass from captured segments, its corner at x, y, z in its render list (main thread). */
    static int upload(int id, List<int[]> segs, int x, int y, int z) {
        return upload(id, pack(segs, x, y, z));
    }

    /** Stores a chunk pass under its display list id (main thread). Returns the bytes uploaded. */
    static int upload(int id, Packed pk) {
        Mesh m = mesh(id, true);
        if (m.ranges.length < pk.ranges.length) {
            m.ranges = new int[pk.ranges.length];
        }
        System.arraycopy(pk.ranges, 0, m.ranges, 0, pk.rangeCount * 3);
        m.rangeCount = pk.rangeCount;
        int p = pk.ints;
        if (staging.capacity() < p * 4) {
            staging = GLAllocation.createDirectByteBuffer(p * 4 + p * 2);
        }
        staging.clear();
        IntBuffer ib = staging.asIntBuffer();
        ib.put(pk.data, 0, p);
        staging.limit(p * 4);
        if (m.buffer == 0) {
            m.buffer = GL15.glGenBuffers();
        }
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, m.buffer);
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, staging, GL15.GL_STATIC_DRAW);
        if (vaos && m.vao == 0) {
            // the arrays and pointers live in the mesh's vertex array object (the default one is left alone)
            m.vao = GL30.glGenVertexArrays();
            GL30.glBindVertexArray(m.vao);
            GL11.glEnableClientState(GL11.GL_VERTEX_ARRAY);
            GL11.glEnableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
            GL11.glEnableClientState(GL11.GL_COLOR_ARRAY);
            OpenGlHelper.setClientActiveTexture(OpenGlHelper.lightmapTexUnit);
            GL11.glEnableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
            OpenGlHelper.setClientActiveTexture(OpenGlHelper.defaultTexUnit);
            pointers();
            GL30.glBindVertexArray(0);
        }
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
        return p * 4;
    }

    /** Forgets a chunk pass's vertices (keeps its buffer for the next upload). */
    static void clearMesh(int id) {
        Mesh m = mesh(id, false);
        if (m != null) {
            m.rangeCount = 0;
        }
    }

    /**
     * Before drawing chunks: switches on the vertex arrays and maps texture unit 0's short coordinates back
     * (main thread).
     */
    static void begin() {
        if (!on() || drawing) {
            return;
        }
        drawing = true;
        int active = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
        GL11.glMatrixMode(GL11.GL_TEXTURE);
        GL11.glPushMatrix();
        GL11.glTranslatef(0.5F, 0.5F, 0.0F);
        GL11.glScalef(1.0F / UV, 1.0F / UV, 1.0F);
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        OpenGlHelper.setActiveTexture(active);
        if (vaos) {
            return; // each mesh's vertex array object has the arrays
        }
        GL11.glEnableClientState(GL11.GL_VERTEX_ARRAY);
        GL11.glEnableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
        GL11.glEnableClientState(GL11.GL_COLOR_ARRAY);
        OpenGlHelper.setClientActiveTexture(OpenGlHelper.lightmapTexUnit);
        GL11.glEnableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
        OpenGlHelper.setClientActiveTexture(OpenGlHelper.defaultTexUnit);
    }

    /** After drawing chunks: back to the state Tessellator expects. */
    static void end() {
        if (!drawing) {
            return;
        }
        drawing = false;
        int active = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
        GL11.glMatrixMode(GL11.GL_TEXTURE);
        GL11.glPopMatrix();
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        OpenGlHelper.setActiveTexture(active);
        if (vaos) {
            GL30.glBindVertexArray(0);
            return;
        }
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
        OpenGlHelper.setClientActiveTexture(OpenGlHelper.lightmapTexUnit);
        GL11.glDisableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
        OpenGlHelper.setClientActiveTexture(OpenGlHelper.defaultTexUnit);
        GL11.glDisableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
        GL11.glDisableClientState(GL11.GL_COLOR_ARRAY);
        GL11.glDisableClientState(GL11.GL_VERTEX_ARRAY);
    }

    /** Vertex pointers into the bound buffer (client texture unit left on the default one). */
    private static void pointers() {
        GL11.glVertexPointer(3, GL11.GL_FLOAT, STRIDE, 0L);
        GL11.glTexCoordPointer(2, GL11.GL_SHORT, STRIDE, 12L);
        GL11.glColorPointer(4, GL11.GL_UNSIGNED_BYTE, STRIDE, 16L);
        OpenGlHelper.setClientActiveTexture(OpenGlHelper.lightmapTexUnit);
        GL11.glTexCoordPointer(2, GL11.GL_SHORT, STRIDE, 20L);
        OpenGlHelper.setClientActiveTexture(OpenGlHelper.defaultTexUnit);
    }

    /** Draws one chunk pass by its display list id, at the render list's matrix. */
    static void draw(int id) {
        drawOne(id);
        if (drawing && vaos) {
            GL30.glBindVertexArray(0);
        }
    }

    /** Draws the chunk passes ids[from, to) of one render list. */
    static void drawAll(IntBuffer ids, int from, int to) {
        for (int i = from; i < to; i++) {
            drawOne(ids.get(i));
        }
        if (drawing && vaos) {
            GL30.glBindVertexArray(0);
        }
    }

    private static void drawOne(int id) {
        Mesh m = drawing ? mesh(id, false) : null;
        if (m == null || m.buffer == 0) {
            if (vaos && drawing) {
                GL30.glBindVertexArray(0);
            }
            GL11.glCallList(id);
            return;
        }
        if (m.rangeCount == 0) {
            return;
        }
        if (vaos) {
            GL30.glBindVertexArray(m.vao);
        } else {
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, m.buffer);
            pointers();
        }
        for (int r = 0; r < m.rangeCount; r++) {
            GL11.glDrawArrays(m.ranges[r * 3], m.ranges[r * 3 + 1], m.ranges[r * 3 + 2]);
        }
    }

    /** Frees every buffer (renderers remade without buffers, or the world closed). */
    static void clear() {
        for (int i = 0; i < meshes.length; i++) {
            Mesh m = meshes[i];
            if (m != null && m.buffer != 0) {
                GL15.glDeleteBuffers(m.buffer);
            }
            if (m != null && m.vao != 0) {
                GL30.glDeleteVertexArrays(m.vao);
            }
            meshes[i] = null;
        }
    }
}
