package net.minecraft.src;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

/**
 * mcplus: Downloadable Content. Packs made by others that we may not ship: each player downloads them from where
 * their makers publish them (Modrinth), checked against the checksum Modrinth gives, and they're translated into a
 * plain 1.6.4 resource pack on this computer (McplusModernPack.build). The download itself is deleted afterwards.
 * Built for more kinds later (skin packs).
 */
final class McplusDlc {
    enum State { NOT_INSTALLED, WORKING, INSTALLED, OUTDATED, FAILED }

    /** Raised when the translation gets better (sounds added: 2), so packs made before offer an update. */
    static final int CONVERTER = 7; // 7: mobs a pack doesn't draw stay 1.6.4's own, not recoloured; 3: the pack's whole sound list translated; 4: every mob, paintings, redstone; 5: particles, clean redstone; 6: magma cube, all of the old horse model

    static final class Entry {
        final String title;
        final String author;
        final String about;
        final String slug;
        /** The pack's file in resourcepacks. */
        final String file;
        /** Another entry it goes on top of (installed with it), or null. */
        final Entry needs;
        /** A PNG of its icon from the maker's own page (fetched when the menu opens, never shipped); null: the one on Modrinth. */
        final String icon;
        volatile State state = State.NOT_INSTALLED;
        volatile String status = "";
        volatile int percent = -1;

        Entry(String title, String author, String about, String slug, String file, Entry needs, String icon) {
            this.icon = icon;
            this.title = title;
            this.author = author;
            this.about = about;
            this.slug = slug;
            this.file = file;
            this.needs = needs;
        }

        /** Names its files in the cache (Silver Days shares Golden Days' slug). */
        String key() {
            return this == SILVER_DAYS ? "silver-days" : this.slug;
        }
    }

    /** As an entry's icon: its pictures come out of an old version of the game (slug), fetched from Mojang. */
    private static final String OLD_GAME = "";
    /** What an old version's pictures are taken from; the rest (menus, letters, particles, dyed leather...) has no place for what came later. */
    private static final java.util.regex.Pattern OLD_FILES = java.util.regex.Pattern.compile(
        "terrain\\.png|gui/items\\.png|mob/(cow|pig|sheep|sheep_fur|wolf.*|zombie|pigzombie)\\.png|item/cart\\.png|armor/(chain|diamond|gold|iron)_.\\.png|environment/rain\\.png|misc/foliagecolor\\.png|pack\\.png");
    private static final String GITHUB = "https://raw.githubusercontent.com/PoeticRainbow/golden-days/master/";
    static final List<Entry> ENTRIES = new ArrayList<Entry>();
    /** The game's own icon, for Silver Days. */
    private static final String SILVER_ICON = "/mcplus/icon_128.png";
    /** Made on the player's computer from Golden Days by PoeticRainbow (its pack.mcmeta says so). */
    private static final Entry SILVER_DAYS = add(new Entry("Silver Days", "Built in", "Lighter Golden Days",
        "golden-days", "Silver Days.zip", null, null));
    private static final Entry GOLDEN_DAYS = add(new Entry("Golden Days", "PoeticRainbow",
        "Beta textures", "golden-days", "Golden Days.zip", null, GITHUB + "golden-days-base/pack.png"));
    static {
        add(new Entry("Golden Days Alpha", "PoeticRainbow", "Alpha textures",
            "golden-days-alpha", "Golden Days Alpha.zip", GOLDEN_DAYS, GITHUB + "golden-days-alpha/pack.png"));
        add(new Entry("Beta 1.7.3 Textures", "Mojang", "The real thing, from the old game", "b1.7.3", "Beta 1.7.3 Textures.zip", null, OLD_GAME));
        add(new Entry("Alpha 1.2.6 Textures", "Mojang", "The real thing, from the old game", "a1.2.6", "Alpha 1.2.6 Textures.zip", null, OLD_GAME));
        // the console editions' packs, brought to newer versions by BrandonItaly
        console("Halloween Mash-up", "halloween-mash-up", "Console Edition's Halloween");
        console("Natural Texture Pack", "natural-texture-pack", "Softer, more lifelike blocks");
        console("Plastic Texture Pack", "plastic-texture-pack", "Bright toy bricks");
        console("Festive Mash-up", "festive-mash-up", "Console Edition's Christmas");
        console("Fantasy Texture Pack", "fantasy-texture-pack", "Castles and magic");
        console("City Texture Pack", "city-texture-pack", "Modern buildings");
        console("Greek Mythology Mash-up", "greek-mythology-mash-up", "Temples, heroes and gods");
        console("Candy Texture Pack", "candy-texture-pack", "A world made of sweets");
        console("Chinese Mythology Mash-up", "chinese-mythology-mash-up", "Legends of old China");
        console("Cartoon Texture Pack", "cartoon-texture-pack", "Bold lines and faces");
        console("Norse Mythology Mash-up", "norse-mythology-mash-up", "Vikings and their gods");
        console("Super Cute Texture Pack", "super-cute", "Pastels and smiles");
        console("Pattern Texture Pack", "pattern-texture-pack", "Patterns on everything");
        console("Steampunk Texture Pack", "steampunk-texture-pack", "Brass, cogs and pipes");
        console("Egyptian Mythology Mash-up", "egyptian-mythology-mash-up", "Pharaohs and pyramids");
    }

    private McplusDlc() {}

    private static void console(String title, String slug, String about) {
        add(new Entry(title, "BrandonItaly", about, slug, title + ".zip", null, null));
    }

    private static Entry add(Entry e) {
        ENTRIES.add(e);
        return e;
    }

    static File packFile(Minecraft mc, Entry e) {
        return new File(mc.getResourcePackRepository().getDirResourcepacks(), e.file);
    }

    /** Brings each entry's state up to date with the resourcepacks folder (unless it's busy). */
    static void refresh(Minecraft mc) {
        for (Entry e : ENTRIES) {
            if (e.state != State.WORKING && e.state != State.FAILED) {
                e.state = !packFile(mc, e).exists() ? State.NOT_INSTALLED : builtWith(mc, e) < CONVERTER ? State.OUTDATED : State.INSTALLED;
            }
        }
    }

    /** Whether an installed pack is switched on. */
    static boolean inUse(Minecraft mc, Entry e) {
        for (Object o : mc.getResourcePackRepository().getRepositoryEntries()) {
            if (((ResourcePackRepositoryEntry) o).getResourcePackName().equals(e.file)) {
                return true;
            }
        }
        return false;
    }

    // ---- Quick Settings: Beta

    /** Golden Days is to be switched on once it is here. */
    private static boolean wanted;

    /** Whether Golden Days is in the folder (used or not). */
    static boolean goldenDays(Minecraft mc) {
        return packFile(mc, GOLDEN_DAYS).exists();
    }

    static void getGoldenDays(Minecraft mc) {
        wanted = true;
        install(mc, GOLDEN_DAYS);
    }

    /** Golden Days on top of the packs in use for the Beta look, or taken out again if that look put it there. True if that changed something. */
    static boolean betaLook(Minecraft mc, boolean on) {
        wanted &= on;
        if (on ? inUse(mc, GOLDEN_DAYS) || !goldenDays(mc) : !McplusOptions.goldenDays) {
            return false;
        }
        ResourcePackRepository repo = mc.getResourcePackRepository();
        repo.updateRepositoryEntriesAll();
        List<Object> use = new ArrayList<Object>(repo.getRepositoryEntries());
        boolean changed = use.removeIf(o -> ((ResourcePackRepositoryEntry) o).getResourcePackName().equals(GOLDEN_DAYS.file));
        for (Object o : on ? repo.getRepositoryEntriesAll() : new ArrayList<Object>()) {
            if (((ResourcePackRepositoryEntry) o).getResourcePackName().equals(GOLDEN_DAYS.file)) {
                changed = use.add(o);
            }
        }
        McplusOptions.goldenDays = on && changed;
        repo.mcplusSetEntries(use, mc.gameSettings);
        return changed;
    }

    /** Which translation made the installed pack (0: before this was kept). */
    static int builtWith(Minecraft mc, Entry e) {
        try {
            return Integer.parseInt(new String(java.nio.file.Files.readAllBytes(verFile(mc, e).toPath()), "UTF-8").trim());
        } catch (Exception ex) {
            return 0;
        }
    }

    private static File verFile(Minecraft mc, Entry e) {
        return new File(mc.mcDataDir, "mcplus-cache/dlc/" + e.key() + ".ver");
    }

    /**
     * At launch, before the pack list is read: updates made while the old pack was in use (Windows can't replace an
     * open file) were saved beside it as "name.zip.new"; they take its place now.
     */
    static void swapPending(File dir) {
        File[] fs = dir.listFiles();
        if (fs == null) {
            return;
        }
        for (File f : fs) {
            if (f.getName().endsWith(".zip.new")) {
                File to = new File(dir, f.getName().substring(0, f.getName().length() - 4));
                if (!to.exists() || to.delete()) {
                    f.renameTo(to);
                }
            }
        }
    }

    /** Golden Days' files (under assets/minecraft/) Silver Days leaves to 1.6.4: End, chests, redstone lamp, some sounds. */
    private static final java.util.regex.Pattern SILVER_FILES = java.util.regex.Pattern.compile(
        "textures/(blocks/(end|redstone_lamp|dragon_egg)|items/ender_|environment/end_|entity/(chest/|end)).*"
        + "|sounds/(random/(chest|door|bow|explode|orb|levelup|pop)|goldendays/chest).*");
    private static final java.util.regex.Pattern SILVER_SOUNDS = java.util.regex.Pattern.compile(
        "random\\.(chest|door|bow|explode|orb|levelup|pop).*");

    /** Turns a pack made from Golden Days into Silver Days: without the parts named above and its XP bar, with our icon. */
    private static void silver(File gold, File to) throws Exception {
        try (java.util.zip.ZipFile in = new java.util.zip.ZipFile(gold);
            java.util.zip.ZipOutputStream out = new java.util.zip.ZipOutputStream(new FileOutputStream(to))) {
            for (java.util.zip.ZipEntry e : java.util.Collections.list(in.entries())) {
                String name = e.getName();
                String bare = name.startsWith("assets/minecraft/") ? name.substring(17) : name;
                if (e.isDirectory() || SILVER_FILES.matcher(bare).matches()) {
                    continue;
                }
                byte[] b = org.apache.commons.io.IOUtils.toByteArray(in.getInputStream(e));
                if (bare.equals("sounds.json")) {
                    JsonObject sounds = new JsonObject();
                    for (java.util.Map.Entry<String, com.google.gson.JsonElement> s : new JsonParser().parse(new String(b, "UTF-8")).getAsJsonObject().entrySet()) {
                        if (!SILVER_SOUNDS.matcher(s.getKey()).matches()) {
                            sounds.add(s.getKey(), s.getValue());
                        }
                    }
                    b = sounds.toString().getBytes("UTF-8");
                } else if (bare.equals("textures/gui/icons.png")) {
                    b = plainXpBar(b);
                } else if (name.equals("pack.png")) {
                    b = org.apache.commons.io.IOUtils.toByteArray(McplusDlc.class.getResourceAsStream(SILVER_ICON));
                } else if (name.equals("pack.mcmeta")) {
                    b = "{\"pack\":{\"pack_format\":1,\"description\":\"Made from Golden Days by PoeticRainbow\"}}".getBytes("UTF-8");
                }
                out.putNextEntry(new java.util.zip.ZipEntry(name));
                out.write(b);
                out.closeEntry();
            }
        }
    }

    /** The pack's icons.png with 1.6.4's XP bar (rows 64 to 73 of 256) in it. */
    private static byte[] plainXpBar(byte[] png) throws Exception {
        java.awt.image.BufferedImage pack = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(png));
        java.awt.image.BufferedImage plain;
        try (InputStream in = McplusDlc.class.getResourceAsStream("/assets/minecraft/textures/gui/icons.png")) {
            plain = javax.imageio.ImageIO.read(in);
        }
        int w = pack.getWidth(), h = pack.getHeight();
        java.awt.image.BufferedImage im = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int px = x * 256 / w, py = y * 256 / h;
                im.setRGB(x, y, py >= 64 && py < 74 && px < 182 ? plain.getRGB(px, py) : pack.getRGB(x, y));
            }
        }
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(im, "png", o);
        return o.toByteArray();
    }

    /** Built packs waiting to replace their old file (main thread). */
    private static final List<Entry> ready = new ArrayList<Entry>();

    /** Each tick: puts finished packs in place; one in use is let go of, replaced and loaded again at once. */
    static void tick(Minecraft mc) {
        Entry e;
        synchronized (ready) {
            if (ready.isEmpty()) {
                return;
            }
            e = ready.remove(0);
        }
        File out = packFile(mc, e);
        File next = new File(out.getPath() + ".new");
        ResourcePackRepository repo = mc.getResourcePackRepository();
        for (Object o : repo.getRepositoryEntriesAll()) {
            String name = ((ResourcePackRepositoryEntry) o).getResourcePackName();
            if (name.equals(e.file)) {
                ((ResourcePackRepositoryEntry) o).closeResourcePack(); // Windows won't replace an open file
            }
        }
        if ((!out.exists() || out.delete()) && next.renameTo(out)) {
            e.state = State.INSTALLED;
            e.status = "";
            if (e == GOLDEN_DAYS && wanted && betaLook(mc, true) || inUse(mc, e)) {
                wanted &= e != GOLDEN_DAYS;
                mc.refreshResources(); // the new textures and sounds straight away
            }
        } else {
            e.state = State.INSTALLED;
            e.status = "Updated: restart the game to finish"; // still held open somewhere: swapped at the next start
        }
    }

    /** When each pack in use was last loaded (its file's time), to notice one replaced on disk. */
    private static final java.util.Map<String, Long> loaded = new java.util.HashMap<String, Long>();

    /**
     * After the packs load: note their files' times, and close them. Everything is loaded by now; a pack opens
     * again by itself when something more is needed, so a file isn't held open for the whole game.
     */
    static void afterReload(Minecraft mc) {
        loaded.clear();
        for (Object o : mc.getResourcePackRepository().getRepositoryEntries()) {
            ResourcePackRepositoryEntry r = (ResourcePackRepositoryEntry) o;
            File f = new File(mc.getResourcePackRepository().getDirResourcepacks(), r.getResourcePackName());
            loaded.put(r.getResourcePackName(), f.lastModified());
            r.closeResourcePack();
        }
        for (Entry e : ENTRIES) { // packs in use that an older version made are made again by themselves
            if (!McplusAutoTest.ENABLED && e.state != State.FAILED && packFile(mc, e).exists() && builtWith(mc, e) < CONVERTER && inUse(mc, e)) {
                install(mc, e);
            }
        }
    }

    /** Whether a pack in use was replaced on disk since it was loaded. */
    static boolean packsChanged(Minecraft mc) {
        for (Object o : mc.getResourcePackRepository().getRepositoryEntries()) {
            ResourcePackRepositoryEntry r = (ResourcePackRepositoryEntry) o;
            Long t = loaded.get(r.getResourcePackName());
            File f = new File(mc.getResourcePackRepository().getDirResourcepacks(), r.getResourcePackName());
            if (t == null || t != f.lastModified()) {
                return true;
            }
        }
        return false;
    }

    /** Where an entry's icon is kept once fetched. */
    static File iconFile(Minecraft mc, Entry e) {
        return new File(mc.mcDataDir, "mcplus-cache/dlc/" + e.key() + ".png");
    }

    private static volatile boolean iconsAsked;

    /** Fetches the icons not yet kept (once per launch, in the background). */
    static void fetchIcons(Minecraft mc) {
        if (iconsAsked) {
            return;
        }
        iconsAsked = true;
        Thread th = new Thread(() -> {
            for (Entry e : ENTRIES) {
                File f = iconFile(mc, e);
                if (f.exists()) {
                    continue;
                }
                f.getParentFile().mkdirs();
                File part = new File(f.getPath() + ".part");
                try (InputStream in = e == SILVER_DAYS ? McplusDlc.class.getResourceAsStream(SILVER_ICON) : e.icon == OLD_GAME ? McplusDlc.class.getResourceAsStream("/pack.png") : open(e.icon != null ? e.icon : modrinthIcon(e)); OutputStream out = new FileOutputStream(part)) {
                    byte[] b = new byte[16384];
                    for (int n; (n = in.read(b)) > 0;) {
                        out.write(b, 0, n);
                    }
                } catch (Exception ex) {
                    System.out.println("[mcplus] DLC icon for " + e.title + " not fetched: " + ex);
                    part.delete();
                    continue;
                }
                try {
                    if (javax.imageio.ImageIO.read(part) == null) {
                        part.delete(); // not a kind of picture Java reads
                        continue;
                    }
                } catch (Exception ex) {
                    part.delete();
                    continue;
                }
                part.renameTo(f);
            }
        }, "DLC icons");
        th.setDaemon(true);
        th.start();
    }

    private static String modrinthIcon(Entry e) throws Exception {
        try (InputStreamReader r = new InputStreamReader(open("https://api.modrinth.com/v2/project/" + e.slug), "UTF-8")) {
            String url = new JsonParser().parse(r).getAsJsonObject().get("icon_url").getAsString();
            if (!url.startsWith("https://cdn.modrinth.com/")) {
                throw new Exception("unexpected icon address");
            }
            return url;
        }
    }

    /** Download and build (with what it needs); the player switches it on in Resource Packs. */
    static void install(Minecraft mc, Entry e) {
        if (e.state == State.WORKING) {
            return;
        }
        List<Entry> todo = new ArrayList<Entry>();
        if (e.needs != null && (!packFile(mc, e.needs).exists() || builtWith(mc, e.needs) < CONVERTER)) {
            todo.add(e.needs);
        }
        todo.add(e);
        if (todo.contains(GOLDEN_DAYS) && SILVER_DAYS.state != State.WORKING && (!packFile(mc, SILVER_DAYS).exists() || builtWith(mc, SILVER_DAYS) < CONVERTER)) {
            todo.add(todo.indexOf(GOLDEN_DAYS), SILVER_DAYS); // comes with it, made from the same download
        }
        for (Entry t : todo) {
            t.state = State.WORKING;
            t.status = "Waiting...";
            t.percent = -1;
        }
        Thread th = new Thread(() -> {
            for (Entry t : todo) {
                try {
                    File out = packFile(mc, t);
                    File next = new File(out.getPath() + ".new");
                    File gold = new File(packFile(mc, GOLDEN_DAYS).getPath() + ".new");
                    if (t == SILVER_DAYS && todo.contains(GOLDEN_DAYS)) { // (before Golden Days itself is put in place)
                        fetch(mc, GOLDEN_DAYS, gold);
                        silver(gold, next);
                    } else if (t != GOLDEN_DAYS || !todo.contains(SILVER_DAYS)) {
                        fetch(mc, t, next);
                    }
                    java.nio.file.Files.write(verFile(mc, t).toPath(), String.valueOf(CONVERTER).getBytes("UTF-8"));
                    t.status = "Putting it in place...";
                    synchronized (ready) {
                        ready.add(t); // swapped in on the main thread (tick)
                    }
                } catch (Exception ex) {
                    t.state = State.FAILED;
                    t.status = "Failed: " + (ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage());
                    System.out.println("[mcplus] DLC " + t.title + " failed: " + ex);
                    for (Entry u : todo) {
                        if (u.state == State.WORKING) {
                            u.state = State.FAILED;
                            u.status = "Failed: needs " + t.title;
                        }
                    }
                    return;
                }
            }
        }, "DLC " + e.title);
        th.setDaemon(true);
        th.start();
    }

    /** Downloads an entry and translates it into a 1.6.4 pack at out. */
    static void fetch(Minecraft mc, Entry e, File out) throws Exception {
        if (e.icon == OLD_GAME) {
            oldGame(mc, e, out);
            return;
        }
        e.status = "Finding the latest version...";
        JsonArray versions = new JsonParser().parse(new InputStreamReader(open("https://api.modrinth.com/v2/project/" + e.slug + "/version"), "UTF-8"))
            .getAsJsonArray();
        if (versions.size() == 0) {
            throw new Exception("no versions on Modrinth");
        }
        JsonObject file = null;
        for (Object o : versions.get(0).getAsJsonObject().getAsJsonArray("files")) {
            JsonObject f = (JsonObject) o;
            if (file == null || f.get("primary").getAsBoolean()) {
                file = f;
            }
        }
        String url = file.get("url").getAsString();
        String sha1 = file.getAsJsonObject("hashes").get("sha1").getAsString();
        if (!url.startsWith("https://cdn.modrinth.com/")) {
            throw new Exception("unexpected download address");
        }
        long size = file.get("size").getAsLong();
        File dir = new File(mc.mcDataDir, "mcplus-cache/dlc");
        dir.mkdirs();
        File zip = new File(dir, e.key() + ".zip");
        try {
            download(e, url, sha1, size, zip);
            e.status = "Making it work with this version...";
            File made = e == SILVER_DAYS ? new File(dir, "silver-days.part") : out;
            McplusModernPack.build(zip, made, e.title + " by " + e.author + ", made for 1.6.4", null, true);
            if (made != out) {
                try {
                    silver(made, out);
                } finally {
                    made.delete();
                }
            }
            System.out.println("[mcplus] DLC " + e.title + ": kept " + McplusModernPack.kept + ", other shape " + McplusModernPack.misshapen
                + ", not there " + McplusModernPack.missing);
        } finally {
            zip.delete();
        }
    }

    private static void download(Entry e, String url, String sha1, long size, File to) throws Exception {
        e.status = "Downloading...";
        try (InputStream in = open(url); OutputStream o = new FileOutputStream(to)) {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] b = new byte[65536];
            long done = 0;
            for (int n; (n = in.read(b)) > 0;) {
                o.write(b, 0, n);
                md.update(b, 0, n);
                done += n;
                e.percent = size > 0 ? (int) (done * 100 / size) : -1;
            }
            StringBuilder s = new StringBuilder();
            for (byte x : md.digest()) {
                s.append(String.format("%02x", x));
            }
            if (!s.toString().equalsIgnoreCase(sha1)) {
                throw new Exception("download didn't match its checksum");
            }
        }
        e.percent = -1;
    }

    /** An old version of the game from Mojang's own servers, as a texture pack of its time (McplusPackWrap translates those). */
    private static void oldGame(Minecraft mc, Entry e, File out) throws Exception {
        e.status = "Finding that version...";
        String at = null;
        for (Object o : json("https://launchermeta.mojang.com/mc/game/version_manifest_v2.json").getAsJsonArray("versions")) {
            if (((JsonObject) o).get("id").getAsString().equals(e.slug)) {
                at = ((JsonObject) o).get("url").getAsString();
            }
        }
        if (at == null) {
            throw new Exception("Mojang no longer lists that version");
        }
        JsonObject client = json(at).getAsJsonObject("downloads").getAsJsonObject("client");
        File dir = new File(mc.mcDataDir, "mcplus-cache/dlc");
        dir.mkdirs();
        File jar = new File(dir, e.key() + ".jar");
        try {
            String url = client.get("url").getAsString();
            mojang(url);
            download(e, url, client.get("sha1").getAsString(), client.get("size").getAsLong(), jar);
            e.status = "Making it work with this version...";
            try (java.util.zip.ZipFile from = new java.util.zip.ZipFile(jar); java.util.zip.ZipOutputStream z = new java.util.zip.ZipOutputStream(new FileOutputStream(out))) {
                for (java.util.zip.ZipEntry f : java.util.Collections.list(from.entries())) {
                    if (OLD_FILES.matcher(f.getName()).matches()) {
                        z.putNextEntry(new java.util.zip.ZipEntry(f.getName()));
                        try (InputStream in = from.getInputStream(f)) {
                            org.apache.commons.io.IOUtils.copy(in, z);
                        }
                    }
                }
                z.putNextEntry(new java.util.zip.ZipEntry("pack.txt"));
                z.write((e.title + "\nby Mojang").getBytes("UTF-8"));
            }
        } finally {
            jar.delete();
        }
    }

    private static JsonObject json(String url) throws Exception {
        mojang(url);
        try (InputStreamReader r = new InputStreamReader(open(url), "UTF-8")) {
            return new JsonParser().parse(r).getAsJsonObject();
        }
    }

    private static void mojang(String url) throws Exception {
        if (!url.startsWith("https://") || !new URL(url).getHost().endsWith(".mojang.com")) {
            throw new Exception("unexpected download address");
        }
    }

    private static InputStream open(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setRequestProperty("User-Agent", "Minecraft-Silver-Edition/" + mcplus.Tweaks.VERSION);
        if (c.getResponseCode() != 200) {
            throw new Exception("server said " + c.getResponseCode());
        }
        return c.getInputStream();
    }
}
