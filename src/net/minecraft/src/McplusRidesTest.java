package net.minecraft.src;

import net.minecraft.server.MinecraftServer;

/**
 * Self-test (.rides, with -Dmcplus.vanillasync=true; -Dmcplus.netdelay=ms each way): a boat, a pig and a minecart the
 * multiplayer way: ticks from the key to moving, and both sides agreeing. -Dmcplus.vanillaride=true: the old way.
 */
final class McplusRidesTest {
    private static final boolean NEW = !Boolean.getBoolean("mcplus.vanillaride");
    private static final int DELAY = Integer.getInteger("mcplus.netdelay", 0);
    private static int step, x0, z0, ticks;
    private static long at;
    private static double from, gap, jump, last;
    private static float yaw;
    private static volatile Entity server;
    private static EntityPlayerMP sp;

    private McplusRidesTest() {}

    private static void next() {
        step++;
        ticks = 0;
        gap = jump = 0;
        at = System.currentTimeMillis();
    }

    private static void line(String what, boolean ok) {
        McplusAutoTest.testLine("rides: " + what + (NEW ? ok ? " PASS" : " FAIL" : " (old way)"));
    }

    private static String cm(double d) {
        return Math.round(d * 100) + " cm";
    }

    private static void later(Runnable r) {
        MinecraftServer.getServer().worldServers[0].mcplusTasks.add(r);
    }

    private static void ride(final Entity e, final double x, final double y) {
        later(() -> {
            e.setLocationAndAngles(x, y, z0 + 2.5, 0.0F, 0.0F);
            sp.worldObj.spawnEntityInWorld(e);
            sp.mountEntity(e);
            server = e;
        });
        next();
    }

    private static double apart(Entity c) {
        return Math.sqrt(c.getDistanceSq(server.posX, server.posY, server.posZ));
    }

    /** The key is down: true once it moved, with a line about it. */
    private static boolean moved(Entity c, String what) {
        ticks++;
        if (Math.abs(c.posZ - from) > 0.02 || ticks > 60) {
            line(what + " moved " + ticks + " ticks after the key", ticks <= 4 || c instanceof EntityMinecart && ticks <= 60);
            next();
            return true;
        }
        return false;
    }

    /** On the way: how far apart the sides are, and the biggest change of speed the rider sees. */
    private static void watch(Entity c) {
        gap = Math.max(gap, apart(c));
        double v = c.posZ - c.prevPosZ;
        if (ticks++ > 0) {
            jump = Math.max(jump, Math.abs(v - last));
        }
        last = v;
    }

    /** Every client tick; true when done. */
    static boolean tick(Minecraft mc) {
        long t = System.currentTimeMillis() - at;
        final Entity c = mc.thePlayer.ridingEntity;
        KeyBinding fwd = mc.gameSettings.keyBindForward;
        final WorldServer w = MinecraftServer.getServer().worldServers[0];
        if (at != 0L && t > 25000L) {
            line("step " + step + " took too long", false);
            fwd.pressed = false;
            return true;
        }
        switch (step) {
            case 0:
                sp = (EntityPlayerMP) w.playerEntities.get(0);
                x0 = MathHelper.floor_double(mc.thePlayer.posX);
                z0 = MathHelper.floor_double(mc.thePlayer.posZ);
                mc.thePlayer.sendChatMessage("/tp " + x0 + ".5 156 " + z0 + ".5");
                mc.thePlayer.capabilities.isFlying = true;
                later(() -> { // water, a road with one step up, and rails; a wall at the end of each
                    for (int x = -6; x <= 30; x++) {
                        for (int z = -3; z <= 64; z++) {
                            boolean edge = x == -6 || x == 6 || x == 30 || z == -3 || z >= 60;
                            w.setBlock(x0 + x, 149, z0 + z, Block.stone.blockID, 0, 2);
                            for (int y = 150; y < 156; y++) {
                                w.setBlock(x0 + x, y, z0 + z, edge || y == 150 && x > 6 && x < 20 && z > 30 ? Block.stone.blockID : 0, 0, 2);
                            }
                            if (!edge && x < 6) {
                                w.setBlock(x0 + x, 150, z0 + z, Block.waterStill.blockID, 0, 2);
                            }
                        }
                    }
                    for (int z = 0; z < 60; z++) {
                        if (z % 6 == 4) {
                            w.setBlock(x0 + 25, 149, z0 + z, Block.blockRedstone.blockID, 0, 3);
                        }
                        w.setBlock(x0 + 25, 150, z0 + z, z % 6 == 4 ? Block.railPowered.blockID : Block.rail.blockID, 0, 3);
                    }
                });
                next();
                break;
            case 1:
                if (t > 4000L) {
                    mc.displayGuiScreen(null);
                    ride(new EntityBoat(w), x0 + 0.5, 151);
                }
                break;
            // the boat
            case 2:
                if (t > 2500L && c != null) {
                    mc.thePlayer.rotationYaw = mc.thePlayer.prevRotationYaw = 0.0F;
                    mc.thePlayer.rotationPitch = 0.0F;
                    from = c.posZ;
                    McplusRide.refused = McplusRide.pushed = 0;
                    fwd.pressed = true;
                    next();
                }
                break;
            case 3:
                moved(c, "boat");
                break;
            case 4:
                watch(c);
                mc.thePlayer.rotationYaw = 50.0F * MathHelper.sin(ticks / 8.0F); // steering
                if (t > 2500L) {
                    fwd.pressed = false;
                    mc.thePlayer.rotationYaw = 0.0F;
                    line("boat went " + (int) (c.posZ - from) + " blocks, sides at most " + cm(gap) + " apart, speed changed at most " + cm(jump) + " in a tick, refused " + McplusRide.refused,
                        c.posZ - from > 6 && McplusRide.refused == 0 && jump < 0.1);
                    next();
                }
                break;
            case 5:
                if (t > 9000L + DELAY * 2) { // stopped by now
                    line("boat let go: sides " + cm(apart(c)) + " apart, turned the same " + (Math.abs(MathHelper.wrapAngleTo180_float(c.rotationYaw - server.rotationYaw)) < 3.0F),
                        apart(c) < 0.05 + Math.hypot(c.motionX, c.motionZ) * (2 + DELAY * 1.5 / 50) && Math.abs(MathHelper.wrapAngleTo180_float(c.rotationYaw - server.rotationYaw)) < 3.0F);
                    from = c.posX;
                    later(() -> server.addVelocity(0.05, 0.0, 0.0));
                    next();
                }
                break;
            case 6:
                if (t > 1500L + DELAY * 2) {
                    line("boat pushed by something else: went " + cm(c.posX - from), c.posX - from > 0.3 && McplusRide.pushed > 0);
                    fwd.pressed = true;
                    next();
                }
                break;
            case 7: // getting off while moving
                if (t > 1000L) {
                    fwd.pressed = false;
                    left = c;
                    later(() -> sp.mountEntity(null));
                    next();
                }
                break;
            case 8:
                if (t > 2000L && ticks++ == 0) {
                    later(() -> server.motionX = server.motionZ = 0.0); // else still drifting: seen a little behind
                }
                if (t > 7000L) {
                    line("got off the moving boat: sides " + cm(apart(left)) + " apart", mc.thePlayer.ridingEntity == null && apart(left) < 0.3); // moves under 1/8 block aren't sent
                    later(() -> sp.mountEntity(server));
                    next();
                }
                break;
            case 9:
                if (t > 1500L && c != null) {
                    fwd.pressed = true;
                    next();
                }
                break;
            case 10:
                if (server.isDead && c == null) {
                    fwd.pressed = false;
                    line("boat broke at the wall, block " + (int) (server.posZ - z0) + " of 60, after refusing " + McplusRide.refused, server.posZ > z0 + 57 && McplusRide.refused == 0);
                    ride(new EntityBoat(w), x0 + 0.5, 151);
                }
                break;
            case 11:
                if (t > 1500L && c != null) {
                    if (McplusRide.here(c)) {
                        c.setPosition(c.posX, c.posY, z0 + 66); // through the wall
                    }
                    next();
                }
                break;
            case 12:
                if (t > 1500L && c != null) {
                    line("boat put through the wall: back at " + (int) (c.posZ - z0), c.posZ < z0 + 60 && server.posZ < z0 + 60);
                    later(() -> server.attackEntityFrom(DamageSource.causePlayerDamage(sp), 1.0F));
                    next();
                }
                break;
            case 13:
                if (t > 1500L) {
                    line("boat broken by a hit: off it", server.isDead && c == null);
                    EntityPig p = new EntityPig(w);
                    p.setSaddled(true);
                    p.setAIMoveSpeed(0.25F); // as after its first walk
                    later(() -> {
                        sp.theItemInWorldManager.setGameType(EnumGameType.SURVIVAL);
                        sp.inventory.mainInventory[1] = new ItemStack(Item.carrotOnAStick);
                        sp.inventoryContainer.detectAndSendChanges();
                    });
                    mc.thePlayer.inventory.currentItem = 0;
                    ride(p, x0 + 13.5, 150);
                }
                break;
            // the pig
            case 14:
                if (t > 2500L && c != null) {
                    server.setRotation(0.0F, 0.0F);
                    mc.thePlayer.rotationYaw = mc.thePlayer.prevRotationYaw = 0.0F;
                    ticks = c.posX == c.prevPosX && c.posZ == c.prevPosZ ? ticks + 1 : 0;
                    if (t < 4000L || ticks < 20) {
                        break; // still walking about by itself
                    }
                    from = c.posZ;
                    McplusRide.refused = 0;
                    mc.thePlayer.inventory.currentItem = 1;
                    next();
                }
                break;
            case 15:
                ticks++;
                if (Math.hypot(c.posZ - from, c.posX - x0 - 13.5) > 0.02 || ticks > 100) {
                    line("pig moved " + ticks + " ticks after taking out the carrot", ticks <= 8);
                    next();
                }
                break;
            case 16:
                watch(c);
                if (t > 3000L) {
                    line("pig sides at most " + cm(gap) + " apart, refused " + McplusRide.refused, McplusRide.refused == 0);
                    yaw = c.rotationYaw;
                    mc.thePlayer.rotationYaw = mc.thePlayer.prevRotationYaw = yaw + 60.0F;
                    next();
                }
                break;
            case 17:
                ticks++;
                if (Math.abs(MathHelper.wrapAngleTo180_float(c.rotationYaw - yaw)) > 8.0F || ticks > 100) {
                    line("pig turned " + ticks + " ticks after looking aside", ticks <= 4);
                    mc.thePlayer.rotationYaw = mc.thePlayer.prevRotationYaw = 0.0F;
                    next();
                }
                break;
            case 18:
                if (c.posZ > z0 + 34 || t > 20000L) {
                    line("pig climbed the step: height " + c.posY + ", " + server.posY + " on the server, refused " + McplusRide.refused,
                        Math.abs(server.posY - 151) < 0.6 && McplusRide.refused == 0);
                    later(() -> server.attackEntityFrom(DamageSource.causePlayerDamage(sp), 1.0F));
                    next();
                }
                break;
            case 19:
                if (t > 300L + DELAY * 2) {
                    ticks |= McplusRide.here(c) ? 0 : 1; // ran off by itself
                }
                if (t > 12000L) {
                    line("pig bolted when hit: " + (ticks == 1) + ", steered again after: " + McplusRide.here(c), ticks == 1 && McplusRide.here(c));
                    mc.thePlayer.rotationYaw = mc.thePlayer.prevRotationYaw = 0.0F;
                    next();
                }
                break;
            case 20:
                if (t > 8000L) {
                    line("pig at the wall: block " + (int) (server.posZ - z0) + " of 60, sides " + cm(apart(c)) + " apart, refused " + McplusRide.refused,
                        server.posZ < z0 + 60 && apart(c) < 0.6 && McplusRide.refused == 0);
                    left = c;
                    mc.thePlayer.inventory.currentItem = 0;
                    later(() -> sp.mountEntity(null));
                    next();
                }
                break;
            case 21:
                if (t > 2000L) {
                    line("got off the pig: sides " + cm(apart(left)) + " apart", c == null && apart(left) < 0.4);
                    later(() -> {
                        server.setDead();
                        sp.theItemInWorldManager.setGameType(EnumGameType.CREATIVE);
                    });
                    ride(new EntityMinecartEmpty(w), x0 + 25.5, 150.5);
                }
                break;
            // the minecart: always moved by the server
            case 22:
                if (t > 2500L && c != null) {
                    mc.thePlayer.rotationYaw = mc.thePlayer.prevRotationYaw = 0.0F;
                    from = c.posZ;
                    fwd.pressed = true;
                    next();
                }
                break;
            case 23:
                moved(c, "minecart");
                break;
            case 24:
                watch(c);
                if (t > 4000L) {
                    fwd.pressed = false;
                    line("minecart went " + (int) (c.posZ - from) + " blocks, at most " + cm(gap) + " behind the server's, speed changed at most " + cm(jump) + " in a tick", c.posZ - from > 10);
                    left = c;
                    later(() -> server.attackEntityFrom(DamageSource.causePlayerDamage(sp), 1.0F));
                    next();
                }
                break;
            case 25:
                if (t > 1500L) {
                    line("minecart broken by a hit: off it", server.isDead && c == null && left.isDead);
                    return true;
                }
                break;
            default:
        }
        return false;
    }

    private static Entity left;
}
