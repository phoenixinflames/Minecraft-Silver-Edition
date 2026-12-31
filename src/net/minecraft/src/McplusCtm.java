package net.minecraft.src;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.apache.commons.io.IOUtils;

/**
 * mcplus: connected textures and random mob skins from resource packs, in the MCPatcher / OptiFine file format
 * (assets/minecraft/mcpatcher/ or optifine/). Our own reader, written from the format's public description.
 *
 * Every rule file becomes a Rule; a block face asks icon() for the picture to use. Rules hang on the face's sprite
 * (matchTiles) or the block id (matchBlocks), so faces no rule is about cost two field reads. A loaded State is never
 * changed, so chunk builder threads can read it freely.
 */
final class McplusCtm {
    private static final int CTM = 0, HORIZONTAL = 1, VERTICAL = 2, H_THEN_V = 3, V_THEN_H = 4, TOP = 5, RANDOM = 6, REPEAT = 7, FIXED = 8;
    private static final int BY_BLOCK = 0, BY_TILE = 1, BY_MATERIAL = 2;
    private static final String[] ROOTS = {"optifine/", "mcpatcher/"};
    private static final String ASSETS = "assets/minecraft/";

    static final class Rule {
        String file;
        int method;
        /** null = keep the block's own picture. */
        TextureAtlasSprite[] tiles;
        int width, height;
        int[] weights; // running totals
        int faces = 63;
        int[] blocks = {}; // id << 16 | metadata bits
        List<String> matchTiles = new ArrayList<String>();
        int metadata = 0xFFFF;
        Set<String> biomes;
        boolean notBiomes;
        int minY = Integer.MIN_VALUE, maxY = Integer.MAX_VALUE;
        int connect;
        boolean innerSeams;
        int weight;
        int symmetry = 1;
        boolean linked;
    }

    private static volatile Rule[][] byBlock;
    static volatile boolean on;
    /** Self-test: rules in use. */
    static int count;

    private McplusCtm() {}

    // ---- where a face sits: for each side the way right and down on its picture run through the world

    private static final int[][] RIGHT = {{1, 0, 0}, {1, 0, 0}, {-1, 0, 0}, {1, 0, 0}, {0, 0, 1}, {0, 0, -1}};
    private static final int[][] DOWN = {{0, 0, 1}, {0, 0, 1}, {0, -1, 0}, {0, -1, 0}, {0, -1, 0}, {0, -1, 0}};
    private static final int[][] OUT = {{0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}};

    // neighbours, going round from the left; a corner only counts between two connected sides
    private static final int L = 1, DL = 2, D = 4, DR = 8, R = 16, UR = 32, U = 64, UL = 128;
    /** What is connected on each of the format's 47 pictures (its 12 x 4 template, left to right, top to bottom). */
    private static final int[] TEMPLATE = {
        0, R, L | R, L, R | D, L | D, U | R | D, L | R | D, L | R | U | D | UR, L | R | U | D | DR, L | R | U | D | UL | DL, L | R | U | D | UL | UR,
        D, R | D | DR, L | R | D | DL | DR, L | D | DL, U | R, U | L, L | U | R, L | U | D, L | R | U | D | UL, L | R | U | D | DL, L | R | U | D | DL | DR, L | R | U | D | UR | DR,
        U | D, U | R | D | UR | DR, 255, L | U | D | UL | DL, R | U | D | DR, L | R | D | DL, R | U | D | UR, L | R | D | DR, 255 & ~DR, 255 & ~DL, L | R | U | D | DL | UR, L | R | U | D | UL | DR,
        U, U | R | UR, L | U | R | UL | UR, L | U | UL, L | U | R | UR, L | U | D | UL, L | U | R | UL, L | U | D | DL, 255 & ~UR, 255 & ~UL, L | R | U | D};
    private static final byte[] INDEX = new byte[256];

    static {
        Arrays.fill(INDEX, (byte) -1);
        for (int i = 0; i < TEMPLATE.length; i++) {
            INDEX[TEMPLATE[i]] = (byte) i;
        }
        for (int m = 0; m < 256; m++) {
            INDEX[m] = INDEX[trim(m)];
        }
    }

    /** Leaves out corners that don't show. */
    private static int trim(int m) {
        if ((m & (L | D)) != (L | D)) m &= ~DL;
        if ((m & (R | D)) != (R | D)) m &= ~DR;
        if ((m & (R | U)) != (R | U)) m &= ~UR;
        if ((m & (L | U)) != (L | U)) m &= ~UL;
        return m;
    }

    /** Self-test: every way to connect has its own picture. */
    static boolean selfCheck() {
        Set<Integer> seen = new HashSet<Integer>();
        for (int m = 0; m < 256; m++) {
            if (INDEX[m] < 0 || TEMPLATE[INDEX[m]] != trim(m)) {
                return false;
            }
            seen.add((int) INDEX[m]);
        }
        return seen.size() == 47;
    }

    // ---- choosing a face's picture (any thread)

    static Icon icon(Icon own, Block b, IBlockAccess w, int x, int y, int z, int side) {
        Rule[] tile = own instanceof TextureAtlasSprite ? ((TextureAtlasSprite) own).mcplusRules : null;
        Rule[][] all = byBlock;
        Rule[] block = all == null ? null : all[b.blockID];
        if (tile == null && block == null || side < 0 || side > 5) {
            return own;
        }
        int meta = w.getBlockMetadata(x, y, z);
        for (int pass = 0; pass < 2; pass++) {
            Rule[] rules = pass == 0 ? tile : block;
            if (rules == null) {
                continue;
            }
            for (Rule r : rules) {
                if (applies(r, b.blockID, meta, w, x, y, z, side)) {
                    int t = pick(r, own, b, meta, w, x, y, z, side);
                    if (t >= 0) {
                        TextureAtlasSprite s = r.tiles[t];
                        return s == null ? own : s;
                    }
                }
            }
        }
        return own;
    }

    /** Whether this face shows the grass block's side (or a pack's picture in its place), which gets the coloured edge drawn over it. */
    static boolean grassSide(Icon i, Block b, IBlockAccess w, int x, int y, int z, int side) {
        return i.getIconName().equals("grass_side") || on && b == Block.grass && "grass_side".equals(b.getBlockTexture(w, x, y, z, side).getIconName());
    }

    private static boolean applies(Rule r, int id, int meta, IBlockAccess w, int x, int y, int z, int side) {
        if ((r.faces >> side & 1) == 0 || (r.metadata >> meta & 1) == 0 || y < r.minY || y > r.maxY) {
            return false;
        }
        if (r.blocks.length > 0) {
            boolean hit = false;
            for (int b : r.blocks) {
                hit |= b >>> 16 == id && (b >> meta & 1) != 0;
            }
            if (!hit) {
                return false;
            }
        }
        if (r.biomes != null) {
            BiomeGenBase b = w.getBiomeGenForCoords(x, z);
            return b != null && r.biomes.contains(plain(b.biomeName)) != r.notBiomes;
        }
        return true;
    }

    private static boolean joined(Rule r, Icon own, Block b, int meta, IBlockAccess w, int x, int y, int z, int side) {
        int id = w.getBlockId(x, y, z);
        Block o = id == 0 ? null : Block.blocksList[id];
        if (o == null) {
            return false;
        }
        boolean same = r.connect == BY_BLOCK ? o == b && w.getBlockMetadata(x, y, z) == meta
            : r.connect == BY_TILE ? o.getBlockTexture(w, x, y, z, side) == own : o.blockMaterial == b.blockMaterial;
        if (same && r.innerSeams) { // a block in front of the neighbour hides the join
            int[] f = OUT[side];
            int fid = w.getBlockId(x + f[0], y + f[1], z + f[2]);
            return fid != id;
        }
        return same;
    }

    /** The rule's picture number for this face, or -1 to go on to the next rule. */
    private static int pick(Rule r, Icon own, Block b, int meta, IBlockAccess w, int x, int y, int z, int side) {
        int[] h = RIGHT[side], v = DOWN[side];
        switch (r.method) {
            case CTM: {
                int m = 0;
                if (near(r, own, b, meta, w, x, y, z, side, h, v, -1, 0)) m |= L;
                if (near(r, own, b, meta, w, x, y, z, side, h, v, 1, 0)) m |= R;
                if (near(r, own, b, meta, w, x, y, z, side, h, v, 0, -1)) m |= U;
                if (near(r, own, b, meta, w, x, y, z, side, h, v, 0, 1)) m |= D;
                if ((m & (L | D)) == (L | D) && near(r, own, b, meta, w, x, y, z, side, h, v, -1, 1)) m |= DL;
                if ((m & (R | D)) == (R | D) && near(r, own, b, meta, w, x, y, z, side, h, v, 1, 1)) m |= DR;
                if ((m & (R | U)) == (R | U) && near(r, own, b, meta, w, x, y, z, side, h, v, 1, -1)) m |= UR;
                if ((m & (L | U)) == (L | U) && near(r, own, b, meta, w, x, y, z, side, h, v, -1, -1)) m |= UL;
                return INDEX[m];
            }
            case HORIZONTAL:
            case VERTICAL:
            case H_THEN_V:
            case V_THEN_H: {
                boolean across = r.method == HORIZONTAL || r.method == H_THEN_V;
                int first = row(r, own, b, meta, w, x, y, z, side, h, v, across);
                if (first != 3 || r.method == HORIZONTAL || r.method == VERTICAL) {
                    return first;
                }
                int second = row(r, own, b, meta, w, x, y, z, side, h, v, !across);
                return second == 3 ? 3 : 4 + second;
            }
            case TOP:
                return side > 1 && near(r, own, b, meta, w, x, y, z, side, h, v, 0, -1) ? 0 : -1;
            case RANDOM: {
                if (r.linked && w.getBlockId(x, y - 1, z) == b.blockID) {
                    y--;
                }
                int n = hash(x, y, z, side / r.symmetry);
                if (r.weights == null) {
                    return n % r.tiles.length;
                }
                n %= r.weights[r.weights.length - 1];
                int i = 0;
                while (n >= r.weights[i]) {
                    i++;
                }
                return i;
            }
            case REPEAT: {
                if (r.symmetry == 2) {
                    side &= ~1;
                    h = RIGHT[side];
                    v = DOWN[side];
                }
                int c = along(h, x, y, z, r.width), d = along(v, x, y, z, r.height);
                return d * r.width + c;
            }
            default:
                return 0;
        }
    }

    private static boolean near(Rule r, Icon own, Block b, int meta, IBlockAccess w, int x, int y, int z, int side, int[] h, int[] v, int right, int down) {
        return joined(r, own, b, meta, w, x + h[0] * right + v[0] * down, y + h[1] * right + v[1] * down, z + h[2] * right + v[2] * down, side);
    }

    /** In a row (or a column): 0 joined only onwards (right or up), 1 both ways, 2 only back, 3 alone. */
    private static int row(Rule r, Icon own, Block b, int meta, IBlockAccess w, int x, int y, int z, int side, int[] h, int[] v, boolean across) {
        boolean on = across ? near(r, own, b, meta, w, x, y, z, side, h, v, 1, 0) : near(r, own, b, meta, w, x, y, z, side, h, v, 0, -1);
        boolean back = across ? near(r, own, b, meta, w, x, y, z, side, h, v, -1, 0) : near(r, own, b, meta, w, x, y, z, side, h, v, 0, 1);
        return on ? back ? 1 : 0 : back ? 2 : 3;
    }

    private static int along(int[] way, int x, int y, int z, int size) {
        int p = way[0] * x + way[1] * y + way[2] * z;
        if (way[0] + way[1] + way[2] < 0) {
            p--;
        }
        p %= size;
        return p < 0 ? p + size : p;
    }

    private static int hash(int x, int y, int z, int s) {
        int n = x * 73428767 ^ y * 9122569 ^ z * 43287439 ^ s * 19349663;
        n = (n ^ n >>> 15) * 0x2C1B3C6D;
        n = (n ^ n >>> 12) * 0x297A2D39;
        return (n ^ n >>> 15) & Integer.MAX_VALUE;
    }

    // ---- loading (main thread, while the block atlas is put together)

    /** Reads the rules of the packs in use and hands their pictures to the stitcher. */
    static void load(ResourceManager rm, Map<String, TextureAtlasSprite> sprites, Stitcher stitcher) {
        clear(sprites);
        if (!McplusOptions.connectedTextures) {
            return;
        }
        Map<String, byte[]> files = new HashMap<String, byte[]>();
        List<ResourcePackRepositoryEntry> packs = new ArrayList<ResourcePackRepositoryEntry>(Minecraft.getMinecraft().getResourcePackRepository().getRepositoryEntries());
        Collections.reverse(packs); // the top pack's file wins
        for (ResourcePackRepositoryEntry e : packs) {
            scan(e.getResourcePack(), files);
        }
        if (files.isEmpty()) {
            return;
        }
        Map<String, List<String>> newer = McplusPackWrap.newerBlockNames();
        Map<String, TextureAtlasSprite> loaded = new HashMap<String, TextureAtlasSprite>();
        List<Rule> rules = new ArrayList<Rule>();
        for (Map.Entry<String, byte[]> f : files.entrySet()) {
            try {
                Rule r = parse(f.getKey(), f.getValue(), rm, sprites, newer, loaded);
                if (r != null) {
                    rules.add(r);
                }
            } catch (Exception e) {
                Minecraft.getMinecraft().getLogAgent().logWarning("Connected textures: " + f.getKey() + " skipped: " + e);
            }
        }
        Collections.sort(rules, (a, b) -> a.weight != b.weight ? Integer.compare(b.weight, a.weight) : a.file.compareTo(b.file));
        for (TextureAtlasSprite s : loaded.values()) {
            stitcher.addSprite(s);
        }
        Rule[][] blocks = new Rule[4096][];
        for (Rule r : rules) {
            for (String t : r.matchTiles) {
                TextureAtlasSprite s = sprites.get(t);
                if (s != null) {
                    s.mcplusRules = added(s.mcplusRules, r);
                }
            }
            if (r.matchTiles.isEmpty()) {
                for (int b : r.blocks) {
                    blocks[b >>> 16] = added(blocks[b >>> 16], r);
                }
            }
        }
        byBlock = blocks;
        count = rules.size();
        on = count > 0;
        if (on) {
            Minecraft.getMinecraft().getLogAgent().logInfo("Connected textures: " + count + " rules, " + loaded.size() + " pictures");
        }
    }

    static void clear(Map<String, TextureAtlasSprite> sprites) {
        on = false;
        byBlock = null;
        count = 0;
        SKINS.clear();
        for (TextureAtlasSprite s : sprites.values()) {
            s.mcplusRules = null;
        }
    }

    private static Rule[] added(Rule[] a, Rule r) {
        if (a != null && a[a.length - 1] == r) {
            return a;
        }
        Rule[] n = a == null ? new Rule[1] : Arrays.copyOf(a, a.length + 1);
        n[n.length - 1] = r;
        return n;
    }

    /** The rule files (path under assets/minecraft/) of a pack that aren't in a pack above it. */
    private static void scan(ResourcePack pack, Map<String, byte[]> out) {
        ResourcePack p = pack instanceof McplusPackWrap ? ((McplusPackWrap) pack).raw : pack;
        if (!(p instanceof AbstractResourcePack)) {
            return;
        }
        File f = ((AbstractResourcePack) p).resourcePackFile;
        try {
            if (f.isDirectory()) {
                for (String root : ROOTS) {
                    walk(new File(f, ASSETS + root + "ctm"), root + "ctm/", out);
                }
            } else if (f.isFile()) {
                try (ZipFile z = new ZipFile(f)) {
                    for (Enumeration<? extends ZipEntry> en = z.entries(); en.hasMoreElements();) {
                        ZipEntry e = en.nextElement();
                        String n = e.getName();
                        if (n.endsWith(".properties") && n.startsWith(ASSETS) && !out.containsKey(n.substring(ASSETS.length()))) {
                            String path = n.substring(ASSETS.length());
                            if (path.startsWith(ROOTS[0] + "ctm/") || path.startsWith(ROOTS[1] + "ctm/")) {
                                try (InputStream in = z.getInputStream(e)) {
                                    out.put(path, IOUtils.toByteArray(in));
                                }
                            }
                        }
                    }
                }
            }
        } catch (IOException e) {
            Minecraft.getMinecraft().getLogAgent().logWarning("Connected textures: can't read " + f.getName() + ": " + e);
        }
    }

    private static void walk(File dir, String path, Map<String, byte[]> out) throws IOException {
        File[] l = dir.listFiles();
        if (l == null) {
            return;
        }
        for (File f : l) {
            if (f.isDirectory()) {
                walk(f, path + f.getName() + "/", out);
            } else if (f.getName().endsWith(".properties") && !out.containsKey(path + f.getName())) {
                out.put(path + f.getName(), Files.readAllBytes(f.toPath()));
            }
        }
    }

    static Properties properties(byte[] data) throws IOException {
        Properties p = new Properties();
        p.load(new InputStreamReader(new ByteArrayInputStream(data), "UTF-8"));
        return p;
    }

    private static Rule parse(String file, byte[] data, ResourceManager rm, Map<String, TextureAtlasSprite> sprites, Map<String, List<String>> newer,
        Map<String, TextureAtlasSprite> loaded) throws IOException {
        Properties p = properties(data);
        Rule r = new Rule();
        r.file = file;
        String method = p.getProperty("method", "ctm").trim().toLowerCase();
        boolean compact = method.equals("ctm_compact");
        int need = 1;
        switch (method) {
            case "ctm":
            case "glass":
                need = 47;
                break;
            case "ctm_compact":
                need = 5;
                break;
            case "horizontal":
            case "bookshelf":
                r.method = HORIZONTAL;
                need = 4;
                break;
            case "vertical":
                r.method = VERTICAL;
                need = 4;
                break;
            case "horizontal+vertical":
            case "h+v":
                r.method = H_THEN_V;
                need = 7;
                break;
            case "vertical+horizontal":
            case "v+h":
                r.method = V_THEN_H;
                need = 7;
                break;
            case "top":
            case "sandstone":
                r.method = TOP;
                break;
            case "random":
                r.method = RANDOM;
                break;
            case "repeat":
            case "pattern":
                r.method = REPEAT;
                r.width = Integer.parseInt(p.getProperty("width", "0").trim());
                r.height = Integer.parseInt(p.getProperty("height", "0").trim());
                if (r.width < 1 || r.height < 1 || r.width > 1024 || r.height > 1024) {
                    throw new IOException("bad width or height");
                }
                need = r.width * r.height;
                break;
            case "fixed":
                r.method = FIXED;
                break;
            default:
                throw new IOException("method " + method + " is not supported"); // the overlay ones need a second layer
        }

        // what it is for
        for (String t : words(p.getProperty("matchTiles"))) {
            r.matchTiles.addAll(tileNames(t, sprites, newer));
        }
        List<Integer> blocks = new ArrayList<Integer>();
        for (String t : words(p.getProperty("matchBlocks"))) {
            if (!McplusBlockNames.parse(t, blocks)) {
                r.matchTiles.addAll(tileNames(t.replaceFirst(":[^:]*=.*", ""), sprites, newer)); // a newer block's name: its picture is mostly called the same
            }
        }
        String name = file.substring(file.lastIndexOf('/') + 1, file.length() - 11);
        if (blocks.isEmpty() && p.getProperty("matchTiles") == null && p.getProperty("matchBlocks") == null) {
            if (name.matches("block\\d+")) {
                McplusBlockNames.parse(name.substring(5), blocks);
            } else {
                r.matchTiles.addAll(tileNames(name, sprites, newer));
                if (r.matchTiles.isEmpty()) {
                    McplusBlockNames.parse(name, blocks);
                }
            }
        }
        if (r.matchTiles.isEmpty() && blocks.isEmpty()) {
            return null; // for something 1.6.4 doesn't have
        }
        r.blocks = new int[blocks.size()];
        for (int i = 0; i < r.blocks.length; i++) {
            r.blocks[i] = blocks.get(i);
        }

        // when
        if (p.getProperty("metadata") != null) {
            r.metadata = 0;
            for (int m : numbers(p.getProperty("metadata"))) {
                r.metadata |= m < 16 ? 1 << m : 0;
            }
        }
        if (p.getProperty("faces") != null) {
            r.faces = 0;
            for (String f : words(p.getProperty("faces").toLowerCase())) {
                r.faces |= f.equals("bottom") || f.equals("down") ? 1 : f.equals("top") || f.equals("up") ? 2 : f.equals("north") ? 4 : f.equals("south") ? 8
                    : f.equals("west") ? 16 : f.equals("east") ? 32 : f.equals("sides") ? 60 : f.equals("all") ? 63 : 0;
            }
        }
        if (p.getProperty("biomes") != null) {
            String b = p.getProperty("biomes").trim();
            r.notBiomes = b.startsWith("!");
            r.biomes = biomes(b);
        }
        int[] range = heights(p);
        r.minY = range[0];
        r.maxY = range[1];
        r.weight = Integer.parseInt(p.getProperty("weight", "0").trim());
        r.innerSeams = Boolean.parseBoolean(p.getProperty("innerSeams", "false").trim());
        r.linked = Boolean.parseBoolean(p.getProperty("linked", "false").trim());
        String sym = p.getProperty("symmetry", "none").trim().toLowerCase();
        r.symmetry = sym.equals("opposite") ? 2 : sym.equals("all") ? 6 : 1;
        String con = p.getProperty("connect", r.matchTiles.isEmpty() ? "block" : "tile").trim().toLowerCase();
        r.connect = con.equals("tile") ? BY_TILE : con.equals("material") ? BY_MATERIAL : BY_BLOCK;

        // its pictures
        List<String> names = new ArrayList<String>();
        String tiles = p.getProperty("tiles");
        for (String t : words(tiles == null && need > 1 ? "0-" + (need - 1) : tiles)) {
            if (t.matches("\\d+-\\d+")) {
                for (int i : numbers(t)) {
                    names.add(String.valueOf(i));
                }
            } else {
                names.add(t);
            }
        }
        if (names.isEmpty() || names.size() < need) {
            throw new IOException("needs " + need + " tiles, has " + names.size());
        }
        String dir = file.substring(0, file.lastIndexOf('/') + 1);
        r.tiles = new TextureAtlasSprite[r.method == RANDOM ? names.size() : need];
        for (int i = 0; i < r.tiles.length; i++) {
            String n = names.get(i);
            r.tiles[i] = n.equals("<default>") || n.equals("<skip>") ? null : sprite(dir, n, rm, sprites, loaded);
        }
        if (compact) {
            r.tiles = expand(r.tiles, file, loaded);
        }
        if (r.method == RANDOM && p.getProperty("weights") != null) {
            int[] w = numbers(p.getProperty("weights"));
            r.weights = new int[r.tiles.length];
            int sum = 0, all = 0;
            for (int v : w) {
                all += v;
            }
            for (int i = 0; i < r.weights.length; i++) {
                r.weights[i] = sum += i < w.length ? w[i] : Math.max(1, all / Math.max(1, w.length));
            }
            if (sum <= 0) {
                r.weights = null;
            }
        }
        return r;
    }

    /** min and max height, inclusive. */
    private static int[] heights(Properties p) {
        int lo = Integer.MIN_VALUE, hi = Integer.MAX_VALUE;
        if (p.getProperty("minHeight") != null) {
            lo = Integer.parseInt(p.getProperty("minHeight").trim());
        }
        if (p.getProperty("maxHeight") != null) {
            hi = Integer.parseInt(p.getProperty("maxHeight").trim());
        }
        if (p.getProperty("heights") != null) {
            int[] n = numbers(p.getProperty("heights"));
            if (n.length > 0) {
                Arrays.sort(n);
                lo = n[0];
                hi = n[n.length - 1];
            }
        }
        return new int[] {lo, hi};
    }

    private static Set<String> biomes(String s) {
        Set<String> out = new HashSet<String>();
        for (String w : words(s.replace("!", ""))) {
            out.add(plain(w));
        }
        return out;
    }

    private static String plain(String biome) {
        return biome.toLowerCase().replaceAll("[ _+]", "").replace("minecraft:", "").replace("mountains", "extremehills");
    }

    private static List<String> words(String s) {
        List<String> out = new ArrayList<String>();
        if (s != null) {
            for (String w : s.trim().split("[\\s,]+")) {
                if (!w.isEmpty()) {
                    out.add(w);
                }
            }
        }
        return out;
    }

    /** "1 3-5" as 1, 3, 4, 5. */
    static int[] numbers(String s) {
        List<Integer> l = new ArrayList<Integer>();
        for (String w : words(s)) {
            int dash = w.indexOf('-', 1);
            int a = Integer.parseInt(dash < 0 ? w : w.substring(0, dash)), b = dash < 0 ? a : Integer.parseInt(w.substring(dash + 1));
            for (int i = a; i <= b && l.size() < 65536; i++) {
                l.add(i);
            }
        }
        int[] out = new int[l.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = l.get(i);
        }
        return out;
    }

    /** 1.6.4's block pictures meant by a name from any version ("glass", "textures/blocks/glass.png", "minecraft:block/oak_planks"). */
    private static List<String> tileNames(String t, Map<String, TextureAtlasSprite> sprites, Map<String, List<String>> newer) {
        String n = t.substring(t.lastIndexOf('/') + 1);
        n = n.substring(n.lastIndexOf(':') + 1);
        if (n.endsWith(".png")) {
            n = n.substring(0, n.length() - 4);
        }
        List<String> out = new ArrayList<String>();
        if (t.contains("ctm/")) {
            return out;
        }
        if (sprites.containsKey(n)) {
            out.add(n);
        } else if (newer.containsKey(n)) {
            for (String o : newer.get(n)) {
                if (sprites.containsKey(o)) {
                    out.add(o);
                }
            }
        }
        return out;
    }

    private static TextureAtlasSprite sprite(String dir, String t, ResourceManager rm, Map<String, TextureAtlasSprite> sprites, Map<String, TextureAtlasSprite> loaded) throws IOException {
        String n = t.endsWith(".png") ? t.substring(0, t.length() - 4) : t;
        n = n.replace("minecraft:", "");
        if (n.startsWith("./")) {
            n = dir + n.substring(2);
        } else if (n.startsWith("~/")) {
            n = dir.substring(0, dir.indexOf('/') + 1) + n.substring(2);
        } else if (n.startsWith(ASSETS)) {
            n = n.substring(ASSETS.length());
        } else if (!n.startsWith("textures/") && !n.startsWith(ROOTS[0]) && !n.startsWith(ROOTS[1])) {
            n = n.startsWith("blocks/") || n.startsWith("block/") ? "textures/" + n : dir + n;
        }
        if (n.startsWith("textures/blocks/") && sprites.containsKey(n.substring(16))) {
            return sprites.get(n.substring(16));
        }
        TextureAtlasSprite s = loaded.get(n);
        if (s == null) {
            s = new TextureAtlasSprite("mcplusctm/" + n);
            try {
                s.loadSprite(rm.getResource(new ResourceLocation("minecraft", n + ".png")));
            } catch (RuntimeException e) {
                throw new IOException(n + ".png: " + e.getMessage());
            }
            loaded.put(n, s);
        }
        return s;
    }

    /**
     * ctm_compact's five pictures (alone, joined all round, two joined along one line, only corners missing) cut into
     * quarters and put together as the full 47, so drawing needs only the one method.
     */
    private static TextureAtlasSprite[] expand(TextureAtlasSprite[] five, String file, Map<String, TextureAtlasSprite> loaded) throws IOException {
        int[][] px = new int[5][];
        int w = 0;
        for (int i = 0; i < 5; i++) {
            if (five[i] == null || five[i].framesTextureData.isEmpty()) {
                throw new IOException("ctm_compact needs five pictures");
            }
            px[i] = five[i].getFrameTextureData(0);
            w = i == 0 ? five[i].getIconWidth() : w;
            if (five[i].getIconWidth() != w || five[i].getIconHeight() != w) {
                throw new IOException("ctm_compact pictures of different sizes");
            }
        }
        // which of 2 and 3 is joined sideways: at its left edge it looks like the borderless one
        int off2 = 0, off3 = 0;
        for (int y = w / 4; y < w - w / 4; y++) {
            off2 += px[2][y * w] != px[1][y * w] ? 1 : 0;
            off3 += px[3][y * w] != px[1][y * w] ? 1 : 0;
        }
        int across = off2 <= off3 ? 2 : 3;
        TextureAtlasSprite[] out = new TextureAtlasSprite[47];
        for (int i = 0; i < 47; i++) {
            int m = TEMPLATE[i];
            int[] q = new int[w * w];
            for (int y = 0; y < w; y++) {
                for (int x = 0; x < w; x++) {
                    boolean left = x < w / 2, top = y < w / 2;
                    boolean side = (m & (left ? L : R)) != 0, end = (m & (top ? U : D)) != 0;
                    boolean corner = (m & (left ? top ? UL : DL : top ? UR : DR)) != 0;
                    q[y * w + x] = px[side && end ? corner ? 1 : 4 : side ? across : end ? 5 - across : 0][y * w + x];
                }
            }
            String n = file + "#" + i;
            TextureAtlasSprite s = new TextureAtlasSprite("mcplusctm/" + n);
            s.setIconWidth(w);
            s.setIconHeight(w);
            s.setFramesTextureData(new ArrayList<Object>(Collections.singletonList(q)));
            loaded.put(n, s);
            out[i] = s;
        }
        return out;
    }

    // ---- random mob skins

    private static final class Skin {
        ResourceLocation[] skins;
        int[] weights;
        Set<String> biomes;
        boolean notBiomes;
        int minY, maxY;
    }

    /** For each skin asked about: its choices (none: empty). Main thread only; emptied when packs change. */
    private static final Map<ResourceLocation, List<Skin>> SKINS = new HashMap<ResourceLocation, List<Skin>>();

    /** The skin for this mob: one of the pack's others for it, always the same one for the same mob. */
    static ResourceLocation skin(Entity e, ResourceLocation own) {
        if (own == null || !McplusOptions.connectedTextures || !(e instanceof EntityLiving) || !own.getResourcePath().startsWith("textures/entity/")) {
            return own;
        }
        List<Skin> l = SKINS.get(own);
        if (l == null) {
            l = skins(own.getResourcePath().substring(16));
            SKINS.put(own, l);
        }
        for (Skin s : l) {
            if (e.posY < s.minY || e.posY > s.maxY) {
                continue;
            }
            if (s.biomes != null && s.biomes.contains(plain(e.worldObj.getBiomeGenForCoords(MathHelper.floor_double(e.posX), MathHelper.floor_double(e.posZ)).biomeName)) == s.notBiomes) {
                continue;
            }
            int n = hash(e.entityId, 0, 0, 0);
            if (s.weights == null) {
                n %= s.skins.length;
            } else {
                n %= s.weights[s.weights.length - 1];
                int i = 0;
                while (n >= s.weights[i]) {
                    i++;
                }
                n = i;
            }
            return s.skins[n] == null ? own : s.skins[n];
        }
        return own;
    }

    private static List<Skin> skins(String path) {
        List<Skin> out = new ArrayList<Skin>();
        ResourceManager rm = Minecraft.getMinecraft().getResourceManager();
        String base = path.substring(0, path.length() - 4);
        for (String root : new String[] {"optifine/random/entity/", "optifine/mob/", "mcpatcher/mob/"}) {
            try (InputStream in = rm.getResource(new ResourceLocation("minecraft", root + base + ".properties")).getInputStream()) {
                Properties p = properties(IOUtils.toByteArray(in));
                for (int i = 1; i < 1000; i++) {
                    String list = p.getProperty("skins." + i, p.getProperty("textures." + i));
                    if (list == null) {
                        break;
                    }
                    Skin s = new Skin();
                    int[] n = numbers(list);
                    s.skins = new ResourceLocation[n.length];
                    for (int k = 0; k < n.length; k++) {
                        s.skins[k] = n[k] <= 1 ? null : new ResourceLocation("minecraft", root + base + n[k] + ".png");
                    }
                    if (p.getProperty("weights." + i) != null) {
                        int[] w = numbers(p.getProperty("weights." + i));
                        int sum = 0;
                        s.weights = new int[n.length];
                        for (int k = 0; k < n.length; k++) {
                            s.weights[k] = sum += k < w.length ? w[k] : 1;
                        }
                        s.weights = sum > 0 ? s.weights : null;
                    }
                    String b = p.getProperty("biomes." + i);
                    if (b != null) {
                        s.notBiomes = b.trim().startsWith("!");
                        s.biomes = biomes(b);
                    }
                    Properties h = new Properties();
                    for (String k : new String[] {"minHeight", "maxHeight", "heights"}) {
                        if (p.getProperty(k + "." + i) != null) {
                            h.setProperty(k, p.getProperty(k + "." + i));
                        }
                    }
                    int[] range = heights(h);
                    s.minY = range[0];
                    s.maxY = range[1];
                    if (s.skins.length > 0) {
                        out.add(s);
                    }
                }
                return out;
            } catch (Exception e) {
                // no rules here: numbered files alone
            }
            List<ResourceLocation> found = new ArrayList<ResourceLocation>();
            found.add(null);
            for (int i = 2; i < 1000; i++) {
                ResourceLocation r = new ResourceLocation("minecraft", root + base + i + ".png");
                try (InputStream in = rm.getResource(r).getInputStream()) {
                    found.add(r);
                } catch (IOException e) {
                    break;
                }
            }
            if (found.size() > 1) {
                Skin s = new Skin();
                s.skins = found.toArray(new ResourceLocation[0]);
                s.minY = Integer.MIN_VALUE;
                s.maxY = Integer.MAX_VALUE;
                out.add(s);
                return out;
            }
        }
        return out;
    }
}
