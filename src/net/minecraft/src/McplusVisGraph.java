package net.minecraft.src;

/**
 * mcplus: which faces of a 16x16x16 chunk section can see each other through the section
 * (flood fill over blocks that are not full opaque cubes). Used for cave culling: a section that is
 * only reachable through solid rock is not drawn. Same idea as modern Minecraft's chunk visibility.
 *
 * Faces: 0 down, 1 up, 2 north (-z), 3 south (+z), 4 west (-x), 5 east (+x). Result bit (a * 6 + b)
 * means face a connects to face b.
 */
final class McplusVisGraph {
    static final long ALL = (1L << 36) - 1L;

    private static final ThreadLocal<int[]> SCRATCH = new ThreadLocal<int[]>() {
        @Override
        protected int[] initialValue() {
            return new int[4096 * 2];
        }
    };

    private McplusVisGraph() {}

    static boolean connected(long vis, int from, int to) {
        return (vis >>> (from * 6 + to) & 1L) != 0L;
    }

    /** Works on any thread (reads blocks through the cache only). */
    static long compute(IBlockAccess cache, int x0, int y0, int z0) {
        int[] s = SCRATCH.get();
        // s[0..4095]: 0 open, 1 solid, 2 visited; s[4096..]: flood queue
        int solid = 0;
        for (int i = 0; i < 4096; i++) {
            int id = cache.getBlockId(x0 + (i & 15), y0 + (i >> 8), z0 + (i >> 4 & 15));
            Block b = id > 0 ? Block.blocksList[id] : null;
            boolean opaque = b != null && b.isOpaqueCube();
            s[i] = opaque ? 1 : 0;
            if (opaque) {
                solid++;
            }
        }
        if (solid < 256) {
            return ALL; // too few to wall anything off
        }
        if (solid == 4096) {
            return 0L;
        }
        long vis = 0L;
        for (int start = 0; start < 4096; start++) {
            if (s[start] != 0) {
                continue;
            }
            int faces = 0;
            int head = 0;
            int tail = 0;
            s[4096 + tail++] = start;
            s[start] = 2;
            while (head < tail) {
                int c = s[4096 + head++];
                int x = c & 15;
                int y = c >> 8;
                int z = c >> 4 & 15;
                if (y == 0) {
                    faces |= 1;
                } else if (s[c - 256] == 0) {
                    s[c - 256] = 2;
                    s[4096 + tail++] = c - 256;
                }
                if (y == 15) {
                    faces |= 2;
                } else if (s[c + 256] == 0) {
                    s[c + 256] = 2;
                    s[4096 + tail++] = c + 256;
                }
                if (z == 0) {
                    faces |= 4;
                } else if (s[c - 16] == 0) {
                    s[c - 16] = 2;
                    s[4096 + tail++] = c - 16;
                }
                if (z == 15) {
                    faces |= 8;
                } else if (s[c + 16] == 0) {
                    s[c + 16] = 2;
                    s[4096 + tail++] = c + 16;
                }
                if (x == 0) {
                    faces |= 16;
                } else if (s[c - 1] == 0) {
                    s[c - 1] = 2;
                    s[4096 + tail++] = c - 1;
                }
                if (x == 15) {
                    faces |= 32;
                } else if (s[c + 1] == 0) {
                    s[c + 1] = 2;
                    s[4096 + tail++] = c + 1;
                }
            }
            for (int a = 0; a < 6; a++) {
                if ((faces >> a & 1) != 0) {
                    for (int b = 0; b < 6; b++) {
                        if ((faces >> b & 1) != 0) {
                            vis |= 1L << (a * 6 + b);
                        }
                    }
                }
            }
            if (vis == ALL) {
                break;
            }
        }
        return vis;
    }
}
