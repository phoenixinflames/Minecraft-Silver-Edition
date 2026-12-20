package net.minecraft.src;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.List;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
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
        /** In a shared buffer: which one, where (vertices) and how much room it holds there. */
        Arena arena;
        int base;
        int room;
        int wx, wy, wz;
    }

    /**
     * Shared buffers (idea from Sodium's regions): many chunk passes live in one big vertex buffer, so a frame
     * binds each shared buffer once and draws all its visible chunks with one glMultiDrawArrays, instead of a bind
     * and a draw per chunk pass (those were three quarters of the main thread's driver time at render distance
     * 32). Space is handed out first-fit in steps of 128 vertices; a chunk that grows moves to a new place.
     * -Dmcplus.noshared=true keeps a buffer per chunk pass.
     */
    private static final class Arena {
        static final int SIZE = Integer.getInteger("mcplus.arenaverts", 1 << 20); // vertices (24 MB)
        int buffer;
        int vao;
        /** Free runs: offset -> length (vertices). */
        final java.util.TreeMap<Integer, Integer> free = new java.util.TreeMap<Integer, Integer>();
        int used;
        // this frame's draws: firsts and counts of GL_QUADS runs, then other modes one by one
        IntBuffer firsts = GLAllocation.createDirectIntBuffer(1024);
        IntBuffer counts = GLAllocation.createDirectIntBuffer(1024);
        int[] other = new int[48];
        int otherCount;
        int stamp = -1;

        Arena() {
            this.buffer = GL15.glGenBuffers();
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, this.buffer);
            GL15.glBufferData(GL15.GL_ARRAY_BUFFER, (long) SIZE * STRIDE, GL15.GL_STATIC_DRAW);
            if (vaos) {
                this.vao = makeVao();
            }
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
            this.free.put(0, SIZE);
        }

        /** First-fit: the offset of n free vertices, or -1. */
        int alloc(int n) {
            for (java.util.Map.Entry<Integer, Integer> e : this.free.entrySet()) {
                int len = e.getValue();
                if (len >= n) {
                    int at = e.getKey();
                    this.free.remove(at);
                    if (len > n) {
                        this.free.put(at + n, len - n);
                    }
                    this.used += n;
                    return at;
                }
            }
            return -1;
        }

        void release(int at, int n) {
            this.used -= n;
            java.util.Map.Entry<Integer, Integer> before = this.free.lowerEntry(at);
            if (before != null && before.getKey() + before.getValue() == at) {
                at = before.getKey();
                n += before.getValue();
                this.free.remove(at);
            }
            Integer after = this.free.get(at + n);
            if (after != null) {
                this.free.remove(at + n);
                n += after;
            }
            this.free.put(at, n);
        }

        void bind() {
            if (vaos) {
                GL30.glBindVertexArray(this.vao);
            } else {
                GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, this.buffer);
                pointers();
            }
        }

        void delete() {
            GL15.glDeleteBuffers(this.buffer);
            if (this.vao != 0) {
                GL30.glDeleteVertexArrays(this.vao);
            }
        }
    }

    private static final boolean NO_SHARED = Boolean.getBoolean("mcplus.noshared");
    private static final List<Arena> arenas = new java.util.ArrayList<Arena>();
    private static int drawStamp;

    /** Self-test: shared buffers in use and the vertices they hold. */
    static String sharedStats() {
        long used = 0;
        for (Arena a : arenas) {
            used += a.used;
        }
        return arenas.size() + " shared buffers, " + used * STRIDE / 1048576 + " MB of chunk meshes";
    }

    /** Room for n vertices in a shared buffer (a new one when all are full). */
    private static boolean place(Mesh m, int n) {
        int room = (n + 127) & ~127;
        if (m.arena != null && m.room >= room && m.room - room < 4096) {
            return true; // still fits where it is
        }
        freePlace(m);
        for (Arena a : arenas) {
            if (Arena.SIZE - a.used >= room) {
                int at = a.alloc(room);
                if (at >= 0) {
                    m.arena = a;
                    m.base = at;
                    m.room = room;
                    return true;
                }
            }
        }
        if (room > Arena.SIZE) {
            return false;
        }
        Arena a = new Arena();
        arenas.add(a);
        dbgArenas++;
        m.arena = a;
        m.base = a.alloc(room);
        m.room = room;
        return true;
    }

    private static void freePlace(Mesh m) {
        if (m.arena != null) {
            m.arena.release(m.base, m.room);
            m.arena = null;
            m.room = 0;
        }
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
        /** The chunk's world corner (dynamic lights pick the chunks within their reach). */
        int wx, wy, wz;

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
     * placed at ox, oy, oz inside the render list; solid: the quads sorted by the way they face. Safe on chunk builder threads.
     */
    static Packed pack(List<int[]> segs, int ox, int oy, int oz, ChunkCache cache, int wx, int wy, int wz, boolean solid) {
        boolean rgb = McplusColorLight.packing();
        Packed out = new Packed();
        out.ox = ox;
        out.wx = wx;
        out.wy = wy;
        out.wz = wz;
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
                int l = light ? s[o + 7] : 0x00F000F0;
                if (rgb) {
                    // red | green << 8 (first short), blue | sky << 8 (second): read back by the terrain shader
                    l = McplusColorLight.vertexLight(cache, wx + Float.intBitsToFloat(s[o]), wy + Float.intBitsToFloat(s[o + 1]),
                        wz + Float.intBitsToFloat(s[o + 2]), l);
                } else {
                    l &= ~McplusColorLight.GLOW;
                }
                w[p + 5] = l;
                p += 6;
            }
            addRange(out, flags >> 8, first, n);
            first += n;
        }
        out.data = w;
        out.ints = p;
        out.verts = verts;
        if (solid && SIDES && out.rangeCount == 1 && out.ranges[0] == GL11.GL_QUADS && verts >= 64) {
            bySide(out);
        }
        return out;
    }

    /**
     * Faces looking away from the camera are never seen (back faces are culled), but the graphics card still worked out
     * their corners: half of all, at high render distances most of its work. A solid mesh's quads are therefore
     * sorted by the way they face (idea from Sodium), each way a draw range of its own: its mode has the way in the
     * bits above 8. Near to each other in SIDE_ORDER: what is usually seen together (one range then).
     * -Dmcplus.nosides=true turns it off.
     */
    private static final boolean SIDES = !Boolean.getBoolean("mcplus.nosides");
    private static final int WEST = 1, EAST = 2, DOWN = 3, UP = 4, NORTH = 5, SOUTH = 6;
    private static final int[] SIDE_ORDER = {WEST, NORTH, UP, 0, SOUTH, EAST, DOWN};

    /** Which way a quad faces, 0 when not straight along an axis. */
    private static int side(int[] w, int p) {
        for (int a = 0; a < 3; a++) {
            if (w[p + a] == w[p + 6 + a] && w[p + a] == w[p + 12 + a] && w[p + a] == w[p + 18 + a]) {
                int b = p + (a + 1) % 3, c = p + (a + 2) % 3;
                float b0 = Float.intBitsToFloat(w[b]), c0 = Float.intBitsToFloat(w[c]);
                // across both diagonals, so a corner pulled in doesn't matter
                float n = (Float.intBitsToFloat(w[b + 12]) - b0) * (Float.intBitsToFloat(w[c + 18]) - Float.intBitsToFloat(w[c + 6]))
                    - (Float.intBitsToFloat(w[c + 12]) - c0) * (Float.intBitsToFloat(w[b + 18]) - Float.intBitsToFloat(w[b + 6]));
                return n > 0.0F ? a * 2 + 2 : n < 0.0F ? a * 2 + 1 : 0;
            }
        }
        return 0;
    }

    private static final ThreadLocal<int[]> SORTED = new ThreadLocal<int[]>();

    private static void bySide(Packed m) {
        int quads = m.verts / 4;
        byte[] of = new byte[quads];
        int[] at = new int[7], count = new int[7];
        for (int q = 0; q < quads; q++) {
            count[of[q] = (byte) side(m.data, q * 24)]++;
        }
        int[] w = SORTED.get();
        if (w == null || w.length < m.ints) {
            SORTED.set(w = new int[m.ints * 5 / 4]);
        }
        m.rangeCount = 0;
        int first = 0;
        for (int s : SIDE_ORDER) {
            at[s] = first;
            if (count[s] > 0) {
                addRange(m, GL11.GL_QUADS | s << 8, first * 4, count[s] * 4);
            }
            first += count[s];
        }
        for (int q = 0; q < quads; q++) {
            System.arraycopy(m.data, q * 24, w, at[of[q]]++ * 24, 24);
        }
        System.arraycopy(w, 0, m.data, 0, m.ints);
    }

    private static int camX, camY, camZ;

    /** Where this frame is seen from. */
    static void camera(double x, double y, double z) {
        camX = MathHelper.floor_double(x);
        camY = MathHelper.floor_double(y);
        camZ = MathHelper.floor_double(z);
    }

    /** The ways (bits) faces of a chunk can look and be seen; a block to spare for models that stick out and view bobbing. */
    private static int sidesSeen(int wx, int wy, int wz) {
        return McplusIso.active ? -1 // (seen from all over: no one point)
            : 1 | (camX < wx + 18 ? 1 << WEST : 0) | (camX > wx - 3 ? 1 << EAST : 0) | (camY < wy + 18 ? 1 << DOWN : 0)
            | (camY > wy - 3 ? 1 << UP : 0) | (camZ < wz + 18 ? 1 << NORTH : 0) | (camZ > wz - 3 ? 1 << SOUTH : 0);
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
        out.wx = a.wx;
        out.wy = a.wy;
        out.wz = a.wz;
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
    static int upload(int id, List<int[]> segs, int x, int y, int z, ChunkCache cache, int wx, int wy, int wz) {
        return upload(id, pack(segs, x, y, z, cache, wx, wy, wz, false));
    }

    /** Stores a chunk pass under its display list id (main thread). Returns the bytes uploaded. */
    static int upload(int id, Packed pk) {
        long t0 = DEBUG_FRAMES ? System.nanoTime() : 0L;
        int r = upload0(id, pk);
        if (DEBUG_FRAMES) {
            dbgUpload += System.nanoTime() - t0;
            dbgUploads++;
        }
        return r;
    }

    private static int upload0(int id, Packed pk) {
        Mesh m = mesh(id, true);
        if (m.ranges.length < pk.ranges.length) {
            m.ranges = new int[pk.ranges.length];
        }
        System.arraycopy(pk.ranges, 0, m.ranges, 0, pk.rangeCount * 3);
        m.rangeCount = pk.rangeCount;
        m.wx = pk.wx;
        m.wy = pk.wy;
        m.wz = pk.wz;
        int p = pk.ints;
        if (staging.capacity() < p * 4) {
            staging = GLAllocation.createDirectByteBuffer(p * 4 + p * 2);
        }
        staging.clear();
        IntBuffer ib = staging.asIntBuffer();
        ib.put(pk.data, 0, p);
        staging.limit(p * 4);
        if (!NO_SHARED && place(m, pk.verts)) {
            if (m.buffer != 0) { // had a buffer of its own (option switched): drop it
                GL15.glDeleteBuffers(m.buffer);
                m.buffer = 0;
            }
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, m.arena.buffer);
            GL15.glBufferSubData(GL15.GL_ARRAY_BUFFER, (long) m.base * STRIDE, staging);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
            return p * 4;
        }
        freePlace(m);
        if (m.buffer == 0) {
            m.buffer = GL15.glGenBuffers();
        }
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, m.buffer);
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, staging, GL15.GL_STATIC_DRAW);
        if (vaos && m.vao == 0) {
            // the arrays and pointers live in the mesh's vertex array object (the default one is left alone)
            m.vao = makeVao();
        }
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
        return p * 4;
    }

    /** Forgets a chunk pass's vertices (keeps its buffer for the next upload). */
    static void clearMesh(int id) {
        Mesh m = mesh(id, false);
        if (m != null) {
            m.rangeCount = 0;
            freePlace(m);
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
        McplusColorLight.beginDraw();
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
        McplusColorLight.endDraw();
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

    /** A vertex array object with the arrays on and pointers into the bound buffer. */
    private static int makeVao() {
        int vao = GL30.glGenVertexArrays();
        GL30.glBindVertexArray(vao);
        GL11.glEnableClientState(GL11.GL_VERTEX_ARRAY);
        GL11.glEnableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
        GL11.glEnableClientState(GL11.GL_COLOR_ARRAY);
        OpenGlHelper.setClientActiveTexture(OpenGlHelper.lightmapTexUnit);
        GL11.glEnableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
        OpenGlHelper.setClientActiveTexture(OpenGlHelper.defaultTexUnit);
        pointers();
        GL30.glBindVertexArray(0);
        return vao;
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

    /** -Dmcplus.debugframes=true: frames over 40 ms printed with the time in our GL calls. */
    private static final boolean DEBUG_FRAMES = Boolean.getBoolean("mcplus.debugframes");
    private static long dbgDraw, dbgUpload, dbgFrameStart, dbgVerts;
    private static int dbgMeshes;
    private static int dbgUploads, dbgArenas;

    static void debugFrame(long swapNs) {
        if (!DEBUG_FRAMES) {
            return;
        }
        long now = System.nanoTime();
        long frame = dbgFrameStart == 0L ? 0L : now - dbgFrameStart;
        if (frame > 40000000L) {
            System.out.println(String.format(java.util.Locale.ROOT, "[mcplus] slow frame %.1f ms: swap+frame limit %.1f (limit %.1f), chunk draws %.1f (%d meshes, %d k vertices), uploads %.1f (%d), new shared buffers %d (%d in all)",
                frame / 1e6, swapNs / 1e6, McplusFrameLimit.waitedNs / 1e6, dbgDraw / 1e6, dbgMeshes, dbgVerts / 1000, dbgUpload / 1e6, dbgUploads, dbgArenas, arenas.size()));
        }
        dbgFrameStart = now;
        dbgDraw = dbgUpload = dbgVerts = 0L;
        dbgMeshes = 0;
        dbgUploads = dbgArenas = 0;
    }

    /** Draws the chunk passes ids[from, to) of one render list. */
    static void drawAll(IntBuffer ids, int from, int to) {
        long t0 = DEBUG_FRAMES ? System.nanoTime() : 0L;
        drawAll0(ids, from, to);
        if (DEBUG_FRAMES) {
            dbgDraw += System.nanoTime() - t0;
            int n = 0;
            long v = 0;
            for (int i = from; i < to; i++) {
                Mesh m = mesh(ids.get(i), false);
                if (m != null) {
                    n++;
                    v += m.room;
                }
            }
            dbgMeshes += n;
            dbgVerts += v;
        }
    }

    private static void drawAll0(IntBuffer ids, int from, int to) {
        if (!drawing || NO_SHARED) {
            for (int i = from; i < to; i++) {
                drawOne(ids.get(i));
            }
            if (drawing && vaos) {
                GL30.glBindVertexArray(0);
            }
            return;
        }
        // gather every shared-buffer chunk by buffer (keeping near-to-far order inside each), draw the rest now;
        // chunks within a dynamic light's reach are drawn one by one afterwards with the lights on (the shader's
        // per-corner light loop is skipped everywhere else)
        boolean dyn = McplusColorLight.dynamicLights(false);
        NEAR.clear();
        int stamp = ++drawStamp;
        List<Arena> touched = DRAW_LIST;
        touched.clear();
        boolean bound = false;
        for (int i = from; i < to; i++) {
            int id = ids.get(i);
            Mesh m = mesh(id, false);
            if (m == null || m.arena == null) {
                if (m != null && m.rangeCount == 0 && m.buffer == 0) {
                    continue;
                }
                drawOne(id);
                bound = true;
                continue;
            }
            if (dyn && McplusColorLight.inDynamicReach(m.wx, m.wy, m.wz)) {
                McplusDynamicLight.dbgNear++;
                NEAR.add(m);
                continue;
            }
            Arena a = m.arena;
            if (a.stamp != stamp) {
                a.stamp = stamp;
                a.firsts.clear();
                a.counts.clear();
                a.otherCount = 0;
                touched.add(a);
            }
            int seen = sidesSeen(m.wx, m.wy, m.wz);
            for (int r = 0; r < m.rangeCount; r++) {
                int mode = m.ranges[r * 3];
                if ((seen >> (mode >> 8) & 1) == 0) {
                    continue;
                }
                mode &= 255;
                int first = m.base + m.ranges[r * 3 + 1];
                int count = m.ranges[r * 3 + 2];
                while (joins(m, r, mode, first - m.base + count, seen)) {
                    count += m.ranges[++r * 3 + 2];
                }
                if (mode == GL11.GL_QUADS) {
                    if (!a.firsts.hasRemaining()) {
                        a.firsts = grow(a.firsts);
                        a.counts = grow(a.counts);
                    }
                    a.firsts.put(first);
                    a.counts.put(count);
                } else {
                    if (a.other.length < (a.otherCount + 1) * 3) {
                        a.other = java.util.Arrays.copyOf(a.other, a.other.length * 2);
                    }
                    a.other[a.otherCount * 3] = mode;
                    a.other[a.otherCount * 3 + 1] = first;
                    a.other[a.otherCount * 3 + 2] = count;
                    a.otherCount++;
                }
            }
        }
        for (int k = 0; k < touched.size(); k++) {
            Arena a = touched.get(k);
            a.bind();
            bound = true;
            a.firsts.flip();
            a.counts.flip();
            if (a.firsts.hasRemaining()) {
                GL14.glMultiDrawArrays(GL11.GL_QUADS, a.firsts, a.counts);
            }
            for (int r = 0; r < a.otherCount; r++) {
                GL11.glDrawArrays(a.other[r * 3], a.other[r * 3 + 1], a.other[r * 3 + 2]);
            }
        }
        if (!NEAR.isEmpty()) {
            McplusColorLight.dynamicLights(true);
            for (int k = 0; k < NEAR.size(); k++) {
                Mesh m = NEAR.get(k);
                m.arena.bind();
                bound = true;
                drawRanges(m, m.base, sidesSeen(m.wx, m.wy, m.wz));
            }
            McplusColorLight.dynamicLights(false);
        }
        if (bound && vaos) {
            GL30.glBindVertexArray(0);
        }
    }

    private static final List<Arena> DRAW_LIST = new java.util.ArrayList<Arena>();
    private static final List<Mesh> NEAR = new java.util.ArrayList<Mesh>();

    private static IntBuffer grow(IntBuffer b) {
        IntBuffer n = GLAllocation.createDirectIntBuffer(b.capacity() * 2);
        b.flip();
        n.put(b);
        return n;
    }

    private static void drawOne(int id) {
        Mesh m = drawing ? mesh(id, false) : null;
        if (m != null && m.arena != null) {
            if (m.rangeCount == 0) {
                return;
            }
            m.arena.bind();
            drawRanges(m, m.base, -1);
            return;
        }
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
        drawRanges(m, 0, -1);
    }

    /** A mesh's ranges of the ways seen, those next to each other in one go. */
    private static void drawRanges(Mesh m, int base, int seen) {
        for (int r = 0; r < m.rangeCount; r++) {
            int mode = m.ranges[r * 3];
            if ((seen >> (mode >> 8) & 1) == 0) {
                continue;
            }
            int first = m.ranges[r * 3 + 1], count = m.ranges[r * 3 + 2];
            while (joins(m, r, mode, first + count, seen)) {
                count += m.ranges[++r * 3 + 2];
            }
            GL11.glDrawArrays(mode & 255, base + first, count);
        }
    }

    /** Whether the range after r carries on where it ends, with the same kind of shape. */
    private static boolean joins(Mesh m, int r, int mode, int end, int seen) {
        int n = r * 3 + 3;
        return r + 1 < m.rangeCount && (m.ranges[n] & 255) == (mode & 255) && (seen >> (m.ranges[n] >> 8) & 1) != 0 && m.ranges[n + 1] == end;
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
        for (Arena a : arenas) {
            a.delete();
        }
        arenas.clear();
    }
}
