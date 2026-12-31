package net.minecraft.src;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** mcplus: block names from newer versions as 1.6.4's block numbers, for the rule files of resource and shader packs. */
final class McplusBlockNames {
    /** 1.7 to 1.12's names of blocks 0 to 173 in order ("-": 1.6.4 has something else there or nothing). */
    private static final String[] NAMES = ("air stone grass dirt cobblestone planks sapling bedrock flowing_water water flowing_lava lava sand gravel gold_ore iron_ore "
        + "coal_ore log leaves sponge glass lapis_ore lapis_block dispenser sandstone noteblock bed golden_rail detector_rail sticky_piston web tallgrass deadbush piston "
        + "piston_head wool piston_extension yellow_flower red_flower brown_mushroom red_mushroom gold_block iron_block double_stone_slab stone_slab brick_block tnt "
        + "bookshelf mossy_cobblestone obsidian torch fire mob_spawner oak_stairs chest redstone_wire diamond_ore diamond_block crafting_table wheat farmland furnace "
        + "lit_furnace standing_sign wooden_door ladder rail stone_stairs wall_sign lever stone_pressure_plate iron_door wooden_pressure_plate redstone_ore "
        + "lit_redstone_ore unlit_redstone_torch redstone_torch stone_button snow_layer ice snow cactus clay reeds jukebox fence pumpkin netherrack soul_sand glowstone "
        + "portal lit_pumpkin cake unpowered_repeater powered_repeater - trapdoor monster_egg stonebrick brown_mushroom_block red_mushroom_block iron_bars glass_pane "
        + "melon_block pumpkin_stem melon_stem vine fence_gate brick_stairs stone_brick_stairs mycelium waterlily nether_brick nether_brick_fence nether_brick_stairs "
        + "nether_wart enchanting_table brewing_stand cauldron end_portal end_portal_frame end_stone dragon_egg redstone_lamp lit_redstone_lamp double_wooden_slab "
        + "wooden_slab cocoa sandstone_stairs emerald_ore ender_chest tripwire_hook tripwire emerald_block spruce_stairs birch_stairs jungle_stairs command_block beacon "
        + "cobblestone_wall flower_pot carrots potatoes wooden_button skull anvil trapped_chest light_weighted_pressure_plate heavy_weighted_pressure_plate "
        + "unpowered_comparator powered_comparator daylight_detector redstone_block quartz_ore hopper quartz_block quartz_stairs activator_rail dropper "
        + "stained_hardened_clay - - - - - - - - - - hay_block carpet hardened_clay coal_block").split(" ");
    /** 1.13's names for the plants, liquids and lights shader packs care about: name, number, metadata bits. */
    private static final Object[][] LATER = {
        {"grass_block", 2, 0xFFFF}, {"short_grass", 31, 1 << 1}, {"fern", 31, 1 << 2}, {"dead_bush", 32, 0xFFFF}, {"dandelion", 37, 0xFFFF}, {"poppy", 38, 0xFFFF},
        {"oak_leaves", 18, 0x1111}, {"spruce_leaves", 18, 0x2222}, {"birch_leaves", 18, 0x4444}, {"jungle_leaves", 18, 0x8888},
        {"oak_log", 17, 0x1111}, {"spruce_log", 17, 0x2222}, {"birch_log", 17, 0x4444}, {"jungle_log", 17, 0x8888},
        {"oak_sapling", 6, 0x1111}, {"spruce_sapling", 6, 0x2222}, {"birch_sapling", 6, 0x4444}, {"jungle_sapling", 6, 0x8888},
        {"cobweb", 30, 0xFFFF}, {"sugar_cane", 83, 0xFFFF}, {"lily_pad", 111, 0xFFFF}, {"nether_portal", 90, 0xFFFF}, {"jack_o_lantern", 91, 0xFFFF},
        {"wall_torch", 50, 0xFFFF}, {"redstone_wall_torch", 76, 0xFFFF}, {"snow_block", 80, 0xFFFF}, {"spawner", 52, 0xFFFF}, {"bricks", 45, 0xFFFF},
        {"stone_bricks", 98, 1}, {"nether_bricks", 112, 0xFFFF}, {"powered_rail", 27, 0xFFFF}, {"terracotta", 172, 0xFFFF}, {"melon", 103, 0xFFFF}};
    private static Map<String, int[]> byName;

    private McplusBlockNames() {}

    /** Every name, for the Tab key. */
    static List<String> all() {
        List<String> out = new java.util.ArrayList<String>(byName().keySet());
        java.util.Collections.sort(out);
        return out;
    }

    private static synchronized Map<String, int[]> byName() {
        if (byName == null) {
            Map<String, int[]> m = new HashMap<String, int[]>();
            for (int i = 0; i < NAMES.length; i++) {
                m.put(NAMES[i], new int[] {i, 0xFFFF});
            }
            m.remove("-");
            for (Object[] l : LATER) {
                m.put((String) l[0], new int[] {(Integer) l[1], (Integer) l[2]});
            }
            byName = m;
        }
        return byName;
    }

    /**
     * Adds the blocks a word means ("35", "35:1-3", "5-7", "minecraft:stone", "leaves:0,4", "minecraft:wheat:age=7") to
     * out as number << 16 | metadata bits. Block states of newer versions have no metadata here: the whole block then.
     * False when it is no block of 1.6.4.
     */
    static boolean parse(String word, List<Integer> out) {
        String s = word.startsWith("minecraft:") ? word.substring(10) : word;
        String[] p = s.split(":");
        int meta = 0xFFFF;
        if (p.length > 1 && p[1].matches("[0-9,-]+")) {
            meta = 0;
            for (int m : McplusCtm.numbers(p[1].replace(',', ' '))) {
                meta |= m < 16 ? 1 << m : 0;
            }
        }
        if (p[0].matches("\\d+(-\\d+)?")) {
            boolean any = false;
            for (int id : McplusCtm.numbers(p[0])) {
                if (id > 0 && id < 4096 && Block.blocksList[id] != null) {
                    out.add(id << 16 | meta);
                    any = true;
                }
            }
            return any;
        }
        int[] b = byName().get(p[0].toLowerCase());
        if (b == null || p.length > 1 && !p[1].contains("=") && !p[1].matches("[0-9,-]+")) {
            return false;
        }
        out.add(b[0] << 16 | meta & b[1]);
        return true;
    }
}
