package net.minecraft.src;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Self-test (.drop): throws items (Q) and follows where they are drawn, tick by tick: one smooth arc, no jumps, no
 * going back, and at rest where the server has them. First in single player's lockstep, then hosted.
 */
final class McplusDropTest {
    private static final int FLOOR = 180, EACH = 4;
    private static final float[] PITCH = {0.0F, -30.0F, 20.0F, -60.0F, 45.0F, 5.0F, -10.0F, 30.0F};
    private static int step, ticks, thrown;
    private static final Set<Integer> before = new HashSet<Integer>();
    private static double[] end, speed;
    private static double bend, gap, back, off, worstBend, worstGap, worstBack, worstOff;
    private static int late, worstLate, lost;

    private McplusDropTest() {}

    private static EntityItem find(Minecraft mc) {
        for (Object o : mc.theWorld.loadedEntityList) {
            if (o instanceof EntityItem && !((EntityItem) o).isDead && !before.contains(((EntityItem) o).entityId)) {
                return (EntityItem) o;
            }
        }
        return null;
    }

    /** Where RenderItem draws it. */
    private static double[] drawn(EntityItem e, float partial) {
        double f = e.mcplusOffTicks > 0 ? Math.max(0.0F, Math.min(1.0F, (e.mcplusOffTicks - partial) / McplusDropPredict.GLIDE)) : 0.0;
        return new double[] {
            e.lastTickPosX + (e.posX - e.lastTickPosX) * partial + e.mcplusOffX * f,
            e.lastTickPosY + (e.posY - e.lastTickPosY) * partial + e.mcplusOffY * f,
            e.lastTickPosZ + (e.posZ - e.lastTickPosZ) * partial + e.mcplusOffZ * f};
    }

    private static double length(double x, double y, double z) {
        return Math.sqrt(x * x + y * y + z * z);
    }

    private static void report(String when) {
        McplusAutoTest.testLine(String.format(Locale.ROOT, "drop %s: off the arc %.3f, jump between ticks %.3f, backwards %.3f, shown after %d ticks, from the server's place at rest %.3f, lost %d: %s",
            when, worstBend, worstGap, worstBack, worstLate, worstOff, lost,
            worstBend < 0.06 && worstGap < 0.02 && worstBack < 0.02 && worstLate <= 1 && worstOff < 0.05 && lost == 0 ? "PASS" : "FAIL"));
        worstBend = worstGap = worstBack = worstOff = 0.0;
        worstLate = lost = thrown = 0;
    }

    static boolean tick(final Minecraft mc) {
        final WorldServer w = mc.getIntegratedServer().worldServerForDimension(0);
        final EntityClientPlayerMP p = mc.thePlayer;
        ticks++;
        switch (step) {
            case 0:
                if (ticks == 1) {
                    McplusAutoTest.testLine("explosion picture with pack " + mc.gameSettings.skin + ": " + EntityLargeExplodeFX.mcplusTexture());
                    p.sendChatMessage("/tp 20.5 " + (FLOOR + 1) + " 20.5");
                    p.capabilities.isFlying = true;
                }
                p.motionY = 0.0;
                if (ticks == 60) {
                    w.mcplusTasks.add(() -> {
                        for (int x = 0; x < 41; x++) {
                            for (int z = 0; z < 41; z++) {
                                w.setBlock(x, FLOOR - 1, z, Block.stone.blockID, 0, 2);
                            }
                        }
                        EntityPlayerMP sp = (EntityPlayerMP) w.playerEntities.get(0);
                        sp.inventory.mainInventory[0] = new ItemStack(Item.pickaxeStone);
                    });
                }
                if (ticks == 100) {
                    step = 1;
                    ticks = 0;
                }
                break;
            case 1:
                p.inventory.currentItem = 0;
                if (ticks == 1) {
                    w.mcplusTasks.add(() -> ((EntityPlayerMP) w.playerEntities.get(0)).inventory.mainInventory[0] = new ItemStack(Item.pickaxeStone));
                }
                if (ticks < 15) {
                    p.rotationYaw = thrown * 45.0F + 10.0F;
                    p.rotationPitch = PITCH[thrown % EACH];
                    break;
                }
                if (ticks == 15) {
                    before.clear();
                    for (Object o : mc.theWorld.loadedEntityList) {
                        before.add(((Entity) o).entityId);
                    }
                    end = speed = null;
                    bend = gap = back = off = 0.0;
                    late = 0;
                    p.dropOneItem(false);
                    break;
                }
                if (ticks < 100) {
                    EntityItem e = find(mc);
                    if (e == null) {
                        late++;
                        if (end != null) {
                            lost++;
                        }
                    } else {
                        sample(e);
                    }
                    break;
                }
                EntityItem mine = find(mc);
                Entity real = mine == null ? null : w.getEntityByID(mine.entityId);
                off = real == null ? 99.0 : length(mine.posX - real.posX, mine.posY - real.posY, mine.posZ - real.posZ);
                McplusAutoTest.testLine(String.format(Locale.ROOT, "  throw %d pitch %.0f: arc %.3f jump %.3f back %.3f late %d rest %.3f", thrown, PITCH[thrown % EACH], bend, gap, back, late, off));
                worstBend = Math.max(worstBend, bend);
                worstGap = Math.max(worstGap, gap);
                worstBack = Math.max(worstBack, back);
                worstOff = Math.max(worstOff, off);
                worstLate = Math.max(worstLate, late);
                w.mcplusTasks.add(() -> {
                    for (Object o : w.loadedEntityList) {
                        if (o instanceof EntityItem) {
                            ((EntityItem) o).setDead();
                        }
                    }
                });
                ticks = 0;
                if (++thrown == EACH) {
                    report(mc.getIntegratedServer().getPublic() ? "hosted" : "single player");
                    if (mc.getIntegratedServer().getPublic()) {
                        return true;
                    }
                    mc.getIntegratedServer().shareToLAN(EnumGameType.CREATIVE, true);
                }
                break;
            default:
                return true;
        }
        return false;
    }

    private static void sample(EntityItem e) {
        double[] from = drawn(e, 0.0F), to = drawn(e, 1.0F);
        double[] v = {to[0] - from[0], to[1] - from[1], to[2] - from[2]};
        if (end != null) {
            gap = Math.max(gap, length(from[0] - end[0], from[1] - end[1], from[2] - end[2]));
            v = new double[] {to[0] - end[0], to[1] - end[1], to[2] - end[2]};
            if (speed != null) {
                if (to[1] - FLOOR > 0.6) { // still in the air: only gravity and drag
                    bend = Math.max(bend, length(v[0] - speed[0] * 0.98, v[1] - (speed[1] - 0.04) * 0.98, v[2] - speed[2] * 0.98));
                }
                back = Math.max(back, -(v[0] * speed[0] + v[2] * speed[2]) / Math.max(0.01, Math.hypot(speed[0], speed[2])));
            }
            speed = v;
        }
        if (Boolean.getBoolean("mcplus.autotest.droplog") && ticks < 45) {
            McplusAutoTest.testLine(String.format(Locale.ROOT, "tick %d id%d y %.3f v %.3f %.3f %.3f off%d", ticks, e.entityId, to[1], v[0], v[1], v[2], e.mcplusOffTicks));
        }
        end = to;
    }
}
