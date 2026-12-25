package net.minecraft.src;

import java.io.File;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Developer tool (-Dmcplus.hitch=true): while a benchmark records, looks at what the main thread is doing twice a
 * millisecond and keeps it for frames over {@link #LONG} ms. Written to run/hitches.txt with the benchmark.
 */
final class McplusHitch {
    static final boolean ON = Boolean.getBoolean("mcplus.hitch");
    private static final double LONG = Double.parseDouble(System.getProperty("mcplus.hitchms", "8"));
    private static volatile Thread watcher;
    /** What a test is doing now. */
    static volatile String label = "";
    private static List<Frame> frames = new ArrayList<Frame>();

    private static final class Frame {
        float ms, at, blind;
        String label;
        List<StackTraceElement[]> seen;
    }

    private McplusHitch() {}

    static void start() {
        if (!ON) {
            return;
        }
        final Thread main = Thread.currentThread();
        final List<Frame> list = frames = new ArrayList<Frame>();
        final long begun = System.nanoTime();
        Thread t = new Thread("Hitch watch") {
            @Override
            public void run() {
                long frame = McplusBenchmark.lastNs, last = System.nanoTime();
                float blind = 0.0F;
                List<StackTraceElement[]> now = new ArrayList<StackTraceElement[]>();
                while (watcher == this) {
                    long f = McplusBenchmark.lastNs;
                    if (f != frame) {
                        if (f - frame > LONG * 1e6) {
                            Frame r = new Frame();
                            r.ms = (f - frame) / 1e6F;
                            r.at = (f - begun) / 1e9F;
                            r.blind = blind;
                            r.seen = now;
                            r.label = label;
                            synchronized (list) {
                                list.add(r);
                            }
                            now = new ArrayList<StackTraceElement[]>();
                        }
                        now.clear();
                        blind = 0.0F;
                        frame = f;
                    }
                    now.add(main.getStackTrace());
                    for (long until = System.nanoTime() + 300000L; System.nanoTime() < until; ) {
                        Thread.yield(); // (sleeping is 2 ms at the least on Windows)
                    }
                    long n = System.nanoTime();
                    blind = Math.max(blind, (n - last) / 1e6F); // this thread itself was held up: everything was (or it got no processor)
                    last = n;
                }
            }
        };
        t.setDaemon(true);
        t.setPriority(Thread.MAX_PRIORITY);
        watcher = t;
        t.start();
    }

    private static String name(StackTraceElement e) {
        return e.getClassName().replaceAll(".*[.]", "") + "." + e.getMethodName() + ":" + e.getLineNumber();
    }

    /** From the game loop down, at most this many calls. */
    private static String path(StackTraceElement[] st) {
        StringBuilder b = new StringBuilder();
        int n = 0;
        for (int i = st.length - 1; i >= 0; i--) {
            String m = st[i].getMethodName();
            if (m.equals("main") || m.equals("run") && i > st.length - 5 || m.equals("runGameLoop") && n > 0) {
                continue;
            }
            if (n++ < 22) {
                b.append(n == 1 ? "" : " > ").append(name(st[i]));
            }
        }
        return b.toString();
    }

    static void stop(String summary) {
        if (!ON || watcher == null) {
            return;
        }
        watcher = null;
        List<Frame> list;
        synchronized (frames) {
            list = new ArrayList<Frame>(frames);
        }
        list.sort((a, b) -> Float.compare(b.ms, a.ms));
        Map<String, Integer> all = new HashMap<String, Integer>();
        int samples = 0;
        for (Frame f : list) {
            for (StackTraceElement[] st : f.seen) {
                samples++;
                HashSet<String> once = new HashSet<String>();
                for (StackTraceElement e : st) {
                    String m = name(e);
                    if (once.add(m)) {
                        all.merge(m, 1, Integer::sum);
                    }
                }
            }
        }
        try (PrintWriter w = new PrintWriter(new java.io.FileWriter(new File(Minecraft.getMinecraft().mcDataDir, "hitches.txt"), true))) {
            w.println("=== " + summary + " | " + list.size() + " frames over " + LONG + " ms, " + samples + " looks");
            for (Frame f : list.subList(0, Math.min(40, list.size()))) {
                w.println(String.format(Locale.ROOT, "-- %.1f ms at %.2f s, %d looks, watcher itself held up at most %.1f ms %s", f.ms, f.at, f.seen.size(), f.blind, f.label));
                Map<String, Integer> paths = new HashMap<String, Integer>();
                for (StackTraceElement[] st : f.seen) {
                    paths.merge(path(st), 1, Integer::sum);
                }
                paths.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(4).forEach(e -> w.println("   " + e.getValue() + "x " + e.getKey()));
            }
            final int total = Math.max(1, samples);
            w.println("-- share of the time in long frames, by line (what it calls counted in):");
            all.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(90).forEach(e -> w.println(String.format(Locale.ROOT, "   %5.1f%% %s", e.getValue() * 100.0 / total, e.getKey())));
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
