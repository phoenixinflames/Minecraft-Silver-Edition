package net.minecraft.src;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import javax.imageio.ImageIO;
import org.apache.commons.io.IOUtils;

/**
 * mcplus: the skins of the Change Skin menu (GuiMcplusSkins) and who wears which.
 * <p>
 * Packs: the built-in ones (resources/mcplus/skinpacks.zip) and the player's own in the game folder's "skinpacks":
 * one folder or zip per pack, one picture per skin, the file's name being the skin's name. A cape is a second
 * picture called "Skin Name.cape.png". A choice is kept as "Pack/Skin"; empty is the player's own account skin.
 * <p>
 * Multiplayer ("MCPLUS|Skin"): the hosting game greets everyone who joins with an empty message; a client that
 * knows the channel answers with its pictures, which the host passes on. Games and servers without it never see
 * anything of this and show the account skin.
 */
final class McplusSkins {
    static final String CHANNEL = "MCPLUS|Skin";
    static final String DEFAULT_PACK = "Default";
    static final String FAVOURITES = "Favorite Skins";
    /** Biggest message the host passes on (a packet holds 32767 bytes). */
    private static final int MAX_BYTES = 30000;
    private static final int MAX_FILE = 4 * 1024 * 1024;

    private McplusSkins() {}

    /** One skin of a pack. */
    static final class Skin {
        final String pack;
        final String name;
        /** The picture's bytes (null: the account skin, or Steve from the game's own files). */
        final byte[] png;
        byte[] cape;
        /** Its boxes, movements and second line, if its pack says so. */
        McplusSkinShape shape;
        private Look look;
        private boolean bad;

        Skin(String pack, String name, byte[] png) {
            this.pack = pack;
            this.name = name;
            this.png = png;
        }

        String id() {
            return this.pack + "/" + this.name;
        }

        boolean account() {
            return this.png == null;
        }

        /** Ready to draw (main thread); null for the account skin or a picture that can't be used. */
        Look look() {
            if (this.look == null && this.png != null && !this.bad) {
                this.look = make("pack:" + this.id(), this.png, this.cape, this.shape);
                this.bad = this.look == null;
            }
            return this.look;
        }
    }

    static final class Pack {
        final String name;
        final List<Skin> skins = new ArrayList<Skin>();

        Pack(String name) {
            this.name = name;
        }
    }

    /** A skin loaded for drawing. */
    static final class Look {
        /** Its name in McplusSkinModels. */
        final String key;
        final ResourceLocation skin;
        final ResourceLocation cape;
        final boolean slim;

        Look(String key, ResourceLocation skin, ResourceLocation cape, boolean slim) {
            this.key = key;
            this.skin = skin;
            this.cape = cape;
            this.slim = slim;
        }
    }

    // ---- packs ----

    private static List<Pack> packs;

    /** The player's own packs. */
    static File folder(Minecraft mc) {
        return new File(mc.mcDataDir, "skinpacks");
    }

    /** Every pack, Default first. Read once; reload() after the folder may have changed. */
    static List<Pack> packs(Minecraft mc) {
        if (packs == null) {
            Map<String, Pack> all = new LinkedHashMap<String, Pack>();
            Pack def = new Pack(DEFAULT_PACK);
            def.skins.add(new Skin(DEFAULT_PACK, "Your Own Skin", null));
            try {
                def.skins.add(new Skin(DEFAULT_PACK, "Steve",
                    IOUtils.toByteArray(mc.getResourceManager().getResource(AbstractClientPlayer.locationStevePng).getInputStream())));
            } catch (IOException e) {
                // no Steve: only the account skin
            }
            all.put(DEFAULT_PACK, def);
            InputStream in = McplusSkins.class.getResourceAsStream("/mcplus/skinpacks.zip");
            if (in != null) {
                readZip(all, in, null);
            }
            readFolder(all, folder(mc));
            packs = new ArrayList<Pack>();
            for (Pack p : all.values()) {
                if (!p.skins.isEmpty()) {
                    packs.add(p);
                }
            }
        }
        return packs;
    }

    /** Reads the packs again (the player added some). Skins already loaded for drawing are kept. */
    static void reload(Minecraft mc) {
        List<Pack> old = packs;
        packs = null;
        Map<String, Skin> known = new HashMap<String, Skin>();
        if (old != null) {
            for (Pack p : old) {
                for (Skin s : p.skins) {
                    known.put(s.id(), s);
                }
            }
        }
        for (Pack p : packs(mc)) {
            for (int i = 0; i < p.skins.size(); i++) {
                Skin now = p.skins.get(i);
                Skin was = known.remove(now.id());
                if (was == null) {
                    continue;
                }
                if (Arrays.equals(was.png, now.png) && Arrays.equals(was.cape, now.cape) && sameShape(was.shape, now.shape)) {
                    p.skins.set(i, was);
                } else if (was != own) {
                    free(mc, was.look);
                }
            }
        }
        for (Skin gone : known.values()) {
            if (gone != own) {
                free(mc, gone.look);
            }
        }
    }

    private static boolean sameShape(McplusSkinShape a, McplusSkinShape b) {
        try {
            return a == null || b == null ? a == b : a.theme.equals(b.theme) && Arrays.equals(a.write(), b.write());
        } catch (IOException e) {
            return false;
        }
    }

    private static void readFolder(Map<String, Pack> all, File dir) {
        File[] files = dir.listFiles();
        if (files == null) {
            return;
        }
        Arrays.sort(files);
        for (File f : files) {
            String n = f.getName();
            if (f.isDirectory()) {
                Map<String, byte[]> pics = new TreeMap<String, byte[]>(String.CASE_INSENSITIVE_ORDER);
                File[] in = f.listFiles();
                for (File g : in == null ? new File[0] : in) {
                    if (g.isFile() && g.getName().toLowerCase(Locale.ROOT).endsWith(".png") && g.length() <= MAX_FILE) {
                        try (InputStream s = new FileInputStream(g)) {
                            pics.put(g.getName(), IOUtils.toByteArray(s));
                        } catch (IOException e) {
                            System.out.println("[mcplus] skin " + g.getName() + " not read: " + e);
                        }
                    }
                }
                Map<String, McplusSkinShape> shapes = new HashMap<String, McplusSkinShape>();
                File text = new File(f, "pack.txt");
                if (text.isFile() && text.length() <= MAX_FILE) {
                    try (InputStream s = new FileInputStream(text)) {
                        shapes = McplusSkinShape.read(IOUtils.toByteArray(s));
                    } catch (IOException e) {
                        System.out.println("[mcplus] " + n + "/pack.txt not read: " + e);
                    }
                }
                for (File g : in == null ? new File[0] : in) {
                    if (g.isFile() && g.getName().toLowerCase(Locale.ROOT).endsWith(".pck")) {
                        readPck(all, g, n); // a console pack's folder, as it is
                    }
                }
                add(all, n, pics, shapes);
            } else if (n.toLowerCase(Locale.ROOT).endsWith(".pck")) {
                readPck(all, f, n.substring(0, n.length() - 4));
            } else if (n.toLowerCase(Locale.ROOT).endsWith(".zip")) {
                try {
                    readZip(all, new FileInputStream(f), n.substring(0, n.length() - 4));
                } catch (IOException e) {
                    System.out.println("[mcplus] skin pack " + n + " not read: " + e);
                }
            }
        }
    }

    /** An LCE skin pack file. */
    private static void readPck(Map<String, Pack> all, File f, String name) {
        Map<String, byte[]> pics = new LinkedHashMap<String, byte[]>();
        Map<String, McplusSkinShape> shapes = new HashMap<String, McplusSkinShape>();
        try (InputStream s = f.length() > 8L * MAX_FILE ? null : new FileInputStream(f)) {
            if (s != null) {
                McplusSkinShape.readPck(IOUtils.toByteArray(s), pics, shapes);
                add(all, name, pics, shapes);
            }
        } catch (IOException e) {
            System.out.println("[mcplus] skin pack " + f.getName() + " not read: " + e);
        }
    }

    /** A zip of packs (a folder each), or of one pack's pictures straight inside (then called name). */
    private static void readZip(Map<String, Pack> all, InputStream in, String name) {
        Map<String, Map<String, byte[]>> found = new LinkedHashMap<String, Map<String, byte[]>>();
        Map<String, Map<String, McplusSkinShape>> shapes = new HashMap<String, Map<String, McplusSkinShape>>();
        try (ZipInputStream z = new ZipInputStream(in)) {
            for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
                String n = e.getName().replace('\\', '/');
                boolean text = n.endsWith("pack.txt");
                if (e.isDirectory() || !text && !n.toLowerCase(Locale.ROOT).endsWith(".png") || n.startsWith("__MACOSX")) {
                    continue;
                }
                byte[] b = limited(z);
                if (b == null) {
                    continue;
                }
                String[] path = n.split("/");
                String pack = path.length > 1 ? path[path.length - 2] : name;
                if (pack == null) {
                    continue;
                }
                if (text) {
                    shapes.put(pack, McplusSkinShape.read(b));
                    continue;
                }
                Map<String, byte[]> pics = found.get(pack);
                if (pics == null) {
                    found.put(pack, pics = new LinkedHashMap<String, byte[]>());
                }
                pics.put(path[path.length - 1], b);
            }
        } catch (Exception e) {
            System.out.println("[mcplus] skin pack " + name + " not read: " + e);
        }
        for (Map.Entry<String, Map<String, byte[]>> e : found.entrySet()) {
            add(all, e.getKey(), e.getValue(), shapes.get(e.getKey()));
        }
    }

    /** One entry's bytes, or null when it's too big to be a skin. */
    private static byte[] limited(InputStream in) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        for (int n; (n = in.read(b)) >= 0; ) {
            if (o.size() + n > MAX_FILE) {
                return null;
            }
            o.write(b, 0, n);
        }
        return o.toByteArray();
    }

    private static void add(Map<String, Pack> all, String name, Map<String, byte[]> pics, Map<String, McplusSkinShape> shapes) {
        if (name.equals(FAVOURITES)) {
            name = name + " (pack)";
        }
        Pack p = all.get(name);
        if (p == null) {
            all.put(name, p = new Pack(name));
        }
        Map<String, byte[]> capes = new HashMap<String, byte[]>();
        for (Map.Entry<String, byte[]> e : pics.entrySet()) {
            String n = e.getKey().substring(0, e.getKey().length() - 4);
            if (n.toLowerCase(Locale.ROOT).endsWith(".cape")) {
                capes.put(n.substring(0, n.length() - 5).toLowerCase(Locale.ROOT), e.getValue());
            }
        }
        for (Map.Entry<String, byte[]> e : pics.entrySet()) {
            String n = e.getKey().substring(0, e.getKey().length() - 4);
            int[] size = pngSize(e.getValue());
            if (n.toLowerCase(Locale.ROOT).endsWith(".cape") || !skinShape(size, 1024)) {
                continue;
            }
            Skin s = new Skin(name, n, e.getValue());
            s.cape = capes.get(n.toLowerCase(Locale.ROOT));
            s.shape = shapes == null ? null : shapes.get(n.toLowerCase(Locale.ROOT));
            for (int i = 0; i < p.skins.size(); i++) {
                if (p.skins.get(i).name.equals(n)) {
                    p.skins.remove(i--); // the player's own pack of the same name replaces it
                }
            }
            p.skins.add(s);
        }
    }

    /** Width and height from a PNG's header without unpacking it, or null. */
    static int[] pngSize(byte[] b) {
        if (b == null || b.length < 33 || (b[0] & 255) != 0x89 || b[1] != 'P' || b[2] != 'N' || b[3] != 'G') {
            return null;
        }
        int w = (b[16] & 255) << 24 | (b[17] & 255) << 16 | (b[18] & 255) << 8 | b[19] & 255;
        int h = (b[20] & 255) << 24 | (b[21] & 255) << 16 | (b[22] & 255) << 8 | b[23] & 255;
        return w > 0 && h > 0 ? new int[] {w, h} : null;
    }

    private static boolean skinShape(int[] s, int max) {
        return s != null && s[0] >= 64 && s[0] <= max && s[0] % 64 == 0 && (s[1] == s[0] || s[1] * 2 == s[0]);
    }

    static Skin find(Minecraft mc, String id) {
        int c = id.indexOf('/');
        if (c > 0) {
            for (Pack p : packs(mc)) {
                if (p.name.equals(id.substring(0, c))) {
                    for (Skin s : p.skins) {
                        if (s.name.equals(id.substring(c + 1))) {
                            return s;
                        }
                    }
                }
            }
        }
        return null;
    }

    // ---- favourites (option text: ids, each URL-encoded, with | between) ----

    static Set<String> favourites() {
        Set<String> out = new LinkedHashSet<String>();
        for (String s : McplusOptions.favouriteSkins.split("\\|")) {
            if (!s.isEmpty()) {
                out.add(decode(s));
            }
        }
        return out;
    }

    static void toggleFavourite(Skin s) {
        Set<String> f = favourites();
        if (!f.remove(s.id())) {
            f.add(s.id());
        }
        StringBuilder b = new StringBuilder();
        for (String id : f) {
            b.append(b.length() > 0 ? "|" : "").append(encode(id));
        }
        McplusOptions.favouriteSkins = b.toString();
        McplusOptions.save();
    }

    /** The favourites as a pack (empty when there are none, or their packs are gone). */
    static Pack favouritePack(Minecraft mc) {
        Pack p = new Pack(FAVOURITES);
        for (String id : favourites()) {
            Skin s = find(mc, id);
            if (s != null) {
                p.skins.add(s);
            }
        }
        return p;
    }

    private static String encode(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8");
        } catch (IOException e) {
            return s;
        }
    }

    private static String decode(String s) {
        try {
            return URLDecoder.decode(s, "UTF-8");
        } catch (Exception e) {
            return s;
        }
    }

    // ---- the player's own choice ----

    private static Skin own;
    private static boolean ownRead;

    /** The chosen pack skin, or null for the account skin. */
    static Skin own(Minecraft mc) {
        if (!ownRead) {
            ownRead = true;
            String id = decode(McplusOptions.skin);
            Skin s = id.isEmpty() ? null : find(mc, id);
            own = s == null || s.account() ? null : s;
        }
        return own;
    }

    static void choose(Minecraft mc, Skin s) {
        own = s == null || s.account() ? null : s;
        ownRead = true;
        McplusOptions.skin = own == null ? "" : encode(own.id());
        McplusOptions.save();
        if (serverKnows != null && serverKnows == mc.getNetHandler()) {
            send(mc);
        }
    }

    // ---- drawing ----

    /** The pack skin this player wears, or null for their account skin (1.6.4's way). Main thread. */
    static Look of(String name) {
        Minecraft mc = Minecraft.getMinecraft();
        if (name == null) {
            return null;
        }
        if (name.equalsIgnoreCase(ownName(mc))) {
            Skin s = own(mc);
            return s == null ? null : s.look();
        }
        return serverKnows != null && serverKnows == mc.getNetHandler() ? OTHERS.get(name.toLowerCase(Locale.ROOT)) : null;
    }

    private static String ownName(Minecraft mc) {
        return mc.thePlayer != null ? mc.thePlayer.username : mc.getSession().getUsername();
    }

    private static int made;

    /** Loads a skin (and cape) for drawing; null when the picture can't be used. */
    private static Look make(String key, byte[] png, byte[] cape, McplusSkinShape shape) {
        try {
            if (!skinShape(pngSize(png), 1024)) {
                return null;
            }
            McplusSkinModels.shape(key, shape);
            ImageBufferDownload reader = new ImageBufferDownload(key).mcplusKeepHoles();
            BufferedImage im = (shape == null ? reader : reader.mcplusAsDrawn()).parseUserSkin(ImageIO.read(new ByteArrayInputStream(png)));
            if (im == null) {
                return null;
            }
            TextureManager tm = Minecraft.getMinecraft().getTextureManager();
            int n = made++;
            ResourceLocation s = new ResourceLocation("mcplusskin/" + n);
            tm.loadTexture(s, new DynamicTexture(im));
            ResourceLocation c = null;
            int[] cs = pngSize(cape);
            if (cs != null && cs[0] <= 1024 && cs[0] >= 22 && cs[1] <= 512) {
                BufferedImage ci = ImageIO.read(new ByteArrayInputStream(cape));
                if (ci != null) {
                    c = new ResourceLocation("mcplusskin/" + n + "cape");
                    tm.loadTexture(c, new DynamicTexture(ci));
                }
            }
            // slim skins leave the last columns of the arms empty
            boolean slim = im.getHeight() == 64 && im.getRGB(54, 24) >>> 24 == 0 && im.getRGB(55, 30) >>> 24 == 0;
            return new Look(key, s, c, slim);
        } catch (Exception e) {
            System.out.println("[mcplus] skin " + key + " not usable: " + e);
            return null;
        }
    }

    private static void free(Minecraft mc, Look l) {
        if (l == null) {
            return;
        }
        for (ResourceLocation r : new ResourceLocation[] {l.skin, l.cape}) {
            if (r != null) {
                mc.getTextureManager().mcplusForget(r);
            }
        }
        McplusSkinModels.forget(l.key);
    }

    // ---- multiplayer, this player's game ----

    /** The connection whose host greeted us, and what it told us about the others. */
    private static NetClientHandler serverKnows;
    private static final Map<String, Look> OTHERS = new HashMap<String, Look>();

    /** From the host: the greeting (no data), or someone's skin. Main thread. */
    static void receive(Minecraft mc, NetClientHandler from, byte[] data) {
        if (data == null || data.length == 0) {
            if (serverKnows != from) {
                for (Look l : OTHERS.values()) {
                    free(mc, l);
                }
                OTHERS.clear();
                serverKnows = from;
            }
            send(mc);
            return;
        }
        if (serverKnows != from) {
            return;
        }
        try {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(data));
            String name = in.readUTF().toLowerCase(Locale.ROOT);
            if (name.equalsIgnoreCase(ownName(mc))) {
                return;
            }
            byte[][] pics = pictures(in);
            free(mc, OTHERS.remove(name));
            Look l = pics[0] == null ? null : make("player:" + name + ":" + made, pics[0], pics[1], McplusSkinShape.read(pics[2], MAX_BYTES));
            if (l != null) {
                OTHERS.put(name, l);
            }
        } catch (IOException e) {
            // cut-off message: keep what we had
        }
    }

    /** Tells the host what we wear (nothing = the account skin). */
    private static void send(Minecraft mc) {
        Skin s = own(mc);
        byte[] b = {0, 0};
        if (s != null) {
            try {
                byte[] shape = s.shape == null ? null : s.shape.write();
                b = message(plain(s.png, 64, true), plain(s.cape, 64, false), shape);
                if (b.length > MAX_BYTES) {
                    b = message(plain(s.png, 64, true), null, shape);
                }
            } catch (IOException e) {
                return;
            }
        }
        if (b.length <= MAX_BYTES && mc.getNetHandler() != null) {
            mc.getNetHandler().addToSendQueue(new Packet250CustomPayload(CHANNEL, b));
        }
    }

    /** The picture written again at the size every game uses, without whatever else the file held. */
    private static byte[] plain(byte[] png, int width, boolean skin) throws IOException {
        int[] size = pngSize(png);
        BufferedImage im = size == null || size[0] > 1024 || size[1] > 1024 ? null : ImageIO.read(new ByteArrayInputStream(png));
        if (im == null) {
            return null;
        }
        int h = skin ? im.getWidth() == im.getHeight() ? 64 : 32 : 32;
        BufferedImage out = new BufferedImage(width, h, BufferedImage.TYPE_INT_ARGB);
        java.awt.Graphics2D g = out.createGraphics();
        if (im.getWidth() > width) {
            g.drawImage(im, 0, 0, width, h, null);
        } else {
            g.drawImage(im, 0, 0, null); // small capes keep their place in the corner
        }
        g.dispose();
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        ImageIO.write(out, "png", b);
        return b.toByteArray();
    }

    /** {skin, cape, shape} as sent: each a length and its bytes (0 = none). */
    private static byte[] message(byte[] skin, byte[] cape, byte[] shape) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        DataOutputStream o = new DataOutputStream(b);
        o.writeShort(skin == null ? 0 : skin.length);
        if (skin != null) {
            o.write(skin);
            o.writeShort(cape == null ? 0 : cape.length);
            if (cape != null) {
                o.write(cape);
            }
            o.writeShort(shape == null ? 0 : shape.length);
            if (shape != null) {
                o.write(shape);
            }
        }
        return b.toByteArray();
    }

    /** Reads what message() wrote, keeping only pictures of the usual sizes. */
    private static byte[][] pictures(DataInputStream in) throws IOException {
        byte[][] out = new byte[3][];
        for (int i = 0; i < 3 && (i == 0 || out[0] != null && in.available() > 0); i++) {
            int n = in.readUnsignedShort();
            if (n == 0) {
                continue;
            }
            if (n > MAX_BYTES) {
                throw new IOException("too big");
            }
            byte[] b = new byte[n];
            in.readFully(b);
            if (i == 2) {
                out[i] = McplusSkinShape.read(b, MAX_BYTES) == null ? null : b;
                continue;
            }
            int[] s = pngSize(b);
            if (s != null && s[0] == 64 && (s[1] == 32 || i == 0 && s[1] == 64)) {
                out[i] = b;
            }
        }
        return out;
    }

    // ---- multiplayer, the hosting game (server thread) ----

    /** What everyone online wears, name (lower case) -> the message that says so, for those who join later. */
    private static final Map<String, byte[]> WORN = Collections.synchronizedMap(new LinkedHashMap<String, byte[]>());
    private static net.minecraft.server.MinecraftServer wornOn;
    private static final Map<String, Long> CHANGED = new ConcurrentHashMap<String, Long>();

    /** Someone joined: greet them, and show them what the others wear. */
    static void joined(EntityPlayerMP p) {
        if (wornOn != p.mcServer) {
            wornOn = p.mcServer; // another world: nobody is known yet
            WORN.clear();
            CHANGED.clear();
        }
        p.playerNetServerHandler.sendPacketToPlayer(new Packet250CustomPayload(CHANNEL, new byte[0]));
        synchronized (WORN) {
            WORN.remove(p.getCommandSenderName().toLowerCase(Locale.ROOT));
            for (byte[] w : WORN.values()) {
                p.playerNetServerHandler.sendPacketToPlayer(new Packet250CustomPayload(CHANNEL, w));
            }
        }
    }

    /** Someone left: the others forget the skin (they may come back without it). */
    static void left(EntityPlayerMP p) {
        CHANGED.remove(p.getCommandSenderName().toLowerCase(Locale.ROOT));
        if (WORN.remove(p.getCommandSenderName().toLowerCase(Locale.ROOT)) != null) {
            try {
                tellOthers(p, new byte[3][]);
            } catch (IOException e) {
                // can't happen: written to memory
            }
        }
    }

    private static byte[] tellOthers(EntityPlayerMP p, byte[][] pics) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        DataOutputStream o = new DataOutputStream(b);
        o.writeUTF(p.getCommandSenderName());
        o.write(message(pics[0], pics[1], pics[2]));
        byte[] out = b.toByteArray();
        for (Object q : p.mcServer.getConfigurationManager().playerEntityList) {
            if (q != p) {
                ((EntityPlayerMP) q).playerNetServerHandler.sendPacketToPlayer(new Packet250CustomPayload(CHANNEL, out));
            }
        }
        return out;
    }

    static void fromClient(EntityPlayerMP p, byte[] data) {
        String key = p.getCommandSenderName().toLowerCase(Locale.ROOT);
        Long last = CHANGED.get(key);
        long now = System.currentTimeMillis();
        if (data.length < 2 || data.length > MAX_BYTES || last != null && now - last < 100L) {
            return;
        }
        CHANGED.put(key, now);
        try {
            byte[][] pics = pictures(new DataInputStream(new ByteArrayInputStream(data)));
            if (pics[0] == null && WORN.remove(key) == null) {
                return; // the account skin, as everyone already sees it
            }
            byte[] out = tellOthers(p, pics);
            if (pics[0] != null) {
                WORN.put(key, out);
            }
        } catch (IOException e) {
            // not a skin
        }
    }

    /** Self-test: the message a client wearing this skin sends. */
    static byte[] testMessage(Skin s) {
        try {
            return message(plain(s.png, 64, true), null, s.shape == null ? null : s.shape.write());
        } catch (IOException e) {
            return new byte[0];
        }
    }

    /** Self-test: what another player on this connection wears. */
    static Look other(String name) {
        return OTHERS.get(name.toLowerCase(Locale.ROOT));
    }
}
