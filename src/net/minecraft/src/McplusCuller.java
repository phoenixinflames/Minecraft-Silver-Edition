package net.minecraft.src;

/**
 * mcplus: cave culling and the per-frame list of sections to draw.
 *
 * Each frame a breadth-first walk starts at the camera's section and moves to neighbouring sections
 * that are inside the view frustum, only through faces whose open space connects (McplusVisGraph),
 * and never back towards the camera. Sections it doesn't reach are hidden behind solid blocks.
 * The walk also replaces vanilla's "test every section against the frustum, then go through every
 * section to find what to draw": its output is the draw list, already ordered near to far.
 *
 * Everything the walk reads lives in flat arrays indexed by grid slot (a WorldRenderer never changes
 * slot, only position), so it doesn't chase thousands of objects through memory every frame.
 */
final class McplusCuller {
    private static final int[] DX = {0, 0, 0, 0, -1, 1};
    private static final int[] DY = {-1, 1, 0, 0, 0, 0};
    private static final int[] DZ = {0, 0, -1, 1, 0, 0};
    /** Half size of the box tested against the frustum (vanilla pads sections by 6 blocks). */
    private static final float HALF = 14.0F;

    private final int w;
    private final int h;
    private final int d;
    private final WorldRenderer[] slots;
    private final long[] vis;
    private final boolean[] geometry;
    /** Section x (high half) and z (low half) each slot holds now. */
    private final long[] pos;
    /** 2 * frame when the walk reached the slot in that frame, 2 * frame + 1 when it found it off screen. */
    private final int[] mark;
    private final int[] queue;
    private final int[] info;
    /** Per slot: its place in the queue this frame. */
    private final int[] at;
    /** Per queue entry: its section's six frustum plane values (a neighbour's are these plus step). */
    private final double[] dist;
    /** Per direction and plane: how much the plane value changes one section that way. */
    private final double[] step = new double[36];
    /** This frame's frustum planes as a*x + b*y + c*z + k over section origins (see prepare). */
    private final double[] plane = new double[24];
    private int curFrame;
    /** Last walk's inputs: the same inputs and no section changed means the same result. */
    boolean dirty = true;
    /** Only some sections' "anything to draw" changed: the last walk's draw list just needs filtering again. */
    private boolean geometryDirty;
    /** A walk put off (see cull), and when the last walk ran. */
    private boolean dirtyLater;
    private long lastWalk;
    private final double[] lastIn = new double[6];
    private final float[] lastPlanes = new float[24];
    /** Walks skipped because nothing changed (self-test). */
    int skipped;
    /** True when culling is off (or the camera is outside the world): everything counts as seen. */
    boolean all = true;
    /** Sections with something to draw, reached this frame, near to far. */
    final WorldRenderer[] visible;
    int visibleCount;
    /** Sections the walk reached (including empty ones), for the self-test. */
    int reached;

    McplusCuller(WorldRenderer[] renderers, int w, int h, int d) {
        this.w = w;
        this.h = h;
        this.d = d;
        int n = renderers.length;
        this.slots = renderers;
        this.vis = new long[n];
        this.geometry = new boolean[n];
        this.pos = new long[n];
        this.mark = new int[n];
        this.queue = new int[n];
        this.info = new int[n];
        this.at = new int[n];
        this.dist = new double[n * 6];
        this.visible = new WorldRenderer[n];
        for (int i = 0; i < n; i++) {
            WorldRenderer wr = renderers[i];
            wr.mcplusCuller = this;
            wr.mcplusSlot = i;
            this.mark[i] = -1;
            this.pos[i] = Long.MIN_VALUE;
            this.changed(wr);
        }
    }

    /** A renderer moved or was rebuilt (main thread). */
    void changed(WorldRenderer wr) {
        int s = wr.mcplusSlot;
        long p = key(wr.posX >> 4, wr.posZ >> 4);
        boolean g = wr.mcplusDraws();
        if (this.vis[s] != wr.mcplusVis || this.pos[s] != p) {
            this.dirty = true; // the way through it changed, or it moved: walk again
        } else if (this.geometry[s] != g) {
            this.geometryDirty = true;
        }
        this.vis[s] = wr.mcplusVis;
        this.geometry[s] = g;
        this.pos[s] = p;
    }

    void forceWalk() {
        this.dirty = true;
        this.dirtyLater = false;
        this.lastWalk = 0L;
    }

    private static long key(int x, int z) {
        return (long) x << 32 | z & 0xFFFFFFFFL;
    }

    /** Grid slot holding this section, or -1 if it isn't in the grid right now. */
    int slot(int x, int y, int z) {
        if (y < 0 || y >= this.h) {
            return -1;
        }
        int s = (Math.floorMod(z, this.d) * this.h + y) * this.w + Math.floorMod(x, this.w);
        return this.pos[s] == key(x, z) ? s : -1;
    }

    boolean seen(WorldRenderer wr) {
        return this.all || this.mark[wr.mcplusSlot] == this.curFrame * 2;
    }

    /** False only for a section in the grid that the walk didn't reach. */
    boolean seenAt(int x, int y, int z) {
        if (this.all) {
            return true;
        }
        int s = this.slot(x, y, z);
        return s < 0 || this.mark[s] == this.curFrame * 2;
    }

    /**
     * Folds everything per-frame into the planes: the camera offset, the plane distance, and the
     * "most positive corner" of a section's padded box, so each test is a plane dot its origin.
     */
    private void prepare(float[][] f, double fx, double fy, double fz) {
        double[] q = this.plane;
        for (int i = 0; i < 6; i++) {
            float[] p = f[i];
            double a = p[0];
            double b = p[1];
            double c = p[2];
            q[i * 4] = a;
            q[i * 4 + 1] = b;
            q[i * 4 + 2] = c;
            // section centre = origin + 8, relative to the player
            q[i * 4 + 3] = p[3] + (Math.abs(a) + Math.abs(b) + Math.abs(c)) * HALF + a * (8.0 - fx) + b * (8.0 - fy) + c * (8.0 - fz);
            for (int dir = 0; dir < 6; dir++) {
                this.step[dir * 6 + i] = 16.0 * (a * DX[dir] + b * DY[dir] + c * DZ[dir]);
            }
        }
    }

    private boolean same(double cx, double cy, double cz, double fx, double fy, double fz, float[][] planes) {
        double[] l = this.lastIn;
        if (l[0] != cx || l[1] != cy || l[2] != cz || l[3] != fx || l[4] != fy || l[5] != fz) {
            return false;
        }
        for (int i = 0; i < 6; i++) {
            for (int j = 0; j < 4; j++) {
                if (this.lastPlanes[i * 4 + j] != planes[i][j]) {
                    return false;
                }
            }
        }
        return true;
    }

    private void remember(double cx, double cy, double cz, double fx, double fy, double fz, float[][] planes) {
        double[] l = this.lastIn;
        l[0] = cx;
        l[1] = cy;
        l[2] = cz;
        l[3] = fx;
        l[4] = fy;
        l[5] = fz;
        for (int i = 0; i < 6; i++) {
            for (int j = 0; j < 4; j++) {
                this.lastPlanes[i * 4 + j] = planes[i][j];
            }
        }
    }

    /**
     * Runs the walk for this frame from the camera at cx/cy/cz. The frustum planes are relative to
     * fx/fy/fz (the player's position; in third person the camera sits behind it). Returns false if
     * culling can't run here (the caller then draws the vanilla way).
     */
    boolean cull(double cx, double cy, double cz, double fx, double fy, double fz, float[][] planes) {
        boolean sameView = !this.all && McplusOptions.caveCulling && this.same(cx, cy, cz, fx, fy, fz, planes);
        if (sameView && this.dirty && System.nanoTime() - this.lastWalk < 20000000L) {
            // only built chunks changed (loading): walking again every frame cost up to a millisecond at high
            // render distances; within 20 ms is soon enough for new terrain to appear
            this.dirty = false;
            this.dirtyLater = true;
        } else if (this.dirtyLater && !sameView) {
            this.dirtyLater = false;
        } else if (this.dirtyLater) {
            this.dirtyLater = false;
            this.dirty = true;
        }
        if (!this.dirty && sameView) {
            // standing still and nothing rebuilt: same walk (vanilla's frustum pass, which changes isInFrustum,
            // only runs while the walk is off and then marks this dirty)
            this.skipped++;
            if (this.geometryDirty) {
                // sections that got or lost geometry: the same sections are reached, only the draw list changes
                this.geometryDirty = false;
                this.visibleCount = 0;
                for (int i = 0; i < this.reached; i++) {
                    int r = this.queue[i];
                    if (this.geometry[r]) {
                        WorldRenderer wr = this.slots[r];
                        wr.isInFrustum = true;
                        this.visible[this.visibleCount++] = wr;
                    }
                }
            }
            return true;
        }
        this.dirty = false;
        this.dirtyLater = false;
        this.lastWalk = System.nanoTime();
        this.geometryDirty = false;
        this.remember(cx, cy, cz, fx, fy, fz, planes);
        this.curFrame++;
        this.visibleCount = 0;
        this.reached = 0;
        int reachedMark = this.curFrame * 2;
        int offMark = reachedMark + 1;
        int sx = MathHelper.floor_double(cx) >> 4;
        int sy = MathHelper.floor_double(cy) >> 4;
        int sz = MathHelper.floor_double(cz) >> 4;
        int start = McplusOptions.caveCulling && !McplusIso.active && !McplusSpectator.inSolid(cx, cy, cz) ? this.slot(sx, sy, sz) : -1;
        if (start < 0) {
            this.all = true; // off, or above/below the world
            return false;
        }
        this.all = false;
        int[] q = this.queue;
        // bits 0-5: directions travelled, bits 6-11: faces entered by (none = start), then the slot's grid position
        // (x bits 12-18, y bits 19-23, z bits 24-30), so the walk needs no divisions.
        // Every way into a section comes from sections one step nearer, which all come before it in the queue: later
        // ways in are added to its faces before its turn. (Keeping only the first one hid the far end of tunnels.)
        int[] in = this.info;
        int[] mk = this.mark;
        long[] ps = this.pos;
        int head = 0;
        int tail = 0;
        mk[start] = reachedMark;
        q[tail] = start;
        in[tail++] = (start % this.w) << 12 | (start / this.w % this.h) << 19 | (start / (this.w * this.h)) << 24;
        this.prepare(planes, fx, fy, fz);
        double[] ds = this.dist;
        double[] st = this.step;
        {
            double[] pq = this.plane;
            int x0 = sx << 4;
            int y0 = sy << 4;
            int z0 = sz << 4;
            for (int i = 0; i < 6; i++) {
                ds[i] = pq[i * 4] * x0 + pq[i * 4 + 1] * y0 + pq[i * 4 + 2] * z0 + pq[i * 4 + 3];
            }
        }
        while (head < tail) {
            int s = q[head];
            int db = head * 6;
            int inf = in[head++];
            if (this.geometry[s]) {
                WorldRenderer wr = this.slots[s];
                wr.isInFrustum = true;
                this.visible[this.visibleCount++] = wr;
            }
            int dirs = inf & 63;
            int entered = inf >> 6 & 63;
            int open = 63; // the faces that can be seen from where it was entered
            if (entered != 0) {
                long v = this.vis[s];
                open = 0;
                for (int f = 0; f < 6; f++) {
                    if ((entered >> f & 1) != 0) {
                        open |= (int) (v >>> f * 6) & 63;
                    }
                }
            }
            long p = ps[s];
            int x = (int) (p >> 32);
            int z = (int) p;
            int ix = inf >> 12 & 127;
            int iy = inf >> 19 & 31;
            int iz = inf >> 24 & 127;
            for (int dir = 0; dir < 6; dir++) {
                if ((dirs >> (dir ^ 1) & 1) != 0) {
                    continue; // never back towards the camera
                }
                if ((open >> dir & 1) == 0) {
                    continue;
                }
                int ny = iy + DY[dir];
                if (ny < 0 || ny >= this.h) {
                    continue;
                }
                int nix = ix + DX[dir];
                int niz = iz + DZ[dir];
                nix = nix < 0 ? this.w - 1 : nix == this.w ? 0 : nix;
                niz = niz < 0 ? this.d - 1 : niz == this.d ? 0 : niz;
                int n = (niz * this.h + ny) * this.w + nix;
                int nx = x + DX[dir];
                int nz = z + DZ[dir];
                if (mk[n] >= reachedMark || ps[n] != key(nx, nz)) {
                    if (mk[n] == reachedMark && ps[n] == key(nx, nz)) {
                        in[this.at[n]] |= 64 << (dir ^ 1); // another way into it
                    }
                    continue; // already reached or found off screen, or outside the loaded grid
                }
                int sb = dir * 6;
                double d0 = ds[db] + st[sb];
                double d1 = ds[db + 1] + st[sb + 1];
                double d2 = ds[db + 2] + st[sb + 2];
                double d3 = ds[db + 3] + st[sb + 3];
                double d4 = ds[db + 4] + st[sb + 4];
                double d5 = ds[db + 5] + st[sb + 5];
                if (!(d0 > 0.0 && d1 > 0.0 && d2 > 0.0 && d3 > 0.0 && d4 > 0.0 && d5 > 0.0)) {
                    mk[n] = offMark;
                    continue;
                }
                mk[n] = reachedMark;
                int tb = tail * 6;
                ds[tb] = d0;
                ds[tb + 1] = d1;
                ds[tb + 2] = d2;
                ds[tb + 3] = d3;
                ds[tb + 4] = d4;
                ds[tb + 5] = d5;
                q[tail] = n;
                this.at[n] = tail;
                in[tail++] = (dirs | 1 << dir) | 64 << (dir ^ 1) | nix << 12 | ny << 19 | niz << 24;
            }
        }
        this.reached = tail;
        return true;
    }
}
