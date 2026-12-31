package net.minecraft.src;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.lwjgl.opengl.GL11;

/**
 * mcplus: changing many blocks at once: two corners (/pos1, /pos2 or the item /tool was used on, in creative), then /set, /replace, /walls,
 * /copy, /cut, /paste and /undo. The server does a big change over several ticks; undo keeps what was in chests, on signs and so on.
 */
public final class McplusEdit {
    static final String CHANNEL = "MCPLUS|Edit";
    private static final int LIMIT = 500000, UNDOS = 10;
    private static final long PER_TICK = 20000000L;

    /** The thread that is placing blocks now: they neither drop what they hold nor start to fall, flow or fire (Chunk). */
    static volatile Thread placing;

    private static final class Blocks {
        int n;
        int[] x, z;
        short[] y, id;
        byte[] meta;
        final Map<Integer, NBTTagCompound> more = new HashMap<Integer, NBTTagCompound>();

        Blocks(int most) {
            this.x = new int[most];
            this.z = new int[most];
            this.y = new short[most];
            this.id = new short[most];
            this.meta = new byte[most];
        }

        void add(int x, int y, int z, int id, int meta, TileEntity t) {
            if (this.n == this.x.length) {
                int most = Math.max(1024, this.n * 2);
                this.x = java.util.Arrays.copyOf(this.x, most);
                this.z = java.util.Arrays.copyOf(this.z, most);
                this.y = java.util.Arrays.copyOf(this.y, most);
                this.id = java.util.Arrays.copyOf(this.id, most);
                this.meta = java.util.Arrays.copyOf(this.meta, most);
            }
            this.x[this.n] = x;
            this.y[this.n] = (short) y;
            this.z[this.n] = z;
            this.id[this.n] = (short) id;
            this.meta[this.n] = (byte) meta;
            if (t != null) {
                NBTTagCompound c = new NBTTagCompound();
                t.writeToNBT(c);
                this.more.put(this.n, c);
            }
            this.n++;
        }
    }

    /** One change under way: what to place, and what was there (null when it is an undo itself). */
    private static final class Job {
        final EntityPlayerMP by;
        final WorldServer w;
        final Blocks put, was;
        int at, changed;

        Job(EntityPlayerMP by, Blocks put, Blocks was) {
            this.by = by;
            this.w = by.getServerForPlayer();
            this.put = put;
            this.was = was;
        }
    }

    private static final class Undo {
        final int dimension;
        final Blocks was;

        Undo(int dimension, Blocks was) {
            this.dimension = dimension;
            this.was = was;
        }
    }

    private static final class Hand {
        int[] a, b;
        int dimension;
        /** Places from the copier's feet. */
        Blocks copied;
        final ArrayDeque<Undo> undos = new ArrayDeque<Undo>();
    }

    private static final Map<String, Hand> HANDS = new HashMap<String, Hand>();
    private static final ArrayDeque<Job> JOBS = new ArrayDeque<Job>();

    private McplusEdit() {}

    private static Hand hand(EntityPlayerMP p) {
        Hand h = HANDS.get(p.getCommandSenderName());
        if (h == null) {
            HANDS.put(p.getCommandSenderName(), h = new Hand());
        }
        if (h.dimension != p.dimension) {
            h.a = h.b = null;
            h.dimension = p.dimension;
        }
        return h;
    }

    static void say(EntityPlayerMP p, String s) {
        p.sendChatToPlayer(ChatMessageComponent.createFromText(s));
    }

    // ---- the two corners

    static void corner(EntityPlayerMP p, boolean second, int x, int y, int z) {
        Hand h = hand(p);
        int[] c = {x, Math.max(0, Math.min(255, y)), z};
        if (java.util.Arrays.equals(c, second ? h.b : h.a)) {
            return; // (a held button sends it again and again)
        }
        if (second) {
            h.b = c;
        } else {
            h.a = c;
        }
        say(p, (second ? "Second" : "First") + " corner: " + c[0] + ", " + c[1] + ", " + c[2] + (h.a != null && h.b != null ? " (" + size(h) + " blocks)" : ""));
        show(p, h);
    }

    static void forgetCorners(EntityPlayerMP p) {
        Hand h = hand(p);
        h.a = h.b = null;
        show(p, h);
    }

    private static final String TOOL = "mcplusEdit";

    /** Whether /tool was used on this item. */
    static boolean tool(ItemStack s) {
        return s != null && s.stackTagCompound != null && s.stackTagCompound.getBoolean(TOOL);
    }

    /** The edit tool in creative marks the corners, for those who may use the commands. */
    static boolean marks(EntityPlayer p) {
        return p.capabilities.isCreativeMode && tool(p.getHeldItem()) && p.canCommandSenderUseCommand(2, "pos1");
    }

    /** /tool: the held item becomes the edit tool, or stops being it. */
    static void makeTool(EntityPlayerMP p) {
        ItemStack s = p.getHeldItem();
        if (s == null || s.getItem() instanceof ItemBlock) {
            throw new CommandException("Hold an item that isn't a block, a stick for example");
        }
        if (tool(s)) {
            s.stackTagCompound.removeTag(TOOL);
            if (s.stackTagCompound.hasNoTags()) {
                s.stackTagCompound = null;
            }
            say(p, s.getDisplayName() + " is no longer your edit tool");
            return;
        }
        if (s.stackTagCompound == null) {
            s.stackTagCompound = new NBTTagCompound();
        }
        s.stackTagCompound.setBoolean(TOOL, true);
        say(p, "\u00a7a" + s.getDisplayName() + " is now your edit tool\u00a7r" + (p.capabilities.isCreativeMode ? "" : " (it works in Creative)"));
        for (String l : new String[] {"Left click|first corner", "Right click|second corner", "/set <block>|fill the area", "/set <old> <new>|swap one block for another",
            "/walls <block>|only its four sides", "/copy, /cut, /paste|as far from you as it was", "/undo|the last ten changes", "/deselect|unmark the area", "/tool|make it a normal item again"}) {
            say(p, " \u00a7e" + l.replace("|", "\u00a77 - "));
        }
        say(p, "\u00a77For <old>, #solid is every solid block, #liquid water and lava, #all everything but air");
    }

    private static long size(Hand h) {
        return (Math.abs(h.a[0] - h.b[0]) + 1L) * (Math.abs(h.a[1] - h.b[1]) + 1L) * (Math.abs(h.a[2] - h.b[2]) + 1L);
    }

    /** The box between the corners: least x, y, z, most x, y, z. */
    private static int[] box(EntityPlayerMP p) {
        Hand h = hand(p);
        if (h.a == null || h.b == null) {
            throw new CommandException("Mark two corners first: /pos1 and /pos2, or hold an item, use /tool, and left and right click");
        }
        if (size(h) > LIMIT) {
            throw new CommandException("That is " + size(h) + " blocks; the most at once is " + LIMIT);
        }
        int[] c = new int[6];
        for (int i = 0; i < 3; i++) {
            c[i] = Math.min(h.a[i], h.b[i]);
            c[i + 3] = Math.max(h.a[i], h.b[i]);
        }
        loaded(p, c[0], c[2], c[3], c[5]);
        return c;
    }

    private static void loaded(EntityPlayerMP p, int x0, int z0, int x1, int z1) {
        for (int x = x0 >> 4; x <= x1 >> 4; x++) {
            for (int z = z0 >> 4; z <= z1 >> 4; z++) {
                if (!p.worldObj.getChunkProvider().chunkExists(x, z)) {
                    throw new CommandException("Part of that is too far away; go closer");
                }
            }
        }
    }

    private static void free() {
        if (!JOBS.isEmpty()) {
            throw new CommandException("Still working on the last change; try again in a moment");
        }
    }

    // ---- the commands

    /** What /set and /replace can look for besides one block. */
    static final String[] GROUPS = {"#solid", "#liquid", "#all"};

    /** What to look for: a block (as block()), or {-1, which of GROUPS}. */
    static int[] wanted(String arg) {
        int i = java.util.Arrays.asList(GROUPS).indexOf(arg.toLowerCase(java.util.Locale.ROOT));
        return i >= 0 ? new int[] {-1, i} : block(arg);
    }

    private static boolean fits(int[] from, int id, int meta) {
        if (from[0] >= 0) {
            return id == from[0] && (from[2] == 0 || meta == from[1]);
        }
        Material m = Block.blocksList[id] == null ? Material.air : Block.blocksList[id].blockMaterial;
        return from[1] == 0 ? m.isSolid() : from[1] == 1 ? m.isLiquid() : m != Material.air;
    }

    /** A block's number and metadata: {id, metadata, 1 when the metadata was said}. */
    static int[] block(String arg) {
        if (arg.startsWith("#")) {
            throw new CommandException(java.util.Arrays.asList(GROUPS).contains(arg) ? arg + " can only be what is replaced: /set " + arg + " <new>" : "There is no " + arg + ", only #solid, #liquid and #all");
        }
        String name = arg.startsWith("minecraft:") ? arg.substring(10) : arg;
        String[] v = name.split(":");
        int meta = 0;
        if (v.length > 1) {
            try {
                meta = Integer.parseInt(v[1]);
            } catch (NumberFormatException e) {
                meta = -1;
            }
        }
        if (v.length > 2 || meta < 0 || meta > 15) {
            throw new CommandException("There is no block " + arg);
        }
        if (v[0].equalsIgnoreCase("air") || v[0].equals("0")) {
            return new int[] {0, 0, 0};
        }
        List<Integer> found = new ArrayList<Integer>();
        int id;
        if (McplusBlockNames.parse(v[0], found) && found.size() == 1) {
            id = found.get(0) >>> 16;
            int bits = found.get(0) & 0xFFFF;
            if (v.length == 1 && bits != 0xFFFF && bits != 0) { // (birch_log and the like say which)
                return new int[] {id, Integer.numberOfTrailingZeros(bits), 1};
            }
        } else {
            Item i = McplusCommands.item(v[0]);
            if (!(i instanceof ItemBlock)) {
                throw new CommandException(arg + " is not a block");
            }
            id = i.itemID;
        }
        return new int[] {id, meta, v.length > 1 ? 1 : 0};
    }

    /** /set, /walls (only the four sides) and /replace (only from). */
    static void fill(EntityPlayerMP p, int[] to, int[] from, boolean walls) {
        free();
        int[] c = box(p);
        Blocks b = new Blocks(from != null || walls ? 0 : (int) size(hand(p)));
        World w = p.worldObj;
        for (int x = c[0]; x <= c[3]; x++) {
            for (int z = c[2]; z <= c[5]; z++) {
                if (walls && x != c[0] && x != c[3] && z != c[2] && z != c[5]) {
                    continue;
                }
                for (int y = c[4]; y >= c[1]; y--) {
                    if (from == null || fits(from, w.getBlockId(x, y, z), w.getBlockMetadata(x, y, z))) {
                        b.add(x, y, z, to[0], to[1], null);
                    }
                }
            }
        }
        start(p, b);
    }

    static void copy(EntityPlayerMP p) {
        free();
        int[] c = box(p);
        Blocks b = new Blocks((int) size(hand(p)));
        int px = MathHelper.floor_double(p.posX), py = MathHelper.floor_double(p.boundingBox.minY + 0.01), pz = MathHelper.floor_double(p.posZ);
        for (int x = c[0]; x <= c[3]; x++) {
            for (int z = c[2]; z <= c[5]; z++) {
                for (int y = c[4]; y >= c[1]; y--) {
                    b.add(x - px, y - py, z - pz, p.worldObj.getBlockId(x, y, z), p.worldObj.getBlockMetadata(x, y, z), p.worldObj.getBlockTileEntity(x, y, z));
                }
            }
        }
        hand(p).copied = b;
        say(p, "Copied " + b.n + " blocks; /paste puts them down as far from you as they are now");
    }

    static void cut(EntityPlayerMP p) {
        copy(p);
        fill(p, new int[] {0, 0}, null, false);
    }

    static void paste(EntityPlayerMP p) {
        free();
        Blocks c = hand(p).copied;
        if (c == null) {
            throw new CommandException("Nothing is copied; use /copy first");
        }
        int px = MathHelper.floor_double(p.posX), py = MathHelper.floor_double(p.boundingBox.minY + 0.01), pz = MathHelper.floor_double(p.posZ);
        loaded(p, c.x[0] + px, c.z[0] + pz, c.x[c.n - 1] + px, c.z[c.n - 1] + pz);
        Blocks b = new Blocks(c.n);
        for (int i = 0; i < c.n; i++) {
            int y = c.y[i] + py;
            if (y >= 0 && y < 256) {
                NBTTagCompound more = c.more.get(i);
                if (more != null) {
                    b.more.put(b.n, more);
                }
                b.add(c.x[i] + px, y, c.z[i] + pz, c.id[i], c.meta[i], null);
            }
        }
        start(p, b);
    }

    static void undo(EntityPlayerMP p) {
        free();
        Hand h = hand(p);
        if (h.undos.isEmpty()) {
            throw new CommandException("There is nothing to undo");
        }
        if (h.undos.getLast().dimension != p.dimension) {
            throw new CommandException("The last change was in another dimension; go there first");
        }
        JOBS.add(new Job(p, h.undos.removeLast().was, null));
    }

    private static void start(EntityPlayerMP p, Blocks b) {
        Hand h = hand(p);
        Blocks was = new Blocks(0);
        h.undos.addLast(new Undo(p.dimension, was));
        if (h.undos.size() > UNDOS) {
            h.undos.removeFirst();
        }
        JOBS.add(new Job(p, b, was));
    }

    // ---- doing it

    /** Every server tick. */
    public static void tick() {
        work(System.nanoTime() + PER_TICK);
    }

    /** The world is about to be saved and closed: what was begun is finished, and nothing is kept for the next world. */
    public static void close() {
        work(Long.MAX_VALUE);
        HANDS.clear();
    }

    private static void work(long until) {
        while (!JOBS.isEmpty()) {
            Job j = JOBS.getFirst();
            placing = Thread.currentThread();
            try {
                while (j.at < j.put.n) {
                    place(j, j.at++);
                    if ((j.at & 63) == 0 && until != Long.MAX_VALUE && System.nanoTime() > until) {
                        return;
                    }
                }
            } finally {
                placing = null;
            }
            for (int i = 0; i < j.put.n; i++) { // liquids in it and beside it may flow now
                for (int s = -1; s < 6; s++) {
                    int x = j.put.x[i] + (s < 0 ? 0 : Facing.offsetsXForSide[s]), y = j.put.y[i] + (s < 0 ? 0 : Facing.offsetsYForSide[s]), z = j.put.z[i] + (s < 0 ? 0 : Facing.offsetsZForSide[s]);
                    Block b = j.w.blockExists(x, y, z) ? Block.blocksList[j.w.getBlockId(x, y, z)] : null;
                    if (b instanceof BlockFluid) {
                        b.onNeighborBlockChange(j.w, x, y, z, 0);
                    }
                }
            }
            JOBS.removeFirst();
            say(j.by, (j.was == null ? "Undone: " : "Changed ") + j.changed + (j.changed == 1 ? " block" : " blocks"));
        }
    }

    private static void place(Job j, int i) {
        int x = j.put.x[i], y = j.put.y[i], z = j.put.z[i], id = j.put.id[i], meta = j.put.meta[i];
        NBTTagCompound more = j.put.more.get(i);
        int old = j.w.getBlockId(x, y, z), oldMeta = j.w.getBlockMetadata(x, y, z);
        TileEntity t = j.w.getBlockTileEntity(x, y, z);
        if (old == id && oldMeta == meta && t == null && more == null) {
            return;
        }
        if (j.was != null) {
            j.was.add(x, y, z, old, oldMeta, t);
        }
        if (t != null) {
            j.w.removeBlockTileEntity(x, y, z);
        }
        j.w.setBlock(x, y, z, id, meta, 2);
        if (more != null) {
            NBTTagCompound own = (NBTTagCompound) more.copy();
            own.setInteger("x", x);
            own.setInteger("y", y);
            own.setInteger("z", z);
            TileEntity n = j.w.getBlockTileEntity(x, y, z); // (a new one in its place would go too when the game clears this one away)
            if (n != null) {
                n.readFromNBT(own);
                j.w.markBlockForUpdate(x, y, z);
            }
        }
        j.changed++;
    }

    // ---- the box the player sees

    private static int[] shown;
    private static World shownIn;

    private static void show(EntityPlayerMP p, Hand h) {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        DataOutputStream d = new DataOutputStream(b);
        try {
            int[] one = h.a != null ? h.a : h.b, two = h.b != null ? h.b : h.a;
            for (int i = 0; i < 6 && one != null; i++) {
                d.writeInt(i < 3 ? one[i] : two[i - 3]);
            }
        } catch (IOException e) {
            return; // (never in memory)
        }
        p.playerNetServerHandler.sendPacketToPlayer(new Packet250CustomPayload(CHANNEL, b.toByteArray()));
    }

    static void receive(World w, byte[] data) {
        shown = null;
        shownIn = w;
        if (data != null && data.length == 24) {
            DataInputStream d = new DataInputStream(new ByteArrayInputStream(data));
            int[] v = new int[6];
            try {
                for (int i = 0; i < 6; i++) {
                    v[i] = d.readInt();
                }
                shown = v;
            } catch (IOException e) {
                shown = null;
            }
        }
    }

    /** The client: this click marks a corner, the block stays. */
    static boolean clientMarks(EntityPlayer p) {
        return p.capabilities.isCreativeMode && tool(p.getHeldItem());
    }

    static boolean draws(Minecraft mc) {
        return shown != null && shownIn == mc.theWorld && tool(mc.thePlayer.getHeldItem()) && !mc.gameSettings.hideGUI && !McplusIso.active;
    }

    static void draw(EntityLivingBase eye, float part) {
        double x = eye.lastTickPosX + (eye.posX - eye.lastTickPosX) * part, y = eye.lastTickPosY + (eye.posY - eye.lastTickPosY) * part, z = eye.lastTickPosZ + (eye.posZ - eye.lastTickPosZ) * part;
        AxisAlignedBB b = AxisAlignedBB.getBoundingBox(Math.min(shown[0], shown[3]), Math.min(shown[1], shown[4]), Math.min(shown[2], shown[5]),
            Math.max(shown[0], shown[3]) + 1, Math.max(shown[1], shown[4]) + 1, Math.max(shown[2], shown[5]) + 1).expand(0.01, 0.01, 0.01).getOffsetBoundingBox(-x, -y, -z);
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT | GL11.GL_LINE_BIT | GL11.GL_DEPTH_BUFFER_BIT | GL11.GL_COLOR_BUFFER_BIT);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_ALPHA_TEST);
        GL11.glDepthMask(false);
        GL11.glLineWidth(2.0F);
        GL11.glColor4f(1.0F, 0.3F, 0.3F, 0.9F);
        RenderGlobal.drawOutlinedBoundingBox(b);
        GL11.glDisable(GL11.GL_DEPTH_TEST); // faintly through walls
        GL11.glColor4f(1.0F, 0.3F, 0.3F, 0.25F);
        RenderGlobal.drawOutlinedBoundingBox(b);
        GL11.glPopAttrib();
    }
}
