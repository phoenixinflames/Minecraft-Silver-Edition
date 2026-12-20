package net.minecraft.src;

/**
 * mcplus: the extra world types. "Beta 1.7.3" (McplusBetaChunkProvider) and Legacy Console style limited islands:
 * Tiny 256, Extra Small 512, Small 1024, Medium 3072 and Large 5120 blocks wide, centred on 0,0, for any kind of terrain
 * (World Size in Create World). All of them can be finished: a stronghold with its End portal room and a Nether fortress
 * always lie inside the wall. Normal 1.6.4 terrain sinks into ocean at the
 * edge (density falloff over the last 32 blocks, as in Moderner Beta's Legacy Console presets) and the biomes outside
 * are ocean. An invisible wall stops anything inside from crossing the edge (the Nether's edge is 8 times smaller).
 * Vanilla clients see these worlds as Default; the server still keeps them inside.
 */
public final class McplusWorldTypes {
    private McplusWorldTypes() {}

    static final String[] SIZE_NAMES = {"Infinite", "Mini", "Tiny", "Small", "Medium", "Large"}; // "Mini" (256) is no longer offered; old worlds keep it;
    private static final int[] HALF = {0, 128, 256, 512, 1536, 2560};

    /** A size's name with its width in blocks. */
    static String sizeText(int size) {
        return size == 0 ? "Infinite" : SIZE_NAMES[size] + " (" + HALF[size] * 2 + ")";
    }

    /** Half the island width in blocks (0 for unlimited worlds). */
    public static int islandHalf(WorldType t) {
        return t == null ? 0 : HALF[t.mcplusSize()];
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

    /** True for the Nether of the two smallest sizes: an island of netherrack ringed by a lava sea (see ChunkProviderHell). */
    public static boolean netherIsland(World w) {
        return w != null && w.provider != null && w.provider.dimensionId == -1 && w.getWorldInfo() != null && w.getWorldInfo().getTerrainType().mcplusSize() >= 1
            && w.getWorldInfo().getTerrainType().mcplusSize() <= 2;
    }

    /** How far from the middle the Nether island's land is complete: beyond this it slopes away into the lava over about 24 blocks (a wandering edge, +-8). */
    public static int netherIslandLand(World w) {
        return Math.max(16, borderHalf(w) - 40);
    }

    /** Biome zoom for the island types: small islands get smaller biomes, like on console. */
    public static int biomeZoom(WorldType t, int normal) {
        int size = t == null ? 0 : t.mcplusSize();
        return size == 1 || size == 2 ? normal - 2 : size == 3 || size == 4 ? normal - 1 : normal;
    }

    /** Smooth value noise, 0 to 1, with features about `scale` blocks across. */
    static double valueNoise(long seed, double x, double z, double scale, int salt) {
        x /= scale;
        z /= scale;
        int x0 = (int) Math.floor(x), z0 = (int) Math.floor(z);
        double fx = x - x0, fz = z - z0;
        fx = fx * fx * (3.0 - 2.0 * fx);
        fz = fz * fz * (3.0 - 2.0 * fz);
        double a = lattice(seed, x0, z0, salt), b = lattice(seed, x0 + 1, z0, salt), c = lattice(seed, x0, z0 + 1, salt), d = lattice(seed, x0 + 1, z0 + 1, salt);
        double top = a + (b - a) * fx, bottom = c + (d - c) * fx;
        return top + (bottom - top) * fz;
    }

    /** The same in three directions (give it the place already divided by the size of the features). */
    static double valueNoise3(long seed, double x, double y, double z, int salt) {
        int x0 = MathHelper.floor_double(x), y0 = MathHelper.floor_double(y), z0 = MathHelper.floor_double(z);
        double fx = x - x0, fy = y - y0, fz = z - z0;
        fx = fx * fx * (3.0 - 2.0 * fx);
        fy = fy * fy * (3.0 - 2.0 * fy);
        fz = fz * fz * (3.0 - 2.0 * fz);
        double low = 0.0;
        for (int i = 0; i < 2; i++) {
            int s = salt + (y0 + i) * 1009;
            double a = lattice(seed, x0, z0, s), b = lattice(seed, x0 + 1, z0, s), c = lattice(seed, x0, z0 + 1, s), d = lattice(seed, x0 + 1, z0 + 1, s);
            double top = a + (b - a) * fx, bottom = c + (d - c) * fx, v = top + (bottom - top) * fz;
            low = i == 0 ? v : low + (v - low) * fy;
        }
        return low;
    }

    private static double lattice(long seed, int x, int z, int salt) {
        long h = seed * 0x9E3779B97F4A7C15L + x * 0xC2B2AE3D27D4EB4FL + z * 0x165667B19E3779F9L + salt * 0x27D4EB2F165667C5L;
        h ^= h >>> 29;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 32;
        return (h & 0xFFFFFF) / (double) 0x1000000;
    }

    /**
     * Blocks of land between this spot and the coast of the island (negative at sea). The island is a rounded square
     * with a wandering coastline, not the wall's square: the wall is only where you can't swim further.
     */
    public static double landDepth(int half, long seed, int x, int z) {
        double ax = Math.abs(x) / (double) half, az = Math.abs(z) / (double) half;
        double r = Math.pow(ax * ax * ax * Math.sqrt(ax) + az * az * az * Math.sqrt(az), 1.0 / 3.5);
        double n = (valueNoise(seed, x, z, half / 2.5, 11) * 0.6 + valueNoise(seed, x, z, half / 8.0, 12) * 0.3 + valueNoise(seed, x, z, half / 24.0, 13) * 0.1 - 0.5) * 2.0;
        return (0.92 - r) * half + n * half * 0.12;
    }

    /** How much terrain density to take away at a block position (sinks the land into ocean at the coast). */
    public static double falloff(int half, long seed, int x, int z) {
        double d = landDepth(half, seed, x, z);
        if (d >= 32.0) {
            return 0.0;
        }
        return Math.min(128.0, (32.0 - d) * 4.0) * (1.0 - farLand(half, seed, x, z));
    }

    /**
     * Far outside the wall (from 96 blocks on) there are islands with the generator's own hills, so the horizon isn't empty:
     * 0 = open sea, 1 = the land as it would be anyway.
     */
    private static double farLand(int half, long seed, int x, int z) {
        double out = Math.max(Math.abs(x), Math.abs(z)) - half - 96;
        if (out <= 0.0) {
            return 0.0;
        }
        double n = valueNoise(seed, x, z, 150.0, 31) * 0.75 + valueNoise(seed, x, z, 40.0, 32) * 0.25;
        double t = Math.max(0.0, Math.min(1.0, (n - 0.62) / 0.14)) * Math.min(1.0, out / 48.0);
        return t * t * (3.0 - 2.0 * t);
    }

    /**
     * How high the ground may reach round a size world: 256 on the island, under the sea beyond its coast. (falloff
     * alone left wide flat land just above the water there, right up to the wall: you couldn't see where the world ends.)
     */
    public static double seaFloor(int half, long seed, int x, int z) {
        double d = landDepth(half, seed, x, z);
        if (d >= 12.0) {
            return 256.0;
        }
        double far = farLand(half, seed, x, z);
        double floor = 38.0 + valueNoise(seed, x, z, 34.0, 33) * 12.0 + valueNoise(seed, x, z, 11.0, 34) * 4.0;
        // down from the beach: 12 blocks inside the coast the land is free, at the coast it is at the water
        double shore = d > 0.0 ? 62.0 + d * 5.0 : 62.0 + d * 0.9;
        return Math.max(floor, shore) + far * 90.0;
    }

    /** Whether ice still reaches this spot, so many blocks past the coast: whole at first, then floes, then none. */
    static boolean floe(long seed, int x, int z, double past) {
        double n = valueNoise(seed, x, z, 11.0, 41) * 0.6 + valueNoise(seed, x, z, 4.0, 42) * 0.4;
        return n > 0.18 + 0.72 * past / 56.0;
    }

    /** Sets quarter-resolution (shift 2) or block (shift 0) biome ids outside the island to ocean. */
    public static void oceanOutside(int half, long seed, int[] ids, int x, int z, int w, int d, int shift, McplusDiverse diverse) {
        if (half <= 0) {
            return;
        }
        int c = shift > 0 ? 1 << shift - 1 : 0;
        for (int k = 0; k < d; k++) {
            int bz = (z + k << shift) + c;
            boolean outZ = bz < -half || bz >= half;
            for (int i = 0; i < w; i++) {
                int bx = (x + i << shift) + c;
                double depth = landDepth(half, seed, bx, bz);
                if (outZ || bx < -half || bx >= half || depth < 0.0) {
                    // a cold coast's ice frays out over the sea instead of ending in a line
                    BiomeGenBase was = depth < 0.0 && depth > -56.0 ? BiomeGenBase.biomeList[ids[i + k * w]] : null;
                    ids[i + k * w] = was != null && was.getFloatTemperature() < 0.15F && (diverse != null ? diverse.floe(bx, bz, -depth, McplusDiverse.cold()) : floe(seed, bx, bz, -depth)) ? BiomeGenBase.frozenOcean.biomeID : BiomeGenBase.ocean.biomeID;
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
        if (e instanceof EntityPlayer) {
            // a soft wall: the nearer the edge, the slower you go towards it, and the last block pushes you gently back
            double soft = 3.0;
            double dist = move > 0.0 ? half - max : min + half;
            if (dist < soft) {
                move = move * Math.max(0.0, dist) / soft;
            }
            double lo = min + half, hi = half - max;
            if (lo < 1.0) {
                move += (1.0 - Math.max(0.0, lo)) * 0.03;
            }
            if (hi < 1.0) {
                move -= (1.0 - Math.max(0.0, hi)) * 0.03;
            }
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
        double lim = half - 0.2; // the body (0.3 either side) can reach half - 0.3 on its own: only really outside counts
        double x = Math.max(-lim, Math.min(lim, p.posX));
        double z = Math.max(-lim, Math.min(lim, p.posZ));
        if (x != p.posX || z != p.posZ) {
            // keeps the height (the "top block" in the Nether is above the roof): only lifted out of solid ground
            double ny = p.posY;
            int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
            for (int up = 0; up < 40 && ny < 120 && p.worldObj.isBlockNormalCube(bx, (int) Math.floor(ny), bz); up++) {
                ny += 1.0;
            }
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
        if (netherIsland(w)) {
            margin = Math.max(margin, half - netherIslandLand(w)); // arrivals stay on the island, not in the lava ring
        }
        int lim = Math.max(0, half - margin);
        return Math.max(-lim, Math.min(lim - 1, v));
    }
}
