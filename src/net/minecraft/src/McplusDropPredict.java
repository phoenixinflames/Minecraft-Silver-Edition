package net.minecraft.src;

import java.util.ArrayList;
import java.util.List;

/**
 * mcplus: throwing an item (Q) shows it at once. Vanilla waited for the server to make the item and send it
 * back, a tick or more later (more online), so throwing felt slow. The item shown at once flies the same way
 * the server's will (minus its small random spread). When the server's item arrives (a tick or more behind) it is
 * moved on by as many ticks as the early one has flown, takes over, and flies the rest by itself: following the
 * server's positions pulled it back mid-air (slowed or jittering, up to 1.10). Once it lies still it goes by the
 * server's place again. Checked by the self-test .drop.
 */
final class McplusDropPredict {
    /**
     * Ticks an item has to lie still before it goes by the server again: by then the server's lies still too and has
     * sent its place (hosted/online that is only every 20 ticks). An item that keeps moving does after LONGEST.
     */
    private static final int STILL = 5, STILL_ONLINE = 40, LONGEST = 200;
    /** Ticks over which an item glides from where it was drawn to its own place. */
    static final float GLIDE = 6.0F;
    private static final List<Early> waiting = new ArrayList<Early>();
    private static int nextId = -3000000;

    private McplusDropPredict() {}

    /** The item drawn until the server's arrives; gone after 2 s if it never does. */
    private static final class Early extends EntityItem {
        final double startX, startY, startZ;

        Early(World w, double x, double y, double z, ItemStack s) {
            super(w, x, y, z, s);
            this.startX = x;
            this.startY = y;
            this.startZ = z;
        }

        @Override
        public void onUpdate() {
            super.onUpdate();
            if (this.age > 40) {
                this.setDead();
                waiting.remove(this);
            }
        }
    }

    /** Each tick of an item flying by itself: once it lies still, back to the server's place (gliding there if it differs). */
    static void alone(EntityItem i) {
        i.mcplusAlone++;
        boolean still = i.onGround && i.motionX * i.motionX + i.motionZ * i.motionZ < 1.0E-4;
        i.mcplusStill = still ? i.mcplusStill + 1 : 0;
        if (i.mcplusStill < (McplusTickSync.on() ? STILL : STILL_ONLINE) && i.mcplusAlone < LONGEST) {
            return;
        }
        i.mcplusAlone = 0;
        double dx = i.posX - i.mcplusServerX, dy = i.posY - i.mcplusServerY, dz = i.posZ - i.mcplusServerZ;
        if (!McplusTickSync.on() && dx * dx + dy * dy + dz * dz < 0.15 * 0.15) {
            return; // hosted/online the server leaves out moves under 1/8 block: ours is as good
        }
        i.setPosition(i.mcplusServerX, i.mcplusServerY, i.mcplusServerZ);
        i.lastTickPosX = i.prevPosX = i.posX;
        i.lastTickPosY = i.prevPosY = i.posY;
        i.lastTickPosZ = i.prevPosZ = i.posZ;
        i.mcplusOffX = dx;
        i.mcplusOffY = dy;
        i.mcplusOffZ = dz;
        i.mcplusOffTicks = (int) GLIDE;
    }

    static void predict(EntityClientPlayerMP p, boolean all) {
        ItemStack held = p.inventory.getCurrentItem();
        if (held == null || held.stackSize <= 0 || p.worldObj == null || McplusAutoTest.ENABLED && Boolean.getBoolean("mcplus.nodroppredict")) {
            return;
        }
        ItemStack s = held.copy();
        s.stackSize = all ? held.stackSize : 1;
        // as EntityPlayer.dropPlayerItemWithRandomChoice on the server (mcplusDropY), without the random spread
        Early e = new Early(p.worldObj, p.posX, EntityPlayer.mcplusDropY(p), p.posZ, s);
        float yaw = p.rotationYaw / 180.0F * (float) Math.PI;
        float pitch = p.rotationPitch / 180.0F * (float) Math.PI;
        e.motionX = -MathHelper.sin(yaw) * MathHelper.cos(pitch) * 0.3F;
        e.motionZ = MathHelper.cos(yaw) * MathHelper.cos(pitch) * 0.3F;
        e.motionY = -MathHelper.sin(pitch) * 0.3F + 0.1F;
        e.delayBeforeCanPickup = 40;
        ((WorldClient) p.worldObj).addEntityToWorld(nextId--, e);
        waiting.add(e);
    }

    /** A real item arrived from the server, with its speed: if it is one we showed early, it takes over. */
    static void arrived(EntityItem real) {
        for (int i = 0; i < waiting.size(); i++) {
            Early e = waiting.get(i);
            if (e.worldObj != real.worldObj || e.isDead) {
                continue;
            }
            double dx = real.posX - e.startX, dy = real.posY - e.startY, dz = real.posZ - e.startZ;
            if (dx * dx + dy * dy + dz * dz < 1.0) {
                waiting.remove(i);
                real.mcplusServerX = real.posX;
                real.mcplusServerY = real.posY;
                real.mcplusServerZ = real.posZ;
                for (int t = 0; t < e.age; t++) {
                    real.lastTickPosX = real.posX;
                    real.lastTickPosY = real.posY;
                    real.lastTickPosZ = real.posZ;
                    real.onUpdate();
                }
                real.mcplusOffX = e.posX - real.posX;
                real.mcplusOffY = e.posY - real.posY;
                real.mcplusOffZ = e.posZ - real.posZ;
                real.lastTickPosX = e.lastTickPosX - real.mcplusOffX; // drawn from exactly where the early one was
                real.lastTickPosY = e.lastTickPosY - real.mcplusOffY;
                real.lastTickPosZ = e.lastTickPosZ - real.mcplusOffZ;
                real.mcplusOffTicks = (int) GLIDE + (McplusTickSync.on() ? 1 : 0); // in lockstep it still updates this tick
                real.ticksExisted = e.ticksExisted; // 0 is drawn standing still (RenderManager)
                real.mcplusAlone = 1;
                real.hoverStart = e.hoverStart;
                e.setDead();
                ((WorldClient) e.worldObj).removeEntityFromWorld(e.entityId);
                return;
            }
        }
    }
}
