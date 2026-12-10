package net.minecraft.src;

import java.util.ArrayList;
import java.util.List;

/**
 * mcplus: throwing an item (Q) shows it at once. Vanilla waited for the server to make the item and send it
 * back, a tick or more later (more online), so throwing felt slow. The item shown at once flies the same way
 * the server's will (minus its small random spread); when the server's item arrives it takes over, drawn
 * gliding from where the early one was so nothing jumps.
 */
final class McplusDropPredict {
    /** Ticks over which the real item glides from the early one's place to its own. */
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

    /** A real item arrived from the server: if it is one we showed early, it takes over. */
    static void arrived(EntityItem real) {
        for (int i = 0; i < waiting.size(); i++) {
            Early e = waiting.get(i);
            if (e.worldObj != real.worldObj || e.isDead) {
                continue;
            }
            double dx = real.posX - e.startX, dy = real.posY - e.startY, dz = real.posZ - e.startZ;
            if (dx * dx + dy * dy + dz * dz < 1.0) {
                waiting.remove(i);
                real.mcplusOffX = e.posX - real.posX;
                real.mcplusOffY = e.posY - real.posY;
                real.mcplusOffZ = e.posZ - real.posZ;
                real.mcplusOffTicks = (int) GLIDE;
                real.hoverStart = e.hoverStart;
                real.age = e.age;
                e.setDead();
                ((WorldClient) e.worldObj).removeEntityFromWorld(e.entityId);
                return;
            }
        }
    }
}
