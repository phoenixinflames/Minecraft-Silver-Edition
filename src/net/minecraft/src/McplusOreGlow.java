package net.minecraft.src;

import java.util.Arrays;
import java.util.Map;

/**
 * Ores glow (Dynamic Lights): only the ore in the picture, not the stone round it. When the block textures load, each
 * ore's picture is compared with the same pack's stone (netherrack for quartz): pixels of another colour, or brighter
 * than any stone, are ore, marked by a slightly lower alpha (too little to see). Ores' faces carry their own mark, a
 * vertex alpha of 254 (Tessellator.mcplusOre), so the terrain shader (McplusColorLight) knows where to look. Coal is
 * left out: it has no colour to glow in.
 */
final class McplusOreGlow {
    private McplusOreGlow() {}

    private static final String[] ORES = {"gold_ore", "iron_ore", "lapis_ore", "diamond_ore", "redstone_ore", "emerald_ore", "quartz_ore"};
    /** An ore pixel's alpha is this much lower; read back by the shader. */
    static final int MARK = 8;

    static boolean is(int id) {
        return id == Block.oreGold.blockID || id == Block.oreIron.blockID || id == Block.oreLapis.blockID || id == Block.oreDiamond.blockID
            || id == Block.oreRedstone.blockID || id == Block.oreRedstoneGlowing.blockID || id == Block.oreEmerald.blockID || id == Block.oreNetherQuartz.blockID;
    }

    /** The block sprites are read, not yet uploaded: marks the ores' pixels. */
    static void mark(Map sprites) {
        for (String ore : ORES) {
            TextureAtlasSprite o = (TextureAtlasSprite) sprites.get(ore);
            TextureAtlasSprite s = (TextureAtlasSprite) sprites.get(ore.equals("quartz_ore") ? "netherrack" : "stone");
            if (o == null || s == null || o.framesTextureData == null || s.framesTextureData == null || s.framesTextureData.isEmpty()) {
                continue;
            }
            for (Object f : o.framesTextureData) {
                if (f != null && s.framesTextureData.get(0) != null) {
                    mark((int[]) f, (int[]) s.framesTextureData.get(0));
                }
            }
        }
    }

    private static float luma(int c) {
        return (c >> 16 & 255) * 0.3F + (c >> 8 & 255) * 0.59F + (c & 255) * 0.11F;
    }

    /** How far a pixel's colour, its brightness taken off, is from r, g, b. */
    private static float away(int c, float r, float g, float b) {
        float l = luma(c), x = (c >> 16 & 255) - l - r, y = (c >> 8 & 255) - l - g, z = (c & 255) - l - b;
        return (float) Math.sqrt(x * x + y * y + z * z);
    }

    /** Marks px's ore pixels, given a picture of its stone; returns how many. */
    static int mark(int[] px, int[] stone) {
        float r = 0.0F, g = 0.0F, b = 0.0F;
        for (int c : stone) {
            float l = luma(c);
            r += (c >> 16 & 255) - l;
            g += (c >> 8 & 255) - l;
            b += (c & 255) - l;
        }
        r /= stone.length;
        g /= stone.length;
        b /= stone.length;
        float[] far = new float[stone.length], bright = new float[stone.length];
        for (int i = 0; i < stone.length; i++) {
            far[i] = away(stone[i], r, g, b);
            bright[i] = luma(stone[i]);
        }
        Arrays.sort(far);
        Arrays.sort(bright);
        int most = (int) (stone.length * 0.98F); // a few odd stone pixels don't count
        int n = 0;
        for (int i = 0; i < px.length; i++) {
            if (px[i] >>> 24 == 255 && (away(px[i], r, g, b) > far[most] + 14.0F || luma(px[i]) > bright[most] + 14.0F)) {
                px[i] = px[i] & 0xFFFFFF | 255 - MARK << 24;
                n++;
            }
        }
        return n;
    }
}
