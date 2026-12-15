package net.minecraft.src;

/**
 * mcplus smooth biome blending (like the Biome Blend option of newer versions).
 * Grass, foliage and water colours are averaged over a (2r+1)x(2r+1) area instead
 * of vanilla's 3x3. For chunk rendering the average is computed once per rebuild
 * with a summed-area table, so the cost does not grow with the blend size.
 */
public final class McplusBiomeBlend {
    public static final int GRASS = 0, FOLIAGE = 1, WATER = 2;

    private McplusBiomeBlend() {}

    static int radius() {
        Minecraft mc = Minecraft.getMinecraft();
        return mc == null || mc.gameSettings == null ? 1 : mc.gameSettings.mcplusBiomeBlend;
    }

    static int raw(BiomeGenBase b, int type) {
        int c = type == GRASS ? b.getBiomeGrassColor() : type == FOLIAGE ? b.getBiomeFoliageColor() : b.waterColorMultiplier;
        return McplusOptions.betaColours && type != WATER ? McplusBetaColour.biome(b, type, c) : c; // mcplus: Beta Grass Colours
    }

    public static int color(IBlockAccess w, int x, int z, int type) {
        int beta = McplusBetaColour.at(w, x, z, type); // mcplus: a Beta world: Beta's own colours at each block
        if (beta != -1) {
            return beta;
        }
        int r = radius();
        if (r <= 0) {
            return raw(w.getBiomeGenForCoords(x, z), type);
        }
        if (w instanceof ChunkCache) {
            int c = ((ChunkCache) w).mcplusBlend(x, z, type, r);
            if (c != -1) {
                return c;
            }
        }
        // fallback (outside chunk rendering): direct average
        int rs = 0, gs = 0, bs = 0, n = 0;
        int rr = Math.min(r, 2);
        for (int dz = -rr; dz <= rr; dz++) {
            for (int dx = -rr; dx <= rr; dx++) {
                int col = raw(w.getBiomeGenForCoords(x + dx, z + dz), type);
                rs += col >> 16 & 255;
                gs += col >> 8 & 255;
                bs += col & 255;
                n++;
            }
        }
        return (rs / n) << 16 | (gs / n) << 8 | bs / n;
    }

    /** Blurred colour grid for one area: covers [x0, x0+size) x [z0, z0+size). */
    static final class Grid {
        final int x0, z0, size, radius;
        // shared by the sections of a column, possibly on several build threads at once
        final java.util.concurrent.atomic.AtomicReferenceArray<int[]> colors = new java.util.concurrent.atomic.AtomicReferenceArray<int[]>(3);

        Grid(int x0, int z0, int size, int radius) {
            this.x0 = x0;
            this.z0 = z0;
            this.size = size;
            this.radius = radius;
        }

        int get(IBlockAccess w, BiomeGenBase[] biomes, int x, int z, int type) {
            int lx = x - this.x0;
            int lz = z - this.z0;
            if (lx < 0 || lz < 0 || lx >= this.size || lz >= this.size) {
                return -1;
            }
            int[] grid = this.colors.get(type);
            if (grid == null) {
                grid = this.build(biomes, type);
                this.colors.set(type, grid);
            }
            return grid[lz * this.size + lx];
        }

        private int[] build(BiomeGenBase[] biomes, int type) {
            int r = this.radius;
            int full = this.size + 2 * r;
            // summed-area tables for r, g, b
            int[] sr = new int[(full + 1) * (full + 1)];
            int[] sg = new int[sr.length];
            int[] sb = new int[sr.length];
            for (int z = 0; z < full; z++) {
                int rowR = 0, rowG = 0, rowB = 0;
                for (int x = 0; x < full; x++) {
                    int col = raw(biomes[z * full + x], type);
                    rowR += col >> 16 & 255;
                    rowG += col >> 8 & 255;
                    rowB += col & 255;
                    int i = (z + 1) * (full + 1) + x + 1;
                    int up = z * (full + 1) + x + 1;
                    sr[i] = sr[up] + rowR;
                    sg[i] = sg[up] + rowG;
                    sb[i] = sb[up] + rowB;
                }
            }
            int[] out = new int[this.size * this.size];
            int d = 2 * r + 1;
            int area = d * d;
            for (int z = 0; z < this.size; z++) {
                for (int x = 0; x < this.size; x++) {
                    int a = z * (full + 1) + x;
                    int b = z * (full + 1) + x + d;
                    int c = (z + d) * (full + 1) + x;
                    int e = (z + d) * (full + 1) + x + d;
                    int rr = (sr[e] - sr[b] - sr[c] + sr[a]) / area;
                    int gg = (sg[e] - sg[b] - sg[c] + sg[a]) / area;
                    int bb = (sb[e] - sb[b] - sb[c] + sb[a]) / area;
                    out[z * this.size + x] = rr << 16 | gg << 8 | bb;
                }
            }
            return out;
        }
    }
}
