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

    /** The land of the world on screen that was made with another type (it keeps the normal colours), or null. */
    private static volatile McplusBlend before;

    private static McplusBlend serverBlend() {
        net.minecraft.server.MinecraftServer s = net.minecraft.server.MinecraftServer.getServer();
        return s == null || s.worldServers == null || s.worldServers.length == 0 ? null : McplusBlend.of(s.worldServers[0]);
    }

    private static int mode(Minecraft mc) {
        Object world = mc == null ? null : mc.theWorld;
        if (world != modeFor) {
            int m = 0;
            McplusBetaChunkManager server = betaWorld();
            if (world != null && mc.theWorld.getWorldInfo().getTerrainType().mcplusTerrain() == WorldType.MCPLUS_ALPHA && mc.theWorld.provider.dimensionId == 0) {
                m = 1;
            } else if (world != null && server != null) {
                // our own copy of the climate: the server's is locked while it makes chunks, and chunk drawing waited for it
                if (colourClimate == null || colourClimate.betaSeed != server.betaSeed || colourClimate.betaDiverse != server.betaDiverse) {
                    colourClimate = new McplusBetaChunkManager(server.betaSeed, server.betaDiverse);
                    climate.clear();
                    coloursChanged();
                }
                m = 2;
            }
            McplusBlend b = server == null && m != 1 ? null : serverBlend();
            before = b != null && b.sameTerrain(mc.theWorld.getWorldInfo().getTerrainType()) ? null : b;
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
        McplusBlend b4 = before;
        if (m != 0 && b4 != null && b4.isOld(x >> 4, z >> 4)) {
            return -1;
        }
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
        int r = McplusBiomeBlend.radius();
        if (r > 0) {
            return blended(x, z, type, r);
        }
        float[] c = climateOf(x >> 4, z >> 4);
        int i = (x & 15) + (z & 15) * 16;
        return colour(type, clamp(c[i]), clamp(c[256 + i]));
    }

    /** With Beta colours: what grass, leaves and vines in someone's hand would look like placed where they stand; else -1. */
    static int held(EntityLivingBase e, ItemStack s) {
        int id = s.itemID, meta = s.getItemDamage(), type;
        if (id == Block.grass.blockID && !McplusPackTint.grass || id == Block.tallGrass.blockID && meta != 0 && !McplusPackTint.plainTallGrass(meta)) {
            type = McplusBiomeBlend.GRASS;
        } else if (id == Block.leaves.blockID && (meta & 3) % 3 == 0 && !McplusPackTint.plainLeaves(meta) || id == Block.vine.blockID) { // (pine and birch are the same everywhere)
            type = McplusBiomeBlend.FOLIAGE;
        } else {
            return -1;
        }
        if (e.worldObj == null) {
            return -1;
        }
        int x = MathHelper.floor_double(e.posX), z = MathHelper.floor_double(e.posZ);
        if (!McplusOptions.betaColours && at(e.worldObj, x, z, type) == -1) {
            return -1;
        }
        int c = McplusBiomeBlend.color(e.worldObj, x, z, type);
        return id == Block.vine.blockID ? McplusPackTint.vineColour(c) : c;
    }

    /** Biome Blend's colours per chunk: grass at 0, leaves at 1. Thrown away when the size or the colour maps change. */
    @SuppressWarnings("unchecked")
    private static final ConcurrentHashMap<Long, int[]>[] blurred = new ConcurrentHashMap[] {new ConcurrentHashMap<Long, int[]>(), new ConcurrentHashMap<Long, int[]>()};
    private static volatile int blurredRadius = -1;

    static void coloursChanged() {
        blurred[0].clear();
        blurred[1].clear();
    }

    /** The average over the blend's square, for a whole chunk at once (rows, then columns). */
    private static int blended(int x, int z, int type, int r) {
        if (r != blurredRadius) {
            coloursChanged();
            blurredRadius = r;
        }
        int cx = x >> 4, cz = z >> 4;
        long key = (long) cx << 32 | cz & 0xFFFFFFFFL;
        int[] out = blurred[type].get(key);
        if (out == null) {
            int full = 16 + 2 * r, d = 2 * r + 1;
            int[] raw = new int[full * full];
            for (int k = 0; k < full; k++) {
                int bz = cz * 16 - r + k;
                for (int i = 0; i < full; i++) {
                    int bx = cx * 16 - r + i;
                    float[] c = climateOf(bx >> 4, bz >> 4);
                    int n = (bx & 15) + (bz & 15) * 16;
                    raw[k * full + i] = colour(type, clamp(c[n]), clamp(c[256 + n]));
                }
            }
            out = new int[256];
            for (int shift = 0; shift < 24; shift += 8) {
                int[] rows = new int[full * 16];
                for (int k = 0; k < full; k++) {
                    for (int i = 0; i < 16; i++) {
                        int s = 0;
                        for (int n = 0; n < d; n++) {
                            s += raw[k * full + i + n] >> shift & 255;
                        }
                        rows[k * 16 + i] = s;
                    }
                }
                for (int k = 0; k < 16; k++) {
                    for (int i = 0; i < 16; i++) {
                        int s = 0;
                        for (int n = 0; n < d; n++) {
                            s += rows[(k + n) * 16 + i];
                        }
                        out[k * 16 + i] |= s / (d * d) << shift;
                    }
                }
            }
            if (blurred[type].size() > 8192) {
                blurred[type].clear();
            }
            blurred[type].put(key, out);
        }
        return out[(z & 15) * 16 + (x & 15)];
    }

    private static float[] climateOf(int cx, int cz) {
        long key = (long) cx << 32 | cz & 0xFFFFFFFFL;
        float[] c = climate.get(key);
        if (c == null) {
            if (climate.size() > 4096) {
                climate.clear();
            }
            float[] t = colourClimate.getTemperatures(null, cx * 16, cz * 16, 16, 16);
            float[] r = colourClimate.getRainfall(null, cx * 16, cz * 16, 16, 16);
            c = new float[512];
            System.arraycopy(t, 0, c, 0, 256);
            System.arraycopy(r, 0, c, 256, 256);
            climate.put(key, c);
        }
        return c;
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
        if (b == BiomeGenBase.extremeHills || b == BiomeGenBase.extremeHillsEdge) {
            t = 0.7F; // their own cold, dry climate gave a dull grey-green: as green as between plains and forest
            r = 0.6F;
        }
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
