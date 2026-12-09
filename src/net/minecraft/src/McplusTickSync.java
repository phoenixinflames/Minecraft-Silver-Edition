package net.minecraft.src;

import net.minecraft.server.MinecraftServer;

/**
 * mcplus: single player ticks in lockstep, as it did before 1.3 (the idea of the Smooth Singleplayer mod).
 *
 * Since 1.3 single player runs a server on its own thread with its own clock. The two clocks drift, so a client
 * tick saw the server's moves from zero, one or two server ticks: mobs, items and projectiles stuttered and
 * were several ticks behind. Now, in single player that isn't hosted:
 * - the server runs one tick after each client tick (it waits for it; if the client stalls for 250 ms, e.g. a
 *   dragged window, the server goes back to its own clock until the client ticks again);
 * - the client's next tick waits for that tick, and reads its packets before moving entities, so every client
 *   tick shows exactly one server tick. Frames keep being drawn meanwhile ({@link #holdTick}): a slow server
 *   tick pauses the world for a moment (as single player did before 1.3) instead of stalling the screen; after
 *   250 ms the client ticks anyway;
 * - the server reads the player's packets before ticking the world (vanilla: after), so a hit or a move
 *   shows one tick sooner;
 * - entities are sent every tick and shown exactly one tick behind ({@link #moveTo}), instead of three to five;
 * - after the ticks of a frame, the frame's partial tick is brought up to date ({@link Timer#mcplusCatchUp()}).
 * Hosted worlds, multiplayer and vanilla clients/servers keep vanilla timing.
 * -Dmcplus.vanillasync=true turns all of this off (for comparisons).
 */
public final class McplusTickSync {
    static final boolean OFF = Boolean.getBoolean("mcplus.vanillasync");
    private static final long CLIENT_HOLD_NS = 250_000_000L;
    private static final long SERVER_WAIT_NS = 250_000_000L;

    private static final Object LOCK = new Object();
    /** Client ticks that allowed a server tick, server ticks started for them, server ticks finished. */
    private static long granted, started, finished;
    /** The client is in a single player world that isn't hosted. */
    private static volatile boolean clientOn;
    /** The server is following the client's ticks. */
    private static volatile boolean serverOn;

    /** Self-test numbers: time client ticks were held back, ticks held, client tick time, client ticks. */
    static long heldNs, holds, tickNs, ticks;
    private static long holdSince, tickStart;

    private McplusTickSync() {}

    /** Client: in lockstep with our own server. */
    static boolean on() {
        return clientOn;
    }

    /** Client: ticks to move an entity to a position the server sent (vanilla 3, to hide uneven arrivals). */
    static int steps() {
        return clientOn ? 1 : 3;
    }

    /**
     * Client: the server moved an entity. Mobs and vehicles glide there (in one tick in lockstep, else three, as
     * vanilla did to hide uneven arrivals). Arrows, items, fireballs etc. run their own physics on the client:
     * in lockstep they get the server's position after that update ({@link #finishMove}), so they too are drawn
     * one tick behind instead of a tick ahead on their own guess (an arrow went into a mob it bounced off).
     */
    static void moveTo(Entity e, double x, double y, double z, float yaw, float pitch) {
        if (clientOn && !(e instanceof EntityLivingBase) && !(e instanceof EntityMinecart) && !(e instanceof EntityBoat)) {
            e.mcplusMoving = true;
            e.mcplusMoveX = x;
            e.mcplusMoveY = y;
            e.mcplusMoveZ = z;
            e.mcplusMoveYaw = yaw;
            e.mcplusMovePitch = pitch;
        } else {
            e.setPositionAndRotation2(x, y, z, yaw, pitch, steps());
        }
    }

    /** Client, after an entity's update: the position the server sent for this tick. */
    static void finishMove(Entity e) {
        if (e.mcplusMoving) {
            e.mcplusMoving = false;
            e.setPositionAndRotation2(e.mcplusMoveX, e.mcplusMoveY, e.mcplusMoveZ, e.mcplusMoveYaw, e.mcplusMovePitch, 1);
        }
    }

    /** Server: send every entity every tick, and every small move or turn. */
    static boolean everyTick(World w) {
        return serverOn && w instanceof WorldServer && !w.isRemote;
    }

    /** Server: read the players' packets before ticking the worlds. */
    public static boolean inputsFirst() {
        return serverOn;
    }

    /**
     * Client thread, before each tick of a frame: true while the server is still on the tick our last tick
     * allowed. The frame is then drawn without ticking, and the tick runs in a later frame.
     */
    static boolean holdTick() {
        synchronized (LOCK) {
            long now = System.nanoTime();
            if (!clientOn || !serverOn || finished >= granted) {
                if (holdSince != 0L) {
                    heldNs += now - holdSince;
                    holdSince = 0L;
                }
                return false;
            }
            if (holdSince == 0L) {
                holdSince = now;
                holds++;
            }
            if (now - holdSince < CLIENT_HOLD_NS) {
                return true;
            }
            heldNs += now - holdSince; // the server is far behind: tick anyway, as vanilla always did
            holdSince = 0L;
            return false;
        }
    }

    /** Client thread, before entities move: the server's packets for the tick our last tick allowed. */
    static void beforeEntities(Minecraft mc) {
        if (clientOn && mc.getNetHandler() != null) {
            tickStart = System.nanoTime();
            ticks++;
            mc.getNetHandler().processReadPackets();
        }
    }

    /** Client thread, end of every tick: let the server run its tick. */
    static void afterTick(Minecraft mc) {
        boolean on = !OFF && mc.isIntegratedServerRunning() && mc.theWorld != null && mc.getIntegratedServer() != null
            && !mc.getIntegratedServer().getPublic();
        synchronized (LOCK) {
            clientOn = on;
            if (on && tickStart != 0L) {
                tickNs += System.nanoTime() - tickStart;
                tickStart = 0L;
            }
            if (on) {
                granted++;
            }
            LOCK.notifyAll();
        }
    }

    /**
     * Server thread, main loop: wait for the client's tick. True: run one tick now (then call {@link #serverDone()});
     * false: use the server's own clock.
     */
    public static boolean serverTurn(MinecraftServer s) {
        synchronized (LOCK) {
            if (!clientOn || !(s instanceof IntegratedServer)) {
                if (serverOn) {
                    serverOn = false;
                    LOCK.notifyAll();
                }
                return false;
            }
            if (!serverOn) {
                serverOn = true;
                started = finished = granted; // follow from the client's next tick
            }
            long end = System.nanoTime() + SERVER_WAIT_NS;
            while (started >= granted) {
                long left = end - System.nanoTime();
                if (left <= 0L || !clientOn || !s.isServerRunning()) {
                    return false; // the client stalled (or left): our own clock meanwhile
                }
                sleepUpTo(left);
            }
            started = Math.max(started + 1, granted - 10); // after a long client stall, don't replay more than 10
            return true;
        }
    }

    /** Server thread: the tick {@link #serverTurn} allowed is done. */
    public static void serverDone() {
        synchronized (LOCK) {
            finished = started;
            LOCK.notifyAll();
        }
    }

    private static void sleepUpTo(long nanos) {
        try {
            LOCK.wait(Math.max(1L, nanos / 1_000_000L), 0);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
