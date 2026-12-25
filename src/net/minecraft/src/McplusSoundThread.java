package net.minecraft.src;

import java.net.URL;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import paulscode.sound.SoundSystem;

/**
 * mcplus: the sound system, spoken to from its own thread. Every call to it can wait while it reads a sound file, and
 * the game thread did the waiting: up to 60 ms when several sounds played for the first time (a few mobs hurt at
 * once). Calls keep their order. Whether something is playing is answered from what was last heard, at once.
 */
final class McplusSoundThread {
    private static final ExecutorService THREAD = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Sound calls");
        t.setDaemon(true);
        return t;
    });

    /** What is known about a sound with a lasting name (music, records, minecarts). */
    private static final class State {
        volatile boolean playing, asked;
        /** Starts and stops so far: an answer from before the newest doesn't count. */
        volatile int changes;
        volatile long started;
    }

    private final SoundSystem sound;
    private final ConcurrentHashMap<String, State> states = new ConcurrentHashMap<String, State>();
    private final AtomicReference<float[]> ear = new AtomicReference<float[]>();
    private float[] earSent;

    McplusSoundThread(SoundSystem sound) {
        this.sound = sound;
    }

    private static void run(Runnable r) {
        THREAD.execute(() -> {
            try {
                r.run();
            } catch (Throwable e) {
                Minecraft.getMinecraft().getLogAgent().logWarning("mcplus: sound: " + e);
            }
        });
    }

    private void changed(String name, boolean playing) {
        State s = this.states.get(name);
        if (s == null && !name.startsWith("sound_")) {
            this.states.put(name, s = new State());
        }
        if (s != null) {
            s.changes++;
            s.playing = playing;
            s.started = System.nanoTime();
        }
    }

    /** Main thread. Whether it was playing a moment ago (just started counts as playing). */
    boolean playing(String name) {
        State s = this.states.get(name);
        if (s == null) {
            return false; // never started
        }
        if (s.playing && !s.asked && System.nanoTime() - s.started > 1000000000L) { // (a music file takes a moment to begin)
            s.asked = true;
            final int changes = s.changes;
            run(() -> {
                try {
                    boolean now = this.sound.playing(name);
                    if (s.changes == changes) {
                        s.playing = now;
                    }
                } finally {
                    s.asked = false;
                }
            });
        }
        return s.playing;
    }

    /** One of the game's effects: left out if its file holds no sound. */
    void effect(SoundPoolEntry e, boolean priority, String name, float x, float y, float z, int fade, float reach, float pitch, float volume) {
        run(() -> {
            this.sound.removeSource(name); // if the file can't be read, play() played the last sound that had this name
            if (!e.mcplusEmpty()) {
                this.sound.newSource(priority, name, e.getSoundUrl(), e.getSoundName(), false, x, y, z, fade, reach);
                this.sound.setPitch(name, pitch);
                this.sound.setVolume(name, volume);
                this.sound.play(name);
            }
        });
    }

    void newSource(boolean priority, String name, URL url, String file, boolean loop, float x, float y, float z, int fade, float reach) {
        run(() -> this.sound.newSource(priority, name, url, file, loop, x, y, z, fade, reach));
    }

    void newStreamingSource(boolean priority, String name, URL url, String file, boolean loop, float x, float y, float z, int fade, float reach) {
        run(() -> this.sound.newStreamingSource(priority, name, url, file, loop, x, y, z, fade, reach));
    }

    void backgroundMusic(String name, URL url, String file, boolean loop) {
        this.changed(name, true);
        run(() -> this.sound.backgroundMusic(name, url, file, loop));
    }

    void play(String name) {
        this.changed(name, true);
        run(() -> this.sound.play(name));
    }

    void stop(String name) {
        this.changed(name, false);
        run(() -> this.sound.stop(name));
    }

    void pause(String name) {
        this.changed(name, false);
        run(() -> this.sound.pause(name));
    }

    void setPitch(String name, float v) {
        run(() -> this.sound.setPitch(name, v));
    }

    void setVolume(String name, float v) {
        run(() -> this.sound.setVolume(name, v));
    }

    void setLooping(String name, boolean v) {
        run(() -> this.sound.setLooping(name, v));
    }

    void setPosition(String name, float x, float y, float z) {
        run(() -> this.sound.setPosition(name, x, y, z));
    }

    void setVelocity(String name, float x, float y, float z) {
        run(() -> this.sound.setVelocity(name, x, y, z));
    }

    void setMasterVolume(float v) {
        run(() -> this.sound.setMasterVolume(v));
    }

    /** Every frame: where the listener is and which way it looks (x, y, z, look x, y, z, up x, y, z). Only the newest is passed on. */
    void listener(float... now) {
        if (java.util.Arrays.equals(now, this.earSent)) {
            return;
        }
        this.earSent = now;
        if (this.ear.getAndSet(now) == null) {
            run(() -> {
                float[] e = this.ear.getAndSet(null);
                this.sound.setListenerPosition(e[0], e[1], e[2]);
                this.sound.setListenerOrientation(e[3], e[4], e[5], e[6], e[7], e[8]);
            });
        }
    }

    /** Shuts it down; waits, as a new one may only start after. */
    void cleanup() {
        final CountDownLatch done = new CountDownLatch(1);
        run(() -> {
            try {
                this.sound.cleanup();
            } finally {
                done.countDown();
            }
        });
        try {
            done.await(20L, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
