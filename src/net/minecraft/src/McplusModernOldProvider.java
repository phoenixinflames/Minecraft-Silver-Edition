package net.minecraft.src;

import java.util.HashMap;
import java.util.Map;

/**
 * mcplus: the "Modern Alpha" and "Modern Beta" world types: the shape of the land is Alpha's or Beta's (the same hills
 * and cliffs as those types give for the seed), everything on and in it is the normal game's: all its biomes with
 * their trees, animals and structures, ravines, and large caverns and winding tunnels like newer versions have
 * (McplusCaverns) besides the normal caves.
 * <p>
 * The biomes come from 1.6.4's own layers without oceans and rivers (GenLayer), since here the land decides where the
 * sea is: deep water becomes ocean afterwards, and Beta's beach noise lays the beaches.
 */
public class McplusModernOldProvider extends ChunkProviderGenerate {
    /** Water this deep makes the biome ocean. */
    private static final int DEEP = 8;

    private final World world;
    private final McplusBetaChunkProvider shape;
    private final McplusCaverns caverns;
    private final McplusMushroomIsles isles;
    private final double[] isle = new double[2];
    private double[] sand;
    private final int[] ground = new int[256];
    private final Map<Long, Boolean> dry = new HashMap<Long, Boolean>();

    public McplusModernOldProvider(World world, long seed, boolean mapFeatures, boolean alpha) {
        super(world, seed, mapFeatures);
        this.world = world;
        this.shape = new McplusBetaChunkProvider(world, seed, false, alpha);
        this.caverns = new McplusCaverns(seed);
        this.isles = new McplusMushroomIsles(world, seed, alpha);
        this.shape.mcplusIsles = this.isles;
        this.mcplusKeepOffWater((cx, cz) -> this.mostlyLand(cx, cz));
    }

    @Override
    public void generateTerrain(int cx, int cz, byte[] blocks) {
        this.shape.mcplusShape(cx, cz, blocks, this.mcplusSea());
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
                } else if (y >= sea - 4 && y <= sea + 1 && this.sand[z + x * 16] > 0.0 && b != BiomeGenBase.swampland && b != BiomeGenBase.mushroomIsland) {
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

    @Override
    protected void mcplusCaves(int cx, int cz, byte[] blocks) {
        for (int i = 0; i < 256; i++) {
            int at = i * 128;
            int y = 127;
            while (y > 0 && (blocks[at + y] == 0 || blocks[at + y] == Block.waterStill.blockID || blocks[at + y] == Block.ice.blockID)) {
                y--;
            }
            this.ground[i] = y;
        }
        this.caverns.carve(cx, cz, blocks, this.ground);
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

    @Override
    public String makeString() {
        return "ModernOldLevelSource";
    }
}
