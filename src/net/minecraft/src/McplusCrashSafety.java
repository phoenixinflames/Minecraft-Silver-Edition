package net.minecraft.src;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Map;

/**
 * mcplus: so there is always something to send when the game goes wrong.
 * <ul>
 * <li>The last run's log is kept as output-client-previous.log (vanilla started a new output-client.log
 * every launch, so starting the game again after a crash lost it).</li>
 * <li>A freeze (no frame drawn for 20 s) writes crash-reports/freeze-&lt;date&gt;.txt with what every thread
 * was doing, so a game that hung and was closed leaves a report too. The game itself is left alone.</li>
 * <li>Out of memory (vanilla showed a screen and wrote nothing) writes crash-reports/out-of-memory-&lt;date&gt;.txt.</li>
 * </ul>
 * Java's own crash file (hs_err) goes to crash-reports/ through the release's launch options (-XX:ErrorFile).
 */
final class McplusCrashSafety {
    private static final long FREEZE_MS = 20000L;
    private static volatile long lastFrame = System.currentTimeMillis();
    private static volatile File dir;
    private static Thread mainThread;

    private McplusCrashSafety() {}

    /** Before the client log opens: keep the last run's. */
    static void keepPreviousLog(File gameDir) {
        File log = new File(gameDir, "output-client.log");
        if (log.isFile() && log.length() > 0) {
            try {
                Files.copy(log.toPath(), new File(gameDir, "output-client-previous.log").toPath(), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) {
                System.out.println("[mcplus] can't keep the previous log: " + e);
            }
        }
    }

    /** Starts watching for freezes (once the window exists). */
    static void start(File gameDir) {
        dir = new File(gameDir, "crash-reports");
        dir.mkdirs(); // Java's own crash file goes here too (-XX:ErrorFile in the release)
        mainThread = Thread.currentThread();
        lastFrame = System.currentTimeMillis();
        Thread t = new Thread(McplusCrashSafety::watch, "Freeze watchdog");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    /** Called every frame. */
    static void frame() {
        lastFrame = System.currentTimeMillis();
    }

    private static void watch() {
        boolean reported = false;
        while (true) {
            try {
                Thread.sleep(2000L);
            } catch (InterruptedException e) {
                return;
            }
            long since = System.currentTimeMillis() - lastFrame;
            if (since < FREEZE_MS) {
                reported = false;
            } else if (!reported && mainThread.isAlive()) {
                reported = true;
                write("freeze", "The game drew no frame for " + since / 1000L + " seconds (frozen). What every thread was doing:", null);
            }
        }
    }

    static void outOfMemory(Throwable t) {
        write("out-of-memory", "The game ran out of memory and showed the out of memory screen.", t);
    }

    private static synchronized void write(String kind, String what, Throwable cause) {
        File d = dir;
        if (d == null) {
            return;
        }
        d.mkdirs();
        File f = new File(d, kind + "-" + new SimpleDateFormat("yyyy-MM-dd_HH.mm.ss").format(new Date()) + ".txt");
        try (PrintWriter w = new PrintWriter(new OutputStreamWriter(new FileOutputStream(f), StandardCharsets.UTF_8))) {
            w.println("Minecraft SE " + mcplus.Tweaks.VERSION + " - " + what);
            w.println("Java " + System.getProperty("java.version") + ", " + System.getProperty("os.name") + ", max memory "
                + Runtime.getRuntime().maxMemory() / 1048576L + " MB, used " + (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / 1048576L + " MB");
            try {
                w.println("Last benchmark: " + (McplusBenchmark.lastSummary == null || McplusBenchmark.lastSummary.isEmpty() ? "none" : McplusBenchmark.lastSummary));
            } catch (Throwable ignored) {
            }
            if (cause != null) {
                w.println();
                cause.printStackTrace(w);
            }
            w.println();
            for (Map.Entry<Thread, StackTraceElement[]> e : Thread.getAllStackTraces().entrySet()) {
                Thread t = e.getKey();
                w.println("\"" + t.getName() + "\" " + t.getState() + (t == mainThread ? " (game thread)" : ""));
                for (StackTraceElement s : e.getValue()) {
                    w.println("    at " + s);
                }
                w.println();
            }
            System.out.println("[mcplus] wrote " + f);
        } catch (Throwable e) {
            System.out.println("[mcplus] can't write " + f + ": " + e);
        }
    }
}
