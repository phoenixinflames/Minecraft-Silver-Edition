package net.minecraft.src;

import java.util.List;
import java.util.Random;

/**
 * mcplus: the "Beta 1.7.3" world type's terrain: Beta's 3D noise landscape, sand and gravel beaches, ice on cold
 * water, and Beta's decoration (tree counts from noise, Beta's tree kinds per biome, snow by temperature).
 * Caves are 1.6.4's (nearly the same as Beta's). With "Generate Structures" on, 1.6.4's structures are added
 * (strongholds keep the End reachable). Ported after Beta 1.7.3's ChunkProviderGenerate as Moderner Beta
 * (MIT) documents it.
 */
public class McplusBetaChunkProvider implements IChunkProvider, McplusGenPool.Maker {
    private final World world;
    private final boolean mapFeatures;
    private final Random rand;
    private final McplusBetaNoise.Octaves minLimit;
    private final McplusBetaNoise.Octaves maxLimit;
    private final McplusBetaNoise.Octaves main;
    private final McplusBetaNoise.Octaves beach;
    private final McplusBetaNoise.Octaves surface;
    private final McplusBetaNoise.Octaves scale;
    private final McplusBetaNoise.Octaves depth;
    private final McplusBetaNoise.Octaves forest;
    private McplusBetaChunkManager climate;
    private final MapGenBase caves = new MapGenCaves();
    private final MapGenStronghold stronghold = new MapGenStronghold();
    private final MapGenVillage village = new MapGenVillage();
    private final MapGenMineshaft mineshaft = new MapGenMineshaft();
    private final MapGenScatteredFeature scattered = new MapGenScatteredFeature();

    /** Modern Alpha/Beta: the mushroom islands, or null. */
    McplusMushroomIsles mcplusIsles;
    private final double[] mcplusIsle = new double[2];

    private double[] noise;
    private double[] mainNoise;
    private double[] minNoise;
    private double[] maxNoise;
    private double[] scaleNoise;
    private double[] depthNoise;
    private double[] sandNoise;
    private double[] gravelNoise;
    private double[] stoneNoise;
    private int[] betaBiomes;
    private double[] temps;
    private double[] rains;
    /** Alpha 1.1.2_01 instead: no climate (one biome, no ice or snow, no deserts), Alpha's terrain shape with its
     * monoliths (tall pillars where the scale noise goes negative), Alpha's trees and plants. */
    final boolean alpha;

    public McplusBetaChunkProvider(World world, long seed, boolean mapFeatures) {
        this(world, seed, mapFeatures, false);
    }

    public McplusBetaChunkProvider(World world, long seed, boolean mapFeatures, boolean alpha) {
        this.alpha = alpha;
        this.world = world;
        this.mapFeatures = mapFeatures;
        this.bold = world.getWorldInfo() != null && world.getWorldInfo().getTerrainType().mcplusBold();
        this.rand = new Random(seed);
        this.minLimit = new McplusBetaNoise.Octaves(this.rand, 16);
        this.maxLimit = new McplusBetaNoise.Octaves(this.rand, 16);
        this.main = new McplusBetaNoise.Octaves(this.rand, 8);
        this.beach = new McplusBetaNoise.Octaves(this.rand, 4);
        this.surface = new McplusBetaNoise.Octaves(this.rand, 4);
        this.scale = new McplusBetaNoise.Octaves(this.rand, 10);
        this.depth = new McplusBetaNoise.Octaves(this.rand, 16);
        this.forest = new McplusBetaNoise.Octaves(this.rand, 8);
        WorldChunkManager m = world.getWorldChunkManager();
        this.climate = m instanceof McplusBetaChunkManager ? (McplusBetaChunkManager) m : new McplusBetaChunkManager(seed);
    }

    /** Alpha: the same warm, plain climate everywhere (no ice, no deserts). */
    private void alphaClimate() {
        if (this.temps == null) {
            this.temps = new double[256];
            this.rains = new double[256];
            this.betaBiomes = new int[256];
            java.util.Arrays.fill(this.temps, 1.0); // filled once: nothing else writes them in an Alpha world
            java.util.Arrays.fill(this.rains, 1.0);
            java.util.Arrays.fill(this.betaBiomes, McplusBetaChunkManager.PLAINS);
        }
    }

    /** Beta's climate for a chunk (x outermost), copied out of the shared biome source. */
    private void climate(int cx, int cz) {
        synchronized (this.climate) {
            this.betaBiomes = this.climate.climate(this.betaBiomes, cx * 16, cz * 16, 16, 16);
            if (this.temps == null) {
                this.temps = new double[256];
                this.rains = new double[256];
            }
            System.arraycopy(this.climate.temperature, 0, this.temps, 0, 256);
            System.arraycopy(this.climate.rainfall, 0, this.rains, 0, 256);
        }
    }

    /** Modern Alpha/Beta: wild regions, with more of what these versions' land is known for. */
    private final boolean bold;

    /** For Modern Alpha/Beta: only this type's stone and water, without ice. */
    synchronized void mcplusShape(int cx, int cz, byte[] blocks, int sea) {
        if (this.alpha) {
            this.alphaClimate();
        } else {
            this.climate(cx, cz);
        }
        this.terrain(cx, cz, blocks, sea, false);
    }

    /** For Modern Alpha/Beta: this type's own surface on that stone. Returns its biomes (x * 16 + z). */
    synchronized int[] mcplusSurface(int cx, int cz, byte[] blocks, int sea) {
        this.rand.setSeed(cx * 341873128712L + cz * 132897987541L);
        if (this.alpha) {
            this.alphaClimate();
        } else {
            this.climate(cx, cz);
        }
        this.surface(cx, cz, blocks, sea);
        return this.betaBiomes;
    }

    /** For Modern Alpha/Beta: this type's own trees, plants and ores. */
    void mcplusDecorate(int cx, int cz) {
        this.rand.setSeed(cx * 341873128712L + cz * 132897987541L ^ this.world.getSeed());
        this.decorate(cx * 16, cz * 16, this.betaHere(cx * 16, cz * 16));
    }

    /** For Modern Alpha/Beta: above 0 where Beta had sand at the shore (z + x * 16). */
    double[] mcplusBeach(double[] out, int cx, int cz) {
        return this.beach.generate(out, cx * 16, cz * 16, 0.0, 16, 16, 1, 0.03125, 0.03125, 1.0);
    }

    /** The first y above the sea (64; 63 in a world that was normal terrain before). */
    private int sea() {
        return McplusBlend.sea(this.world, 64);
    }

    private void terrain(int cx, int cz, byte[] blocks, int sea, boolean ice) {
        int cells = 4;
        int sx = cells + 1;
        int sy = 17;
        int sz = cells + 1;
        this.noise = this.noiseField(this.noise, cx * cells, 0, cz * cells, sx, sy, sz);
        for (int i = 0; i < cells; i++) {
            for (int j = 0; j < cells; j++) {
                for (int k = 0; k < 16; k++) {
                    double d = 0.125;
                    double n1 = this.noise[(i * sz + j) * sy + k];
                    double n2 = this.noise[(i * sz + j + 1) * sy + k];
                    double n3 = this.noise[((i + 1) * sz + j) * sy + k];
                    double n4 = this.noise[((i + 1) * sz + j + 1) * sy + k];
                    double s1 = (this.noise[(i * sz + j) * sy + k + 1] - n1) * d;
                    double s2 = (this.noise[(i * sz + j + 1) * sy + k + 1] - n2) * d;
                    double s3 = (this.noise[((i + 1) * sz + j) * sy + k + 1] - n3) * d;
                    double s4 = (this.noise[((i + 1) * sz + j + 1) * sy + k + 1] - n4) * d;
                    for (int l = 0; l < 8; l++) {
                        double e = 0.25;
                        double a = n1;
                        double b = n2;
                        double da = (n3 - n1) * e;
                        double db = (n4 - n2) * e;
                        for (int m = 0; m < 4; m++) {
                            int idx = (m + i * 4) << 11 | (j * 4) << 7 | (k * 8 + l);
                            double v = a;
                            double dv = (b - a) * 0.25;
                            for (int o = 0; o < 4; o++) {
                                double t = this.temps[(i * 4 + m) * 16 + j * 4 + o];
                                int y = k * 8 + l;
                                int id = 0;
                                if (y < sea) {
                                    id = ice && t < 0.5 && y >= sea - 1 ? Block.ice.blockID : Block.waterStill.blockID;
                                }
                                if (v > 0.0) {
                                    id = Block.stone.blockID;
                                }
                                blocks[idx] = (byte) id;
                                idx += 128;
                                v += dv;
                            }
                            a += da;
                            b += db;
                        }
                        n1 += s1;
                        n2 += s2;
                        n3 += s3;
                        n4 += s4;
                    }
                }
            }
        }
    }

    /** At most one monolith in every square of this many blocks. */
    private static final int MONOLITHS = 1400;

    /** Under this, Alpha's scale noise turns the land upside down: its own monoliths. */
    private static final double UPSIDE_DOWN = -512.0;

    /**
     * Modern Alpha: the monolith of a square (x, z, half its width and length), or null. Alpha's own came where its scale
     * noise went very low: a handful in 49000 x 49000 blocks, ragged, 40 to 220 across and flat at the height limit. These
     * are like them, but placed, so there are more.
     */
    private double[] monolith(int cx, int cz) {
        Random r = new Random(this.world.getSeed() ^ cx * 0x3C6EF372FEL ^ cz * 0x1F83D9ABFBL ^ 0x6D6F6E6FL);
        if (r.nextInt(3) == 0) {
            return null;
        }
        return new double[] {cx * MONOLITHS + 150 + r.nextInt(MONOLITHS - 300), cz * MONOLITHS + 150 + r.nextInt(MONOLITHS - 300),
            25 + r.nextInt(50), 25 + r.nextInt(50)};
    }

    /** Whether a placed monolith stands at this spot. */
    private boolean inMonolith(int x, int z) {
        double[] m = this.monolith(Math.floorDiv(x, MONOLITHS), Math.floorDiv(z, MONOLITHS));
        if (m == null) {
            return false;
        }
        long seed = this.world.getSeed();
        double dx = (x - m[0]) / m[2], dz = (z - m[1]) / m[3], d = Math.sqrt(dx * dx + dz * dz);
        return d < 2.0 && d < 1.0 + (McplusWorldTypes.valueNoise(seed, x, z, 60.0, 72) - 0.5) * 0.8
            + (McplusWorldTypes.valueNoise(seed, x, z, 28.0, 73) - 0.5) * 0.9 + (McplusWorldTypes.valueNoise(seed, x, z, 10.0, 74) - 0.5) * 0.25;
    }

    /** /locate: the nearest monolith, placed or Alpha's own (those within about 16000 blocks), or null. */
    ChunkPosition mcplusNearestMonolith(int x, int z) {
        ChunkPosition best = null;
        if (this.bold) {
            int cx = Math.floorDiv(x, MONOLITHS), cz = Math.floorDiv(z, MONOLITHS);
            for (int i = cx - 4; i <= cx + 4; i++) {
                for (int k = cz - 4; k <= cz + 4; k++) {
                    double[] m = this.monolith(i, k);
                    if (m != null) {
                        best = this.nearer(best, (int) m[0], (int) m[1], x, z);
                    }
                }
            }
            if (best != null) {
                return best;
            }
        }
        // squares of 1024 blocks from the middle outwards, looking every 32 blocks
        int n = 32, found = -1;
        double[] low = null;
        for (int ring = 0; ring <= 16 && (found < 0 || ring <= found + 1); ring++) {
            for (int i = -ring; i <= ring; i++) {
                for (int k = -ring; k <= ring; k += Math.abs(i) == ring ? 1 : 2 * ring) {
                    int x0 = Math.floorDiv(x, 32) + i * n - n / 2, z0 = Math.floorDiv(z, 32) + k * n - n / 2;
                    low = this.scale.generate2D(low, x0, z0, n, n, 8.0, 8.0);
                    for (int c = 0; c < n * n; c++) {
                        if (low[c] < UPSIDE_DOWN) {
                            best = this.nearer(best, (x0 + c / n) * 32, (z0 + c % n) * 32, x, z);
                        }
                    }
                }
            }
            found = best != null && found < 0 ? ring : found;
        }
        return best;
    }

    /** The nearer of the best so far and a monolith at this spot, if one really stands there (not cut off by the sea or old land). */
    private ChunkPosition nearer(ChunkPosition best, int mx, int mz, int x, int z) {
        double dx = mx - x, dz = mz - z;
        if (best != null && dx * dx + dz * dz >= (double) (best.x - x) * (best.x - x) + (double) (best.z - z) * (best.z - z)) {
            return best;
        }
        McplusBlend old = McplusBlend.of(this.world);
        byte[] blocks = new byte[32768];
        this.mcplusShape(mx >> 4, mz >> 4, blocks, this.sea());
        int at = ((mx & 15) * 16 + (mz & 15)) * 128;
        boolean stands = blocks[at + 120] == Block.stone.blockID && blocks[at + 20] != Block.stone.blockID;
        return stands && (old == null || !old.isOld(mx >> 4, mz >> 4)) ? new ChunkPosition(mx, 128, mz) : best;
    }

    private double[] noiseField(double[] out, int x, int y, int z, int sx, int sy, int sz) {
        if (out == null || out.length < sx * sy * sz) {
            out = new double[sx * sy * sz];
        }
        double hs = 684.412;
        double vs = 684.412;
        this.scaleNoise = this.scale.generate2D(this.scaleNoise, x, z, sx, sz, this.alpha ? 1.0 : 1.121, this.alpha ? 1.0 : 1.121);
        this.depthNoise = this.depth.generate2D(this.depthNoise, x, z, sx, sz, this.alpha ? 100.0 : 200.0, this.alpha ? 100.0 : 200.0);
        this.mainNoise = this.main.generate(this.mainNoise, x, y, z, sx, sy, sz, hs / 80.0, vs / 160.0, hs / 80.0);
        this.minNoise = this.minLimit.generate(this.minNoise, x, y, z, sx, sy, sz, hs, vs, hs);
        this.maxNoise = this.maxLimit.generate(this.maxNoise, x, y, z, sx, sy, sz, hs, vs, hs);
        int n = 0;
        int n2 = 0;
        int step = 16 / sx;
        int half = this.world == null || this.world.getWorldInfo() == null ? 0 : McplusWorldTypes.islandHalf(this.world.getWorldInfo().getTerrainType());
        for (int i = 0; i < sx; i++) {
            int bx = i * step + step / 2;
            for (int k = 0; k < sz; k++) {
                int bz = k * step + step / 2;
                double t = this.temps[bx * 16 + bz];
                double r = this.rains[bx * 16 + bz] * t;
                double f = 1.0 - r;
                f *= f;
                f *= f;
                f = 1.0 - f;
                double wild = 0.0;
                if (this.bold) {
                    wild = Math.max(0.0, Math.min(1.0, (McplusWorldTypes.valueNoise(this.world.getSeed(), (x + i) * 4, (z + k) * 4, 360.0, 71) - 0.4) * 5.0));
                }
                double sc = (this.scaleNoise[n2] + 256.0) / 512.0;
                if (!this.alpha) {
                    sc *= f;
                }
                if (sc > 1.0) {
                    sc = 1.0;
                }
                double dp = this.depthNoise[n2] / 8000.0;
                if (dp < 0.0) {
                    dp = -dp * (this.alpha ? 1.0 : 0.3);
                }
                dp = dp * 3.0 - (this.alpha ? 3.0 : 2.0);
                if (dp < 0.0) {
                    dp /= 2.0;
                    if (dp < -1.0) {
                        dp = -1.0;
                    }
                    dp /= 1.4;
                    dp /= 2.0;
                    sc = 0.0;
                } else {
                    if (dp > 1.0) {
                        dp = 1.0;
                    }
                    dp /= this.alpha ? 6.0 : 8.0;
                }
                if (sc < 0.0 && !this.alpha) {
                    sc = 0.0; // Alpha didn't do this: a negative scale makes its monoliths
                }
                if (sc > 0.0) {
                    sc *= 1.0 + (this.alpha ? 0.7 : 1.0) * wild; // taller, with more overhangs
                }
                sc += 0.5;
                // not in Tiny and Extra Small: it could take up all the land
                if (this.bold && this.alpha && (half == 0 || half >= 500) && this.inMonolith((x + i) * 4, (z + k) * 4)) {
                    sc = -0.04; // just below 0, as in Alpha's own
                    dp = Math.max(dp, 0.1); // Alpha's never stood in the sea: keeps the air under them there too
                }
                dp = dp * sy / 16.0;
                double mid = sy / 2.0 + dp * 4.0;
                boolean isle = this.mcplusIsles != null && this.mcplusIsles.at((x + i) * 4, (z + k) * 4, this.mcplusIsle);
                double hills = isle ? McplusWorldTypes.valueNoise(this.world.getSeed(), (x + i) * 4, (z + k) * 4, 18.0, 53) : 0.0;
                double top0 = half > 0 ? McplusWorldTypes.seaFloor(half, this.world.getSeed(), (x + i) * 4, (z + k) * 4) : 256.0;
                double edge = half > 0 ? McplusWorldTypes.falloff(half, this.world.getSeed(), (x + i) * 4, (z + k) * 4) : 0.0;
                n2++;
                for (int j = 0; j < sy; j++) {
                    double off = (j - mid) * 12.0 / sc;
                    if (off < 0.0) {
                        off *= 4.0;
                    }
                    double lo = this.minNoise[n] / 512.0;
                    double hi = this.maxNoise[n] / 512.0;
                    double sel = (this.mainNoise[n] / 10.0 + 1.0) / 2.0;
                    double v = sel < 0.0 ? lo : sel > 1.0 ? hi : lo + (hi - lo) * sel;
                    if (wild > 0.0 && j >= 9) {
                        v *= 1.0 + (this.alpha ? 0.35 : 0.5) * wild; // over the sea only: cliffs, arches, floating pieces
                    }
                    v -= off;
                    if (edge > 0.0) {
                        v -= edge;
                    }
                    if (top0 < 256.0) {
                        v = Math.min(v, (top0 - j * 8) * 1.5); // the sea round a size world: no flat land left standing in it
                    }
                    if (isle) {
                        v = McplusMushroomIsles.shape(v, j * 8, this.mcplusIsle, hills);
                    }
                    if (j > sy - 4) {
                        double top = (j - (sy - 4)) / 3.0F;
                        v = v * (1.0 - top) + -10.0 * top;
                    }
                    out[n] = v;
                    n++;
                }
            }
        }
        return out;
    }

    private void surface(int cx, int cz, byte[] blocks, int sea) {
        double d = 0.03125;
        this.sandNoise = this.beach.generate(this.sandNoise, cx * 16, cz * 16, 0.0, 16, 16, 1, d, d, 1.0);
        this.gravelNoise = this.beach.generate(this.gravelNoise, cx * 16, 109.0134, cz * 16, 16, 1, 16, d, 1.0, d);
        this.stoneNoise = this.surface.generate(this.stoneNoise, cx * 16, cz * 16, 0.0, 16, 16, 1, d * 2.0, d * 2.0, d * 2.0);
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                int b = this.betaBiomes[x * 16 + z];
                boolean sandy = b == McplusBetaChunkManager.DESERT || b == McplusBetaChunkManager.ICE_DESERT;
                sandy &= !this.alpha;
                byte topBiome = (byte) (sandy ? Block.sand.blockID : Block.grass.blockID);
                byte fillBiome = (byte) (sandy ? Block.sand.blockID : Block.dirt.blockID);
                boolean sand = this.sandNoise[z + x * 16] + this.rand.nextDouble() * 0.2 > 0.0;
                boolean gravel = this.gravelNoise[z + x * 16] + this.rand.nextDouble() * 0.2 > 3.0;
                int depth = (int) (this.stoneNoise[z + x * 16] / 3.0 + 3.0 + this.rand.nextDouble() * 0.25);
                int run = -1;
                byte top = topBiome;
                byte fill = fillBiome;
                for (int y = 127; y >= 0; y--) {
                    int idx = (x * 16 + z) * 128 + y;
                    if (y <= this.rand.nextInt(5)) {
                        blocks[idx] = (byte) Block.bedrock.blockID;
                        continue;
                    }
                    byte cur = blocks[idx];
                    if (cur == 0) {
                        run = -1;
                        continue;
                    }
                    if (cur != Block.stone.blockID) {
                        continue;
                    }
                    if (run == -1) {
                        if (depth <= 0) {
                            top = 0;
                            fill = (byte) Block.stone.blockID;
                        } else if (y >= sea - 4 && y <= sea + 1) {
                            top = topBiome;
                            fill = fillBiome;
                            if (gravel) {
                                top = 0;
                                fill = (byte) Block.gravel.blockID;
                            }
                            if (sand) {
                                top = (byte) Block.sand.blockID;
                                fill = (byte) Block.sand.blockID;
                            }
                        }
                        if (y < sea && top == 0) {
                            top = (byte) Block.waterStill.blockID;
                        }
                        run = depth;
                        blocks[idx] = y >= sea - 1 ? top : fill;
                    } else if (run > 0) {
                        run--;
                        blocks[idx] = fill;
                        if (run == 0 && fill == Block.sand.blockID && !this.alpha) { // no sandstone in Alpha
                            run = this.rand.nextInt(4);
                            fill = (byte) Block.sandStone.blockID;
                        }
                    }
                }
            }
        }
    }

    @Override
    public Chunk provideChunk(int cx, int cz) {
        Chunk c = this.mcplusMake(cx, cz);
        this.mcplusStarts(cx, cz);
        return c;
    }

    @Override
    public void mcplusOwn(WorldChunkManager m) {
        if (m instanceof McplusBetaChunkManager) {
            this.climate = (McplusBetaChunkManager) m;
        }
    }

    @Override
    public void mcplusStarts(int cx, int cz) {
        if (this.mapFeatures) {
            this.mineshaft.generate(this, this.world, cx, cz, null);
            this.village.generate(this, this.world, cx, cz, null);
            this.stronghold.generate(this, this.world, cx, cz, null);
            this.scattered.generate(this, this.world, cx, cz, null);
        }
    }

    @Override
    public Chunk mcplusMake(int cx, int cz) {
        this.rand.setSeed(cx * 341873128712L + cz * 132897987541L);
        byte[] blocks = new byte[32768];
        if (this.alpha) {
            this.alphaClimate();
        } else {
            this.climate(cx, cz);
        }
        this.terrain(cx, cz, blocks, this.sea(), true);
        this.surface(cx, cz, blocks, this.sea());
        BiomeGenBase[] biome = new BiomeGenBase[256];
        McplusDiverse diverse = this.alpha ? null : this.climate.betaDiverse;
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                biome[z << 4 | x] = this.alpha ? BiomeGenBase.plains : McplusBetaChunkManager.vanilla(this.betaBiomes[x * 16 + z]);
                int top = (x * 16 + z) * 128 + this.sea() - 1;
                if (diverse != null && blocks[top] == Block.ice.blockID && !diverse.floe(cx * 16 + x, cz * 16 + z, 0.0, McplusBetaChunkManager.REGION_COLD)) {
                    blocks[top] = (byte) Block.waterStill.blockID; // ice frays out towards a warm region
                    biome[z << 4 | x] = BiomeGenBase.plains;
                }
            }
        }
        McplusBlend blend = McplusBlend.of(this.world);
        if (blend != null) {
            blend.apply(this.world, cx, cz, blocks, biome, this.sea(), false);
        }
        if (blend == null || !blend.noCaves(cx, cz, blocks)) {
            this.caves.mcplusBiomes = biome;
            this.caves.generate(this, this.world, cx, cz, blocks);
        }
        Chunk chunk = new Chunk(this.world, blocks, cx, cz);
        byte[] biomes = chunk.getBiomeArray();
        for (int i = 0; i < 256; i++) {
            biomes[i] = (byte) biome[i].biomeID;
        }
        chunk.generateSkylightMap();
        return chunk;
    }

    @Override
    public Chunk loadChunk(int cx, int cz) {
        return this.provideChunk(cx, cz);
    }

    @Override
    public boolean chunkExists(int cx, int cz) {
        return true;
    }

    @Override
    public void populate(IChunkProvider provider, int cx, int cz) {
        BlockSand.fallInstantly = true;
        int x0 = cx * 16;
        int z0 = cz * 16;
        int betaHere = this.betaHere(x0, z0);
        this.rand.setSeed(this.world.getSeed());
        long a = this.rand.nextLong() / 2L * 2L + 1L;
        long b = this.rand.nextLong() / 2L * 2L + 1L;
        this.rand.setSeed(cx * a + cz * b ^ this.world.getSeed());
        boolean villageHere = false;
        if (this.mapFeatures) {
            this.mineshaft.generateStructuresInChunk(this.world, this.rand, cx, cz);
            villageHere = this.village.generateStructuresInChunk(this.world, this.rand, cx, cz);
            this.stronghold.generateStructuresInChunk(this.world, this.rand, cx, cz);
            this.scattered.generateStructuresInChunk(this.world, this.rand, cx, cz);
        }
        Random r = this.rand;
        World w = this.world;
        if (!villageHere && !this.alpha && r.nextInt(4) == 0) { // lakes came in Beta
            new WorldGenLakes(Block.waterStill.blockID).generate(w, r, x0 + r.nextInt(16) + 8, r.nextInt(128), z0 + r.nextInt(16) + 8);
        }
        if (!villageHere && !this.alpha && r.nextInt(8) == 0) {
            int x = x0 + r.nextInt(16) + 8;
            int y = r.nextInt(r.nextInt(120) + 8);
            int z = z0 + r.nextInt(16) + 8;
            if (y < 64 || r.nextInt(10) == 0) {
                new WorldGenLakes(Block.lavaStill.blockID).generate(w, r, x, y, z);
            }
        }
        for (int i = 0; i < 8; i++) {
            new WorldGenDungeons().generate(w, r, x0 + r.nextInt(16) + 8, r.nextInt(128), z0 + r.nextInt(16) + 8);
        }
        this.decorate(x0, z0, betaHere);
        SpawnerAnimals.performWorldGenSpawning(w, w.getBiomeGenForCoords(x0 + 16, z0 + 16), x0 + 8, z0 + 8, 16, 16, r);
        if (this.alpha) {
            BlockSand.fallInstantly = false;
            return; // no snow in (non-winter) Alpha
        }
        // snow by Beta temperature (colder higher up)
        double[] t;
        synchronized (this.climate) {
            this.climate.climate(null, x0 + 8, z0 + 8, 16, 16);
            t = this.climate.temperature.clone();
        }
        for (int i = 0; i < 16; i++) {
            for (int k = 0; k < 16; k++) {
                int x = x0 + 8 + i;
                int z = z0 + 8 + k;
                int y = w.getPrecipitationHeight(x, z);
                double temp = t[i * 16 + k] - (y - 64) / 64.0 * 0.3;
                if (temp < 0.5 && y > 0 && y < 128 && w.isAirBlock(x, y, z)) {
                    Material below = w.getBlockMaterial(x, y - 1, z);
                    if (below.isSolid() && below != Material.ice) {
                        w.setBlock(x, y, z, Block.snow.blockID, 0, 2);
                    }
                }
            }
        }
        BlockSand.fallInstantly = false;
    }

    /** The Beta biome that decides a chunk's decoration (-1: Alpha, which has none). */
    private int betaHere(int x0, int z0) {
        if (this.alpha) {
            return -1;
        }
        synchronized (this.climate) {
            return this.climate.climate(null, x0 + 16, z0 + 16, 1, 1)[0];
        }
    }

    /** Clay, ores, trees, plants and springs. */
    private void decorate(int x0, int z0, int betaHere) {
        this.chunkX0 = x0;
        this.chunkZ0 = z0;
        Random r = this.rand;
        World w = this.world;
        for (int i = 0; i < 10; i++) {
            // Beta's clay: a vein of up to 32 blocks in the sand under water. (The newer game's generator takes 32 as a
            // radius: huge discs that made chunks load each other in a chain, a crash where there is much sea.)
            int x = x0 + r.nextInt(16);
            int y = r.nextInt(128);
            int z = z0 + r.nextInt(16);
            if (w.getBlockMaterial(x + 8, y, z + 8) == Material.water) {
                new WorldGenMinable(Block.blockClay.blockID, 32, Block.sand.blockID).generate(w, r, x, y, z);
            }
        }
        this.ore(Block.dirt.blockID, 32, 20, 128);
        this.ore(Block.gravel.blockID, 32, 10, 128);
        this.ore(Block.oreCoal.blockID, 16, 20, 128);
        this.ore(Block.oreIron.blockID, 8, 20, 64);
        this.ore(Block.oreGold.blockID, 8, 2, 32);
        this.ore(Block.oreRedstone.blockID, 7, 8, 16);
        this.ore(Block.oreDiamond.blockID, 7, 1, 16);
        new WorldGenMinable(Block.oreLapis.blockID, 6).generate(w, r, x0 + r.nextInt(16), r.nextInt(16) + r.nextInt(16), z0 + r.nextInt(16));

        int trees = (int) ((this.forest.sample(x0 * 0.5, z0 * 0.5) / 8.0 + r.nextDouble() * 4.0 + 4.0) / 3.0);
        int count = r.nextInt(10) == 0 ? 1 : 0;
        if (this.alpha) {
            count += trees; // Alpha: the forest noise alone, everywhere
        }
        switch (betaHere) {
            case McplusBetaChunkManager.FOREST:
            case McplusBetaChunkManager.RAINFOREST:
            case McplusBetaChunkManager.TAIGA:
                count += trees + 5;
                break;
            case McplusBetaChunkManager.SEASONAL_FOREST:
                count += trees + 2;
                break;
            case McplusBetaChunkManager.DESERT:
            case McplusBetaChunkManager.TUNDRA:
            case McplusBetaChunkManager.PLAINS:
                count -= 20;
                break;
            default:
                break;
        }
        for (int i = 0; i < count; i++) {
            int x = x0 + r.nextInt(16) + 8;
            int z = z0 + r.nextInt(16) + 8;
            WorldGenerator g = this.tree(betaHere, r);
            g.generate(w, r, x, w.getHeightValue(x, z), z);
        }
        int flowers = this.alpha ? 2 : betaHere == McplusBetaChunkManager.FOREST ? 2 : betaHere == McplusBetaChunkManager.SEASONAL_FOREST ? 4
            : betaHere == McplusBetaChunkManager.TAIGA ? 2 : betaHere == McplusBetaChunkManager.PLAINS ? 3 : 0;
        for (int i = 0; i < flowers; i++) {
            new WorldGenFlowers(Block.plantYellow.blockID).generate(w, r, x0 + r.nextInt(16) + 8, r.nextInt(128), z0 + r.nextInt(16) + 8);
        }
        int grass = betaHere == McplusBetaChunkManager.FOREST ? 2 : betaHere == McplusBetaChunkManager.RAINFOREST ? 10
            : betaHere == McplusBetaChunkManager.SEASONAL_FOREST ? 2 : betaHere == McplusBetaChunkManager.TAIGA ? 1
            : betaHere == McplusBetaChunkManager.PLAINS ? 10 : 0;
        for (int i = 0; i < grass; i++) {
            int kind = betaHere == McplusBetaChunkManager.RAINFOREST && r.nextInt(3) != 0 ? 2 : 1;
            new WorldGenTallGrass(Block.tallGrass.blockID, kind).generate(w, r, x0 + r.nextInt(16) + 8, r.nextInt(128), z0 + r.nextInt(16) + 8);
        }
        int dead = betaHere == McplusBetaChunkManager.DESERT ? 2 : 0;
        for (int i = 0; i < dead; i++) {
            new WorldGenDeadBush(Block.deadBush.blockID).generate(w, r, x0 + r.nextInt(16) + 8, r.nextInt(128), z0 + r.nextInt(16) + 8);
        }
        if (r.nextInt(2) == 0) {
            new WorldGenFlowers(Block.plantRed.blockID).generate(w, r, x0 + r.nextInt(16) + 8, r.nextInt(128), z0 + r.nextInt(16) + 8);
        }
        if (r.nextInt(4) == 0) {
            new WorldGenFlowers(Block.mushroomBrown.blockID).generate(w, r, x0 + r.nextInt(16) + 8, r.nextInt(128), z0 + r.nextInt(16) + 8);
        }
        if (r.nextInt(8) == 0) {
            new WorldGenFlowers(Block.mushroomRed.blockID).generate(w, r, x0 + r.nextInt(16) + 8, r.nextInt(128), z0 + r.nextInt(16) + 8);
        }
        for (int i = 0; i < 10; i++) {
            new WorldGenReed().generate(w, r, x0 + r.nextInt(16) + 8, r.nextInt(128), z0 + r.nextInt(16) + 8);
        }
        if (r.nextInt(32) == 0) {
            new WorldGenPumpkin().generate(w, r, x0 + r.nextInt(16) + 8, r.nextInt(128), z0 + r.nextInt(16) + 8);
        }
        int cactus = this.alpha ? 1 : betaHere == McplusBetaChunkManager.DESERT ? 10 : 0;
        for (int i = 0; i < cactus; i++) {
            new WorldGenCactus().generate(w, r, x0 + r.nextInt(16) + 8, r.nextInt(128), z0 + r.nextInt(16) + 8);
        }
        for (int i = 0; i < 50; i++) {
            new WorldGenLiquids(Block.waterMoving.blockID).generate(w, r, x0 + r.nextInt(16) + 8, r.nextInt(r.nextInt(120) + 8), z0 + r.nextInt(16) + 8);
        }
        for (int i = 0; i < 20; i++) {
            new WorldGenLiquids(Block.lavaMoving.blockID).generate(w, r, x0 + r.nextInt(16) + 8, r.nextInt(r.nextInt(r.nextInt(112) + 8) + 8), z0 + r.nextInt(16) + 8);
        }
    }

    private void ore(int id, int size, int tries, int maxY) {
        for (int i = 0; i < tries; i++) {
            int x = this.rand.nextInt(16);
            int y = this.rand.nextInt(maxY);
            int z = this.rand.nextInt(16);
            new WorldGenMinable(id, size).generate(this.world, this.rand, x + this.chunkX0, y, z + this.chunkZ0);
        }
    }

    private int chunkX0;
    private int chunkZ0;

    /** Beta's tree kinds per biome. */
    private WorldGenerator tree(int biome, Random r) {
        switch (biome) {
            case McplusBetaChunkManager.FOREST:
                return r.nextInt(5) == 0 ? new WorldGenForest(false) : r.nextInt(3) == 0 ? new WorldGenBigTree(false) : new WorldGenTrees(false);
            case McplusBetaChunkManager.RAINFOREST:
                return r.nextInt(3) == 0 ? new WorldGenBigTree(false) : new WorldGenTrees(false);
            case McplusBetaChunkManager.TAIGA:
                return r.nextInt(3) == 0 ? new WorldGenTaiga1() : new WorldGenTaiga2(false);
            default:
                return r.nextInt(10) == 0 ? new WorldGenBigTree(false) : new WorldGenTrees(false);
        }
    }

    @Override
    public boolean saveChunks(boolean all, IProgressUpdate progress) {
        return true;
    }

    @Override
    public boolean unloadQueuedChunks() {
        return false;
    }

    @Override
    public boolean canSave() {
        return true;
    }

    @Override
    public String makeString() {
        return "BetaLevelSource";
    }

    @Override
    public List getPossibleCreatures(EnumCreatureType type, int x, int y, int z) {
        BiomeGenBase b = this.world.getBiomeGenForCoords(x, z);
        if (b == null) {
            return null;
        }
        return type == EnumCreatureType.monster && this.mapFeatures && this.scattered.func_143030_a(x, y, z)
            ? this.scattered.getScatteredFeatureSpawnList() : b.getSpawnableList(type);
    }

    /** mcplus: self-test: the village of a size world. */
    String mcplusVillageCheck() {
        return this.village.mcplusCheck(this.world);
    }

    @Override
    public ChunkPosition findClosestStructure(World w, String name, int x, int y, int z) {
        return "Stronghold".equals(name) && this.mapFeatures ? this.stronghold.getNearestInstance(w, x, y, z) : null;
    }

    @Override
    public int getLoadedChunkCount() {
        return 0;
    }

    @Override
    public void recreateStructures(int cx, int cz) {
        if (this.mapFeatures) {
            this.mineshaft.generate(this, this.world, cx, cz, null);
            this.village.generate(this, this.world, cx, cz, null);
            this.stronghold.generate(this, this.world, cx, cz, null);
            this.scattered.generate(this, this.world, cx, cz, null);
        }
    }

    @Override
    public void saveExtraData() {
    }
}
