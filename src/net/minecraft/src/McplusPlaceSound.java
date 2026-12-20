package net.minecraft.src;

/** mcplus: the sound of putting a block (or a cart, boat, painting) down, for everything 1.6.4 placed in silence. */
final class McplusPlaceSound {
    private McplusPlaceSound() {}

    /** As loud and deep as ItemBlock plays it. Only the server's call is heard (it sends the sound to everyone near). */
    static void play(World w, double x, double y, double z, StepSound s) {
        w.playSoundEffect(x + 0.5, y + 0.5, z + 0.5, s.getPlaceSound(), (s.getVolume() + 1.0F) / 2.0F, s.getPitch() * 0.8F);
    }

    static void play(World w, int x, int y, int z, int block) {
        play(w, x, y, z, Block.blocksList[block].stepSound);
    }

    /** A bucket filled or emptied. */
    static void bucket(World w, int x, int y, int z, boolean lava, boolean filled) {
        w.playSoundEffect(x + 0.5, y + 0.5, z + 0.5, lava ? "liquid.lavapop" : "liquid.swim", lava ? 1.0F : 0.6F, (filled ? 1.1F : 0.8F) + w.rand.nextFloat() * 0.2F);
    }
}
