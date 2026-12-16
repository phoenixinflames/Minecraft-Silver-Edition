package net.minecraft.src;

/**
 * mcplus: hides mobs, items, chests, signs and other block entities that solid blocks hide from the camera (idea
 * from the EntityCulling mod; our own code). Cave culling already skips whole sections the camera can't see into;
 * this catches the rest: mobs in caves joined to the surface, chests and signs behind a base's walls.
 *
 * Each thing is checked at most every 50 ms (spread out by id) with rays from the camera to its middle and its
 * corners through the blocks; one clear ray means visible. Checks have a time budget per frame, and anything not
 * checked yet counts as visible, so nothing is ever hidden by mistake for long.
 */
final class McplusOcclusion {
    private static final long RECHECK = 50000000L;
    private static final long BUDGET = 300000L; // per frame
    private static long frameEnd;
    private static double cx;
    private static double cy;
    private static double cz;
    private static World world;
    /** Bumped when the camera has moved a block since the last bump: everything is checked again soon. */
    private static int epoch;
    private static double ex = Double.NaN;
    private static double ey;
    private static double ez;
    /** Self-test counters. */
    static int hiddenEntities;
    static int hiddenTiles;
    static long checks;

    private McplusOcclusion() {
    }

    static boolean on() {
        return McplusOptions.entityCulling && !McplusIso.active;
    }

    /** Start of the entity pass: where the camera is. */
    static void begin(World w, double x, double y, double z) {
        world = w;
        cx = x;
        cy = y;
        cz = z;
        frameEnd = System.nanoTime() + BUDGET;
        if (!((x - ex) * (x - ex) + (y - ey) * (y - ey) + (z - ez) * (z - ez) < 1.0)) {
            epoch++;
            ex = x;
            ey = y;
            ez = z;
        }
        hiddenEntities = 0;
        hiddenTiles = 0;
    }

    /** False if the entity was found fully hidden at its last check. */
    static boolean visible(Entity e) {
        if (!on() || world == null || e instanceof EntityPlayer || e instanceof EntityDragon || e instanceof EntityWither
            || e instanceof EntityFishHook || e.riddenByEntity != null || e.ridingEntity != null) {
            return true;
        }
        AxisAlignedBB b = e.boundingBox;
        long now = System.nanoTime();
        if (due(e.mcplusOccEpoch, e.mcplusOccAt, e.entityId, now)) {
            e.mcplusOccAt = now;
            e.mcplusOccEpoch = epoch;
            e.mcplusOccHidden = hidden(b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ, 2);
            checks++;
        }
        if (e.mcplusOccHidden) {
            hiddenEntities++;
        }
        return !e.mcplusOccHidden;
    }

    static boolean visible(TileEntity te) {
        if (!on() || world == null || te instanceof TileEntityBeacon) {
            return true;
        }
        long now = System.nanoTime();
        if (due(te.mcplusOccEpoch, te.mcplusOccAt, te.xCoord + te.zCoord, now)) {
            te.mcplusOccAt = now;
            te.mcplusOccEpoch = epoch;
            te.mcplusOccHidden = hidden(te.xCoord, te.yCoord, te.zCoord, te.xCoord + 1, te.yCoord + 1, te.zCoord + 1, 1);
            checks++;
        }
        if (te.mcplusOccHidden) {
            hiddenTiles++;
        }
        return !te.mcplusOccHidden;
    }

    /** Time to check again: the camera moved a block, or the last check is old (spread by salt), and budget is left. */
    private static boolean due(int lastEpoch, long lastAt, int salt, long now) {
        return (lastEpoch != epoch || now - lastAt > RECHECK + (salt & 7) * 2000000L) && now < frameEnd;
    }

    /**
     * True when every ray from the camera to the box's middle and corners passes through {@code need} solid blocks
     * first. Mobs need 2 and leaves never count for them, so a tree trunk or a canopy doesn't hide them (they popped in
     * as you walked past); block entities need 1, so chests behind a wall stay hidden.
     */
    private static boolean hidden(double x0, double y0, double z0, double x1, double y1, double z1, int need) {
        double mx = (x0 + x1) * 0.5;
        double my = (y0 + y1) * 0.5;
        double mz = (z0 + z1) * 0.5;
        double dx = mx - cx;
        double dy = my - cy;
        double dz = mz - cz;
        double size = Math.max(x1 - x0, Math.max(y1 - y0, z1 - z0));
        if (dx * dx + dy * dy + dz * dz < (4.0 + size) * (4.0 + size)) {
            return false; // close by: always drawn
        }
        if (clear(mx, my, mz, need)) {
            return false;
        }
        // corners pulled in a little, so a box touching a wall isn't judged by a point inside that wall
        double ix = Math.min(0.05, (x1 - x0) * 0.25);
        double iy = Math.min(0.05, (y1 - y0) * 0.25);
        double iz = Math.min(0.05, (z1 - z0) * 0.25);
        for (int i = 0; i < 8; i++) {
            if (clear((i & 1) == 0 ? x0 + ix : x1 - ix, (i & 2) == 0 ? y0 + iy : y1 - iy, (i & 4) == 0 ? z0 + iz : z1 - iz, need)) {
                return false;
            }
        }
        return true;
    }

    /** Walks the blocks from the camera to the point (3D DDA); true if fewer than {@code need} solid cubes are in the way. */
    private static boolean clear(double tx, double ty, double tz, int need) {
        int x = MathHelper.floor_double(cx);
        int y = MathHelper.floor_double(cy);
        int z = MathHelper.floor_double(cz);
        int ex = MathHelper.floor_double(tx);
        int ey = MathHelper.floor_double(ty);
        int ez = MathHelper.floor_double(tz);
        double dx = tx - cx;
        double dy = ty - cy;
        double dz = tz - cz;
        int sx = dx > 0 ? 1 : -1;
        int sy = dy > 0 ? 1 : -1;
        int sz = dz > 0 ? 1 : -1;
        double adx = Math.abs(dx);
        double ady = Math.abs(dy);
        double adz = Math.abs(dz);
        double ddx = adx < 1e-9 ? Double.MAX_VALUE : 1.0 / adx;
        double ddy = ady < 1e-9 ? Double.MAX_VALUE : 1.0 / ady;
        double ddz = adz < 1e-9 ? Double.MAX_VALUE : 1.0 / adz;
        // ray parameter (0 at the camera, 1 at the point) where it crosses the next cell boundary on each axis
        double nx = adx < 1e-9 ? Double.MAX_VALUE : (sx > 0 ? x + 1 - cx : cx - x) * ddx;
        double ny = ady < 1e-9 ? Double.MAX_VALUE : (sy > 0 ? y + 1 - cy : cy - y) * ddy;
        double nz = adz < 1e-9 ? Double.MAX_VALUE : (sz > 0 ? z + 1 - cz : cz - z) * ddz;
        int steps = Math.abs(ex - x) + Math.abs(ey - y) + Math.abs(ez - z);
        for (int i = 0; i < steps; i++) {
            if (nx < ny && nx < nz) {
                x += sx;
                nx += ddx;
            } else if (ny < nz) {
                y += sy;
                ny += ddy;
            } else {
                z += sz;
                nz += ddz;
            }
            if (x == ex && y == ey && z == ez) {
                return true; // reached the target's own block
            }
            if (y >= 0 && y < 256) {
                int id = world.getBlockId(x, y, z);
                if (Block.opaqueCubeLookup[id] && !(need > 1 && Block.blocksList[id] instanceof BlockLeaves) && --need <= 0) {
                    return false;
                }
            }
        }
        return true;
    }
}
