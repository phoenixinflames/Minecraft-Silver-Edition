package net.minecraft.src;

/**
 * mcplus: the chunk sections from nearest to farthest, seen from the section the player is in. Comparing all of them
 * two by two (65,000 at render distance 32) held a frame for 10-20 ms every four blocks walked: a steady micro stutter.
 * They stand in a grid, so each one's distance is the sum of three small whole numbers (one per axis) and they can be
 * counted into place in well under a millisecond. For sections of a grid this order is also right for see-through
 * blocks: of two neighbours, the one on the player's side always counts as nearer.
 */
final class McplusSectionOrder {
    private static int[] starts = new int[0];
    private static int[] far = new int[0];

    private McplusSectionOrder() {}

    /** grid: [(z * tall + y) * wide + x]; the sorted sections go into out. */
    static void sort(WorldRenderer[] grid, WorldRenderer[] out, int wide, int tall, int deep, Entity from) {
        int[] dx = new int[wide], dy = new int[tall], dz = new int[deep];
        int mx = 0, my = 0, mz = 0;
        for (int i = 0; i < wide; i++) {
            mx = Math.max(mx, dx[i] = square(grid[i].posXPlus, from.posX));
        }
        for (int i = 0; i < tall; i++) {
            my = Math.max(my, dy[i] = square(grid[i * wide].posYPlus, from.posY));
        }
        for (int i = 0; i < deep; i++) {
            mz = Math.max(mz, dz[i] = square(grid[i * tall * wide].posZPlus, from.posZ));
        }
        int n = grid.length, most = mx + my + mz;
        if (starts.length < most + 2) {
            starts = new int[most + 2];
        } else {
            java.util.Arrays.fill(starts, 0, most + 2, 0);
        }
        if (far.length < n) {
            far = new int[n];
        }
        int[] s = starts, f = far;
        int i = 0;
        for (int z = 0; z < deep; z++) {
            for (int y = 0; y < tall; y++) {
                int b = dz[z] + dy[y];
                for (int x = 0; x < wide; x++) {
                    s[(f[i++] = b + dx[x]) + 1]++;
                }
            }
        }
        for (int d = 0; d <= most; d++) {
            s[d + 1] += s[d];
        }
        for (i = 0; i < n; i++) {
            out[s[f[i]]++] = grid[i];
        }
    }

    /** Sections between the one centred at `centre` and the one `at` is in, squared (far above or below the world: a fixed most). */
    private static int square(int centre, double at) {
        int d = Math.max(-200, Math.min(200, (centre >> 4) - (MathHelper.floor_double(at) >> 4)));
        return d * d;
    }
}
