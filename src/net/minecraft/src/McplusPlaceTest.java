package net.minecraft.src;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * mcplus self-test (-Dmcplus.autotest.place=1): puts every item down on every kind of ground that takes it and listens
 * for a sound. Instead, with -Dmcplus.autotest.packs=<folder of packs>: pictures of mobs and blocks with each of them.
 */
final class McplusPlaceTest {
    private static int step;
    private static long at;
    private static volatile String result;
    private static File[] packs = {};
    private static int pack;
    private static boolean shot;

    private McplusPlaceTest() {}

    private static void next() {
        step++;
        at = System.currentTimeMillis();
        shot = false;
    }

    static boolean tick(Minecraft mc) {
        if (at == 0L) {
            at = System.currentTimeMillis();
        }
        long t = System.currentTimeMillis() - at;
        final WorldServer w = mc.getIntegratedServer().worldServerForDimension(0);
        mc.thePlayer.capabilities.isFlying = true;
        mc.thePlayer.motionY = 0.0;
        switch (step) {
            case 0:
                mc.thePlayer.sendChatMessage("/tp 20.5 152 19.5");
                next();
                break;
            case 1:
                if (t > 4000L) {
                    w.mcplusTasks.add(() -> {
                        try {
                            result = System.getProperty("mcplus.autotest.packs") != null ? "left out" : place(w, (EntityPlayerMP) w.playerEntities.get(0));
                        } catch (Throwable e) {
                            e.printStackTrace();
                            result = "FAIL " + e;
                        }
                    });
                    next();
                }
                break;
            case 2:
                if (result != null) {
                    McplusAutoTest.testLine("place: " + result);
                    try {
                        McplusAutoTest.testLine("place: " + newerPack());
                    } catch (Exception e) {
                        McplusAutoTest.testLine("place: newer pack FAIL " + e);
                    }
                    String dir = System.getProperty("mcplus.autotest.packs");
                    if (dir == null) {
                        return true;
                    }
                    packs = new File(dir).listFiles((d, n) -> n.endsWith(".zip"));
                    w.mcplusTasks.add(() -> {
                        try {
                            room(w);
                        } catch (Throwable e) {
                            McplusAutoTest.testLine("place: room FAIL " + e + " " + e.getStackTrace()[0] + " " + e.getStackTrace()[1]);
                        }
                    });
                    mc.getResourcePackRepository().setRepositoryEntries(); // this run only
                    mc.displayGuiScreen(null);
                    next();
                }
                break;
            case 3:
                mc.thePlayer.setPosition(20.5, 156.6, 17.0);
                mc.thePlayer.rotationYaw = 0.0F;
                mc.thePlayer.rotationPitch = 24.0F;
                if (t > (pack == 0 ? 4000L : 1800L) && !shot) {
                    shot = true;
                    McplusAutoTest.wantShot = true;
                }
                if (shot && t > 2300L && !McplusAutoTest.wantShot) {
                    if (pack >= packs.length) {
                        return true;
                    }
                    if (pack > 0) {
                        mc.mcplusTestPacks().remove(mc.mcplusTestPacks().size() - 1);
                    }
                    mc.mcplusTestPacks().add(new McplusPackWrap(new FileResourcePack(packs[pack])));
                    McplusAutoTest.testLine("place: pack " + packs[pack++].getName());
                    mc.refreshResources();
                    at = System.currentTimeMillis();
                    shot = false;
                }
                break;
            default:
                return true;
        }
        return false;
    }

    /**
     * A made-up newer pack, each part of its mobs in a colour of its own, read as the game reads packs: are the parts
     * where 1.6.4 wants them? (Runs without the game too.)
     */
    static String newerPack() throws Exception {
        File f = File.createTempFile("mcplus-pack", ".zip");
        try (java.util.zip.ZipOutputStream z = new java.util.zip.ZipOutputStream(new java.io.FileOutputStream(f))) {
            z.putNextEntry(new java.util.zip.ZipEntry("pack.mcmeta"));
            z.write("{\"pack\":{\"pack_format\":84,\"description\":\"\"}}".getBytes("UTF-8"));
            picture(z, "block/stone", 16, 16, 0, 0, 16, 16, 0xFF888888);
            picture(z, "entity/bat", 32, 32, 2, 9, 4, 3, 0xFF110000); // face
            picture(z, "entity/horse/horse_white", 64, 64, 0, 54, 22, 10, 0xFF220000); // body, left
            picture(z, "entity/horse/horse_black", 64, 64, 48, 25, 16, 11, 0xFF230000); // leg
            picture(z, "entity/slime/magmacube", 64, 64, 32, 35, 32, 1, 0xFF240000); // the lowest slice's sides
            picture(z, "entity/piglin/zombified_piglin", 64, 64, 8, 8, 10, 8, 0xFF330000); // face
            picture(z, "entity/boat/oak", 128, 64, 0, 0, 128, 64, 0xFF440000);
            picture(z, "entity/villager/villager", 64, 64, 0, 0, 64, 64, 0xFF550000);
            picture(z, "entity/villager/profession/farmer", 64, 64, 0, 38, 28, 26, 0xFF660000); // robe
            picture(z, "entity/pig/pig_temperate", 64, 64, 0, 0, 64, 32, 0xFF770000);
            picture(z, "block/redstone_dust_line0", 16, 16, 7, 0, 2, 16, 0xFF888888); // up and down
            picture(z, "block/redstone_dust_dot", 16, 16, 5, 5, 6, 6, 0xFF999999);
            z.putNextEntry(new java.util.zip.ZipEntry("assets/minecraft/textures/block/fire_0.png")); // 1 x 2, red over a black that means see-through
            z.write(java.util.Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAACCAIAAAAW4yFwAAAABnRSTlMAAAAAAABupgeRAAAADElEQVR4nGP4zwAGAAcBAQBc2HkuAAAAAElFTkSuQmCC"));
            picture(z, "particle/flame", 8, 8, 0, 0, 8, 8, 0xFFAA0000);
            picture(z, "gui/sprites/hud/hotbar", 182, 22, 0, 0, 182, 22, 0xFFBB0000);
        }
        McplusPackWrap p = new McplusPackWrap(new FileResourcePack(f));
        boolean was = McplusOptions.packInterface;
        StringBuilder wrong = new StringBuilder();
        try {
            p.listed = true;
            McplusOptions.packInterface = true;
            Object[][] want = { // picture, its width, a point on it (at that width), the colour there
                {"entity/bat", 128, 18, 18, 0xFF110000}, {"entity/horse/horse_white", 256, 20, 130, 0xFF220000}, {"entity/horse/horse_black", 256, 2 * 46, 2 * 35, 0xFF230000}, {"entity/horse/horse_black", 256, 2 * 80, 2 * 36, 0xFF230000}, {"entity/horse/horse_black", 256, 2 * 98, 2 * 47, 0xFF230000},
                {"entity/slime/magmacube", 64, 10, 15, 0xFF240000}, {"entity/zombie_pigman", 64, 12, 9, 0xFF330000},
                {"entity/boat", 64, 10, 10, 0xFF440000}, {"entity/villager/farmer", 64, 10, 10, 0xFF550000}, {"entity/villager/farmer", 64, 10, 50, 0xFF660000},
                {"entity/pig/pig", 64, 10, 20, 0xFF770000}, {"blocks/redstone_dust_line", 16, 1, 8, 0xFF888888}, {"blocks/redstone_dust_cross", 16, 8, 1, 0xFF888888},
                {"blocks/fire_layer_0", 1, 0, 0, 0xFFFF0000}, {"blocks/fire_layer_0", 1, 0, 1, 0}, {"blocks/redstone_dust_line_overlay", 16, 8, 8, 0}, {"particle/particles", 128, 4, 28, 0xFFAA0000}, {"gui/widgets", 256, 90, 10, 0xFFBB0000}};
            for (Object[] w : want) {
                ResourceLocation loc = new ResourceLocation("textures/" + w[0] + ".png");
                java.awt.image.BufferedImage i = p.resourceExists(loc) ? javax.imageio.ImageIO.read(p.getInputStream(loc)) : null;
                if (i == null || i.getWidth() != (Integer) w[1] || i.getRGB((Integer) w[2], (Integer) w[3]) != (Integer) w[4]) {
                    wrong.append(w[0]).append(i == null ? " missing; " : " " + i.getWidth() + " wide, " + Integer.toHexString(i.getRGB((Integer) w[2], (Integer) w[3])) + "; ");
                }
            }
            McplusOptions.packInterface = false;
            if (p.resourceExists(new ResourceLocation("textures/gui/widgets.png")) || !p.resourceExists(new ResourceLocation("textures/blocks/stone.png"))) {
                wrong.append("Menus & HUD: Default");
            }
        } finally {
            McplusOptions.packInterface = was;
            p.close();
            f.delete();
        }
        return "newer pack's parts in their places " + (wrong.length() == 0 ? "PASS" : "FAIL " + wrong);
    }

    private static void picture(java.util.zip.ZipOutputStream z, String name, int w, int h, int x, int y, int pw, int ph, int colour) throws java.io.IOException {
        java.awt.image.BufferedImage i = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for (int a = x; a < x + pw; a++) {
            for (int b = y; b < y + ph; b++) {
                i.setRGB(a, b, colour);
            }
        }
        z.putNextEntry(new java.util.zip.ZipEntry("assets/minecraft/textures/" + name + ".png"));
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(i, "png", o);
        z.write(o.toByteArray());
    }

    /** Server thread. */
    private static String place(WorldServer w, EntityPlayerMP p) {
        final int[] heard = {0};
        IWorldAccess ear = (IWorldAccess) java.lang.reflect.Proxy.newProxyInstance(McplusPlaceTest.class.getClassLoader(), new Class<?>[] {IWorldAccess.class}, (o, m, a) -> {
            heard[0] += "playSound".equals(m.getName()) ? 1 : 0;
            return m.getName().equals("equals") ? (Object) (o == a[0]) : m.getName().equals("hashCode") ? (Object) 1 : null;
        });
        w.addWorldAccess(ear);
        int x = 20, y = 156, z = 24;
        int[] grounds = {Block.stone.blockID, Block.grass.blockID, Block.tilledField.blockID, Block.slowSand.blockID, Block.sand.blockID, Block.waterStill.blockID, Block.rail.blockID,
            Block.endPortalFrame.blockID, Block.wood.blockID, Block.flowerPot.blockID};
        List<String> silent = new ArrayList<String>();
        int placed = 0, never = 0;
        StringBuilder not = new StringBuilder();
        p.setPositionAndRotation(x + 0.5, y + 2.0, z - 1.5, 0.0F, 45.0F);
        for (Item it : Item.itemsList) {
            if (it == null || it instanceof ItemMonsterPlacer || it instanceof ItemFirework || it instanceof ItemHoe || it instanceof ItemFishingRod) {
                continue;
            }
            List<ItemStack> kinds = new ArrayList<ItemStack>();
            it.getSubItems(it.itemID, null, kinds);
            boolean any = false;
            for (ItemStack k : kinds) {
                for (int g : grounds) {
                    for (int side = 1; side <= 2; side++) {
                        clear(w, x, y, z);
                        w.setBlock(x, y, z, g == Block.rail.blockID || g == Block.flowerPot.blockID ? Block.stone.blockID : g, g == Block.wood.blockID ? 3 : 0, 2);
                        int ty = y;
                        if (g == Block.rail.blockID || g == Block.flowerPot.blockID) {
                            w.setBlock(x, ++ty, z, g, 0, 2);
                        }
                        long before = look(w, x, y, z);
                        int things = w.loadedEntityList.size();
                        heard[0] = 0;
                        ItemStack s = k.copy();
                        s.stackSize = 2;
                        p.inventory.setInventorySlotContents(p.inventory.currentItem, s);
                        p.theItemInWorldManager.activateBlockOrUseItem(p, w, s, x, ty, z, side, 0.5F, 1.0F, 0.5F);
                        boolean changed = look(w, x, y, z) != before || w.loadedEntityList.size() > things;
                        if (!changed && side == 1 && it.getItemUseAction(s) == EnumAction.none) {
                            p.theItemInWorldManager.tryUseItem(p, w, s);
                            changed = look(w, x, y, z) != before || w.loadedEntityList.size() > things;
                        }
                        if (changed) {
                            any = true;
                            placed++;
                            String n = k.getUnlocalizedName() + " on " + Block.blocksList[g].getUnlocalizedName();
                            if (heard[0] == 0 && !(it == Item.dyePowder && k.getItemDamage() == 15)) { // bone meal grows, it doesn't place
                                silent.add(n);
                            }
                        }
                    }
                }
            }
            if (!any && it instanceof ItemBlock) {
                never++;
                not.append(it.getUnlocalizedName()).append(' ');
            }
        }
        clear(w, x, y, z);
        w.setBlock(x, y, z, 0, 0, 2);
        w.removeWorldAccess(ear);
        p.inventory.setInventorySlotContents(p.inventory.currentItem, null);
        return placed + " placings, " + silent.size() + " silent " + (silent.isEmpty() ? "PASS" : "FAIL " + silent) + "; blocks this test could not place: " + never + " " + not;
    }

    private static long look(World w, int x, int y, int z) {
        long h = 7L;
        for (int i = -2; i <= 2; i++) {
            for (int j = 0; j <= 4; j++) {
                for (int k = -2; k <= 2; k++) {
                    h = h * 31L + w.getBlockId(x + i, y + j, z + k) * 16 + w.getBlockMetadata(x + i, y + j, z + k);
                }
            }
        }
        return h;
    }

    private static void clear(WorldServer w, int x, int y, int z) {
        for (Object o : new ArrayList<Object>(w.loadedEntityList)) {
            Entity e = (Entity) o;
            if (!(e instanceof EntityPlayer) && e.getDistanceSq(x, y, z) < 400.0) {
                w.removePlayerEntityDangerously(e);
            }
        }
        for (int i = -4; i <= 4; i++) {
            for (int j = 0; j <= 4; j++) {
                for (int k = -4; k <= 4; k++) {
                    if (w.getBlockId(x + i, y + j, z + k) != 0) {
                        w.setBlock(x + i, y + j, z + k, 0, 0, 2);
                        w.removeBlockTileEntity(x + i, y + j, z + k);
                    }
                }
            }
        }
    }

    /** Server thread: the mobs in rows, blocks in front. */
    private static void room(WorldServer w) {
        int x = 20, y = 148, z = 22;
        w.setWorldTime(6000L);
        w.getGameRules().setOrCreateGameRule("doMobSpawning", "false");
        for (int i = -11; i <= 11; i++) {
            for (int k = 0; k <= 16; k++) {
                w.setBlock(x + i, y, z + k, Block.grass.blockID, 0, 2);
            }
        }
        int[][] row = {{54, 2}, {130, 2}, {55, 0}, {55, 0}, {55, 0}, {145, 0}, {118, 0}, {117, 0}, {138, 0}, {122, 0}, {116, 0}, {84, 0}, {2, 0}, {17, 0}, {5, 0}, {89, 0}, {45, 0}, {47, 0}, {58, 0}, {61, 2}};
        for (int i = 0; i < row.length; i++) {
            w.setBlock(x - 10 + i, y + 1, z + 2, row[i][0], row[i][1], 2);
        }
        String[] mobs = {"EntityHorse", "EntityHorse", "EntityHorse", "Villager", "Villager", "Zombie", "Zombie", "PigZombie", "Creeper", "Skeleton", "Skeleton", "Spider",
            "Pig", "Cow", "MushroomCow", "Sheep", "Wolf", "Ozelot", "Chicken", "Bat", "Squid", "SnowMan", "Witch", "Silverfish", "CaveSpider",
            "Enderman", "Blaze", "VillagerGolem", "Slime", "LavaSlime", "Boat", "Ghast", "WitherBoss"};
        for (int i = 0; i < mobs.length; i++) {
            Entity e = mobs[i].equals("Boat") ? new EntityBoat(w) : EntityList.createEntityByName(mobs[i], w);
            boolean big = i >= 31;
            e.setLocationAndAngles(big ? x - 6 + (i - 31) * 12 : x - 10 + i % 12 * 1.9, y + (big ? 5.0 : i / 12 + 1.0), big ? z + 15 : z + 4.5 + i / 12 * 3, 180.0F, 0.0F);
            if (e instanceof EntityHorse) {
                ((EntityHorse) e).setHorseType(i == 0 ? 0 : i == 1 ? 1 : 4);
            }
            if (e instanceof EntityVillager) {
                ((EntityVillager) e).setProfession(i);
            }
            if (i == 6) {
                ((EntityZombie) e).setVillager(true);
            }
            if (i == 10) {
                ((EntitySkeleton) e).setSkeletonType(1);
            }
            if (e instanceof EntityLiving) {
                EntityLiving l = (EntityLiving) e;
                l.rotationYawHead = l.renderYawOffset = l.prevRenderYawOffset = 180.0F;
                l.getEntityAttribute(SharedMonsterAttributes.movementSpeed).setAttribute(0.0);
            }
            w.spawnEntityInWorld(e);
        }
        for (int i = -10; i <= 10; i++) { // steps, so the rows behind show
            for (int r = 1; r <= 2; r++) {
                for (int k = 0; k < 3; k++) {
                    w.setBlock(x + i, y + r, z + 3 + r * 3 + k, Block.stoneBrick.blockID, 0, 2);
                }
            }
        }
        EntityPlayerMP p = (EntityPlayerMP) w.playerEntities.get(0);
        p.playerNetServerHandler.setPlayerLocation(x + 0.5, y + 6.0, z - 5.0, 0.0F, 24.0F);
    }
}
