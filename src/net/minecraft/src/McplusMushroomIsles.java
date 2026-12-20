package net.minecraft.src;

import java.util.HashMap;
import java.util.Map;

/**
 * mcplus: mushroom land for the Modern Alpha/Beta types. The biome map there knows nothing of the sea, so mushroom biomes
 * came out in the middle of ordinary land. Now there are islands of their own: places (at most one in every CELL blocks) where
 * the generator has open sea get a low island put in; and with Diverse Biomes the mushroom region becomes an island with
 * water all round it. Each generator copy has its own; what it finds depends only on the seed.
 */
final class McplusMushroomIsles {
    private static final int CELL = 640;
    /** Water kept free round an island. */
    private static final double MOAT = 36.0;

    private final World world;
    private final long seed;
    private final boolean alpha;
    private final int half;
    final McplusDiverse diverse;
    private McplusBetaChunkProvider probe;
    private final Map<Long, double[]> cells = new HashMap<Long, double[]>();

    McplusMushroomIsles(World world, long seed, boolean alpha) {
        this.world = world;
        this.seed = seed;
        this.alpha = alpha;
        this.half = world == null || world.getWorldInfo() == null ? 0 : McplusWorldTypes.islandHalf(world.getWorldInfo().getTerrainType());
        this.diverse = McplusDiverse.of(world, McplusDiverse.vanillaBiomes().length);
    }

    /** The cell's island: x, z, radius; or null. */
    private double[] isle(int cx, int cz) {
        long k = ChunkCoordIntPair.chunkXZ2Int(cx, cz);
        if (this.cells.containsKey(k)) {
            return this.cells.get(k);
        }
        java.util.Random r = new java.util.Random(this.seed ^ cx * 0x5F24F3A1C7L ^ cz * 0x2D4C9571B3L ^ 0x6D757368L);
        double[] found = null;
        for (int tries = 0; tries < 10 && found == null; tries++) {
            double radius = 34.0 + r.nextInt(26);
            int x = cx * CELL + 110 + r.nextInt(CELL - 220), z = cz * CELL + 110 + r.nextInt(CELL - 220);
            if ((this.half == 0 || McplusWorldTypes.landDepth(this.half, this.seed, x, z) > radius + MOAT + 40.0) && this.openSea(x, z)) {
                found = new double[] {x, z, radius};
            }
        }
        this.cells.put(k, found);
        return found;
    }

    private boolean openSea(int x, int z) {
        if (this.probe == null) {
            this.probe = new McplusBetaChunkProvider(this.world, this.seed, false, this.alpha);
        }
        int sea = McplusBlend.sea(this.world, 63), dry = 0;
        byte[] blocks = new byte[32768];
        for (int n = 0; n < 9; n++) {
            int i = new int[] {0, 1, -1, 0, 0, 1, 1, -1, -1}[n], k = new int[] {0, 0, 0, 1, -1, 1, -1, 1, -1}[n];
            this.probe.mcplusShape((x >> 4) + i * 4, (z >> 4) + k * 4, blocks, sea);
            for (int c = 0; c < 256; c++) {
                dry += blocks[c * 128 + sea - 1] == Block.stone.blockID ? 1 : 0;
            }
            if (dry > 100) {
                return false;
            }
        }
        return true;
    }

    /**
     * How far inside an island's shore this spot is (out[0], negative: in the water round it) and how far inside the outer
     * edge of that water (out[1]). False: no island near.
     */
    boolean at(int x, int z, double[] out) {
        if (this.diverse != null) {
            return this.diverse.inside(x, z) && this.diverse.mushroom(x, z, out);
        }
        double[] isle = this.isle(Math.floorDiv(x, CELL), Math.floorDiv(z, CELL)); // they keep well inside their cell
        if (isle == null) {
            return false;
        }
        double dx = x - isle[0], dz = z - isle[1], d = Math.sqrt(dx * dx + dz * dz);
        if (d > isle[2] + MOAT + 16.0) {
            return false;
        }
        double wobble = (McplusWorldTypes.valueNoise(this.seed, x, z, 26.0, 51) - 0.5) * 26.0 + (McplusWorldTypes.valueNoise(this.seed, x, z, 9.0, 52) - 0.5) * 8.0;
        out[0] = isle[2] + wobble - d;
        out[1] = isle[2] + MOAT + 8.0 - d;
        return out[1] > 0.0;
    }

    /** The land's density at a height, with the island in and the water round it kept free. */
    static double shape(double v, int y, double[] at, double hills) {
        if (at[0] > -6.0) {
            double ground = at[0] < 0.0 ? 63.0 + at[0] : 63.0 + Math.min(8.0, at[0] * 0.5) * (0.6 + hills * 0.8);
            return (ground - y) * 1.5; // not the land that was there
        }
        double ground = Math.max(Math.max(44.0, 62.0 + at[0] * 0.7), 120.0 - at[1] * 14.0);
        return Math.min(v, (ground - y) * 1.5);
    }
}
