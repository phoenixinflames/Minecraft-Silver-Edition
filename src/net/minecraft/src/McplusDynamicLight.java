package net.minecraft.src;

/**
 * Dynamic lights (option Graphics > Dynamic Lights), on the client only: glowing items held by players and mobs,
 * glowing dropped items, burning mobs, fireballs, blazes, primed TNT and a short flash at explosions light up what
 * is around them while they move. Nothing is rebuilt: the terrain shader (McplusColorLight) gets the nearest lights
 * each frame and lights every corner within reach (level minus distance, like a block light, but not stopped by
 * walls), in the light's colour; mobs, dropped items and the hand get the same level through their light map
 * coordinate.
 */
final class McplusDynamicLight {
    private McplusDynamicLight() {}

    static final int MAX = 16;
    static final String DBG = System.getProperty("mcplus.dyndebug", "");
    static long dbgFrames, dbgLights, dbgNear;
    /** Lights found this frame: x, y, z (world), level, then red, green, blue (0-1, brightest channel 1). */
    static final float[] lights = new float[MAX * 7];
    static int count;

    private static final float[] cand = new float[256 * 8];
    private static final Object[] candWhat = new Object[256];
    /** What each light is (self-test output). */
    static final Object[] what = new Object[MAX];
    private static int candN;

    private static final float[] FIRE = {1.0F, 0.8F, 0.55F};
    private static final float[] LAVA = {1.0F, 0.68F, 0.34F};
    private static final float[] WARM = {1.0F, 0.93F, 0.8F};
    private static final float[] ENCHANTED = {0.8F, 0.62F, 1.0F};
    private static final float[] WHITE = {1.0F, 1.0F, 1.0F};

    /** Explosion flashes: x, y, z, level, time (ms). */
    private static final double[] flashes = new double[16 * 5];
    private static int flashN;

    static boolean on() {
        return McplusOptions.dynamicLights && (!McplusColorLight.endWorld || McplusShaderWorld.on() && McplusShaderWorld.gameFog()); // (the End: for its crystals)
    }

    /** An explosion on the client: a bright flash fading out over half a second. */
    static void explosion(double x, double y, double z, float size) {
        if (!on()) {
            return;
        }
        if (flashN == 16) {
            System.arraycopy(flashes, 5, flashes, 0, 15 * 5);
            flashN = 15;
        }
        double[] f = flashes;
        int o = flashN++ * 5;
        f[o] = x;
        f[o + 1] = y;
        f[o + 2] = z;
        f[o + 3] = Math.min(15.0F, 9.0F + size * 1.5F);
        f[o + 4] = System.currentTimeMillis();
    }

    /** Light a glowing item gives off when held or dropped (0 = none). */
    static int itemLight(ItemStack s) {
        if (s == null) {
            return 0;
        }
        int id = s.itemID;
        if (id == Block.oreRedstoneGlowing.blockID) {
            return 6; // it isn't stopped by walls or counted block by block, so its own 9 reached further than the ore's
        }
        if (id > 0 && id < 256 && Block.blocksList[id] != null) {
            return Block.lightValue[id];
        }
        if (id == Item.bucketLava.itemID) {
            return 15;
        }
        if (id == Item.blazeRod.itemID) {
            return 10;
        }
        if (id == Item.glowstone.itemID || id == Item.blazePowder.itemID || id == Item.magmaCream.itemID) {
            return 8;
        }
        return 0;
    }

    private static float[] itemColour(ItemStack s) {
        int id = s.itemID;
        if (id == Item.glowstone.itemID) {
            id = Block.glowStone.blockID;
        }
        if (id > 0 && id < 256) {
            int e = McplusColorLight.emitColour(id);
            int r = e & 15, g = e >> 4 & 15, b = e >> 8 & 15, m = Math.max(r, Math.max(g, b));
            return m == 0 ? WHITE : new float[] {r / (float) m, g / (float) m, b / (float) m};
        }
        return id == Item.bucketLava.itemID || id == Item.magmaCream.itemID ? LAVA : FIRE;
    }

    private static void add(Object src, double x, double y, double z, float level, float[] c) {
        if (level <= 0.0F || candN == 256) {
            return;
        }
        candWhat[candN] = src;
        float[] a = cand;
        int o = candN++ * 8;
        double dx = x - RenderManager.renderPosX, dy = y - RenderManager.renderPosY, dz = z - RenderManager.renderPosZ;
        a[o] = (float) x;
        a[o + 1] = (float) y;
        a[o + 2] = (float) z;
        a[o + 3] = level;
        a[o + 4] = c[0];
        a[o + 5] = c[1];
        a[o + 6] = c[2];
        a[o + 7] = (float) (dx * dx + dy * dy + dz * dz);
    }

    /** With Silver Shaders and Coloured Lighting enchanted gear gives off a faint purple light, more with every piece worn or held. */
    private static float enchanted(EntityLivingBase e) {
        int n = 0;
        for (int i = 0; i < 5; i++) {
            ItemStack s = e.getCurrentItemOrArmor(i);
            n += s != null && s.isItemEnchanted() ? 1 : 0;
        }
        return n == 0 ? 0.0F : 4.0F + 0.7F * n;
    }

    /** Once a frame before the world is drawn (main thread): finds the nearest lights. */
    static void update(Minecraft mc, float partial) {
        count = 0;
        candN = 0;
        if (!on() || mc.theWorld == null) {
            flashN = 0;
            return;
        }
        long now = System.currentTimeMillis();
        int keep = 0;
        for (int i = 0; i < flashN; i++) {
            double age = (now - flashes[i * 5 + 4]) / 500.0;
            if (age < 1.0) {
                add("explosion", flashes[i * 5], flashes[i * 5 + 1], flashes[i * 5 + 2], (float) (flashes[i * 5 + 3] * (1.0 - age)), FIRE);
                System.arraycopy(flashes, i * 5, flashes, keep++ * 5, 5);
            }
        }
        flashN = keep;
        double range = 64.0 * 64.0;
        boolean enchants = McplusShaderWorld.on() && McplusShaderWorld.gameFog() && McplusOptions.colouredLight;
        for (Object o : mc.theWorld.loadedEntityList) {
            Entity e = (Entity) o;
            double x = e.lastTickPosX + (e.posX - e.lastTickPosX) * partial;
            double y = e.lastTickPosY + (e.posY - e.lastTickPosY) * partial + e.height * 0.5;
            double z = e.lastTickPosZ + (e.posZ - e.lastTickPosZ) * partial;
            if (e == mc.renderViewEntity && e instanceof EntityLivingBase) {
                y = e.lastTickPosY + (e.posY - e.lastTickPosY) * partial; // the camera's own light: from the eyes
            }
            double dx = x - RenderManager.renderPosX, dy = y - RenderManager.renderPosY, dz = z - RenderManager.renderPosZ;
            if (dx * dx + dy * dy + dz * dz > range) {
                continue;
            }
            if (e.isBurning()) {
                add(e, x, y, z, 15.0F, FIRE);
                continue;
            }
            if (enchants && e instanceof EntityLivingBase) {
                add(e, x, y, z, enchanted((EntityLivingBase) e), ENCHANTED);
            }
            if (e instanceof EntityLivingBase) {
                ItemStack s = ((EntityLivingBase) e).getHeldItem();
                int l = itemLight(s);
                if (l > 0 && e == mc.renderViewEntity && McplusShaderWorld.rays("HELD_RAYS")) { // from the hand: from the eyes its shadows would be hidden behind what throws them
                    float yaw = (e.prevRotationYaw + (e.rotationYaw - e.prevRotationYaw) * partial) * 0.017453292F;
                    double sin = Math.sin(yaw), cos = Math.cos(yaw), hx = x - cos * 0.45 - sin * 0.15, hy = y - 0.45, hz = z - sin * 0.45 + cos * 0.15;
                    if (mc.theWorld.clip(mc.theWorld.getWorldVec3Pool().getVecFromPool(x, y, z), mc.theWorld.getWorldVec3Pool().getVecFromPool(hx, hy, hz)) == null) { // (not inside a wall)
                        x = hx;
                        y = hy;
                        z = hz;
                    }
                }
                if (l > 0) {
                    add(e, x, y, z, l, itemColour(s));
                } else if (e instanceof EntityBlaze) {
                    add(e, x, y, z, 10.0F, FIRE);
                } else if (e instanceof EntityMagmaCube) {
                    add(e, x, y, z, 8.0F, LAVA);
                }
            } else if (e instanceof EntityItem) {
                ItemStack s = ((EntityItem) e).getEntityItem();
                int l = itemLight(s);
                if (l > 0) {
                    add(e, x, y, z, l, itemColour(s));
                }
            } else if (e instanceof EntityFireball) {
                add(e, x, y, z, e instanceof EntitySmallFireball ? 10.0F : 15.0F, FIRE);
            } else if (e instanceof EntityTNTPrimed) {
                add(e, x, y, z, 10.0F, WARM);
            }
        }
        // the nearest MAX
        int n = Math.min(MAX, candN);
        for (int i = 0; i < n; i++) {
            int best = i;
            for (int j = i + 1; j < candN; j++) {
                if (cand[j * 8 + 7] < cand[best * 8 + 7]) {
                    best = j;
                }
            }
            if (best != i) {
                for (int k = 0; k < 8; k++) {
                    float t = cand[i * 8 + k];
                    cand[i * 8 + k] = cand[best * 8 + k];
                    cand[best * 8 + k] = t;
                }
                Object t = candWhat[i];
                candWhat[i] = candWhat[best];
                candWhat[best] = t;
            }
            what[i] = candWhat[i];
            System.arraycopy(cand, i * 8, lights, i * 7, 7);
        }
        count = DBG.equals("nolights") ? 0 : n;
        java.util.Arrays.fill(candWhat, 0, candN, null);
        dbgFrames++;
        dbgLights += count;
    }

    /** Dynamic light level (0-15) at a point. */
    static float levelAt(double x, double y, double z) {
        float best = 0.0F;
        for (int i = 0; i < count; i++) {
            int o = i * 7;
            double dx = x - lights[o], dy = y - lights[o + 1], dz = z - lights[o + 2];
            float l = level(lights[o + 3], (float) Math.sqrt(dx * dx + dy * dy + dz * dz));
            if (l > best) {
                best = l;
            }
        }
        return Math.min(15.0F, best);
    }

    /** What is left of a light's level so far away; with Silver Shaders it falls off more gently (heldLight in common.glsl). */
    private static float level(float light, float away) {
        if (!McplusShaderWorld.softHeld()) {
            return light - away;
        }
        float q = Math.min(1.0F, away / Math.max(light, 0.001F));
        return light * 0.85F * (1.0F - q * (float) Math.sqrt(q));
    }

    /**
     * Each dynamic light's colour times its level at a point, added up into acc (red, green, blue); returns the sum
     * of the levels.
     */
    static float sample(double x, double y, double z, float[] acc) {
        acc[0] = acc[1] = acc[2] = 0.0F;
        float sum = 0.0F;
        for (int i = 0; i < count; i++) {
            int o = i * 7;
            double dx = x - lights[o], dy = y - lights[o + 1], dz = z - lights[o + 2];
            float l = Math.min(15.0F, level(lights[o + 3], (float) Math.sqrt(dx * dx + dy * dy + dz * dz)));
            if (l > 0.0F) {
                acc[0] += lights[o + 4] * l;
                acc[1] += lights[o + 5] * l;
                acc[2] += lights[o + 6] * l;
                sum += l;
            }
        }
        return sum;
    }

    /** A packed light map coordinate (block | sky << 16) with dynamic light added at a point. */
    static int brighten(int packed, double x, double y, double z) {
        if (count == 0) {
            return packed;
        }
        int dyn = (int) (levelAt(x, y, z) * 16.0F);
        int block = packed & 0xFFFF;
        return dyn > block ? (packed & 0xFFFF0000) | Math.min(240, dyn) : packed;
    }
}
