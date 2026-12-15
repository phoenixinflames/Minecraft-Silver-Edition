package net.minecraft.src;

/**
 * mcplus: stairs and slabs take the brightest light next to them (they hold none of their own). Vanilla took it
 * from above and all four sides, so steps built over a lit hollow showed the hollow's light through their closed
 * back half. Only the sides they're open to count: not a stair's back (nor the top of an upside-down stair, whose
 * open side is below), not the top of a top slab (its open side is below too).
 */
final class McplusNeighbourLight {
    static final int UP = 1, PX = 2, NX = 4, PZ = 8, NZ = 16, DOWN = 32;
    private static final int VANILLA = UP | PX | NX | PZ | NZ;

    private McplusNeighbourLight() {}

    /** Which neighbours a block's light comes from. */
    static int sides(int id, int meta) {
        Block b = id > 0 && id < Block.blocksList.length ? Block.blocksList[id] : null;
        if (b instanceof BlockStairs) {
            int back = (meta & 3) == 0 ? PX : (meta & 3) == 1 ? NX : (meta & 3) == 2 ? PZ : NZ;
            return (meta & 4) != 0 ? (VANILLA & ~UP & ~back) | DOWN : VANILLA & ~back;
        }
        if (b instanceof BlockHalfSlab && !b.isOpaqueCube() && (meta & 8) != 0) {
            return (VANILLA & ~UP) | DOWN;
        }
        return VANILLA;
    }
}
