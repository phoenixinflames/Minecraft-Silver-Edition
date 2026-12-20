package net.minecraft.src;

import java.util.Locale;
import net.minecraft.server.MinecraftServer;

/**
 * Self-test (.flow, with -Rd 32 and -Dmcplus.autotest.worldtype=): how fast the land round a new world's player
 * fills in, holes that never fill, then 25 s of flying at creative sprint speed: frames, server ticks and how far
 * ahead the land reaches.
 */
final class McplusFlowTest {
    private static int step;
    private static long at;
    private static int lastSecond = -1;
    private static int best, same;
    private static double x, z;
    private static int ticks;
    private static volatile int done;
    private static int aheadMin, aheadSum, aheadN;
    private static int lap;

    /** Blocks a tick flown: 1.1 is creative sprinting, 4.4 that at spectator's full speed. */
    private static final double SPEED = Double.parseDouble(System.getProperty("mcplus.autotest.flyspeed", "1.1"));

    /** Degrees the view swings to each side. */
    private static final int TURN = Integer.getInteger("mcplus.autotest.flyturn", 0);

    private McplusFlowTest() {}

    private static void line(String s) {
        McplusAutoTest.testLine("flow: " + s);
    }

    /** What the main thread was doing in frames over 8 ms (looked at every ms), most often first. */
    private static final java.util.Map<String, Integer> LONG = new java.util.HashMap<String, Integer>();
    private static final StringBuilder WHEN = new StringBuilder();

    private static void watch() {
        final Thread main = Thread.currentThread();
        LONG.clear();
        Thread t = new Thread("flow watch") {
            @Override
            public void run() {
                long told = 0L, begin = System.nanoTime();
                while (step == 2) {
                    long f = McplusBenchmark.lastNs;
                    if (f != 0L && System.nanoTime() - f > 8000000L) {
                        if (f != told) {
                            told = f;
                            WHEN.append((f - begin) / 1000000L).append(' ');
                        }
                        StringBuilder b = new StringBuilder();
                        int n = 0;
                        for (StackTraceElement e : main.getStackTrace()) {
                            if (n++ < 9) {
                                b.append(e.getClassName().replaceAll(".*[.]", "")).append('.').append(e.getMethodName()).append(':').append(e.getLineNumber()).append(" < ");
                            }
                        }
                        synchronized (LONG) {
                            LONG.merge(b.toString(), 1, Integer::sum);
                        }
                    }
                    try {
                        Thread.sleep(1L);
                    } catch (InterruptedException e) {
                        return;
                    }
                }
            }
        };
        t.setDaemon(true);
        t.start();
    }

    private static void watched() {
        synchronized (LONG) {
            LONG.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(12).forEach(e -> line("long frames " + e.getValue() + "x " + e.getKey()));
            line("long frames at ms " + WHEN);
            LONG.clear();
            WHEN.setLength(0);
        }
    }

    /** Chunks of the circle in view the client has, and how many there are. */
    private static int[] seen(Minecraft mc) {
        int r = mc.gameSettings.mcplusRenderChunks, have = 0, all = 0;
        int cx = MathHelper.floor_double(mc.thePlayer.posX) >> 4, cz = MathHelper.floor_double(mc.thePlayer.posZ) >> 4;
        for (int i = -r; i <= r; i++) {
            for (int j = -r; j <= r; j++) {
                if (i * i + j * j <= (r - 1) * (r - 1)) { // the last ring depends on where in its chunk the player stands
                    all++;
                    have += mc.theWorld.getChunkFromChunkCoords(cx + i, cz + j).isEmpty() ? 0 : 1;
                }
            }
        }
        return new int[] {have, all};
    }

    private static void light() {
        int n = McplusLightMaker.made.get();
        line(String.format(Locale.ROOT, "light of %d chunks made (%.2f ms each, %d again), %d chunks sent twice", n, McplusLightMaker.nanos.get() / 1e6 / Math.max(1, n),
            McplusLightMaker.again.get(), McplusLightMaker.sentAgain.get()));
    }

    /** Cells within 5 chunks whose light a neighbour should have made brighter, or that are brighter than anything gives them. */
    private static int lightX, lightZ;

    private static void lightCheck(World w, int x0, int z0, String who) {
        int dark = 0, bright = 0, cells = 0;
        String ex = "";
        for (EnumSkyBlock kind : EnumSkyBlock.values()) {
            for (int x = x0 - 80; x < x0 + 80; x++) {
                for (int z = z0 - 80; z < z0 + 80; z++) {
                    ExtendedBlockStorage[] parts = w.getChunkFromBlockCoords(x, z).getBlockStorageArray();
                    for (int y = 1; y < 120; y++) {
                        if (parts[y >> 4] == null || parts[y >> 4].isEmpty()) {
                            continue; // all air: keeps no light, and has nothing to show it on
                        }
                        int id = w.getBlockId(x, y, z);
                        int op = Block.lightOpacity[id], glow = kind == EnumSkyBlock.Block ? Block.lightValue[id] : w.canBlockSeeTheSky(x, y, z) ? 15 : 0;
                        op = op >= 15 && Block.lightValue[id] > 0 ? 1 : Math.max(1, op);
                        int want = glow;
                        for (int s = 0; s < 6; s++) {
                            want = Math.max(want, w.getSavedLightValue(kind, x + Facing.offsetsXForSide[s], y + Facing.offsetsYForSide[s], z + Facing.offsetsZForSide[s]) - op);
                        }
                        int is = w.getSavedLightValue(kind, x, y, z);
                        cells++;
                        if (is != want) {
                            if (is < want) {
                                dark++;
                            } else {
                                bright++;
                            }
                            if (ex.length() < 300) {
                                ex += " [" + kind + " " + x + "," + y + "," + z + " id " + id + " is " + is + " want " + want + " top " + w.getHeightValue(x, z) + " above " + w.getBlockId(x, y + 1, z) + "/" + w.getSavedLightValue(kind, x, y + 1, z) + "]";
                            }
                        }
                    }
                }
            }
        }
        line(who + " light: " + dark + " too dark, " + bright + " too bright of " + cells + (dark + bright < 40 ? " PASS" : " FAIL") + ex);
    }

    static boolean tick(Minecraft mc) {
        long now = System.currentTimeMillis();
        MinecraftServer s = MinecraftServer.getServer();
        if (step == 0) {
            at = now;
            step = 1;
            mc.gameSettings.mcplusRenderChunks = Integer.getInteger("mcplus.autotest.view", 32);
            mc.gameSettings.mcplusSyncRenderDistance();
            McplusBenchmark.command(mc, "/benchmark");
        }
        if (step == 1) {
            int sec = (int) ((now - at) / 1000L);
            if (sec == lastSecond) {
                return false;
            }
            lastSecond = sec;
            int[] n = seen(mc);
            double t = 0;
            for (long l : s.tickTimeArray) {
                t += l / 1e8;
            }
            if (sec < 6 || sec % 5 == 0) {
                line(String.format(Locale.ROOT, "%d s: %d of %d chunks, server tick %.1f ms", sec, n[0], n[1], t));
            }
            same = n[0] > best ? 0 : same + 1;
            best = Math.max(best, n[0]);
            if (n[0] == n[1] || same > 8 || sec > 45) {
                line((n[0] == n[1] ? "full view PASS after " : "full view FAIL (" + (n[1] - n[0]) + " missing) after ") + sec + " s");
                if (n[0] != n[1]) {
                    EntityPlayerMP p = (EntityPlayerMP) s.worldServers[0].playerEntities.get(0);
                    int r = mc.gameSettings.mcplusRenderChunks, cx = MathHelper.floor_double(mc.thePlayer.posX) >> 4, cz = MathHelper.floor_double(mc.thePlayer.posZ) >> 4, shown = 0;
                    for (int i = -r; i <= r && shown < 6; i++) {
                        for (int j = -r; j <= r && shown < 6; j++) {
                            if (i * i + j * j <= (r - 1) * (r - 1) && mc.theWorld.getChunkFromChunkCoords(cx + i, cz + j).isEmpty()) {
                                shown++;
                                line("missing at " + i + "," + j + " from the player at " + cx + "," + cz + ": server has it " + s.worldServers[0].theChunkProviderServer.chunkExists(cx + i, cz + j)
                                    + ", waiting to be sent " + p.loadedChunks.contains(new ChunkCoordIntPair(cx + i, cz + j)) + ", server thinks the player is at " + p.managedPosX / 16 + "," + p.managedPosZ / 16
                                    + ", watched " + s.worldServers[0].getPlayerManager().isPlayerWatchingChunk(p, cx + i, cz + j));
                            }
                        }
                    }
                }
                McplusBenchmark.command(mc, "/benchmark");
                line("while filling: " + McplusBenchmark.lastSummary);
                light();
                line(ChunkProviderServer.mcplusStats() + ", made on other threads " + McplusGenPool.made.get() + ", waited " + McplusGenPool.waitNs / 1000000L + " ms");
                mc.ingameGUI.getChatGUI().clearChatMessages();
                McplusAutoTest.wantShot = true;
                x = mc.thePlayer.posX;
                z = mc.thePlayer.posZ;
                mc.thePlayer.sendChatMessage("/gamemode 1");
                McplusBenchmark.command(mc, "/benchmark");
                aheadMin = 99;
                at = now;
                step = 2;
                watch();
            }
            return false;
        }
        if (step == 2) {
            ticks++;
            mc.thePlayer.capabilities.isFlying = true;
            mc.thePlayer.motionX = mc.thePlayer.motionY = mc.thePlayer.motionZ = 0.0;
            mc.thePlayer.rotationPitch = 15.0F;
            int wall = McplusWorldTypes.borderHalf(s.worldServers[0]);
            if (wall > 0) { // a size world: round and round inside the wall
                double far = wall - 40.0, a = 0.6 * ticks / far;
                mc.thePlayer.rotationYaw = (float) Math.toDegrees(a);
                mc.thePlayer.setPosition(far * Math.cos(a), 110.0, far * Math.sin(a));
            } else {
                mc.thePlayer.rotationYaw = -90.0F + TURN * (float) Math.sin(ticks / 12.0); // looking about, as players do
                mc.thePlayer.setPosition(x + SPEED * ticks, 110.0, z);
            }
            if (ticks % 20 == 0) {
                int cx = MathHelper.floor_double(mc.thePlayer.posX) >> 4, cz = MathHelper.floor_double(mc.thePlayer.posZ) >> 4, d = 0;
                while (d < mc.gameSettings.mcplusRenderChunks && !mc.theWorld.getChunkFromChunkCoords(cx + d, cz).isEmpty()) {
                    d++;
                }
                aheadMin = Math.min(aheadMin, d);
                aheadSum += d;
                aheadN++;
            }
            if (wall > 0 && now - at > 25000L && lap++ == 0) {
                McplusBenchmark.command(mc, "/benchmark");
                line("first lap inside the wall: " + McplusBenchmark.lastSummary);
                watched();
                mc.ingameGUI.getChatGUI().clearChatMessages();
                McplusBenchmark.command(mc, "/benchmark");
                at = now;
                return false;
            }
            if (now - at > 25000L) {
                McplusBenchmark.command(mc, "/benchmark");
                McplusAutoTest.wantShot = true; // (does it show the world? a hidden window once drew nothing)
                line("flying " + Math.round(SPEED * 20.0) + " blocks/s: " + McplusBenchmark.lastSummary);
                watched();
                light();
                line(String.format(Locale.ROOT, "land ahead: %.1f chunks on average, %d at least", aheadSum / (double) Math.max(1, aheadN), aheadMin));
                line(ChunkProviderServer.mcplusStats() + ", made on other threads " + McplusGenPool.made.get() + ", waited " + McplusGenPool.waitNs / 1000000L + " ms");
                final WorldServer w = s.worldServers[0];
                done = 0;
                w.mcplusTasks.add(() -> {
                    int d = w.theChunkProviderServer.mcplusGenerator() instanceof McplusGenPool.Maker ? McplusGenPool.testDiffer(w, 300, 300, 8) : 0;
                    line("chunks made by a copy in another order: " + (d == 0 ? "all the same PASS" : d + " differ FAIL"));
                    done = 1;
                });
                lightCheck(mc.theWorld, MathHelper.floor_double(mc.thePlayer.posX) - 100, MathHelper.floor_double(mc.thePlayer.posZ), "game's");
                final int lx = MathHelper.floor_double(mc.thePlayer.posX) - 100, lz = MathHelper.floor_double(mc.thePlayer.posZ);
                lightX = lx;
                lightZ = lz;
                at = now;
                w.mcplusTasks.add(() -> lightCheck(w, lx, lz, "server's"));
                step = 3;
            }
        }
        if (step == 3 && done == 1 && now - at > 4000L) {
            lightCheck(mc.theWorld, lightX, lightZ, "game's, 4 s later:");
            step = 4;
        }
        return step == 4;
    }
}
