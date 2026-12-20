package net.minecraft.src;

import net.minecraft.server.MinecraftServer;

/** Self-test (.spectator): through the ground, fly speed, nothing touched or hurt, a mob's eyes, unseen by others, and back. */
final class McplusSpectatorTest {
    private static int step;
    private static int ticks;
    private static McplusTestBot bot;
    private static EntityPlayerMP sp;
    private static EntityCow cow;
    private static int bx, by, bz, id;
    private static double deep;
    private static volatile boolean ready;

    private McplusSpectatorTest() {}

    private static void check(String what, boolean ok) {
        McplusAutoTest.testLine("spectator: " + what + (ok ? ": PASS" : ": FAIL"));
    }

    private static boolean seenByBot() {
        EntityTrackerEntry e = (EntityTrackerEntry) sp.getServerForPlayer().getEntityTracker().trackedEntityIDs.lookup(sp.entityId);
        return e != null && !e.trackingPlayers.isEmpty();
    }

    private static void next() {
        step++;
        ticks = 0;
    }

    static boolean tick(Minecraft mc) {
        final EntityClientPlayerMP p = mc.thePlayer;
        ticks++;
        if (bot != null) {
            bot.tick();
        }
        switch (step) {
            case 0:
                sp = (EntityPlayerMP) MinecraftServer.getServer().worldServers[0].playerEntities.get(0);
                try {
                    bot = new McplusTestBot("Watcher", Integer.parseInt(mc.getIntegratedServer().shareToLAN(EnumGameType.CREATIVE, true)), 4000000);
                } catch (Exception e) {
                    check("test bot joins (" + e + ")", false);
                    return true;
                }
                next();
                break;
            case 1:
                if (ticks == 100) {
                    check("seen by others before", seenByBot());
                    p.sendChatMessage("/gamemode spectator");
                } else if (ticks == 120) {
                    check("on, both sides", p.mcplusSpectator() && sp.mcplusSpectator() && p.noClip && sp.noClip && p.capabilities.isFlying && sp.capabilities.isFlying && sp.isInvisible());
                    check("not seen by others", !seenByBot());
                    check("no mobs, orbs or doors for it", sp.worldObj.getClosestPlayerToEntity(sp, 10.0) != sp && !sp.canBeCollidedWith() && !sp.canBePushed());
                    float was = p.capabilities.getFlySpeed();
                    int slot = p.inventory.currentItem;
                    p.inventory.changeCurrentItem(120);
                    check("scrolling makes it faster, same slot", p.capabilities.getFlySpeed() > was && slot == p.inventory.currentItem);
                    deep = Math.max(12.0, p.posY - 45.0);
                    next();
                }
                break;
            case 2: // straight down through the ground
                if (p.posY > deep) {
                    p.motionY = -1.0;
                    ticks = 0;
                } else {
                    p.motionX = p.motionY = p.motionZ = 0.0;
                }
                if (ticks == 20) {
                    check("through the ground, the server agrees", Math.abs(sp.posY + 1.62 - p.posY) < 0.6 && p.posY < deep + 1.0);
                    check("not hurt", sp.getHealth() == sp.getMaxHealth() && !sp.attackEntityFrom(DamageSource.outOfWorld, 4.0F));
                    McplusAutoTest.wantShot = true;
                    bx = MathHelper.floor_double(p.posX);
                    by = MathHelper.floor_double(p.posY) - 2;
                    bz = MathHelper.floor_double(p.posZ);
                    id = sp.worldObj.getBlockId(bx, by, bz);
                    sp.capabilities.isCreativeMode = false;
                    p.sendQueue.addToSendQueue(new Packet14BlockDig(0, bx, by, bz, 1));
                    p.sendQueue.addToSendQueue(new Packet14BlockDig(2, bx, by, bz, 1));
                } else if (ticks == 60) {
                    check("breaks nothing (block " + id + ")", sp.worldObj.getBlockId(bx, by, bz) == id);
                    ready = false;
                    final WorldServer w = sp.getServerForPlayer();
                    w.mcplusTasks.add(() -> {
                        int x = MathHelper.floor_double(sp.posX), z = MathHelper.floor_double(sp.posZ);
                        cow = new EntityCow(w);
                        cow.setLocationAndAngles(x + 0.5, w.getHeightValue(x, z) + 1.0, z + 0.5, 0.0F, 0.0F);
                        w.spawnEntityInWorld(cow);
                        ready = true;
                    });
                    next();
                }
                break;
            case 3:
                if (ticks == 40) {
                    Entity e = ready ? mc.theWorld.getEntityByID(cow.entityId) : null;
                    check("cow is there", e != null);
                    if (e == null) {
                        return true;
                    }
                    mc.objectMouseOver = new MovingObjectPosition(e);
                    McplusSpectator.click(mc);
                } else if (ticks == 80) {
                    EntityLivingBase t = McplusSpectator.target;
                    check("sees through its eyes", t != null && Math.abs(p.posX - t.posX) < 0.1 && Math.abs(p.posY - t.posY - t.getEyeHeight()) < 0.1 && sp.getDistanceToEntity(cow) < 3.0);
                    McplusAutoTest.wantShot = true;
                } else if (ticks == 100) {
                    p.sendChatMessage("/gamemode 1");
                } else if (ticks == 130) {
                    check("off again", McplusSpectator.target == null && !p.noClip && !sp.noClip && !sp.isInvisible() && sp.canBeCollidedWith() && p.capabilities.isCreativeMode);
                    check("seen by others again", seenByBot());
                    bot.quit();
                    return true;
                }
                break;
            default:
                return true;
        }
        return false;
    }
}
