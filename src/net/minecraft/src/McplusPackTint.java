package net.minecraft.src;

import java.awt.image.BufferedImage;
import java.io.InputStream;
import javax.imageio.ImageIO;

/**
 * mcplus: grass and leaves that a texture pack already coloured green (Golden Days Alpha's, made for newer versions
 * that can switch the biome colour off per block) aren't coloured by the biome again, which made them neon.
 * Checked each time the packs load: 1.6.4's own pictures are grey, so a coloured one means "leave it as it is".
 */
final class McplusPackTint implements ResourceManagerReloadListener {
    static volatile boolean grass, grassOverlay, tallGrass, fern, vine;
    /** The colour vines are multiplied by when the pack colours them itself: dimmed to the pack's leaves (white if not). */
    static volatile int vineShade = 0xFFFFFF;
    /** By leaf type (metadata & 3): oak, spruce, birch, jungle. */
    static volatile boolean[] leaves = new boolean[4];
    private static final String[] LEAVES = {"oak", "spruce", "birch", "jungle"};

    @Override
    public void onResourceManagerReload(ResourceManager rm) {
        EntityLargeExplodeFX.mcplusShown = null; // check the new pack's explosion picture
        boolean[] l = new boolean[4];
        double[] oak = null;
        for (int i = 0; i < 4; i++) {
            double[] st = stats(rm, "leaves_" + LEAVES[i]);
            l[i] = st[0] > 0.2;
            oak = i == 0 ? st : oak;
        }
        boolean g = coloured(rm, "grass_top"), go = coloured(rm, "grass_side_overlay"), tg = coloured(rm, "tallgrass"), f = coloured(rm, "fern");
        double[] vs = stats(rm, "vine");
        boolean v = vs[0] > 0.2;
        int shade = 0xFFFFFF;
        if (v && l[0]) {
            // packs made for versions without vines (Alpha) draw them far brighter than their leaves, and vines get
            // no shading of their own: dim them to about the leaves' brightness
            double k = Math.max(0.55, Math.min(1.0, 1.25 * oak[1] / Math.max(1.0, vs[1])));
            int c = (int) Math.round(255 * k);
            shade = c << 16 | c << 8 | c;
        }
        boolean changed = g != grass || go != grassOverlay || tg != tallGrass || f != fern || v != vine || shade != vineShade
            || !java.util.Arrays.equals(l, leaves);
        grass = g;
        grassOverlay = go;
        tallGrass = tg;
        fern = f;
        vine = v;
        vineShade = shade;
        leaves = l;
        Minecraft mc = Minecraft.getMinecraft();
        if (changed && mc != null && mc.renderGlobal != null && mc.theWorld != null) {
            mc.renderGlobal.loadRenderers();
        }
    }

    /** A block picture whose visible pixels are mostly coloured rather than grey. */
    private static boolean coloured(ResourceManager rm, String name) {
        return stats(rm, name)[0] > 0.2;
    }

    /** {average saturation 0-1, average brightness 0-255} of a block picture's visible pixels; zeros if missing. */
    private static double[] stats(ResourceManager rm, String name) {
        try (InputStream in = rm.getResource(new ResourceLocation("textures/blocks/" + name + ".png")).getInputStream()) {
            BufferedImage im = ImageIO.read(in);
            double sat = 0, bright = 0;
            int n = 0;
            for (int y = 0; y < im.getHeight(); y++) {
                for (int x = 0; x < im.getWidth(); x++) {
                    int c = im.getRGB(x, y);
                    if ((c >>> 24) < 128) {
                        continue;
                    }
                    int r = c >> 16 & 255, gr = c >> 8 & 255, bl = c & 255;
                    int max = Math.max(r, Math.max(gr, bl)), min = Math.min(r, Math.min(gr, bl));
                    sat += max == 0 ? 0 : (max - min) / (double) max;
                    bright += max;
                    n++;
                }
            }
            return n == 0 ? new double[2] : new double[] {sat / n, bright / n};
        } catch (Exception e) {
            return new double[2];
        }
    }

    /** Vines: the pack's own colour, dimmed (vineShade), or else this biome colour. */
    static int vineColour(int biome) {
        return vine ? vineShade : biome;
    }

    /** Whether grass sides get 1.6.4's grey overlay (not when the pack's grass top is coloured and its overlay grey). */
    static boolean overlay() {
        return !grass || grassOverlay;
    }

    /** Whether the pack coloured this leaf type (metadata) itself, so the biome colour is left off. */
    static boolean plainLeaves(int meta) {
        return leaves[meta & 3];
    }

    static boolean plainTallGrass(int meta) {
        return meta == 1 ? tallGrass : meta == 2 && fern;
    }
}
