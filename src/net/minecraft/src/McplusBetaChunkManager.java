package net.minecraft.src;

import java.util.List;
import java.util.Random;

/**
 * mcplus: Beta 1.7.3's biomes for the "Beta 1.7.3" world type: temperature and rainfall from simplex noise, looked up
 * in Beta's table. Each Beta biome is stored as the closest 1.6.4 biome, so the world stays playable with vanilla
 * clients (grass colours, rain or snow and mobs follow that biome).
 */
public class McplusBetaChunkManager extends WorldChunkManager {
    static final int RAINFOREST = 0;
    static final int SWAMPLAND = 1;
    static final int SEASONAL_FOREST = 2;
    static final int FOREST = 3;
    static final int SAVANNA = 4;
    static final int SHRUBLAND = 5;
    static final int TAIGA = 6;
    static final int DESERT = 7;
    static final int PLAINS = 8;
    static final int ICE_DESERT = 9;
    static final int TUNDRA = 10;

    private static final byte[] LOOKUP = new byte[4096];

    static {
        for (int t = 0; t < 64; t++) {
            for (int r = 0; r < 64; r++) {
                LOOKUP[t + r * 64] = (byte) betaBiome(t / 63.0F, r / 63.0F);
            }
        }
    }

    private final McplusBetaNoise.SimplexOctaves tempNoise;
    private final McplusBetaNoise.SimplexOctaves rainNoise;
    private final McplusBetaNoise.SimplexOctaves detailNoise;
    private double[] detail;
    /** Filled by climate(): Beta's temperature and rainfall, x outermost then z (Beta's order). */
    double[] temperature;
    double[] rainfall;

    final long betaSeed;
    /** Diverse Biomes (one region per Beta biome), or null. */
    final McplusDiverse betaDiverse;
    /** The warmth and wetness that give each Beta biome (by number) in Beta's table, for Diverse Biomes. */
    private static final double[] REGION_TEMP = {1.0, 0.6, 1.0, 0.8, 0.8, 0.8, 0.4, 1.0, 1.0, 0.05, 0.3};
    private static final double[] REGION_RAIN = {1.0, 1.0, 0.7, 0.8, 0.1, 0.35, 0.8, 0.05, 0.3, 0.3, 0.3};

    static final boolean[] REGION_COLD = {false, false, false, false, false, false, true, false, false, true, true};

    public McplusBetaChunkManager(long seed) {
        this(seed, null);
    }

    public McplusBetaChunkManager(long seed, McplusDiverse diverse) {
        super();
        this.betaDiverse = diverse;
        this.betaSeed = seed;
        this.tempNoise = new McplusBetaNoise.SimplexOctaves(new Random(seed * 9871L), 4);
        this.rainNoise = new McplusBetaNoise.SimplexOctaves(new Random(seed * 39811L), 4);
        this.detailNoise = new McplusBetaNoise.SimplexOctaves(new Random(seed * 543321L), 2);
    }

    private static int betaBiome(float temp, float rain) {
        rain *= temp;
        if (temp < 0.1F) {
            return ICE_DESERT;
        }
        if (rain < 0.2F) {
            return temp < 0.5F ? TUNDRA : temp < 0.95F ? SAVANNA : DESERT;
        }
        if (rain > 0.5F && temp < 0.7F) {
            return SWAMPLAND;
        }
        if (temp < 0.5F) {
            return TAIGA;
        }
        if (temp < 0.97F) {
            return rain < 0.35F ? SHRUBLAND : FOREST;
        }
        if (rain < 0.45F) {
            return PLAINS;
        }
        return rain < 0.9F ? SEASONAL_FOREST : RAINFOREST;
    }

    /** The 1.6.4 biome a Beta biome is saved as. */
    static BiomeGenBase vanilla(int beta) {
        switch (beta) {
            case RAINFOREST:
                return BiomeGenBase.jungle;
            case SWAMPLAND:
                return BiomeGenBase.swampland;
            case SEASONAL_FOREST:
            case FOREST:
                return BiomeGenBase.forest;
            case TAIGA:
                return BiomeGenBase.taiga;
            case DESERT:
                return BiomeGenBase.desert;
            case ICE_DESERT:
            case TUNDRA:
                return BiomeGenBase.icePlains;
            default:
                return BiomeGenBase.plains; // plains, savanna, shrubland
        }
    }

    /** Beta's climate for an area: fills temperature/rainfall and returns the Beta biome of each spot (x outermost). */
    synchronized int[] climate(int[] out, int x, int z, int w, int d) {
        int len = w * d;
        if (out == null || out.length < len) {
            out = new int[len];
        }
        this.temperature = this.tempNoise.generate(this.temperature, x, z, w, d, 0.025, 0.025, 0.25);
        this.rainfall = this.rainNoise.generate(this.rainfall, x, z, w, d, 0.05, 0.05, 1.0 / 3.0);
        this.detail = this.detailNoise.generate(this.detail, x, z, w, d, 0.25, 0.25, 0.5882352941176471);
        for (int i = 0; i < len; i++) {
            double n = this.detail[i] * 1.1 + 0.5;
            double t = (this.temperature[i] * 0.15 + 0.7) * 0.99 + n * 0.01;
            double r = (this.rainfall[i] * 0.15 + 0.5) * 0.998 + n * 0.002;
            t = 1.0 - (1.0 - t) * (1.0 - t);
            t = t < 0.0 ? 0.0 : t > 1.0 ? 1.0 : t;
            r = r < 0.0 ? 0.0 : r > 1.0 ? 1.0 : r;
            this.temperature[i] = t;
            this.rainfall[i] = r;
            out[i] = LOOKUP[(int) (t * 63.0) + (int) (r * 63.0) * 64];
        }
        if (this.betaDiverse != null) {
            for (int i = 0; i < w; i++) {
                for (int k = 0; k < d; k++) {
                    int n = i * d + k;
                    double past = -this.betaDiverse.landDepth(x + i, z + k);
                    if (this.betaDiverse.inside(x + i, z + k) || past < 56.0) {
                        int region = this.betaDiverse.biomeIndexAt(x + i, z + k);
                        this.temperature[n] = REGION_TEMP[region];
                        this.rainfall[n] = REGION_RAIN[region];
                        out[n] = region;
                    }
                    // round the island the sea is open: a cold region's ice frays out, and none starts further off
                    if (past > 0.0 && this.temperature[n] < 0.51 && (past >= 56.0 || !this.betaDiverse.floe(x + i, z + k, past, REGION_COLD))) {
                        this.temperature[n] = 0.6;
                        out[n] = betaBiome(0.6F, (float) this.rainfall[n]);
                    }
                }
            }
        }
        return out;
    }

    /** 1.6.4 order (x innermost) from a Beta-order area. */
    private BiomeGenBase[] biomes(BiomeGenBase[] arr, int x, int z, int w, int d) {
        if (arr == null || arr.length < w * d) {
            arr = new BiomeGenBase[w * d];
        }
        int[] b = this.climate(null, x, z, w, d);
        for (int i = 0; i < w; i++) {
            for (int k = 0; k < d; k++) {
                arr[i + k * w] = vanilla(b[i * d + k]);
            }
        }
        return arr;
    }

    @Override
    public BiomeGenBase getBiomeGenAt(int x, int z) {
        return vanilla(this.climate(null, x, z, 1, 1)[0]);
    }

    @Override
    public synchronized float[] getRainfall(float[] arr, int x, int z, int w, int d) {
        if (arr == null || arr.length < w * d) {
            arr = new float[w * d];
        }
        this.climate(null, x, z, w, d);
        for (int i = 0; i < w; i++) {
            for (int k = 0; k < d; k++) {
                arr[i + k * w] = (float) this.rainfall[i * d + k];
            }
        }
        return arr;
    }

    @Override
    public synchronized float[] getTemperatures(float[] arr, int x, int z, int w, int d) {
        if (arr == null || arr.length < w * d) {
            arr = new float[w * d];
        }
        this.climate(null, x, z, w, d);
        for (int i = 0; i < w; i++) {
            for (int k = 0; k < d; k++) {
                arr[i + k * w] = (float) this.temperature[i * d + k];
            }
        }
        return arr;
    }

    /** Quarter resolution, like 1.6.4's (one entry per 4x4 blocks). */
    @Override
    public BiomeGenBase[] getBiomesForGeneration(BiomeGenBase[] arr, int x, int z, int w, int d) {
        if (arr == null || arr.length < w * d) {
            arr = new BiomeGenBase[w * d];
        }
        for (int k = 0; k < d; k++) {
            for (int i = 0; i < w; i++) {
                arr[i + k * w] = this.getBiomeGenAt((x + i) * 4 + 2, (z + k) * 4 + 2);
            }
        }
        return arr;
    }

    @Override
    public BiomeGenBase[] loadBlockGeneratorData(BiomeGenBase[] arr, int x, int z, int w, int d) {
        return this.biomes(arr, x, z, w, d);
    }

    @Override
    public BiomeGenBase[] getBiomeGenAt(BiomeGenBase[] arr, int x, int z, int w, int d, boolean cache) {
        return this.biomes(arr, x, z, w, d);
    }

    @Override
    public boolean areBiomesViable(int x, int z, int r, List allowed) {
        int x0 = x - r >> 2;
        int z0 = z - r >> 2;
        int x1 = x + r >> 2;
        int z1 = z + r >> 2;
        for (int i = x0; i <= x1; i++) {
            for (int k = z0; k <= z1; k++) {
                if (!allowed.contains(this.getBiomeGenAt(i << 2, k << 2))) {
                    return false;
                }
            }
        }
        return true;
    }

    @Override
    public ChunkPosition findBiomePosition(int x, int z, int r, List allowed, Random rand) {
        int x0 = x - r >> 2;
        int z0 = z - r >> 2;
        int x1 = x + r >> 2;
        int z1 = z + r >> 2;
        int w = x1 - x0 + 1;
        int d = z1 - z0 + 1;
        ChunkPosition found = null;
        int count = 0;
        for (int n = 0; n < w * d; n++) {
            int bx = x0 + n % w << 2;
            int bz = z0 + n / w << 2;
            if (allowed.contains(this.getBiomeGenAt(bx, bz)) && (found == null || rand.nextInt(count + 1) == 0)) {
                found = new ChunkPosition(bx, 0, bz);
                count++;
            }
        }
        return found;
    }

    @Override
    public void cleanupCache() {
    }
}
