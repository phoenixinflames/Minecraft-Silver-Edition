package net.minecraft.src;

/**
 * mcplus: MC-201, the rider's view turns with the minecart again (lost in 1.3.1). The turn is taken from the rail
 * under the cart, not the cart's own yaw, which jumps by 180 degrees and arrives in coarse steps from the server.
 */
final class McplusCartView {
    private static Entity cart;
    private static double heading;

    private McplusCartView() {}

    /** Degrees the cart's direction of travel turned since the last call for this cart. */
    static double turn(Entity c) {
        if (c != cart) {
            cart = c;
            heading = Double.NaN;
        }
        int x = MathHelper.floor_double(c.posX);
        int y = EntityMinecart.mcplusRailY(c);
        int z = MathHelper.floor_double(c.posZ);
        int id = c.worldObj.getBlockId(x, y, z);
        if (!BlockRailBase.isRailBlock(id)) {
            return 0.0;
        }
        double dx = c.posX - c.lastTickPosX;
        double dz = c.posZ - c.lastTickPosZ;
        if (dx * dx + dz * dz < 0.0025) {
            return 0.0; // standing or creeping: which way it is going can't be told
        }
        int meta = c.worldObj.getBlockMetadata(x, y, z);
        if (((BlockRailBase) Block.blocksList[id]).isPowered()) {
            meta &= 7;
        }
        // the line the rail runs along, then the end of it the cart is heading for
        double now = meta == 0 || meta == 4 || meta == 5 ? 90.0 : meta == 6 || meta == 8 ? 135.0 : meta == 7 || meta == 9 ? 45.0 : 0.0;
        if (dx * Math.cos(Math.toRadians(now)) + dz * Math.sin(Math.toRadians(now)) < 0.0) {
            now += 180.0;
        }
        double turn = Double.isNaN(heading) ? 0.0 : MathHelper.wrapAngleTo180_double(now - heading);
        heading = now;
        // going back the way it came (hit something, rolled back down a slope) doesn't spin the view
        return Math.abs(turn) > 135.0 ? MathHelper.wrapAngleTo180_double(turn + 180.0) : turn;
    }

    static void reset() {
        cart = null;
    }
}
