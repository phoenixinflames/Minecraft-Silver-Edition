package net.minecraft.src;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * mcplus: the "Modern Alpha" and "Modern Beta" world types: the shape of the land is Alpha's or Beta's (the same hills
 * and cliffs as those types give for the seed), everything on and in it is the normal game's: all its biomes with
 * their trees, animals and structures, caves and ravines. Here and there is a patch of the old version itself:
 * its biomes, ground, trees and plants, and caves without ravines.
 * <p>
 * The biomes come from 1.6.4's own layers without oceans and rivers (GenLayer), since here the land decides where the
 * sea is: deep water becomes ocean afterwards, and Beta's beach noise lays the beaches.
 */
public class McplusModernOldProvider extends ChunkProviderGenerate {
    /** Water this deep makes the biome ocean. */
    private static final int DEEP = 8;
    /** At most one patch of the old version in every square of this many blocks. */
    private static final int CELL = 640;

    private final World world;
    final McplusBetaChunkProvider shape;
    private final McplusMushroomIsles isles;
    private final double[] isle = new double[2];
    private double[] sand;
    /** The chunk's columns that are the old version's (z * 16 + x). */
    private final boolean[] patch = new boolean[256];
    private final long seed;
    private final boolean alpha;
    private final Map<Long, Boolean> dry = new HashMap<Long, Boolean>();

    public McplusModernOldProvider(World world, long seed, boolean mapFeatures, boolean alpha) {
        super(world, seed, mapFeatures);
        this.world = world;
        this.seed = seed;
        this.alpha = alpha;
        this.shape = new McplusBetaChunkProvider(world, seed, false, alpha);
        this.isles = new McplusMushroomIsles(world, seed, alpha);
        this.shape.mcplusIsles = this.isles;
        this.mcplusKeepOffWater((cx, cz) -> this.mostlyLand(cx, cz));
        this.mcplusOldCaves((cx, cz) -> this.old(cx * 16 + 8, cz * 16 + 8));
    }

    /** Whether this spot is in a patch of the old version (none with Diverse Biomes: each region there is one biome). */
    private boolean old(int x, int z) {
        if (this.isles.diverse != null) {
            return false;
        }
        int cx = Math.floorDiv(x, CELL), cz = Math.floorDiv(z, CELL);
        Random r = new Random(this.seed ^ cx * 0x4F9939F508L ^ cz * 0x1EF1565BD5L ^ 0x6F6C64L);
        int radius = 110 + r.nextInt(100), room = radius + 30; // the ragged edge stays in the square too
        double dx = x - (cx * CELL + room + r.nextInt(CELL - 2 * room)), dz = z - (cz * CELL + room + r.nextInt(CELL - 2 * room));
        double d = Math.sqrt(dx * dx + dz * dz);
        if (d > room) {
            return false;
        }
        double ragged = (McplusWorldTypes.valueNoise(this.seed, x, z, 40.0, 61) - 0.5) * 44.0 + (McplusWorldTypes.valueNoise(this.seed, x, z, 7.0, 62) - 0.5) * 14.0;
        return d < radius + ragged && !this.isles.at(x, z, this.isle);
    }

    private static boolean sea(BiomeGenBase b) {
        return b == BiomeGenBase.ocean || b == BiomeGenBase.frozenOcean;
    }

    @Override
    public void generateTerrain(int cx, int cz, byte[] blocks) {
        this.shape.mcplusShape(cx, cz, blocks, this.mcplusSea());
    }

    /** The normal surface, and the old version's own in its patches. */
    @Override
    public void replaceBlocksForBiome(int cx, int cz, byte[] blocks, BiomeGenBase[] biomes) {
        boolean any = false;
        for (int i = 0; i < 256; i++) {
            any |= this.patch[i] = !sea(biomes[i]) && this.old(cx * 16 + (i & 15), cz * 16 + (i >> 4));
        }
        if (!any) {
            super.replaceBlocksForBiome(cx, cz, blocks, biomes);
            return;
        }
        byte[] was = blocks.clone();
        int[] beta = this.shape.mcplusSurface(cx, cz, was, this.mcplusSea());
        super.replaceBlocksForBiome(cx, cz, blocks, biomes);
        for (int i = 0; i < 256; i++) {
            if (this.patch[i]) {
                int at = (i & 15) * 16 + (i >> 4);
                biomes[i] = this.alpha ? BiomeGenBase.plains : McplusBetaChunkManager.vanilla(beta[at]);
                System.arraycopy(was, at * 128, blocks, at * 128, 128);
            }
        }
    }

    @Override
    protected boolean mcplusOldDecorate(int cx, int cz, BiomeGenBase biome) {
        if (sea(biome) || !this.old(cx * 16 + 16, cz * 16 + 16)) {
            return false;
        }
        this.shape.mcplusDecorate(cx, cz);
        return true;
    }

    /** Beaches, and ocean where the water is deep. */
    @Override
    protected void mcplusSurfaceDone(int cx, int cz, byte[] blocks, BiomeGenBase[] biomes) {
        int sea = this.mcplusSea();
        this.sand = this.shape.mcplusBeach(this.sand, cx, cz);
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                int at = (x * 16 + z) * 128;
                int y = 127;
                while (y > 0 && (blocks[at + y] == 0 || blocks[at + y] == Block.waterStill.blockID || blocks[at + y] == Block.ice.blockID)) {
                    y--;
                }
                BiomeGenBase b = biomes[z * 16 + x];
                if (this.isles.at(cx * 16 + x, cz * 16 + z, this.isle)) {
                    if (y >= sea - 4 && this.isle[0] > -3.0) {
                        biomes[z * 16 + x] = this.isle[0] > 3.0 ? BiomeGenBase.mushroomIsland : BiomeGenBase.mushroomIslandShore;
                        if (y >= sea - 1 && (blocks[at + y] == Block.grass.blockID || blocks[at + y] == Block.sand.blockID || blocks[at + y] == Block.snow.blockID)) {
                            blocks[at + y] = (byte) Block.mycelium.blockID;
                            for (int d = 1; d < 4; d++) {
                                if (blocks[at + y - d] == Block.sand.blockID || blocks[at + y - d] == Block.sandStone.blockID) {
                                    blocks[at + y - d] = (byte) Block.dirt.blockID;
                                }
                            }
                        }
                        continue;
                    }
                    if (b == BiomeGenBase.mushroomIsland || b == BiomeGenBase.mushroomIslandShore) {
                        b = biomes[z * 16 + x] = BiomeGenBase.ocean;
                        if (blocks[at + y] == Block.mycelium.blockID) {
                            blocks[at + y] = (byte) Block.grass.blockID;
                        }
                    }
                }
                if (y < sea - 1 && this.isles.diverse != null && b.getFloatTemperature() < 0.15F && !this.isles.diverse.floe(cx * 16 + x, cz * 16 + z, 0.0, McplusDiverse.cold())) {
                    b = biomes[z * 16 + x] = BiomeGenBase.ocean; // ice frays out towards a warm region
                    if (blocks[at + sea - 1] == Block.ice.blockID) {
                        blocks[at + sea - 1] = (byte) Block.waterStill.blockID;
                    }
                }
                if (y < sea - DEEP) {
                    biomes[z * 16 + x] = b.getFloatTemperature() < 0.15F ? BiomeGenBase.frozenOcean : BiomeGenBase.ocean;
                } else if (!this.patch[z * 16 + x] && y >= sea - 4 && y <= sea + 1 && this.sand[z + x * 16] > 0.0 && b != BiomeGenBase.swampland && b != BiomeGenBase.mushroomIsland) {
                    for (int d = 0; d < 4 && y - d > 5; d++) {
                        int id = blocks[at + y - d] & 255;
                        if (id == Block.grass.blockID || id == Block.dirt.blockID) {
                            blocks[at + y - d] = (byte) Block.sand.blockID;
                        }
                    }
                }
            }
        }
    }

    /** Whether a village or temple may stand here: the biome map doesn't know where the sea is. */
    private synchronized boolean mostlyLand(int cx, int cz) {
        long k = ChunkCoordIntPair.chunkXZ2Int(cx, cz);
        Boolean known = this.dry.get(k);
        if (known == null) {
            byte[] blocks = new byte[32768];
            int sea = this.mcplusSea();
            this.shape.mcplusShape(cx, cz, blocks, sea);
            int wet = 0;
            for (int i = 0; i < 256; i++) {
                wet += blocks[i * 128 + sea - 1] == Block.waterStill.blockID ? 1 : 0;
            }
            if (this.dry.size() > 4096) {
                this.dry.clear();
            }
            this.dry.put(k, known = wet < 64);
        }
        return known;
    }

    /** Self-test (.worlds): a map of 4096 x 4096 blocks round the middle, and how much of it is what. */
    static String mcplusMap(WorldServer w, java.io.File file) throws java.io.IOException {
        McplusModernOldProvider g = (McplusModernOldProvider) w.provider.createChunkGenerator();
        g.mcplusOwn(w.provider.mcplusNewManager());
        int size = 256, wet = 0, sea = 0, old = 0, air = 0;
        java.awt.image.BufferedImage map = new java.awt.image.BufferedImage(size, size, java.awt.image.BufferedImage.TYPE_INT_RGB);
        for (int cx = 0; cx < 256; cx++) {
            for (int cz = 0; cz < 256; cz++) {
                if (((cx | cz) & 3) != 0) {
                    continue; // one chunk in 16, each drawn as 4 x 4
                }
                Chunk c = g.mcplusMake(cx - 128, cz - 128);
                for (int i = 0; i < 4; i++) {
                    for (int k = 0; k < 4; k++) {
                        int x = i * 4 + 2, z = k * 4 + 2, y = 127;
                        while (y > 0 && c.getBlockID(x, y, z) == 0) {
                            y--;
                        }
                        boolean water = c.getBlockID(x, y, z) == Block.waterStill.blockID;
                        BiomeGenBase b = BiomeGenBase.biomeList[c.getBiomeArray()[z * 16 + x] & 255];
                        boolean patch = g.patch[z * 16 + x] && !sea(b);
                        wet += water ? 1 : 0;
                        sea += sea(b) ? 1 : 0;
                        old += patch ? 1 : 0;
                        for (int n = 1; n < 50; n++) {
                            air += c.getBlockID(x, n, z) == 0 ? 1 : 0;
                        }
                        int shade = water ? 90 : Math.min(255, 60 + (y - 50) * 3);
                        int rgb = water ? sea(b) ? 0x2040A0 : 0x5090F0 : patch ? shade << 16 | shade / 3 << 8 | shade / 3 : shade / 3 << 16 | shade << 8 | shade / 3;
                        map.setRGB(cx + i, cz + k, rgb);
                    }
                }
            }
        }
        javax.imageio.ImageIO.write(map, "png", file);
        double n = size * size / 100.0;
        return String.format("water %.0f%%, ocean biome %.0f%%, old patches %.1f%%, air under y 50 %.1f%%", wet / n, sea / n, old / n, air / n / 49.0);
    }

    @Override
    public String makeString() {
        return "ModernOldLevelSource";
    }
}
