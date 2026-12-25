package net.minecraft.src;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.MinecraftServer;

/**
 * Self-test (.play, with -Dmcplus.hitch=true): things that happen in ordinary play, one after another, each for the
 * first time in this game: menus, mobs, explosions, weather, sounds (far too quiet to hear). Frame times and what
 * was in the long ones land in run/hitches.txt.
 */
final class McplusPlayTest {
    private static final class Step {
        final String name;
        final Runnable client, server;

        Step(String name, Runnable client, Runnable server) {
            this.name = name;
            this.client = client;
            this.server = server;
        }
    }

    private static List<Step> steps;
    private static long at;
    private static int n = -1, ticks;
    private static int x, y, z;
    private static EntityPlayerMP p;
    private static WorldServer w;
    private static float yaw;
    private static boolean turning;

    private McplusPlayTest() {}

    private static void gui(String name, Runnable open) {
        steps.add(new Step("open " + name, null, open));
        steps.add(new Step("close " + name, () -> Minecraft.getMinecraft().thePlayer.closeScreen(), null));
    }

    private static void screen(String name, java.util.function.Supplier<GuiScreen> s) {
        steps.add(new Step("open " + name, () -> Minecraft.getMinecraft().displayGuiScreen(s.get()), null));
        steps.add(new Step("close " + name, () -> Minecraft.getMinecraft().displayGuiScreen(null), null));
    }

    private static void server(String name, Runnable r) {
        steps.add(new Step(name, null, r));
    }

    private static void client(String name, Runnable r) {
        steps.add(new Step(name, r, null));
    }

    private static void spawn(Entity e, double dx, double dz) {
        e.setLocationAndAngles(x + dx, y + 1, z + dz, 0.0F, 0.0F);
        w.spawnEntityInWorld(e);
    }

    private static TileEntity put(int id, int dx, int dy, int dz) {
        w.setBlock(x + dx, y + dy, z + dz, id);
        return w.getBlockTileEntity(x + dx, y + dy, z + dz);
    }

    private static void make(final Minecraft mc) {
        steps = new ArrayList<Step>();
        screen("inventory", () -> new GuiInventory(mc.thePlayer));
        screen("creative inventory", () -> new GuiContainerCreative(mc.thePlayer));
        screen("chat", () -> new GuiChat());
        screen("pause menu", () -> new GuiIngameMenu());
        gui("crafting table", () -> {
            put(Block.workbench.blockID, 2, 1, 0);
            p.displayGUIWorkbench(x + 2, y + 1, z);
        });
        gui("chest", () -> p.displayGUIChest((IInventory) put(Block.chest.blockID, 3, 1, 0)));
        gui("furnace", () -> p.displayGUIFurnace((TileEntityFurnace) put(Block.furnaceIdle.blockID, 3, 1, 2)));
        gui("enchanting", () -> {
            put(Block.enchantmentTable.blockID, 3, 1, -2);
            p.displayGUIEnchantment(x + 3, y + 1, z - 2, null);
        });
        gui("anvil", () -> {
            put(Block.anvil.blockID, 3, 1, -3);
            p.displayGUIAnvil(x + 3, y + 1, z - 3);
        });
        gui("brewing", () -> p.displayGUIBrewingStand((TileEntityBrewingStand) put(Block.brewingStand.blockID, 3, 1, 3)));
        gui("dispenser", () -> p.displayGUIDispenser((TileEntityDispenser) put(Block.dispenser.blockID, 3, 1, 4)));
        gui("beacon", () -> p.displayGUIBeacon((TileEntityBeacon) put(Block.beacon.blockID, 3, 1, -4)));
        client("F3 on", () -> mc.gameSettings.showDebugInfo = true);
        client("F3 off", () -> mc.gameSettings.showDebugInfo = false);
        client("third person", () -> mc.gameSettings.thirdPersonView = 1);
        client("first person", () -> mc.gameSettings.thirdPersonView = 0);
        client("spin", () -> turning = true);
        final int[] held = {Item.swordDiamond.itemID, Item.bow.itemID, Block.torchWood.blockID, Block.chest.blockID, Item.map.itemID, Item.potion.itemID, Block.glass.blockID};
        for (final int id : held) {
            server("hold " + (id < 256 ? Block.blocksList[id].getUnlocalizedName() : Item.itemsList[id].getUnlocalizedName()), () -> {
                turning = false;
                p.inventory.setInventorySlotContents(p.inventory.currentItem, new ItemStack(id, 1, 0));
                p.inventoryContainer.detectAndSendChanges();
            });
        }
        server("enchanted sword", () -> {
            ItemStack s = new ItemStack(Item.swordDiamond);
            s.addEnchantment(Enchantment.sharpness, 3);
            p.inventory.setInventorySlotContents(p.inventory.currentItem, s);
        });
        server("place 60 blocks", () -> {
            int[] ids = {Block.stone.blockID, Block.torchWood.blockID, Block.glowStone.blockID, Block.planks.blockID, Block.leaves.blockID, Block.fence.blockID};
            for (int i = 0; i < 60; i++) {
                put(ids[i % 6], 5 + i % 8, 1 + i / 30, -4 + i / 8);
            }
        });
        server("break 60 blocks", () -> {
            for (int i = 0; i < 60; i++) {
                w.destroyBlock(x + 5 + i % 8, y + 1 + i / 30, z - 4 + i / 8, true);
            }
        });
        server("water and lava", () -> {
            put(Block.waterMoving.blockID, 8, 6, 3);
            put(Block.lavaMoving.blockID, 8, 6, -3);
        });
        server("sand falls", () -> {
            for (int i = 0; i < 30; i++) {
                put(Block.sand.blockID, 6 + i % 6, 12 + i / 6, i % 5);
            }
        });
        List<Integer> eggs = new ArrayList<Integer>();
        for (Object o : EntityList.entityEggs.keySet()) {
            eggs.add((Integer) o);
        }
        java.util.Collections.sort(eggs);
        for (int g = 0; g < eggs.size(); g += 5) {
            final List<Integer> some = eggs.subList(g, Math.min(eggs.size(), g + 5));
            StringBuilder b = new StringBuilder("mobs");
            for (int id : some) {
                b.append(' ').append(EntityList.getStringFromID(id));
            }
            server(b.toString(), () -> {
                int i = 0;
                for (int id : some) {
                    Entity e = EntityList.createEntityByID(id, w);
                    if (e instanceof EntityLiving) {
                        ((EntityLiving) e).onSpawnWithEgg(null);
                        if (e instanceof EntityZombie || e instanceof EntitySkeleton) {
                            e.setCurrentItemOrArmor(1, new ItemStack(Item.bootsGold));
                            e.setCurrentItemOrArmor(4, new ItemStack(Item.helmetChain));
                        }
                    }
                    spawn(e, 7 + i % 2 * 2, -5 + i++ * 2.5);
                }
            });
        }
        server("hurt every mob", () -> {
            for (Object o : new ArrayList<Object>(w.loadedEntityList)) {
                if (o instanceof EntityLiving && ((Entity) o).getDistanceToEntity(p) < 24.0F) {
                    ((Entity) o).attackEntityFrom(DamageSource.causePlayerDamage(p), 1.0F);
                }
            }
        });
        server("arrows, potion, snowballs, firework", () -> {
            for (int i = 0; i < 6; i++) {
                w.spawnEntityInWorld(new EntityArrow(w, p, 1.0F + i * 0.3F));
                w.spawnEntityInWorld(new EntitySnowball(w, p));
            }
            w.spawnEntityInWorld(new EntityPotion(w, p, 16385));
            w.spawnEntityInWorld(new EntityFireworkRocket(w, x + 6, y + 2, z, new ItemStack(Item.firework)));
        });
        server("kill every mob", () -> {
            for (Object o : new ArrayList<Object>(w.loadedEntityList)) {
                if (o instanceof EntityLiving && ((Entity) o).getDistanceToEntity(p) < 40.0F) {
                    ((Entity) o).attackEntityFrom(DamageSource.causePlayerDamage(p), 500.0F);
                }
            }
        });
        server("explosion", () -> w.createExplosion(null, x + 12, y + 1, z, 4.0F, true));
        server("30 TNT", () -> {
            for (int i = 0; i < 30; i++) {
                EntityTNTPrimed t = new EntityTNTPrimed(w, x + 16 + i % 6, y + 2, z - 3 + i / 6, p);
                t.fuse = 20 + i % 5;
                w.spawnEntityInWorld(t);
            }
        });
        server("(TNT goes off)", null);
        server("experience", () -> {
            for (int i = 0; i < 40; i++) {
                w.spawnEntityInWorld(new EntityXPOrb(w, x + 5, y + 2, z, 5));
            }
        });
        server("potion effects", () -> {
            p.addPotionEffect(new PotionEffect(Potion.nightVision.id, 60));
            p.addPotionEffect(new PotionEffect(Potion.moveSpeed.id, 60));
        });
        server("rain", () -> {
            w.getWorldInfo().setRaining(true);
            w.getWorldInfo().setThundering(true);
            w.getWorldInfo().setRainTime(6000);
            w.getWorldInfo().setThunderTime(6000);
        });
        server("lightning", () -> w.addWeatherEffect(new EntityLightningBolt(w, x + 14, y + 1, z)));
        server("sunset", () -> w.setWorldTime(12500L));
        server("night", () -> w.setWorldTime(18000L));
        server("dry", () -> {
            w.getWorldInfo().setRaining(false);
            w.getWorldInfo().setThundering(false);
            w.setWorldTime(1000L);
        });
        final String[] sounds = {"step.grass", "step.stone", "dig.stone", "dig.grass", "random.pop", "random.orb", "random.bow", "random.explode", "random.door_open", "random.chestopen",
            "mob.zombie.say", "mob.cow.say", "mob.creeper.say", "mob.enderdragon.growl", "ambient.cave.cave", "ambient.weather.thunder", "random.levelup", "portal.portal", "fire.fire", "liquid.water"};
        for (int g = 0; g < sounds.length; g += 5) {
            final int from = g;
            client("sounds " + sounds[g] + " and 4 more", () -> {
                for (int i = from; i < from + 5; i++) {
                    mc.sndManager.playSound(sounds[i], x, y, z, 1.0F, 1.0F);
                }
            });
        }
        server("far away", () -> p.playerNetServerHandler.setPlayerLocation(x + 3000, 120.0, z, -90.0F, 15.0F));
        server("(land comes)", null);
        server("(land comes)", null);
        server("back", () -> p.playerNetServerHandler.setPlayerLocation(x + 0.5, y + 1, z + 0.5, -90.0F, 5.0F));
        server("(land comes)", null);
        server("(land comes)", null);
        client("done", null);
    }

    static boolean tick(final Minecraft mc) {
        if (at == 0L) {
            at = System.currentTimeMillis();
            mc.gameSettings.mcplusRenderChunks = Integer.getInteger("mcplus.autotest.view", 16);
            mc.gameSettings.mcplusSyncRenderDistance();
            mc.gameSettings.soundVolume = 0.000001F; // played, but silent
            mc.thePlayer.sendChatMessage("/gamemode 1");
        }
        if (n < 0) {
            if (System.currentTimeMillis() - at < 12000L) {
                return false; // the land loads and Java gets going first
            }
            w = MinecraftServer.getServer().worldServers[0];
            p = (EntityPlayerMP) w.playerEntities.get(0);
            x = MathHelper.floor_double(p.posX);
            z = MathHelper.floor_double(p.posZ);
            y = 180;
            n = 0;
            ticks = -60;
            make(mc);
            w.mcplusTasks.add(() -> {
                for (int i = -24; i <= 24; i++) {
                    for (int j = -24; j <= 24; j++) {
                        w.setBlock(x + i, y, z + j, Block.grass.blockID, 0, 2);
                    }
                }
                p.playerNetServerHandler.setPlayerLocation(x + 0.5, y + 1, z + 0.5, -90.0F, 5.0F);
            });
            return false;
        }
        if (ticks == -20) {
            McplusBenchmark.command(mc, "/benchmark");
        }
        if (turning && mc.currentScreen == null) {
            yaw += 18.0F;
            mc.thePlayer.rotationYaw = mc.thePlayer.prevRotationYaw = -90.0F + yaw;
        }
        if (ticks++ >= 0 && ticks % 12 == 1) {
            Step s = steps.get(n);
            McplusHitch.label = s.name;
            if (s.client != null) {
                s.client.run();
            }
            if (s.server != null) {
                w.mcplusTasks.add(s.server);
            }
            if (++n == steps.size()) {
                McplusBenchmark.command(mc, "/benchmark");
                McplusAutoTest.testLine("play: " + McplusBenchmark.lastSummary);
                return true;
            }
        }
        return false;
    }
}
