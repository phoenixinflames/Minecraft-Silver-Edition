package net.minecraft.src;

import java.util.List;
import java.util.Random;

/** mcplus: the Skyblock world type: nothing but a small island with a tree and a chest, and a little desert further out. The Nether is the normal one. */
final class McplusSkyblock implements IChunkProvider {
    /** The grass's height; the player stands at 0,0 on it. */
    static final int GROUND = 64;
    private final World world;

    McplusSkyblock(World w) {
        this.world = w;
    }

    static boolean is(World w) {
        return w.getWorldInfo().getTerrainType() == WorldType.MCPLUS_SKYBLOCK && w.provider.dimensionId == 0;
    }

    @Override
    public Chunk provideChunk(int x, int z) {
        Chunk c = new Chunk(this.world, new byte[32768], x, z);
        java.util.Arrays.fill(c.getBiomeArray(), (byte) BiomeGenBase.plains.biomeID);
        c.generateSkylightMap();
        return c;
    }

    @Override
    public Chunk loadChunk(int x, int z) {
        return this.provideChunk(x, z);
    }

    /** (A chunk's part is 8 to 23 blocks in, where all the land round it is there.) */
    @Override
    public void populate(IChunkProvider p, int cx, int cz) {
        if (cx == -1 && cz == -1) {
            // an L three blocks thick
            for (int x = -1; x <= 4; x++) {
                for (int z = -1; z <= 4; z++) {
                    if (x < 2 || z < 2) {
                        this.world.setBlock(x, GROUND - 2, z, Block.dirt.blockID, 0, 2);
                        this.world.setBlock(x, GROUND - 1, z, Block.dirt.blockID, 0, 2);
                        this.world.setBlock(x, GROUND, z, Block.grass.blockID, 0, 2);
                    }
                }
            }
            this.world.setBlock(0, GROUND - 2, 0, Block.bedrock.blockID, 0, 2);
            Random r = new Random(this.world.getSeed());
            for (int i = 0; i < 20 && !new WorldGenTrees(true).generate(this.world, r, 4, GROUND + 1, 0); i++) {
            }
            this.chest(0, GROUND + 1, 4, new ItemStack(Block.ice, 2), new ItemStack(Item.bucketLava), new ItemStack(Item.melon), new ItemStack(Item.pumpkinSeeds),
                new ItemStack(Item.reed), new ItemStack(Block.mushroomRed), new ItemStack(Block.mushroomBrown), new ItemStack(Item.dyePowder, 4, 15), new ItemStack(Item.bread, 4));
        } else if (cx == 3 && cz == -1) {
            for (int x = 60; x <= 62; x++) {
                for (int z = -1; z <= 1; z++) {
                    this.world.setBlock(x, GROUND - 2, z, Block.sandStone.blockID, 0, 2);
                    this.world.setBlock(x, GROUND - 1, z, Block.sand.blockID, 0, 2);
                    this.world.setBlock(x, GROUND, z, Block.sand.blockID, 0, 2);
                }
            }
            this.world.setBlock(62, GROUND + 1, 1, Block.cactus.blockID, 0, 2);
            this.chest(61, GROUND + 1, 0, new ItemStack(Block.obsidian, 10), new ItemStack(Item.carrot), new ItemStack(Item.potato), new ItemStack(Block.sapling, 1, 2), new ItemStack(Item.seeds, 3));
        }
    }

    private void chest(int x, int y, int z, ItemStack... in) {
        this.world.setBlock(x, y, z, Block.chest.blockID, 3, 2);
        TileEntity t = this.world.getBlockTileEntity(x, y, z);
        for (int i = 0; i < in.length && t instanceof TileEntityChest; i++) {
            ((TileEntityChest) t).setInventorySlotContents(i, in[i]);
        }
    }

    @Override
    public List getPossibleCreatures(EnumCreatureType t, int x, int y, int z) {
        BiomeGenBase b = this.world.getBiomeGenForCoords(x, z);
        return b == null ? null : b.getSpawnableList(t);
    }

    @Override
    public boolean chunkExists(int x, int z) {
        return true;
    }

    @Override
    public boolean saveChunks(boolean all, IProgressUpdate p) {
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
        return "Skyblock";
    }

    @Override
    public ChunkPosition findClosestStructure(World w, String name, int x, int y, int z) {
        return null;
    }

    @Override
    public int getLoadedChunkCount() {
        return 0;
    }

    @Override
    public void recreateStructures(int x, int z) {
    }

    @Override
    public void saveExtraData() {
    }
}
