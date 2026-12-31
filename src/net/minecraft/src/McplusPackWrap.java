package net.minecraft.src;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;
import org.apache.commons.io.IOUtils;

/**
 * mcplus: wraps a resource pack so 1.6.4 can use packs made for other versions, without changing the pack's files.
 * Asked for a 1.6.4 file, it looks for it where the pack's own version keeps it:
 * - old texture packs (before 1.6: pack.txt, mob/, gui/, textures/blocks/ or terrain.png and gui/items.png tiles),
 * - 1.13 and newer packs (textures/block/oak_planks.png style names),
 * using rp_map.txt (made by comparing Mojang's own pictures between versions). Newer entity skins that grew to
 * square (64x64) are cut back to the top half when 1.6.4 expects 64x32, strips with no animation file get one, and
 * old .txt animations are turned into .mcmeta. Pack descriptions in the newer JSON text format are flattened.
 */
public class McplusPackWrap implements ResourcePack, Closeable {
    static final int NATIVE = 0;
    static final int MODERN = 1;
    static final int LEGACY = 2;

    private static Map<String, List<String>> mapOld;
    private static Map<String, Integer> mapTerrain;
    private static Map<String, Integer> mapItems;
    private static Map<String, List<String>> mapNew;
    /** Bumped on every resource reload, so files edited in a folder pack are looked up again. */
    static int generation;

    final AbstractResourcePack raw;
    final int kind;
    final int format;
    private final Map<String, Object> cache = new HashMap<String, Object>();
    private int cacheGen = -1;
    private BufferedImage terrain;
    private boolean[] terrainFiller;
    private boolean[] itemsFiller;
    private BufferedImage items;
    private static final Object NONE = new Object();
    /** In the player's own pack list: leaves out menu and HUD pictures when the player wants the game's own. */
    boolean listed;

    private boolean hidden(String path) {
        return this.listed && !McplusOptions.packInterface && (path.startsWith("textures/gui/") || path.startsWith("textures/font/") || path.startsWith("font/"));
    }

    /** Whether the pack itself has this file under this very name. */
    boolean mcplusHas(String path) {
        return this.raw.hasResourceName("assets/minecraft/" + path);
    }

    /** Where a 1.6.4 file comes from in the pack. */
    private static final class Src {
        final String name; // raw file name in the pack (null for made-up files)
        final int mode; // 0 as is, 1 terrain tile, 2 items tile, 3 top half, 4 .txt animation, 5 made-up animation, 6 water, 7 put together here
        final int tile;
        byte[] made;

        Src(String name, int mode, int tile) {
            this.name = name;
            this.mode = mode;
            this.tile = tile;
        }
    }

    public McplusPackWrap(AbstractResourcePack raw) {
        this.raw = raw;
        int fmt = 1;
        int k;
        if (raw.hasResourceName("pack.mcmeta")) {
            try {
                JsonObject o = readJson(raw.getInputStreamByName("pack.mcmeta"));
                if (o.has("pack") && o.getAsJsonObject("pack").has("pack_format")) {
                    fmt = o.getAsJsonObject("pack").get("pack_format").getAsInt();
                }
            } catch (Exception e) {
                // keep 1
            }
            boolean flat = raw.hasResourceName("assets/minecraft/textures/block/stone.png") || raw.hasResourceName("assets/minecraft/textures/block/dirt.png");
            boolean old = raw.hasResourceName("assets/minecraft/textures/blocks/stone.png") || raw.hasResourceName("assets/minecraft/textures/blocks/dirt.png");
            k = fmt >= 4 && !old || flat && !old ? MODERN : NATIVE;
        } else {
            k = LEGACY;
        }
        this.kind = k;
        this.format = fmt;
        loadMaps();
    }

    /** A short note for the pack list ("" for packs made for 1.6-1.12). */
    public String formatNote() {
        if (this.kind == LEGACY) {
            return "Old texture pack, translated";
        }
        if (this.kind == MODERN) {
            return "Newer pack, translated";
        }
        return "";
    }

    private static synchronized void loadMaps() {
        if (mapOld != null) {
            return;
        }
        Map<String, List<String>> o = new HashMap<String, List<String>>();
        Map<String, Integer> t = new HashMap<String, Integer>();
        Map<String, Integer> it = new HashMap<String, Integer>();
        Map<String, List<String>> n = new HashMap<String, List<String>>();
        InputStream in = McplusPackWrap.class.getResourceAsStream("/mcplus/rp_map.txt");
        if (in != null) {
            try (BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"))) {
                String line;
                while ((line = r.readLine()) != null) {
                    String[] p = line.split(" ");
                    if (p.length != 3 || line.startsWith("#")) {
                        continue;
                    }
                    if (p[0].equals("L")) {
                        add(o, p[1], p[2]);
                    } else if (p[0].equals("M")) {
                        add(n, p[1], p[2]);
                    } else if (p[0].equals("T")) {
                        t.put(p[1], Integer.parseInt(p[2]));
                    } else if (p[0].equals("I")) {
                        it.put(p[1], Integer.parseInt(p[2]));
                    }
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
        mapTerrain = t;
        mapItems = it;
        mapNew = n;
        mapOld = o;
    }

    /** 1.13+ names of block pictures, each with 1.6.4's names for it. */
    static Map<String, List<String>> newerBlockNames() {
        loadMaps();
        Map<String, List<String>> out = new HashMap<String, List<String>>();
        for (Map.Entry<String, List<String>> e : mapNew.entrySet()) {
            if (e.getKey().startsWith("textures/blocks/") && e.getKey().endsWith(".png")) {
                for (String v : e.getValue()) {
                    if (v.endsWith(".png")) {
                        add(out, v.substring(v.lastIndexOf('/') + 1, v.length() - 4), e.getKey().substring(16, e.getKey().length() - 4));
                    }
                }
            }
        }
        return out;
    }

    private static void add(Map<String, List<String>> m, String k, String v) {
        List<String> l = m.get(k);
        if (l == null) {
            l = new ArrayList<String>(1);
            m.put(k, l);
        }
        if (!l.contains(v)) {
            l.add(v);
        }
    }

    private static JsonObject readJson(InputStream in) throws IOException {
        try {
            return new JsonParser().parse(new BufferedReader(new InputStreamReader(in, "UTF-8"))).getAsJsonObject();
        } finally {
            IOUtils.closeQuietly(in);
        }
    }

    // ---- lookup ----

    private Src find(String path) {
        if (this.cacheGen != generation) {
            this.cache.clear();
            this.cacheGen = generation;
        }
        Object c = this.cache.get(path);
        if (c == null) {
            c = this.resolve(path);
            this.cache.put(path, c == null ? NONE : c);
        }
        return c == NONE ? null : (Src) c;
    }

    private Src resolve(String path) {
        String direct = "assets/minecraft/" + path;
        if (path.endsWith(".mcmeta")) {
            if (this.raw.hasResourceName(direct)) {
                return new Src(direct, 0, 0);
            }
            return this.resolveMeta(path.substring(0, path.length() - 7));
        }
        if (this.kind == MODERN || this.kind == NATIVE && this.format > 1 && !this.raw.hasResourceName(direct)) {
            Src s = this.changed(path);
            if (s != null) {
                return s;
            }
        }
        if (this.raw.hasResourceName(direct)) {
            return this.checked(path, direct);
        }
        String newer = newerSound(path);
        if (newer != null && this.raw.hasResourceName(newer)) {
            return new Src(newer, 0, 0); // 1.7+ packs: sounds/ instead of sound/, records and music moved in
        }
        if (this.kind == MODERN && (path.equals("textures/blocks/water_still.png") || path.equals("textures/blocks/water_flow.png"))) {
            // newer packs keep water grey (the game colours it by biome) under block/: coloured blue here (mode 6)
            String name = "assets/minecraft/textures/block/" + path.substring("textures/blocks/".length());
            String coloured = name.replace(".png", "_notint.png"); // some packs (Golden Days) include water already coloured
            if (this.raw.hasResourceName(coloured)) {
                return new Src(coloured, 0, 0);
            }
            if (this.raw.hasResourceName(name)) {
                return new Src(name, 6, 0);
            }
        }
        if (this.kind == MODERN) {
            List<String> l = mapNew.get(path);
            if (l != null) {
                for (String s : l) {
                    String name = "assets/minecraft/" + s;
                    if (this.raw.hasResourceName(name)) {
                        return this.checked(path, name);
                    }
                }
            }
        } else if (this.kind == LEGACY) {
            List<String> l = mapOld.get(path);
            if (l != null) {
                for (String s : l) {
                    if (this.raw.hasResourceName(s)) {
                        return this.checked(path, s);
                    }
                }
            }
            Integer t = mapTerrain.get(path);
            if (t != null && this.raw.hasResourceName("terrain.png") && !this.filler(true, t) && this.plausible(path, true, t)) {
                return new Src("terrain.png", 1, t);
            }
            Integer i = mapItems.get(path);
            if (i != null && this.raw.hasResourceName("gui/items.png") && !this.filler(false, i) && this.plausible(path, false, i)) {
                return new Src("gui/items.png", 2, i);
            }
        }
        return null;
    }

    /** Pictures laid out differently or renamed since (mobs, chests, beds, redstone, paintings...), as the converter makes them. */
    private Src changed(String path) {
        if (!path.startsWith("textures/") || !path.endsWith(".png")) {
            return null;
        }
        String bare = path.substring(9, path.length() - 4);
        try (InputStream in = McplusPackWrap.class.getResourceAsStream("/assets/minecraft/" + path)) {
            if (in == null) {
                return null;
            }
            boolean leaves = bare.startsWith("blocks/leaves_") && bare.endsWith("_opaque") && !this.mcplusHas(path);
            BufferedImage im;
            if (leaves) {
                ResourceLocation whole = new ResourceLocation(path.replace("_opaque", ""));
                im = this.resourceExists(whole) ? McplusModernPack.opaque(McplusModernPack.read(this.getInputStream(whole))) : null;
            } else {
                im = McplusModernPack.made(this, bare, McplusModernPack.sheeted(bare) ? ImageIO.read(in) : null);
            }
            if (im != null) {
                ByteArrayOutputStream b = new ByteArrayOutputStream();
                ImageIO.write(im, "png", b);
                Src s = new Src(null, 7, im.getHeight() > im.getWidth() ? 1 : 0);
                s.made = b.toByteArray();
                return s;
            }
        } catch (Exception e) {
            // a picture of an unexpected shape: as if it weren't there
        }
        String later = McplusModernPack.later(this, bare);
        return later == null ? null : this.checked(path, later);
    }

    /** Entity skins from newer packs (64x64) cut back to 64x32 where 1.6.4 expects that. */
    private Src checked(String path, String name) {
        if (path.startsWith("textures/entity/") && path.endsWith(".png")) {
            int[] mine = this.size(name);
            int[] vanilla = vanillaSize(path);
            if (mine != null && vanilla != null && vanilla[0] == vanilla[1] * 2 && mine[0] == mine[1]) {
                return new Src(name, 3, 0);
            }
            if (mine != null && vanilla != null && vanilla[0] == vanilla[1] && mine[0] == mine[1] * 2) { // zombies were 64x32 once: room below
                try {
                    BufferedImage was = ImageIO.read(this.raw.getInputStreamByName(name)), im = new BufferedImage(mine[0], mine[0], BufferedImage.TYPE_INT_ARGB);
                    im.setRGB(0, 0, mine[0], mine[1], was.getRGB(0, 0, mine[0], mine[1], null, 0, mine[0]), 0, mine[0]);
                    ByteArrayOutputStream b = new ByteArrayOutputStream();
                    ImageIO.write(im, "png", b);
                    Src s = new Src(null, 7, 0);
                    s.made = b.toByteArray();
                    return s;
                } catch (IOException e) {
                    return null;
                }
            }
        }
        return new Src(name, 0, 0);
    }

    private Src resolveMeta(String png) {
        Src p = this.find(png);
        if (p != null && p.mode == 7 && p.tile == 1) {
            return new Src(null, 5, 0); // compass, clock
        }
        if (p == null || p.name == null) {
            return null;
        }
        if (p.mode == 0 || p.mode == 6) {
            if (this.raw.hasResourceName(p.name + ".mcmeta")) {
                return new Src(p.name + ".mcmeta", 0, 0);
            }
            String txt = p.name.substring(0, p.name.length() - 4) + ".txt";
            if (this.kind == LEGACY && this.raw.hasResourceName(txt)) {
                return new Src(txt, 4, 0);
            }
            if (png.startsWith("textures/blocks/") || png.startsWith("textures/items/")) {
                int[] s = this.size(p.name);
                if (s != null && s[1] > s[0] && s[1] % s[0] == 0) {
                    return new Src(null, 5, 0);
                }
            }
        }
        return null;
    }

    // ---- sounds ----

    /** Where a 1.7+ pack keeps a 1.6.4 sound file, or null when it isn't one. */
    static String newerSound(String path) {
        if (path.startsWith("sound/")) {
            return "assets/minecraft/sounds/" + path.substring(6);
        }
        if (path.startsWith("records/")) {
            return "assets/minecraft/sounds/" + path;
        }
        if (path.startsWith("music/")) {
            return "assets/minecraft/sounds/music/game/" + path.substring(6);
        }
        return null;
    }

    /**
     * The sound files in this pack as 1.6.4 asks for them ("sound/step/grass5.ogg", "records/13.ogg",
     * "music/calm1.ogg", "sounds/music/game/nether/nether1.ogg"), so sounds a pack adds can be played too.
     */
    List<String> soundFiles() {
        List<String> out = new ArrayList<String>();
        List<String> names = new ArrayList<String>();
        try {
            java.io.File f = this.raw.resourcePackFile;
            if (f.isDirectory()) {
                listFolder(new java.io.File(f, "assets/minecraft/sound"), "assets/minecraft/sound/", names);
                listFolder(new java.io.File(f, "assets/minecraft/sounds"), "assets/minecraft/sounds/", names);
            } else {
                java.util.zip.ZipFile z = new java.util.zip.ZipFile(f);
                try {
                    java.util.Enumeration<? extends java.util.zip.ZipEntry> en = z.entries();
                    while (en.hasMoreElements()) {
                        names.add(en.nextElement().getName());
                    }
                } finally {
                    z.close();
                }
            }
        } catch (IOException e) {
            return out;
        }
        for (String n : names) {
            if (!n.endsWith(".ogg") && !n.endsWith(".wav")) {
                continue;
            }
            if (n.startsWith("assets/minecraft/sound/")) {
                out.add(n.substring("assets/minecraft/".length()));
            } else if (n.startsWith("assets/minecraft/sounds/")) {
                String r = n.substring("assets/minecraft/sounds/".length());
                if (r.startsWith("records/")) {
                    out.add(r);
                } else if (r.startsWith("music/game/nether/") || r.startsWith("music/game/end/")) {
                    out.add("sounds/" + r);
                } else if (r.startsWith("music/game/") && r.indexOf('/', 11) < 0) {
                    out.add("music/" + r.substring(11));
                } else if (!r.startsWith("music/")) {
                    out.add("sound/" + r);
                }
            }
        }
        return out;
    }

    private static void listFolder(java.io.File dir, String prefix, List<String> out) {
        java.io.File[] fs = dir.listFiles();
        if (fs == null) {
            return;
        }
        for (java.io.File f : fs) {
            if (f.isDirectory()) {
                listFolder(f, prefix + f.getName() + "/", out);
            } else {
                out.add(prefix + f.getName());
            }
        }
    }

    /** The pack's sounds.json (1.7+), or null. */
    JsonObject soundsJson() {
        try {
            if (this.raw.hasResourceName("assets/minecraft/sounds.json")) {
                return readJson(this.raw.getInputStreamByName("assets/minecraft/sounds.json"));
            }
        } catch (Exception e) {
            // a broken file: ignore it
        }
        return null;
    }

    // ---- ResourcePack ----

    /** A file at the top of the pack (pack.png); null if it has none. */
    InputStream mcplusRaw(String name) throws IOException {
        return this.raw.hasResourceName(name) ? this.raw.getInputStreamByName(name) : null;
    }

    /** A file of the pack by its own path (no renaming); null if it has none. */
    InputStream mcplusRaw(ResourceLocation loc) throws IOException {
        String n = "assets/" + loc.getResourceDomain() + "/" + loc.getResourcePath();
        return this.raw.hasResourceName(n) ? this.raw.getInputStreamByName(n) : null;
    }

    @Override
    public InputStream getInputStream(ResourceLocation loc) throws IOException {
        if (!"minecraft".equals(loc.getResourceDomain())) {
            return this.raw.getInputStream(loc);
        }
        Src s = this.hidden(loc.getResourcePath()) ? null : this.find(loc.getResourcePath());
        if (s == null) {
            throw new FileNotFoundException(loc.toString());
        }
        switch (s.mode) {
            case 1:
            case 2:
                return png(tile(s.mode == 1 ? this.sheet(true) : this.sheet(false), s.tile));
            case 3: {
                BufferedImage im = McplusModernPack.read(this.raw.getInputStreamByName(s.name));
                return png(im.getSubimage(0, 0, im.getWidth(), im.getHeight() / 2));
            }
            case 4:
                return text(animationFromTxt(this.raw.getInputStreamByName(s.name)));
            case 5:
                return text("{\"animation\":{}}");
            case 7:
                return new ByteArrayInputStream(s.made);
            case 6:
                return png(water(McplusModernPack.read(this.raw.getInputStreamByName(s.name))));
            default:
                if (this.kind == MODERN && s.name.endsWith(".png")) {
                    // newer packs' greyscale pictures (stone, grass): Java brightens grey as it reads it, so they're
                    // turned into ordinary colour pictures first (McplusModernPack.flat)
                    byte[] b = IOUtils.toByteArray(this.raw.getInputStreamByName(s.name));
                    if (b.length > 25 && (b[25] == 0 || b[25] == 4 || McplusModernPack.oneClear(b) >= 0)) {
                        return png(McplusModernPack.read(new java.io.ByteArrayInputStream(b)));
                    }
                    return new java.io.ByteArrayInputStream(b);
                }
                return this.raw.getInputStreamByName(s.name);
        }
    }

    @Override
    public boolean resourceExists(ResourceLocation loc) {
        if (!"minecraft".equals(loc.getResourceDomain())) {
            return this.raw.resourceExists(loc);
        }
        return !this.hidden(loc.getResourcePath()) && this.find(loc.getResourcePath()) != null;
    }

    @Override
    public Set getResourceDomains() {
        Set s = new HashSet(this.raw.getResourceDomains());
        s.add("minecraft");
        return s;
    }

    @Override
    public MetadataSection getPackMetadata(MetadataSerializer ser, String section) throws IOException {
        JsonObject o;
        if (this.raw.hasResourceName("pack.mcmeta")) {
            o = readJson(this.raw.getInputStreamByName("pack.mcmeta"));
            if (o.has("pack") && o.get("pack").isJsonObject()) {
                JsonObject p = o.getAsJsonObject("pack");
                JsonElement d = p.get("description");
                if (d != null && !(d.isJsonPrimitive() && d.getAsJsonPrimitive().isString())) {
                    p.addProperty("description", flatten(d));
                }
                if (!p.has("pack_format")) {
                    p.addProperty("pack_format", 1);
                }
            }
        } else {
            String desc = "Old texture pack";
            if (this.raw.hasResourceName("pack.txt")) {
                try (InputStream in = this.raw.getInputStreamByName("pack.txt")) {
                    desc = new String(IOUtils.toByteArray(in), "UTF-8").replace("\r", "").trim();
                } catch (Exception e) {
                    // keep the default
                }
            }
            o = new JsonObject();
            JsonObject p = new JsonObject();
            p.addProperty("pack_format", 1);
            p.addProperty("description", desc.isEmpty() ? " " : desc);
            o.add("pack", p);
        }
        return ser.parseMetadataSection(section, o);
    }

    /**
     * Newer water: grey, coloured by the biome in game (plains: 3F76E4). 1.6.4 colours water only in swamps, so the
     * blue goes into the picture. A pack whose water is already coloured keeps it.
     */
    static BufferedImage water(BufferedImage im) {
        float[] a = look(im);
        if (a[1] > 0.15F) {
            return im;
        }
        BufferedImage o = new BufferedImage(im.getWidth(), im.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < im.getHeight(); y++) {
            for (int x = 0; x < im.getWidth(); x++) {
                int c = im.getRGB(x, y);
                int r = (c >> 16 & 255) * 0x3F / 255, g = (c >> 8 & 255) * 0x76 / 255, b = (c & 255) * 0xE4 / 255;
                o.setRGB(x, y, c & 0xFF000000 | r << 16 | g << 8 | b);
            }
        }
        return o;
    }

    /** A JSON text component as plain text with its colours (§ codes). */
    static String flatten(JsonElement e) {
        StringBuilder b = new StringBuilder();
        flatten(e, b);
        String s = b.toString();
        return s.isEmpty() ? " " : s;
    }

    private static void flatten(JsonElement e, StringBuilder b) {
        if (e == null || e.isJsonNull()) {
            return;
        }
        if (e.isJsonPrimitive()) {
            b.append(e.getAsString());
        } else if (e.isJsonArray()) {
            for (JsonElement x : (JsonArray) e) {
                flatten(x, b);
            }
        } else if (e.isJsonObject()) {
            JsonObject o = e.getAsJsonObject();
            if (o.has("color")) {
                String c = colour(o.get("color").getAsString());
                if (c != null) {
                    b.append('§').append(c);
                }
            }
            if (o.has("bold") && o.get("bold").getAsBoolean()) {
                b.append("§l");
            }
            if (o.has("italic") && o.get("italic").getAsBoolean()) {
                b.append("§o");
            }
            if (o.has("text")) {
                b.append(o.get("text").getAsString());
            } else if (o.has("translate")) {
                b.append(o.get("translate").getAsString());
            }
            if (o.has("extra")) {
                flatten(o.get("extra"), b);
            }
            if (o.has("color") || o.has("bold") || o.has("italic")) {
                b.append("§r");
            }
        }
    }

    private static String colour(String name) {
        String[] names = {"black", "dark_blue", "dark_green", "dark_aqua", "dark_red", "dark_purple", "gold", "gray", "dark_gray", "blue", "green",
            "aqua", "red", "light_purple", "yellow", "white"};
        for (int i = 0; i < names.length; i++) {
            if (names[i].equals(name)) {
                return Integer.toHexString(i);
            }
        }
        return null;
    }

    @Override
    public BufferedImage getPackImage() throws IOException {
        return this.raw.getPackImage();
    }

    @Override
    public String getPackName() {
        return this.raw.getPackName();
    }

    @Override
    public void close() throws IOException {
        this.terrain = null;
        this.items = null;
        this.terrainFiller = null;
        this.itemsFiller = null;
        this.plausibleCache.clear();
        if (this.raw instanceof Closeable) {
            ((Closeable) this.raw).close();
        }
    }

    // ---- pictures ----

    private BufferedImage sheet(boolean blocks) throws IOException {
        if (blocks) {
            if (this.terrain == null) {
                this.terrain = ImageIO.read(this.raw.getInputStreamByName("terrain.png"));
            }
            return this.terrain;
        }
        if (this.items == null) {
            this.items = ImageIO.read(this.raw.getInputStreamByName("gui/items.png"));
        }
        return this.items;
    }

    /**
     * Old sheets fill unused slots with a placeholder (Beta: plain purple squares) or leave them
     * empty. A slot that is fully transparent, or whose picture repeats in 4+ slots, counts as
     * missing, so the vanilla texture is used for blocks and items the pack predates.
     */
    private boolean filler(boolean blocks, int i) {
        boolean[] f = blocks ? this.terrainFiller : this.itemsFiller;
        if (f == null) {
            f = new boolean[256];
            try {
                BufferedImage sheet = this.sheet(blocks);
                int[] hash = new int[256];
                boolean[] clear = new boolean[256];
                java.util.Map<Integer, Integer> count = new java.util.HashMap<Integer, Integer>();
                for (int k = 0; k < 256; k++) {
                    BufferedImage t = tile(sheet, k);
                    int[] px = t.getRGB(0, 0, t.getWidth(), t.getHeight(), null, 0, t.getWidth());
                    boolean c = true;
                    for (int x : px) {
                        if ((x >>> 24) != 0) {
                            c = false;
                            break;
                        }
                    }
                    clear[k] = c;
                    hash[k] = java.util.Arrays.hashCode(px);
                    Integer n = count.get(hash[k]);
                    count.put(hash[k], n == null ? 1 : n + 1);
                }
                for (int k = 0; k < 256; k++) {
                    f[k] = clear[k] || count.get(hash[k]) >= 4;
                }
                if (blocks && !greenish(tile(sheet, 25))) {
                    // before 1.3 chests were blocks: slots 25 and 41 hold chest pieces, not the emerald block and beacon
                    f[25] = true;
                    f[41] = true;
                }
                if (blocks) {
                    BufferedImage bush = tile(sheet, 55);
                    if (bush.getRGB(0, 0) >>> 24 != 0) { // Alpha: sides of iron, gold and diamond blocks where stone bricks, grass and bushes went
                        for (int k : new int[] {38, 39, 40, 54, 55, 56}) {
                            f[k] = true;
                        }
                    }
                }
            } catch (Exception e) {
                // unreadable sheet: nothing counts as filler
            }
            if (blocks) {
                this.terrainFiller = f;
            } else {
                this.itemsFiller = f;
            }
        }
        return i >= 0 && i < 256 && f[i];
    }

    private final Map<String, Boolean> plausibleCache = new HashMap<String, Boolean>();

    /**
     * Old sheets reused slots between versions (Alpha's jungle-leaf slots hold other pictures). A tile
     * counts only if it could be the vanilla texture it stands in for: cut-out vs solid the same way,
     * tinted grey textures still grey or green, coloured ones not a wholly different colour.
     */
    private synchronized boolean plausible(String path, boolean blocks, int i) {
        Boolean known = this.plausibleCache.get(path);
        if (known != null) {
            return known;
        }
        boolean ok = true;
        try (InputStream in = McplusPackWrap.class.getResourceAsStream("/assets/minecraft/" + path)) {
            if (in != null) {
                BufferedImage v = ImageIO.read(in);
                BufferedImage t = tile(this.sheet(blocks), i);
                float[] a = look(v.getSubimage(0, 0, v.getWidth(), Math.min(v.getHeight(), v.getWidth()))); // first frame
                float[] b = look(t);
                String n = path.substring(path.lastIndexOf('/') + 1);
                boolean tinted = n.startsWith("grass_top") || n.startsWith("grass_side_overlay") || n.startsWith("tallgrass")
                    || n.startsWith("fern") || n.startsWith("leaves_") || n.startsWith("vine") || n.startsWith("waterlily");
                if (a[3] > 0.1F && b[3] == 0.0F || a[3] == 0.0F && b[3] > 0.4F) {
                    ok = false; // a cut-out where vanilla is solid, or the other way round
                } else if (tinted && a[1] < 0.15F) {
                    ok = b[1] < 0.2F || b[0] >= 50.0F && b[0] <= 170.0F; // grey or green
                } else if (a[1] > 0.25F && b[1] > 0.25F) {
                    float d = Math.abs(a[0] - b[0]);
                    ok = Math.min(d, 360.0F - d) <= 90.0F;
                }
            }
        } catch (Exception e) {
            // keep the tile
        }
        this.plausibleCache.put(path, ok);
        return ok;
    }

    /** Hue (degrees), saturation, brightness of the average colour, and the share of see-through pixels. */
    private static float[] look(BufferedImage im) {
        long r = 0, g = 0, b = 0;
        int n = 0;
        int clear = 0;
        for (int y = 0; y < im.getHeight(); y++) {
            for (int x = 0; x < im.getWidth(); x++) {
                int c = im.getRGB(x, y);
                if ((c >>> 24) > 16) {
                    r += c >> 16 & 255;
                    g += c >> 8 & 255;
                    b += c & 255;
                    n++;
                } else {
                    clear++;
                }
            }
        }
        float[] hsb = java.awt.Color.RGBtoHSB(n == 0 ? 0 : (int) (r / n), n == 0 ? 0 : (int) (g / n), n == 0 ? 0 : (int) (b / n), null);
        return new float[] {hsb[0] * 360.0F, hsb[1], hsb[2], clear / (float) (im.getWidth() * im.getHeight())};
    }

    /** Mostly green on average (an emerald block, not a wooden chest top). */
    private static boolean greenish(BufferedImage t) {
        long r = 0, g = 0, b = 0;
        int n = 0;
        for (int y = 0; y < t.getHeight(); y++) {
            for (int x = 0; x < t.getWidth(); x++) {
                int c = t.getRGB(x, y);
                if ((c >>> 24) > 0) {
                    r += c >> 16 & 255;
                    g += c >> 8 & 255;
                    b += c & 255;
                    n++;
                }
            }
        }
        return n > 0 && g > r && g > b;
    }

    private static BufferedImage tile(BufferedImage sheet, int i) {
        int s = Math.max(1, sheet.getWidth() / 16);
        return sheet.getSubimage(i % 16 * s, i / 16 * s, s, s);
    }

    private static InputStream png(BufferedImage im) throws IOException {
        BufferedImage copy = new BufferedImage(im.getWidth(), im.getHeight(), BufferedImage.TYPE_INT_ARGB);
        copy.getGraphics().drawImage(im, 0, 0, null);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(copy, "png", out);
        return new ByteArrayInputStream(out.toByteArray());
    }

    private static InputStream text(String s) throws IOException {
        return new ByteArrayInputStream(s.getBytes("UTF-8"));
    }

    /** Width and height from a PNG's header, without decoding it. */
    private int[] size(String name) {
        try (InputStream in = this.raw.getInputStreamByName(name)) {
            return pngSize(in);
        } catch (Exception e) {
            return null;
        }
    }

    private static final Map<String, int[]> vanillaSizes = new HashMap<String, int[]>();

    private static int[] vanillaSize(String path) {
        synchronized (vanillaSizes) {
            if (vanillaSizes.containsKey(path)) {
                return vanillaSizes.get(path);
            }
            int[] s = null;
            try (InputStream in = McplusPackWrap.class.getResourceAsStream("/assets/minecraft/" + path)) {
                if (in != null) {
                    s = pngSize(in);
                }
            } catch (Exception e) {
                // unknown
            }
            vanillaSizes.put(path, s);
            return s;
        }
    }

    static int[] pngSize(InputStream in) throws IOException {
        byte[] h = new byte[24];
        int n = 0;
        while (n < 24) {
            int r = in.read(h, n, 24 - n);
            if (r < 0) {
                return null;
            }
            n += r;
        }
        if ((h[1] & 255) != 'P' || (h[2] & 255) != 'N' || (h[3] & 255) != 'G') {
            return null;
        }
        int w = (h[16] & 255) << 24 | (h[17] & 255) << 16 | (h[18] & 255) << 8 | h[19] & 255;
        int ht = (h[20] & 255) << 24 | (h[21] & 255) << 16 | (h[22] & 255) << 8 | h[23] & 255;
        return new int[]{w, ht};
    }

    /** 1.5's animation text ("0*2,1,2" or one entry per line) as a 1.6 .mcmeta. */
    static String animationFromTxt(InputStream in) throws IOException {
        String s;
        try {
            s = new String(IOUtils.toByteArray(in), "UTF-8");
        } finally {
            IOUtils.closeQuietly(in);
        }
        JsonArray frames = new JsonArray();
        for (String part : s.split("[,\\s]+")) {
            part = part.trim();
            if (part.isEmpty()) {
                continue;
            }
            try {
                int star = part.indexOf('*');
                if (star < 0) {
                    frames.add(new com.google.gson.JsonPrimitive(Integer.parseInt(part)));
                } else {
                    JsonObject f = new JsonObject();
                    f.addProperty("index", Integer.parseInt(part.substring(0, star)));
                    f.addProperty("time", Math.max(1, Integer.parseInt(part.substring(star + 1))));
                    frames.add(f);
                }
            } catch (NumberFormatException e) {
                // skip junk
            }
        }
        JsonObject anim = new JsonObject();
        if (frames.size() > 0) {
            anim.add("frames", frames);
        }
        JsonObject o = new JsonObject();
        o.add("animation", anim);
        return o.toString();
    }
}
