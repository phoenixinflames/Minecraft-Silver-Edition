package net.minecraft.src;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * mcplus: changing a world's type (Edit World) with the new land blended into the old, the way newer versions blend
 * old chunks after their terrain changed.
 * <p>
 * change() writes down every chunk the Overworld has at that moment, and along the edges of that area the height of the
 * ground, whether water stands on it and the biome (data/mcplusBlend.dat in the world). Whatever generator the new
 * type uses then hands each fresh chunk to apply(), before caves: near the old area every column is moved up or down so the
 * ground starts at the old height and reaches the generator's own over WIDTH blocks, the sea keeps the old world's
 * level, and the old biome frays out over the first few blocks. Structures stay off the seam (MapGenStructure).
 */
public final class McplusBlend {
    static final String FILE = "mcplusBlend";
    /** Over how many blocks the ground goes from the old height to the new. */
    private static final int WIDTH = 64;
    private static final int VERSION = 1;
    /** Where water has to be held back (beside Superflat): how wide the bank is. */
    private static final int BANK = 14;

    /** The sides of a chunk: west (x 0), east (x 15), north (z 0), south (z 15), and the neighbour across each. */
    private static final int[][] ACROSS = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};

    /** The edge of one old chunk: for each side 16 heights, biomes and wet flags. */
    private static final class Edge {
        final byte[] height = new byte[64];
        final byte[] biome = new byte[64];
        final boolean[] wet = new boolean[64];
        /** Dry ground well below the sea (Superflat): no water may be put beside it. */
        boolean low;
    }

    private final Set<Long> old = new HashSet<Long>();
    private final Map<Long, Edge> edges = new HashMap<Long, Edge>();
    /** The first y above the old sea's water (63, or 64 in Alpha and Beta worlds); 0 = the new generator's own. */
    private int sea;
    /** The terrain the old chunks have (its name), as of the last change. */
    private String from = "";

    private McplusBlend() {}

    private static long key(int cx, int cz) {
        return ChunkCoordIntPair.chunkXZ2Int(cx, cz);
    }

    // ---- what the generators ask ----

    /** This world's blend data, or null when its type was never changed (or it isn't the Overworld of a world run here). */
    static McplusBlend of(World w) {
        if (!(w instanceof WorldServer) || w.provider == null || w.provider.dimensionId != 0) {
            return null;
        }
        if (!w.mcplusBlendRead) {
            synchronized (w) {
                if (!w.mcplusBlendRead) {
                    File f = w.getSaveHandler() == null ? null : w.getSaveHandler().getMapFileFromName(FILE);
                    if (f != null && f.exists()) {
                        try {
                            w.mcplusBlend = read(f);
                        } catch (Exception e) {
                            System.out.println("[mcplus] " + f + " not read, new land won't be blended: " + e);
                        }
                    }
                    w.mcplusBlendRead = true;
                }
            }
        }
        return w.mcplusBlend;
    }

    /** The sea level to generate with: the old land's, so the two seas meet. */
    static int sea(World w, int own) {
        McplusBlend b = of(w);
        return b == null || b.sea == 0 ? own : b.sea;
    }

    /** Whether this chunk was there before the world's type was changed. */
    boolean isOld(int cx, int cz) {
        return this.old.contains(key(cx, cz));
    }

    /** Whether any old chunk is within r chunks. */
    boolean oldWithin(int cx, int cz, int r) {
        for (int x = cx - r; x <= cx + r; x++) {
            for (int z = cz - r; z <= cz + r; z++) {
                if (this.isOld(x, z)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Whether a blended chunk's ground lies too low for caves and ravines: they would be open pits of lava. */
    boolean noCaves(int cx, int cz, byte[] blocks) {
        if (!this.lowNear(new StructureBoundingBox(cx * 16, 0, cz * 16, cx * 16 + 15, 127, cz * 16 + 15))) {
            return false;
        }
        for (int i = 0; i < 256; i++) {
            int y = ground(blocks, i * 128);
            if (y >= 0 && y < 28) {
                return true;
            }
        }
        return false;
    }

    /** Whether the land in this box is bent down to a low plain (Superflat). */
    boolean lowNear(StructureBoundingBox bb) {
        int r = WIDTH / 16;
        for (int x = (bb.minX >> 4) - r; x <= (bb.maxX >> 4) + r; x++) {
            for (int z = (bb.minZ >> 4) - r; z <= (bb.maxZ >> 4) + r; z++) {
                Edge e = this.edges.get(key(x, z));
                if (e != null && e.low) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Whether the old chunks have this kind of terrain too (only the size was changed). */
    boolean sameTerrain(WorldType t) {
        return this.from.equals(t.mcplusTerrain().getWorldTypeName());
    }

    private static boolean water(int id) {
        return id == Block.waterStill.blockID || id == Block.waterMoving.blockID || id == Block.ice.blockID;
    }

    private static float smooth(float t) {
        t = t < 0.0F ? 0.0F : t > 1.0F ? 1.0F : t;
        return t * t * (3.0F - 2.0F * t);
    }

    private static float mix(float a, float b, float t) {
        return a + (b - a) * t;
    }

    /**
     * Fits a fresh chunk to the old land near it. blocks: 1.6.4's order (x, z, y; 128 high), terrain and surface done,
     * no caves yet. biomes: z * 16 + x. sea: the generator's sea level. flat: Superflat, which has no sea.
     * Returns whether anything was changed.
     */
    boolean apply(World w, int cx, int cz, byte[] blocks, BiomeGenBase[] biomes, int sea, boolean flat) {
        // the edge spots of old chunks near enough to matter: x, z, height, biome, wet, low
        List<int[]> near = new ArrayList<int[]>();
        int reach = WIDTH / 16 + 1;
        for (int ox = cx - reach; ox <= cx + reach; ox++) {
            for (int oz = cz - reach; oz <= cz + reach; oz++) {
                Edge e = this.edges.get(key(ox, oz));
                if (e == null) {
                    continue;
                }
                for (int side = 0; side < 4; side++) {
                    if (this.isOld(ox + ACROSS[side][0], oz + ACROSS[side][1])) {
                        continue;
                    }
                    for (int i = 0; i < 16; i++) {
                        int n = side * 16 + i;
                        near.add(new int[] {ox * 16 + (side < 2 ? side * 15 : i), oz * 16 + (side < 2 ? i : (side - 2) * 15),
                            e.height[n] & 255, e.biome[n] & 255, e.wet[n] ? 1 : 0, e.low ? 1 : 0});
                    }
                }
            }
        }
        if (near.isEmpty()) {
            return false;
        }
        boolean changed = false;
        byte[] col = new byte[128];
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                int bx = cx * 16 + x, bz = cz * 16 + z;
                double sum = 0.0, height = 0.0, low = 0.0;
                int best = Integer.MAX_VALUE;
                int[] nearest = null;
                for (int[] p : near) {
                    int dx = p[0] - bx, dz = p[1] - bz;
                    int d2 = dx * dx + dz * dz;
                    if (d2 >= WIDTH * WIDTH) {
                        continue;
                    }
                    double g = 1.0 / (d2 * Math.sqrt(d2));
                    sum += g;
                    height += g * p[2];
                    low += g * p[5];
                    if (d2 < best) {
                        best = d2;
                        nearest = p;
                    }
                }
                if (nearest == null) {
                    continue;
                }
                int at = (x * 16 + z) * 128;
                int own = ground(blocks, at);
                if (own < 0) {
                    continue; // nothing there (a void Superflat)
                }
                float was = (float) (height / sum);
                float d = (float) Math.sqrt(best) - 1.0F;
                boolean dry = low / sum > 0.5;
                float to;
                boolean fill = true;
                if (dry && flat) {
                    to = mix(was, own, smooth(d / (WIDTH - 1)));
                    fill = false;
                } else if (dry) {
                    // up from the low plain to a bank above the sea, then down to the new land: the sea stays behind it
                    float bank = Math.max(own, sea + 1);
                    float inner = WIDTH - 1 - BANK;
                    to = d < inner ? mix(was, bank, smooth(d / inner)) : mix(bank, own, smooth((d - inner) / BANK));
                    fill = d >= inner;
                } else if (flat) {
                    // an old sea is closed off by a bank first, then down to the plain
                    float bank = Math.max(was, sea + 1);
                    to = d < BANK ? mix(was, bank, smooth(d / BANK)) : mix(bank, own, smooth((d - BANK) / (WIDTH - 1 - BANK)));
                    fill = d < BANK;
                } else {
                    to = mix(was, own, smooth(d / (WIDTH - 1)));
                }
                int top = Math.max(1, Math.min(120, Math.round(to)));
                BiomeGenBase biome = biomes[z * 16 + x];
                changed = true;
                move(blocks, at, col, own, top, sea, fill, flat);
                dress(blocks, at, top, sea, biome, fill);
                // the old biome reaches into the new land in an uneven fringe
                double fringe = 1.0 + McplusWorldTypes.valueNoise(w.getSeed(), bx, bz, 7.0, 91) * 13.0;
                BiomeGenBase before = BiomeGenBase.biomeList[nearest[3]];
                if (d < fringe && before != null && before != biome && before.minHeight >= -0.2F && before.maxHeight > 0.05F) {
                    biomes[z * 16 + x] = before;
                    if (!flat && (top >= sea - 1 || !fill)) {
                        resurface(blocks, at, top, biome, before);
                    }
                }
            }
        }
        return changed;
    }

    /** The highest block of ground in a fresh column (index of its y 0), -1 for none. */
    private static int ground(byte[] blocks, int at) {
        for (int y = 127; y >= 0; y--) {
            int id = blocks[at + y] & 255;
            if (id != 0 && !water(id)) {
                return y;
            }
        }
        return -1;
    }

    /** Moves a column's ground from height own to top: everything below shifts along, bedrock stays. */
    private static void move(byte[] blocks, int at, byte[] col, int own, int top, int sea, boolean fill, boolean flat) {
        System.arraycopy(blocks, at, col, 0, 128);
        int up = top - own;
        for (int y = 0; y < 128; y++) {
            int id = col[y] & 255;
            if (id == Block.bedrock.blockID && (y == 0 || y < top - 2)) {
                continue; // but none of it above low ground
            }
            if (y <= top) {
                int s = y - up;
                int b = s < 0 || s > 127 ? Block.stone.blockID : col[s] & 255;
                if (b == Block.bedrock.blockID || s < 5 && !flat) {
                    b = Block.stone.blockID;
                } else if (water(b)) {
                    b = 0; // under an overhang
                }
                if (b == 0 && y < sea && fill) {
                    b = Block.waterStill.blockID;
                }
                blocks[at + y] = (byte) b;
            } else if (y < sea && fill) {
                blocks[at + y] = (byte) (id == Block.ice.blockID ? id : Block.waterStill.blockID);
            } else {
                blocks[at + y] = 0;
            }
        }
    }

    private static boolean loose(int id) {
        return id == Block.sand.blockID || id == Block.gravel.blockID || id == Block.blockClay.blockID || id == Block.dirt.blockID;
    }

    /** Sea floor that came up gets the biome's grass; grass that went under becomes dirt. */
    private static void dress(byte[] blocks, int at, int top, int sea, BiomeGenBase biome, boolean fill) {
        int id = blocks[at + top] & 255;
        int grass = biome.topBlock & 255;
        if (top < sea - 1 && fill) {
            if (id == Block.grass.blockID || id == Block.mycelium.blockID) {
                blocks[at + top] = (byte) Block.dirt.blockID;
            }
        } else if (id == Block.dirt.blockID || top > sea + 1 && loose(id) && grass != id) {
            blocks[at + top] = (byte) grass;
            for (int y = top - 1; y > top - 4 && y > 4 && loose(blocks[at + y] & 255); y--) {
                blocks[at + y] = biome.fillerBlock;
            }
        }
    }

    /** One biome's surface turned into another's. */
    private static void resurface(byte[] blocks, int at, int top, BiomeGenBase now, BiomeGenBase want) {
        int id = blocks[at + top] & 255;
        if (id != (now.topBlock & 255) && !loose(id)) {
            return; // bare stone and such
        }
        blocks[at + top] = want.topBlock;
        for (int y = top - 1; y > top - 5 && y > 4; y--) {
            int b = blocks[at + y] & 255;
            if (!loose(b) && b != Block.sandStone.blockID) {
                break;
            }
            blocks[at + y] = want.fillerBlock;
        }
    }

    // ---- Edit World ----

    /** What the sea level of a kind of terrain is (0: it has none). */
    static int seaOf(WorldType t) {
        t = t.mcplusTerrain();
        return t == WorldType.FLAT ? 0 : t == WorldType.MCPLUS_ALPHA || t == WorldType.MCPLUS_BETA ? 64 : 63;
    }

    /**
     * Gives a closed world another type: remembers the land there is, then changes level.dat. Returns how many chunks
     * are kept. The Nether and the End have one type and only notice a changed size.
     */
    static int change(File dir, WorldType now, WorldType to) throws IOException {
        File f = new File(new File(dir, "data"), FILE + ".dat");
        McplusBlend was = null;
        if (f.exists()) {
            try {
                was = read(f);
            } catch (Exception e) {
                System.out.println("[mcplus] the world's older blend data wasn't readable: " + e);
            }
        }
        McplusBlend b = new McplusBlend();
        b.sea = was != null && was.sea != 0 ? was.sea : seaOf(now);
        b.from = now.mcplusTerrain().getWorldTypeName();
        b.collect(new File(dir, "region"));
        f.getParentFile().mkdirs();
        if (b.old.isEmpty()) {
            Files.deleteIfExists(f.toPath()); // never played: simply another type
        } else {
            b.write(f);
        }
        File level = new File(dir, "level.dat");
        NBTTagCompound root;
        try (FileInputStream in = new FileInputStream(level)) {
            root = CompressedStreamTools.readCompressed(in);
        }
        NBTTagCompound d = root.getCompoundTag("Data");
        d.setString("generatorName", to.getWorldTypeName());
        d.setInteger("generatorVersion", to.getGeneratorVersion());
        if (now.mcplusTerrain() != to.mcplusTerrain()) {
            d.setString("generatorOptions", ""); // the other type's own (Superflat's layers, Diverse Biomes)
        }
        GuiMcplusEditWorld.replaceLevel(dir, root);
        return b.old.size();
    }

    /** Lists the chunks in the region files, and reads the ones at the edge. */
    private void collect(File regions) throws IOException {
        File[] files = regions.listFiles();
        Map<Long, File> where = new HashMap<Long, File>();
        for (File f : files == null ? new File[0] : files) {
            String[] n = f.getName().split("\\.");
            if (n.length != 4 || !n[0].equals("r") || !n[3].equals("mca") || f.length() < 8192L) {
                continue;
            }
            int rx, rz;
            try {
                rx = Integer.parseInt(n[1]);
                rz = Integer.parseInt(n[2]);
            } catch (NumberFormatException e) {
                continue;
            }
            byte[] head = new byte[4096];
            try (RandomAccessFile r = new RandomAccessFile(f, "r")) {
                r.readFully(head);
            }
            for (int i = 0; i < 1024; i++) {
                if ((head[i * 4] | head[i * 4 + 1] | head[i * 4 + 2] | head[i * 4 + 3]) != 0) {
                    long k = key(rx * 32 + (i & 31), rz * 32 + (i >> 5));
                    this.old.add(k);
                    where.put(k, f);
                }
            }
        }
        Map<File, List<int[]>> todo = new HashMap<File, List<int[]>>();
        for (long k : this.old) {
            int cx = (int) k, cz = (int) (k >> 32);
            boolean edge = false;
            for (int[] a : ACROSS) {
                edge |= !this.isOld(cx + a[0], cz + a[1]);
            }
            if (edge) {
                List<int[]> l = todo.get(where.get(k));
                if (l == null) {
                    todo.put(where.get(k), l = new ArrayList<int[]>());
                }
                l.add(new int[] {cx, cz});
            }
        }
        for (Map.Entry<File, List<int[]>> e : todo.entrySet()) {
            RegionFile r = new RegionFile(e.getKey());
            try {
                for (int[] c : e.getValue()) {
                    Edge edge = null;
                    try (DataInputStream in = r.getChunkDataInputStream(c[0] & 31, c[1] & 31)) {
                        edge = in == null ? null : edge(CompressedStreamTools.read(in).getCompoundTag("Level"));
                    } catch (Exception x) {
                        System.out.println("[mcplus] chunk " + c[0] + "," + c[1] + " not readable: " + x);
                    }
                    if (edge == null) {
                        this.old.remove(key(c[0], c[1])); // broken: the game makes it again
                    } else {
                        this.edges.put(key(c[0], c[1]), edge);
                    }
                }
            } finally {
                r.close();
            }
        }
    }

    /** Ground: what generators put down, not trees, plants, snow or what players build with. */
    private static boolean isGround(int id) {
        switch (id) {
            case 1: case 2: case 3: case 7: case 12: case 13: case 14: case 15: case 16: case 21: case 24:
            case 56: case 73: case 74: case 82: case 110: case 129:
                return true;
            default:
                return false;
        }
    }

    private Edge edge(NBTTagCompound level) {
        byte[][] sections = new byte[16][];
        NBTTagList l = level.getTagList("Sections");
        for (int i = 0; i < l.tagCount(); i++) {
            NBTTagCompound s = (NBTTagCompound) l.tagAt(i);
            sections[s.getByte("Y") & 15] = s.getByteArray("Blocks");
        }
        byte[] biomes = level.getByteArray("Biomes");
        int sea = this.sea == 0 ? 63 : this.sea;
        Edge e = new Edge();
        int lowDry = 0;
        for (int side = 0; side < 4; side++) {
            int[] h = new int[16];
            for (int i = 0; i < 16; i++) {
                int x = side < 2 ? side * 15 : i, z = side < 2 ? i : (side - 2) * 15;
                int above = 0;
                int y = 255;
                for (; y > 0; y--) {
                    byte[] s = sections[y >> 4];
                    if (s == null || s.length < 4096) {
                        y &= ~15;
                        above = 0;
                        continue;
                    }
                    int id = s[(y & 15) << 8 | z << 4 | x] & 255;
                    if (isGround(id)) {
                        break;
                    }
                    above = id;
                }
                h[i] = Math.min(y, 120);
                int n = side * 16 + i;
                e.wet[n] = above == 8 || above == 9 || above == 79;
                e.biome[n] = (byte) (biomes.length == 256 && biomes[z << 4 | x] != -1 ? biomes[z << 4 | x] : BiomeGenBase.plains.biomeID);
                if (h[i] < sea - 2 && !e.wet[n]) {
                    lowDry++;
                }
            }
            // a ravine, a shaft or a tower doesn't pull the land along: each spot takes the middle height of the seven round it
            for (int i = 0; i < 16; i++) {
                int from = Math.max(0, i - 3), to = Math.min(15, i + 3);
                int[] m = java.util.Arrays.copyOfRange(h, from, to + 1);
                java.util.Arrays.sort(m);
                int middle = m[m.length / 2];
                e.height[side * 16 + i] = (byte) (Math.abs(h[i] - middle) > 6 ? middle : h[i]);
            }
        }
        e.low = lowDry > 48;
        return e;
    }

    private void write(File f) throws IOException {
        File tmp = new File(f.getPath() + "_new");
        try (DataOutputStream o = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(new FileOutputStream(tmp))))) {
            o.writeInt(VERSION);
            o.writeInt(this.sea);
            o.writeUTF(this.from);
            o.writeInt(this.old.size());
            for (long k : this.old) {
                o.writeLong(k);
            }
            o.writeInt(this.edges.size());
            for (Map.Entry<Long, Edge> e : this.edges.entrySet()) {
                Edge g = e.getValue();
                o.writeLong(e.getKey());
                o.writeBoolean(g.low);
                o.write(g.height);
                o.write(g.biome);
                for (boolean b : g.wet) {
                    o.writeBoolean(b);
                }
            }
        }
        Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }

    private static McplusBlend read(File f) throws IOException {
        McplusBlend b = new McplusBlend();
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(new FileInputStream(f))))) {
            if (in.readInt() != VERSION) {
                throw new IOException("made by a newer version");
            }
            b.sea = in.readInt();
            b.from = in.readUTF();
            for (int n = in.readInt(); n > 0; n--) {
                b.old.add(in.readLong());
            }
            for (int n = in.readInt(); n > 0; n--) {
                Edge e = new Edge();
                long k = in.readLong();
                e.low = in.readBoolean();
                in.readFully(e.height);
                in.readFully(e.biome);
                for (int i = 0; i < 64; i++) {
                    e.wet[i] = in.readBoolean();
                }
                b.edges.put(k, e);
            }
        }
        return b;
    }

    // ---- self-test ----

    int testOld() {
        return this.old.size();
    }

    /** Every place where an old chunk meets a missing one: {x, z of the old side, step x, step z} in blocks. */
    List<int[]> testSeam() {
        List<int[]> out = new ArrayList<int[]>();
        for (long k : this.edges.keySet()) {
            int cx = (int) k, cz = (int) (k >> 32);
            for (int side = 0; side < 4; side++) {
                if (!this.isOld(cx + ACROSS[side][0], cz + ACROSS[side][1])) {
                    for (int i = 0; i < 16; i++) {
                        out.add(new int[] {cx * 16 + (side < 2 ? side * 15 : i), cz * 16 + (side < 2 ? i : (side - 2) * 15), ACROSS[side][0], ACROSS[side][1]});
                    }
                }
            }
        }
        return out;
    }

    static boolean testGround(int id) {
        return isGround(id);
    }
}
