package net.minecraft.src;

/**
 * mcplus: self-tests of light in new land (it is made by McplusLightMaker).
 */
public final class McplusLight {
    public static final boolean DISABLED = Boolean.getBoolean("mcplus.nolightfix");

    private McplusLight() {}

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
