package net.minecraft.src;

/** mcplus: Better Grass, Better Snow and Natural Textures (Quality settings). */
public final class McplusBetterGrass {
    private static final int[] DX = {0, 0, 0, 0, -1, 1};
    private static final int[] DZ = {0, 0, -1, 1, 0, 0};

    private McplusBetterGrass() {}

    /** Should this grass block side be drawn fully grassy? */
    public static boolean on(IBlockAccess w, int x, int y, int z, int side) {
        if (McplusOptions.betterGrass == 0 || w == null) {
            return false;
        }
        if (McplusOptions.betterGrass == 1) {
            return true;
        }
        // fancy: only where the grass carries on down the slope next to this side
        return w.getBlockId(x + DX[side], y - 1, z + DZ[side]) == Block.grass.blockID;
    }

    /** Overlay drawn (with the grass colour) over a grass block side. */
    public static Icon overlay(IBlockAccess w, int x, int y, int z, int side) {
        return on(w, x, y, z, side) ? Block.grass.getIcon(1, 0) : BlockGrass.getIconSideOverlay();
    }

    public static boolean natural(int id) {
        return McplusOptions.naturalTextures && (id == Block.grass.blockID || id == Block.dirt.blockID || id == Block.sand.blockID
            || id == Block.gravel.blockID || id == Block.stone.blockID || id == Block.blockSnow.blockID || id == Block.netherrack.blockID
            || id == Block.slowSand.blockID || id == Block.blockClay.blockID || id == Block.mycelium.blockID);
    }

    /** 0..3, stable per block position. */
    public static int rotation(int x, int y, int z) {
        long h = x * 3129871L ^ z * 116129781L ^ y;
        h = h * h * 42317861L + h * 11L;
        return (int) (h >> 16 & 3);
    }
}
