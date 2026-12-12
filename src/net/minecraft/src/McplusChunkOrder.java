package net.minecraft.src;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import net.minecraft.server.MinecraftServer;

/**
 * Option Nearest Chunks First (Performance): chunks around the player load, generate and are sent in a circle
 * outward. Vanilla prepared a square around the world spawn before you could play, even when you had logged out
 * somewhere else (your own area then waited behind it), and sent chunks in a square spiral (corners before
 * nearer edges).
 */
public final class McplusChunkOrder {
    /** Chunks of the spawn square left for later (loaded a few at a time while playing; vanilla keeps them loaded). */
    private static final List<int[]> later = new ArrayList<int[]>();

    private McplusChunkOrder() {
    }

    public static boolean on() {
        return McplusOptions.nearestChunksFirst;
    }

    /**
     * The chunks to prepare before the player joins, nearest first: in single player around where the player
     * will be (saved position, else spawn), a circle as wide as vanilla's square. Null: do vanilla's.
     */
    public static int[][] startArea(MinecraftServer s, WorldServer w) {
        later.clear();
        if (!on() || s.isDedicatedServer()) {
            return null;
        }
        ChunkCoordinates spawn = w.getSpawnPoint();
        int cx = spawn.posX >> 4, cz = spawn.posZ >> 4;
        NBTTagCompound p = w.getWorldInfo().getPlayerNBTTagCompound();
        if (p != null && p.getInteger("Dimension") == 0 && p.hasKey("Pos")) {
            NBTTagList pos = p.getTagList("Pos");
            if (pos.tagCount() == 3) {
                cx = MathHelper.floor_double(((NBTTagDouble) pos.tagAt(0)).data) >> 4;
                cz = MathHelper.floor_double(((NBTTagDouble) pos.tagAt(2)).data) >> 4;
            }
        }
        final int fx = cx, fz = cz;
        List<int[]> near = new ArrayList<int[]>();
        for (int dx = -12; dx <= 12; dx++) {
            for (int dz = -12; dz <= 12; dz++) {
                if (dx * dx + dz * dz <= 12 * 12 + 12) {
                    near.add(new int[] {cx + dx, cz + dz});
                }
            }
        }
        Collections.sort(near, new Comparator<int[]>() {
            @Override
            public int compare(int[] a, int[] b) {
                return Integer.compare(d2(a, fx, fz), d2(b, fx, fz));
            }
        });
        // vanilla's spawn square, minus what the circle covers: later
        int sx = spawn.posX >> 4, sz = spawn.posZ >> 4;
        for (int dx = -12; dx <= 12; dx++) {
            for (int dz = -12; dz <= 12; dz++) {
                int x = sx + dx, z = sz + dz;
                int ex = x - cx, ez = z - cz;
                if (ex * ex + ez * ez > 12 * 12 + 12) {
                    later.add(new int[] {x, z});
                }
            }
        }
        return near.toArray(new int[0][]);
    }

    private static int d2(int[] c, int x, int z) {
        return (c[0] - x) * (c[0] - x) + (c[1] - z) * (c[1] - z);
    }

    /** Server tick: loads the spawn chunks left for later, up to 2 ms. */
    public static void tick(MinecraftServer s) {
        if (later.isEmpty() || s.worldServers == null || s.worldServers[0] == null) {
            return;
        }
        ChunkProviderServer cp = s.worldServers[0].theChunkProviderServer;
        long end = System.nanoTime() + 2000000L;
        while (!later.isEmpty() && System.nanoTime() < end) {
            int[] c = later.remove(later.size() - 1);
            cp.loadChunk(c[0], c[1]);
        }
    }

    /** Puts a player's waiting chunks in order of distance (instead of vanilla's square spiral). */
    static void sort(EntityPlayerMP p) {
        final int px = MathHelper.floor_double(p.posX) >> 4, pz = MathHelper.floor_double(p.posZ) >> 4;
        ChunkCoordIntPair[] a = (ChunkCoordIntPair[]) p.loadedChunks.toArray(new ChunkCoordIntPair[0]);
        Arrays.sort(a, new Comparator<ChunkCoordIntPair>() {
            @Override
            public int compare(ChunkCoordIntPair x, ChunkCoordIntPair y) {
                return Integer.compare(d(x), d(y));
            }

            private int d(ChunkCoordIntPair c) {
                return c == null ? Integer.MAX_VALUE : (c.chunkXPos - px) * (c.chunkXPos - px) + (c.chunkZPos - pz) * (c.chunkZPos - pz);
            }
        });
        p.loadedChunks.clear();
        p.loadedChunks.addAll(Arrays.asList(a));
    }
}
