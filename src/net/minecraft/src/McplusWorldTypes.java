package net.minecraft.src;

/**
 * mcplus: the extra world types. "Beta 1.7.3" (McplusBetaChunkProvider) and Legacy Console style limited islands:
 * Small 1024, Medium 3072 and Large 5120 blocks wide, centred on 0,0. Normal 1.6.4 terrain sinks into ocean at the
 * edge (density falloff over the last 32 blocks, as in Moderner Beta's Legacy Console presets) and the biomes outside
 * are ocean. An invisible wall stops anything inside from crossing the edge (the Nether's edge is 8 times smaller).
 * Vanilla clients see these worlds as Default; the server still keeps them inside.
 */
public final class McplusWorldTypes {
    private McplusWorldTypes() {}

    /** Half the island width in blocks (0 for unlimited worlds). */
    public static int islandHalf(WorldType t) {
        if (t == WorldType.MCPLUS_SMALL) {
            return 512;
        }
        if (t == WorldType.MCPLUS_MEDIUM) {
            return 1536;
        }
        if (t == WorldType.MCPLUS_LARGE) {
            return 2560;
        }
        return 0;
    }

    /** Half the width of the walled area in this world (0 = no wall). */
    public static int borderHalf(World w) {
        if (w == null || w.provider == null || w.getWorldInfo() == null) {
            return 0;
        }
        int half = islandHalf(w.getWorldInfo().getTerrainType());
        if (half == 0) {
            return 0;
        }
        int dim = w.provider.dimensionId;
        if (dim == 0) {
            return half;
        }
        if (dim == -1) {
            return Math.max(64, half / 8);
        }
        return 0;
    }

    /** Biome zoom for the island types: small islands get smaller biomes, like on console. */
    public static int biomeZoom(WorldType t, int normal) {
        if (t == WorldType.MCPLUS_SMALL || t == WorldType.MCPLUS_MEDIUM) {
            return normal - 1;
        }
        return normal;
    }

    /** How much terrain density to take away at a block position (sinks the land into ocean at the edge). */
    public static double falloff(int half, int x, int z) {
        int d = Math.min(half - Math.abs(x), half - Math.abs(z));
        if (d >= 32) {
            return 0.0;
        }
        return Math.min(128.0, (32 - d) * 4.0);
    }

    /** Sets quarter-resolution (shift 2) or block (shift 0) biome ids outside the island to ocean. */
    public static void oceanOutside(int half, int[] ids, int x, int z, int w, int d, int shift) {
        if (half <= 0) {
            return;
        }
        int c = shift > 0 ? 1 << shift - 1 : 0;
        for (int k = 0; k < d; k++) {
            int bz = (z + k << shift) + c;
            boolean outZ = bz < -half || bz >= half;
            for (int i = 0; i < w; i++) {
                int bx = (x + i << shift) + c;
                if (outZ || bx < -half || bx >= half) {
                    ids[i + k * w] = BiomeGenBase.ocean.biomeID;
                }
            }
        }
    }

    /** Limits a move so an entity inside the wall stays inside. Returns the allowed dx (axis 0) or dz (axis 2). */
    public static double clampMove(Entity e, double move, int axis) {
        int half = borderHalf(e.worldObj);
        if (half == 0 || move == 0.0) {
            return move;
        }
        AxisAlignedBB b = e.boundingBox;
        double min = axis == 0 ? b.minX : b.minZ;
        double max = axis == 0 ? b.maxX : b.maxZ;
        if (min < -half || max > half) {
            return move; // already outside (e.g. an old world): let it move
        }
        if (move > 0.0 && max + move > half) {
            return Math.max(0.0, half - max);
        }
        if (move < 0.0 && min + move < -half) {
            return Math.min(0.0, -half - min);
        }
        return move;
    }

    /** Brings a player that ended up outside (ender pearl, /tp) back in. Server side, every tick. */
    public static void keepInside(EntityPlayerMP p) {
        int half = borderHalf(p.worldObj);
        if (half == 0) {
            return;
        }
        double lim = half - 0.5;
        double x = Math.max(-lim, Math.min(lim, p.posX));
        double z = Math.max(-lim, Math.min(lim, p.posZ));
        if (x != p.posX || z != p.posZ) {
            int y = p.worldObj.getTopSolidOrLiquidBlock((int) Math.floor(x), (int) Math.floor(z));
            double ny = Math.max(p.posY, y);
            if (p.ridingEntity != null) {
                p.mountEntity(null);
            }
            p.playerNetServerHandler.setPlayerLocation(x, ny, z, p.rotationYaw, p.rotationPitch);
        }
    }

    /** Clamps a block coordinate into the walled area (spawn search, portals). */
    public static int clampInside(World w, int v, int margin) {
        int half = borderHalf(w);
        if (half == 0) {
            return v;
        }
        int lim = Math.max(0, half - margin);
        return Math.max(-lim, Math.min(lim - 1, v));
    }
}
