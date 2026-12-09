package net.minecraft.src;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

/**
 * mcplus: projectiles that look where they really are.
 *
 * Vanilla sent fireballs (ghast, blaze, wither skulls) every 10 ticks and arrows every 20 without their speed, and
 * the client guessed in between. A punched fireball got a new direction on the server only, so on screen it
 * kept curving back at you; an arrow hitting a mob bounced off on screen even when the server said it hit.
 * Now they are sent every tick with their speed, a fireball's acceleration is sent when it is punched and every
 * 4 ticks ("MCPLUS|Accel", ignored by vanilla clients; the client still shows its own punch at once, and this
 * corrects it if the server disagreed), and clients leave arrow hits on entities to the server.
 * -Dmcplus.vanillaprojectiles=true turns this off (for the self-test comparison).
 */
final class McplusProjectiles {
    static final boolean VANILLA = Boolean.getBoolean("mcplus.vanillaprojectiles");
    static final String CHANNEL = "MCPLUS|Accel";

    private McplusProjectiles() {}

    /** Tracker update interval (ticks) and velocity updates for projectiles; null for everything else. */
    static Object[] tracking(Entity e) {
        if (VANILLA) {
            return null;
        }
        if (e instanceof EntityArrow || e instanceof EntityFireball) {
            return new Object[] {1, true};
        }
        if (e instanceof EntityThrowable) {
            return new Object[] {2, true};
        }
        return null;
    }

    /** Server: a fireball changed direction (punched): tell the clients its new acceleration. */
    static void sendAccel(EntityFireball f) {
        if (VANILLA || f.worldObj.isRemote || !(f.worldObj instanceof WorldServer)) {
            return;
        }
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (DataOutputStream o = new DataOutputStream(b)) {
            o.writeInt(f.entityId);
            o.writeDouble(f.accelerationX);
            o.writeDouble(f.accelerationY);
            o.writeDouble(f.accelerationZ);
            o.writeDouble(f.motionX);
            o.writeDouble(f.motionY);
            o.writeDouble(f.motionZ);
        } catch (IOException e) {
            return;
        }
        ((WorldServer) f.worldObj).getEntityTracker().sendPacketToAllPlayersTrackingEntity(f, new Packet250CustomPayload(CHANNEL, b.toByteArray()));
    }

    /**
     * Client: the player punched this fireball. In single player (lockstep) it flies the new way at once: what the
     * server sent for this tick still describes the old path, so it is ignored ({@link #punchedThisTick}); next
     * tick brings the server's answer, which corrects it if the server saw something else.
     */
    static void punched(EntityFireball f) {
        long t = McplusTickSync.clientTick();
        if (!VANILLA && t >= 0L) {
            f.mcplusPunchTick = t;
            f.mcplusMoving = false;
        }
    }

    /** Client: a server update for this entity that predates the player's punch in this tick. */
    static boolean punchedThisTick(Entity e) {
        return e instanceof EntityFireball && ((EntityFireball) e).mcplusPunchTick == McplusTickSync.clientTick() && ((EntityFireball) e).mcplusPunchTick >= 0L;
    }

    /** Client: the server's new acceleration for a fireball. */
    static void receiveAccel(World w, byte[] data) {
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(data))) {
            Entity e = w.getEntityByID(in.readInt());
            if (e instanceof EntityFireball && !punchedThisTick(e)) {
                EntityFireball f = (EntityFireball) e;
                f.accelerationX = in.readDouble();
                f.accelerationY = in.readDouble();
                f.accelerationZ = in.readDouble();
                f.motionX = in.readDouble();
                f.motionY = in.readDouble();
                f.motionZ = in.readDouble();
            }
        } catch (IOException e) {
            // ignore a broken packet
        }
    }
}
