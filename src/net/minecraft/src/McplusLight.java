package net.minecraft.src;

/**
 * mcplus lighting fix. While a chunk is generated and decorated (lakes, trees,
 * caves) its neighbours often do not exist yet, and vanilla silently skips the
 * light updates for those changes. That leaves pitch-black patches under
 * overhangs until a block nearby is changed. Once a chunk and everything
 * around it is generated, this queues one full sky-light gap check for it.
 */
public final class McplusLight {
    public static final boolean DISABLED = Boolean.getBoolean("mcplus.nolightfix");

    private static final java.util.Set<Long> resend = new java.util.LinkedHashSet<Long>();

    private McplusLight() {}

    /** Sends the relit chunks (and the neighbours the light spilled into) to the players again. */
    static void flush(WorldServer world) {
        if (resend.isEmpty()) {
            return;
        }
        for (long k : resend) {
            int cx = (int) (k >> 32);
            int cz = (int) k;
            if (world.getChunkProvider().chunkExists(cx, cz)) {
                world.getPlayerManager().mcplusResendChunk(cx, cz);
            }
        }
        resend.clear();
    }

    /** Returns true if a relight was queued for this chunk now. */
    static boolean needsRelight(WorldServer world, Chunk c) {
        if (DISABLED || c.mcplusLightFixed || !c.isTerrainPopulated) {
            return false;
        }
        int cx = c.xPosition;
        int cz = c.zPosition;
        // light updates need everything within 17 blocks, i.e. a 5x5 chunk area
        if (!world.doChunksNearChunkExist(cx * 16 + 8, 64, cz * 16 + 8, 32)) {
            return false;
        }
        // neighbours' decorations (lakes, trees) reach into this chunk: wait until they are placed
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (!world.getChunkFromChunkCoords(cx + dx, cz + dz).isTerrainPopulated) {
                    return false;
                }
            }
        }
        if (world.provider.hasNoSky) {
            // Nether and End: no sky light, but generation leaves the lava seas' block light out. Vanilla fixed
            // it with light checks spread over 25 s per chunk, on the server and again on every client (the
            // client's ran on the game thread and stuttered). Done here at once, so clients can skip theirs.
            c.mcplusFinishRelightChecks();
        } else {
            c.mcplusFlagAllGaps();
        }
        c.mcplusLightFixed = true;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                resend.add(((long) (cx + dx) << 32) | ((cz + dz) & 0xFFFFFFFFL));
            }
        }
        c.isModified = true;
        return true;
    }

    /** Self-test: blocks where the client is brighter / darker than the server, and a few examples. */
    static String compareWithServer(World client, World server, int bx, int bz, int radius) {
        int brighter = 0;
        int darker = 0;
        StringBuilder ex = new StringBuilder();
        for (int x = bx - radius; x < bx + radius; x++) {
            for (int z = bz - radius; z < bz + radius; z++) {
                if (!server.blockExists(x, 64, z)) {
                    continue;
                }
                int top = Math.max(client.getHeightValue(x, z), server.getHeightValue(x, z));
                for (int y = 1; y < Math.min(top + 2, 255); y++) {
                    int a = client.getSavedLightValue(EnumSkyBlock.Sky, x, y, z);
                    int b = server.getSavedLightValue(EnumSkyBlock.Sky, x, y, z);
                    if (a > b) {
                        if (brighter++ < 5) {
                            ex.append(" [").append(x).append(',').append(y).append(',').append(z).append(" c=").append(a).append(" s=").append(b)
                                .append(" id=").append(client.getBlockId(x, y, z)).append(" hC=").append(client.getHeightValue(x, z)).append(" hS=").append(server.getHeightValue(x, z)).append(']');
                        }
                    } else if (a < b) {
                        darker++;
                    }
                }
            }
        }
        return "client vs server sky light: brighter " + brighter + ", darker " + darker + ex;
    }

    /** Self-test: counts air blocks that are darker than light spreading from a neighbour allows. */
    static int countErrors(World world, int bx, int bz, int radius) {
        int errors = 0;
        for (int x = bx - radius; x < bx + radius; x++) {
            for (int z = bz - radius; z < bz + radius; z++) {
                int top = world.getHeightValue(x, z);
                for (int y = 1; y < Math.min(top + 1, 255); y++) {
                    if (world.getBlockId(x, y, z) != 0) {
                        continue;
                    }
                    int sky = world.getSavedLightValue(EnumSkyBlock.Sky, x, y, z);
                    int max = Math.max(Math.max(world.getSavedLightValue(EnumSkyBlock.Sky, x + 1, y, z), world.getSavedLightValue(EnumSkyBlock.Sky, x - 1, y, z)),
                        Math.max(world.getSavedLightValue(EnumSkyBlock.Sky, x, y, z + 1), world.getSavedLightValue(EnumSkyBlock.Sky, x, y, z - 1)));
                    max = Math.max(max, world.getSavedLightValue(EnumSkyBlock.Sky, x, y + 1, z));
                    if (sky < max - 1) {
                        errors++;
                        if (errors <= 12 && world.isRemote) {
                            World sw = net.minecraft.server.MinecraftServer.getServer().worldServers[0];
                            System.out.println("[lighterr] " + x + "," + y + "," + z + " client=" + sky + " server=" + sw.getSavedLightValue(EnumSkyBlock.Sky, x, y, z)
                                + " maxN=" + max + " chunk " + (x >> 4) + "," + (z >> 4) + " local " + (x & 15) + "," + (z & 15) + " h=" + top + " serverH=" + sw.getHeightValue(x, z));
                        }
                    }
                }
            }
        }
        return errors;
    }
}
