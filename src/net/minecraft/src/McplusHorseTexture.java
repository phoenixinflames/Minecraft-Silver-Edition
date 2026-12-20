package net.minecraft.src;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import javax.imageio.ImageIO;

/**
 * mcplus: the texture for McplusModelHorse, laid out 64x64 the newer way, made from 1.6.4's own 128x128 horse
 * textures (with the coat, markings and armour layered as 1.6.4 does, so resource packs still work): each side of
 * each new part is copied, stretched to fit, from the matching side of the old part. The newer game's own horse
 * textures don't ship with the game, so they aren't used. A texture that isn't 1.6.4's square layout fails, and
 * that horse is drawn with 1.6.4's model. Newer packs' horses (turned into 1.6.4 packs by McplusModernPack) carry
 * their own 64x64 picture in the unused corner of the old one (toOld), which is then used as it is.
 */
final class McplusHorseTexture extends AbstractTexture {
    private static final Map<String, Object[]> MADE = new HashMap<String, Object[]>();

    /** The texture to draw this horse with on the new model, or null for 1.6.4's model. */
    static ResourceLocation get(EntityHorse h, String plain) {
        if (!McplusOptions.modernHorse) {
            return null;
        }
        String key = h.func_110239_cn() ? h.getHorseTexture() : plain;
        Object[] made = MADE.get(key);
        if (made == null) {
            String[] layers = h.func_110239_cn() ? h.getVariantTexturePaths() : new String[] {plain};
            McplusHorseTexture tex = new McplusHorseTexture(layers);
            ResourceLocation loc = new ResourceLocation("mcplus/modern_horse/" + Integer.toHexString(key.hashCode()));
            Minecraft.getMinecraft().getTextureManager().loadTexture(loc, tex);
            made = new Object[] {loc, tex};
            MADE.put(key, made);
        }
        return ((McplusHorseTexture) made[1]).ok ? (ResourceLocation) made[0] : null;
    }

    private final String[] layers;
    private boolean ok;

    private McplusHorseTexture(String[] layers) {
        this.layers = layers.clone();
    }

    @Override
    public void loadTexture(ResourceManager rm) throws IOException {
        ok = false;
        BufferedImage all = null;
        for (String s : layers) {
            if (s == null) {
                continue;
            }
            InputStream in = rm.getResource(new ResourceLocation(s)).getInputStream();
            try {
                BufferedImage im = ImageIO.read(in);
                if (im == null || im.getWidth() != im.getHeight() || im.getWidth() < 64) {
                    throw new IOException("not a 1.6.4 horse texture");
                }
                int w = im.getWidth();
                BufferedImage now = im.getRGB(0, w - 1) == CARRIES ? im.getSubimage(w / 2, w / 2, w / 2, w / 2) : remap(im);
                if (all == null || all.getWidth() < now.getWidth()) {
                    BufferedImage bigger = new BufferedImage(now.getWidth(), now.getHeight(), BufferedImage.TYPE_INT_ARGB);
                    if (all != null) {
                        bigger.getGraphics().drawImage(all, 0, 0, now.getWidth(), now.getHeight(), null);
                    }
                    all = bigger;
                }
                all.getGraphics().drawImage(now, 0, 0, all.getWidth(), all.getHeight(), null);
            } finally {
                in.close();
            }
        }
        if (all == null) {
            throw new IOException("not a 1.6.4 horse texture");
        }
        TextureUtil.uploadTextureImage(this.getGlTextureId(), all);
        ok = true;
    }

    /** The bottom left pixel of a picture made by toOld. */
    private static final int CARRIES = 0xFFFE01FD;

    /** A newer 64x64 horse picture laid out 1.6.4's way (for the old model), with the newer one kept in its corner. */
    static BufferedImage toOld(BufferedImage n) {
        McplusHorseTexture t = new McplusHorseTexture(new String[0]);
        int w = n.getWidth() * 4; // twice as fine: parts are stretched
        BufferedImage o = new BufferedImage(w, w, BufferedImage.TYPE_INT_ARGB);
        t.src = o;
        t.dst = n;
        t.ks = w / 128.0F;
        t.kd = n.getWidth() / 64.0F;
        t.back = true;
        t.parts();
        t.src = o;
        t.dst = n;
        t.others();
        for (int y = w / 2; y < w; y++) {
            for (int x = w / 2; x < w; x++) {
                int c = n.getRGB((x - w / 2) / 2, (y - w / 2) / 2);
                if (c != 0) {
                    o.setRGB(x, y, c);
                }
            }
        }
        o.setRGB(0, w - 1, CARRIES);
        return o;
    }

    // boxes: texture u, v, then size x, y, z (in model units; 1.6.4's are on a 128 grid, the new ones on a 64 grid)
    private static final int[] O_BODY = {0, 34, 10, 10, 24}, O_NECK = {0, 12, 4, 14, 8}, O_HEAD = {0, 0, 5, 5, 7},
        O_MANE = {58, 0, 2, 16, 4}, O_MOUTH_TOP = {24, 18, 4, 3, 6}, O_MOUTH_LOW = {24, 27, 4, 2, 5}, O_EAR = {0, 0, 2, 3, 1},
        O_LONG_EAR = {0, 12, 2, 7, 1}, O_LEG = {60, 29, 3, 8, 4}, O_SHIN = {60, 41, 3, 5, 3}, O_HOOF = {60, 51, 4, 3, 4},
        O_TAIL_MID = {38, 7, 3, 4, 7}, O_TAIL_TIP = {24, 3, 3, 4, 7}, O_CHEST = {0, 34, 8, 8, 3}, O_PAD = {80, 0, 10, 1, 8},
        O_STRAP = {70, 0, 1, 6, 1}, O_STIRRUP = {74, 0, 1, 2, 2}, O_BIT = {74, 13, 1, 2, 2}, O_REIN = {44, 10, 0, 3, 16},
        O_HARNESS = {80, 12, 5, 5, 12};
    private static final int[] N_BODY = {0, 32, 10, 10, 22}, N_NECK = {0, 35, 4, 12, 7}, N_HEAD = {0, 13, 6, 5, 7},
        N_MANE = {56, 36, 2, 16, 2}, N_MOUTH = {0, 25, 4, 5, 5}, N_EAR = {19, 16, 2, 3, 1}, N_LONG_EAR = {0, 12, 2, 7, 1},
        N_LEG = {48, 21, 4, 11, 4}, N_TAIL = {42, 36, 3, 14, 4}, N_SADDLE = {26, 0, 10, 9, 9}, N_BIT = {29, 5, 1, 2, 2},
        N_REIN = {32, 2, 0, 3, 16}, N_HEADGEAR = {1, 1, 6, 5, 6}, N_NOSE = {19, 0, 4, 5, 2}, N_CHEST = {26, 21, 8, 8, 3};
    // sides of a box: its texture area is laid out [top][bottom] over [left][front][right][back]
    private static final int LEFT = 0, FRONT = 1, RIGHT = 2, BACK = 3, TOP = 4, BOTTOM = 5;

    private BufferedImage src, dst;
    private float ks, kd;
    /** The other way round: from the new layout (dst) to the old one (src). */
    private boolean back;

    private BufferedImage remap(BufferedImage old) {
        src = old;
        ks = old.getWidth() / 128.0F;
        int n = Math.max(64, Math.round(64 * ks));
        kd = n / 64.0F;
        BufferedImage made = dst = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
        this.parts();
        return made;
    }

    private void parts() {
        float six = 6.0F / 11.0F, eight = 8.0F / 11.0F;
        try {
            for (int[][] same : new int[][][] {{O_BODY, N_BODY}, {O_NECK, N_NECK}, {O_HEAD, N_HEAD}, {O_MANE, N_MANE},
                {O_EAR, N_EAR}, {O_LONG_EAR, N_LONG_EAR}, {O_CHEST, N_CHEST}, {O_BIT, N_BIT}, {O_REIN, N_REIN}}) {
                for (int f = 0; f < 6; f++) {
                    copy(face(same[0], f), face(same[1], f), false);
                }
            }
            // muzzle: the old upper and lower jaw stacked into one
            copy(face(O_MOUTH_TOP, TOP), face(N_MOUTH, TOP), false);
            copy(face(O_MOUTH_LOW, BOTTOM), face(N_MOUTH, BOTTOM), false);
            for (int f = LEFT; f <= BACK; f++) {
                copy(face(O_MOUTH_TOP, f), part(face(N_MOUTH, f), 0, 1, 0, 0.6F), false);
                copy(face(O_MOUTH_LOW, f), part(face(N_MOUTH, f), 0, 1, 0.6F, 1), false);
            }
            // legs: the old thigh, shin and hoof stacked into one straight leg
            copy(face(O_LEG, TOP), face(N_LEG, TOP), false);
            copy(face(O_HOOF, BOTTOM), face(N_LEG, BOTTOM), false);
            for (int f = LEFT; f <= BACK; f++) {
                copy(face(O_LEG, f), part(face(N_LEG, f), 0, 1, 0, six), false);
                copy(face(O_SHIN, f), part(face(N_LEG, f), 0, 1, six, eight), false);
                copy(face(O_HOOF, f), part(face(N_LEG, f), 0, 1, eight, 1), false);
            }
            // tail: the old one ran backwards, the new one hangs down, so its length turns from z to y
            copy(face(O_TAIL_MID, FRONT), face(N_TAIL, TOP), false);
            copy(face(O_TAIL_TIP, BACK), face(N_TAIL, BOTTOM), false);
            copy(face(O_TAIL_MID, TOP), part(face(N_TAIL, FRONT), 0, 1, 0, 0.5F), false);
            copy(face(O_TAIL_TIP, TOP), part(face(N_TAIL, FRONT), 0, 1, 0.5F, 1), false);
            copy(face(O_TAIL_MID, BOTTOM), part(face(N_TAIL, BACK), 0, 1, 0, 0.5F), false);
            copy(face(O_TAIL_TIP, BOTTOM), part(face(N_TAIL, BACK), 0, 1, 0.5F, 1), false);
            for (int f : new int[] {LEFT, RIGHT}) {
                copy(face(O_TAIL_MID, f), part(face(N_TAIL, f), 0, 1, 0, 0.5F), true);
                copy(face(O_TAIL_TIP, f), part(face(N_TAIL, f), 0, 1, 0.5F, 1), true);
            }
            // saddle: the old pad on top, flaps down the sides with the old strap and stirrup on them
            copy(face(O_PAD, TOP), face(N_SADDLE, TOP), false);
            copy(face(O_PAD, FRONT), part(face(N_SADDLE, FRONT), 0, 1, 0, 1 / 9.0F), false);
            copy(face(O_PAD, BACK), part(face(N_SADDLE, BACK), 0, 1, 0, 1 / 9.0F), false);
            for (int f : new int[] {LEFT, RIGHT}) {
                copy(face(O_PAD, TOP), part(face(N_SADDLE, f), 0, 1, 0, 4 / 9.0F), true);
                copy(face(O_STRAP, FRONT), part(face(N_SADDLE, f), 4 / 9.0F, 5 / 9.0F, 4 / 9.0F, 7 / 9.0F), false);
                copy(face(O_STIRRUP, LEFT), part(face(N_SADDLE, f), 3 / 9.0F, 6 / 9.0F, 7 / 9.0F, 1), false);
            }
            // bridle: the old one went round head and muzzle in one box, the new one is a headpiece and a noseband
            copy(face(O_HARNESS, FRONT), face(N_HEADGEAR, FRONT), false);
            copy(face(O_HARNESS, BACK), face(N_HEADGEAR, BACK), false);
            copy(part(face(O_HARNESS, LEFT), 0.075F, 0.575F, 0, 1), face(N_HEADGEAR, LEFT), false);
            copy(part(face(O_HARNESS, RIGHT), 0.425F, 0.925F, 0, 1), face(N_HEADGEAR, RIGHT), false);
            copy(part(face(O_HARNESS, TOP), 0, 1, 0, 0.5F), face(N_HEADGEAR, TOP), false);
            copy(part(face(O_HARNESS, BOTTOM), 0, 1, 0, 0.5F), face(N_HEADGEAR, BOTTOM), false);
            copy(face(O_HARNESS, FRONT), face(N_NOSE, FRONT), false);
            copy(face(O_HARNESS, FRONT), face(N_NOSE, BACK), false);
            copy(part(face(O_HARNESS, LEFT), 0.75F, 1, 0, 1), face(N_NOSE, LEFT), false);
            copy(part(face(O_HARNESS, RIGHT), 0, 0.25F, 0, 1), face(N_NOSE, RIGHT), false);
            copy(part(face(O_HARNESS, TOP), 0, 1, 0.75F, 1), face(N_NOSE, TOP), false);
            copy(part(face(O_HARNESS, BOTTOM), 0, 1, 0.75F, 1), face(N_NOSE, BOTTOM), false);
        } finally {
            src = dst = null;
        }
    }

    /** What 1.6.4's model has a picture of its own for, and the newer shares or lacks: the other legs, tail root, second chest, saddle. */
    private void others() {
        float six = 6.0F / 11.0F, eight = 8.0F / 11.0F;
        for (int[] l : new int[][] {{44, 3, 8, 4}, {78, 4, 9, 5}, {96, 4, 9, 5}}) {
            int[] leg = {l[0], 29, l[1], l[2], l[3]}, shin = {l[0], l[0] == 44 ? 41 : 43, 3, 5, 3}, hoof = {l[0], 51, 4, 3, 4};
            copy(face(leg, TOP), face(N_LEG, TOP), false);
            copy(face(hoof, BOTTOM), face(N_LEG, BOTTOM), false);
            for (int f = LEFT; f <= BACK; f++) {
                copy(face(leg, f), part(face(N_LEG, f), 0, 1, 0, six), false);
                copy(face(shin, f), part(face(N_LEG, f), 0, 1, six, eight), false);
                copy(face(hoof, f), part(face(N_LEG, f), 0, 1, eight, 1), false);
            }
        }
        int[] tail = {44, 0, 2, 2, 3}, chest = {0, 47, 8, 8, 3}, rein = {44, 5, 0, 3, 16}, strap = {80, 0, 1, 6, 1}, stirrup = {74, 4, 1, 2, 2},
            front = {106, 9, 3, 1, 2}, rear = {80, 9, 8, 1, 2};
        for (int f = 0; f < 6; f++) {
            copy(face(tail, f), part(face(N_TAIL, f), 0, 1, 0, f < TOP ? 0.2F : 1), false);
            copy(face(chest, f), face(N_CHEST, f), false);
            copy(face(rein, f), face(N_REIN, f), false);
            copy(face(front, f), part(face(N_SADDLE, TOP), 0.3F, 0.6F, 0, 0.2F), false);
            copy(face(rear, f), part(face(N_SADDLE, TOP), 0.1F, 0.9F, 0.8F, 1), false);
        }
        for (int f = LEFT; f <= BACK; f++) {
            copy(face(strap, f), part(face(N_SADDLE, LEFT), 4 / 9.0F, 5 / 9.0F, 4 / 9.0F, 7 / 9.0F), false);
            copy(face(stirrup, f), part(face(N_SADDLE, LEFT), 3 / 9.0F, 6 / 9.0F, 7 / 9.0F, 1), false);
        }
    }

    /** One side's area: x, y, width, height in model units. */
    static float[] face(int[] b, int f) {
        int u = b[0], v = b[1], x = b[2], y = b[3], z = b[4];
        switch (f) {
            case LEFT: return new float[] {u, v + z, z, y};
            case FRONT: return new float[] {u + z, v + z, x, y};
            case RIGHT: return new float[] {u + z + x, v + z, z, y};
            case BACK: return new float[] {u + z + x + z, v + z, x, y};
            case TOP: return new float[] {u + z, v, x, z};
            default: return new float[] {u + z + x, v, x, z};
        }
    }

    /** A piece of an area, by fractions across and down. */
    static float[] part(float[] r, float x0, float x1, float y0, float y1) {
        return new float[] {r[0] + r[2] * x0, r[1] + r[3] * y0, r[2] * (x1 - x0), r[3] * (y1 - y0)};
    }

    /** Copies one area of the old texture onto one of the new, stretched to fit (turned a quarter when "across"). */
    private void copy(float[] s, float[] d, boolean across) {
        if (this.back) {
            copy(dst, kd, d, src, ks, s, across, true);
        } else {
            copy(src, ks, s, dst, kd, d, across, false);
        }
    }

    /** once: only where nothing is yet (one old part goes to several new ones: the first is the best match). */
    private static void copy(BufferedImage src, float ks, float[] s, BufferedImage dst, float kd, float[] d, boolean across, boolean once) {
        int x0 = Math.round(d[0] * kd), y0 = Math.round(d[1] * kd);
        int x1 = Math.min(dst.getWidth(), Math.round((d[0] + d[2]) * kd)), y1 = Math.min(dst.getHeight(), Math.round((d[1] + d[3]) * kd));
        if (x1 <= x0 || y1 <= y0 || s[2] <= 0 || s[3] <= 0) {
            return;
        }
        int sw = src.getWidth(), sh = src.getHeight();
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) {
                float fx = (x - x0 + 0.5F) / (x1 - x0), fy = (y - y0 + 0.5F) / (y1 - y0);
                if (across) {
                    float t = fx;
                    fx = fy;
                    fy = t;
                }
                int sx = Math.min(sw - 1, (int) ((s[0] + fx * s[2]) * ks));
                int sy = Math.min(sh - 1, (int) ((s[1] + fy * s[3]) * ks));
                if (!once || dst.getRGB(x, y) >>> 24 == 0) {
                    dst.setRGB(x, y, src.getRGB(sx, sy));
                }
            }
        }
    }
}
