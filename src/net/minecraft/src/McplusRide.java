package net.minecraft.src;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

/**
 * mcplus: riding in multiplayer without delay. In 1.6.4 the server moves what you ride, so every turn or step showed
 * only after a round trip and three ticks of gliding (a boat moved on both sides and the two drifted apart). Now the
 * rider's game moves horses, boats and steered pigs (the server's own code, run on the client) and tells the server
 * where they are each tick, which checks it like a player's own walking ("MCPLUS|Ride"). What pushes them on the server
 * (mobs, other boats, explosions) is sent to the rider. The server says it can do this with an empty message as you
 * join; vanilla servers and clients keep the old way. Single player is in lockstep already (McplusTickSync) and isn't
 * touched. Minecarts stay with the server: a detector rail may switch the track just ahead of the cart, which the
 * rider's game would hear of too late.
 */
final class McplusRide {
    static final String CHANNEL = "MCPLUS|Ride";
    private static final boolean OFF = Boolean.getBoolean("mcplus.vanillaride");
    /** The connection whose server takes the rider's word. */
    private static NetClientHandler able;
    /** Self-test: positions the server refused, pushes sent to riders. */
    static volatile int refused, pushed;

    /** Server: what an entity's rider last told us. */
    static final class Steer {
        /** ticksExisted at the last position, and at the last refusal sent. */
        int at, refusedAt = -10;
        /** A move of the rider's is being made: only blocks stop it, and falling is worked out after it. */
        boolean moving;
        private boolean knocked;
        /** The speed we gave it; anything more is a push from something else. */
        private double mx, my, mz;
    }

    private McplusRide() {}

    /** Whether the rider decides where this goes. The same answer on both sides, or neither moves it. */
    private static boolean steerable(Entity e) {
        return !e.isDead && (e instanceof EntityBoat
            || e instanceof EntityHorse && ((EntityHorse) e).isHorseSaddled()
            || e instanceof EntityPig && ((EntityPig) e).mcplusSteerable());
    }

    /** Client: this is moved here, not by the server. */
    static boolean here(Entity e) {
        if (able == null || e == null || !e.worldObj.isRemote || !(e.riddenByEntity instanceof EntityClientPlayerMP)) {
            return false;
        }
        return serverAble() && steerable(e);
    }

    /** Client: the server we're on has this too (and it isn't lockstep single player). */
    static boolean serverAble() {
        EntityClientPlayerMP p = Minecraft.getMinecraft().thePlayer;
        return !OFF && able != null && p != null && p.sendQueue == able && !McplusTickSync.on();
    }

    /** Server: a ridden minecart is sent every tick, so the rider's game can glide it less far behind. */
    static boolean everyTick(Entity e) {
        return !OFF && e instanceof EntityMinecart && e.riddenByEntity instanceof EntityPlayer;
    }

    /** Server: someone joined. */
    static void joined(EntityPlayerMP p) {
        p.playerNetServerHandler.sendPacketToPlayer(new Packet250CustomPayload(CHANNEL, new byte[0]));
    }

    /** Client, each tick while riding: where it is now. */
    static void send(EntityClientPlayerMP p) {
        if (here(p.ridingEntity)) {
            p.sendQueue.addToSendQueue(place(p.ridingEntity));
        }
    }

    private static Packet250CustomPayload place(Entity e) {
        try {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            DataOutputStream o = new DataOutputStream(b);
            o.writeInt(e.entityId);
            o.writeDouble(e.posX);
            o.writeDouble(e.posY);
            o.writeDouble(e.posZ);
            o.writeFloat(e.rotationYaw);
            o.writeBoolean(e.onGround);
            o.writeBoolean(e instanceof EntityBoat && ((EntityBoat) e).mcplusCrashed);
            return new Packet250CustomPayload(CHANNEL, b.toByteArray());
        } catch (IOException x) {
            throw new IllegalStateException(x); // written to memory
        }
    }

    private static Packet250CustomPayload push(Entity e, double x, double y, double z) {
        try {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            DataOutputStream o = new DataOutputStream(b);
            o.writeInt(e.entityId);
            o.writeFloat((float) x);
            o.writeFloat((float) y);
            o.writeFloat((float) z);
            return new Packet250CustomPayload(CHANNEL, b.toByteArray());
        } catch (IOException x2) {
            throw new IllegalStateException(x2); // written to memory
        }
    }

    /** Client: the greeting, a push, or where the server put it when it refused a move. */
    static void fromServer(NetClientHandler net, byte[] data) {
        if (data == null || data.length == 0) {
            able = net;
            return;
        }
        EntityClientPlayerMP p = Minecraft.getMinecraft().thePlayer;
        Entity e = p == null ? null : p.ridingEntity;
        try {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(data));
            if (e == null || e.entityId != in.readInt() || !here(e)) {
                return;
            }
            if (data.length == 16) {
                e.addVelocity(in.readFloat(), in.readFloat(), in.readFloat());
            } else {
                e.setPosition(in.readDouble(), in.readDouble(), in.readDouble());
                e.motionX = e.motionY = e.motionZ = 0.0;
            }
        } catch (IOException x) {
            // cut short: ignored
        }
    }

    /** Server: the rider moved what they ride. */
    static void fromClient(EntityPlayerMP p, byte[] data) {
        Entity e = p.ridingEntity;
        if (e == null || data.length != 34) {
            return;
        }
        int id;
        double x, y, z;
        float yaw;
        boolean ground, crashed;
        try {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(data));
            id = in.readInt();
            x = in.readDouble();
            y = in.readDouble();
            z = in.readDouble();
            yaw = in.readFloat();
            ground = in.readBoolean();
            crashed = in.readBoolean();
        } catch (IOException ex) {
            return;
        }
        if (id != e.entityId || e.riddenByEntity != p || !steerable(e) || e instanceof EntityLivingBase && ((EntityLivingBase) e).getHealth() <= 0.0F) {
            return;
        }
        Steer s = e.mcplusSteer;
        if (s == null) {
            s = e.mcplusSteer = new Steer();
        }
        double ox = e.posX, oy = e.posY, oz = e.posZ;
        double dx = x - ox, dy = y - oy, dz = z - oz;
        boolean ok = dx * dx + dy * dy + dz * dz < 100.0; // false for NaN too; as far as a player may go in one step
        if (ok) {
            double mx = e.motionX, my = e.motionY, mz = e.motionZ;
            if (e instanceof EntityHorse) {
                e.stepHeight = 1.0F;
            }
            s.moving = true;
            e.moveEntity(dx, dy, dz);
            s.moving = false;
            e.motionX = mx; // a wall would have taken a push not sent yet
            e.motionY = my;
            e.motionZ = mz;
            double ex = x - e.posX, ey = y - e.posY, ez = z - e.posZ;
            ok = ex * ex + ez * ez < 0.0625 && Math.abs(ey) < 0.5; // stopped by blocks the rider went through?
        }
        if (!ok) {
            e.setPosition(ox, oy, oz);
            refused++;
            if (e.ticksExisted - s.refusedAt >= 10 || e.ticksExisted < s.refusedAt) {
                s.refusedAt = e.ticksExisted;
                p.playerNetServerHandler.sendPacketToPlayer(place(e));
            }
        } else {
            e.setPosition(x, y, z);
            e.onGround = ground;
            e.updateFallState(dy, ground);
        }
        s.at = e.ticksExisted;
        if (e instanceof EntityBoat) {
            if (ok) { // its speed, for the others' splashes and for drifting on when the rider gets off
                e.motionX += dx - s.mx;
                e.motionY += dy - s.my;
                e.motionZ += dz - s.mz;
                s.mx = dx;
                s.my = dy;
                s.mz = dz;
            }
            if (!Float.isNaN(yaw) && !Float.isInfinite(yaw)) {
                e.setRotation(yaw, 0.0F);
            }
            if (crashed) {
                ((EntityBoat) e).mcplusCrash();
            }
        }
        e.updateRiderPosition();
    }

    /** Server: the rider's game has moved this in the last second, so the server doesn't. */
    static boolean byRider(Entity e) {
        Steer s = e.mcplusSteer;
        if (s == null || e.worldObj.isRemote) {
            return false;
        }
        int since = e.ticksExisted - s.at;
        return since >= 0 && since < 20 && e.riddenByEntity instanceof EntityPlayerMP && steerable(e);
    }

    /** Server, instead of moving it: passes on what pushed it since the last tick. */
    static void hold(Entity e) {
        Steer s = e.mcplusSteer;
        if (e.velocityChanged && e instanceof EntityLivingBase) {
            s.knocked = true; // a hit: the tracker sends this speed to everyone, the rider too, after this
            return;
        }
        double x = e.motionX - s.mx, y = e.motionY - s.my, z = e.motionZ - s.mz;
        if (!s.knocked && x * x + y * y + z * z > 1.0E-8) {
            pushed++;
            ((EntityPlayerMP) e.riddenByEntity).playerNetServerHandler.sendPacketToPlayer(push(e, x, y, z));
        }
        s.knocked = false;
        e.motionX = s.mx;
        e.motionY = s.my;
        e.motionZ = s.mz;
    }
}
