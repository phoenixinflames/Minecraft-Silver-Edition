package net.minecraft.src;

/**
 * mcplus: "Diverse Biomes" for the size worlds: the island is cut into as many regions as there are biomes, all about the
 * same size, each with one biome (every biome once; no ocean, river, beach or other transition biome). The regions are
 * the areas nearest to sites laid out in staggered rows, with wavy borders; which biome goes where depends on the seed.
 * Saved in the world's generator options as "mcplusDiverse".
 */
final class McplusDiverse {
    static final String OPTION = "mcplusDiverse";

    /** The 1.6.4 biomes of a normal world (plains twice instead of the jungle hills: one jungle is plenty on a small island): no ocean, river, beach, mountain edge, mushroom shore, Nether or End. */
    static BiomeGenBase[] vanillaBiomes() {
        return new BiomeGenBase[] {BiomeGenBase.plains, BiomeGenBase.desert, BiomeGenBase.extremeHills, BiomeGenBase.forest, BiomeGenBase.taiga, BiomeGenBase.swampland,
            BiomeGenBase.icePlains, BiomeGenBase.iceMountains, BiomeGenBase.mushroomIsland, BiomeGenBase.desertHills, BiomeGenBase.forestHills, BiomeGenBase.taigaHills,
            BiomeGenBase.jungle, BiomeGenBase.plains};
    }

    /** The diverse layout for this world, or null (not asked for, no size, or terrain without biomes). */
    static McplusDiverse of(World w, int regions) {
        if (w == null || w.getWorldInfo() == null || w.getWorldInfo().getGeneratorOptions() == null || !w.getWorldInfo().getGeneratorOptions().contains(OPTION)) {
            return null;
        }
        int half = McplusWorldTypes.islandHalf(w.getWorldInfo().getTerrainType());
        return half > 0 ? new McplusDiverse(w.getSeed(), half, regions) : null;
    }

    final int regions;
    private final int half;
    private final long seed;
    private final double[] sx, sz;
    private final int[] biomeOf;
    /** Added to each region's reach so every region ends up with about the same amount of land (found by trying, see evenOut). */
    private final double[] weight;

    McplusDiverse(long seed, int half, int regions) {
        this.regions = regions;
        this.half = half;
        this.seed = seed;
        int rows = (int) Math.round(Math.sqrt(regions));
        int base = regions / rows, extra = regions % rows;
        this.sx = new double[regions];
        this.sz = new double[regions];
        java.util.Random r = new java.util.Random(seed ^ 0xD17E55L);
        double width = half * 2.0;
        int n = 0;
        for (int row = 0; row < rows; row++) {
            // the long rows are spread over the rows (14 regions in 4 rows: 4, 3, 4, 3)
            int count = row % 2 == 0 && extra > 0 && row / 2 < extra ? base + 1 : base;
            for (int i = 0; i < count && n < regions; i++) {
                double cell = width / count;
                this.sx[n] = -half + (i + 0.5) * cell + (r.nextDouble() - 0.5) * cell * 0.25;
                this.sz[n] = -half + (row + 0.5) * width / rows + (r.nextDouble() - 0.5) * width / rows * 0.25;
                n++;
            }
        }
        while (n < regions) { // rounding left some over: put them in the middle band
            this.sx[n] = (r.nextDouble() - 0.5) * width * 0.5;
            this.sz[n] = (r.nextDouble() - 0.5) * width * 0.5;
            n++;
        }
        this.weight = new double[regions];
        this.biomeOf = new int[regions];
        for (int i = 0; i < regions; i++) {
            this.biomeOf[i] = i;
        }
        for (int i = regions - 1; i > 0; i--) {
            int j = r.nextInt(i + 1);
            int t = this.biomeOf[i];
            this.biomeOf[i] = this.biomeOf[j];
            this.biomeOf[j] = t;
        }
        this.evenOut();
    }

    /** True if the block is inside the island (where the regions are). */
    boolean inside(int x, int z) {
        return x >= -this.half && x < this.half && z >= -this.half && z < this.half;
    }

    double landDepth(int x, int z) {
        return McplusWorldTypes.landDepth(this.half, this.seed, x, z);
    }

    /** Tries the region reaches until the land is shared out about evenly (the coast cuts the corners, the borders wander). */
    private void evenOut() {
        int n = 56;
        double[][] pts = new double[n * n][];
        for (int i = 0; i < n; i++) {
            for (int k = 0; k < n; k++) {
                int x = (int) (-this.half + (i + 0.5) * 2.0 * this.half / n), z = (int) (-this.half + (k + 0.5) * 2.0 * this.half / n);
                pts[i * n + k] = McplusWorldTypes.landDepth(this.half, this.seed, x, z) >= 0.0 ? this.warped(x, z) : null;
            }
        }
        double[] dist = new double[1];
        for (int round = 0; round < 60; round++) {
            int[] count = new int[this.regions];
            int land = 0;
            for (double[] p : pts) {
                if (p != null) {
                    count[this.nearest(p, dist)]++;
                    land++;
                }
            }
            if (land == 0) {
                return;
            }
            double target = land / (double) this.regions;
            for (int i = 0; i < this.regions; i++) {
                this.weight[i] += (target - count[i]) / target * 12.0 * (1.0 - round / 70.0);
            }
        }
    }

    /** The spot with the wavy borders put in: coarse bends and fine ragged edges, so no border is a straight line. */
    private double[] warped(int x, int z) {
        double a1 = this.half * 0.18, a2 = 7.0;
        double wx = x + (McplusWorldTypes.valueNoise(this.seed, x, z, this.half * 0.5, 21) - 0.5) * 2.0 * a1 + (McplusWorldTypes.valueNoise(this.seed, x, z, 22.0, 23) - 0.5) * 2.0 * a2;
        double wz = z + (McplusWorldTypes.valueNoise(this.seed, x, z, this.half * 0.5, 24) - 0.5) * 2.0 * a1 + (McplusWorldTypes.valueNoise(this.seed, x, z, 22.0, 25) - 0.5) * 2.0 * a2;
        return new double[] {wx, wz};
    }

    private int nearest(double[] p, double[] dist) {
        int best = 0;
        double bd = Double.MAX_VALUE;
        for (int i = 0; i < this.regions; i++) {
            double dx = p[0] - this.sx[i], dz = p[1] - this.sz[i];
            double d = Math.sqrt(dx * dx + dz * dz) - this.weight[i];
            if (d < bd) {
                bd = d;
                best = i;
            }
        }
        double rx = p[0] - this.sx[best], rz = p[1] - this.sz[best];
        dist[0] = Math.sqrt(rx * rx + rz * rz);
        return best;
    }

    /** Which of the regions (0 to regions - 1, the index into the biome list) is at this block. */
    int biomeIndexAt(int x, int z) {
        return this.biomeOf[this.nearest(this.warped(x, z), new double[1])];
    }

    /**
     * The 1.6.4 biome number at this block. The mushroom region is a real island: mushroom land in the middle, its shore,
     * then ocean out to the region's edge.
     */
    int biomeIdAt(int x, int z) {
        double[] in = new double[2];
        if (this.mushroom(x, z, in)) {
            // the sea next to it pulls its land down, so it reaches further here than in McplusMushroomIsles
            return in[0] < -2.0 ? BiomeGenBase.ocean.biomeID : in[0] < 1.0 ? BiomeGenBase.mushroomIslandShore.biomeID : BiomeGenBase.mushroomIsland.biomeID;
        }
        return vanillaBiomes()[this.biomeIndexAt(x, z)].biomeID;
    }

    /** For Modern Alpha/Beta: is this in the mushroom region, and how far inside its island's shore (out[0]) and the region's edge (out[1]). */
    boolean mushroom(int x, int z, double[] out) {
        double[] d = new double[1], p = this.warped(x, z);
        int region = this.nearest(p, d);
        if (vanillaBiomes()[this.biomeOf[region]] != BiomeGenBase.mushroomIsland) {
            return false;
        }
        out[1] = this.toEdge(p, region, d[0], null);
        out[0] = Math.min(this.half * 2.0 / Math.sqrt(this.regions * Math.PI) * 0.62 - d[0], out[1] - 8.0);
        return true;
    }

    /** How far it is to the next region (only the warm ones, if it is given which biomes are cold). */
    private double toEdge(double[] p, int region, double dist, boolean[] cold) {
        double next = 1.0E9;
        for (int i = 0; i < this.regions; i++) {
            if (i != region && (cold == null || !cold[this.biomeOf[i]])) {
                double dx = p[0] - this.sx[i], dz = p[1] - this.sz[i];
                next = Math.min(next, Math.sqrt(dx * dx + dz * dz) - this.weight[i]);
            }
        }
        return (next - (dist - this.weight[region])) / 2.0;
    }

    /** For a cold region's ice on the sea, so many blocks past the coast: whether it reaches here. It also frays out towards a warm region. */
    boolean floe(int x, int z, double past, boolean[] cold) {
        double[] d = new double[1], p = this.warped(x, z);
        int region = this.nearest(p, d);
        return McplusWorldTypes.floe(this.seed, x, z, Math.max(past, 56.0 - this.toEdge(p, region, d[0], cold) * 2.0));
    }

    private static boolean[] cold;

    /** Which of vanillaBiomes() freeze. */
    static boolean[] cold() {
        if (cold == null) {
            BiomeGenBase[] b = vanillaBiomes();
            boolean[] c = new boolean[b.length];
            for (int i = 0; i < c.length; i++) {
                c[i] = b[i].getFloatTemperature() < 0.15F;
            }
            cold = c;
        }
        return cold;
    }

    /** Self-test: how much of the island each region has, as the smallest and largest share of an even split. */
    String shares() {
        int[] count = new int[this.regions];
        int step = Math.max(4, this.half / 64), n = 0;
        for (int x = -this.half + step / 2; x < this.half; x += step) {
            for (int z = -this.half + step / 2; z < this.half; z += step) {
                count[this.biomeIndexAt(x, z)]++;
                n++;
            }
        }
        int lo = Integer.MAX_VALUE, hi = 0;
        for (int c : count) {
            lo = Math.min(lo, c);
            hi = Math.max(hi, c);
        }
        double even = n / (double) this.regions;
        return String.format("%d regions, smallest %.0f%% and largest %.0f%% of an even share", this.regions, lo / even * 100.0, hi / even * 100.0);
    }
}
