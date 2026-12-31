package net.minecraft.src;

import java.util.ArrayList;
import java.util.List;

/** mcplus: more ways to play, as game rules like McplusCheats' own (Game Rules on Create World, /gamerule). */
public final class McplusModes {
    static final String NIGHT = "eternalNight", MONSTERS = "moreMonsters", DROPS = "randomDrops", ONE_HEART = "oneHeart", NO_SLEEP = "disableSleeping",
        ARMOUR = "armouredMobs", JOCKEYS = "spiderJockeys", GEAR = "mobsDropGear", ENCHANT = "randomMobEnchantments", NO_BABIES = "noBabyZombies", DOGS = "peacefulDogs", KEEP_ITEMS = "keepItems", KEEP_XP = "keepXp";
    static final String[] RULES = {NIGHT, MONSTERS, DROPS, ONE_HEART, NO_SLEEP, ARMOUR, JOCKEYS, GEAR, ENCHANT, NO_BABIES, DOGS, KEEP_ITEMS, KEEP_XP};

    private McplusModes() {}

    /** Whether the sun moves; with Eternal Night it's always midnight. */
    public static boolean dayCycle(World w) {
        return w.getGameRules().getGameRuleBooleanValue("doDaylightCycle") && !w.getGameRules().getGameRuleBooleanValue(NIGHT);
    }

    /** Each tick of a world's own clock: with Eternal Night midnight, of a new day every 20 minutes so the moon still changes. */
    static void clock(WorldServer w) {
        if (w.getGameRules().getGameRuleBooleanValue(NIGHT)) {
            w.getWorldInfo().setWorldTime(w.getTotalWorldTime() / 24000L * 24000L + 18000L);
        }
    }

    /** How many times as many of a kind of mob may be about. */
    static int crowd(EnumCreatureType t) {
        return t == EnumCreatureType.monster && McplusCheats.on(MONSTERS) ? 3 : 1;
    }

    /** Whether players keep their items when they die (keepInventory is both). */
    static boolean keepsItems(World w) {
        return w.getGameRules().getGameRuleBooleanValue("keepInventory") || w.getGameRules().getGameRuleBooleanValue(KEEP_ITEMS);
    }

    static boolean keepsXp(World w) {
        return w.getGameRules().getGameRuleBooleanValue("keepInventory") || w.getGameRules().getGameRuleBooleanValue(KEEP_XP);
    }

    /** A monster that has just appeared: Armoured Mobs, Mob Enchantments and Spider Jockeys. */
    static void spawned(EntityLiving e) {
        if ((e instanceof EntityZombie || e instanceof EntitySkeleton) && McplusCheats.on(ARMOUR)) {
            for (int slot = 1; slot < 5; slot++) {
                ItemStack had = e.getCurrentItemOrArmor(slot);
                if (had == null || had.getItem() instanceof ItemArmor) { // (not the pumpkins of Halloween)
                    int n = e.getRNG().nextInt(100); // each piece by itself: about one mob in 40 has a full set
                    e.setCurrentItemOrArmor(slot, new ItemStack(EntityLiving.getArmorItemForSlot(slot, n < 36 ? 0 : n < 64 ? 1 : n < 88 ? 2 : n < 98 ? 3 : 4)));
                }
            }
        }
        if (McplusCheats.on(ENCHANT)) {
            for (int slot = 0; slot < 5; slot++) {
                enchant(e.getCurrentItemOrArmor(slot), e.getRNG());
            }
        }
        if (e instanceof EntitySpider && e.riddenByEntity == null && McplusCheats.on(JOCKEYS)) {
            EntitySkeleton s = new EntitySkeleton(e.worldObj);
            s.setLocationAndAngles(e.posX, e.posY, e.posZ, e.rotationYaw, 0.0F);
            s.onSpawnWithEgg(null);
            e.worldObj.spawnEntityInWorld(s);
            s.mountEntity(e);
        }
    }

    /** One to three enchantments of any level that can be on this thing together, in place of those it had. */
    private static void enchant(ItemStack s, java.util.Random r) {
        if (s == null) {
            return;
        }
        List<Enchantment> can = new ArrayList<Enchantment>();
        for (Enchantment c : Enchantment.enchantmentsList) {
            if (c != null && c.canApply(s)) {
                can.add(c);
            }
        }
        java.util.Map<Integer, Integer> on = new java.util.LinkedHashMap<Integer, Integer>();
        for (int n = 1 + r.nextInt(3); n > 0 && !can.isEmpty(); n--) {
            Enchantment c = can.get(r.nextInt(can.size()));
            on.put(c.effectId, c.getMinLevel() + r.nextInt(c.getMaxLevel() - c.getMinLevel() + 1));
            can.removeIf(o -> !o.canApplyTogether(c) || !c.canApplyTogether(o));
        }
        if (!on.isEmpty()) {
            EnchantmentHelper.setEnchantments(on, s);
        }
    }

    private static List<ItemStack> all;

    /** Random Drops: what a block gives instead of what it should: always the same for one thing in one world. */
    static ItemStack drop(World w, ItemStack s) {
        if (!McplusCheats.on(DROPS)) {
            return s;
        }
        if (all == null) {
            List<ItemStack> l = new ArrayList<ItemStack>();
            for (Item i : Item.itemsList) {
                if (i != null && i.getCreativeTab() != null && i.itemID != Block.bedrock.blockID && i.itemID != Block.endPortalFrame.blockID) {
                    i.getSubItems(i.itemID, i.getCreativeTab(), l);
                }
            }
            all = l;
        }
        long h = (w.getSeed() ^ (s.itemID * 32768L + s.getItemDamage() + 1L) * 0x9E3779B97F4A7C15L) * 0xBF58476D1CE4E5B9L;
        h = (h ^ h >>> 31) * 0x94D049BB133111EBL;
        ItemStack out = all.get((int) (((h ^ h >>> 29) & Long.MAX_VALUE) % all.size())).copy();
        out.stackSize = Math.min(s.stackSize, out.getMaxStackSize());
        return out;
    }

    /** One Heart, each tick of a player on the server; put back once the rule is off. */
    static void hearts(EntityPlayerMP p) {
        AttributeInstance a = p.getEntityAttribute(SharedMonsterAttributes.maxHealth);
        boolean on = McplusCheats.on(ONE_HEART);
        if (on != (a.getBaseValue() == 2.0)) {
            a.setAttribute(on ? 2.0 : 20.0);
            p.setHealth(on ? Math.min(p.getHealth(), 2.0F) : p.getHealth());
        }
    }
}
