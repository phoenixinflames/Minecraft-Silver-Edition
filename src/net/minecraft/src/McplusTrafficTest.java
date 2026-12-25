package net.minecraft.src;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.server.MinecraftServer;

/**
 * Self-test (.traffic): what a hosting game sends one joined player, by packet type: standing still, near 60 mobs, and
 * flying over new land. -Dmcplus.autotest.view= host's render distance, .friendview= the friend's (0: not told).
 */
final class McplusTrafficTest {
    static final boolean ON = Boolean.getBoolean("mcplus.autotest.traffic") || "1".equals(System.getProperty("mcplus.autotest.traffic"));
    private static final int VIEW = Integer.getInteger("mcplus.autotest.view", 16);
    private static final int FRIEND = Integer.getInteger("mcplus.autotest.friendview", 0);
    /** Packet name: how many, bytes. */
    private static final Map<String, long[]> SENT = new TreeMap<String, long[]>();
    private static final List<Entity> MOBS = Collections.synchronizedList(new ArrayList<Entity>());
    static final List<String> LINES = new ArrayList<String>();
    private static McplusTestBot bot;
    private static int step, chunksAt;
    private static long at, joined;
    private static boolean toldView;

    private McplusTrafficTest() {}

    /** The host's connection wrote a packet. */
    static void sent(Packet p, int bytes) {
        String name = p.getClass().getSimpleName();
        if (p instanceof Packet53BlockChange) {
            Block b = Block.blocksList[((Packet53BlockChange) p).type];
            name += b == null ? " air" : " " + b.getUnlocalizedName();
        } else if (p instanceof Packet51MapChunk && bytes < 100) {
            name += " (forget it)";
        }
        synchronized (SENT) {
            long[] n = SENT.get(name);
            if (n == null) {
                SENT.put(name, n = new long[2]);
            }
            n[0]++;
            n[1] += bytes;
        }
    }

    private static void next() {
        step++;
        at = System.currentTimeMillis();
        chunksAt = bot.chunks;
        synchronized (SENT) {
            SENT.clear();
        }
    }

    private static void report(String what) {
        double s = (System.currentTimeMillis() - at) / 1000.0;
        synchronized (SENT) {
            List<Map.Entry<String, long[]>> l = new ArrayList<Map.Entry<String, long[]>>(SENT.entrySet());
            Collections.sort(l, (a, b) -> Long.compare(b.getValue()[1], a.getValue()[1]));
            long n = 0, b = 0;
            for (Map.Entry<String, long[]> e : l) {
                n += e.getValue()[0];
                b += e.getValue()[1];
            }
            LINES.add(String.format(Locale.ROOT, "traffic %s: %.0f packets/s, %.2f KB/s, %d chunks", what, n / s, b / s / 1000.0, bot.chunks - chunksAt));
            for (int i = 0; i < Math.min(14, l.size()); i++) {
                long[] v = l.get(i).getValue();
                LINES.add(String.format(Locale.ROOT, "    %-40s %7.1f/s %9.1f bytes/s", l.get(i).getKey(), v[0] / s, v[1] / s));
            }
        }
    }

    /** Every client tick; true when done (LINES holds the result). */
    static boolean tick(Minecraft mc) {
        long t = System.currentTimeMillis() - at;
        if (step == 0) {
            mc.gameSettings.mcplusRenderChunks = VIEW;
            String port = mc.getIntegratedServer().shareToLAN(EnumGameType.CREATIVE, false);
            try {
                bot = new McplusTestBot("Friend", Integer.parseInt(port), Integer.getInteger("mcplus.autotest.linkrate", 4000000));
            } catch (Exception e) {
                LINES.add("traffic: could not connect " + e + " FAIL");
                return true;
            }
            joined = System.currentTimeMillis();
            next();
            return false;
        }
        bot.tick();
        if (bot.closed != null) {
            LINES.add("traffic: disconnected (" + bot.closed + ") FAIL");
            return true;
        }
        if (step != 1 && t > 60000) {
            LINES.add(String.format(Locale.ROOT, "traffic: stuck in step %d at %.1f %.1f %.1f FAIL", step, bot.x, bot.y, bot.z));
            return true;
        }
        if (FRIEND > 0 && !toldView && bot.loggedIn) {
            toldView = true;
            bot.conn.addToSendQueue(new Packet250CustomPayload("MCPLUS|View", new byte[] {(byte) FRIEND}));
        }
        final WorldServer w = MinecraftServer.getServer().worldServers[0];
        int r = FRIEND > 0 ? Math.min(FRIEND, VIEW) : VIEW;
        if (step == 1 && (bot.chunks >= (2 * r + 1) * (2 * r + 1) || t > 90000)) { // everything round them came
            report("joining (host sees " + VIEW + ", friend " + (FRIEND > 0 ? FRIEND : VIEW) + "), " + (System.currentTimeMillis() - joined) / 1000 + " s");
            next();
        } else if (step == 2 && t > 8000) {
            next();
        } else if (step == 3 && t > 25000) {
            report("standing still");
            final double x = bot.x, z = bot.z;
            w.mcplusTasks.add(() -> {
                java.util.Random rand = new java.util.Random(5L);
                for (int i = 0; i < 60; i++) {
                    EntityLiving e = i % 4 == 0 ? new EntityCow(w) : i % 4 == 1 ? new EntityPig(w) : i % 4 == 2 ? new EntitySheep(w) : new EntityZombie(w);
                    if (e instanceof EntityZombie) {
                        e.setCurrentItemOrArmor(4, new ItemStack(Item.helmetGold)); // no burning
                    }
                    int bx = (int) x + rand.nextInt(31) - 15, bz = (int) z + rand.nextInt(31) - 15;
                    e.setLocationAndAngles(bx + 0.5, w.getHeightValue(bx, bz) + 0.1, bz + 0.5, rand.nextFloat() * 360.0F, 0.0F);
                    w.spawnEntityInWorld(e);
                    MOBS.add(e);
                }
            });
            next();
        } else if (step == 4 && t > 6000) {
            next();
        } else if (step == 5 && t > 40000) {
            report("near 60 mobs");
            w.mcplusTasks.add(() -> {
                for (Entity e : MOBS) {
                    e.setDead();
                }
            });
            w.mcplusTasks.add(() -> {
                EntityPlayerMP p = MinecraftServer.getServer().getConfigurationManager().getPlayerForUsername("Friend");
                p.playerNetServerHandler.setPlayerLocation(p.posX, 130.0, p.posZ, 0.0F, 0.0F);
            });
            next();
        } else if (step == 6 && bot.y > 129.0) {
            bot.vx = 0.545; // 10.9 blocks a second, as flying
            next();
        } else if (step == 7 && t > 45000) {
            EntityPlayerMP p = MinecraftServer.getServer().getConfigurationManager().getPlayerForUsername("Friend");
            report(String.format(Locale.ROOT, "exploring (now at %.0f %.0f %.0f, host says %.0f %.0f %.0f)", bot.x, bot.y, bot.z, p.posX, p.posY, p.posZ));
            bot.quit();
            return true;
        }
        return false;
    }
}
