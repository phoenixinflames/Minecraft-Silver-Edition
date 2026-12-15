package net.minecraft.src;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.JarURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.jar.JarFile;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import javax.imageio.ImageIO;
import com.google.gson.JsonObject;
import org.apache.commons.io.IOUtils;

/**
 * mcplus: "Modern Textures", a plain 1.6.4 resource pack made from a newer Minecraft's own textures. The built pack
 * ships in resources/mcplus/modern_textures.zip and is copied to resourcepacks at the first start (left off: switch it on in Resource Packs).
 * To remake it: run once with -Dmcplus.modernfrom=<newer client jar or vanilla pack zip>, then copy the result over.
 * <p>
 * Building: every texture 1.6.4 has (the list comes from 1.6.4's own jar) is asked of the newer files through
 * McplusPackWrap (which knows the renames); one is kept only when it still fits 1.6.4: blocks and items square or
 * animation strips, everything else the same shape with the same see-through areas (so a mob or menu picture laid
 * out differently since is left to 1.6.4's own). Blocks newer than 1.6.4 are never asked for, so they're left out.
 */
final class McplusModernPack {
    static final String NAME = "Modern Textures.zip";
    private McplusModernPack() {}

    /** Renamed or moved since the rename table (made from 1.13): 1.6.4 path, newer path; "^" keeps the top half. */
    private static final String[][] LATER = {
        {"blocks/tallgrass", "block/short_grass"},
        {"blocks/stone_slab_side", "block/smooth_stone_slab_side"},
        {"blocks/stone_slab_top", "block/smooth_stone"},
        {"items/dye_powder_green", "item/green_dye"},
        {"items/dye_powder_red", "item/red_dye"},
        {"items/dye_powder_yellow", "item/yellow_dye"},
        {"items/sign", "item/oak_sign"},
        {"items/name_tag", "item/name_tag"},
        {"items/potion_overlay", "item/potion_overlay"},
        {"items/empty_armor_slot_helmet", "gui/sprites/container/slot/helmet"},
        {"items/empty_armor_slot_chestplate", "gui/sprites/container/slot/chestplate"},
        {"items/empty_armor_slot_leggings", "gui/sprites/container/slot/leggings"},
        {"items/empty_armor_slot_boots", "gui/sprites/container/slot/boots"},
        {"entity/arrow", "entity/projectiles/arrow"},
        {"entity/steve", "entity/player/wide/steve^"},
        {"models/armor/cloth_layer_1", "entity/equipment/humanoid/leather"},
        {"models/armor/cloth_layer_1_overlay", "entity/equipment/humanoid/leather_overlay"},
        {"models/armor/cloth_layer_2", "entity/equipment/humanoid_leggings/leather"},
        {"models/armor/cloth_layer_2_overlay", "entity/equipment/humanoid_leggings/leather_overlay"},
        {"models/armor/chain_layer_1", "entity/equipment/humanoid/chainmail"},
        {"models/armor/chain_layer_2", "entity/equipment/humanoid_leggings/chainmail"},
        {"models/armor/iron_layer_1", "entity/equipment/humanoid/iron"},
        {"models/armor/iron_layer_2", "entity/equipment/humanoid_leggings/iron"},
        {"models/armor/gold_layer_1", "entity/equipment/humanoid/gold"},
        {"models/armor/gold_layer_2", "entity/equipment/humanoid_leggings/gold"},
        {"models/armor/diamond_layer_1", "entity/equipment/humanoid/diamond"},
        {"models/armor/diamond_layer_2", "entity/equipment/humanoid_leggings/diamond"},
    };

    /** Left as 1.6.4's: chests were re-laid-out in 1.15 in the same shape, so they'd be drawn scrambled. */
    private static boolean skipped(String path) {
        return path.startsWith("textures/gui/title/") || path.startsWith("textures/entity/chest/");
    }

    /** A newer file by its path under textures/, or null. */
    private static BufferedImage newer(McplusPackWrap modern, String path) {
        boolean top = path.endsWith("^");
        ResourceLocation loc = new ResourceLocation("textures/" + (top ? path.substring(0, path.length() - 1) : path) + ".png");
        try (InputStream in = modern.mcplusRaw(loc)) {
            BufferedImage im = in == null ? null : flat(ImageIO.read(in));
            return im == null || !top ? im : im.getSubimage(0, 0, im.getWidth(), im.getHeight() / 2);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Newer textures are often greyscale PNGs (stone, grass), whose grey Java takes as linear light and brightens on
     * getRGB; 1.6.4 would show them washed out. Grey (and grey+alpha) images are copied value for value instead.
     */
    static BufferedImage flat(BufferedImage im) {
        if (im == null || im.getColorModel().getColorSpace().getType() != java.awt.color.ColorSpace.TYPE_GRAY) {
            return im;
        }
        java.awt.image.Raster r = im.getRaster();
        int bands = r.getNumBands(), max = (1 << im.getColorModel().getComponentSize(0)) - 1;
        BufferedImage o = new BufferedImage(im.getWidth(), im.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < o.getHeight(); y++) {
            for (int x = 0; x < o.getWidth(); x++) {
                int v = r.getSample(x, y, 0) * 255 / max;
                int a = bands > 1 ? r.getSample(x, y, 1) * 255 / max : 255;
                o.setRGB(x, y, a << 24 | v << 16 | v << 8 | v);
            }
        }
        return o;
    }

    private static byte[] png(BufferedImage im) throws IOException {
        java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
        ImageIO.write(im, "png", b);
        return b.toByteArray();
    }

    /** Frames kept as separate files since 1.13 (compass_00...), one under another as 1.6.4 wants; null if none. */
    private static BufferedImage strip(McplusPackWrap modern, String name) {
        List<BufferedImage> frames = new ArrayList<BufferedImage>();
        for (int i = 0; ; i++) {
            BufferedImage f = newer(modern, String.format("item/%s_%02d", name, i));
            if (f == null) {
                break;
            }
            frames.add(f);
        }
        if (frames.isEmpty()) {
            return null;
        }
        int w = frames.get(0).getWidth();
        BufferedImage s = new BufferedImage(w, w * frames.size(), BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i < frames.size(); i++) {
            s.getGraphics().drawImage(frames.get(i), 0, i * w, w, w, null);
        }
        return s;
    }

    /** Fast graphics' leaves: the see-through gaps filled with 1.6.4's dark grey. */
    private static BufferedImage opaque(BufferedImage leaves) {
        BufferedImage o = new BufferedImage(leaves.getWidth(), leaves.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < o.getHeight(); y++) {
            for (int x = 0; x < o.getWidth(); x++) {
                int c = leaves.getRGB(x, y);
                o.setRGB(x, y, (c >>> 24) < 128 ? 0xFF2C2C2C : c | 0xFF000000);
            }
        }
        return o;
    }

    /** What the last build kept and left out (for the self-test). */
    static int kept, misshapen, missing;

    private static volatile boolean ready;

    /** First start (main thread, once the pack list exists): put the pack that ships with the game in resourcepacks. */
    static void startup(Minecraft mc) {
        File out = new File(mc.getResourcePackRepository().getDirResourcepacks(), NAME);
        String from = System.getProperty("mcplus.modernfrom"); // remake it from a newer client jar or vanilla pack
        if (from != null) {
            try {
                build(new File(from), out);
                System.out.println("[mcplus] Modern Textures: kept " + kept + ", other shape " + misshapen + ", not there " + missing);
                ready = true;
            } catch (Exception e) {
                System.out.println("[mcplus] Modern Textures not made: " + e);
            }
            return;
        }
        if (McplusOptions.modernPackBuilt || out.exists()) {
            McplusOptions.modernPackBuilt = true;
            return;
        }
        try (InputStream in = McplusModernPack.class.getResourceAsStream("/mcplus/modern_textures.zip")) {
            if (in == null) {
                return;
            }
            out.getParentFile().mkdirs();
            try (OutputStream o = new FileOutputStream(out)) {
                IOUtils.copy(in, o);
            }
            McplusOptions.modernPackBuilt = true; // left off: players switch it on in Resource Packs
        } catch (IOException e) {
            System.out.println("[mcplus] Modern Textures not copied: " + e);
        }
    }

    /** Each frame (main thread): once built, the pack goes on top of the stack, while no world is open. */
    static void tick(Minecraft mc) {
        if (!ready || mc.theWorld != null || mc.currentScreen instanceof GuiMcplusResourcePacks) {
            return;
        }
        ready = false;
        McplusOptions.modernPackBuilt = true;
        ResourcePackRepository repo = mc.getResourcePackRepository();
        repo.updateRepositoryEntriesAll();
        List<Object> stack = new ArrayList<Object>(repo.getRepositoryEntries());
        for (Object o : repo.getRepositoryEntriesAll()) {
            if (((ResourcePackRepositoryEntry) o).getResourcePackName().equals(NAME)) {
                stack.add(o);
            }
        }
        repo.mcplusSetEntries(stack, mc.gameSettings);
        mc.refreshResources();
    }

    /** Builds the pack from a newer client jar or a vanilla resource pack zip. */
    static void build(File source, File out) throws Exception {
        InputStream icon = McplusModernPack.class.getResourceAsStream("/mcplus/modern_textures.png");
        build(source, out, "Newer Minecraft's textures, made for 1.6.4", icon == null ? null : IOUtils.toByteArray(icon), false);
    }

    /** Builds a 1.6.4 pack from a newer pack: its description and icon (PNG bytes, or null for the source's). */
    static void build(File source, File out, String description, byte[] icon, boolean sounds) throws Exception {
        kept = misshapen = missing = 0;
        McplusPackWrap modern = new McplusPackWrap(new FileResourcePack(source));
        File tmp = new File(out.getPath() + ".part");
        java.util.Map<String, URL> old = oldFiles();
        try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(tmp))) {
            JsonObject pack = new JsonObject();
            pack.addProperty("pack_format", 1);
            pack.addProperty("description", description);
            JsonObject top = new JsonObject();
            top.add("pack", pack);
            put(z, "pack.mcmeta", top.toString().getBytes("UTF-8"));
            if (icon == null) {
                try (InputStream in = modern.mcplusRaw("pack.png")) {
                    icon = in == null ? null : IOUtils.toByteArray(in);
                }
            }
            if (icon != null) {
                put(z, "pack.png", icon);
            }
            for (String name : old.keySet()) {
                if (!name.startsWith("assets/minecraft/textures/") || !name.endsWith(".png") || name.startsWith("assets/minecraft/textures/gui/title/")) {
                    continue;
                }
                String path = name.substring("assets/minecraft/".length());
                if (skipped(path)) {
                    continue;
                }
                String bare = path.substring("textures/".length(), path.length() - 4);
                ResourceLocation loc = new ResourceLocation(path);
                byte[] png = null;
                BufferedImage now = null, was;
                boolean ownMeta = false; // a picture made here: 1.6.4's own .mcmeta goes with it
                try {
                    was = ImageIO.read(old.get(name).openStream());
                    for (String[] l : LATER) {
                        if (l[0].equals(bare)) {
                            now = newer(modern, l[1]);
                        }
                    }
                    if (bare.equals("items/compass") || bare.equals("items/clock")) {
                        now = strip(modern, bare.substring(6));
                        ownMeta = true;
                    } else if (bare.startsWith("blocks/leaves_") && bare.endsWith("_opaque")) {
                        try (InputStream in = modern.getInputStream(new ResourceLocation(path.replace("_opaque", "")))) {
                            now = opaque(flat(ImageIO.read(in)));
                        }
                    }
                    if (now != null) {
                        png = png(now);
                    } else if (modern.resourceExists(loc)) {
                        try (InputStream in = modern.getInputStream(loc)) {
                            now = flat(ImageIO.read(in));
                            png = png(now);
                        }
                    }
                } catch (Exception e) {
                    now = null;
                    was = null;
                }
                if (now == null) {
                    missing++;
                    continue;
                }
                if (now == null || was == null || !fits(path, was, now)) {
                    misshapen++;
                    continue;
                }
                put(z, name, png);
                kept++;
                ResourceLocation meta = new ResourceLocation(path + ".mcmeta");
                if (ownMeta && old.containsKey(name + ".mcmeta")) {
                    try (InputStream in = old.get(name + ".mcmeta").openStream()) {
                        put(z, name + ".mcmeta", IOUtils.toByteArray(in));
                    }
                } else if (!ownMeta && modern.resourceExists(meta)) {
                    try (InputStream in = modern.getInputStream(meta)) {
                        put(z, name + ".mcmeta", IOUtils.toByteArray(in));
                    }
                }
            }
            if (sounds) {
                sounds(modern, z);
            }
        } finally {
            modern.close();
        }
        out.delete();
        if (!tmp.renameTo(out)) {
            throw new IOException("couldn't save " + out);
        }
    }

    /** 1.6.4 sound names and the newer name for the same sound, where no rule below finds it. */
    private static final String[][] EVENTS = {
        {"random.chestopen", "block.chest.open"}, {"random.chestclosed", "block.chest.close"},
        {"damage.hit", "entity.player.hurt"}, {"damage.fallbig", "entity.player.big_fall"}, {"damage.fallsmall", "entity.player.small_fall"},
        {"random.door_open", "block.wooden_door.open"}, {"random.door_close", "block.wooden_door.close"},
        {"random.glass", "block.glass.break"}, {"random.bow", "entity.arrow.shoot"}, {"random.bowhit", "entity.arrow.hit"},
        {"random.explode", "entity.generic.explode"}, {"random.click", "block.stone_button.click_on"},
        {"random.pop", "entity.item.pickup"}, {"random.fuse", "entity.tnt.primed"}, {"random.fizz", "block.fire.extinguish"},
        {"random.eat", "entity.generic.eat"}, {"random.burp", "entity.player.burp"}, {"random.drink", "entity.generic.drink"},
        {"random.orb", "entity.experience_orb.pickup"}, {"random.levelup", "entity.player.levelup"}, {"random.break", "entity.item.break"},
        {"random.anvil_land", "block.anvil.land"}, {"random.anvil_use", "block.anvil.use"}, {"random.anvil_break", "block.anvil.destroy"},
        {"liquid.splash", "entity.generic.splash"}, {"liquid.swim", "entity.generic.swim"}, {"liquid.water", "block.water.ambient"},
        {"liquid.lava", "block.lava.ambient"}, {"liquid.lavapop", "block.lava.pop"},
        {"ambient.weather.rain", "weather.rain"}, {"ambient.weather.thunder", "entity.lightning_bolt.thunder"},
        {"fire.fire", "block.fire.ambient"}, {"fire.ignite", "item.flintandsteel.use"},
        {"tile.piston.out", "block.piston.extend"}, {"tile.piston.in", "block.piston.contract"},
    };

    /** The newer sound name for a 1.6.4 one ("dig.grass" -> "block.grass.break"), or null. */
    private static String newerEvent(String old) {
        for (String[] e : EVENTS) {
            if (e[0].equals(old)) {
                return e[1];
            }
        }
        String[] p = old.split("\\.");
        if (p.length == 2 && (p[0].equals("dig") || p[0].equals("step"))) {
            String m = p[1].equals("cloth") ? "wool" : p[1];
            return "block." + m + (p[0].equals("dig") ? ".break" : ".step");
        }
        if (p.length == 3 && p[0].equals("mob")) {
            String what = p[2].equals("say") ? "ambient" : p[2];
            return "entity." + p[1] + "." + what;
        }
        return null;
    }

    /** Sounds read last build (for the self-test). */
    static int soundsKept;

    /**
     * The pack's sound files under 1.6.4's names (step/grass1.ogg replaces 1.6.4's own), and a sounds.json giving
     * 1.6.4's events the pack's sounds where newer versions renamed them (chests, getting hurt).
     */
    private static void sounds(McplusPackWrap modern, ZipOutputStream z) throws IOException {
        soundsKept = 0;
        for (String f : modern.soundFiles()) {
            try (InputStream in = modern.getInputStream(new ResourceLocation(f))) {
                String to = McplusPackWrap.newerSound(f); // kept the newer way (sounds/...), which the game reads back as f
                put(z, to != null ? to : "assets/minecraft/" + f, IOUtils.toByteArray(in));
                soundsKept++;
            } catch (IOException e) {
                // not there after all
            }
        }
        JsonObject js = modern.soundsJson();
        if (js == null) {
            return;
        }
        // 1.6.4's sound names, and the files it can play: its own and the ones copied above
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.sndManager == null) {
            return;
        }
        SoundPool pool = mc.sndManager.mcplusSounds();
        java.util.Set<String> copied = new java.util.HashSet<String>(modern.soundFiles());
        JsonObject out = new JsonObject();
        for (String old : new java.util.TreeSet<String>(pool.mcplusEvents())) {
            String newer = newerEvent(old);
            if (newer == null || !js.has(newer)) {
                continue;
            }
            java.util.List<String> files = new java.util.ArrayList<String>();
            eventFiles(js, newer, files, 0);
            for (java.util.Iterator<String> it = files.iterator(); it.hasNext();) {
                String f = it.next();
                if (!copied.contains("sound/" + f + ".ogg") && !pool.mcplusHas(f + ".ogg")) {
                    it.remove(); // a newer version's sound this game doesn't have
                }
            }
            if (!files.isEmpty()) {
                JsonObject src = js.getAsJsonObject(newer);
                JsonObject ev = new JsonObject();
                ev.addProperty("replace", src.has("replace") && src.get("replace").getAsBoolean());
                com.google.gson.JsonArray a = new com.google.gson.JsonArray();
                for (String f : files) {
                    a.add(new com.google.gson.JsonPrimitive(f));
                }
                ev.add("sounds", a);
                out.add(old, ev);
            }
        }
        if (out.entrySet().size() > 0) {
            put(z, "assets/minecraft/sounds.json", out.toString().getBytes("UTF-8"));
        }
    }

    /** The sound files a newer event plays, following events that point at other events. */
    private static void eventFiles(JsonObject js, String event, java.util.List<String> out, int depth) {
        if (depth > 4 || !js.has(event) || !js.get(event).isJsonObject() || !js.getAsJsonObject(event).has("sounds")) {
            return;
        }
        for (com.google.gson.JsonElement s : js.getAsJsonObject(event).getAsJsonArray("sounds")) {
            if (s.isJsonPrimitive()) {
                out.add(s.getAsString());
            } else if (s.isJsonObject() && s.getAsJsonObject().has("name")) {
                JsonObject o = s.getAsJsonObject();
                if (o.has("type") && "event".equals(o.get("type").getAsString())) {
                    eventFiles(js, o.get("name").getAsString(), out, depth + 1);
                } else {
                    out.add(o.get("name").getAsString());
                }
            }
        }
    }

    private static void put(ZipOutputStream z, String name, byte[] b) throws IOException {
        z.putNextEntry(new ZipEntry(name));
        z.write(b);
        z.closeEntry();
    }

    /** 1.6.4's own textures (from its jar, or a folder of them), by name under the jar's root. */
    private static java.util.Map<String, URL> oldFiles() throws Exception {
        String probe = "assets/minecraft/textures/blocks/stone.png";
        URL u = DefaultResourcePack.class.getResource("/" + probe);
        if (u == null) {
            throw new IOException("1.6.4's textures not found");
        }
        java.util.Map<String, URL> m = new java.util.TreeMap<String, URL>();
        if ("jar".equals(u.getProtocol())) {
            JarURLConnection c = (JarURLConnection) u.openConnection();
            c.setUseCaches(false);
            String base = u.toString().substring(0, u.toString().length() - probe.length());
            try (JarFile j = new JarFile(new File(c.getJarFileURL().toURI()))) {
                for (Enumeration<? extends ZipEntry> en = j.entries(); en.hasMoreElements();) {
                    String n = en.nextElement().getName();
                    if (n.startsWith("assets/minecraft/textures/")) {
                        m.put(n, new URL(base + n));
                    }
                }
            }
        } else {
            File root = new File(u.toURI()).getParentFile().getParentFile().getParentFile().getParentFile().getParentFile();
            walk(root, new File(root, "assets/minecraft/textures"), m);
        }
        return m;
    }

    private static void walk(File root, File dir, java.util.Map<String, URL> m) throws Exception {
        File[] fs = dir.listFiles();
        if (fs == null) {
            return;
        }
        for (File f : fs) {
            if (f.isDirectory()) {
                walk(root, f, m);
            } else {
                m.put(root.toURI().relativize(f.toURI()).getPath(), f.toURI().toURL());
            }
        }
    }

    /** Whether a newer picture can stand in for 1.6.4's. */
    static boolean fits(String path, BufferedImage was, BufferedImage now) {
        int w = was.getWidth(), h = was.getHeight(), nw = now.getWidth(), nh = now.getHeight();
        if (path.startsWith("textures/blocks/") || path.startsWith("textures/items/")) {
            // squares or animation strips, at any size
            return h % w == 0 && nh % nw == 0 && (h == w || nh > nw); // a 1.6.4 strip (fire, compass) needs one
        }
        if ((long) w * nh != (long) h * nw) {
            return false; // another shape: laid out differently
        }
        // the same see-through areas (where the parts of a mob or menu sit), compared at 1.6.4's size
        int both = 0, either = 0;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                boolean a = (was.getRGB(x, y) >>> 24) > 16;
                boolean b = (now.getRGB(x * nw / w, y * nh / h) >>> 24) > 16;
                if (a && b) {
                    both++;
                }
                if (a || b) {
                    either++;
                }
            }
        }
        return either == 0 || both >= either * 0.85;
    }
}
