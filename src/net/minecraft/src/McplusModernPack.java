package net.minecraft.src;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.JarURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.jar.JarFile;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import javax.imageio.ImageIO;
import com.google.gson.JsonObject;
import org.apache.commons.io.IOUtils;

/**
 * mcplus: "Modern Textures", a plain 1.6.4 resource pack made from a newer Minecraft's own textures. The built pack
 * ships in resources/mcplus/modern_textures.zip and is copied to resourcepacks at the first start (left off: switch it on in Resource Packs).
 * To remake it: run once with -Dmcplus.modernfrom=<zip of a newer client jar's assets with a pack.mcmeta of its pack_format; the bare jar has none and isn't seen as newer>, then copy the result over.
 * <p>
 * Building: every texture 1.6.4 has (the list comes from 1.6.4's own jar) is asked of the newer files through
 * McplusPackWrap (which knows the renames); one is kept only when it still fits 1.6.4: blocks and items square or
 * animation strips, everything else the same shape with the same see-through areas (so a mob or menu picture laid
 * out differently since is left to 1.6.4's own). Blocks newer than 1.6.4 are never asked for, so they're left out.
 */
final class McplusModernPack {
    static final String NAME = "Modern Textures.zip";
    private McplusModernPack() {}

    /** Renamed or moved since the rename table (made from 1.13): 1.6.4 path, newer path; "^" keeps the top half. */
    private static final String[][] LATER = {
        {"blocks/tallgrass", "block/short_grass"},
        {"blocks/stone_slab_side", "block/smooth_stone_slab_side"},
        {"blocks/stone_slab_top", "block/smooth_stone"},
        {"items/dye_powder_green", "item/green_dye"},
        {"items/dye_powder_red", "item/red_dye"},
        {"items/dye_powder_yellow", "item/yellow_dye"},
        {"items/sign", "item/oak_sign"},
        {"items/name_tag", "item/name_tag"},
        {"items/potion_overlay", "item/potion_overlay"},
        {"items/empty_armor_slot_helmet", "gui/sprites/container/slot/helmet"},
        {"items/empty_armor_slot_chestplate", "gui/sprites/container/slot/chestplate"},
        {"items/empty_armor_slot_leggings", "gui/sprites/container/slot/leggings"},
        {"items/empty_armor_slot_boots", "gui/sprites/container/slot/boots"},
        {"entity/arrow", "entity/projectiles/arrow"},
        {"entity/sign", "entity/signs/oak"},
        {"entity/iron_golem", "entity/iron_golem/iron_golem"},
        {"entity/squid", "entity/squid/squid"},
        {"entity/experience_orb", "entity/experience/experience_orb"},
        {"entity/slime/magmacube", "entity/slime/magmacube_v1"},
        {"entity/sheep/sheep_fur", "entity/sheep/sheep_wool"},
        {"entity/endercrystal/endercrystal", "entity/end_crystal/end_crystal"},
        {"entity/endercrystal/endercrystal_beam", "entity/end_crystal/end_crystal_beam"},
        {"entity/cow/cow", "entity/cow/cow_temperate^"},
        {"entity/cow/mooshroom", "entity/cow/mooshroom_red^"},
        {"entity/cow/mooshroom", "entity/cow/red_mooshroom^"},
        {"entity/pig/pig", "entity/pig/pig_temperate^"},
        {"entity/pig/pig_saddle", "entity/equipment/pig_saddle/saddle^"},
        {"entity/chicken", "entity/chicken/chicken_temperate"},
        {"entity/cat/red", "entity/cat/cat_red"},
        {"entity/cat/black", "entity/cat/cat_black"},
        {"entity/cat/siamese", "entity/cat/cat_siamese"},
        {"entity/snowman", "entity/snow_golem/snow_golem"},
        {"entity/blaze", "entity/blaze/blaze"},
        {"entity/silverfish", "entity/silverfish/silverfish"},
        {"entity/witch", "entity/witch/witch"},
        {"entity/minecart", "entity/minecart/minecart"},
        {"entity/lead_knot", "entity/lead_knot/lead_knot"},
        {"entity/spider_eyes", "entity/spider/spider_eyes"},
        {"entity/enchanting_table_book", "entity/enchantment/enchanting_table_book"},
        {"entity/beacon_beam", "entity/beacon/beacon_beam"},
        {"entity/end_portal", "entity/end_portal/end_portal"},
        {"environment/sun", "environment/celestial/sun"},
        {"entity/steve", "entity/player/wide/steve^"},
        {"models/armor/leather_layer_1", "entity/equipment/humanoid/leather"},
        {"models/armor/leather_layer_1_overlay", "entity/equipment/humanoid/leather_overlay"},
        {"models/armor/leather_layer_2", "entity/equipment/humanoid_leggings/leather"},
        {"models/armor/leather_layer_2_overlay", "entity/equipment/humanoid_leggings/leather_overlay"},
        {"models/armor/chainmail_layer_1", "entity/equipment/humanoid/chainmail"},
        {"models/armor/chainmail_layer_2", "entity/equipment/humanoid_leggings/chainmail"},
        {"models/armor/iron_layer_1", "entity/equipment/humanoid/iron"},
        {"models/armor/iron_layer_2", "entity/equipment/humanoid_leggings/iron"},
        {"models/armor/gold_layer_1", "entity/equipment/humanoid/gold"},
        {"models/armor/gold_layer_2", "entity/equipment/humanoid_leggings/gold"},
        {"models/armor/diamond_layer_1", "entity/equipment/humanoid/diamond"},
        {"models/armor/diamond_layer_2", "entity/equipment/humanoid_leggings/diamond"},
    };

    private static boolean skipped(String path) {
        return path.startsWith("textures/gui/title/");
    }

    /**
     * Pictures put together from newer ones (layouts found by matching Mojang's own pictures of both versions, pixel for
     * pixel). Each piece: where it goes in 1.6.4's picture (x, y), its size in the newer one (w, h), which newer picture and
     * where in it (x, y), and how it is turned (V upside down, R half round, Q a quarter clockwise, - as it is).
     */
    private static final String CHEST = "14 0 14 14 0 28 0 V;28 0 14 14 0 14 0 V;0 14 14 5 0 0 14 R;14 14 14 5 0 42 14 R;28 14 14 5 0 28 14 R;42 14 14 5 0 14 14 R;"
        + "14 19 14 14 0 28 19 V;28 19 14 14 0 14 19 V;0 33 14 10 0 0 33 R;14 33 14 10 0 42 33 R;28 33 14 10 0 28 33 R;42 33 14 10 0 14 33 R;"
        + "1 0 2 1 0 3 0 V;3 0 2 1 0 1 0 V;0 1 1 4 0 0 1 R;1 1 2 4 0 4 1 R;3 1 1 4 0 3 1 R;4 1 2 4 0 1 1 R";
    /** Picture 0 the right half, 1 the left. */
    private static final String DOUBLE_CHEST = "14 0 15 14 0 29 0 V;29 0 15 14 1 29 0 V;44 0 15 14 0 14 0 V;59 0 15 14 1 14 0 V;0 14 14 5 0 0 14 R;14 14 15 5 0 43 14 R;29 14 15 5 1 43 14 R;"
        + "44 14 14 5 1 29 14 R;58 14 15 5 1 14 14 R;73 14 15 5 0 14 14 R;"
        + "14 19 15 14 0 29 19 V;29 19 15 14 1 29 19 V;44 19 15 14 0 14 19 V;59 19 15 14 1 14 19 V;0 33 14 10 0 0 33 R;14 33 15 10 0 43 33 R;29 33 15 10 1 43 33 R;"
        + "44 33 14 10 1 29 33 R;58 33 15 10 1 14 33 R;73 33 15 10 0 14 33 R;"
        + "1 0 1 1 0 2 0 V;2 0 1 1 1 2 0 V;3 0 1 1 0 1 0 V;4 0 1 1 1 1 0 V;0 1 1 4 0 0 1 R;1 1 1 4 0 3 1 R;2 1 1 4 1 3 1 R;3 1 1 4 1 2 1 R;4 1 1 4 1 1 1 R;5 1 1 4 0 1 1 R";
    /** 26.3's (an ordinary block's picture). */
    private static final String SIGN = "2 0 24 2 0 0 0 -;2 2 24 12 0 0 2 -;26 2 2 12 0 24 2 -;26 0 24 2 0 0 16 -;28 2 24 12 0 0 18 -;0 2 2 12 0 24 18 -;"
        + "0 16 4 14 0 28 0 -;4 16 4 14 0 28 16 -;2 14 2 2 0 28 30 -";
    private static final String LEGS = ";0 13 3 3 0 53 3 -;13 13 3 3 0 50 3 R";

    private static BufferedImage rebuilt(McplusPackWrap modern, String bare) {
        if (bare.startsWith("entity/chest/christmas") && newer(modern, "entity/chest/christmas") == null) {
            bare = bare.replace("christmas", "normal"); // no presents in the pack: its ordinary chest, not 1.6.4's
        }
        if (bare.startsWith("entity/chest/")) {
            return bare.endsWith("_double") ? pieces(DOUBLE_CHEST, 128, 64, 64, newer(modern, bare.replace("_double", "_right")), newer(modern, bare.replace("_double", "_left")))
                : pieces(CHEST, 64, 64, 64, newer(modern, bare));
        }
        String bed = bare.equals("blocks/bed_head_top") ? "0 0 16 16 0 6 6 Q" : bare.equals("blocks/bed_feet_top") ? "0 0 16 16 0 6 28 Q"
            : bare.equals("blocks/bed_head_side") ? "0 7 6 16 0 22 6 Q;13 13 3 3 0 50 3 R" : bare.equals("blocks/bed_feet_side") ? "0 7 6 16 0 22 28 Q;0 13 3 3 0 53 3 -"
            : bare.equals("blocks/bed_head_end") ? "0 7 16 6 0 6 0 V" + LEGS : bare.equals("blocks/bed_feet_end") ? "0 7 16 6 0 22 22 V" + LEGS : null;
        if (bed != null) {
            BufferedImage all = newer(modern, "entity/bed/red");
            return all != null ? pieces(bed, 16, 16, 64, all) : bare.endsWith("_top") ? pieces("0 0 16 16 0 0 0 Q", 16, 16, 16, newer(modern, bare.contains("head") ? "block/red_bed_head_up" : "block/red_bed_foot_up"))
                : newer(modern, bare.equals("blocks/bed_head_side") ? "block/red_bed_head_east" : bare.equals("blocks/bed_feet_side") ? "block/red_bed_foot_east"
                : bare.equals("blocks/bed_feet_end") ? "block/red_bed_foot_south" : "block/bed_head_north"); // 26.3: ordinary blocks again
        }
        return bare.equals("entity/sign") ? pieces(SIGN, 64, 32, 32, newer(modern, "block/oak_sign")) : null;
    }

    /** w x h: the picture to make, at the size the newer ones (from pixels wide) are multiplied by. */
    private static BufferedImage pieces(String list, int w, int h, int from, BufferedImage... src) {
        for (BufferedImage s : src) {
            if (s == null || s.getWidth() != s.getHeight() || s.getWidth() % from != 0 || s.getWidth() != src[0].getWidth()) {
                return null;
            }
        }
        int k = src[0].getWidth() / from;
        BufferedImage o = new BufferedImage(w * k, h * k, BufferedImage.TYPE_INT_ARGB);
        for (String piece : list.split(";")) {
            String[] p = piece.split(" ");
            int[] n = new int[7];
            for (int i = 0; i < 7; i++) {
                n[i] = Integer.parseInt(p[i]) * (i == 4 ? 1 : k);
            }
            char turn = p[7].charAt(0);
            for (int y = 0; y < n[3]; y++) {
                for (int x = 0; x < n[2]; x++) {
                    int tx = turn == 'R' ? n[2] - 1 - x : turn == 'Q' ? n[3] - 1 - y : x;
                    int ty = turn == 'R' || turn == 'V' ? n[3] - 1 - y : turn == 'Q' ? x : y;
                    o.setRGB(n[0] + tx, n[1] + ty, src[n[4]].getRGB(n[5] + x, n[6] + y));
                }
            }
        }
        return o;
    }

    /** Sheets whose pictures are files of their own now: x y w h name (gui/icons and gui/widgets since 1.20.2). */
    private static final String[] ICONS = {
        "16 0 9 9 hud/heart/container", "25 0 9 9 hud/heart/container_blinking", "52 0 9 9 hud/heart/full", "61 0 9 9 hud/heart/half",
        "70 0 9 9 hud/heart/full_blinking", "79 0 9 9 hud/heart/half_blinking", "88 0 9 9 hud/heart/poisoned_full", "97 0 9 9 hud/heart/poisoned_half",
        "106 0 9 9 hud/heart/poisoned_full_blinking", "115 0 9 9 hud/heart/poisoned_half_blinking", "124 0 9 9 hud/heart/withered_full",
        "133 0 9 9 hud/heart/withered_half", "142 0 9 9 hud/heart/withered_full_blinking", "151 0 9 9 hud/heart/withered_half_blinking",
        "160 0 9 9 hud/heart/absorbing_full", "169 0 9 9 hud/heart/absorbing_half",
        "16 9 9 9 hud/armor_empty", "25 9 9 9 hud/armor_half", "34 9 9 9 hud/armor_full", "52 9 9 9 hud/heart/vehicle_container",
        "88 9 9 9 hud/heart/vehicle_full", "97 9 9 9 hud/heart/vehicle_half", "16 18 9 9 hud/air", "25 18 9 9 hud/air_bursting",
        "16 27 9 9 hud/food_empty", "52 27 9 9 hud/food_full", "61 27 9 9 hud/food_half", "88 27 9 9 hud/food_full_hunger", "97 27 9 9 hud/food_half_hunger",
        "133 27 9 9 hud/food_empty_hunger", "0 64 182 5 hud/experience_bar_background", "0 69 182 5 hud/experience_bar_progress"};
    private static final String[] WIDGETS = {"0 0 182 22 hud/hotbar", "0 22 24 23 hud/hotbar_selection", "0 46 200 20 widget/button_disabled",
        "0 66 200 20 widget/button", "0 86 200 20 widget/button_highlighted"};

    private static final String[] MOONS = {"0 0 32 32 full_moon", "32 0 32 32 waning_gibbous", "64 0 32 32 third_quarter", "96 0 32 32 waning_crescent",
        "0 32 32 32 new_moon", "32 32 32 32 waxing_crescent", "64 32 32 32 first_quarter", "96 32 32 32 waxing_gibbous"};
    /** (Places found by matching Mojang's own pictures of both versions.) */
    private static final String[] PARTICLES = particles();

    private static String[] particles() {
        List<String> l = new ArrayList<String>();
        for (int i = 0; i < 8; i++) {
            l.add(i * 8 + " 0 8 8 generic_" + i);
            l.add(i * 8 + " 64 8 8 effect_" + i);
            l.add(i * 8 + " 72 8 8 spell_" + i);
            l.add(i * 8 + " 80 8 8 spark_" + i);
        }
        for (int i = 0; i < 4; i++) {
            l.add(24 + i * 8 + " 8 8 8 splash_" + i);
        }
        for (int i = 1; i <= 26; i++) {
            l.add(i % 16 * 8 + " " + (112 + i / 16 * 8) + " 8 8 sga_" + (char) ('a' + i - 1));
        }
        l.addAll(java.util.Arrays.asList("0 16 8 8 bubble", "0 24 8 8 flame", "8 24 8 8 lava", "0 32 8 8 note", "8 32 8 8 critical_hit", "16 32 8 8 enchanted_hit",
            "0 40 8 8 heart", "8 40 8 8 angry", "16 40 8 8 glint", "0 56 8 8 drip_hang", "8 56 8 8 drip_fall", "16 56 8 8 drip_land"));
        return l.toArray(new String[0]);
    }

    /** Whether made() starts from 1.6.4's own picture (they're the only ones it needs read). */
    static boolean sheeted(String bare) {
        return bare.equals("gui/icons") || bare.equals("gui/widgets") || bare.equals("environment/moon_phases") || bare.equals("particle/particles")
            || bare.startsWith("painting/") || bare.startsWith("entity/villager/");
    }

    /** A 1.6.4 picture that has to be put together from the pack's newer ones, or null. */
    static BufferedImage made(McplusPackWrap modern, String bare, BufferedImage was) {
        if (bare.startsWith("entity/chest/")) {
            return modern.format == 4 ? null : rebuilt(modern, bare); // (1.13 and 1.14 still had the old chests)
        }
        BufferedImage made = rebuilt(modern, bare);
        if (made != null || modern.mcplusHas("textures/" + bare + ".png") && !bare.startsWith("entity/")) {
            return made;
        }
        switch (bare) {
            case "gui/icons":
                return sheet(modern, "gui/sprites/", ICONS, was);
            case "gui/widgets":
                return sheet(modern, "gui/sprites/", WIDGETS, was);
            case "environment/moon_phases":
                return sheet(modern, "environment/celestial/moon/", MOONS, was);
            case "particle/particles":
                return sheet(modern, "particle/", PARTICLES, was);
            case "items/compass":
            case "items/clock":
                return strip(modern, bare.substring(6));
            default:
                return McplusPackMobs.make(modern, bare, was);
        }
    }

    /** Where in the pack a picture renamed since is, or null ("^": only its top half is wanted). */
    static String later(McplusPackWrap modern, String bare) {
        for (String[] l : LATER) {
            if (l[0].equals(bare)) {
                for (String part : PARTS) {
                    String name = (part.isEmpty() ? "" : part + "/") + "assets/minecraft/textures/" + l[1].replace("^", "") + ".png";
                    if (modern.raw.hasResourceName(name)) {
                        return name;
                    }
                }
            }
        }
        return null;
    }

    /** 1.6.4's own sheet with the pack's single pictures put in their places; null when it has none of them. */
    private static BufferedImage sheet(McplusPackWrap modern, String folder, String[] list, BufferedImage was) {
        List<BufferedImage> found = new ArrayList<BufferedImage>();
        int k = 0;
        for (String s : list) {
            String[] p = s.split(" ");
            int w = Integer.parseInt(p[2]), h = Integer.parseInt(p[3]);
            BufferedImage im = newer(modern, folder + p[4]);
            if (im != null && (im.getWidth() % w != 0 || im.getWidth() / w > 8 || im.getHeight() != im.getWidth() / w * h)) {
                im = null; // another shape (a frame that is stretched)
            }
            found.add(im);
            k = im == null ? k : Math.max(k, im.getWidth() / w);
        }
        if (k == 0) {
            return null;
        }
        BufferedImage o = new BufferedImage(was.getWidth() * k, was.getHeight() * k, BufferedImage.TYPE_INT_ARGB);
        java.awt.Graphics2D g = o.createGraphics(); // (nearest by default: pixels stay sharp)
        g.drawImage(was, 0, 0, o.getWidth(), o.getHeight(), null);
        g.setComposite(java.awt.AlphaComposite.Src);
        for (int i = 0; i < list.length; i++) {
            String[] p = list[i].split(" ");
            if (found.get(i) != null) {
                g.drawImage(found.get(i), Integer.parseInt(p[0]) * k, Integer.parseInt(p[1]) * k, Integer.parseInt(p[2]) * k, Integer.parseInt(p[3]) * k, null);
            }
        }
        g.dispose();
        return o;
    }

    /** Where packs keep what only some versions use (overlays), tried after the pack itself. */
    private static final String[] PARTS = {"", "1_21_5", "1_21_9", "26_1"};

    /** A newer file by its path under textures/, or null. */
    static BufferedImage newer(McplusPackWrap modern, String path) {
        boolean top = path.endsWith("^");
        ResourceLocation loc = new ResourceLocation("textures/" + (top ? path.substring(0, path.length() - 1) : path) + ".png");
        for (String part : PARTS) {
            try (InputStream in = part.isEmpty() ? modern.mcplusRaw(loc) : modern.mcplusRaw(part + "/assets/minecraft/" + loc.getResourcePath())) {
                BufferedImage im = in == null ? null : read(in);
                if (im != null) {
                    return !top || im.getWidth() != im.getHeight() ? im : im.getSubimage(0, 0, im.getWidth(), im.getHeight() / 2);
                }
            } catch (Exception e) {
                // try the next
            }
        }
        return null;
    }

    /** A picture of a newer pack as it looks in the game: greys as they are (flat), and one colour see-through where the file says so. */
    static BufferedImage read(InputStream in) throws IOException {
        byte[] b = IOUtils.toByteArray(in);
        BufferedImage im = ImageIO.read(new java.io.ByteArrayInputStream(b));
        int at = oneClear(b);
        if (im == null || at < 0) {
            return flat(im);
        }
        // Java leaves this out: clouds, fire and grass edges came out black
        int bands = b[25] == 2 ? 3 : 1;
        java.awt.image.Raster r = im.getRaster();
        BufferedImage from = flat(im), o = new BufferedImage(im.getWidth(), im.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < o.getHeight(); y++) {
            for (int x = 0; x < o.getWidth(); x++) {
                boolean clear = true;
                for (int i = 0; i < bands; i++) {
                    clear &= r.getSample(x, y, i) == ((b[at + i * 2] & 255) << 8 | b[at + i * 2 + 1] & 255);
                }
                o.setRGB(x, y, clear ? 0 : from.getRGB(x, y));
            }
        }
        return o;
    }

    /** Where a PNG without see-through pixels of its own names one colour as see-through (its tRNS chunk's data), or -1. */
    static int oneClear(byte[] b) {
        if (b.length < 33 || b[25] != 0 && b[25] != 2) {
            return -1;
        }
        for (int i = 8; i >= 0 && i + 8 < b.length;) {
            String kind = new String(b, i + 4, 4, java.nio.charset.StandardCharsets.ISO_8859_1);
            if (kind.equals("tRNS")) {
                return i + 8;
            }
            if (kind.equals("IDAT")) {
                return -1;
            }
            i += 12 + ((b[i] & 255) << 24 | (b[i + 1] & 255) << 16 | (b[i + 2] & 255) << 8 | b[i + 3] & 255);
        }
        return -1;
    }

    /**
     * Newer textures are often greyscale PNGs (stone, grass), whose grey Java takes as linear light and brightens on
     * getRGB; 1.6.4 would show them washed out. Grey (and grey+alpha) images are copied value for value instead.
     */
    static BufferedImage flat(BufferedImage im) {
        if (im == null || im.getColorModel().getColorSpace().getType() != java.awt.color.ColorSpace.TYPE_GRAY) {
            return im;
        }
        java.awt.image.Raster r = im.getRaster();
        int bands = r.getNumBands(), max = (1 << im.getColorModel().getComponentSize(0)) - 1;
        BufferedImage o = new BufferedImage(im.getWidth(), im.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < o.getHeight(); y++) {
            for (int x = 0; x < o.getWidth(); x++) {
                int v = r.getSample(x, y, 0) * 255 / max;
                int a = bands > 1 ? r.getSample(x, y, 1) * 255 / max : 255;
                o.setRGB(x, y, a << 24 | v << 16 | v << 8 | v);
            }
        }
        return o;
    }

    private static byte[] png(BufferedImage im) throws IOException {
        java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
        ImageIO.write(im, "png", b);
        return b.toByteArray();
    }

    /** Frames kept as separate files since 1.13 (compass_00...), one under another as 1.6.4 wants; null if none. */
    private static BufferedImage strip(McplusPackWrap modern, String name) {
        List<BufferedImage> frames = new ArrayList<BufferedImage>();
        for (int i = 0; ; i++) {
            BufferedImage f = newer(modern, String.format("item/%s_%02d", name, i));
            if (f == null) {
                break;
            }
            frames.add(f);
        }
        if (frames.isEmpty()) {
            return null;
        }
        int w = frames.get(0).getWidth();
        BufferedImage s = new BufferedImage(w, w * frames.size(), BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i < frames.size(); i++) {
            s.getGraphics().drawImage(frames.get(i), 0, i * w, w, w, null);
        }
        return s;
    }

    /** Fast graphics' leaves: the see-through gaps filled with 1.6.4's dark grey. */
    static BufferedImage opaque(BufferedImage leaves) {
        BufferedImage o = new BufferedImage(leaves.getWidth(), leaves.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < o.getHeight(); y++) {
            for (int x = 0; x < o.getWidth(); x++) {
                int c = leaves.getRGB(x, y);
                o.setRGB(x, y, (c >>> 24) < 128 ? 0xFF2C2C2C : c | 0xFF000000);
            }
        }
        return o;
    }

    /** What the last build kept and left out (for the self-test). */
    static int kept, misshapen, missing, styled;

    private static volatile boolean ready;

    /** First start (main thread, once the pack list exists): put the pack that ships with the game in resourcepacks. */
    static void startup(Minecraft mc) {
        File out = new File(mc.getResourcePackRepository().getDirResourcepacks(), NAME);
        String from = System.getProperty("mcplus.modernfrom"); // remake it from a newer client jar or vanilla pack
        if (from != null) {
            try {
                build(new File(from), out);
                System.out.println("[mcplus] Modern Textures: kept " + kept + ", other shape " + misshapen + ", not there " + missing);
                ready = true;
            } catch (Exception e) {
                System.out.println("[mcplus] Modern Textures not made: " + e);
            }
            return;
        }
        if (McplusOptions.modernPackBuilt && !out.exists()) {
            return; // the player threw it away
        }
        try (InputStream in = McplusModernPack.class.getResourceAsStream("/mcplus/modern_textures.zip")) {
            byte[] b = in == null ? null : IOUtils.toByteArray(in);
            if (b == null || out.length() == b.length) {
                return; // (an older one is replaced)
            }
            out.getParentFile().mkdirs();
            try (OutputStream o = new FileOutputStream(out)) {
                o.write(b);
            }
            McplusOptions.modernPackBuilt = true; // left off: players switch it on in Resource Packs
        } catch (IOException e) {
            System.out.println("[mcplus] Modern Textures not copied: " + e);
        }
    }

    /** Each frame (main thread): once built, the pack goes on top of the stack, while no world is open. */
    static void tick(Minecraft mc) {
        if (!ready || mc.theWorld != null || mc.currentScreen instanceof GuiMcplusResourcePacks) {
            return;
        }
        ready = false;
        McplusOptions.modernPackBuilt = true;
        ResourcePackRepository repo = mc.getResourcePackRepository();
        repo.updateRepositoryEntriesAll();
        List<Object> stack = new ArrayList<Object>(repo.getRepositoryEntries());
        for (Object o : repo.getRepositoryEntriesAll()) {
            if (((ResourcePackRepositoryEntry) o).getResourcePackName().equals(NAME)) {
                stack.add(o);
            }
        }
        repo.mcplusSetEntries(stack, mc.gameSettings);
        mc.refreshResources();
    }

    /** Builds the pack from a newer client jar or a vanilla resource pack zip. */
    static void build(File source, File out) throws Exception {
        InputStream icon = McplusModernPack.class.getResourceAsStream("/mcplus/modern_textures.png");
        build(source, out, "Newer Minecraft's textures, made for 1.6.4", icon == null ? null : IOUtils.toByteArray(icon), false);
    }

    /** Builds a 1.6.4 pack from a newer pack: its description and icon (PNG bytes, or null for the source's). */
    static void build(File source, File out, String description, byte[] icon, boolean sounds) throws Exception {
        kept = misshapen = missing = styled = 0;
        McplusPackWrap modern = new McplusPackWrap(new FileResourcePack(source));
        File tmp = new File(out.getPath() + ".part");
        java.util.Map<String, URL> old = oldFiles();
        try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(tmp))) {
            JsonObject pack = new JsonObject();
            pack.addProperty("pack_format", 1);
            pack.addProperty("description", description);
            JsonObject top = new JsonObject();
            top.add("pack", pack);
            put(z, "pack.mcmeta", top.toString().getBytes("UTF-8"));
            if (icon == null) {
                try (InputStream in = modern.mcplusRaw("pack.png")) {
                    icon = in == null ? null : IOUtils.toByteArray(in);
                }
            }
            if (icon != null) {
                put(z, "pack.png", icon);
            }
            for (String name : old.keySet()) {
                if (!name.startsWith("assets/minecraft/textures/") || !name.endsWith(".png") || name.startsWith("assets/minecraft/textures/gui/title/")) {
                    continue;
                }
                String path = name.substring("assets/minecraft/".length());
                if (skipped(path)) {
                    continue;
                }
                String bare = path.substring("textures/".length(), path.length() - 4);
                ResourceLocation loc = new ResourceLocation(path);
                byte[] png = null;
                BufferedImage now = null, was = null;
                try {
                    was = ImageIO.read(old.get(name).openStream());
                    for (String[] l : LATER) {
                        if (l[0].equals(bare) && now == null) {
                            now = newer(modern, l[1]);
                        }
                    }
                    BufferedImage made = made(modern, bare, was);
                    if (made != null) {
                        put(z, name, png(made));
                        if (made.getHeight() > made.getWidth() && old.containsKey(name + ".mcmeta")) { // compass, clock: 1.6.4's own animation goes with it
                            try (InputStream in = old.get(name + ".mcmeta").openStream()) {
                                put(z, name + ".mcmeta", IOUtils.toByteArray(in));
                            }
                        }
                        kept++;
                        continue;
                    }
                    if (bare.startsWith("entity/chest/")) {
                        missing++; // the newer layout as it is would be drawn scrambled
                        continue;
                    }
                    if (bare.startsWith("blocks/leaves_") && bare.endsWith("_opaque")) {
                        try (InputStream in = modern.getInputStream(new ResourceLocation(path.replace("_opaque", "")))) {
                            now = opaque(read(in));
                        }
                    }
                    if (now != null) {
                        png = png(now);
                    } else if (modern.resourceExists(loc)) {
                        try (InputStream in = modern.getInputStream(loc)) {
                            now = read(in);
                            png = png(now);
                        }
                    }
                } catch (Exception e) {
                    now = null;
                }
                if (sounds && (now == null || !fits(path, was, now))) {
                    BufferedImage like = McplusPackMobs.styled(modern, bare, was); // nothing for it in the pack
                    if (like != null) {
                        put(z, name, png(like));
                        kept++;
                        styled++;
                        continue;
                    }
                }
                if (now == null) {
                    missing++;
                    continue;
                }
                if (now == null || was == null || !fits(path, was, now)) {
                    misshapen++;
                    continue;
                }
                put(z, name, png);
                kept++;
                ResourceLocation meta = new ResourceLocation(path + ".mcmeta");
                if (modern.resourceExists(meta)) {
                    try (InputStream in = modern.getInputStream(meta)) {
                        put(z, name + ".mcmeta", IOUtils.toByteArray(in));
                    }
                }
            }
            if (sounds) {
                sounds(modern, z);
            }
        } finally {
            modern.close();
        }
        out.delete();
        if (!tmp.renameTo(out)) {
            throw new IOException("couldn't save " + out);
        }
    }

    /** 1.6.4 sound names and the newer name for the same sound, where no rule below finds it. */
    private static final String[][] EVENTS = {
        {"random.chestopen", "block.chest.open"}, {"random.chestclosed", "block.chest.close"},
        {"damage.hit", "entity.player.hurt"}, {"damage.fallbig", "entity.player.big_fall"}, {"damage.fallsmall", "entity.player.small_fall"},
        {"random.door_open", "block.wooden_door.open"}, {"random.door_close", "block.wooden_door.close"},
        {"random.glass", "block.glass.break"}, {"random.bow", "entity.arrow.shoot"}, {"random.bowhit", "entity.arrow.hit"},
        {"random.explode", "entity.generic.explode"}, {"random.click", "block.stone_button.click_on"},
        {"random.pop", "entity.item.pickup"}, {"random.fuse", "entity.tnt.primed"}, {"random.fizz", "block.fire.extinguish"},
        {"random.eat", "entity.generic.eat"}, {"random.burp", "entity.player.burp"}, {"random.drink", "entity.generic.drink"},
        {"random.orb", "entity.experience_orb.pickup"}, {"random.levelup", "entity.player.levelup"}, {"random.break", "entity.item.break"},
        {"random.anvil_land", "block.anvil.land"}, {"random.anvil_use", "block.anvil.use"}, {"random.anvil_break", "block.anvil.destroy"},
        {"liquid.splash", "entity.generic.splash"}, {"liquid.swim", "entity.generic.swim"}, {"liquid.water", "block.water.ambient"},
        {"liquid.lava", "block.lava.ambient"}, {"liquid.lavapop", "block.lava.pop"},
        {"ambient.weather.rain", "weather.rain"}, {"ambient.weather.thunder", "entity.lightning_bolt.thunder"},
        {"fire.fire", "block.fire.ambient"}, {"fire.ignite", "item.flintandsteel.use"},
        {"tile.piston.out", "block.piston.extend"}, {"tile.piston.in", "block.piston.contract"},
    };

    /** The newer sound name for a 1.6.4 one ("dig.grass" -> "block.grass.break"), or null. */
    private static String newerEvent(String old) {
        for (String[] e : EVENTS) {
            if (e[0].equals(old)) {
                return e[1];
            }
        }
        String[] p = old.split("\\.");
        if (p.length == 2 && (p[0].equals("dig") || p[0].equals("step"))) {
            String m = p[1].equals("cloth") ? "wool" : p[1];
            return "block." + m + (p[0].equals("dig") ? ".break" : ".step");
        }
        if (p.length == 3 && p[0].equals("mob")) {
            String what = p[2].equals("say") ? "ambient" : p[2];
            return "entity." + p[1] + "." + what;
        }
        return null;
    }

    /** Sounds read last build (for the self-test). */
    static int soundsKept;

    /**
     * The pack's sound files under 1.6.4's names (step/grass1.ogg replaces 1.6.4's own), and a sounds.json giving
     * 1.6.4's events the pack's sounds where newer versions renamed them (chests, getting hurt).
     */
    private static void sounds(McplusPackWrap modern, ZipOutputStream z) throws IOException {
        soundsKept = 0;
        for (String f : modern.soundFiles()) {
            try (InputStream in = modern.getInputStream(new ResourceLocation(f))) {
                String to = McplusPackWrap.newerSound(f); // kept the newer way (sounds/...), which the game reads back as f
                put(z, to != null ? to : "assets/minecraft/" + f, IOUtils.toByteArray(in));
                soundsKept++;
            } catch (IOException e) {
                // not there after all
            }
        }
        JsonObject js = modern.soundsJson();
        if (js == null) {
            return;
        }
        music(modern, js, "music.game", "", z);
        music(modern, js, "music.nether", "nether/", z);
        music(modern, js, "music.end", "end/", z);
        // 1.6.4's sound names, and the files it can play: its own and the ones copied above
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.sndManager == null) {
            return;
        }
        SoundPool pool = mc.sndManager.mcplusSounds();
        java.util.Set<String> copied = new java.util.HashSet<String>(modern.soundFiles());
        JsonObject out = new JsonObject();
        for (String old : new java.util.TreeSet<String>(pool.mcplusEvents())) {
            String newer = newerEvent(old);
            if (newer == null || !js.has(newer)) {
                continue;
            }
            java.util.List<String> files = new java.util.ArrayList<String>();
            eventFiles(js, newer, files, 0);
            for (java.util.Iterator<String> it = files.iterator(); it.hasNext();) {
                String f = it.next();
                if (!copied.contains("sound/" + f + ".ogg") && !pool.mcplusHas(f + ".ogg")) {
                    it.remove(); // a newer version's sound this game doesn't have
                }
            }
            if (!files.isEmpty()) {
                JsonObject src = js.getAsJsonObject(newer);
                JsonObject ev = new JsonObject();
                ev.addProperty("replace", src.has("replace") && src.get("replace").getAsBoolean());
                com.google.gson.JsonArray a = new com.google.gson.JsonArray();
                for (String f : files) {
                    a.add(new com.google.gson.JsonPrimitive(f));
                }
                ev.add("sounds", a);
                out.add(old, ev);
            }
        }
        if (out.entrySet().size() > 0) {
            put(z, "assets/minecraft/sounds.json", out.toString().getBytes("UTF-8"));
        }
    }

    /** Start of the names of tracks that play instead of the game's own (a mash-up's music). */
    static final String MASHUP = "mashup_";

    /** A pack's own music for a dimension, where the game finds it (SoundManager then plays only these). */
    private static void music(McplusPackWrap modern, JsonObject js, String event, String folder, ZipOutputStream z) throws IOException {
        List<String> files = new ArrayList<String>();
        eventFiles(js, event, files, 0);
        for (String f : new java.util.LinkedHashSet<String>(files)) {
            if (!f.startsWith("music/") || f.startsWith("music/game/")) {
                continue; // the game's own, or copied already
            }
            try (InputStream in = modern.mcplusRaw(new ResourceLocation("sounds/" + f + ".ogg"))) {
                if (in != null) {
                    put(z, "assets/minecraft/sounds/music/game/" + folder + MASHUP + f.substring(6).toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9_]", "_") + ".ogg", IOUtils.toByteArray(in));
                    soundsKept++;
                }
            }
        }
    }

    /** The sound files a newer event plays, following events that point at other events. */
    private static void eventFiles(JsonObject js, String event, java.util.List<String> out, int depth) {
        if (depth > 4 || !js.has(event) || !js.get(event).isJsonObject() || !js.getAsJsonObject(event).has("sounds")) {
            return;
        }
        for (com.google.gson.JsonElement s : js.getAsJsonObject(event).getAsJsonArray("sounds")) {
            if (s.isJsonPrimitive()) {
                out.add(s.getAsString());
            } else if (s.isJsonObject() && s.getAsJsonObject().has("name")) {
                JsonObject o = s.getAsJsonObject();
                if (o.has("type") && "event".equals(o.get("type").getAsString())) {
                    eventFiles(js, o.get("name").getAsString(), out, depth + 1);
                } else {
                    out.add(o.get("name").getAsString());
                }
            }
        }
    }

    private static void put(ZipOutputStream z, String name, byte[] b) throws IOException {
        z.putNextEntry(new ZipEntry(name));
        z.write(b);
        z.closeEntry();
    }

    /** 1.6.4's own textures (from its jar, or a folder of them), by name under the jar's root. */
    private static java.util.Map<String, URL> oldFiles() throws Exception {
        String probe = "assets/minecraft/textures/blocks/stone.png";
        URL u = DefaultResourcePack.class.getResource("/" + probe);
        if (u == null) {
            throw new IOException("1.6.4's textures not found");
        }
        java.util.Map<String, URL> m = new java.util.TreeMap<String, URL>();
        if ("jar".equals(u.getProtocol())) {
            JarURLConnection c = (JarURLConnection) u.openConnection();
            c.setUseCaches(false);
            String base = u.toString().substring(0, u.toString().length() - probe.length());
            try (JarFile j = new JarFile(new File(c.getJarFileURL().toURI()))) {
                for (Enumeration<? extends ZipEntry> en = j.entries(); en.hasMoreElements();) {
                    String n = en.nextElement().getName();
                    if (n.startsWith("assets/minecraft/textures/")) {
                        m.put(n, new URL(base + n));
                    }
                }
            }
        } else {
            File root = new File(u.toURI()).getParentFile().getParentFile().getParentFile().getParentFile().getParentFile();
            walk(root, new File(root, "assets/minecraft/textures"), m);
        }
        return m;
    }

    private static void walk(File root, File dir, java.util.Map<String, URL> m) throws Exception {
        File[] fs = dir.listFiles();
        if (fs == null) {
            return;
        }
        for (File f : fs) {
            if (f.isDirectory()) {
                walk(root, f, m);
            } else {
                m.put(root.toURI().relativize(f.toURI()).getPath(), f.toURI().toURL());
            }
        }
    }

    /** Whether a newer picture can stand in for 1.6.4's. */
    static boolean fits(String path, BufferedImage was, BufferedImage now) {
        int w = was.getWidth(), h = was.getHeight(), nw = now.getWidth(), nh = now.getHeight();
        if (path.startsWith("textures/blocks/") || path.startsWith("textures/items/")) {
            // squares or animation strips, at any size
            return h % w == 0 && nh % nw == 0 && (h == w || nh > nw); // a 1.6.4 strip (fire, compass) needs one
        }
        if ((long) w * nh != (long) h * nw) {
            return false; // another shape: laid out differently
        }
        if (path.startsWith("textures/entity/") || path.startsWith("textures/models/armor/") || path.startsWith("textures/environment/")) {
            // laid out as they were (the ones that changed are put together in McplusPackMobs); themed ones can have holes
            return !path.startsWith("textures/entity/chest/") && !path.endsWith("/bat.png") && !path.endsWith("/boat.png") && !path.contains("/horse/")
                && !path.endsWith("_villager.png") && !path.endsWith("/zombie_pigman.png");
        }
        // the same see-through areas (where the parts of a mob or menu sit), compared at 1.6.4's size
        int both = 0, either = 0;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                boolean a = (was.getRGB(x, y) >>> 24) > 16;
                boolean b = (now.getRGB(x * nw / w, y * nh / h) >>> 24) > 16;
                if (a && b) {
                    both++;
                }
                if (a || b) {
                    either++;
                }
            }
        }
        return either == 0 || both >= either * 0.85;
    }
}
