package net.minecraft.src;

import org.lwjgl.opengl.GL11;

/**
 * mcplus: the console editions' "paperdoll": a small model of you (and what you ride) in the top left corner.
 * Option Paperdoll: OFF, Auto (shows while you sprint, sneak, fly, jump, fall, ride, eat or get hurt,
 * and for a moment after), Always.
 */
final class McplusPaperdoll {
    private static long lastActive;

    private McplusPaperdoll() {}

    static void draw(Minecraft mc, float partial) {
        EntityClientPlayerMP p = mc.thePlayer;
        if (McplusOptions.paperdoll == 0 || p == null || mc.currentScreen != null || mc.gameSettings.showDebugInfo) {
            return;
        }
        long now = System.currentTimeMillis();
        boolean active = p.isSprinting() || p.isSneaking() || p.capabilities.isFlying || p.ridingEntity != null
            || !p.onGround && !p.isInWater() && !p.isOnLadder() || p.isUsingItem() || p.hurtTime > 0;
        if (active) {
            lastActive = now;
        }
        if (McplusOptions.paperdoll == 1 && now - lastActive > 1500L) {
            return;
        }
        GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        if (p.ridingEntity != null) {
            mounted(26, 52, 13, p, p.ridingEntity, partial);
        } else {
            model(20, 50, 16, p, partial); // a little smaller than the inventory's model
        }
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
    }

    /** You on your mount, both posed as in the world; the whole scene is turned so the mount always faces the same way. */
    private static void mounted(int x, int y, int scale, EntityLivingBase e, Entity mount, float partial) {
        EntityLivingBase facing = mount instanceof EntityLivingBase ? (EntityLivingBase) mount : e; // carts and boats: your body
        float yaw = turn(facing.prevRenderYawOffset, facing.renderYawOffset, partial);
        GL11.glEnable(GL11.GL_COLOR_MATERIAL);
        GL11.glPushMatrix();
        GL11.glTranslatef(x, y, 50.0F);
        GL11.glScalef(-scale, scale, scale);
        GL11.glRotatef(180.0F, 0.0F, 0.0F, 1.0F);
        GL11.glRotatef(135.0F, 0.0F, 1.0F, 0.0F);
        RenderHelper.enableStandardItemLighting();
        GL11.glRotatef(-135.0F, 0.0F, 1.0F, 0.0F);
        GL11.glRotatef(yaw - SHOWN, 0.0F, 1.0F, 0.0F);
        RenderManager.instance.playerViewY = 180.0F;
        float mountYaw = turn(mount.prevRotationYaw, mount.rotationYaw, partial);
        RenderManager.instance.getEntityRenderObject(mount).doRender(mount, 0.0, mount.yOffset, 0.0, mountYaw, partial);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        double seat = mount.yOffset + mount.getMountedYOffset() + e.getYOffset(); // as Entity.updateRiderPosition
        RenderManager.instance.getEntityRenderObject(e).doRender(e, 0.0, seat, 0.0, yaw, partial);
        GL11.glPopMatrix();
        after();
    }

    private static float turn(float from, float to, float partial) {
        return from + MathHelper.wrapAngleTo180_float(to - from) * partial;
    }

    /** The body turned a little to the right, like the console editions. */
    private static final float SHOWN = -30.0F;

    /** Like the inventory's model, but the head turns and nods with where you look. */
    private static void model(int x, int y, int scale, EntityLivingBase e, float partial) {
        GL11.glEnable(GL11.GL_COLOR_MATERIAL);
        GL11.glPushMatrix();
        GL11.glTranslatef(x, y, 50.0F);
        GL11.glScalef(-scale, scale, scale);
        GL11.glRotatef(180.0F, 0.0F, 0.0F, 1.0F);
        float body = e.renderYawOffset;
        float prevBody = e.prevRenderYawOffset;
        float yaw = e.rotationYaw;
        float pitch = e.rotationPitch;
        float prevPitch = e.prevRotationPitch;
        float head = e.rotationYawHead;
        float prevHead = e.prevRotationYawHead;
        float headTurn = MathHelper.wrapAngleTo180_float(head - body);
        float look = prevPitch + (pitch - prevPitch) * partial;
        GL11.glRotatef(135.0F, 0.0F, 1.0F, 0.0F);
        RenderHelper.enableStandardItemLighting();
        GL11.glRotatef(-135.0F, 0.0F, 1.0F, 0.0F);
        e.renderYawOffset = e.prevRenderYawOffset = SHOWN;
        e.rotationYaw = SHOWN;
        e.rotationYawHead = e.prevRotationYawHead = SHOWN + Math.max(-70.0F, Math.min(70.0F, headTurn));
        e.rotationPitch = e.prevRotationPitch = look;
        GL11.glTranslatef(0.0F, e.yOffset, 0.0F);
        RenderManager.instance.playerViewY = 180.0F;
        RenderManager.instance.renderEntityWithPosYaw(e, 0.0, 0.0, 0.0, 0.0F, 1.0F);
        e.renderYawOffset = body;
        e.prevRenderYawOffset = prevBody;
        e.rotationYaw = yaw;
        e.rotationPitch = pitch;
        e.prevRotationPitch = prevPitch;
        e.rotationYawHead = head;
        e.prevRotationYawHead = prevHead;
        GL11.glPopMatrix();
        after();
    }

    private static void after() {
        RenderHelper.disableStandardItemLighting();
        GL11.glDisable(32826);
        OpenGlHelper.setActiveTexture(OpenGlHelper.lightmapTexUnit);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
    }
}
