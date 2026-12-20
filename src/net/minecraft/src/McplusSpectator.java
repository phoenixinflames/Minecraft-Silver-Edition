package net.minecraft.src;

/**
 * mcplus: Spectator mode, this player's side: fly speed on the scroll wheel, and seeing through a mob's or player's
 * eyes (left click one; sneak stops). The player goes along with it, so land loads and the camera needs nothing new.
 * The mode itself is EnumGameType.SPECTATOR and EntityPlayer.mcplusSpectator().
 */
final class McplusSpectator {
    /** Whose eyes you see through, or null. */
    static EntityLivingBase target;

    private McplusSpectator() {}

    static void scroll(EntityPlayer p, int by) {
        float now = Math.max(0.005F, Math.min(0.2F, p.capabilities.getFlySpeed() + (by > 0 ? 0.005F : -0.005F)));
        p.capabilities.setFlySpeed(now);
        Minecraft.getMinecraft().ingameGUI.func_110326_a("Fly Speed: " + Math.round(now * 2000.0F) + "%", false);
    }

    /** Left click. */
    static void click(Minecraft mc) {
        MovingObjectPosition at = mc.objectMouseOver;
        if (target == null && at != null && at.typeOfHit == EnumMovingObjectType.ENTITY && at.entityHit instanceof EntityLivingBase) {
            target = (EntityLivingBase) at.entityHit;
            mc.ingameGUI.func_110326_a("Viewing " + target.getTranslatedEntityName() + ". Press "
                + GameSettings.getKeyDisplayString(mc.gameSettings.keyBindSneak.keyCode) + " to stop", false);
        }
    }

    /** After everything in the world has moved. */
    static void tick(EntityPlayerSP p) {
        EntityLivingBase t = target;
        if (t == null) {
            return;
        }
        if (!p.mcplusSpectator() || t.isDead || t.worldObj != p.worldObj || p.movementInput.sneak) {
            target = null;
            return;
        }
        double up = t instanceof EntityPlayer ? 1.62 : t.getEyeHeight() - t.yOffset;
        p.setPosition(t.posX, t.posY + up, t.posZ);
        p.prevPosX = t.prevPosX;
        p.prevPosY = t.prevPosY + up;
        p.prevPosZ = t.prevPosZ;
        p.lastTickPosX = t.lastTickPosX;
        p.lastTickPosY = t.lastTickPosY + up;
        p.lastTickPosZ = t.lastTickPosZ;
        p.rotationYaw = t.rotationYawHead;
        p.prevRotationYaw = t.prevRotationYawHead;
        p.rotationPitch = t.rotationPitch;
        p.prevRotationPitch = t.prevRotationPitch;
        p.motionX = p.motionY = p.motionZ = 0.0;
    }

    /** Not drawn: the head you look out of, and yourself inside it. */
    static boolean hides(Entity e) {
        Minecraft mc = Minecraft.getMinecraft();
        return target != null && (e == mc.thePlayer || e == target && mc.gameSettings.thirdPersonView == 0);
    }

    /** The camera is in solid ground: what it can't see can't be worked out from there, so nothing is left out. */
    static boolean inSolid(double x, double y, double z) {
        EntityPlayer p = Minecraft.getMinecraft().thePlayer;
        return p != null && p.mcplusSpectator()
            && Block.opaqueCubeLookup[p.worldObj.getBlockId(MathHelper.floor_double(x), MathHelper.floor_double(y), MathHelper.floor_double(z))];
    }
}
