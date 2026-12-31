package net.minecraft.src;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * mcplus: the game rules that make a world play like Beta 1.7.3 (Game Style: Beta turns them all on, each can be turned
 * off by itself). The older ones (food, sprinting, experience, blocking) are in McplusCheats.
 */
final class McplusBeta {
    static final String BOWS = "betaBows", NO_CRITS = "noCriticalHits", ARMOUR = "betaArmour", DAMAGE = "betaDamage", ITEMS = "betaItems", MOBS = "betaMobs", DROPS = "betaDrops", FARMING = "betaFarming", ANIMALS = "betaAnimals", NO_FORTRESSES = "noFortresses", BUILDING = "betaBuilding", NIGHTMARES = "nightmares";
    /** All of them, for GameRules. */
    static final String[] RULES = {BOWS, NO_CRITS, ARMOUR, DAMAGE, ITEMS, MOBS, DROPS, FARMING, ANIMALS, NO_FORTRESSES, BUILDING, NIGHTMARES};

    private McplusBeta() {}

    /** The rules a saved rule's name stands for now: betaCombat was one rule until 1.13. */
    static String[] named(String saved) {
        return saved.equals("betaCombat") ? new String[] {BOWS, NO_CRITS, ARMOUR, DAMAGE} : new String[] {saved};
    }

    static boolean items() {
        return McplusCheats.on(ITEMS);
    }

    static boolean mobs() {
        return McplusCheats.on(MOBS);
    }

    static boolean farming() {
        return McplusCheats.on(FARMING);
    }

    static boolean animals() {
        return McplusCheats.on(ANIMALS);
    }

    static boolean noFortresses() {
        return McplusCheats.on(NO_FORTRESSES);
    }

    /** Logs stand upright, slabs and stairs are never upside down, stairs make no corners, fences join only fences and stand on something. */
    static boolean building() {
        return McplusCheats.on(BUILDING);
    }

    private static boolean built;

    /** Once a tick: stairs and fences look different as soon as the rule changes. */
    static void tick(Minecraft mc) {
        if (mc.theWorld != null && built != building()) {
            built = !built;
            mc.renderGlobal.loadRenderers();
        }
    }

    // ---- items

    /** What a broken block left: stairs what they were made of, bookshelves nothing. */
    static ItemStack left(Block b, ItemStack s) {
        if (!items()) {
            return s;
        }
        return b == Block.stairsCobblestone ? new ItemStack(Block.cobblestone) : b == Block.stairsWoodOak ? new ItemStack(Block.planks) : b == Block.bookShelf ? null : s;
    }

    /** Was in Beta 1.7.3 (an empty map too: there a map was drawn as soon as it was made). */
    static boolean was(ItemStack s) {
        int id = s.itemID, meta = s.getItemDamage();
        if (id > 359) {
            return id == 2256 || id == 2257 || id == Item.emptyMap.itemID;
        }
        if (id > 96 && id < 256) {
            return false;
        }
        return id == Block.planks.blockID || id == Block.sandStone.blockID || id == Item.appleGold.itemID ? meta == 0
            : id == Block.wood.blockID || id == Block.leaves.blockID || id == Block.sapling.blockID ? (meta & 3) < 3
            : id != Block.stoneSingleSlab.blockID && id != Block.stoneDoubleSlab.blockID || meta < 4;
    }

    private static List made;

    /** The recipes that count now: with Beta Items only those that were there, some of them as they were. */
    static List recipes(List all) {
        if (!items()) {
            return all;
        }
        List out = made;
        if (out != null) {
            return out;
        }
        out = new ArrayList();
        ItemStack planks = new ItemStack(Block.planks, 1, 32767), paper = new ItemStack(Item.paper), gold = new ItemStack(Block.blockGold), stick = new ItemStack(Item.stick), stone = new ItemStack(Block.stone);
        out.add(shaped(1, new ItemStack(Item.book), paper, paper, paper));
        out.add(shaped(3, new ItemStack(Item.appleGold), gold, gold, gold, gold, new ItemStack(Item.appleRed), gold, gold, gold, gold));
        out.add(shaped(3, new ItemStack(Block.ladder, 2), stick, null, stick, stick, stick, stick, stick, null, stick));
        out.add(shaped(3, new ItemStack(Item.sign), planks, planks, planks, planks, planks, planks, null, stick, null));
        out.add(shaped(1, new ItemStack(Block.stoneButton), stone, stone));
        out.add(shaped(1, new ItemStack(Block.planks, 4, 0), new ItemStack(Block.wood, 1, 32767)));
        ItemStack[] slabs = {stone, new ItemStack(Block.sandStone), planks, new ItemStack(Block.cobblestone)};
        for (int i = 0; i < 4; i++) {
            out.add(shaped(3, new ItemStack(Block.stoneSingleSlab, 3, i), slabs[i], slabs[i], slabs[i]));
        }
        List<Integer> other = Arrays.asList(Item.book.itemID, Item.appleGold.itemID, Block.ladder.blockID, Item.sign.itemID, Block.stoneButton.blockID, Block.planks.blockID, Block.stoneSingleSlab.blockID, Block.snow.blockID);
        for (Object o : all) {
            ItemStack s = o instanceof ShapedRecipes || o instanceof ShapelessRecipes ? ((IRecipe) o).getRecipeOutput() : null;
            if (s != null && was(s) && !other.contains(s.itemID)) {
                out.add(o);
            }
        }
        made = out;
        return out;
    }

    private static ShapedRecipes shaped(int wide, ItemStack out, ItemStack... in) {
        return new ShapedRecipes(wide, in.length / wide, in, out);
    }

    /** Creative: nothing later on the pages. */
    static void sift(List<ItemStack> l) {
        if (items()) {
            l.removeIf(s -> !was(s));
        }
    }

    // ---- fighting

    /** What a hit does: Beta's swords were weaker of wood and stronger of diamond, and nothing hit harder in a jump. */
    static float hit(ItemStack s) {
        Item i = s == null ? null : s.getItem();
        if (i instanceof ItemSword) {
            return 4.0F + 2.0F * ((ItemSword) i).func_82803_g();
        }
        return i instanceof ItemTool ? (i instanceof ItemAxe ? 3.0F : i instanceof ItemPickaxe ? 2.0F : 1.0F) + ((ItemTool) i).toolMaterial.getDamageVsEntity() : 1.0F;
    }

    /** Armour of every kind kept off the same, less and less as it wore out. */
    static int armour(ItemStack[] worn) {
        int[] each = {3, 8, 6, 3};
        int points = 0, left = 0, most = 0;
        for (ItemStack s : worn) {
            if (s != null && s.getItem() instanceof ItemArmor) {
                points += each[((ItemArmor) s.getItem()).armorType];
                left += s.getMaxDamage() - s.getItemDamageForDisplay();
                most += s.getMaxDamage();
            }
        }
        return most == 0 ? 0 : (points - 1) * left / most + 1;
    }

    /** A click shoots at once, always with the same strength. */
    static void shoot(ItemStack bow, World w, EntityPlayer p) {
        boolean free = p.capabilities.isCreativeMode || EnchantmentHelper.getEnchantmentLevel(Enchantment.infinity.effectId, bow) > 0 && p.inventory.hasItem(Item.arrow.itemID);
        if (!free && !p.inventory.consumeInventoryItem(Item.arrow.itemID)) {
            return;
        }
        w.playSoundAtEntity(p, "random.bow", 1.0F, 1.0F / (w.rand.nextFloat() * 0.4F + 0.8F));
        if (!w.isRemote) {
            EntityArrow a = new EntityArrow(w, p, 1.0F);
            a.setDamage(2.6); // (times its speed: 4, two hearts)
            ItemBow.mcplusEnchant(bow, a);
            a.canBePickedUp = free ? 2 : 1;
            w.spawnEntityInWorld(a);
        }
    }

    // ---- mobs

    private static final List<Class<?>> THEN = Arrays.<Class<?>>asList(EntityPig.class, EntitySheep.class, EntityCow.class, EntityChicken.class, EntitySquid.class, EntityWolf.class, EntityZombie.class,
        EntitySkeleton.class, EntitySpider.class, EntityCreeper.class, EntitySlime.class, EntityGhast.class, EntityPigZombie.class, EntityGiantZombie.class);

    static boolean refused(Entity e) {
        return e instanceof EntityLiving && !THEN.contains(e.getClass()) && mobs();
    }

    /** One that has just appeared: no armour, children, villagers or potions, and the strength it had. */
    static void plain(EntityLiving e) {
        if (!mobs()) {
            return;
        }
        for (int i = 1; i < 5; i++) {
            e.setCurrentItemOrArmor(i, null);
        }
        e.setCanPickUpLoot(false);
        e.clearActivePotions();
        if (e instanceof EntityZombie) {
            EntityZombie z = (EntityZombie) e;
            z.setChild(false);
            z.setVillager(false);
            z.getEntityAttribute(EntityZombie.field_110186_bp).setAttribute(0.0);
            for (Object o : new ArrayList<Object>(z.getEntityAttribute(EntityZombie.field_110186_bp).func_111122_c())) {
                z.getEntityAttribute(EntityZombie.field_110186_bp).removeModifier((AttributeModifier) o);
            }
            for (Object o : new ArrayList<Object>(z.getEntityAttribute(SharedMonsterAttributes.maxHealth).func_111122_c())) {
                z.getEntityAttribute(SharedMonsterAttributes.maxHealth).removeModifier((AttributeModifier) o);
            }
            z.getEntityAttribute(SharedMonsterAttributes.attackDamage).setAttribute(5.0);
            if (!(z instanceof EntityPigZombie)) {
                z.setCurrentItemOrArmor(0, null);
                z.getEntityAttribute(SharedMonsterAttributes.followRange).setAttribute(16.0);
            }
        } else if (e instanceof EntitySkeleton) {
            ((EntitySkeleton) e).setSkeletonType(0);
            e.setCurrentItemOrArmor(0, new ItemStack(Item.bow)); // (this picks how it fights too)
        } else if (e instanceof EntitySpider) {
            e.getEntityAttribute(SharedMonsterAttributes.maxHealth).setAttribute(20.0);
            e.setHealth(20.0F);
        }
    }

    /** Everyone has slept through: Beta sent monsters that could walk to a bed, and woke whoever was in it. Whether one came. */
    static boolean nightmare(World w) {
        if (!McplusCheats.on(NIGHTMARES) || w.difficultySetting == 0 || !w.getGameRules().getGameRuleBooleanValue("doMobSpawning")) {
            return false;
        }
        boolean came = false;
        for (EntityPlayer p : new ArrayList<EntityPlayer>((List<EntityPlayer>) w.playerEntities)) {
            ChunkCoordinates bed = p.playerLocation;
            for (int i = 0; p.isPlayerSleeping() && bed != null && i < 20; i++) {
                int x = bed.posX + w.rand.nextInt(32) - w.rand.nextInt(32), y = Math.max(1, Math.min(250, bed.posY + w.rand.nextInt(16) - w.rand.nextInt(16))), z = bed.posZ + w.rand.nextInt(32) - w.rand.nextInt(32);
                while (y > 2 && !w.doesBlockHaveSolidTopSurface(x, y - 1, z)) {
                    y--;
                }
                int kind = w.rand.nextInt(3);
                EntityMob m = kind == 0 ? new EntitySpider(w) : kind == 1 ? new EntityZombie(w) : new EntitySkeleton(w);
                m.setLocationAndAngles(x + 0.5, y, z + 0.5, w.rand.nextFloat() * 360.0F, 0.0F);
                if (!m.getCanSpawnHere()) {
                    continue;
                }
                PathEntity path = w.getEntityPathToXYZ(m, bed.posX, bed.posY, bed.posZ, 32.0F, false, false, false, false);
                PathPoint end = path == null || path.getCurrentPathLength() < 2 ? null : path.getFinalPathPoint();
                if (end == null || Math.abs(end.xCoord - bed.posX) > 1 || Math.abs(end.yCoord - bed.posY) > 1 || Math.abs(end.zCoord - bed.posZ) > 1) {
                    continue;
                }
                ChunkCoordinates at = BlockBed.getNearestEmptyChunkCoordinates(w, bed.posX, bed.posY, bed.posZ, 1);
                at = at == null ? new ChunkCoordinates(bed.posX, bed.posY + 1, bed.posZ) : at;
                m.setLocationAndAngles(at.posX + 0.5, at.posY, at.posZ + 0.5, 0.0F, 0.0F);
                m.onSpawnWithEgg(null);
                w.spawnEntityInWorld(m);
                p.wakeUpPlayer(true, true, false);
                m.playLivingSound();
                came = true;
            }
        }
        return came;
    }

    /** What the mob left behind then; false when that is what it leaves now. */
    static boolean drops(EntityLivingBase e) {
        if (!McplusCheats.on(DROPS) || e instanceof EntityPlayer) {
            return false;
        }
        Class<?> c = e.getClass();
        Item i = c == EntityZombie.class || c == EntityChicken.class ? Item.feather : c == EntityPigZombie.class ? Item.porkCooked : c == EntitySpider.class ? Item.silk : c == EntityCow.class ? Item.leather
            : c == EntityGhast.class ? Item.gunpowder : c == EntityPig.class ? (e.isBurning() ? Item.porkCooked : Item.porkRaw) : null;
        if (i == null) {
            return false;
        }
        int n = e.getRNG().nextInt(3);
        for (int k = 0; k < n; k++) {
            e.dropItem(i.itemID, 1);
        }
        return true;
    }
}
