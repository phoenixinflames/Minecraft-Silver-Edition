package net.minecraft.src;

import java.util.ArrayList;
import java.util.function.BooleanSupplier;

/**
 * mcplus: big oak and huge jungle trees sometimes grow a few leaves cut off from the rest of the tree (random
 * gaps at the edge of a leaf cluster). Nothing holds those up, so in vanilla they decay as soon as anything
 * near them changes. They're removed as the tree grows instead, so the tree doesn't shed leaves later.
 */
final class McplusTrees {
    private McplusTrees() {}

    static boolean grow(WorldGenerator g, World w, BooleanSupplier grow) {
        g.mcplusLeaves = new ArrayList<int[]>();
        try {
            boolean ok = grow.getAsBoolean();
            if (ok) {
                for (int[] p : g.mcplusLeaves) {
                    if (w.getBlockId(p[0], p[1], p[2]) == Block.leaves.blockID
                        && !BlockLeaves.mcplusSupported(w, p[0], p[1], p[2], BlockLeaves.MCPLUS_RANGE, true)) {
                        w.setBlock(p[0], p[1], p[2], 0, 0, 2);
                    }
                }
            }
            return ok;
        } finally {
            g.mcplusLeaves = null;
        }
    }
}
