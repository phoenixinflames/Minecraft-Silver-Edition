package net.minecraft.src;

import java.util.List;

/**
 * mcplus: some old packs (Alpha, Half-Life...) paint their grass and leaves green and ship an all-white
 * colour map. Grey grass or leaf textures from another pack, or from vanilla, then stayed grey. While the
 * colour map in use is plain white, those grey textures get the usual plains green baked in when loaded.
 */
final class McplusTint {
    private static boolean whiteGrass;
    private static boolean whiteFoliage;

    private McplusTint() {}

    /** Before the block atlas loads its sprites. */
    static void check(ResourceManager rm) {
        whiteGrass = white(rm, "textures/colormap/grass.png");
        whiteFoliage = white(rm, "textures/colormap/foliage.png");
    }

    private static boolean white(ResourceManager rm, String path) {
        try {
            int[] px = TextureUtil.readImageData(rm, new ResourceLocation(path));
            for (int c : px) {
                if ((c >> 16 & 255) < 230 || (c >> 8 & 255) < 230 || (c & 255) < 230) {
                    return false;
                }
            }
            return px.length > 0;
        } catch (Exception e) {
            return false;
        }
    }

    /** Bakes the plains colour into a grey tinted block sprite while the colour map is plain white. */
    static void bake(String name, List frames) {
        int tint;
        if (whiteGrass && ("grass_top".equals(name) || "grass_side_overlay".equals(name) || "tallgrass".equals(name) || "fern".equals(name))) {
            tint = 0x91BD59;
        } else if (whiteFoliage && (name.startsWith("leaves_oak") || name.startsWith("leaves_jungle") || "vine".equals(name))) {
            tint = 0x77AB2F;
        } else {
            return;
        }
        if (frames == null || frames.isEmpty() || !grey((int[]) frames.get(0))) {
            return; // already coloured by its pack
        }
        int tr = tint >> 16 & 255;
        int tg = tint >> 8 & 255;
        int tb = tint & 255;
        for (Object o : frames) {
            int[] px = (int[]) o;
            for (int i = 0; i < px.length; i++) {
                int c = px[i];
                px[i] = c & 0xFF000000 | ((c >> 16 & 255) * tr / 255) << 16 | ((c >> 8 & 255) * tg / 255) << 8 | (c & 255) * tb / 255;
            }
        }
    }

    private static boolean grey(int[] px) {
        long diff = 0;
        int n = 0;
        for (int c : px) {
            if ((c >>> 24) > 16) {
                int r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
                diff += Math.abs(r - g) + Math.abs(g - b);
                n++;
            }
        }
        return n > 0 && diff / n < 24;
    }
}
