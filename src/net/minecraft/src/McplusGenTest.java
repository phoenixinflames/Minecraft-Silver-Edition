package net.minecraft.src;

import java.util.zip.CRC32;

/**
 * mcplus self-test: generates the same chunks with the vanilla code paths and with ours (on fresh
 * generators, far from the player, without adding them to the world) and checks every block id and
 * metadata value matches. Also times both. Server thread only (world generation shares caches).
 */
final class McplusGenTest {
    private McplusGenTest() {}

    static String run(WorldServer w) {
        boolean saved = ChunkProviderGenerate.mcplusVanillaNoise;
        try {
            long seed = w.getSeed();
            boolean structures = w.getWorldInfo().isMapFeaturesEnabled();
            pass(w, seed, structures, 3000, 16); // warm up both
            ChunkProviderGenerate.mcplusVanillaNoise = true;
            pass(w, seed, structures, 3000, 16);
            long t0 = System.nanoTime();
            long vanilla = pass(w, seed, structures, 2000, 100);
            long t1 = System.nanoTime();
            ChunkProviderGenerate.mcplusVanillaNoise = false;
            long ours = pass(w, seed, structures, 2000, 100);
            long t2 = System.nanoTime();
            return (vanilla == ours ? "PASS (100 chunks identical)" : "FAIL (blocks differ from vanilla)")
                + String.format(java.util.Locale.ROOT, ", terrain %.2f ms/chunk vanilla, %.2f ms/chunk now", (t1 - t0) / 1e6 / 100, (t2 - t1) / 1e6 / 100);
        } catch (Throwable t) {
            return "FAIL " + t;
        } finally {
            ChunkProviderGenerate.mcplusVanillaNoise = saved;
        }
    }

    /**
     * Full chunk loading (generate, decorate, light) on fresh ground: alternates vanilla code paths and
     * ours over 12 areas of 10x10 chunks, so differences in terrain average out. Leaves them loaded.
     */
    static String loadBench(WorldServer w) {
        boolean savedNoise = ChunkProviderGenerate.mcplusVanillaNoise;
        long[] t = new long[2];
        int areas = Integer.getInteger("mcplus.loadareas", 13); // more for profiling
        try {
            for (int a = 0; a < areas; a++) {
                String mode = System.getProperty("mcplus.gencrc");
                boolean vanilla = mode != null ? mode.equals("vanilla") : (a & 1) == 1;
                ChunkProviderGenerate.mcplusVanillaNoise = vanilla;
                World.mcplusVanillaLight = vanilla;
                int x0 = -4000 - a * 12;
                long t0 = System.nanoTime();
                for (int x = 0; x < 10; x++) {
                    for (int z = 0; z < 10; z++) {
                        w.theChunkProviderServer.loadChunk(x0 + x, 4000 + z);
                    }
                }
                if (a > 0) { // area 0 warms up
                    t[vanilla ? 0 : 1] += System.nanoTime() - t0;
                }
            }
        } finally {
            ChunkProviderGenerate.mcplusVanillaNoise = savedNoise;
            World.mcplusVanillaLight = false;
        }
        String crc = "";
        if (System.getProperty("mcplus.gencrc") != null) {
            // -Dmcplus.gencrc=vanilla|ours: every area the same way, then a checksum of all their blocks
            CRC32 c = new CRC32();
            for (int a = 0; a < 13; a++) {
                for (int x = 0; x < 10; x++) {
                    for (int z = 0; z < 10; z++) {
                        hash(c, w.theChunkProviderServer.provideChunk(-4000 - a * 12 + x, 4000 + z), true);
                    }
                }
            }
            crc = ", blocks+light CRC " + Long.toHexString(c.getValue()) + " (" + System.getProperty("mcplus.gencrc") + ")";
        }
        int each = (areas - 1) / 2 * 100;
        return String.format(java.util.Locale.ROOT, "%.2f ms/chunk vanilla paths, %.2f ms/chunk now", t[0] / 1e6 / each, t[1] / 1e6 / each) + crc;
    }

    /** MC-10077: a portal frame with more obsidian beside it on the other axis still lights. */
    static String portalTest(WorldServer w) {
        int x0 = 3000;
        int y0 = 200;
        int z0 = 3000;
        int obs = Block.obsidian.blockID;
        try {
            for (int x = 0; x < 4; x++) {
                for (int y = 0; y < 5; y++) {
                    boolean edge = x == 0 || x == 3 || y == 0 || y == 4;
                    w.setBlock(x0 + x, y0 + y, z0, edge ? obs : 0, 0, 2);
                }
            }
            w.setBlock(x0 + 1, y0 + 1, z0 + 1, obs, 0, 2); // the extra obsidian vanilla tripped over
            boolean lit = Block.portal.tryToCreatePortal(w, x0 + 1, y0 + 1, z0) && w.getBlockId(x0 + 2, y0 + 3, z0) == Block.portal.blockID;
            return lit ? "PASS" : "FAIL (MC-10077 portal did not light)";
        } finally {
            for (int x = 0; x < 4; x++) {
                for (int y = 0; y < 5; y++) {
                    w.setBlock(x0 + x, y0 + y, z0, 0, 0, 2);
                }
            }
            w.setBlock(x0 + 1, y0 + 1, z0 + 1, 0, 0, 2);
        }
    }

    /**
     * Grows trees of every kind high in the sky and counts leaves that would decay if a neighbour changed:
     * with vanilla's 4-block reach and with ours. Fails if any of our trees would lose leaves.
     */
    static String leafTest(WorldServer w) {
        String[] names = {"oak", "big oak", "birch", "spruce", "pine", "jungle", "huge jungle", "jungle bush", "swamp"};
        java.util.Random rand = new java.util.Random(1L);
        StringBuilder out = new StringBuilder();
        boolean ok = true;
        int y0 = 180;
        for (int t = 0; t < names.length; t++) {
            int leaves = 0;
            int vanillaBad = 0;
            int bad = 0;
            int grown = 0;
            for (int n = 0; n < 8; n++) {
                int x0 = 3200 + n * 48;
                int z0 = 3200 + t * 48;
                while (!emptySky(w, x0, y0, z0)) {
                    x0 += 1000; // natural trees or hills there: count only our own tree
                }
                for (int x = -1; x <= 2; x++) {
                    for (int z = -1; z <= 2; z++) {
                        w.setBlock(x0 + x, y0 - 1, z0 + z, Block.grass.blockID, 0, 2);
                    }
                }
                WorldGenerator g;
                switch (t) {
                    case 0: g = new WorldGenTrees(false); break;
                    case 1: g = new WorldGenBigTree(false); break;
                    case 2: g = new WorldGenForest(false); break;
                    case 3: g = new WorldGenTaiga2(false); break;
                    case 4: g = new WorldGenTaiga1(); break;
                    case 5: g = new WorldGenTrees(false, 4 + rand.nextInt(7), 3, 3, true); break;
                    case 6: g = new WorldGenHugeTrees(false, 10 + rand.nextInt(20), 3, 3); break;
                    case 7: g = new WorldGenShrub(3, 0); break;
                    default: g = new WorldGenSwamp(); break;
                }
                if (g.generate(w, rand, x0, y0, z0)) {
                    grown++;
                }
                for (int x = -16; x <= 16; x++) {
                    for (int z = -16; z <= 16; z++) {
                        for (int y = -1; y < 48; y++) {
                            int id = w.getBlockId(x0 + x, y0 + y, z0 + z);
                            if (id == Block.leaves.blockID) {
                                leaves++;
                                if (!BlockLeaves.mcplusSupported(w, x0 + x, y0 + y, z0 + z, 4)) {
                                    vanillaBad++;
                                }
                                if (!BlockLeaves.mcplusSupported(w, x0 + x, y0 + y, z0 + z, BlockLeaves.MCPLUS_RANGE)) {
                                    bad++;
                                    if (Boolean.getBoolean("mcplus.debugleaves")) {
                                        int d = 8;
                                        while (d < 24 && !BlockLeaves.mcplusSupported(w, x0 + x, y0 + y, z0 + z, d)) {
                                            d++;
                                        }
                                        System.out.println("[leaves] " + names[t] + " unsupported leaf at " + x + "," + y + "," + z + " needs reach " + d);
                                    }
                                }
                            }
                        }
                    }
                }
                if (t == 1 && n == 0) {
                    // chop the tree down: every leaf must then decay (logs flag leaves 7 blocks around)
                    for (int x = -16; x <= 16; x++) {
                        for (int z = -16; z <= 16; z++) {
                            for (int y = -1; y < 48; y++) {
                                if (w.getBlockId(x0 + x, y0 + y, z0 + z) == Block.wood.blockID) {
                                    w.setBlock(x0 + x, y0 + y, z0 + z, 0, 0, 2);
                                }
                            }
                        }
                    }
                    int left = 0;
                    for (int round = 0; round < 20; round++) {
                        left = 0;
                        for (int x = -16; x <= 16; x++) {
                            for (int z = -16; z <= 16; z++) {
                                for (int y = -1; y < 48; y++) {
                                    if (w.getBlockId(x0 + x, y0 + y, z0 + z) == Block.leaves.blockID) {
                                        left++;
                                        Block.leaves.updateTick(w, x0 + x, y0 + y, z0 + z, rand);
                                    }
                                }
                            }
                        }
                    }
                    if (left > 0) {
                        ok = false;
                        out.append("chopped big oak kept ").append(left).append(" leaves, ");
                    }
                }
                for (int x = -16; x <= 16; x++) { // tidy up
                    for (int z = -16; z <= 16; z++) {
                        for (int y = -1; y < 48; y++) {
                            if (w.getBlockId(x0 + x, y0 + y, z0 + z) != 0) {
                                w.setBlock(x0 + x, y0 + y, z0 + z, 0, 0, 2);
                            }
                        }
                    }
                }
            }
            ok &= bad == 0 && grown > 0;
            out.append(t == 0 ? "" : ", ").append(names[t]).append(' ').append(grown).append(" trees ").append(vanillaBad)
                .append('/').append(leaves).append(" -> ").append(bad);
        }
        return (ok ? "PASS" : "FAIL") + " (leaves that would decay, vanilla -> ours: " + out + ")";
    }

    private static boolean emptySky(WorldServer w, int x0, int y0, int z0) {
        for (int x = -16; x <= 16; x++) {
            for (int z = -16; z <= 16; z++) {
                for (int y = -1; y < 48; y++) {
                    if (w.getBlockId(x0 + x, y0 + y, z0 + z) != 0) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    /** Generates count chunks (a 10-wide strip) starting at chunk (at, at); returns a checksum of their blocks. */
    private static long pass(WorldServer w, long seed, boolean structures, int at, int count) {
        ChunkProviderGenerate gen = new ChunkProviderGenerate(w, seed, structures);
        CRC32 crc = new CRC32();
        for (int i = 0; i < count; i++) {
            hash(crc, gen.provideChunk(at + i % 10, at + i / 10), false);
        }
        return crc.getValue();
    }

    private static void hash(CRC32 crc, Chunk c, boolean light) {
        for (ExtendedBlockStorage s : c.getBlockStorageArray()) {
            if (s == null) {
                crc.update(0);
                continue;
            }
            crc.update(s.getBlockLSBArray());
            if (s.getBlockMSBArray() != null) {
                crc.update(s.getBlockMSBArray().data);
            }
            crc.update(s.getMetadataArray().data);
            if (light) {
                crc.update(s.getBlocklightArray().data);
                if (s.getSkylightArray() != null) {
                    crc.update(s.getSkylightArray().data);
                }
            }
        }
    }
}
