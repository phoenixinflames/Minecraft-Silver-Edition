package net.minecraft.src;

import java.io.File;
import java.nio.ByteBuffer;

/** Self-test (.worldstats): achievements kept per player in each world: rejoining, a friend, another world, a world from before. */
final class McplusStatsTest {
    private static final Achievement FIRST = AchievementList.openInventory;
    private static final String SECOND = "mcplus-autotest-b";
    private static int step, played, old, port;
    private static long at;
    private static McplusTestBot bot;

    private McplusStatsTest() {}

    private static void line(String what, boolean ok, Object more) {
        McplusAutoTest.testLine("stats: " + what + (ok ? " PASS" : " FAIL " + more));
    }

    private static void next() {
        step++;
        at = System.currentTimeMillis();
    }

    private static boolean has(Minecraft mc) {
        return mc.statFileWriter.hasAchievementUnlocked(FIRST);
    }

    private static int minutes(Minecraft mc) {
        return mc.statFileWriter.writeStat(StatList.minutesPlayedStat);
    }

    private static File file(Minecraft mc) {
        return new File(mc.mcDataDir, "saves/mcplus-autotest/stats/" + mc.getSession().getUsername() + ".dat");
    }

    private static void quit(Minecraft mc) {
        mc.theWorld.sendQuittingDisconnectingPacket();
        mc.loadWorld(null);
        mc.displayGuiScreen(new GuiMainMenu());
        next();
    }

    private static void open(Minecraft mc, String world, WorldSettings ws) {
        mc.launchIntegratedServer(world, world, ws);
        next();
    }

    private static byte[] greeting() {
        return bot.stats;
    }

    /** Every client tick; true when done. */
    static boolean tick(Minecraft mc) {
        long t = System.currentTimeMillis() - at;
        if (bot != null) {
            bot.tick();
        }
        if (at != 0L && t > 40000L) {
            line("step " + step, false, "took too long");
            return true;
        }
        boolean in = mc.thePlayer != null && McplusWorldStats.here != null && t > 3000L;
        try {
            switch (step) {
                case 0:
                    line("a new world starts without achievements", McplusWorldStats.here != null && !has(mc), McplusWorldStats.here);
                    mc.thePlayer.triggerAchievement(FIRST);
                    line("got one", has(mc), "");
                    port = Integer.parseInt(mc.getIntegratedServer().shareToLAN(EnumGameType.CREATIVE, true));
                    bot = new McplusTestBot("StatsFriend", port, 4000000);
                    next();
                    break;
                case 1:
                    if (t > 4000L) {
                        byte[] g = greeting();
                        line("a friend joining starts without", g != null && g.length == 1 && g[0] == 0, g == null ? "no message" : g.length);
                        bot.conn.addToSendQueue(new Packet250CustomPayload(McplusWorldStats.CHANNEL,
                            ByteBuffer.allocate(16).putInt(FIRST.statId).putInt(3).putInt(77).putInt(5).array())); // 77: no such statistic
                        next();
                    }
                    break;
                case 2:
                    if (t > 1500L) {
                        bot.quit();
                        next();
                    }
                    break;
                case 3:
                    if (t > 2000L) {
                        bot = new McplusTestBot("StatsFriend", port, 4000000);
                        next();
                    }
                    break;
                case 4:
                    if (t > 4000L) {
                        byte[] g = greeting();
                        ByteBuffer b = ByteBuffer.wrap(g == null ? new byte[0] : g);
                        line("the friend rejoining has theirs", b.remaining() == 9 && b.get() == 0 && b.getInt() == FIRST.statId && b.getInt() == 3, g == null ? "no message" : g.length);
                        bot.quit();
                        bot = null;
                        played = minutes(mc);
                        quit(mc);
                    }
                    break;
                case 5:
                    if (t > 1500L) {
                        old = minutes(mc);
                        line("saved with the world", file(mc).isFile(), file(mc));
                        open(mc, "mcplus-autotest", null);
                    }
                    break;
                case 6:
                    if (in) {
                        line("reopening the world keeps them", has(mc) && minutes(mc) >= played - 40, has(mc) + " " + minutes(mc) + " of " + played);
                        quit(mc);
                    }
                    break;
                case 7:
                    if (t > 1500L) {
                        line("the old file is left as it was", minutes(mc) == old, minutes(mc) + " was " + old);
                        McplusAutoTest.deleteDir(new File(mc.mcDataDir, "saves/" + SECOND));
                        open(mc, SECOND, new WorldSettings(5L, EnumGameType.CREATIVE, true, false, WorldType.FLAT));
                    }
                    break;
                case 8:
                    if (in) {
                        line("another world has its own", !has(mc) && minutes(mc) < 1200, has(mc) + " " + minutes(mc));
                        quit(mc);
                    }
                    break;
                case 9:
                    if (t > 1500L) {
                        file(mc).delete(); // as a world last played before this existed
                        open(mc, "mcplus-autotest", null);
                    }
                    break;
                case 10:
                    if (in) {
                        line("a world from before starts with the old file's (" + old + " ticks played)", old > 0 && minutes(mc) >= old, minutes(mc));
                        quit(mc);
                    }
                    break;
                default:
                    if (t > 1500L) {
                        line("and keeps them", file(mc).isFile(), file(mc));
                        McplusAutoTest.deleteDir(new File(mc.mcDataDir, "saves/" + SECOND));
                        return true;
                    }
            }
        } catch (Exception e) {
            line("step " + step, false, e);
            return true;
        }
        return false;
    }
}
