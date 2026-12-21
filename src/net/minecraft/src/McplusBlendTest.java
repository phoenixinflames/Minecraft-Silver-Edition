package net.minecraft.src;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Self-test (.typechange): worlds made with one type and changed to another (Edit World), and how well the land meets; maps
 * go to screenshots/blend. -Dmcplus.autotest.cases=default:0+beta173:0,betaModern:0 (terrain:size; without + the world
 * is only made and looked at).
 */
final class McplusBlendTest {
    private static final String[] CASES = System.getProperty("mcplus.autotest.cases", "default:0+beta173:0").split(",");
    private static final int R = 20; // chunks round the middle that are made
    private static int at, step;
    private static long since;
    private static volatile boolean done;
    private static String name;
    private static int[] look;
    private static int gui;
    private static long guiAt;

    private McplusBlendTest() {}

    private static WorldType type(String s) {
        String[] p = s.split(":");
        return WorldType.mcplusOf(WorldType.parseWorldType(p[0]), Integer.parseInt(p[1]));
    }

    private static void next() {
        step++;
        since = System.currentTimeMillis();
    }

    private static void leave(Minecraft mc) {
        mc.theWorld.sendQuittingDisconnectingPacket();
        mc.loadWorld(null);
        mc.displayGuiScreen(new GuiMainMenu());
    }

    private static void drop(File f) {
        File[] l = f.listFiles();
        for (File c : l == null ? new File[0] : l) {
            drop(c);
        }
        f.delete();
    }

    private static void shoot() {
        if (at == 0) {
            McplusAutoTest.wantShot = true;
        }
    }

    static boolean tick(Minecraft mc) {
        long t = System.currentTimeMillis() - since;
        String[] c = at < CASES.length ? CASES[at].split("\\+") : null;
        File dir = new File(mc.mcDataDir, "saves/mcplus-blendtest");
        switch (step) {
            case 0:
                leave(mc);
                next();
                return false;
            case 1:
                if (t < 1000L) {
                    return false;
                }
                drop(dir);
                if (c == null) {
                    return true;
                }
                name = CASES[at].replace(':', '_').replace('+', '-');
                mc.launchIntegratedServer("mcplus-blendtest", "mcplus-blendtest", new WorldSettings(Long.getLong("mcplus.autotest.seed", 4242424242L), EnumGameType.CREATIVE, true, false, type(c[0])).enableCommands());
                next();
                return false;
            case 2:
                if (gui == 0 && (mc.thePlayer == null || t < 8000L)) {
                    return false;
                }
                if (c.length == 1) {
                    step = 4;
                    next();
                    return false;
                }
                if (gui == 0) {
                    leave(mc);
                    mc.displayGuiScreen(new GuiMcplusEditWorld(null, "mcplus-blendtest"));
                    ((GuiMcplusEditWorld) mc.currentScreen).testPick(type(c[1]));
                    gui = 1;
                    guiAt = System.currentTimeMillis();
                    shoot();
                } else if (System.currentTimeMillis() - guiAt > 1000L && !McplusAutoTest.wantShot) {
                    guiAt = System.currentTimeMillis();
                    if (gui++ == 1) {
                        ((GuiMcplusEditWorld) mc.currentScreen).testSave();
                        McplusAutoTest.testLine("blend " + name + ": asks first " + (mc.currentScreen instanceof GuiYesNo ? "PASS" : "FAIL " + mc.currentScreen));
                        shoot();
                    } else {
                        mc.currentScreen.actionPerformed((GuiButton) mc.currentScreen.buttonList.get(0)); // yes
                        File f = new File(dir, "data/mcplusBlend.dat");
                        McplusAutoTest.testLine("blend " + name + ": changed in " + (System.currentTimeMillis() - guiAt) + " ms " + (f.exists() && !(mc.currentScreen instanceof GuiMcplusEditWorld) ? "PASS" : "FAIL " + mc.currentScreen));
                        gui = 0;
                        next();
                    }
                }
                return false;
            case 3:
                if (t > 1000L) {
                    mc.launchIntegratedServer("mcplus-blendtest", "mcplus-blendtest", null);
                    next();
                }
                return false;
            case 4:
                if (mc.thePlayer != null && t > 4000L) {
                    next();
                }
                return false;
            case 5: {
                done = false;
                final WorldServer ws = mc.getIntegratedServer().worldServerForDimension(0);
                final File out = new File(mc.mcDataDir, "screenshots/blend");
                out.mkdirs();
                ws.mcplusTasks.add(() -> {
                    try {
                        measure(ws, out);
                    } catch (Throwable e) {
                        e.printStackTrace();
                        McplusAutoTest.testLine("blend " + name + ": measuring FAIL " + e);
                    }
                    done = true;
                });
                next();
                return false;
            }
            case 6:
                if (done) {
                    mc.thePlayer.capabilities.isFlying = true;
                    mc.thePlayer.sendChatMessage("/time set 6000");
                    mc.thePlayer.sendChatMessage("/tp " + look[0] + " " + look[1] + " " + look[2]);
                    next();
                }
                return false;
            case 7:
                mc.thePlayer.rotationYaw = look[3];
                mc.thePlayer.rotationPitch = 30.0F;
                mc.thePlayer.motionY = 0.0;
                if (t > 9000L) {
                    McplusAutoTest.testLine("blend " + name + ": shot");
                    McplusAutoTest.wantShot = true;
                    next();
                }
                return false;
            default:
                if (t > 500L && !McplusAutoTest.wantShot) {
                    at++;
                    step = 0;
                }
                return false;
        }
    }

    private static int top(World w, int x, int z) {
        for (int y = 200; y > 0; y--) {
            if (McplusBlend.testGround(w.getBlockId(x, y, z))) {
                return y;
            }
        }
        return 0;
    }

    private static boolean wet(int id) {
        return id == 8 || id == 9;
    }

    private static void measure(WorldServer w, File out) throws Exception {
        String me = "blend " + name + ": ";
        McplusBlend b = McplusBlend.of(w);
        int mx = w.getWorldInfo().getSpawnX() >> 4, mz = w.getWorldInfo().getSpawnZ() >> 4;
        int half = McplusWorldTypes.borderHalf(w);
        int gen0 = ChunkProviderServer.mcplusGenCount;
        long ns = System.nanoTime();
        for (int x = mx - R; x <= mx + R; x++) {
            for (int z = mz - R; z <= mz + R; z++) {
                w.theChunkProviderServer.loadChunk(x, z);
            }
        }
        int made = ChunkProviderServer.mcplusGenCount - gen0;
        McplusAutoTest.testLine(me + "type " + w.getWorldInfo().getTerrainType().getWorldTypeName() + ", " + made + " chunks made, " + (System.nanoTime() - ns) / 1000000L + " ms");
        int x0 = (mx - R) * 16, z0 = (mz - R) * 16, n = (2 * R + 1) * 16;
        int[][] h = new int[n][n];
        BufferedImage im = new BufferedImage(n, n, BufferedImage.TYPE_INT_RGB), bio = new BufferedImage(n, n, BufferedImage.TYPE_INT_RGB);
        Map<String, Integer> biomes = new TreeMap<String, Integer>();
        for (int x = 0; x < n; x++) {
            for (int z = 0; z < n; z++) {
                h[x][z] = top(w, x0 + x, z0 + z);
                int y = 200;
                while (y > 0 && w.getBlockId(x0 + x, y, z0 + z) == 0) {
                    y--;
                }
                int id = w.getBlockId(x0 + x, y, z0 + z);
                int col = id == 0 ? 0 : Block.blocksList[id].blockMaterial.materialMapColor.colorValue;
                double shade = wet(id) ? Math.max(0.35, 1.0 - (y - h[x][z]) * 0.03) : x > 0 && h[x][z] > h[x - 1][z] ? 1.0 : x > 0 && h[x][z] < h[x - 1][z] ? 0.7 : 0.85;
                boolean line = b != null && b.isOld(x0 + x >> 4, z0 + z >> 4) && (!b.isOld(x0 + x + 1 >> 4, z0 + z >> 4) || !b.isOld(x0 + x - 1 >> 4, z0 + z >> 4) || !b.isOld(x0 + x >> 4, z0 + z + 1 >> 4) || !b.isOld(x0 + x >> 4, z0 + z - 1 >> 4));
                im.setRGB(x, z, line && (x + z) % 6 < 2 ? 0xFF0000 : (int) ((col >> 16 & 255) * shade) << 16 | (int) ((col >> 8 & 255) * shade) << 8 | (int) ((col & 255) * shade));
                BiomeGenBase g = w.getBiomeGenForCoords(x0 + x, z0 + z);
                bio.setRGB(x, z, line ? 0xFF0000 : g.color);
                if (b == null || !b.isOld(x0 + x >> 4, z0 + z >> 4)) {
                    biomes.merge(g.biomeName, 1, Integer::sum);
                }
            }
        }
        javax.imageio.ImageIO.write(im, "png", new File(out, name + ".png"));
        javax.imageio.ImageIO.write(bio, "png", new File(out, name + "-biomes.png"));
        StringBuilder s = new StringBuilder();
        for (Map.Entry<String, Integer> e : biomes.entrySet()) {
            s.append(e.getKey()).append(' ').append(e.getValue() * 100 / (n * n)).append("% ");
        }
        McplusAutoTest.testLine(me + "new land's biomes: " + s);

        // water standing next to air, in new land
        int open = 0, water = 0;
        int[] where = null;
        for (int x = 1; x < n - 1; x++) {
            for (int z = 1; z < n - 1; z++) {
                for (int y = 55; y < 66; y++) {
                    if (wet(w.getBlockId(x0 + x, y, z0 + z)) && w.getBlockMetadata(x0 + x, y, z0 + z) == 0) {
                        water++;
                        if (w.getBlockId(x0 + x + 1, y, z0 + z) == 0 || w.getBlockId(x0 + x - 1, y, z0 + z) == 0 || w.getBlockId(x0 + x, y, z0 + z + 1) == 0 || w.getBlockId(x0 + x, y, z0 + z - 1) == 0) {
                            open++;
                            where = new int[] {x0 + x, y, z0 + z};
                        }
                    }
                }
            }
        }
        McplusAutoTest.testLine(me + "still water beside air: " + open + " of " + water + (open <= 20 + water / 200 ? " PASS" : " FAIL") + (where == null ? "" : " e.g. " + where[0] + "," + where[1] + "," + where[2]));

        look = new int[] {mx * 16, 110, mz * 16, 0};
        if (b != null) {
            List<int[]> seam = b.testSeam();
            int c = 0, big = 0, sum = 0, worst = 0;
            for (int[] p : seam) {
                int x = p[0] - x0, z = p[1] - z0;
                if (x < 1 || z < 1 || x >= n - 1 || z >= n - 1) {
                    continue;
                }
                int d = Math.abs(h[x][z] - h[x + p[2]][z + p[3]]);
                c++;
                sum += d;
                big += d > 3 ? 1 : 0;
                worst = Math.max(worst, d);
                if (p[2] == 1 && Math.abs(p[1] - mz * 16) < 12) {
                    look = new int[] {p[0], Math.max(h[x][z], 63) + 28, p[1] - 40, 0};
                }
            }
            int cc = 0, cbig = 0;
            for (int x = 0; x < n - 1; x++) { // the same inside the land, for comparison
                for (int z = 0; z < n; z += 7) {
                    cc++;
                    cbig += Math.abs(h[x][z] - h[x + 1][z]) > 3 ? 1 : 0;
                }
            }
            McplusAutoTest.testLine(me + "steps at the seam: " + c + " spots, average " + String.format("%.2f", sum / (double) Math.max(1, c)) + ", worst " + worst + ", over 3 blocks " + String.format("%.1f%%", big * 100.0 / Math.max(1, c))
                + " (elsewhere " + String.format("%.1f%%", cbig * 100.0 / cc) + ")" + (c > 100 && big * 100.0 / c <= 4.0 + cbig * 100.0 / cc ? " PASS" : " FAIL"));
            ChunkPosition sh = w.findClosestStructure("Stronghold", mx * 16, 64, mz * 16);
            if (sh != null) {
                boolean has = false;
                int bricks = 0;
                int[] frame = {Integer.MAX_VALUE, 0, 0, Integer.MIN_VALUE, 0, 0}; // where the first and last frame block is
                for (int x = (sh.x >> 4) - 6; x <= (sh.x >> 4) + 6; x++) {
                    for (int z = (sh.z >> 4) - 6; z <= (sh.z >> 4) + 6; z++) {
                        has |= b.isOld(x, z);
                    }
                }
                for (int x = (sh.x >> 4) - 8; x <= (sh.x >> 4) + 8; x++) {
                    for (int z = (sh.z >> 4) - 8; z <= (sh.z >> 4) + 8; z++) {
                        w.theChunkProviderServer.loadChunk(x, z);
                    }
                }
                for (int x = sh.x - 120; x <= sh.x + 120; x++) {
                    for (int z = sh.z - 120; z <= sh.z + 120; z++) {
                        for (int y = 0; y < 70; y++) {
                            if (w.getBlockId(x, y, z) == Block.endPortalFrame.blockID) {
                                int f = bricks++ == 0 ? 0 : 3;
                                frame[f] = x;
                                frame[f + 1] = y;
                                frame[f + 2] = z;
                            }
                        }
                    }
                }
                McplusAutoTest.testLine(me + "nearest stronghold " + sh.x + "," + sh.z + (has ? " beside the old land" : " on new land") + ", End portal frames " + bricks + " " + java.util.Arrays.toString(frame) + (bricks > 0 && bricks % 12 == 0 ? " PASS" : " FAIL"));
            }
        } else {
            // how hollow the stone is, and a slice through the middle
            int[] air = new int[70];
            BufferedImage cut = new BufferedImage(n, 100, BufferedImage.TYPE_INT_RGB);
            for (int x = 0; x < n; x++) {
                for (int y = 0; y < 100; y++) {
                    int id = w.getBlockId(x0 + x, y, mz * 16);
                    cut.setRGB(x, 99 - y, id == 0 ? (y < h[x][R * 16] ? 0x000000 : 0xA0C8FF) : Block.blocksList[id].blockMaterial.materialMapColor.colorValue);
                    if (y < 70) {
                        for (int z = 0; z < n; z += 16) {
                            air[y] += w.getBlockId(x0 + x, y, z0 + z) == 0 && y < h[x][z] ? 1 : 0;
                        }
                    }
                }
            }
            javax.imageio.ImageIO.write(cut, "png", new File(out, name + "-cut.png"));
            StringBuilder a = new StringBuilder();
            for (int y = 10; y < 60; y += 10) {
                int t = 0;
                for (int i = 0; i < 10; i++) {
                    t += air[y + i];
                }
                a.append("y").append(y).append(' ').append(String.format("%.1f%% ", t * 100.0 / (10.0 * n * (n / 16))));
            }
            McplusAutoTest.testLine(me + "hollow: " + a);
            if (half > 0) {
                McplusAutoTest.testLine(me + "stronghold inside the wall: " + MapGenStronghold.mcplusCheck(w));
            }
            IChunkProvider g = w.theChunkProviderServer.mcplusGenerator();
            if (g instanceof ChunkProviderGenerate && half > 0) {
                McplusAutoTest.testLine(me + "village inside the wall: " + ((ChunkProviderGenerate) g).mcplusVillageCheck());
            }
        }
    }
}
