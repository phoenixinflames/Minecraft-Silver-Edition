package net.minecraft.src;

import java.awt.image.BufferedImage;
import java.util.Locale;

/**
 * mcplus: pictures for 1.6.4's mobs and blocks whose layout changed since, put together from a newer pack's (bat, boat,
 * horses, villagers, zombie villager, zombie pigman, mob heads, paintings, redstone dust, explosion). Where a pack has
 * none at all, 1.6.4's own picture is given the colours of something like it from the pack (styled).
 * Boxes are {texture u, v, size x, y, z}, as the game's models have them.
 */
final class McplusPackMobs {
    private static final int LEFT = 0, FRONT = 1, RIGHT = 2, BACK = 3, TOP = 4, BOTTOM = 5;

    private McplusPackMobs() {}

    private static BufferedImage get(McplusPackWrap p, String path) {
        return McplusModernPack.newer(p, path);
    }

    /** The picture for 1.6.4, or null when this isn't one of these or the pack has nothing for it. */
    static BufferedImage make(McplusPackWrap p, String bare, BufferedImage was) {
        if (bare.startsWith("entity/horse/")) {
            return horse(p, bare.substring(13));
        }
        if (bare.startsWith("entity/villager/")) {
            return villager(p, bare.substring(16), was);
        }
        if (bare.startsWith("items/skull_")) {
            String m = bare.substring(12);
            return head(get(p, m.equals("wither") ? "entity/skeleton/wither_skeleton" : m.equals("steve") ? "entity/player/wide/steve" : "entity/" + m + "/" + m), m.equals("steve"));
        }
        switch (bare) {
            case "entity/bat":
                BufferedImage b = get(p, "entity/bat");
                return bat(b != null ? b : get(p, "entity/bat/bat"));
            case "entity/boat":
                BufferedImage oak = get(p, "entity/boat/oak");
                return boat(oak != null ? oak : get(p, "entity/boat/boat_oak"));
            case "entity/slime/magmacube":
                return magmaCube(get(p, bare));
            case "entity/zombie/zombie_villager":
                return zombieVillager(p);
            case "entity/zombie_pigman":
                return pigman(get(p, "entity/piglin/zombified_piglin"));
            case "painting/paintings_kristoffer_zetterstrand":
                return paintings(p, was);
            case "entity/explosion":
                return explosion(p);
            case "blocks/redstone_dust_cross":
            case "blocks/redstone_dust_line":
                return dust(p, bare.endsWith("cross"));
            case "blocks/redstone_dust_cross_overlay":
            case "blocks/redstone_dust_line_overlay":
                return dust(p, true) == null ? null : blank(16, 16); // 1.6.4's white sparkles, not in the pack's dust
            default:
                return null;
        }
    }

    // ---- copying sides of boxes ----

    private static float[] face(int[] b, int f) {
        return McplusHorseTexture.face(b, f);
    }

    private static float[] part(float[] r, float x0, float x1, float y0, float y1) {
        return McplusHorseTexture.part(r, x0, x1, y0, y1);
    }

    private static BufferedImage blank(float w, float h) {
        return new BufferedImage(Math.round(w), Math.round(h), BufferedImage.TYPE_INT_ARGB);
    }

    /** Copies s (in src, ks pixels to a unit) onto d (in dst, kd pixels to a unit), stretched to fit; see-through parts too unless over. */
    private static void copy(BufferedImage src, float ks, float[] s, BufferedImage dst, float kd, float[] d, boolean over) {
        int x0 = Math.round(d[0] * kd), y0 = Math.round(d[1] * kd), x1 = Math.round((d[0] + d[2]) * kd), y1 = Math.round((d[1] + d[3]) * kd);
        for (int y = y0; y < Math.min(y1, dst.getHeight()); y++) {
            for (int x = x0; x < Math.min(x1, dst.getWidth()); x++) {
                int sx = (int) ((s[0] + (x - x0 + 0.5F) / (x1 - x0) * s[2]) * ks), sy = (int) ((s[1] + (y - y0 + 0.5F) / (y1 - y0) * s[3]) * ks);
                if (sx < src.getWidth() && sy < src.getHeight()) {
                    int c = src.getRGB(sx, sy);
                    if (!over || c >>> 24 > 100) {
                        dst.setRGB(x, y, c);
                    }
                }
            }
        }
    }

    private static float[] area(float x, float y, float w, float h) {
        return new float[] {x, y, w, h};
    }

    /** The later pictures over the first, at the size of the biggest. */
    private static BufferedImage over(BufferedImage... l) {
        BufferedImage o = null;
        for (BufferedImage i : l) {
            if (i != null && (o == null || i.getWidth() > o.getWidth())) {
                o = i;
            }
        }
        if (l[0] == null) {
            return null;
        }
        BufferedImage r = blank(o.getWidth(), o.getHeight());
        for (BufferedImage i : l) {
            if (i != null) {
                r.getGraphics().drawImage(i, 0, 0, r.getWidth(), r.getHeight(), null);
            }
        }
        return r;
    }

    // ---- mobs ----

    private static BufferedImage horse(McplusPackWrap p, String name) {
        boolean armour = name.startsWith("armor/horse_armor_");
        BufferedImage n = get(p, "entity/horse/" + name);
        if (armour) {
            BufferedImage later = get(p, "entity/equipment/horse_body/" + name.substring(18));
            n = later != null ? later : n;
        }
        if (n == null || n.getWidth() != n.getHeight()) {
            return null;
        }
        if (!armour && !name.contains("markings")) { // the saddle is a picture of its own since 1.21.5
            String who = name.equals("donkey") || name.equals("mule") ? name : name.equals("horse_skeleton") ? "skeleton_horse" : name.equals("horse_zombie") ? "zombie_horse" : "horse";
            int k = n.getWidth() / 64;
            if (n.getRGB(40 * k, 4 * k) >>> 24 == 0) {
                n = over(n, get(p, "entity/equipment/" + who + "_saddle/saddle"));
            }
        }
        return McplusHorseTexture.toOld(n);
    }

    private static BufferedImage villager(McplusPackWrap p, String who, BufferedImage was) {
        String job = who.equals("villager") ? null : who.equals("priest") ? "cleric" : who.equals("smith") ? "weaponsmith" : who;
        BufferedImage skin = get(p, "entity/villager/villager"), coat = get(p, "entity/villager/type/plains"), work = job == null ? null : get(p, "entity/villager/profession/" + job);
        if (skin == null && (coat != null || work != null)) {
            skin = was; // only the clothes in the pack
        }
        BufferedImage r = over(skin, coat, work);
        return r == null || r.getWidth() != r.getHeight() ? null : hatted(r);
    }

    /** Newer villagers wear their hat, hair or glasses as a second head round the first; 1.6.4 has only the one. */
    private static BufferedImage hatted(BufferedImage r) {
        float k = r.getWidth() / 64.0F;
        copy(r, k, area(40, 0, 16, 8), r, k, area(8, 0, 16, 8), true);
        copy(r, k, area(32, 8, 32, 10), r, k, area(0, 8, 32, 10), true);
        return r;
    }

    private static BufferedImage zombieVillager(McplusPackWrap p) {
        BufferedImage n = over(get(p, "entity/zombie_villager/zombie_villager"), get(p, "entity/zombie_villager/type/plains"));
        if (n == null || n.getWidth() != n.getHeight()) {
            return null;
        }
        hatted(n);
        float k = n.getWidth() / 64.0F;
        BufferedImage o = blank(n.getWidth(), n.getHeight());
        copy(n, k, area(0, 0, 32, 18), o, k, area(0, 32, 32, 18), false);
        copy(n, k, area(44, 22, 16, 16), o, k, area(40, 16, 16, 16), false);
        copy(n, k, area(0, 22, 16, 16), o, k, area(0, 16, 16, 16), false);
        int[] body = {16, 20, 8, 12, 6}, robe = {0, 38, 8, 18, 6}, old = {16, 16, 8, 12, 4};
        for (int f = 0; f < 6; f++) {
            boolean side = f == LEFT || f == RIGHT, end = f >= TOP;
            copy(n, k, part(face(body, f), side ? 1 / 6.0F : 0, side ? 5 / 6.0F : 1, end ? 1 / 6.0F : 0, end ? 5 / 6.0F : 1), o, k, face(old, f), false);
            copy(n, k, part(face(robe, f), side ? 1 / 6.0F : 0, side ? 5 / 6.0F : 1, end ? 1 / 6.0F : 0, end ? 5 / 6.0F : 12 / 18.0F), o, k, face(old, f), true);
        }
        return o;
    }

    private static BufferedImage pigman(BufferedImage n) {
        if (n == null || n.getWidth() != n.getHeight()) {
            return null;
        }
        float k = n.getWidth() / 64.0F;
        BufferedImage o = blank(n.getWidth(), n.getHeight());
        copy(n, k, area(0, 16, 56, 16), o, k, area(0, 16, 56, 16), false); // legs, body, arms
        int[] wide = {0, 0, 10, 8, 8}, old = {0, 0, 8, 8, 8}, snout = {31, 1, 4, 4, 1};
        for (int f = 0; f < 6; f++) {
            boolean side = f == LEFT || f == RIGHT;
            copy(n, k, part(face(wide, f), side ? 0 : 0.1F, side ? 1 : 0.9F, 0, 1), o, k, face(old, f), false);
        }
        copy(n, k, face(snout, FRONT), o, k, area(10, 12, 4, 4), true);
        return o;
    }

    private static BufferedImage bat(BufferedImage n) {
        if (n == null || n.getWidth() != n.getHeight() || n.getRGB(n.getWidth() - 1, n.getHeight() / 2 - 1) >>> 24 != 0) {
            return null;
        }
        float k = n.getWidth() / 32.0F, t = 2 * k; // (stretched: twice the pixels keep the detail)
        BufferedImage o = blank(64 * t, 64 * t);
        int[][] same = {{0, 7, 4, 3, 2}, {0, 0, 6, 6, 6}, {0, 0, 3, 5, 2}, {0, 16, 6, 12, 6}};
        for (int i = 0; i < same.length; i += 2) {
            for (int f = 0; f < 6; f++) {
                copy(n, k, face(same[i], f), o, t, face(same[i + 1], f), false);
            }
        }
        int[] ear = {24, 0, 3, 4, 1}, feet = {0, 34, 10, 6, 1}, inner = {42, 0, 10, 16, 1}, outer = {24, 16, 8, 12, 1};
        copy(n, k, area(1, 15, 3, 5), o, t, face(ear, FRONT), false);
        copy(n, k, area(4, 15, 3, 5), o, t, face(ear, BACK), false);
        copy(n, k, area(16, 16, 3, 2), o, t, part(face(feet, FRONT), 0.3F, 0.7F, 0, 0.5F), false);
        copy(n, k, area(16, 16, 3, 2), o, t, part(face(feet, BACK), 0.3F, 0.7F, 0, 0.5F), false);
        // the wing in one piece, from the tip in (front) and from the body out (back), cut where 1.6.4's is hinged
        BufferedImage front = blank(8 * k, 8 * k), back = blank(8 * k, 8 * k);
        copy(n, k, area(16, 0, 6, 8), front, k, area(0, 0, 6, 8), false);
        copy(n, k, area(12, 0, 2, 7), front, k, area(6, 0, 2, 7), false);
        copy(n, k, area(14, 0, 2, 7), back, k, area(0, 0, 2, 7), false);
        copy(n, k, area(22, 0, 6, 8), back, k, area(2, 0, 6, 8), false);
        float cut = 8 * 8 / 18.0F;
        copy(front, k, area(0, 0, cut, 8), o, t, face(outer, FRONT), false);
        copy(front, k, area(cut, 0, 8 - cut, 8), o, t, face(inner, FRONT), false);
        copy(back, k, area(0, 0, 8 - cut, 8), o, t, face(inner, BACK), false);
        copy(back, k, area(8 - cut, 0, cut, 8), o, t, face(outer, BACK), false);
        return o;
    }

    /** Newer ones have each of the eight slices in a place of its own; 1.6.4's overlap (their sides go in last, they show most). */
    private static BufferedImage magmaCube(BufferedImage n) {
        if (n == null || n.getWidth() != n.getHeight()) {
            return null; // still 1.6.4's layout
        }
        float k = n.getWidth() / 64.0F;
        BufferedImage o = blank(64 * k, 32 * k);
        for (int f = 0; f < 6; f++) {
            copy(n, k, face(new int[] {24, 40, 4, 4, 4}, f), o, k, face(new int[] {0, 16, 4, 4, 4}, f), false);
        }
        for (int f = BOTTOM; f >= LEFT; f--) {
            for (int i = 7; i >= 0; i--) { // the top slice's top last
                int[] slice = {i / 4 * 32, i % 4 * 9, 8, 1, 8};
                int[] old = i == 2 ? new int[] {24, 10, 8, 1, 8} : i == 3 ? new int[] {24, 19, 8, 1, 8} : new int[] {0, i, 8, 1, 8};
                if (f != BOTTOM || i == 7 || old[0] != 0) {
                    copy(n, k, face(slice, f), o, k, face(old, f), false);
                }
            }
        }
        return o;
    }

    private static BufferedImage boat(BufferedImage n) {
        if (n == null || n.getWidth() != n.getHeight() * 2) {
            return null;
        }
        float k = n.getWidth() / 128.0F;
        BufferedImage o = blank(64 * k, 32 * k);
        int[][] same = {{0, 0, 28, 16, 3}, {0, 8, 24, 16, 4}, {0, 35, 28, 6, 2}, {0, 0, 20, 6, 2}};
        for (int i = 0; i < 4; i += 2) {
            float in = (28 - same[i + 1][2]) / 56.0F;
            for (int f = 0; f < 6; f++) {
                boolean side = f == LEFT || f == RIGHT;
                copy(n, k, part(face(same[i], f), side ? 0 : in, side ? 1 : 1 - in, 0, 1), o, k, face(same[i + 1], f), false);
            }
        }
        return o;
    }

    // ---- items and blocks ----

    /** A mob's head as 1.6.4 shows it in the inventory: the face, with a darker edge right and below. */
    private static BufferedImage head(BufferedImage n, boolean hat) {
        if (n == null) {
            return null;
        }
        int k = n.getWidth() / 64;
        if (k < 1) {
            return null;
        }
        BufferedImage o = blank(16 * k, 16 * k);
        copy(n, k, area(8, 8, 8, 8), o, k, area(4, 4, 8, 8), true);
        if (hat) {
            copy(n, k, area(40, 8, 8, 8), o, k, area(4, 4, 8, 8), true);
        }
        for (int i = 0; i < 9 * k; i++) {
            for (int j = 0; j < k; j++) {
                int q = Math.min(i, 8 * k - 1);
                o.setRGB(12 * k + j, 4 * k + i, dark(n.getRGB(16 * k + j, 8 * k + q)));
                o.setRGB(4 * k + i, 12 * k + j, dark(n.getRGB(8 * k + q, 16 * k - 1)));
            }
        }
        return o;
    }

    private static int dark(int c) {
        return c & 0xFF000000 | (c >> 16 & 255) / 2 << 16 | (c >> 8 & 255) / 2 << 8 | (c & 255) / 2;
    }

    private static BufferedImage paintings(McplusPackWrap p, BufferedImage was) {
        BufferedImage o = null;
        int k = 1;
        for (EnumArt a : EnumArt.values()) {
            String name = a == EnumArt.SkullAndRoses ? "skull_and_roses" : a == EnumArt.BurningSkull ? "burning_skull" : a == EnumArt.DonkeyKong ? "donkey_kong" : a.title.toLowerCase(Locale.ROOT);
            BufferedImage i = get(p, "painting/" + name);
            if (i == null) {
                continue;
            }
            if (o == null) {
                k = Math.max(1, i.getWidth() / a.sizeX);
                o = blank(256 * k, 256 * k);
                o.getGraphics().drawImage(was, 0, 0, 256 * k, 256 * k, null);
                BufferedImage b = get(p, "painting/back");
                for (int n = 0; b != null && n < 16; n++) {
                    o.getGraphics().drawImage(b, (192 + n % 4 * 16) * k, n / 4 * 16 * k, 16 * k, 16 * k, null);
                }
            }
            o.getGraphics().drawImage(i, a.offsetX * k, a.offsetY * k, a.sizeX * k, a.sizeY * k, null);
        }
        return o;
    }

    private static BufferedImage explosion(McplusPackWrap p) {
        BufferedImage o = null;
        for (int i = 0; i < 16; i++) {
            BufferedImage f = get(p, "particle/explosion_" + i);
            if (f == null) {
                return null;
            }
            if (o == null) {
                o = blank(f.getWidth() * 4, f.getWidth() * 4);
            }
            int w = o.getWidth() / 4;
            o.getGraphics().drawImage(f, i % 4 * w, i / 4 * w, w, w, null);
        }
        return o;
    }

    private static BufferedImage dust(McplusPackWrap p, boolean cross) {
        BufferedImage line = get(p, "block/redstone_dust_line0"), dot = get(p, "block/redstone_dust_dot");
        if (line == null) { // 1.9 to 1.12
            line = get(p, "blocks/redstone_dust_line0");
            dot = get(p, "blocks/redstone_dust_dot");
        }
        if (line == null || line.getWidth() != line.getHeight()) {
            return null;
        }
        int w = line.getWidth();
        BufferedImage o = blank(w, w);
        for (int y = 0; y < w; y++) {
            for (int x = 0; x < w; x++) {
                o.setRGB(x, y, line.getRGB(w - 1 - y, x)); // newer ones run up and down, 1.6.4's across
            }
        }
        return cross ? over(o, line, dot) : o;
    }

    // ---- nothing in the pack ----

    /** 1.6.4 picture, what in the pack lends it its colours. */
    private static final String[][] LIKE = {
        {"entity/bat", "entity/spider/spider"}, {"entity/boat", "block/oak_planks"}, {"entity/horse/donkey", "entity/horse/horse_gray"},
        {"entity/horse/mule", "entity/horse/horse_darkbrown"}, {"entity/horse/horse_skeleton", "entity/skeleton/skeleton"},
        {"entity/horse/horse_zombie", "entity/zombie/zombie"}, {"entity/lead_knot", "item/lead"},
        {"entity/silverfish", "block/stone"}, {"entity/cat/ocelot", "block/yellow_wool"}, {"entity/enderman/enderman_eyes", "item/ender_pearl"},
        {"entity/spider_eyes", "item/spider_eye"}, {"entity/enderdragon/dragon_eyes", "item/ender_pearl"}, {"entity/enderdragon/dragon", "entity/spider/spider"},
        {"entity/chest/christmas", "entity/chest/normal"}, {"entity/chest/christmas_double", "entity/chest/normal"},
        {"entity/bat", "block/brown_wool"},
        {"entity/creeper/creeper", "block/green_terracotta"},
        {"entity/creeper/creeper", "block/green_wool"},
        {"entity/zombie/zombie", "block/green_terracotta"},
        {"entity/zombie/zombie_villager", "block/green_terracotta"},
        {"entity/skeleton/skeleton", "block/bone_block_side"},
        {"entity/skeleton/wither_skeleton", "block/coal_block"},
        {"entity/enderman/enderman", "block/black_wool"},
        {"entity/spider/spider", "block/black_wool"},
        {"entity/spider/cave_spider", "block/cyan_terracotta"},
        {"entity/sheep/sheep", "block/white_wool"},
        {"entity/sheep/sheep_fur", "block/white_wool"},
        {"entity/wolf/wolf", "block/light_gray_wool"},
        {"entity/wolf/wolf_tame", "block/light_gray_wool"},
        {"entity/wolf/wolf_angry", "block/light_gray_wool"},
        {"entity/slime/slime", "block/slime_block"},
        {"entity/slime/magmacube", "block/magma_block"},
        {"entity/ghast/ghast", "block/white_wool"},
        {"entity/ghast/ghast_shooting", "block/white_wool"},
        {"entity/squid", "block/blue_wool"},
        {"entity/pig/pig_saddle", "item/saddle"},
        {"entity/enderdragon/dragon", "block/obsidian"},
        {"entity/horse/horse_skeleton", "block/bone_block_side"},
        {"entity/horse/horse_zombie", "block/green_terracotta"},
        {"items/skull_creeper", "block/green_terracotta"},
        {"items/skull_zombie", "block/green_terracotta"},
        {"items/skull_skeleton", "block/bone_block_side"},
        {"items/skull_wither", "block/coal_block"},
        {"blocks/redstone_dust_cross", "block/redstone_block"}, {"blocks/redstone_dust_line", "block/redstone_block"},
    };

    /** 1.6.4's own picture in the colours of something like it from the pack, or null. */
    static BufferedImage styled(McplusPackWrap p, String bare, BufferedImage was) {
        BufferedImage like = null;
        for (String[] l : LIKE) {
            like = like == null && l[0].equals(bare) ? get(p, l[1]) : like;
        }
        if (like == null || was == null) {
            return null;
        }
        return bare.startsWith("blocks/redstone_dust") ? grained(was, like) : recoloured(was, like);
    }

    /** The dust's shape with the light and dark of the pack's redstone (the game colours it red). */
    private static BufferedImage grained(BufferedImage was, BufferedImage like) {
        int w = Math.max(was.getWidth(), like.getWidth()), lo = 255, hi = 0;
        for (int i = 0; i < like.getWidth() * like.getWidth(); i++) {
            int l = light(like.getRGB(i % like.getWidth(), i / like.getWidth()));
            lo = Math.min(lo, l);
            hi = Math.max(hi, l);
        }
        BufferedImage o = blank(w, w);
        for (int y = 0; y < w; y++) {
            for (int x = 0; x < w; x++) {
                int a = was.getRGB(x * was.getWidth() / w, y * was.getWidth() / w) & 0xFF000000;
                int l = 150 + (light(like.getRGB(x * like.getWidth() / w, y * like.getWidth() / w)) - lo) * 105 / Math.max(1, hi - lo);
                o.setRGB(x, y, a == 0 ? 0 : a | l << 16 | l << 8 | l);
            }
        }
        return o;
    }

    private static int light(int c) {
        return ((c >> 16 & 255) * 3 + (c >> 8 & 255) * 6 + (c & 255)) / 10;
    }

    /** Average and spread of red, green and blue over what can be seen. */
    private static double[] colours(BufferedImage i) {
        double[] r = new double[6];
        int n = 0;
        for (int y = 0; y < i.getHeight(); y++) {
            for (int x = 0; x < i.getWidth(); x++) {
                int c = i.getRGB(x, y);
                if (c >>> 24 > 100) {
                    n++;
                    for (int k = 0; k < 3; k++) {
                        int v = c >> 16 - 8 * k & 255;
                        r[k] += v;
                        r[k + 3] += v * v;
                    }
                }
            }
        }
        for (int k = 0; k < 3; k++) {
            r[k] /= Math.max(1, n);
            r[k + 3] = Math.sqrt(Math.max(1.0, r[k + 3] / Math.max(1, n) - r[k] * r[k]));
        }
        return r;
    }

    private static BufferedImage recoloured(BufferedImage was, BufferedImage like) {
        double[] a = colours(was), b = colours(like);
        BufferedImage o = blank(was.getWidth(), was.getHeight());
        for (int y = 0; y < o.getHeight(); y++) {
            for (int x = 0; x < o.getWidth(); x++) {
                int c = was.getRGB(x, y), r = c & 0xFF000000;
                for (int k = 0; k < 3; k++) {
                    double v = ((c >> 16 - 8 * k & 255) - a[k]) * Math.max(0.5, Math.min(1.5, b[k + 3] / a[k + 3])) + b[k];
                    r |= (int) Math.max(0, Math.min(255, v)) << 16 - 8 * k;
                }
                o.setRGB(x, y, c >>> 24 == 0 ? 0 : r);
            }
        }
        return o;
    }
}
