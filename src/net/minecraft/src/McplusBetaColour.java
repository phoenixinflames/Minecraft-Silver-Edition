package net.minecraft.src;

import java.util.concurrent.ConcurrentHashMap;

/**
 * mcplus: Beta grass and leaf colours.
 * <ul>
 * <li>Beta 1.7.3 world type (single player / LAN host): always Beta's own warmth and wetness at each block, from the
 * world's Beta climate (McplusBetaChunkManager), looked up in the colour maps the way Beta did.</li>
 * <li>Other worlds with Beta Grass Colours (Misc Settings): each biome gets Beta's rich green; only snowy biomes keep
 * their dim colour and only deserts their brown (Biome Blend then shades the grass next to them).</li>
 * </ul>
 */
final class McplusBetaColour {
    private McplusBetaColour() {}

    /** The Beta climate of the world played here, or null when it isn't a Beta world (or isn't hosted here). */
    static McplusBetaChunkManager betaWorld() {
        net.minecraft.server.MinecraftServer s = net.minecraft.server.MinecraftServer.getServer();
        if (s != null && s.worldServers != null && s.worldServers.length > 0 && s.worldServers[0] != null
            && s.worldServers[0].getWorldChunkManager() instanceof McplusBetaChunkManager) {
            return (McplusBetaChunkManager) s.worldServers[0].getWorldChunkManager();
        }
        return null;
    }

    /** Warmth then wetness per 16x16 column (256 of each), worked out once: the climate is slow. */
    private static final ConcurrentHashMap<Long, float[]> climate = new ConcurrentHashMap<Long, float[]>();
    /** What the world on screen is, worked out once per world: 0 other, 1 Alpha, 2 Beta (with our climate copy). */
    private static volatile Object modeFor;
    private static volatile int mode;
    private static volatile McplusBetaChunkManager colourClimate;

    private static int mode(Minecraft mc) {
        Object world = mc == null ? null : mc.theWorld;
        if (world != modeFor) {
            int m = 0;
            McplusBetaChunkManager server = betaWorld();
            if (world != null && mc.theWorld.getWorldInfo().getTerrainType() == WorldType.MCPLUS_ALPHA && mc.theWorld.provider.dimensionId == 0) {
                m = 1;
            } else if (world != null && server != null) {
                // our own copy of the climate: the server's is locked while it makes chunks, and chunk drawing waited for it
                if (colourClimate == null || colourClimate.mcplusSeed != server.mcplusSeed) {
                    colourClimate = new McplusBetaChunkManager(server.mcplusSeed);
                    climate.clear();
                }
                m = 2;
            }
            mode = m;
            modeFor = world;
        }
        return mode;
    }

    /** The colour at this block in an Alpha or Beta world, or -1 (other worlds, Nether, End, water). */
    static int at(IBlockAccess w, int x, int z, int type) {
        if (type == McplusBiomeBlend.WATER) {
            return -1;
        }
        int m = mode(Minecraft.getMinecraft());
        if (m == 1) {
            return colour(type, 0.95, 0.8); // Alpha 1.1.2: one fresh green everywhere, as Alpha had no biome colours
        }
        if (m != 2) {
            return -1;
        }
        BiomeGenBase b = w.getBiomeGenForCoords(x, z);
        if (b == BiomeGenBase.hell || b == BiomeGenBase.sky) {
            return -1;
        }
        long key = (long) (x >> 4) << 32 | (z >> 4) & 0xFFFFFFFFL;
        float[] c = climate.get(key);
        if (c == null) {
            if (climate.size() > 4096) {
                climate.clear();
            }
            float[] t = colourClimate.getTemperatures(null, x & ~15, z & ~15, 16, 16);
            float[] r = colourClimate.getRainfall(null, x & ~15, z & ~15, 16, 16);
            c = new float[512];
            System.arraycopy(t, 0, c, 0, 256);
            System.arraycopy(r, 0, c, 256, 256);
            climate.put(key, c);
        }
        int i = (x & 15) + (z & 15) * 16;
        return colour(type, clamp(c[i]), clamp(c[256 + i]));
    }

    private static int colour(int type, double temp, double wet) {
        return type == McplusBiomeBlend.GRASS ? ColorizerGrass.getGrassColor(temp, wet) : ColorizerFoliage.getFoliageColor(temp, wet);
    }

    /** Beta Grass Colours in other worlds: a biome's colour (vanilla's for deserts, Nether and End; swamps like forests). */
    static int biome(BiomeGenBase b, int type, int vanilla) {
        if (b == null || b == BiomeGenBase.hell || b == BiomeGenBase.sky) {
            return vanilla;
        }
        if (b == BiomeGenBase.swampland) {
            // swamps: a forest's normal colour instead of the murky one
            return type == McplusBiomeBlend.GRASS ? BiomeGenBase.forest.getBiomeGrassColor() : BiomeGenBase.forest.getBiomeFoliageColor();
        }
        float t = b.temperature, r = b.rainfall;
        if (r < 0.1F && t > 1.0F) {
            return vanilla; // deserts: brown
        }
        // Beta's grass sat in the warm, wet part of the colour map: the biome's warmth and wetness squeezed into it, so
        // biomes still differ (jungle deepest, plains and hills lighter) and snowy ones are a duller green, not grey
        double temp = 0.68 + 0.32 * Math.min(1.0, t);
        double wet = 0.4 + 0.58 * Math.min(1.0, r);
        return colour(type, temp, wet);
    }

    private static double clamp(double v) {
        return v < 0 ? 0 : v > 1 ? 1 : v;
    }
}
