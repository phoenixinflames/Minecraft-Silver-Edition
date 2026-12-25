package net.minecraft.src;

import java.io.File;
import java.io.PrintWriter;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import net.minecraft.server.MinecraftServer;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.GL11;

/**
 * mcplus: "/benchmark" (typed in chat, handled by the game itself, so it works on any server) starts recording
 * frame times; typing it again, leaving the world or quitting saves a report to benchmarks/: average FPS, 1% and
 * 0.1% lows, frame time percentiles, stutters, server tick times (single player and hosting), memory, and one
 * line per second (FPS, worst frame, server tick, chunk builds, position) to find where it stuttered.
 */
final class McplusBenchmark {
    private static boolean on;

    static boolean running() {
        return on;
    }

    private static long startNs, secondStartNs;
    static volatile long lastNs;
    private static float[] frames = new float[1 << 16];
    private static int count;
    private static int secondFirst, secondRebuilds, secondMissed;
    private static int lastServerTick;
    private static long maxMemory;
    private static String startInfo;
    private static final List<String> seconds = new ArrayList<String>();
    private static final List<Float> serverTicks = new ArrayList<Float>();
    /** Parts of the current frame (ns): game ticks, server packets read (within ticks), chunk mesh updates. */
    static final int TICKS = 0, PACKETS = 1, CHUNKS = 2, LIGHT = 3;
    private static final long[] part = new long[4];
    /** Single player: time and count per packet kind, over the run and in the current frame. */
    private static final long[] packetNs = new long[256], packetN = new long[256], framePacketNs = new long[256];
    /** The slowest frames: frame ms, its parts in ms, seconds since the start. */
    private static final List<float[]> slowest = new ArrayList<float[]>();
    /** The last saved benchmark's summary line (self-tests print it). */
    static String lastSummary = "";

    private McplusBenchmark() {}

    /** Chat: true if the message was ours. */
    static boolean command(Minecraft mc, String msg) {
        String m = msg.trim().toLowerCase(Locale.ROOT);
        if (!m.equals("/benchmark") && !m.startsWith("/benchmark ")) {
            return false;
        }
        if (on) {
            stop(mc);
        } else {
            start(mc);
        }
        return true;
    }

    private static void start(Minecraft mc) {
        on = true;
        count = 0;
        seconds.clear();
        serverTicks.clear();
        maxMemory = 0L;
        startNs = lastNs = secondStartNs = System.nanoTime();
        slowest.clear();
        Arrays.fill(part, 0L);
        Arrays.fill(packetNs, 0L);
        Arrays.fill(packetN, 0L);
        Arrays.fill(framePacketNs, 0L);
        secondFirst = 0;
        secondRebuilds = WorldRenderer.mcplusRebuilds;
        secondMissed = (int) McplusTickSync.missed;
        MinecraftServer s = MinecraftServer.getServer();
        lastServerTick = s == null ? 0 : s.getTickCounter();
        startInfo = settings(mc);
        McplusHitch.start();
        say(mc, "Benchmark started. Type /benchmark again (or leave the world) to save it.");
    }

    /** Start of a timed part of the frame: pass the result to {@link #end}. */
    static long begin() {
        return on ? System.nanoTime() : 0L;
    }

    static void end(int which, long begin) {
        if (begin != 0L) {
            part[which] += System.nanoTime() - begin;
        }
    }

    /** Single player client: one packet from the server handled. */
    static void packet(int id, long begin) {
        if (begin != 0L) {
            long ns = System.nanoTime() - begin;
            packetNs[id & 255] += ns;
            packetN[id & 255]++;
            framePacketNs[id & 255] += ns;
        }
    }

    /** Main thread, after every frame. */
    static void frame(Minecraft mc) {
        if (!on) {
            return;
        }
        long now = System.nanoTime();
        if (count == frames.length) {
            frames = Arrays.copyOf(frames, frames.length * 2);
        }
        float ms = (now - lastNs) / 1e6F;
        frames[count++] = ms;
        lastNs = now;
        if (slowest.size() < 15 || ms > slowest.get(slowest.size() - 1)[0]) {
            int top = 0;
            for (int i = 1; i < 256; i++) {
                top = framePacketNs[i] > framePacketNs[top] ? i : top;
            }
            float[] f = {ms, part[TICKS] / 1e6F, part[PACKETS] / 1e6F, part[CHUNKS] / 1e6F, (now - startNs) / 1e9F, top, framePacketNs[top] / 1e6F,
                part[LIGHT] / 1e6F};
            int i = 0;
            while (i < slowest.size() && slowest.get(i)[0] >= ms) {
                i++;
            }
            slowest.add(i, f);
            if (slowest.size() > 15) {
                slowest.remove(15);
            }
        }
        Arrays.fill(part, 0L);
        Arrays.fill(framePacketNs, 0L);
        if (now - secondStartNs >= 1_000_000_000L) {
            second(mc, now);
        }
    }

    private static void second(Minecraft mc, long now) {
        int n = count - secondFirst;
        float worst = 0.0F;
        for (int i = secondFirst; i < count; i++) {
            worst = Math.max(worst, frames[i]);
        }
        // server ticks that ran this second (single player / hosting): their times, kept for the summary
        float tickAvg = -1.0F, tickMax = -1.0F;
        MinecraftServer s = MinecraftServer.getServer();
        if (s != null) {
            int t = s.getTickCounter();
            int k = Math.min(t - lastServerTick, 100);
            float sum = 0.0F;
            for (int i = 0; i < k; i++) {
                float ms = s.tickTimeArray[(t - 1 - i + 1000000) % 100] / 1e6F;
                sum += ms;
                tickMax = Math.max(tickMax, ms);
                serverTicks.add(ms);
            }
            tickAvg = k > 0 ? sum / k : -1.0F;
            lastServerTick = t;
        }
        Runtime r = Runtime.getRuntime();
        long used = (r.totalMemory() - r.freeMemory()) >> 20;
        maxMemory = Math.max(maxMemory, used);
        EntityLivingBase v = mc.renderViewEntity;
        seconds.add(String.format(Locale.ROOT, "%5d %7.1f %8.1f %8.1f %8.1f %6d %6d %6d %7d %4s %8.0f %5.0f %8.0f",
            seconds.size() + 1, n * 1e9 / (now - secondStartNs), worst, tickAvg, tickMax, McplusTickSync.missed - secondMissed,
            WorldRenderer.mcplusRebuilds - secondRebuilds, mc.theWorld == null ? 0 : mc.theWorld.loadedEntityList.size(), used,
            mc.theWorld == null ? "-" : dimension(mc.theWorld.provider.dimensionId), v == null ? 0.0 : v.posX, v == null ? 0.0 : v.posY,
            v == null ? 0.0 : v.posZ));
        secondFirst = count;
        secondRebuilds = WorldRenderer.mcplusRebuilds;
        secondMissed = (int) McplusTickSync.missed;
        secondStartNs = now;
    }

    /** Leaving the world or quitting: save what was recorded. */
    static void stopIfOn(Minecraft mc) {
        if (on) {
            stop(mc);
        }
    }

    private static void stop(Minecraft mc) {
        on = false;
        double secs = (System.nanoTime() - startNs) / 1e9;
        if (count < 2) {
            say(mc, "Benchmark stopped (too short to save).");
            return;
        }
        float[] f = Arrays.copyOf(frames, count);
        float[] sorted = f.clone();
        Arrays.sort(sorted);
        double total = 0.0;
        for (float x : f) {
            total += x;
        }
        double avgFps = count * 1000.0 / total;
        double low1 = 1000.0 / mean(sorted, 0.01), low01 = 1000.0 / mean(sorted, 0.001);
        float median = pct(sorted, 50);
        int over33 = 0, over50 = 0, over100 = 0, spikes = 0;
        for (int i = 0; i < f.length; i++) {
            over33 += f[i] > 33.3F ? 1 : 0;
            over50 += f[i] > 50.0F ? 1 : 0;
            over100 += f[i] > 100.0F ? 1 : 0;
            spikes += f[i] > Math.max(2.5F * median, median + 8.0F) ? 1 : 0;
        }
        float[] ticks = new float[serverTicks.size()];
        for (int i = 0; i < ticks.length; i++) {
            ticks[i] = serverTicks.get(i);
        }
        Arrays.sort(ticks);

        String stamp = new SimpleDateFormat("yyyy-MM-dd_HH.mm.ss").format(new Date());
        File dir = new File(mc.mcDataDir, "benchmarks");
        File out = new File(dir, "benchmark_" + stamp + ".txt");
        try {
            dir.mkdirs();
            try (PrintWriter w = new PrintWriter(out, "UTF-8")) {
                w.println("Minecraft SE " + mcplus.Tweaks.VERSION + " benchmark, " + stamp);
                w.println(startInfo);
                w.println();
                w.println(String.format(Locale.ROOT, "Duration            %.1f s, %d frames", secs, count));
                w.println(String.format(Locale.ROOT, "Average FPS         %.1f", avgFps));
                w.println(String.format(Locale.ROOT, "1%% low FPS          %.1f   (average of the slowest 1%% of frames)", low1));
                w.println(String.format(Locale.ROOT, "0.1%% low FPS        %.1f", low01));
                w.println(String.format(Locale.ROOT, "Frame time (ms)     median %.2f, 90%% %.2f, 99%% %.2f, 99.9%% %.2f, worst %.1f",
                    median, pct(sorted, 90), pct(sorted, 99), pct(sorted, 99.9), sorted[sorted.length - 1]));
                w.println(String.format(Locale.ROOT, "Stutters            %d frames over 2.5x the median (and 8 ms more); %d over 33 ms, %d over 50 ms, %d over 100 ms",
                    spikes, over33, over50, over100));
                if (ticks.length > 0) {
                    double ts = 0.0;
                    int slow = 0;
                    for (float t : ticks) {
                        ts += t;
                        slow += t > 50.0F ? 1 : 0;
                    }
                    w.println(String.format(Locale.ROOT, "Server tick (ms)    average %.2f, 99%% %.1f, worst %.1f, %d of %d ticks over 50 ms",
                        ts / ticks.length, pct(ticks, 99), ticks[ticks.length - 1], slow, ticks.length));
                } else {
                    w.println("Server tick         - (playing on another server)");
                }
                w.println(String.format(Locale.ROOT, "Memory              up to %d MB used of %d MB", maxMemory, Runtime.getRuntime().maxMemory() >> 20));
                w.println();
                w.println("Slowest frames (ms): game ticks (of which reading the server's packets), light from block changes, chunk mesh updates, the rest is drawing:");
                w.println("  frame   ticks packets   light  chunks    draw   at s   slowest packet kind (single player)");
                for (float[] sf : slowest) {
                    w.println(String.format(Locale.ROOT, "%7.1f %7.1f %7.1f %7.1f %7.1f %7.1f %6.1f   %s", sf[0], sf[1], sf[2], sf[7], sf[3], sf[0] - sf[1] - sf[3] - sf[7], sf[4],
                        sf[6] > 0.0F ? String.format(Locale.ROOT, "%s %.1f ms", packetName((int) sf[5]), sf[6]) : "-"));
                }
                w.println();
                w.println("Server packets handled (single player), most time first:");
                Integer[] ids = new Integer[256];
                for (int i = 0; i < 256; i++) {
                    ids[i] = i;
                }
                Arrays.sort(ids, (a, b) -> Long.compare(packetNs[b], packetNs[a]));
                for (int i = 0; i < 8 && packetNs[ids[i]] > 0L; i++) {
                    w.println(String.format(Locale.ROOT, "  %-26s %8.1f ms total, %7d packets, %.3f ms each", packetName(ids[i]), packetNs[ids[i]] / 1e6,
                        packetN[ids[i]], packetNs[ids[i]] / 1e6 / packetN[ids[i]]));
                }
                w.println();
                w.println("Per second (server busy = client ticks that came before the server finished its tick, single player only):");
                w.println("    s     FPS worst ms tick avg tick max   busy builds entities  mem MB dim        x     y        z");
                for (String s : seconds) {
                    w.println(s);
                }
            }
            lastSummary = String.format(Locale.ROOT, "%.0f FPS average, %.0f 1%% low, %.0f 0.1%% low, %d stutters (%d frames over 33 ms), worst frame %.0f ms, server tick avg %.1f / worst %.0f ms",
                avgFps, low1, low01, spikes, over33, sorted[sorted.length - 1], ticks.length == 0 ? -1.0 : mean(ticks, 1.0), ticks.length == 0 ? -1.0F : ticks[ticks.length - 1]);
            McplusHitch.stop(lastSummary);
            say(mc, String.format(Locale.ROOT, "Benchmark saved: %.0f FPS average, %.0f 1%% low, %d stutters. File: benchmarks/%s",
                avgFps, low1, spikes, out.getName()));
        } catch (Exception e) {
            say(mc, "Benchmark could not be saved: " + e);
        }
    }

    private static String settings(Minecraft mc) {
        GameSettings g = mc.gameSettings;
        Runtime r = Runtime.getRuntime();
        return String.format(Locale.ROOT,
            "Java %s (%s), %s, %d CPU threads, %d MB max memory\nGPU %s, OpenGL %s\nWindow %dx%d, %s\n"
                + "Render distance %d chunks, simulation distance %s, graphics %s, max FPS %s, mipmaps %d, antialiasing %d, chunk fade %d, clouds %d, cave culling %s, particles %d\n"
                + "World: %s",
            System.getProperty("java.version"), System.getProperty("java.vm.name"), System.getProperty("os.name"), r.availableProcessors(),
            r.maxMemory() >> 20, GL11.glGetString(GL11.GL_RENDERER), GL11.glGetString(GL11.GL_VERSION), mc.displayWidth, mc.displayHeight,
            Display.isFullscreen() ? "fullscreen" : McplusOptions.windowMode == 2 ? "borderless" : "windowed", g.mcplusRenderChunks,
            McplusOptions.simDistance == 0 ? "vanilla" : McplusOptions.simDistance + " chunks", g.fancyGraphics ? "fancy" : "fast",
            g.enableVsync ? "VSync" : McplusOptions.maxFps >= 260 ? "unlimited" : String.valueOf(McplusOptions.maxFps), McplusOptions.mipmaps,
            McplusOptions.antialiasing, McplusOptions.chunkFade, McplusOptions.clouds, McplusOptions.caveCulling ? "on" : "off", g.particleSetting,
            mc.isIntegratedServerRunning() ? mc.getIntegratedServer().getPublic() ? "single player, hosted" : "single player (tick sync "
                + (McplusTickSync.OFF ? "off" : "on") + ")" : "server");
    }

    private static String packetName(int id) {
        switch (id) {
            case 51: return "chunk (51)";
            case 52: return "block changes (52)";
            case 53: return "block change (53)";
            case 56: return "chunks (56)";
            case 60: return "explosion (60)";
            case 61: return "effect (61)";
            default: return "packet " + id;
        }
    }

    private static String dimension(int id) {
        return id == -1 ? "nether" : id == 1 ? "end" : id == 0 ? "over" : String.valueOf(id);
    }

    /** Mean of the slowest share of sorted frame times. */
    private static double mean(float[] sorted, double share) {
        int k = Math.max(1, (int) (sorted.length * share));
        double s = 0.0;
        for (int i = sorted.length - k; i < sorted.length; i++) {
            s += sorted[i];
        }
        return s / k;
    }

    private static float pct(float[] sorted, double p) {
        return sorted[Math.min(sorted.length - 1, (int) (sorted.length * p / 100.0))];
    }

    private static void say(Minecraft mc, String text) {
        if (mc.ingameGUI != null) {
            mc.ingameGUI.getChatGUI().printChatMessage(text);
        }
    }
}
