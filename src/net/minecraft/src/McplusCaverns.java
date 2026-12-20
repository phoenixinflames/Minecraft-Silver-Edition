package net.minecraft.src;

/**
 * mcplus: caves in the manner of newer versions, for the Modern Alpha/Beta world types: wide caverns where a slow 3D noise
 * is high, and long winding tunnels where two noises cross zero together. Worked out on a 4 block grid and
 * smoothed in between, so it costs little. They stay 10 blocks under the ground around them (so under any sea), are
 * rarer high up, and hold lava at the bottom like the normal caves.
 */
final class McplusCaverns {
    private static final int CELLS = 4;
    /** Grid levels: y 0 to 64 in steps of 4. */
    private static final int LEVELS = 17;
    private static final int LAVA = 11;

    private final long seed;
    private final double[] wide = new double[(CELLS + 1) * (CELLS + 1) * LEVELS];
    private final double[] one = new double[wide.length];
    private final double[] two = new double[wide.length];

    McplusCaverns(long seed) {
        this.seed = seed;
    }

    /** blocks: x, z, y (128 high); ground: the top of the ground per column, x * 16 + z. */
    void carve(int cx, int cz, byte[] blocks, int[] ground) {
        int n = 0;
        for (int i = 0; i <= CELLS; i++) {
            for (int k = 0; k <= CELLS; k++) {
                for (int j = 0; j < LEVELS; j++) {
                    double x = cx * 16 + i * 4, y = j * 4, z = cz * 16 + k * 4;
                    this.wide[n] = noise(x / 52.0, y / 26.0, z / 52.0, 1) * 0.72 + noise(x / 17.0, y / 12.0, z / 17.0, 2) * 0.28;
                    this.one[n] = noise(x / 44.0, y / 30.0, z / 44.0, 3) * 0.85 + noise(x / 15.0, y / 11.0, z / 15.0, 4) * 0.15 - 0.5;
                    this.two[n] = noise(x / 44.0, y / 30.0, z / 44.0, 5) * 0.85 + noise(x / 15.0, y / 11.0, z / 15.0, 6) * 0.15 - 0.5;
                    n++;
                }
            }
        }
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                int lowest = 127;
                for (int a = Math.max(0, x - 4); a <= Math.min(15, x + 4); a += 2) {
                    for (int b = Math.max(0, z - 4); b <= Math.min(15, z + 4); b += 2) {
                        lowest = Math.min(lowest, ground[a * 16 + b]);
                    }
                }
                int roof = Math.min(62, Math.min(lowest, ground[x * 16 + z]) - 10);
                int at = (x * 16 + z) * 128;
                for (int y = 6; y <= roof; y++) {
                    if (blocks[at + y] != Block.stone.blockID) {
                        continue;
                    }
                    // caverns: hardest to get near the bedrock and the roof, so they close there
                    double need = 0.71 + (y < 12 ? (12 - y) * 0.02 : 0.0) + (y > 38 ? (y - 38) * 0.006 : 0.0) + (y > roof - 5 ? (y - roof + 5) * 0.015 : 0.0);
                    boolean open = this.at(this.wide, x, y, z) > need;
                    if (!open) {
                        double a = this.at(this.one, x, y, z);
                        if (a * a < 0.0016) {
                            double b = this.at(this.two, x, y, z);
                            open = a * a + b * b < 0.0016;
                        }
                    }
                    if (open) {
                        blocks[at + y] = (byte) (y < LAVA ? Block.lavaStill.blockID : 0);
                    }
                }
            }
        }
    }

    /** The grid's value at a block, smoothed between its points. */
    private double at(double[] f, int x, int y, int z) {
        int i = x >> 2, j = y >> 2, k = z >> 2;
        double u = (x & 3) / 4.0, v = (y & 3) / 4.0, w = (z & 3) / 4.0;
        int a = (i * (CELLS + 1) + k) * LEVELS + j;
        int b = a + LEVELS;
        int c = a + (CELLS + 1) * LEVELS;
        int d = c + LEVELS;
        double p = f[a] + (f[a + 1] - f[a]) * v, q = f[b] + (f[b + 1] - f[b]) * v;
        double r = f[c] + (f[c + 1] - f[c]) * v, s = f[d] + (f[d + 1] - f[d]) * v;
        p += (q - p) * w;
        r += (s - r) * w;
        return p + (r - p) * u;
    }

    /** Smooth value noise, 0 to 1. */
    private double noise(double x, double y, double z, int salt) {
        int x0 = (int) Math.floor(x), y0 = (int) Math.floor(y), z0 = (int) Math.floor(z);
        double u = ease(x - x0), v = ease(y - y0), w = ease(z - z0);
        double a = mix(this.lattice(x0, y0, z0, salt), this.lattice(x0 + 1, y0, z0, salt), u);
        double b = mix(this.lattice(x0, y0 + 1, z0, salt), this.lattice(x0 + 1, y0 + 1, z0, salt), u);
        double c = mix(this.lattice(x0, y0, z0 + 1, salt), this.lattice(x0 + 1, y0, z0 + 1, salt), u);
        double d = mix(this.lattice(x0, y0 + 1, z0 + 1, salt), this.lattice(x0 + 1, y0 + 1, z0 + 1, salt), u);
        return mix(mix(a, b, v), mix(c, d, v), w);
    }

    private static double ease(double t) {
        return t * t * (3.0 - 2.0 * t);
    }

    private static double mix(double a, double b, double t) {
        return a + (b - a) * t;
    }

    private double lattice(int x, int y, int z, int salt) {
        long h = this.seed * 0x9E3779B97F4A7C15L + x * 0xC2B2AE3D27D4EB4FL + z * 0x165667B19E3779F9L + y * 0x9FB21C651E98DF25L + salt * 0x27D4EB2F165667C5L;
        h ^= h >>> 29;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 32;
        return (h & 0xFFFFFF) / (double) 0x1000000;
    }
}
