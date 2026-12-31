package net.minecraft.src;

import java.io.DataInputStream;
import java.io.File;
import java.io.FileWriter;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import net.minecraft.server.MinecraftServer;

/**
 * mcplus developer self-test. Enabled with -Dmcplus.autotest=1 (optionally
 * -Dmcplus.autotest.e4mc=1). Creates a fixed-seed world, optionally opens it to
 * the internet through e4mc and pings the public address, then runs a scripted
 * stress benchmark (teleports + 300 mobs), writes autotest-result.txt and quits.
 * Does nothing in normal play.
 */
public final class McplusAutoTest {
    public static final boolean ENABLED = flag("mcplus.autotest");
    private static final boolean TEST_E4MC = flag("mcplus.autotest.e4mc");
    public static final boolean NO_LIGHT_CACHE = flag("mcplus.autotest.nolightcache");
    private static final boolean SHOTS = flag("mcplus.autotest.shots");
    private static final boolean OPTSHOTS = flag("mcplus.autotest.optshots");
    private static final boolean MENUS = flag("mcplus.autotest.menus");
    private static final boolean SCREENS = flag("mcplus.autotest.screens");
    /** World type test: -Dmcplus.autotest.worldtype=beta173|lceSmall|... plus .worlds=1 for screenshots and the edge wall. */
    private static final boolean WORLDS = flag("mcplus.autotest.worlds");
    /** Resource packs: makes old, 1.5, 1.13+ and 1.6 test packs, stacks them, checks which wins, drags in the screen. */
    private static final boolean RP = flag("mcplus.autotest.rp");
    private static int rpBad;
    private static boolean hostE4mc;
    private static final boolean VERTICAL = flag("mcplus.autotest.vertical"); // screens test with Misc > Vertical Menus on
    private static boolean menusFade;
    private static int menusHostStage;
    private static boolean menusMode;
    private static long menusAt;
    private static final boolean SUNSET = flag("mcplus.autotest.sunset");
    private static final boolean SUNSET_HIGH = Boolean.getBoolean("mcplus.autotest.sunsethigh");
    private static final boolean INVSKY = flag("mcplus.autotest.invsky");
    private static final boolean CRAFTLIST = flag("mcplus.autotest.craftlist");
    private static final boolean LIGHT = flag("mcplus.autotest.light");
    private static final boolean BORDERLESS = flag("mcplus.autotest.borderless");
    private static final boolean BLEND = flag("mcplus.autotest.blend");
    private static final boolean TEX = flag("mcplus.autotest.tex");
    private static final boolean DRAG = flag("mcplus.autotest.drag");
    private static final boolean FADE = flag("mcplus.autotest.fade");
    private static final boolean BLOCKS = flag("mcplus.autotest.blocks");
    /** Knockback: hits a pig and compares when the client and the server copy start moving. */
    private static final boolean KNOCK = flag("mcplus.autotest.knock");
    private static final boolean PROJ = flag("mcplus.autotest.proj");
    private static final boolean WATER = flag("mcplus.autotest.water");
    private static final boolean BOXLIGHT = flag("mcplus.autotest.boxlight");
    private static final boolean NOTES = flag("mcplus.autotest.notes"), WINDROP = flag("mcplus.autotest.windrop");
    private static final boolean ISO = flag("mcplus.autotest.iso");
    private static int isoMeshes, isoServer;
    private static String isoLog = "";
    private static double isoPos;

    /** Sections with something built in them. */
    private static int isoMeshes(Minecraft mc) {
        int n = 0;
        for (WorldRenderer r : mc.renderGlobal.mcplusRenderers()) {
            n += r.isInitialized && !r.skipAllRenderPasses() ? 1 : 0;
        }
        return n;
    }
    private static float isoA;
    private static double isoX;
    private static int isoFiles;
    private static int isoChunks;
    private static final boolean STATS = flag("mcplus.autotest.stats");
    private static final boolean DLC = flag("mcplus.autotest.dlc");
    /** Quick Settings: Beta with Golden Days not there yet (set it aside first): asked for, downloaded, on, off again. */
    private static final boolean GOLD = flag("mcplus.autotest.gold");
    private static final boolean GALLERY = flag("mcplus.autotest.gallery");
    private static final boolean SKINS = flag("mcplus.autotest.skins");
    private static final boolean SPECTATOR = flag("mcplus.autotest.spectator");
    private static final boolean ORES = flag("mcplus.autotest.ores");
    private static final boolean SHADERS = flag("mcplus.autotest.shaders"), SHADERFPS = flag("mcplus.autotest.shaderfps");
    private static final boolean PLACE = flag("mcplus.autotest.place");
    private static final boolean DROP = flag("mcplus.autotest.drop");
    private static boolean isoWent;
    private static final boolean FLOW = flag("mcplus.autotest.flow");
    private static final boolean PLAY = flag("mcplus.autotest.play");
    private static final boolean TYPECHANGE = flag("mcplus.autotest.typechange");
    private static java.io.File galTest;
    private static GuiMcplusShotView galView;
    private static int galStep;
    private static boolean rulesDoneChecked;
    private static final boolean RULES = flag("mcplus.autotest.rules");
    private static int cartX, cartZ;
    private static long cartT0;
    private static double cartAx, cartAy, cartAz;
    private static EntityMinecart cartA;

    /** A cart on the Minecart Speed test track, pushed hard along it. */
    private static EntityMinecart testCart(WorldServer ws) {
        EntityMinecart c = EntityMinecart.createMinecart(ws, cartX + 1.5, 200.5, cartZ + 0.5, 0);
        c.motionX = 2.0;
        ws.spawnEntityInWorld(c);
        cartT0 = ws.getTotalWorldTime();
        return c;
    }
    private static final boolean SNDRACE = flag("mcplus.autotest.sndrace");
    private static boolean rulesLce;
    private static java.io.File dlcTest;
    private static volatile String dlcResult;
    private static boolean dlcShot;
    private static int dlcDown;
    private static long dlcAt;
    private static final boolean CMDS = flag("mcplus.autotest.cmds");
    private static final boolean BUBBLES = flag("mcplus.autotest.bubbles");
    private static int cmdStep;
    private static int waterRound, waterX, waterY, waterZ, waterOk;
    private static final boolean SMOOTH = flag("mcplus.autotest.smooth");
    private static final boolean CART = flag("mcplus.autotest.cart");
    private static final boolean SKIN = flag("mcplus.autotest.skin3d");
    private static int skinStep;
    private static final boolean HORSE = flag("mcplus.autotest.horse");
    /** The paperdoll on each mount (pictures), and one step sound on landing. */
    private static final boolean DOLL = flag("mcplus.autotest.doll");
    private static int dollStep;
    /** A long pool seen from just above the water: far water must stay blue. */
    private static final boolean FARWATER = flag("mcplus.autotest.farwater");
    /** Riding a horse the multiplayer way (run with -Dmcplus.vanillasync=true): how soon it moves, and that the server agrees. */
    private static final boolean WORLDSTATS = flag("mcplus.autotest.worldstats");
    private static final boolean RIDE = flag("mcplus.autotest.ride");
    /** Boats, pigs and minecarts the same way (McplusRidesTest). */
    private static final boolean RIDES = flag("mcplus.autotest.rides");
    private static volatile EntityHorse rideServer;
    private static double rideX, rideTop, rideOff;
    private static int rideTick;
    /** Glass far away, name tags and bubbles of a second player, round fog, the bed view, HUD over chat, Nether fog. */
    private static final boolean VIS = flag("mcplus.autotest.vis");
    /** A long tunnel whose middle is first reached through a dead-end pocket: its far end must still be drawn. Edit World too. */
    private static final boolean TUNNEL = flag("mcplus.autotest.tunnel");
    private static int visStep, visX, visZ;
    private static int horseStep;
    private static int horseX, horseZ;
    private static float cartYaw;
    private static int cartStep;
    private static final boolean LAND = flag("mcplus.autotest.land");
    private static final boolean TRAVEL = flag("mcplus.autotest.travel");
    private static final boolean LOCATOR = flag("mcplus.autotest.locator");
    private static final boolean STAIRS = flag("mcplus.autotest.stairs");
    private static final boolean UPDATE = flag("mcplus.autotest.update");
    private static final boolean KEYBOARD = flag("mcplus.autotest.keyboard");
    private static int stairsX, stairsY, stairsZ;
    private static int travelTicks;
    private static double travelX, travelZ;
    /** Landing test: per drop {x, y, z, mesh build to wait for, seen falling (0/1), frames with nothing drawn, frames since done}. */
    private static final java.util.List<int[]> landSpots = new java.util.concurrent.CopyOnWriteArrayList<int[]>();
    private static final boolean MOBS = flag("mcplus.autotest.mobs");
    private static final boolean SPLASH = flag("mcplus.autotest.splash");
    private static final boolean PADUI = flag("mcplus.autotest.padui");
    /** The Side Panel with a pad and the mouse, and Game Rules' tabs. */
    private static final boolean PANEL = flag("mcplus.autotest.panel");
    private static final boolean RAIN = flag("mcplus.autotest.rain");
    private static int[] padUiG;
    private static final List<String> padUiBad = new ArrayList<String>();
    private static int splashStep, splashSize;
    private static long splashT0;
    private static boolean splashMenu, splashMusicChecked;
    private static int steadyBuilds;
    private static long steadyRebuilds;
    private static int mobZombie, mobCow, mobTick, mobReachedAt;
    private static double mobCowX, mobCowZ;
    private static boolean mobWasCreative;
    private static int knockId, knockTick, knockRound, knockClientAt, knockServerAt;
    private static volatile int projId = -1;
    /** Smoothness test: the walking zombie, rendered positions per frame (time ns, x, z), client positions per tick, ticks behind. */
    private static volatile int smoothId = -1;
    private static final java.util.List<double[]> smoothFrames = new java.util.ArrayList<double[]>();
    private static final java.util.List<double[]> smoothTicks = new java.util.ArrayList<double[]>();
    private static double smoothBehind;
    private static int smoothBehindN;
    private static int projRound, projTick, projPx, projPy, projPz, projTurned;
    private static double projOff;
    private static boolean projMeasure;
    private static final java.util.List<double[]> projPath = new java.util.ArrayList<double[]>();
    private static double knockCx, knockCz, knockSx, knockSz, knockGap;
    private static final boolean CULL = flag("mcplus.autotest.cull");
    /** GPU timer queries on terrain draws (they make the CPU wait for the GPU, so only for the cull test). */
    static final boolean GPU_TIMING = CULL;
    private static final boolean DEATH = flag("mcplus.autotest.death");
    /** Hosting test: LAN open, far view, flying through new terrain; server tick spikes. */
    private static final boolean HOST = flag("mcplus.autotest.host");
    private static final boolean SLOWLINK = flag("mcplus.autotest.slowlink");
    private static final boolean OCCL = flag("mcplus.autotest.occl");
    private static final boolean CLIGHT = flag("mcplus.autotest.clight");
    private static final boolean FARMOBS = flag("mcplus.autotest.farmobs");
    private static final boolean RDCHANGE = flag("mcplus.autotest.rdchange");
    private static final boolean AA = flag("mcplus.autotest.aa");
    private static final int[] AA_MODES = {0, -1, -2, 8, 0, -1, -2, 8, 2, 4};
    private static int aaStep;
    private static int aaFrames;
    private static long aaPassNs;
    private static long aaFps;
    private static boolean aaShot;
    private static int rdStep;
    private static int occX, occZ, occSum, occN, occSec;
    private static boolean clightShot, clightBoom;
    private static int occHidEnt, occHidTile; // hidden with culling on, closed room
    private static McplusTestBot bot;
    private static long botLast;
    private static int botMaxQueue;
    /** Gamepad test with fake input. */
    private static final boolean PAD = flag("mcplus.autotest.pad");
    /** Screenshot of a grass block held in the hand. */
    private static final boolean HELD = flag("mcplus.autotest.held");
    private static final boolean PAINT = flag("mcplus.autotest.paint");
    private static final boolean SYNC = flag("mcplus.autotest.sync");
    /** `.menupano=1`: screenshots of menus at the title screen (no world) with Panorama in Menus on and off. */
    private static final boolean MENUPANO = flag("mcplus.autotest.menupano");
    private static int menuStep;
    private static long menuAt;
    private static GuiScreen menuTitle;
    private static final java.util.concurrent.ConcurrentLinkedQueue<String> syncLines = new java.util.concurrent.ConcurrentLinkedQueue<String>();
    private static volatile boolean syncDone;
    private static volatile int syncFails;
    private static McplusWorldSync.Node syncDeck;
    private static McplusSyncTest.FakeHost syncDeckHost;
    private static McplusWorldSync.Transfer syncT;
    private static GuiMcplusSync syncScreen;
    private static long syncSeen;
    private static long syncShotAt;
    private static final String SYNC_WORLD = "SE Sync Test";
    private static final boolean TAG = flag("mcplus.autotest.tag");
    private static final boolean ORDER = flag("mcplus.autotest.order");
    /** .order=1: when each chunk column near the player first showed (ms after the world was entered), by column. */
    private static final java.util.Map<Long, Long> orderShown = new java.util.HashMap<Long, Long>();
    private static long orderStart;
    private static int orderCx, orderCz;
    private static int orderShots;
    private static boolean updateAsked;
    private static boolean orderInWorld;
    private static final java.util.Set<Long> orderSeen = new java.util.HashSet<Long>();
    private static long orderGot = -1, orderBuilt = -1, orderScreenGone = -1;
    private static final int PRESET = Integer.getInteger("mcplus.autotest.preset", -1);
    private static long presetLast;
    private static long presetWorst;
    private static final boolean PADMAP = flag("mcplus.autotest.padmap");
    private static double padX, padZ;
    private static float padYaw, padCursor;
    private static int padSlot;
    private static boolean padWasCreative;
    private static float padMusic;
    private static int padStep = -1;
    private static int padCraftOpt;
    private static float padForward;

    private static int count(EntityPlayer p, int id) {
        int n = 0;
        for (ItemStack st : p.inventory.mainInventory) {
            if (st != null && st.itemID == id) {
                n += st.stackSize;
            }
        }
        return n;
    }
    private static final List<String> padBad = new ArrayList<String>();
    private static volatile long hostMaxTick;
    private static volatile int hostSlow50;
    private static volatile int hostSlow200;
    private static volatile int hostTicks;
    private static volatile long hostTickSum;
    private static final StringBuffer hostSlowAt = new StringBuffer();
    private static volatile boolean deathRec;
    private static final List<String> deathFrames = new ArrayList<String>();

    /** Every frame (main thread): records the camera around the player's death for the .death test. */
    static void frame(Minecraft mc, float partial) {
        McplusShaderTest.frame();
        for (int[] sp : landSpots) {
            if (mc.theWorld == null || sp[6] > 20) {
                continue;
            }
            boolean blockThere = mc.theWorld.getBlockId(sp[0], sp[1], sp[2]) == Block.sand.blockID;
            WorldRenderer r = mc.renderGlobal.mcplusRendererAt(sp[0], sp[1], sp[2]);
            if (blockThere && sp[3] < 0 && r != null) {
                sp[3] = r.needsUpdate ? r.mcplusBuildVersion() + 1 : r.mcplusBuildVersion();
            }
            boolean meshHas = blockThere && (r == null || r.mcplusShownVersion() >= sp[3]);
            boolean drawn = false;
            java.util.List<Entity> es = new java.util.ArrayList<Entity>(mc.theWorld.loadedEntityList);
            es.addAll(McplusLandingBlocks.landed());
            for (Entity e : es) {
                if (e instanceof EntityFallingSand && Math.abs(e.posX - (sp[0] + 0.5)) < 1.0 && Math.abs(e.posZ - (sp[2] + 0.5)) < 1.0) {
                    if (e.posY < sp[1] + 8) {
                        sp[4] = 1; // falling (at the start the block it came from hides it, as it should)
                    }
                    drawn |= !McplusLandingBlocks.shown((EntityFallingSand) e);
                }
            }
            if (sp[4] == 1 && !meshHas && !drawn) {
                sp[5]++;
            }
            if (meshHas && !drawn) {
                sp[6]++;
            }
        }
        if (projMeasure && projId >= 0 && mc.theWorld != null && projPath.size() > 1) {
            // distance from the client's projectile to the path the server's took over the last ticks
            // (plus two ticks ahead), so a tick of delay between the two doesn't count
            Entity c = mc.theWorld.getEntityByID(projId);
            Entity s = MinecraftServer.getServer().worldServers[0].getEntityByID(projId);
            if (c != null && s != null && !s.isDead) {
                java.util.List<double[]> pts = new java.util.ArrayList<double[]>(projPath.subList(Math.max(0, projPath.size() - 6), projPath.size()));
                pts.add(new double[] {s.posX, s.posY, s.posZ});
                pts.add(new double[] {s.posX + s.motionX * 2.0, s.posY + s.motionY * 2.0, s.posZ + s.motionZ * 2.0});
                double best = Double.MAX_VALUE;
                for (int i = 0; i + 1 < pts.size(); i++) {
                    best = Math.min(best, segDist(c.posX, c.posY, c.posZ, pts.get(i), pts.get(i + 1)));
                }
                projOff = Math.max(projOff, best);
            }
        }
        if (smoothId >= 0 && mc.theWorld != null) {
            Entity c = mc.theWorld.getEntityByID(smoothId);
            if (c != null) {
                smoothFrames.add(new double[] {System.nanoTime(), c.lastTickPosX + (c.posX - c.lastTickPosX) * partial,
                    c.lastTickPosZ + (c.posZ - c.lastTickPosZ) * partial});
            }
        }
        if (!deathRec || mc.renderViewEntity == null) {
            return;
        }
        EntityLivingBase e = mc.renderViewEntity;
        double x = e.prevPosX + (e.posX - e.prevPosX) * partial;
        double y = e.prevPosY + (e.posY - e.prevPosY) * partial;
        double z = e.prevPosZ + (e.posZ - e.prevPosZ) * partial;
        float yaw = e.prevRotationYaw + (e.rotationYaw - e.prevRotationYaw) * partial;
        float pitch = e.prevRotationPitch + (e.rotationPitch - e.prevRotationPitch) * partial;
        float body = e.prevRenderYawOffset + (e.renderYawOffset - e.prevRenderYawOffset) * partial;
        float head = e.prevRotationYawHead + (e.rotationYawHead - e.prevRotationYawHead) * partial;
        deathFrames.add(String.format(Locale.ROOT, "%d %.3f %.4f %.4f %.4f %.2f %.2f body=%.2f head=%.2f hp=%.1f dt=%d hurt=%d screen=%s",
            System.nanoTime() / 1000L, partial, x, y, z, yaw, pitch, body, head, e.getHealth(), e.deathTime, e.hurtTime,
            mc.currentScreen == null ? "-" : mc.currentScreen.getClass().getSimpleName()));
    }
    private static long cullFpsSum;
    private static int cullFpsN;
    private static int cullRendered;
    private static volatile String silverTest;

    /** What Silver Days must and mustn't have. */
    private static String silverCheck(java.io.File f) throws Exception {
        try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(f)) {
            String a = "assets/minecraft/";
            byte[] icon = org.apache.commons.io.IOUtils.toByteArray(z.getInputStream(z.getEntry("pack.png")));
            byte[] ours = org.apache.commons.io.IOUtils.toByteArray(McplusAutoTest.class.getResourceAsStream("/mcplus/icon_128.png"));
            String sounds = new String(org.apache.commons.io.IOUtils.toByteArray(z.getInputStream(z.getEntry(a + "sounds.json"))), "UTF-8");
            boolean ok = z.getEntry(a + "textures/blocks/cobblestone.png") != null && z.getEntry(a + "sounds/step/grass1.ogg") != null
                && z.getEntry(a + "textures/entity/chest/normal.png") == null && z.getEntry(a + "textures/blocks/end_stone.png") == null
                && z.getEntry(a + "textures/blocks/redstone_lamp_on.png") == null && z.getEntry(a + "sounds/random/explode1.ogg") == null
                && z.getEntry(a + "sounds/random/bow.ogg") == null && !sounds.contains("random.orb")
                && !sounds.contains("random.chest") && !sounds.contains("random.door") && java.util.Arrays.equals(icon, ours);
            return (ok ? "PASS " : "FAIL ") + z.size() + " files";
        }
    }

    /** Sprint-jumps a stand-in along flat ground and counts step sounds: one as it lands and none within 4 moves of that. */
    private static void dollSteps(Minecraft mc) {
        final int[] n = new int[1];
        World w = mc.theWorld;
        int x = MathHelper.floor_double(mc.thePlayer.posX), z = MathHelper.floor_double(mc.thePlayer.posZ);
        for (int i = -1; i < 60; i++) {
            for (int k = -1; k < 2; k++) {
                w.setBlock(x + i, 200, z + k, Block.stone.blockID, 0, 0);
            }
        }
        EntityOtherPlayerMP p = new EntityOtherPlayerMP(w, "steps") {
            @Override
            protected void playStepSound(int a, int b, int c, int d) {
                n[0]++;
            }
        };
        p.noClip = false;
        p.setPosition(x + 0.5, 201 + p.yOffset, z + 0.5);
        double vy = 0;
        int landed = 0, onLanding = 0, running = 0, near = 0, since = 99;
        for (int t = 0; t < 130; t++) {
            boolean was = p.onGround;
            if (t >= 40 && was) {
                vy = 0.42; // jumping from here on
            }
            int before = n[0];
            p.moveEntity(0.28, vy, 0);
            if (t < 40) {
                running += n[0] - before;
            } else if (!was && p.onGround) {
                landed++;
                onLanding += n[0] - before;
                near += since < 4 ? 1 : 0;
                since = 0;
            } else {
                near += n[0] > before && since < 4 ? 1 : 0;
                since = n[0] > before ? 0 : since + 1;
            }
            vy = ((p.onGround ? 0 : vy) - 0.08) * 0.98;
        }
        for (int i = -1; i < 60; i++) {
            for (int k = -1; k < 2; k++) {
                w.setBlock(x + i, 200, z + k, 0, 0, 0);
            }
        }
        line("step sounds: " + running + " running, " + landed + " landings with " + onLanding + ", too close together " + near + " " + (running >= 4 && landed >= 4 && onLanding == landed && near == 0 ? "PASS" : "FAIL"));
    }
    private static int[] border;
    private static volatile int lightErrors = -2;
    /** Set by the self-test; Minecraft saves a screenshot of the next frame. */
    public static volatile boolean wantShot;
    private static int shotStep;
    private static int shotWait;
    private static final int BENCH_SECONDS = Integer.getInteger("mcplus.autotest.seconds", 60);

    private static int phase;
    private static int ticks;
    private static long phaseStart;
    private static final StringBuilder report = new StringBuilder();
    private static volatile String pingResult;
    private static final List<int[]> samples = new ArrayList<int[]>(); // fps, tickMicros, chunkUpdates, usedMB, entities
    private static volatile int serverPhase; // 1 = spawn mobs, 2 = teleporting
    private static volatile int teleportStep;
    private static long tpAt;
    private static boolean tpSeen;
    private static final List<Long> tpTimes = java.util.Collections.synchronizedList(new ArrayList<Long>());
    private static volatile int tpUnfinished;
    private static volatile int entityCount;
    private static int lastSecond = -1;

    private McplusAutoTest() {}

    private static boolean flag(String name) {
        String v = System.getProperty(name);
        return v != null && (v.equals("1") || v.equalsIgnoreCase("true"));
    }

    private static GuiContainer dragGui;
    private static boolean dragCreativePass;
    private static long fadeSeen;
    private static EnumGameType dragMode;

    private static int[] slotPos(int slot) {
        Slot s = dragGui.inventorySlots.getSlot(slot);
        return new int[] {dragGui.guiLeft + s.xDisplayPosition + 8, dragGui.guiTop + s.yDisplayPosition + 8};
    }

    private static void dragPress(int slot, int button) {
        int[] p = slotPos(slot);
        dragGui.mouseClicked(p[0], p[1], button);
    }

    private static void dragMove(int slot, int button) {
        int[] p = slotPos(slot);
        dragGui.mouseClickMove(p[0], p[1], button, 100L);
    }

    private static void dragRelease(int slot, int button) {
        int[] p = slotPos(slot);
        dragGui.mouseMovedOrUp(p[0], p[1], button);
    }

    private static int count(int invSlot) {
        ItemStack st = Minecraft.getMinecraft().thePlayer.inventory.getStackInSlot(invSlot);
        return st == null ? 0 : st.stackSize;
    }

    /** Vanilla bug fixes that can be checked without playing. */
    private static void bugFixTest() {
        java.util.List<String> bad = new java.util.ArrayList<String>();
        ItemStack axe = new ItemStack(Item.axeIron);
        if (axe.getStrVsBlock(Block.stoneSingleSlab) > 1.0F) bad.add("MC-11027 axe speeds up stone slabs");
        if (axe.getStrVsBlock(Block.woodSingleSlab) <= 1.0F) bad.add("axe not effective on wooden slabs");
        ItemStack lamp = Block.redstoneLampActive.createStackedBlock(0);
        if (lamp == null || lamp.itemID != Block.redstoneLampIdle.blockID) bad.add("MC-3973 silk touch lit lamp");
        if (!Block.fire.mcplusFlammable(Block.carpet.blockID)) bad.add("MC-14865 carpet not flammable");
        if (Block.lavaMoving.getExplosionResistance(null) < Block.lavaStill.getExplosionResistance(null)) bad.add("MC-30070 flowing lava blast resistance");
        ItemStack fw = new ItemStack(Item.firework);
        NBTTagCompound fwTag = new NBTTagCompound();
        fwTag.setByte("Flight", (byte)1);
        fw.setTagCompound(fwTag);
        ItemStack fw2 = ItemStack.loadItemStackFromNBT(fw.writeToNBT(new NBTTagCompound()));
        if (!ItemStack.areItemStackTagsEqual(fw, fw2)) bad.add("MC-13565 new fireworks don't stack with loaded ones");
        java.util.List<?> cartTab = new CommandGameRule().addTabCompletionOptions(null, new String[] {McplusCartSpeed.RULE, ""});
        if (cartTab == null || cartTab.size() != 13 || !"1.25".equals(cartTab.get(1))) bad.add("minecartSpeed tab values " + cartTab);
        line("bug fix self-test: " + (bad.isEmpty() ? "PASS" : "FAIL " + bad));
    }

    /** World generation: same blocks as vanilla, and how long it takes (runs on the server thread). */
    private static void genTest() throws InterruptedException {
        WorldServer ws = MinecraftServer.getServer().worldServers[0];
        ws.mcplusGenTest = null;
        ws.mcplusGenTestWanted = true;
        for (int t = 0; t < 6000 && ws.mcplusGenTest == null; t++) {
            Thread.sleep(10L);
        }
        line("world generation self-test: " + ws.mcplusGenTest);
        if (Boolean.getBoolean("mcplus.lightcheck")) {
            line("light window cross-check: " + World.mcplusLightMismatch.get() + " mismatches");
        }
    }

    /** Builds a full crash report (nothing crashes) and checks every section filled in: catches Java-version breakage. */
    private static void crashReportTest(Minecraft mc) {
        try {
            String text = mc.addGraphicsAndWorldToCrashReport(new CrashReport("self-test", new Throwable("self-test"))).getCompleteReport();
            int errors = 0;
            for (int i = text.indexOf("~~ERROR~~"); i >= 0; i = text.indexOf("~~ERROR~~", i + 1)) {
                errors++;
                int end = text.indexOf("\n", i);
                line("crash report section error: " + text.substring(i, end < 0 ? text.length() : end));
            }
            line("crash report self-test: " + (errors == 0 ? "PASS" : "FAIL " + errors + " broken sections"));
        } catch (Throwable t) {
            line("crash report self-test: FAIL " + t);
        }
    }

    /** Presses the on-screen keyboard key with this label. */
    private static void kbPress(GuiMcplusKeyboard k, String label) {
        for (Object o : k.buttonList) {
            GuiButton b = (GuiButton) o;
            if (b.enabled && b.displayString.replaceAll("§.", "").equals(label)) {
                k.actionPerformed(b);
                return;
            }
        }
        line("keyboard: no key " + label);
    }

    /** For tests in classes of their own. */
    static void testLine(String s) {
        line(s);
    }

    private static void line(String s) {
        System.out.println("[autotest] " + s);
        report.append(s).append('\n');
    }

    /** Mean absolute deviation from the mean, in percent of the mean. */
    private static double spread(java.util.List<Double> v) {
        if (v.size() < 2) {
            return -1.0;
        }
        double m = 0.0;
        for (double d : v) {
            m += d;
        }
        m /= v.size();
        double dev = 0.0;
        for (double d : v) {
            dev += Math.abs(d - m);
        }
        return m <= 0.0 ? -1.0 : 100.0 * dev / v.size() / m;
    }

    private static double segDist(double x, double y, double z, double[] a, double[] b) {
        double dx = b[0] - a[0], dy = b[1] - a[1], dz = b[2] - a[2];
        double len = dx * dx + dy * dy + dz * dz;
        double t = len <= 0.0 ? 0.0 : Math.max(0.0, Math.min(1.0, ((x - a[0]) * dx + (y - a[1]) * dy + (z - a[2]) * dz) / len));
        double ex = a[0] + dx * t - x, ey = a[1] + dy * t - y, ez = a[2] + dz * t - z;
        return Math.sqrt(ex * ex + ey * ey + ez * ez);
    }

    /** Pigs on the .farmobs platform (100-140 blocks east of the player). */
    private static List<Entity> platformPigs(List<?> entities, Entity player) {
        List<Entity> out = new ArrayList<Entity>();
        for (Object o : entities) {
            Entity e = (Entity) o;
            double dx = e.posX - player.posX;
            if (e instanceof EntityPig && dx > 100.0 && dx < 140.0 && Math.abs(e.posZ - player.posZ) < 10.0) {
                out.add(e);
            }
        }
        return out;
    }

    private static final int CMD_STEPS = 60;

    /** What the chat shows, newest last (the commands' answers). */
    private static List<String> chatText(Minecraft mc) {
        List<String> out = new ArrayList<String>();
        try {
            java.lang.reflect.Field f = GuiNewChat.class.getDeclaredField("chatLines");
            f.setAccessible(true);
            for (Object o : (List<?>) f.get(mc.ingameGUI.getChatGUI())) {
                out.add(0, StringUtils.stripControlCodes(((ChatLine) o).getChatLineString()));
            }
        } catch (ReflectiveOperationException e) {
            out.add(e.toString());
        }
        return out;
    }

    private static int count(WorldServer w, Class<?> type) {
        int n = 0;
        for (Object o : w.loadedEntityList) {
            if (type.isInstance(o) && !((Entity) o).isDead) {
                n++;
            }
        }
        return n;
    }

    private static EntityLivingBase first(WorldServer w, Class<?> type) {
        for (Object o : w.loadedEntityList) {
            if (type.isInstance(o) && !((Entity) o).isDead) {
                return (EntityLivingBase) o;
            }
        }
        return null;
    }

    private static String run(EntityPlayerMP p, String command) {
        return MinecraftServer.getServer().getCommandManager().executeCommand(p, command) > 0 ? "ran" : "REFUSED";
    }

    /** Isometric test: one more screenshot, the newest n times the window's size. */
    private static boolean isoCheck(Minecraft mc, int n) {
        java.io.File[] fs = new java.io.File(mc.mcDataDir, "screenshots").listFiles();
        if (fs == null || fs.length != ++isoFiles) {
            line("iso: screenshots " + (fs == null ? 0 : fs.length) + ", wanted " + isoFiles);
            return false;
        }
        java.io.File newest = fs[0];
        for (java.io.File f : fs) {
            if (f.lastModified() > newest.lastModified()) {
                newest = f;
            }
        }
        try {
            java.awt.image.BufferedImage img = javax.imageio.ImageIO.read(newest);
            line("iso: " + newest.getName() + " " + img.getWidth() + "x" + img.getHeight());
            return img.getWidth() == mc.displayWidth * n && img.getHeight() == mc.displayHeight * n;
        } catch (Exception e) {
            line("iso: can't read " + newest + ": " + e);
            return false;
        }
    }

    private static void check(String what, String ran, boolean ok) {
        line("cmds: " + what + " " + (ran.equals("ran") && ok ? "PASS" : "FAIL (" + ran + ")"));
    }

    private static void commandStep(WorldServer w, EntityPlayerMP p, int step) {
        String at = MathHelper.floor_double(p.posX) + " " + MathHelper.floor_double(p.boundingBox.minY) + " " + MathHelper.floor_double(p.posZ);
        if (step == 0) {
            p.setGameType(EnumGameType.SURVIVAL);
            MinecraftServer.getServer().getConfigurationManager().getOps().add(p.getCommandSenderName().toLowerCase());
            run(p, "/kill @e[type=!Player]");
            p.capabilities.disableDamage = false;
        } else if (step == 1) {
            int pigs = count(w, EntityPig.class);
            String r = run(p, "/summon pig ~2 ~ ~");
            check("summon", r, count(w, EntityPig.class) == pigs + 1);
        } else if (step == 2) {
            String r = run(p, "/ride @s mount @e[type=Pig,c=1]");
            check("ride mount", r, p.ridingEntity instanceof EntityPig);
        } else if (step == 3) {
            String r = run(p, "/ride @s dismount");
            check("ride dismount", r, p.ridingEntity == null);
        } else if (step == 4) {
            String r = run(p, "/damage @e[type=Pig] 3");
            boolean all = count(w, EntityPig.class) > 0;
            for (Object o : w.loadedEntityList) {
                all &= !(o instanceof EntityPig) || ((EntityPig) o).getHealth() <= 7.0F;
            }
            check("damage", r, all);
        } else if (step == 5) {
            String r = run(p, "/tp @e[type=Pig] @s");
            EntityLivingBase pig = first(w, EntityPig.class);
            check("teleport an entity", r, pig != null && pig.getDistanceSqToEntity(p) < 1.0);
        } else if (step == 6) {
            run(p, "/kill @e[type=Pig]");
        } else if (step == 7) {
            EntityLivingBase pig = first(w, EntityPig.class);
            check("kill @e", "ran", pig == null || pig.getHealth() <= 0.0F);
            check("locate village", run(p, "/locate village"), true);
            check("locate stronghold", run(p, "/locate stronghold"), true);
            check("locate temple", run(p, "/locate temple"), true);
            check("locate mineshaft", run(p, "/locate mineshaft"), true);
            check("locate monolith refused outside Alpha", "ran", run(p, "/locate monolith").equals("REFUSED"));
        } else if (step == 8) {
            check("locatebiome plains", run(p, "/locatebiome plains"), true);
            check("time query", run(p, "/time query day"), true);
            check("soundboard", run(p, "/soundboard random.orb 0.1"), true);
            if (McplusSkyblock.is(w)) {
                TileEntity a = w.getBlockTileEntity(0, 65, 4), b = w.getChunkFromChunkCoords(3, 0) == null ? null : w.getBlockTileEntity(61, 65, 0);
                check("skyblock island, tree and chests", "ran", w.getBlockId(0, 64, 0) == Block.grass.blockID && w.getBlockId(4, 65, 0) == Block.wood.blockID && w.getBlockId(20, 64, 0) == 0
                    && a instanceof IInventory && ((IInventory) a).getStackInSlot(1) != null && b instanceof IInventory && ((IInventory) b).getStackInSlot(0) != null);
                check("skyblock start", "ran", w.getSpawnPoint().posX == 0 && w.getSpawnPoint().posY == 65 && w.getSpawnPoint().posZ == 0);
            }
            for (String rule : McplusModes.RULES) {
                run(p, "/gamerule " + rule + " true");
            }
        } else if (step == 9) {
            ItemStack stone = new ItemStack(Block.cobblestone), one = McplusModes.drop(w, stone), two = McplusModes.drop(w, new ItemStack(Block.dirt));
            check("random drops", "ran", one.isItemEqual(McplusModes.drop(w, stone)) && !(one.isItemEqual(stone) && two.itemID == Block.dirt.blockID));
            check("eternal night", "ran", w.getWorldTime() % 24000L == 18000L && !w.isDaytime());
            check("one heart", "ran", p.getMaxHealth() == 2.0F && p.getHealth() <= 2.0F);
            check("monster hordes", "ran", McplusModes.crowd(EnumCreatureType.monster) == 3 && McplusModes.crowd(EnumCreatureType.creature) == 1);
            for (String rule : McplusModes.RULES) {
                run(p, "/gamerule " + rule + " false");
            }
            String r = run(p, "/item replace entity @s hotbar.0 with diamond 5");
            ItemStack s = p.inventory.mainInventory[0];
            check("item into my hotbar", r, s != null && s.itemID == Item.diamond.itemID && s.stackSize == 5);
        } else if (step == 10) {
            run(p, "/difficulty 1"); // (none stay on Peaceful)
            run(p, "/summon Zombie ~3 ~ ~");
        } else if (step == 11) {
            String r = run(p, "/item replace entity @e[type=Zombie] armor.head with " + Item.helmetIron.itemID);
            EntityLivingBase z = first(w, EntityZombie.class);
            check("item onto a zombie", r, z != null && z.getCurrentItemOrArmor(4) != null);
            run(p, "/difficulty 0");
        } else if (step == 12) {
            check("one heart off again", "ran", p.getMaxHealth() == 20.0F);
            run(p, "/heal @s");
            run(p, "/experience set @s 0 levels");
            run(p, "/experience set @s 0 points");
        } else if (step == 13) {
            String r = run(p, "/experience add @s 5 levels");
            check("experience add levels", r, p.experienceLevel == 5);
        } else if (step == 14) {
            String r = run(p, "/experience set @s 3 points");
            check("experience set points", r, Math.round(p.experience * p.xpBarCap()) == 3);
            check("experience query", run(p, "/experience query @s points"), true);
        } else if (step == 15) {
            w.setBlock(MathHelper.floor_double(p.posX), MathHelper.floor_double(p.boundingBox.minY) + 3, MathHelper.floor_double(p.posZ), Block.chest.blockID);
        } else if (step == 16) {
            int y = MathHelper.floor_double(p.boundingBox.minY) + 3;
            String r = run(p, "/item replace block " + MathHelper.floor_double(p.posX) + " " + y + " " + MathHelper.floor_double(p.posZ)
                + " container.4 with appleGold 2");
            TileEntity t = w.getBlockTileEntity(MathHelper.floor_double(p.posX), y, MathHelper.floor_double(p.posZ));
            ItemStack s = t instanceof IInventory ? ((IInventory) t).getStackInSlot(4) : null;
            check("item into a chest", r, s != null && s.stackSize == 2);
        } else if (step == 17) {
            check("summon horse", run(p, "/summon EntityHorse"), count(w, EntityHorse.class) == 1);
            check("summon lightning", run(p, "/summon LightningBolt ~8 ~ ~8"), true);
        } else if (step == 18) {
            String r = run(p, "/kill @e[type=!Player]");
            boolean dead = true;
            for (Object o : w.loadedEntityList) {
                dead &= !(o instanceof EntityLiving) || ((EntityLiving) o).getHealth() <= 0.0F;
            }
            check("kill all but players", r, dead);
        } else if (step == 19 || step == 20) {
            String r = run(p, "/warp");
            int x = MathHelper.floor_double(p.posX), y = MathHelper.floor_double(p.boundingBox.minY), z = MathHelper.floor_double(p.posZ);
            line("cmds:   warped to " + p.dimension + " at " + p.posX + " " + p.boundingBox.minY + " " + p.posZ + ", below " + p.worldObj.getBlockId(x, y - 1, z) + ", in " + p.worldObj.getBlockId(x, y, z) + ", over " + p.worldObj.getBlockId(x, y + 1, z));
            check(step == 19 ? "warp to the Nether" : "warp back", r, p.dimension == (step == 19 ? -1 : 0) && p.worldObj.provider.dimensionId == p.dimension && p.worldObj.getBlockMaterial(x, y - 1, z).isSolid()
                && !p.worldObj.getBlockMaterial(x, y + 1, z).blocksMovement() && !p.worldObj.getBlockMaterial(x, y + 1, z).isLiquid() && !p.worldObj.getBlockMaterial(x, y, z).isLiquid() && p.worldObj.getBlockId(x, y, z) != Block.portal.blockID);
        } else if (step == 21) {
            check("wrong names are refused", run(p, "/summon Nothing").equals("REFUSED") ? "ran" : "accepted", true);
            line("cmds: at " + at);
            editX = MathHelper.floor_double(p.posX) - 20;
            editZ = MathHelper.floor_double(p.posZ) - 20;
            w.setBlock(editX + 3, 101, editZ + 3, Block.chest.blockID, 2, 3);
            ((IInventory) w.getBlockTileEntity(editX + 3, 101, editZ + 3)).setInventorySlotContents(5, new ItemStack(Item.diamond, 7));
            w.setBlock(editX + 8, 100, editZ + 8, Block.stone.blockID);
            run(p, "/kill @e[type=Item]");
            check("mark an area", run(p, "/pos1 " + editX + " 100 " + editZ), run(p, "/pos2 " + (editX + 39) + " 139 " + (editZ + 39)).equals("ran"));
            check("set", run(p, "/set glowstone"), true);
            check("busy refuses", run(p, "/undo").equals("REFUSED") ? "ran" : "accepted", true);
            editAt = System.nanoTime();
        } else if (step >= 22 && step < 60 && editStep < 8) {
            if (!run(p, "/copy").equals("ran")) { // (still at it)
                return;
            }
            editStep++;
            line("cmds: change " + editStep + " took up to " + (System.nanoTime() - editAt) / 1000000L + " ms");
            editAt = System.nanoTime();
            TileEntity t = w.getBlockTileEntity(editX + 3, 101, editZ + 3);
            ItemStack in = t instanceof IInventory ? ((IInventory) t).getStackInSlot(5) : null;
            boolean chest = w.getBlockId(editX + 3, 101, editZ + 3) == Block.chest.blockID && in != null && in.stackSize == 7;
            line("cmds:   low " + w.getBlockId(editX, 100, editZ) + " high " + w.getBlockId(editX + 39, 139, editZ + 39) + " mid " + w.getBlockId(editX + 20, 120, editZ + 20) + " light beside " + w.getSavedLightValue(EnumSkyBlock.Block, editX + 40, 120, editZ + 20)
                + " mid " + w.getSavedLightValue(EnumSkyBlock.Block, editX + 20, 120, editZ + 20) + " sky " + w.getSavedLightValue(EnumSkyBlock.Sky, editX + 20, 120, editZ + 20) + " items " + count(w, EntityItem.class) + " chest " + chest + " " + w.getBlockId(editX + 3, 101, editZ + 3) + " " + t + " " + in + " cloth " + w.getBlockId(editX + 8, 100, editZ + 8));
            int loose = 0; // (up here only: on the ground below, grass and flowers drop things by themselves)
            for (Object o : w.loadedEntityList) {
                loose += o instanceof EntityItem && ((EntityItem) o).posY > 95.0 ? 1 : 0;
            }
            if (editStep == 1) {
                check("all of it is set, nothing fell out", "ran", w.getBlockId(editX, 100, editZ) == Block.glowStone.blockID && w.getBlockId(editX + 39, 139, editZ + 39) == Block.glowStone.blockID && t == null
                    && w.getSavedLightValue(EnumSkyBlock.Block, editX + 40, 120, editZ + 20) == 14 && loose == 0);
                check("undo", run(p, "/undo"), true);
            } else if (editStep == 2) {
                check("undo keeps the chest", "ran", chest && w.isAirBlock(editX + 20, 120, editZ + 20) && w.getSavedLightValue(EnumSkyBlock.Block, editX + 20, 120, editZ + 20) == 0
                    && w.getSavedLightValue(EnumSkyBlock.Sky, editX + 20, 120, editZ + 20) == 15);
                check("set old new", run(p, "/set stone 35:14"), true);
            } else if (editStep == 3) {
                check("replaced only stone", "ran", w.getBlockId(editX + 8, 100, editZ + 8) == Block.cloth.blockID && w.getBlockMetadata(editX + 8, 100, editZ + 8) == 14 && chest);
                p.setPositionAndUpdate(p.posX, p.posY + 45.0, p.posZ);
                check("paste", run(p, "/paste"), true);
            } else if (editStep == 4) {
                TileEntity up = w.getBlockTileEntity(editX + 3, 146, editZ + 3);
                check("paste has the chest's things too", "ran", chest && up instanceof IInventory && ((IInventory) up).getStackInSlot(5) != null && w.getBlockId(editX + 8, 145, editZ + 8) == Block.cloth.blockID);
                w.setBlock(editX + 5, 100, editZ + 5, Block.waterStill.blockID, 0, 2);
                check("walls", run(p, "/walls stonebrick"), true);
            } else if (editStep == 5) {
                check("walls stand, the middle is free", "ran", chest && w.getBlockId(editX, 120, editZ + 9) == Block.stoneBrick.blockID && w.isAirBlock(editX + 9, 120, editZ + 9)
                    && w.getSavedLightValue(EnumSkyBlock.Sky, editX + 9, 101, editZ + 9) == 15);
                EnumGameType was = p.theItemInWorldManager.getGameType();
                p.setGameType(EnumGameType.CREATIVE);
                p.inventory.mainInventory[p.inventory.currentItem] = new ItemStack(Item.stick);
                check("edit tool", run(p, "/tool"), McplusEdit.marks(p) && !McplusEdit.tool(new ItemStack(Item.axeWood)));
                p.theItemInWorldManager.onBlockClicked(editX, 120, editZ + 9, 1);
                check("a click with it marks and breaks nothing", "ran", w.getBlockId(editX, 120, editZ + 9) == Block.stoneBrick.blockID);
                p.setGameType(was);
                check("a second /tool ends it", run(p, "/tool"), !McplusEdit.tool(p.getHeldItem()) && p.getHeldItem().stackTagCompound == null);
                p.inventory.mainInventory[p.inventory.currentItem] = new ItemStack(Block.stone);
                check("a block is no tool", run(p, "/tool").equals("REFUSED") && run(p, "/set #solid").equals("REFUSED") ? "ran" : "accepted", true);
                run(p, "/pos1 " + editX + " 100 " + editZ);
                check("set #solid", run(p, "/set #solid glass"), true);
                check("weather held", run(p, "/weather pause"), !w.getGameRules().getGameRuleBooleanValue("doWeatherCycle"));
                check("weather goes on", run(p, "/weather resume"), w.getGameRules().getGameRuleBooleanValue("doWeatherCycle"));
            } else if (editStep == 6) {
                check("#solid takes the walls, not the water or the air", "ran", w.getBlockId(editX, 120, editZ + 9) == Block.glass.blockID && w.getBlockMaterial(editX + 5, 100, editZ + 5) == Material.water && w.isAirBlock(editX + 9, 120, editZ + 9));
                check("doors of a Beta world", "ran", oldDoors(w));
                check("chests of a Beta world", "ran", oldChests(w, editX + 40, 200, editZ + 40));
                w.setBlock(editX + 3, 101, editZ + 3, Block.chest.blockID, 2, 3);
                ((IInventory) w.getBlockTileEntity(editX + 3, 101, editZ + 3)).setInventorySlotContents(5, new ItemStack(Item.diamond, 7));
                check("cut", run(p, "/cut"), true);
            } else if (editStep == 7) {
                check("cut leaves air", "ran", w.isAirBlock(editX, 120, editZ + 9) && t == null && loose == 0);
                check("undo the cut", run(p, "/undo"), true);
            } else if (editStep == 8) {
                check("undo brings back what was cut", "ran", chest && w.getBlockId(editX, 120, editZ + 9) == Block.glass.blockID);
                betaRules(w, p);
            }
        }
    }

    private static java.util.Map<String, String> rulesBeta;

    private static ItemStack craft(WorldServer w, EntityPlayerMP p, ItemStack... in) {
        InventoryCrafting m = new ContainerWorkbench(p.inventory, w, 0, 0, 0).craftMatrix;
        for (int i = 0; i < in.length; i++) {
            m.setInventorySlotContents(i, in[i]);
        }
        return CraftingManager.getInstance().findMatchingRecipe(m, w);
    }

    private static boolean is(ItemStack s, int id, int n) {
        return s != null && s.itemID == id && s.stackSize == n;
    }

    /** A door of a Beta world, facing each way and open or shut, keeps its place: the lower half as it is, the hinge where it was. */
    private static boolean oldDoors(WorldServer w) {
        NBTTagCompound old = new NBTTagCompound(), now = new NBTTagCompound();
        byte[] blocks = new byte[32768], data = new byte[16384];
        for (int m = 0; m < 8; m++) {
            for (int up = 0; up < 2; up++) {
                int at = m << 11 | 3 << 7 | 64 + up, v = m | up << 3;
                blocks[at] = (byte) Block.doorWood.blockID;
                data[at >> 1] |= (at & 1) == 0 ? v : v << 4;
            }
        }
        old.setByteArray("Blocks", blocks);
        old.setByteArray("Data", data);
        old.setByteArray("SkyLight", new byte[16384]);
        old.setByteArray("BlockLight", new byte[16384]);
        old.setByteArray("HeightMap", new byte[256]);
        ChunkLoader.convertToAnvilFormat(ChunkLoader.load(old), now, w.getWorldChunkManager());
        NBTTagCompound s = (NBTTagCompound) now.getTagList("Sections").tagAt(0);
        NibbleArray d = new NibbleArray(s.getByteArray("Data"), 4);
        boolean ok = s.getByte("Y") == 4;
        for (int m = 0; m < 8; m++) {
            ok &= d.get(m, 0, 3) == m && d.get(m, 1, 3) == 8;
        }
        return ok;
    }

    /** Chests without a direction, as Beta had them, look away from the wall beside them; both halves of a double one the same way. */
    private static boolean oldChests(WorldServer w, int x, int y, int z) {
        int[][] wall = {{0, -1, 3}, {0, 1, 2}, {-1, 0, 5}, {1, 0, 4}};
        boolean ok = true;
        for (int i = 0; i < 5; i++) {
            int[] s = wall[Math.min(i, 3) == i ? i : 1];
            int wide = i == 4 ? 2 : 1, cx = x + i * 6;
            for (int k = 0; k < wide; k++) {
                w.setBlock(cx + k + s[0], y, z + s[1], Block.stone.blockID, 0, 2);
                w.setBlock(cx + k, y, z, Block.chest.blockID, 0, 2);
            }
            for (int k = 0; k < wide; k++) {
                w.setBlockMetadataWithNotify(cx + k, y, z, 0, 2);
            }
            for (int k = 0; k < wide; k++) {
                w.getBlockTileEntity(cx + k, y, z).updateEntity();
            }
            for (int k = 0; k < wide; k++) {
                ok &= w.getBlockMetadata(cx + k, y, z) == s[2];
                w.setBlockToAir(cx + k, y, z);
                w.setBlockToAir(cx + k + s[0], y, z + s[1]);
            }
        }
        return ok;
    }

    /** Every rule of Game Style: Beta, on and then off again. */
    private static void betaRules(WorldServer w, EntityPlayerMP p) {
        ItemStack stone = new ItemStack(Block.stone), paper = new ItemStack(Item.paper), glass = new ItemStack(Block.glass), pl = new ItemStack(Block.planks);
        for (int on = 1; on >= 0; on--) {
            boolean beta = on == 1;
            String how = beta ? "beta " : "beta off: ";
            for (String r : McplusBeta.RULES) {
                run(p, "/gamerule " + r + " " + beta);
            }
            check(how + "recipes", "ran", is(craft(w, p, stone, null, null, stone), Block.stoneButton.blockID, 1) == beta && (craft(w, p, stone) == null) == beta && is(craft(w, p, paper, null, null, paper, null, null, paper), Item.book.itemID, 1) == beta
                && (craft(w, p, glass, glass, glass, glass, glass, glass) == null) == beta && is(craft(w, p, pl, pl, pl), beta ? Block.stoneSingleSlab.blockID : Block.woodSingleSlab.blockID, beta ? 3 : 6)
                && is(craft(w, p, new ItemStack(Block.wood, 1, 2)), Block.planks.blockID, 4) && craft(w, p, new ItemStack(Block.wood, 1, 2)).getItemDamage() == (beta ? 0 : 2) && is(craft(w, p, pl, null, null, pl), Item.stick.itemID, 4));
            EntityEnderman late = new EntityEnderman(w);
            late.setPosition(p.posX, p.posY + 1.0, p.posZ);
            check(how + "later mobs", "ran", w.spawnEntityInWorld(late) != beta);
            late.setDead();
            boolean plain = true;
            for (int i = 0; i < 300; i++) {
                EntityZombie z = new EntityZombie(w);
                z.setPosition(p.posX, p.posY + 1.0, p.posZ);
                z.onSpawnWithEgg(null);
                plain &= !z.isChild() && !z.isVillager() && z.getMaxHealth() == 20.0F && z.getCurrentItemOrArmor(0) == null && z.getCurrentItemOrArmor(3) == null && z.getEntityAttribute(SharedMonsterAttributes.attackDamage).getAttributeValue() == 5.0;
            }
            check(how + "plain zombies", "ran", plain == beta);
            boolean feathers = false, rest = false;
            for (Object o : w.loadedEntityList) {
                if (o instanceof EntityItem) {
                    ((Entity) o).setDead(); // (what the player dropped by dying)
                }
            }
            for (int i = 0; i < 20; i++) {
                EntityZombie z = new EntityZombie(w);
                z.setPosition(p.posX, p.posY + 1.0, p.posZ);
                z.onDeath(DamageSource.generic);
            }
            for (Object o : w.loadedEntityList) {
                if (o instanceof EntityItem && !((Entity) o).isDead) {
                    boolean f = ((EntityItem) o).getEntityItem().itemID == Item.feather.itemID;
                    feathers |= f;
                    rest |= !f;
                    ((Entity) o).setDead();
                }
            }
            check(how + "mob drops", "ran", feathers == beta && rest != beta);
            p.inventory.mainInventory[p.inventory.currentItem] = new ItemStack(Item.bow);
            p.inventory.mainInventory[20] = new ItemStack(Item.arrow, 5);
            Item.bow.onItemRightClick(p.getHeldItem(), w, p);
            check(how + "bow", "ran", p.inventory.mainInventory[20].stackSize == (beta ? 4 : 5) && count(w, EntityArrow.class) == on);
            if (beta) {
                ItemStack bow = p.getHeldItem();
                for (Enchantment e : new Enchantment[] {Enchantment.flame, Enchantment.power, Enchantment.infinity}) {
                    bow.addEnchantment(e, 1);
                }
                Item.bow.onItemRightClick(bow, w, p);
                boolean fire = false;
                for (Object o : w.loadedEntityList) {
                    fire |= o instanceof EntityArrow && ((EntityArrow) o).isBurning() && ((EntityArrow) o).getDamage() > 3.8 && ((EntityArrow) o).canBePickedUp == 2;
                }
                check(how + "enchanted bow", "ran", fire && p.inventory.mainInventory[20].stackSize == 4);
            }
            p.clearItemInUse();
            for (Object o : w.loadedEntityList) {
                if (o instanceof EntityArrow) {
                    ((Entity) o).setDead();
                }
            }
            for (int i = 0; i < 4; i++) {
                Item a = new Item[] {Item.bootsIron, Item.legsIron, Item.plateIron, Item.helmetIron}[i];
                p.inventory.armorInventory[i] = new ItemStack(a, 1, a.getMaxDamage() / 2);
            }
            check(how + "armour and swords", "ran", (beta ? p.getTotalArmorValue() > 8 && p.getTotalArmorValue() < 13 : p.getTotalArmorValue() == 15) && McplusBeta.hit(new ItemStack(Item.swordDiamond)) == 10.0F && McplusBeta.hit(null) == 1.0F);
            p.inventory.armorInventory = new ItemStack[4];
            int x = MathHelper.floor_double(p.posX), z = MathHelper.floor_double(p.posZ);
            w.setBlock(x, 180, z, Block.tilledField.blockID, 7, 2);
            w.setBlock(x, 181, z, Block.crops.blockID, 0, 2);
            ItemDye.func_96604_a(new ItemStack(Item.dyePowder, 1, 15), w, x, 181, z);
            boolean grown = w.getBlockMetadata(x, 181, z) == 7;
            for (int i = 0; i < 60; i++) {
                if (w.getBlockId(x, 180, z) == Block.tilledField.blockID) {
                    Block.tilledField.onEntityWalking(w, x, 180, z, p);
                }
            }
            EntityCow cow = new EntityCow(w);
            p.inventory.mainInventory[p.inventory.currentItem] = new ItemStack(Item.wheat);
            cow.interact(p);
            check(how + "farming", "ran", grown == beta && (w.getBlockId(x, 180, z) == Block.dirt.blockID) == beta && cow.isInLove() != beta);
            w.setBlock(x, 181, z, 0, 0, 2);
            w.setBlock(x, 180, z, 0, 0, 2);
            int log = Block.wood.onBlockPlaced(w, x, 181, z, 4, 0.5F, 0.8F, 0.5F, 1), slab = Block.stoneSingleSlab.onBlockPlaced(w, x, 181, z, 0, 0.5F, 0.0F, 0.5F, 3), stairs = Block.stairsCobblestone.onBlockPlaced(w, x, 181, z, 2, 0.5F, 0.8F, 0.5F, 0);
            w.setBlock(x, 180, z, Block.stone.blockID, 0, 2);
            w.setBlock(x, 181, z, Block.fence.blockID, 0, 2);
            w.setBlock(x + 1, 181, z, Block.stairsCobblestone.blockID, 0, 2);
            w.setBlock(x + 2, 181, z, Block.stairsCobblestone.blockID, 2, 2);
            check(how + "building", "ran", log == (beta ? 1 : 5) && slab == (beta ? 3 : 11) && stairs == (beta ? 0 : 4) && ((BlockFence) Block.fence).canConnectFenceTo(w, x, 180, z) != beta && ((BlockFence) Block.fence).canConnectFenceTo(w, x, 181, z)
                && Block.fence.canPlaceBlockAt(w, x, 182, z) && Block.fence.canPlaceBlockAt(w, x + 3, 181, z) != beta
                && wide(w, x + 1, z) == beta);
            for (int i = 0; i < 3; i++) {
                w.setBlock(x + i, 181, z, 0, 0, 2);
            }
            w.setBlock(x, 180, z, 0, 0, 2);
            ItemStack left = McplusBeta.left(Block.stairsCobblestone, new ItemStack(Block.stairsCobblestone));
            check(how + "block drops", "ran", left.itemID == (beta ? Block.cobblestone.blockID : Block.stairsCobblestone.blockID) && (McplusBeta.left(Block.bookShelf, new ItemStack(Item.book)) == null) == beta);
            check(how + "nightmares", "ran", nightmare(w, p, x, z) == beta);
        }
        int x = MathHelper.floor_double(p.posX), z = MathHelper.floor_double(p.posZ);
        ChunkCoordinates was = p.getBedLocation();
        w.setBlock(x, (int) p.posY + 1, z, Block.bed.blockID, 8, 2);
        run(p, "/gamerule " + McplusModes.NO_SLEEP + " true");
        Block.bed.onBlockActivated(w, x, (int) p.posY + 1, z, p, 1, 0.5F, 0.5F, 0.5F);
        ChunkCoordinates now = p.getBedLocation();
        check("sleeping turned off", "ran", !p.isPlayerSleeping() && now != null && now.posX == x && now.posZ == z);
        run(p, "/gamerule " + McplusModes.NO_SLEEP + " false");
        w.setBlock(x, (int) p.posY + 1, z, 0, 0, 2);
        p.setSpawnChunk(was, false);
        modeRules(w, p);
        check("search in submenus, not found:" + searchBad, "ran", "".equals(searchBad));
    }

    /** Asleep in a dark closed room in the sky: whether a monster comes. */
    private static boolean nightmare(WorldServer w, EntityPlayerMP p, int x, int z) {
        double px = p.posX, py = p.posY, pz = p.posZ;
        int hard = w.difficultySetting;
        for (int on = 1; on >= 0; on--) {
            for (int i = -9; i <= 9; i++) {
                for (int k = -9; k <= 9; k++) {
                    for (int y = 190; y <= 194; y++) {
                        boolean wall = Math.abs(i) == 9 || Math.abs(k) == 9 || y == 190 || y == 194;
                        w.setBlock(x + i, y, z + k, on == 1 && wall ? Block.stone.blockID : 0, 0, 2);
                    }
                }
            }
            if (on == 0) {
                break;
            }
            w.setBlock(x, 191, z, Block.bed.blockID, 8, 2);
            w.setBlock(x, 191, z - 1, Block.bed.blockID, 0, 2);
            w.difficultySetting = 2;
            boolean came = false;
            for (int i = 0; i < 40 && !came; i++) {
                p.playerLocation = new ChunkCoordinates(x, 191, z);
                p.sleeping = true;
                came = McplusBeta.nightmare(w);
            }
            boolean woken = !p.sleeping;
            p.sleeping = false;
            p.playerLocation = null;
            for (Object o : new java.util.ArrayList<Object>(w.loadedEntityList)) {
                if (o instanceof EntityMob) {
                    ((Entity) o).setDead();
                }
            }
            w.difficultySetting = hard;
            p.setPositionAndUpdate(px, py, pz);
            nightmareCame = came && woken;
        }
        return nightmareCame;
    }

    /** Whether the upper half of the stairs there is straight. */
    private static boolean wide(World w, int x, int z) {
        BlockStairs b = (BlockStairs) Block.stairsCobblestone;
        b.func_82542_g(w, x, 181, z);
        return b.getBlockBoundsMinX() == 0.5 && b.getBlockBoundsMaxZ() - b.getBlockBoundsMinZ() == 1.0;
    }

    private static boolean nightmareCame;
    private static volatile String searchBad;
    private static int rulesShown;

    /** The newer rules of McplusModes, on and off again. */
    private static void modeRules(WorldServer w, EntityPlayerMP p) {
        double y = p.posY + 1.0;
        for (int on = 1; on >= 0; on--) {
            boolean yes = on == 1;
            String how = yes ? "rule " : "rule off: ";
            for (String r : new String[] {McplusModes.ARMOUR, McplusModes.JOCKEYS, McplusModes.GEAR, McplusModes.ENCHANT, McplusModes.NO_BABIES, McplusModes.DOGS}) {
                run(p, "/gamerule " + r + " " + yes);
            }
            boolean armour = true, child = false, riders = true, magic = true;
            int diamond = 0, cheap = 0, sets = 0;
            for (int i = 0; i < 200; i++) {
                EntityLiving z = i % 3 == 0 ? new EntitySkeleton(w) : i % 3 == 1 ? new EntityPigZombie(w) : new EntityZombie(w);
                z.setPosition(p.posX, y, p.posZ);
                z.onSpawnWithEgg(null);
                for (int s = 0; s < 5; s++) {
                    ItemStack it = z.getCurrentItemOrArmor(s);
                    armour &= s == 0 && i % 3 == 2 || it != null;
                    magic &= it == null || it.isItemEnchanted();
                    for (Object id : it == null ? java.util.Collections.emptySet() : EnchantmentHelper.getEnchantments(it).keySet()) {
                        magic &= Enchantment.enchantmentsList[(Integer) id].canApply(it);
                    }
                    if (s > 0 && it != null && it.getItem() instanceof ItemArmor) {
                        EnumArmorMaterial m = ((ItemArmor) it.getItem()).getArmorMaterial();
                        diamond += m == EnumArmorMaterial.DIAMOND ? 1 : 0;
                        cheap += m == EnumArmorMaterial.CLOTH || m == EnumArmorMaterial.GOLD || m == EnumArmorMaterial.CHAIN ? 1 : 0;
                    }
                }
                boolean set = true;
                for (int s = 1; s < 5; s++) {
                    ItemStack it = z.getCurrentItemOrArmor(s), first = z.getCurrentItemOrArmor(1);
                    set &= it != null && it.getItem() instanceof ItemArmor && ((ItemArmor) it.getItem()).getArmorMaterial() == ((ItemArmor) first.getItem()).getArmorMaterial();
                }
                sets += set ? 1 : 0;
                child |= z.isChild();
                if (i < 10) {
                    EntitySpider s = i % 2 == 0 ? new EntitySpider(w) : new EntityCaveSpider(w);
                    s.setPosition(p.posX, y, p.posZ);
                    s.onSpawnWithEgg(null);
                    riders &= s.riddenByEntity instanceof EntitySkeleton;
                    if (s.riddenByEntity != null) {
                        s.riddenByEntity.setDead();
                    }
                }
            }
            check(how + "armoured mobs", "ran", armour == yes);
            check(how + "mob enchantments", "ran", magic == yes);
            if (yes) {
                line("cmds: of 800 pieces " + diamond + " diamond, " + cheap + " leather, gold or chain; " + sets + " full sets among 200 mobs");
                check("armour mixed", "ran", diamond < 48 && cheap > 600 && sets < 24);
            }
            check(how + "baby zombies", "ran", child != yes);
            check(how + "spider jockeys", "ran", riders == yes);
            EntityZombie z = new EntityZombie(w);
            z.setPosition(p.posX, y, p.posZ);
            z.setCurrentItemOrArmor(4, new ItemStack(Item.helmetDiamond));
            z.setCurrentItemOrArmor(3, new ItemStack(Item.plateDiamond));
            z.equipmentDropChances[3] = 2.0F; // (as if picked up)
            z.setCurrentItemOrArmor(2, new ItemStack(Item.legsDiamond));
            z.setCurrentItemOrArmor(1, new ItemStack(Item.bootsDiamond));
            int worn = 0;
            boolean whole = false;
            z.onDeath(DamageSource.generic);
            boolean helmet = false;
            for (Object o : new java.util.ArrayList<Object>(w.loadedEntityList)) {
                if (o instanceof EntityItem && !((Entity) o).isDead) {
                    helmet |= ((EntityItem) o).getEntityItem().itemID == Item.helmetDiamond.itemID;
                    whole |= ((EntityItem) o).getEntityItem().itemID == Item.plateDiamond.itemID && ((EntityItem) o).getEntityItem().getItemDamage() == 0;
                    worn += ((EntityItem) o).getEntityItem().isItemDamaged() ? 1 : 0;
                    ((Entity) o).setDead();
                }
            }
            check(how + "mobs drop gear", "ran", helmet == yes && whole && (!yes || worn >= 2));
            EntityWolf dog = new EntityWolf(w);
            dog.setAttackTarget(p);
            check(how + "peaceful dogs", "ran", (dog.getAttackTarget() == null) == yes && !dog.isAngry() == yes);
        }
        GameRules old = new GameRules();
        NBTTagCompound saved = new NBTTagCompound();
        saved.setString("betaCombat", "true");
        old.readGameRulesFromNBT(saved);
        check("old Beta Combat worlds", "ran", old.getGameRuleBooleanValue(McplusBeta.BOWS) && old.getGameRuleBooleanValue(McplusBeta.NO_CRITS) && old.getGameRuleBooleanValue(McplusBeta.ARMOUR) && old.getGameRuleBooleanValue(McplusBeta.DAMAGE) && !old.hasRule("betaCombat"));
        ItemStack[] had = p.inventory.mainInventory.clone();
        int level = p.experienceLevel;
        String[] kinds = {"", McplusModes.KEEP_ITEMS, McplusModes.KEEP_XP, "keepInventory"};
        for (int i = 0; i < 4; i++) {
            if (i > 0) {
                run(p, "/gamerule " + kinds[i] + " true");
            }
            p.inventory.mainInventory[0] = new ItemStack(Item.diamond, 3);
            p.experienceLevel = 7;
            EntityPlayerMP q = new EntityPlayerMP(MinecraftServer.getServer(), w, p.getCommandSenderName(), new ItemInWorldManager(w));
            q.clonePlayer(p, false);
            boolean items = q.inventory.mainInventory[0] != null, xp = q.experienceLevel == 7;
            check("death keeps " + (i == 0 ? "nothing" : kinds[i]), "ran", items == (i == 1 || i == 3) && xp == (i > 1) && McplusModes.keepsItems(w) == items && (p.getExperiencePoints(p) == 0) == xp);
            if (i > 0) {
                run(p, "/gamerule " + kinds[i] + " false");
            }
        }
        p.inventory.mainInventory = had;
        p.experienceLevel = level;
    }

    private static void searches() {
        String bad = "";
        for (String q : new String[] {"lamp shadow softness", "light fog", "day gamma", "shadow distance", "night window", "antialiasing", "minimap"}) {
            bad += GuiMcplusOptions.testSearch(q).isEmpty() == q.equals("minimap") ? "" : " " + q;
        }
        searchBad = bad + (GuiMcplusOptions.testSearch("reset to defaults").isEmpty() ? "" : " resets");
    }

    private static int editX, editZ, editStep;
    private static long editAt;

    private static int boxX, boxZ;

    /** A closed stone brick room in the sky with chests and lit furnaces among torches and glowstone. */
    private static void buildBoxRoom() {
        Minecraft mc = Minecraft.getMinecraft();
        boxX = MathHelper.floor_double(mc.thePlayer.posX);
        boxZ = MathHelper.floor_double(mc.thePlayer.posZ);
        final WorldServer w = MinecraftServer.getServer().worldServers[0];
        final int x = boxX, z = boxZ;
        w.mcplusTasks.add(() -> {
            for (int ix = -6; ix <= 6; ix++) {
                for (int iz = -5; iz <= 5; iz++) {
                    for (int iy = 199; iy <= 205; iy++) {
                        boolean wall = ix == -6 || ix == 6 || iz == -5 || iz == 5 || iy == 199 || iy == 205;
                        w.setBlock(x + ix, iy, z + iz, wall ? Block.stoneBrick.blockID : 0, 0, 3);
                    }
                }
            }
            // left to right on screen (+x to -x): a row against the back wall, torches on the side walls
            int[] tables = {4, 1};
            for (int t : tables) {
                w.setBlock(x + t, 200, z + 4, Block.workbench.blockID, 0, 3);
            }
            for (int c : new int[] {3, 2, 0, -1, -3, -4}) {
                w.setBlock(x + c, 200, z + 4, Block.chest.blockID, 2, 3);
            }
            for (int c : new int[] {3, 0, -3}) {
                w.setBlockMetadataWithNotify(x + c, 200, z + 4, 2, 3);
                w.setBlockMetadataWithNotify(x + c - 1, 200, z + 4, 2, 3);
            }
            w.setBlock(x - 2, 200, z + 4, Block.planks.blockID, 0, 3); // wood like the chests, to compare their light with
            w.setBlock(x - 5, 201, z + 2, Block.torchWood.blockID, 1, 3);
            w.setBlock(x + 5, 201, z - 1, Block.torchWood.blockID, 2, 3);
            w.setBlock(x + 4, 200, z + 1, Block.furnaceBurning.blockID, 2, 3); // for the furnace's light
            w.setBlockMetadataWithNotify(x + 4, 200, z + 1, 2, 3);
            w.setBlock(x - 4, 200, z + 1, Block.torchRedstoneActive.blockID, 5, 3);
        });
    }

    private static void next(int p) {
        phase = p;
        phaseStart = System.currentTimeMillis();
    }

    /** .dlc + .packroom: what is put together from a newer pack's pictures (chests, beds), and some blocks and mobs, in front of the player. */
    private static void packRoom(Minecraft mc) {
        final WorldServer w = mc.getIntegratedServer().worldServerForDimension(0);
        final int x = 20, y = 150, z = 20;
        mc.thePlayer.sendChatMessage("/tp " + (x + 0.5) + " " + (y + 1) + " " + (z + 0.5));
        mc.thePlayer.capabilities.isFlying = true;
        mc.thePlayer.rotationYaw = 0.0F;
        mc.thePlayer.rotationPitch = 22.0F;
        w.mcplusTasks.add(() -> {
            w.setWorldTime(6000L);
            for (int i = -7; i <= 7; i++) {
                for (int k = -2; k <= 9; k++) {
                    w.setBlock(x + i, y, z + k, Block.grass.blockID, 0, 2);
                }
            }
            w.setBlock(x - 4, y + 1, z + 4, Block.chest.blockID, 2, 2);
            w.setBlock(x - 2, y + 1, z + 4, Block.chest.blockID, 2, 2);
            w.setBlock(x - 1, y + 1, z + 4, Block.chest.blockID, 2, 2);
            w.setBlock(x + 1, y + 1, z + 4, Block.enderChest.blockID, 2, 2);
            w.setBlock(x + 3, y + 1, z + 3, Block.bed.blockID, 2, 2);
            w.setBlock(x + 3, y + 1, z + 2, Block.bed.blockID, 10, 2);
            w.setBlock(x + 5, y + 1, z + 4, Block.signPost.blockID, 8, 2);
            int[] row = {Block.stone.blockID, Block.cobblestone.blockID, Block.planks.blockID, Block.wood.blockID, Block.bookShelf.blockID, Block.workbench.blockID, Block.furnaceIdle.blockID, Block.oreDiamond.blockID,
                Block.brick.blockID, Block.tnt.blockID, Block.glass.blockID, Block.blockGold.blockID, Block.leaves.blockID, Block.melon.blockID};
            for (int i = 0; i < row.length; i++) {
                w.setBlock(x - 7 + i, y + 1, z + 8, row[i], row[i] == Block.furnaceIdle.blockID ? 2 : 0, 2);
            }
            String[] mobs = {"Pig", "Cow", "Sheep", "Creeper", "Spider", "VillagerGolem", "Skeleton", "Zombie"};
            for (int i = 0; i < mobs.length; i++) {
                EntityLiving e = (EntityLiving) EntityList.createEntityByName(mobs[i], w);
                e.setLocationAndAngles(x - 6 + i * 1.7, y + 1, z + 6, 180.0F, 0.0F);
                e.rotationYawHead = e.renderYawOffset = 180.0F;
                e.getEntityAttribute(SharedMonsterAttributes.movementSpeed).setAttribute(0.0);
                w.spawnEntityInWorld(e);
            }
        });
    }

    private static long elapsed() {
        return System.currentTimeMillis() - phaseStart;
    }

    /** .order=1: notes which chunk columns around the player are on screen now (received and their meshes built). */
    private static void orderSample(Minecraft mc) {
        int rd = mc.gameSettings.mcplusRenderChunks;
        long now = System.currentTimeMillis() - orderStart;
        if (orderScreenGone < 0 && mc.currentScreen == null) {
            orderScreenGone = now;
        }
        Chunk c0 = mc.theWorld.getChunkFromChunkCoords(orderCx, orderCz);
        if (orderGot < 0 && c0 != null && !c0.isEmpty()) {
            orderGot = now;
        }
        WorldRenderer w0 = mc.renderGlobal.mcplusRendererAt(orderCx * 16, MathHelper.floor_double(mc.thePlayer.posY), orderCz * 16);
        if (orderBuilt < 0 && orderGot >= 0 && w0 != null && !w0.needsUpdate) {
            orderBuilt = now;
        }
        for (int dx = -rd; dx <= rd; dx++) {
            for (int dz = -rd; dz <= rd; dz++) {
                if (dx * dx + dz * dz > rd * rd) {
                    continue;
                }
                long key = ChunkCoordIntPair.chunkXZ2Int(dx, dz);
                if (orderShown.containsKey(key)) {
                    continue;
                }
                int cx = orderCx + dx, cz = orderCz + dz;
                Chunk c = mc.theWorld.getChunkFromChunkCoords(cx, cz);
                if (c == null || c.isEmpty()) {
                    continue;
                }
                int top = c.getTopFilledSegment() + 16;
                boolean ok = true;
                int seen = 0;
                for (int y = 0; y < Math.max(16, top) && ok; y += 16) {
                    WorldRenderer w = mc.renderGlobal.mcplusRendererAt(cx * 16, y, cz * 16);
                    if (w != null && !w.isInFrustum) {
                        continue; // only what is on screen
                    }
                    seen++;
                    ok = w != null && !w.needsUpdate && w.mcplusFade() >= 0.999F;
                }
                if (seen > 0) {
                    orderSeen.add(key);
                }
                if (ok && seen > 0) {
                    orderShown.put(key, now);
                }
            }
        }
    }

    /** .order=1: prints by ring (chunks away) when the columns showed: earliest, median, latest, missing. */
    private static void orderReport(Minecraft mc) {
        int rd = mc.gameSettings.mcplusRenderChunks;
        StringBuilder sb = new StringBuilder("player's chunk: received " + orderGot + " ms, built " + orderBuilt + " ms, loading screen gone " + orderScreenGone + " ms" + nl()
            + "chunks on screen after entering the world, by distance (ms: first/median/last, missing):");
        for (int ring = 0; ring <= rd; ring++) {
            java.util.List<Long> t = new java.util.ArrayList<Long>();
            int missing = 0;
            for (int dx = -rd; dx <= rd; dx++) {
                for (int dz = -rd; dz <= rd; dz++) {
                    double d = Math.sqrt(dx * dx + dz * dz);
                    if ((int) Math.round(d) != ring || d > rd) {
                        continue;
                    }
                    Long v = orderShown.get(ChunkCoordIntPair.chunkXZ2Int(dx, dz));
                    if (v == null && !orderSeen.contains(ChunkCoordIntPair.chunkXZ2Int(dx, dz))) {
                        continue; // never on screen
                    }
                    if (v == null) {
                        missing++;
                    } else {
                        t.add(v);
                    }
                }
            }
            java.util.Collections.sort(t);
            sb.append(nl()).append("  ").append(ring).append(": ");
            sb.append(t.isEmpty() ? "-" : t.get(0) + "/" + t.get(t.size() / 2) + "/" + t.get(t.size() - 1)).append(missing > 0 ? ", " + missing + " missing" : "");
        }
        line(sb.toString());
    }

    private static String nl() {
        return System.lineSeparator();
    }

    /** The sound thread's answers against the sound system's own: a loop, a click and a record, then all stopped. */
    private static void soundThread(Minecraft mc, int step) {
        try {
            McplusSoundThread t = (McplusSoundThread) field(mc.sndManager, "sndSystem");
            paulscode.sound.SoundSystem real = (paulscode.sound.SoundSystem) field(t, "sound");
            String[] names = {"t_loop", "t_click", "t_record"};
            if (step == 0) {
                SoundPoolEntry click = ((SoundPool) field(mc.sndManager, "soundPoolSounds")).getRandomSoundFromSoundPool("random.click");
                SoundPoolEntry record = ((SoundPool) field(mc.sndManager, "soundPoolStreaming")).getRandomSoundFromSoundPool("13");
                t.newSource(true, names[0], click.getSoundUrl(), click.getSoundName(), false, 0, 0, 0, 0, 0);
                t.setLooping(names[0], true);
                t.newSource(true, names[1], click.getSoundUrl(), click.getSoundName(), false, 0, 0, 0, 0, 0);
                t.newStreamingSource(true, names[2], record.getSoundUrl(), record.getSoundName(), false, 0, 0, 0, 0, 0);
                for (String n : names) {
                    t.setVolume(n, 0.0001F);
                    t.play(n);
                }
            } else if (step == 2) {
                t.stop(names[0]);
                t.stop(names[2]);
            }
            StringBuilder b = new StringBuilder();
            for (String n : names) {
                t.playing(n); // asks; the answer comes a moment later
            }
            Thread.sleep(300L);
            boolean ok = true;
            for (int i = 0; i < 3; i++) {
                boolean want = step == 0 || step == 1 && i != 1;
                boolean says = t.playing(names[i]), is = real.playing(names[i]);
                ok &= says == want && (step == 0 || is == want);
                b.append(' ').append(names[i]).append(' ').append(says).append('/').append(is);
            }
            line("sound thread " + step + ": " + (ok ? "PASS" : "FAIL") + b);
        } catch (Exception e) {
            line("sound thread: FAIL " + e);
        }
    }

    private static boolean rightClickDips(Minecraft mc) {
        try {
            java.lang.reflect.Method m = Minecraft.class.getDeclaredMethod("clickMouse", int.class);
            m.setAccessible(true);
            m.invoke(mc, 1);
            return (Float) field(mc.entityRenderer.itemRenderer, "equippedProgress") == 0.0F;
        } catch (Exception e) {
            line("right click: FAIL " + e);
            return false;
        }
    }

    private static Object field(Object of, String name) throws Exception {
        java.lang.reflect.Field f = of.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(of);
    }

    /** Client thread, once per client tick. */
    public static void clientTick(Minecraft mc) {
        if (CMDS && searchBad == null && mc.theWorld != null) {
            searches();
        }
        if (!ENABLED) {
            return;
        }
        ticks++;
        if (SNDRACE) {
            // two reloads right at the start, while the sound system is still starting (crashed first starts)
            if (ticks == 1) {
                mc.refreshResources();
                mc.refreshResources();
            } else if (ticks == 200) {
                boolean ok = mc.sndManager.mcplusLoaded();
                line("sndrace: " + (ok ? "PASS" : "FAIL") + " sound loaded " + ok);
                soundThread(mc, 0);
            } else if (ticks == 280) {
                soundThread(mc, 1);
            } else if (ticks == 320) {
                soundThread(mc, 2);
                write(mc);
                mc.shutdown();
            }
            return;
        }
        try {
            switch (phase) {
                case 0:
                    if (SPLASH && splashTest(mc)) {
                        break;
                    }
                    if (MENUPANO && menuStep < 99 && mc.currentScreen != null && !(mc.currentScreen instanceof GuiMcplusSplash)) {
                        menuPanoTest(mc);
                        break;
                    }
                    if (mc.currentScreen instanceof GuiMainMenu) {
                        if (flag("mcplus.autotest.reset")) {
                            line("settings at start: preset " + McplusOptionPages.presetName() + ", GUI scale " + mc.gameSettings.guiScale + ", window " + McplusOptions.windowMode + ", mipmaps " + McplusOptions.mipmaps + ", particles " + mc.gameSettings.particleSetting);
                            McplusOptionPages.resetVideo();
                            line("after Reset Video Settings: preset " + McplusOptionPages.presetName() + ", GUI scale " + mc.gameSettings.guiScale + ", window " + McplusOptions.windowMode + ", mipmaps " + McplusOptions.mipmaps + ", particles " + mc.gameSettings.particleSetting);
                        }
                        if (mc.mcplusGetWindowMode() == 1) {
                            mc.mcplusSetWindowMode(2); // exclusive fullscreen renders nothing while minimised
                        }
                        mc.gameSettings.pauseOnLostFocus = false;
                        mc.gameSettings.limitFramerate = 0;
                        mc.gameSettings.enableVsync = false;
                        mc.gameSettings.renderDistance = Integer.getInteger("mcplus.autotest.rd", 1);
                        mc.gameSettings.mcplusRenderChunks = Integer.getInteger("mcplus.autotest.chunks", new int[]{12, 8, 4, 2}[mc.gameSettings.renderDistance & 3]);
                        org.lwjgl.opengl.Display.setVSyncEnabled(false);
                        deleteDir(new File(mc.mcDataDir, "saves/mcplus-autotest"));
                        WorldSettings ws = new WorldSettings(Long.getLong("mcplus.autotest.seed", 4242424242L), EnumGameType.CREATIVE, true, false, autotestWorldType()).enableCommands();
                        if (flag("mcplus.autotest.diverse")) {
                            ws.func_82750_a(McplusDiverse.OPTION);
                        }
                        line("java " + System.getProperty("java.version") + ", max heap " + Runtime.getRuntime().maxMemory() / 1048576 + " MB, render distance " + mc.gameSettings.mcplusRenderChunks + " chunks");
                        String copy = System.getProperty("mcplus.autotest.copyworld");
                        if (copy != null) {
                            // a copy of one of the player's worlds (theirs stays untouched)
                            try {
                                java.nio.file.Path from = new File(mc.mcDataDir, "saves/" + copy).toPath(), to = new File(mc.mcDataDir, "saves/mcplus-autotest").toPath();
                                try (java.util.stream.Stream<java.nio.file.Path> all = java.nio.file.Files.walk(from)) {
                                    for (java.nio.file.Path p : (Iterable<java.nio.file.Path>) all::iterator) {
                                        if (!p.getFileName().toString().equals("session.lock")) {
                                            java.nio.file.Files.copy(p, to.resolve(from.relativize(p).toString()));
                                        }
                                    }
                                }
                                java.nio.file.Path pl = to.resolve("players/Player.dat"); // where the player stood
                                if (java.nio.file.Files.exists(pl)) {
                                    java.nio.file.Files.copy(pl, to.resolve("players/" + mc.getSession().getUsername() + ".dat"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                                }
                            } catch (java.io.IOException e) {
                                throw new RuntimeException(e);
                            }
                            ws = null;
                        }
                    if (Boolean.getBoolean("mcplus.autotest.beta")) { // as Game Style: Beta makes it
                        GuiMcplusGameRules.style(McplusCheats.pending = McplusCheats.defaults(), true);
                    }
                        mc.launchIntegratedServer("mcplus-autotest", "mcplus-autotest", ws);
                        next(1);
                    }
                    break;
                case 1:
                    if (mc.thePlayer != null && mc.theWorld != null && mc.getIntegratedServer() != null) {
                        line("world loaded in " + elapsed() + " ms");
                        orderStart = System.currentTimeMillis();
                        orderCx = MathHelper.floor_double(mc.thePlayer.posX) >> 4;
                        orderCz = MathHelper.floor_double(mc.thePlayer.posZ) >> 4;
                        next(2);
                    } else if (elapsed() > 120000) {
                        fail("world did not load");
                    }
                    break;
                case 2:
                    if (SPLASH && !splashMusicChecked && elapsed() > 1000) {
                        splashMusicChecked = true;
                        line("menu music stopped on entering the world: " + (mc.sndManager.mcplusMusicPlaying() ? "FAIL" : "PASS"));
                    }
                    if (ORDER) {
                        orderSample(mc);
                        long[] shotAt = {500, 1000, 2000, 3500, 6000};
                        for (int i = 0; i < shotAt.length; i++) {
                            if ((orderShots & 1 << i) == 0 && elapsed() >= shotAt[i]) {
                                orderShots |= 1 << i;
                                wantShot = true;
                                line("load order shot at " + elapsed() + " ms");
                            }
                        }
                        if (elapsed() > 20000) {
                            orderReport(mc);
                            mc.thePlayer.sendChatMessage("/tp " + (MathHelper.floor_double(mc.thePlayer.posX) + 3000) + " 120 " + MathHelper.floor_double(mc.thePlayer.posZ));
                            next(375);
                        }
                        break;
                    }
                    if (elapsed() > 3000 && PADMAP) {
                        mc.displayGuiScreen(new GuiMcplusPadMapping(null));
                        next(151);
                    } else if (elapsed() > 3000 && PRESET >= 0) {
                        long t0 = System.nanoTime();
                        McplusOptionPages.applyPreset(PRESET);
                        line("preset " + PRESET + " applied in " + (System.nanoTime() - t0) / 1000000L + " ms");
                        presetLast = System.currentTimeMillis();
                        next(152);
                    } else if (elapsed() > 3000 && PAINT) {
                        next(360);
                    } else if (elapsed() > 3000 && TAG) {
                        next(370);
                    } else if (elapsed() > 3000 && HELD) {
                        mc.thePlayer.inventory.mainInventory[mc.thePlayer.inventory.currentItem] = new ItemStack(Integer.getInteger("mcplus.autotest.helditem", Block.grass.blockID), 1, 0);
                        mc.thePlayer.rotationPitch = 50.0F;
                        final int fx = MathHelper.floor_double(mc.thePlayer.posX), fy = MathHelper.floor_double(mc.thePlayer.boundingBox.minY), fz = MathHelper.floor_double(mc.thePlayer.posZ);
                        final WorldServer fw = mc.getIntegratedServer().worldServers[0];
                        fw.mcplusTasks.add(() -> { // a clear grass floor to stand on
                            for (int i = 0; i < 49 * 4; i++) {
                                fw.setBlock(fx + i % 7 - 3, fy - 1 + i / 49, fz + i / 7 % 7 - 3, i < 49 ? Block.grass.blockID : 0);
                            }
                        });
                        next(150);
                    } else if (elapsed() > 3000 && PAD) {
                        McplusController.fake = true;
                        next(140);
                    } else if (elapsed() > 3000 && AA) {
                        aaStep = -1;
                        next(398);
                    } else if (elapsed() > 1500 && RDCHANGE) {
                        rdStep = 0;
                        next(397);
                    } else if (elapsed() > 3000 && FARMOBS) {
                        // Mob Distance: 10 pigs on a platform 120 blocks away in the sky
                        occX = MathHelper.floor_double(mc.thePlayer.posX);
                        occZ = MathHelper.floor_double(mc.thePlayer.posZ);
                        final WorldServer w = MinecraftServer.getServer().worldServers[0];
                        final int bx = occX, bz = occZ;
                        w.mcplusTasks.add(() -> {
                            for (int x = 115; x <= 125; x++) {
                                for (int z = -3; z <= 3; z++) {
                                    w.setBlock(bx + x, 119, bz + z, Block.stone.blockID, 0, 3);
                                }
                            }
                            for (int i = 0; i < 10; i++) {
                                EntityPig pig = new EntityPig(w);
                                pig.setLocationAndAngles(bx + 116.5 + i, 120, bz + 0.5, 0.0F, 0.0F);
                                w.spawnEntityInWorld(pig);
                            }
                        });
                        next(395);
                    } else if (elapsed() > 3000 && CLIGHT) {
                        // a closed stone room in the sky with a torch, redstone torch, glowstone, jack o'lantern and lava
                        occX = MathHelper.floor_double(mc.thePlayer.posX);
                        occZ = MathHelper.floor_double(mc.thePlayer.posZ);
                        final WorldServer w = MinecraftServer.getServer().worldServers[0];
                        final int bx = occX, bz = occZ;
                        w.mcplusTasks.add(() -> {
                            for (int x = 2; x <= 20; x++) {
                                for (int y = 195; y <= 205; y++) {
                                    for (int z = -9; z <= 9; z++) {
                                        boolean wall = x == 2 || x == 20 || y == 195 || y == 205 || z == -9 || z == 9;
                                        w.setBlock(bx + x, y, bz + z, wall ? Block.stone.blockID : 0, 0, 2);
                                    }
                                }
                            }
                            w.setBlock(bx + 17, 196, bz - 6, Block.torchWood.blockID, 5, 3);
                            // the redstone torch in its own closed cell beside the room, so only its light is there
                            for (int x = 22; x <= 26; x++) {
                                for (int y = 195; y <= 199; y++) {
                                    for (int z = -2; z <= 2; z++) {
                                        boolean wall = x == 22 || x == 26 || y == 195 || y == 199 || z == -2 || z == 2;
                                        w.setBlock(bx + x, y, bz + z, wall ? Block.stone.blockID : 0, 0, 2);
                                    }
                                }
                            }
                            w.setBlock(bx + 24, 196, bz, Block.torchRedstoneActive.blockID, 5, 3);
                            // a diamond ore alone in a closed cell: it glows faintly cyan with Dynamic Lights on
                            for (int x = 28; x <= 32; x++) {
                                for (int y = 195; y <= 199; y++) {
                                    for (int z = -2; z <= 2; z++) {
                                        boolean wall = x == 28 || x == 32 || y == 195 || y == 199 || z == -2 || z == 2;
                                        w.setBlock(bx + x, y, bz + z, wall ? Block.stone.blockID : 0, 0, 2);
                                    }
                                }
                            }
                            w.setBlock(bx + 30, 196, bz, Block.oreDiamond.blockID, 0, 3);
                            w.setBlock(bx + 10, 194, bz + 7, Block.stone.blockID, 0, 2); // under the lava
                            w.setBlock(bx + 17, 197, bz + 2, Block.glowStone.blockID, 0, 3);
                            w.setBlock(bx + 17, 196, bz + 6, Block.pumpkinLantern.blockID, 0, 3);
                            w.setBlock(bx + 10, 195, bz + 7, Block.lavaStill.blockID, 0, 3);
                            w.setBlock(bx + 10, 195, bz - 7, Block.torchWood.blockID, 0, 3); // replaced by stone later: a light removed
                            w.setBlock(bx + 10, 196, bz - 7, Block.torchWood.blockID, 5, 3);
                            // mobs and a chest by the lights, to see they are coloured too
                            w.setBlock(bx + 15, 196, bz + 4, Block.chest.blockID, 0, 3);
                            EntityPig pig = new EntityPig(w);
                            pig.setLocationAndAngles(bx + 12.5, 196.0, bz + 6.5, 90.0F, 0.0F);
                            pig.func_110163_bv();
                            w.spawnEntityInWorld(pig);
                            EntityChicken ch = new EntityChicken(w);
                            ch.setLocationAndAngles(bx + 13.5, 196.0, bz - 5.5, 90.0F, 0.0F);
                            ch.func_110163_bv();
                            w.spawnEntityInWorld(ch);
                            // a third room, z -30..-12, with only a nether portal against its back wall
                            for (int x = 2; x <= 20; x++) {
                                for (int y = 195; y <= 205; y++) {
                                    for (int z = -30; z <= -12; z++) {
                                        boolean wall = x == 2 || x == 20 || y == 195 || y == 205 || z == -30 || z == -12;
                                        w.setBlock(bx + x, y, bz + z, wall ? Block.stone.blockID : 0, 0, 2);
                                    }
                                }
                            }
                            for (int z = -22; z <= -19; z++) {
                                for (int y = 196; y <= 200; y++) {
                                    boolean frame = z == -22 || z == -19 || y == 196 || y == 200;
                                    w.setBlock(bx + 19, y, bz + z, frame ? Block.obsidian.blockID : Block.portal.blockID, 0, 2);
                                }
                            }
                            // a second room, dark, for dynamic lights
                            for (int x = 2; x <= 20; x++) {
                                for (int y = 195; y <= 205; y++) {
                                    for (int z = 12; z <= 30; z++) {
                                        boolean wall = x == 2 || x == 20 || y == 195 || y == 205 || z == 12 || z == 30;
                                        w.setBlock(bx + x, y, bz + z, wall ? Block.stone.blockID : 0, 0, 2);
                                    }
                                }
                            }
                        });
                        mc.thePlayer.sendChatMessage("/time set 18000");
                        mc.thePlayer.sendChatMessage("/gamerule doDaylightCycle false");
                        mc.thePlayer.sendChatMessage("/difficulty 0"); // no monsters in the dark rooms
                        McplusOptions.colouredLight = true; // off unless the Fancy preset is on
                        McplusOptions.dynamicLights = true;
                        McplusColorLight.update();
                        mc.renderGlobal.loadRenderers();
                        next(400);
                    } else if (elapsed() > 3000 && OCCL) {
                        // a closed stone room 16-26 blocks ahead in the sky: 30 pigs, 40 chests, 20 signs inside
                        occX = MathHelper.floor_double(mc.thePlayer.posX);
                        occZ = MathHelper.floor_double(mc.thePlayer.posZ);
                        mc.thePlayer.capabilities.isFlying = true;
                        final WorldServer w = MinecraftServer.getServer().worldServers[0];
                        final int bx = occX, bz = occZ;
                        final String me = mc.thePlayer.getCommandSenderName();
                        w.mcplusTasks.add(() -> {
                            EntityPlayerMP pm = MinecraftServer.getServer().getConfigurationManager().getPlayerForUsername(me);
                            pm.capabilities.isFlying = true;
                            pm.playerNetServerHandler.setPlayerLocation(bx + 0.5, 120.0, bz + 0.5, -90.0F, 5.0F);
                            for (int x = 16; x <= 30; x++) {
                                for (int y = 114; y <= 124; y++) {
                                    for (int z = -7; z <= 7; z++) {
                                        boolean wall = x <= 17 || x == 30 || y == 114 || y == 124 || z == -7 || z == 7; // near wall 2 thick: mobs need 2
                                        w.setBlock(bx + x, y, bz + z, wall ? Block.stone.blockID : 0, 0, 2);
                                    }
                                }
                            }
                            for (int i = 0; i < 40; i++) {
                                w.setBlock(bx + 18 + i % 5 * 2, 115 + i / 25 * 2, bz - 6 + i % 25 / 5 * 2 + (i / 25), Block.chest.blockID, 0, 3);
                            }
                            for (int i = 0; i < 20; i++) {
                                int sx = bx + 19 + i % 5 * 2, sy = 118, sz = bz - 5 + i / 5 * 3;
                                w.setBlock(sx, sy, sz, Block.signPost.blockID, 12, 3);
                                TileEntity t = w.getBlockTileEntity(sx, sy, sz);
                                if (t instanceof TileEntitySign) {
                                    ((TileEntitySign) t).signText = new String[] {"Hidden", "sign number", "" + i, "behind a wall"};
                                    w.markBlockForUpdate(sx, sy, sz);
                                }
                            }
                            for (int i = 0; i < 30; i++) {
                                EntityPig pig = new EntityPig(w);
                                pig.setLocationAndAngles(bx + 18.5 + i % 6 * 2, 121, bz - 5.5 + i / 6 * 2, 0.0F, 0.0F);
                                w.spawnEntityInWorld(pig);
                            }
                        });
                        McplusOptions.entityCulling = true;
                        occSum = occN = 0;
                        occSec = -1;
                        next(390);
                    } else if (elapsed() > 3000 && McplusTrafficTest.ON) {
                        next(1230);
                    } else if (elapsed() > 3000 && SLOWLINK) {
                        mc.gameSettings.mcplusRenderChunks = 16;
                        String port = mc.getIntegratedServer().shareToLAN(EnumGameType.CREATIVE, false);
                        int rate = Integer.getInteger("mcplus.autotest.linkrate", 150000);
                        try {
                            bot = new McplusTestBot("SlowFriend", Integer.parseInt(port), rate);
                            line("slow link test: a second player joins at " + rate / 1000 + " KB/s, view distance 16");
                            botLast = 0;
                            next(380);
                        } catch (Exception e) {
                            fail("test bot could not connect: " + e);
                        }
                    } else if (elapsed() > 3000 && HOST) {
                        mc.gameSettings.mcplusRenderChunks = 16;
                        mc.getIntegratedServer().shareToLAN(EnumGameType.CREATIVE, false);
                        next(130);
                    } else if (elapsed() > 3000 && DEATH) {
                        mc.thePlayer.sendChatMessage("/gamemode 0");
                        next(120);
                    } else if (elapsed() > 3000 && CULL) {
                        next(110);
                    } else if (elapsed() > 3000 && BLOCKS) {
                        next(100);
                    } else if (elapsed() > 3000 && SKIN) {
                        skinStep = 0;
                        next(1210);
                    } else if (elapsed() > 3000 && WORLDSTATS) {
                        next(1228);
                    } else if (elapsed() > 3000 && RIDES) {
                        next(1229);
                    } else if (elapsed() > 3000 && RIDE) {
                        dollStep = 0;
                        next(1227);
                    } else if (elapsed() > 3000 && FARWATER) {
                        dollStep = 0;
                        next(1226);
                    } else if (elapsed() > 3000 && DOLL) {
                        dollStep = 0;
                        dollSteps(mc);
                        next(1225);
                    } else if (elapsed() > 3000 && HORSE) {
                        horseStep = 0;
                        next(1220);
                    } else if (elapsed() > 3000 && CART) {
                        cartStep = 0;
                        next(1200);
                    } else if (elapsed() > 3000 && SMOOTH) {
                        next(290);
                    } else if (elapsed() > 3000 && SYNC) {
                        next(420);
                    } else if (elapsed() > 3000 && LOCATOR) {
                        next(320);
                    } else if (elapsed() > 3000 && KEYBOARD) {
                        next(350);
                    } else if (elapsed() > 3000 && UPDATE) {
                        next(340);
                    } else if (elapsed() > 3000 && STAIRS) {
                        next(330);
                    } else if (elapsed() > 3000 && TRAVEL) {
                        next(310);
                    } else if (elapsed() > 3000 && LAND) {
                        next(300);
                    } else if (elapsed() > 3000 && TUNNEL) {
                        final WorldServer w = MinecraftServer.getServer().worldServers[0];
                        visX = MathHelper.floor_double(mc.thePlayer.posX) >> 4 << 4;
                        visZ = MathHelper.floor_double(mc.thePlayer.posZ) >> 4 << 4;
                        w.mcplusTasks.add(() -> {
                            for (int x = 0; x < 32; x++) {
                                for (int z = -1; z < 112; z++) {
                                    for (int y = 176; y < 192; y++) {
                                        boolean hall = y >= 180 && y <= 183 && z >= 0 && (z < 30 ? x >= 12 && x <= 20 : x >= 18 && x <= 24);
                                        boolean pocket = y >= 180 && y <= 183 && z >= 30 && z < 40 && x >= 12 && x <= 14 || y == 181 && z == 36 && x >= 12 && x <= 16;
                                        w.setBlock(visX + x, y, visZ + z, hall || pocket ? 0 : Block.stone.blockID, 0, 2);
                                    }
                                }
                            }
                        });
                        next(1250);
                    } else if (elapsed() > 3000 && VIS) {
                        mc.gameSettings.mcplusRenderChunks = 10;
                        mc.gameSettings.mcplusSyncRenderDistance();
                        try {
                            bot = new McplusTestBot("SlowFriend", Integer.parseInt(mc.getIntegratedServer().shareToLAN(EnumGameType.CREATIVE, true)), 4000000);
                        } catch (Exception e) {
                            fail("test bot could not connect: " + e);
                        }
                        visStep = 0;
                        next(1240);
                    } else if (elapsed() > 3000 && BUBBLES) {
                        next(940);
                    } else if (elapsed() > 3000 && CMDS) {
                        cmdStep = -1;
                        next(930);
                    } else if (elapsed() > 3000 && ISO) {
                        next(990);
                    } else if (elapsed() > 3000 && WINDROP) {
                        next(915);
                    } else if (elapsed() > 3000 && NOTES) {
                        next(920);
                    } else if (elapsed() > 3000 && STATS) {
                        next(950);
                    } else if (elapsed() > 3000 && GOLD) {
                        next(958);
                    } else if (elapsed() > 3000 && DLC) {
                        next(960);
                    } else if (elapsed() > 3000 && TYPECHANGE) {
                        next(1310);
                    } else if (FLOW) {
                        next(1320);
                    } else if (PLAY) {
                        next(1321);
                    } else if (elapsed() > 3000 && SKINS) {
                        next(1300);
                    } else if (elapsed() > 3000 && ORES) {
                        next(1396);
                    } else if (elapsed() > 3000 && (SHADERS || SHADERFPS)) {
                        next(1397);
                    } else if (elapsed() > 3000 && SPECTATOR) {
                        next(1395);
                    } else if (elapsed() > 3000 && DROP) {
                        next(1391);
                    } else if (elapsed() > 3000 && PLACE) {
                        next(1390);
                    } else if (elapsed() > 3000 && GALLERY) {
                        next(1100);
                    } else if (elapsed() > 3000 && RULES) {
                        next(970);
                    } else if (elapsed() > 3000 && BOXLIGHT) {
                        buildBoxRoom();
                        next(910);
                    } else if (elapsed() > 3000 && WATER) {
                        waterRound = 0;
                        waterOk = 0;
                        next(900);
                    } else if (elapsed() > 3000 && PROJ) {
                        projRound = 0;
                        next(280);
                    } else if (elapsed() > 3000 && KNOCK) {
                        next(240);
                    } else if (elapsed() > 3000 && MOBS) {
                        next(250);
                    } else if (elapsed() > 3000 && RAIN) {
                        mc.gameSettings.particleSetting = 2; // Minimal: vanilla played no rain sound at all then
                        mc.thePlayer.sendChatMessage("/toggledownfall");
                        next(270);
                    } else if (elapsed() > 3000 && PANEL) {
                        padStep = -1;
                        next(265);
                    } else if (elapsed() > 3000 && PADUI) {
                        McplusOptions.panelMenus = false; // (the two columns; .panel has the rest)
                        padStep = -1;
                        next(260);
                    } else if (elapsed() > 3000 && FADE) {
                        next(95);
                    } else if (elapsed() > 2000 && DRAG) {
                        next(80);
                    } else if (elapsed() > 2000 && TEX) {
                        next(70);
                    } else if (elapsed() > 2000 && BLEND) {
                        next(50);
                    } else if (elapsed() > 2000 && BORDERLESS) {
                        next(40);
                    } else if (elapsed() > 2000 && LIGHT) {
                        next(30);
                    } else if (elapsed() > 2000 && CRAFTLIST) {
                        for (String l : GuiMcplusCrafting.describe()) {
                            line(l);
                        }
                        next(8);
                    } else if (elapsed() > 5000 && (SHOTS || OPTSHOTS || SUNSET || INVSKY || MENUS || SCREENS || WORLDS || RP)) {
                        next(20);
                    } else if (elapsed() > 5000) {
                        if (TEST_E4MC) {
                            String port = mc.getIntegratedServer().shareToLAN(EnumGameType.SURVIVAL, false);
                            line("opened to LAN on port " + port);
                            next(3);
                        } else {
                            next(5);
                        }
                    }
                    break;
                case 3: {
                    String status = mcplus.e4mc.E4mc.status();
                    if (status.startsWith("online at ")) {
                        final String domain = status.substring("online at ".length());
                        line("e4mc domain assigned after " + elapsed() + " ms: " + domain);
                        Thread t = new Thread(() -> {
                            long until = System.currentTimeMillis() + 55000;
                            String res;
                            int tries = 0;
                            do {
                                tries++;
                                String addr = mcplus.e4mc.Cloudflared.rewriteAddress(domain);
                                int colon = addr.lastIndexOf(':');
                                res = colon > 0 ? legacyPing(addr.substring(0, colon), Integer.parseInt(addr.substring(colon + 1)))
                                    : legacyPing(addr, 25565);
                                if (res.startsWith("OK")) {
                                    break;
                                }
                                try { Thread.sleep(3000); } catch (InterruptedException e) { break; }
                            } while (System.currentTimeMillis() < until);
                            String after = " after " + tries + " attempt(s)";
                            if (res.startsWith("OK")) {
                                String addr = mcplus.e4mc.Cloudflared.rewriteAddress(domain);
                                int colon = addr.lastIndexOf(':');
                                long[] ms = new long[9];
                                for (int i = 0; i < ms.length; i++) {
                                    long t0 = System.nanoTime();
                                    String again = colon > 0 ? legacyPing(addr.substring(0, colon), Integer.parseInt(addr.substring(colon + 1)))
                                        : legacyPing(addr, 25565);
                                    ms[i] = again.startsWith("OK") ? (System.nanoTime() - t0) / 1000000L : 99999L;
                                }
                                java.util.Arrays.sort(ms);
                                after += ", round trip " + ms[4] + " ms (median of 9, best " + ms[0] + ")";
                            }
                            pingResult = res + after;
                        }, "autotest-ping");
                        t.setDaemon(true);
                        t.start();
                        next(4);
                    } else if (elapsed() > 150000) {
                        line("e4mc FAILED: status=" + status);
                        next(5);
                    }
                    break;
                }
                case 4:
                    if (pingResult != null) {
                        line("public ping through e4mc relay: " + pingResult);
                        next(5);
                    } else if (elapsed() > 60000) {
                        line("public ping FAILED: timeout");
                        next(5);
                    }
                    break;
                case 5:
                    line("benchmark: " + BENCH_SECONDS + " s (first half: teleport every 4 s; second half: +300 mobs)");
                    samples.clear();
                    lastSecond = -1;
                    teleportStep = 0;
                    serverPhase = 2;
                    next(6);
                    break;
                case 6: {
                    int sec = (int) (elapsed() / 1000);
                    if (sec != lastSecond && sec > 0) {
                        lastSecond = sec;
                        if (sec == BENCH_SECONDS / 2) {
                            serverPhase = 1;
                        }
                        MinecraftServer s = mc.getIntegratedServer();
                        long tick = s == null ? 0 : (long) (MathHelper.average(s.tickTimeArray) / 1000.0);
                        Runtime rt = Runtime.getRuntime();
                        samples.add(new int[]{Minecraft.mcplusFps(), (int) tick, WorldRenderer.chunksUpdated,
                            (int) ((rt.totalMemory() - rt.freeMemory()) / 1048576), entityCount});
                    }
                    if (sec >= BENCH_SECONDS) {
                        summarize();
                        samples.clear();
                        lastSecond = -1;
                        next(60);
                    }
                    break;
                }
                case 60:
                    // steady state: wait for terrain to finish building, then measure while standing still
                    if (mc.renderGlobal.mcplusQueueSize() == 0 || elapsed() > 30000) {
                        line("terrain finished building after " + elapsed() / 1000 + " s (queue " + mc.renderGlobal.mcplusQueueSize() + ")");
                        WorldServer ws0 = MinecraftServer.getServer().worldServers[0];
                        ws0.mcplusStats = null;
                        ws0.mcplusStatsWanted = true;
                        for (int t = 0; t < 200 && ws0.mcplusStats == null; t++) {
                            Thread.sleep(10L);
                        }
                        line("block ticks: " + ws0.mcplusStats);
                        steadyBuilds = McplusChunkBuilder.builds.get();
                        McplusTickSync.waits = McplusTickSync.waitedNs = McplusTickSync.missed = McplusTickSync.ticks = McplusTickSync.tickNs = 0L; // lockstep numbers for the steady phase only
                        RenderGlobal.DBG.clear();
                        steadyRebuilds = WorldRenderer.mcplusRebuilds;
                        next(61);
                    }
                    break;
                case 61: {
                    int sec = (int) (elapsed() / 1000);
                    if (sec != lastSecond && sec > 1) {
                        lastSecond = sec;
                        samples.add(new int[]{Minecraft.mcplusFps(), 0, 0, 0, entityCount});
                        if (sec == 9) {
                            RenderGlobal.mcplusBenchWalks = 200; // cave culling walks timed on the next frame
                        }
                    }
                    if (sec >= 10) {
                        if (RenderGlobal.mcplusBenchWalkNanos > 0) {
                            line(String.format(Locale.ROOT, "cave culling walk from one view: %.1f us each, %d sections reached",
                                RenderGlobal.mcplusBenchWalkNanos / 1000.0 / 200, RenderGlobal.mcplusBenchReached));
                        }
                        int sum = 0;
                        int min = Integer.MAX_VALUE;
                        for (int[] v : samples) {
                            sum += v[0];
                            min = Math.min(min, v[0]);
                        }
                        if (McplusDynamicLight.dbgFrames > 0) {
                line(String.format(Locale.ROOT, "  dynamic lights: %.1f per frame, %.1f chunk passes in reach per frame",
                    McplusDynamicLight.dbgLights / (double) McplusDynamicLight.dbgFrames, McplusDynamicLight.dbgNear / (double) McplusDynamicLight.dbgFrames));
            }
            line(String.format(Locale.ROOT, "steady (all loaded)  %8.1f %10d   (chunk builds meanwhile: %d background, %d total)", sum / (double) Math.max(1, samples.size()), min,
                            McplusChunkBuilder.builds.get() - steadyBuilds, WorldRenderer.mcplusRebuilds - steadyRebuilds));
                        positionCheck(mc);
                        line(String.format(Locale.ROOT, "lockstep (steady phase): of %d client ticks, %d waited (%.1f ms on average) and %d found the server still busy; client tick %.2f ms",
                            McplusTickSync.ticks, McplusTickSync.waits, McplusTickSync.waitedNs / 1e6 / Math.max(1, McplusTickSync.waits),
                            McplusTickSync.missed, McplusTickSync.tickNs / 1e6 / Math.max(1, McplusTickSync.ticks)));
                        if (RenderGlobal.DBG_DIRTY) {
                            RenderGlobal.DBG.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(12).forEach(e -> line("  dirty " + e.getValue() + " " + e.getKey()));
                        }
                        next(7);
                    }
                    break;
                }
                case 7:
                    McplusSortTest.run(mc, report);
                    crashReportTest(mc);
                    genTest();
                    bugFixTest();
                    next(8);
                    break;
                case 8:
                    serverPhase = 0;
                    write(mc);
                    mc.shutdown();
                    next(9);
                    break;
                case 20:
                    shots(mc);
                    break;
                case 30:
                    if (elapsed() < 100) {
                        teleportStep = 0;
                        serverPhase = 2; // fly to new terrain first
                    }
                    if (elapsed() < 36000) {
                        break;
                    }
                    // fall through
                case 32:
                    lightErrors = -1;
                    serverPhase = 4;
                    next(phase + 1);
                    break;
                case 31:
                case 33:
                    if (lightErrors >= 0) {
                        line("client-side sky light errors: " + McplusLight.countErrors(mc.theWorld, MathHelper.floor_double(mc.thePlayer.posX), MathHelper.floor_double(mc.thePlayer.posZ), 64));
                        line("client-side sky light errors out to 150 blocks: " + McplusLight.countErrors(mc.theWorld, MathHelper.floor_double(mc.thePlayer.posX), MathHelper.floor_double(mc.thePlayer.posZ), 150));
                        line(McplusClientLight.stats());
                        line(McplusLight.compareWithServer(mc.theWorld, net.minecraft.server.MinecraftServer.getServer().worldServers[0], MathHelper.floor_double(mc.thePlayer.posX), MathHelper.floor_double(mc.thePlayer.posZ), 150));
                        line("sky light errors near spawn " + (phase == 31 ? "right after load" : "after 25 s") + ": " + lightErrors
                            + (McplusLight.DISABLED ? " (light fix OFF)" : ""));
                        serverPhase = 0;
                        if (phase == 33) {
                            next(8);
                        } else {
                            next(34);
                        }
                    }
                    break;
                case 40:
                    line("window test: " + System.currentTimeMillis() + " windowed " + org.lwjgl.opengl.Display.getDisplayMode());
                    mc.mcplusSetWindowMode(2);
                    next(41);
                    break;
                case 41:
                    if (elapsed() > 2500) {
                        line("window test: " + System.currentTimeMillis() + " borderless " + org.lwjgl.opengl.Display.getDisplayMode() + " at " + org.lwjgl.opengl.Display.getX() + "," + org.lwjgl.opengl.Display.getY()
                            + ", desktop " + org.lwjgl.opengl.Display.getDesktopDisplayMode() + ", mc " + mc.displayWidth + "x" + mc.displayHeight + ", grabbed=" + org.lwjgl.input.Mouse.isGrabbed());
                        mc.mcplusSetWindowMode(0);
                        next(42);
                    }
                    break;
                case 42:
                    if (elapsed() > 2500) {
                        line("window test: " + System.currentTimeMillis() + " back to windowed " + org.lwjgl.opengl.Display.getDisplayMode() + ", mc " + mc.displayWidth + "x" + mc.displayHeight + ", mode " + mc.mcplusGetWindowMode());
                        mc.mcplusSetWindowMode(2);
                        next(43);
                    }
                    break;
                case 43:
                    if (elapsed() > 2500) {
                        line("window test: " + System.currentTimeMillis() + " borderless again " + org.lwjgl.opengl.Display.getDisplayMode());
                        mc.mcplusSetWindowMode(0);
                        next(5);
                    }
                    break;
                case 50: {
                    // find the strongest grass-colour edge in loaded terrain and fly above it
                    int px = MathHelper.floor_double(mc.thePlayer.posX);
                    int pz = MathHelper.floor_double(mc.thePlayer.posZ);
                    int best = 0;
                    for (int x = px - 120; x < px + 120; x += 2) {
                        for (int z = pz - 120; z < pz + 120; z += 2) {
                            int a = mc.theWorld.getBiomeGenForCoords(x, z).getBiomeGrassColor();
                            int b = mc.theWorld.getBiomeGenForCoords(x + 2, z).getBiomeGrassColor();
                            int d = Math.abs((a >> 8 & 255) - (b >> 8 & 255)) + Math.abs((a >> 16 & 255) - (b >> 16 & 255));
                            if (d > best && mc.theWorld.getBlockId(x, mc.theWorld.getHeightValue(x, z) - 1, z) == Block.grass.blockID) {
                                best = d;
                                border = new int[]{x, mc.theWorld.getHeightValue(x, z), z};
                            }
                        }
                    }
                    if (border == null) {
                        line("no biome border found");
                        next(8);
                        break;
                    }
                    line("biome border at " + border[0] + "," + border[2] + " (colour difference " + best + ")");
                    mc.thePlayer.sendChatMessage("/tp " + (border[0] + 0.5) + " " + (border[1] + 18) + " " + (border[2] + 0.5));
                    next(51);
                    break;
                }
                case 80: {
                    // Mouse Tweaks drag test: 10 dirt in each of inventory slots 9, 10, 11 (set on the server)
                    EntityPlayerMP sp = MinecraftServer.getServer().getConfigurationManager().getPlayerForUsername(mc.thePlayer.getCommandSenderName());
                    for (int i = 0; i < 36; i++) {
                        sp.inventory.setInventorySlotContents(i, null);
                    }
                    for (int i = 9; i <= 11; i++) {
                        sp.inventory.setInventorySlotContents(i, new ItemStack(Block.dirt, 10));
                    }
                    sp.inventoryContainer.detectAndSendChanges();
                    dragMode = sp.theItemInWorldManager.getGameType();
                    sp.setGameType(dragCreativePass ? EnumGameType.CREATIVE : EnumGameType.SURVIVAL);
                    line(dragCreativePass ? "-- creative inventory tab --" : "-- survival inventory --");
                    next(81);
                    break;
                }
                case 81:
                    if (elapsed() > 1500) {
                        if (dragCreativePass) {
                            GuiContainerCreative g = new GuiContainerCreative(mc.thePlayer);
                            mc.displayGuiScreen(g);
                            g.mcplusSelectTab(CreativeTabs.tabInventory);
                            dragGui = g;
                        } else {
                            dragGui = new GuiInventory(mc.thePlayer);
                            mc.displayGuiScreen(dragGui);
                        }
                        next(82);
                    }
                    break;
                case 82:
                case 83:
                case 84:
                case 85:
                    if (elapsed() > 400) {
                        if (phase == 82) { // left-click slot 9 (picks up 10), drag over 10 and 11: collects them
                            dragPress(9, 0);
                            dragMove(10, 0);
                            dragMove(11, 0);
                            dragRelease(11, 0);
                            ItemStack h = mc.thePlayer.inventory.getItemStack();
                            line("drag collect: holding " + (h == null ? 0 : h.stackSize) + " (want 30), slots 10/11 " + count(10) + "/" + count(11) + " (want 0/0)");
                        } else if (phase == 83 || phase == 85) { // put the held stack down on slot 9
                            dragPress(9, 0);
                            dragRelease(9, 0);
                        } else { // right-click slot 9 (takes half), drag over 12, 13, 14: one each
                            dragPress(9, 1);
                            dragMove(12, 1);
                            dragMove(13, 1);
                            dragMove(14, 1);
                            dragGui.mouseClickMove(0, 0, 1, 100L); // off the slots
                            dragMove(13, 1); // back into 13: another one
                            dragRelease(13, 1);
                            ItemStack h = mc.thePlayer.inventory.getItemStack();
                            line("drag one each: holding " + (h == null ? 0 : h.stackSize) + " (want 11), slots 12/13/14 " + count(12) + "/" + count(13) + "/" + count(14) + " (want 1/2/1)");
                        }
                        next(phase + 1);
                    }
                    break;
                case 86:
                case 87:
                    if (elapsed() > 400) {
                        if (phase == 86) {
                            dragPress(9, 0); // pick up all 26
                            dragRelease(9, 0);
                        } else { // vanilla even split: start the drag already holding the stack
                            dragPress(15, 0);
                            dragMove(15, 0);
                            dragMove(16, 0);
                            dragMove(17, 0);
                            dragRelease(17, 0);
                            ItemStack h = mc.thePlayer.inventory.getItemStack();
                            line("vanilla even split: holding " + (h == null ? 0 : h.stackSize) + " (want 2), slots 15/16/17 " + count(15) + "/" + count(16) + "/" + count(17) + " (want 8/8/8)");
                        }
                        next(phase + 1);
                    }
                    break;
                case 88:
                case 89:
                case 90:
                    if (elapsed() > 400) {
                        if (phase == 88) {
                            dragPress(20, 0); // put the 2 down on an empty slot
                            dragRelease(20, 0);
                        } else if (phase == 89) { // double-click it: collects every dirt
                            dragPress(20, 0);
                            dragRelease(20, 0);
                            dragPress(20, 0);
                            dragRelease(20, 0);
                            ItemStack h = mc.thePlayer.inventory.getItemStack();
                            line("double-click collect: holding " + (h == null ? 0 : h.stackSize) + " (want 30)");
                        } else {
                            dragPress(9, 0); // put it all down
                            dragRelease(9, 0);
                        }
                        next(phase + 1);
                    }
                    break;
                case 91:
                    if (elapsed() > 1500) {
                        EntityPlayerMP sp = MinecraftServer.getServer().getConfigurationManager().getPlayerForUsername(mc.thePlayer.getCommandSenderName());
                        int total = 0;
                        boolean same = true;
                        for (int i = 0; i < 36; i++) {
                            ItemStack a = mc.thePlayer.inventory.getStackInSlot(i);
                            ItemStack b = sp.inventory.getStackInSlot(i);
                            total += a == null ? 0 : a.stackSize;
                            same &= ItemStack.areItemStacksEqual(a, b);
                        }
                        line("drag test end: " + total + " dirt (want 30), client and server " + (same ? "match" : "DIFFER"));
                        mc.displayGuiScreen(null);
                        sp.setGameType(dragMode);
                        dragCreativePass = !dragCreativePass;
                        next(dragCreativePass ? 80 : 8);
                    }
                    break;
                case 100: {
                    // a showcase of blocks that are drawn on the main thread, built 12 blocks away (a background-built chunk)
                    World w = MinecraftServer.getServer().worldServers[0];
                    int px = MathHelper.floor_double(mc.thePlayer.posX);
                    int pz = MathHelper.floor_double(mc.thePlayer.posZ) + 12;
                    int py = 120;
                    for (int x = -6; x <= 6; x++) {
                        for (int z = -1; z <= 6; z++) {
                            for (int y = 0; y < 6; y++) {
                                w.setBlock(px + x, py + y, pz + z, y == 0 ? Block.stone.blockID : 0, 0, 2);
                            }
                        }
                    }
                    int[] ids = {Block.stairsWoodOak.blockID, Block.fence.blockID, Block.torchWood.blockID, Block.chest.blockID, Block.stoneSingleSlab.blockID,
                        Block.thinGlass.blockID, Block.cobblestoneWall.blockID, Block.ladder.blockID, Block.rail.blockID, Block.lever.blockID, Block.cake.blockID,
                        Block.furnaceIdle.blockID, Block.anvil.blockID};
                    for (int i = 0; i < ids.length; i++) {
                        w.setBlock(px - 6 + i, py + 1, pz + 1, ids[i], ids[i] == Block.ladder.blockID ? 2 : 0, 2);
                        w.setBlock(px - 6 + i, py + 1, pz + 3, ids[i], ids[i] == Block.ladder.blockID ? 2 : 0, 2);
                    }
                    for (int i = 0; i < 4; i++) {
                        w.setBlock(px - 6 + i, py + 1, pz + 5, Block.wood.blockID, i, 2); // oak, spruce, birch, jungle tops
                    }
                    w.setBlock(px - 2, py + 1, pz + 5, Block.waterStill.blockID, 0, 2);
                    w.setBlock(px + 2, py + 1, pz + 5, Block.lavaStill.blockID, 0, 2);
                    w.setBlock(px, py + 1, pz + 5, Block.doorWood.blockID, 1, 2);
                    w.setBlock(px, py + 2, pz + 5, Block.doorWood.blockID, 8, 2);
                    for (int i = 0; i < 8; i++) {
                        w.setBlock(px - 6 + i, py + 1, pz + 4, Block.snow.blockID, i, 2); // snow layers 1-8 deep (built off-thread)
                    }
                    w.setBlock(px + 3, py, pz + 4, Block.waterStill.blockID, 0, 2);
                    w.setBlock(px + 3, py + 1, pz + 4, Block.waterlily.blockID, 0, 2);
                    w.setBlock(px + 4, py + 1, pz + 4, Block.railPowered.blockID, 2, 2); // sloped rail
                    w.setBlock(px + 5, py + 1, pz + 4, Block.torchRedstoneActive.blockID, 5, 2);
                    // a row of mobs at the front (models), standing still
                    EntityLiving[] mobs = {new EntityZombie(w), new EntitySkeleton(w), new EntityPig(w), new EntityChicken(w), new EntitySpider(w), new EntityCow(w),
                        new EntityCreeper(w), new EntityWolf(w), new EntityVillager(w)};
                    for (int i = 0; i < mobs.length; i++) {
                        mobs[i].setLocationAndAngles(px - 5.5 + i * 1.4, py + 1, pz - 0.5, 180.0F, 0.0F);
                        mobs[i].rotationYawHead = 180.0F;
                        mobs[i].getEntityAttribute(SharedMonsterAttributes.movementSpeed).setAttribute(0.0);
                        w.spawnEntityInWorld(mobs[i]);
                    }
                    mc.thePlayer.sendChatMessage("/tp " + px + " " + (py + 4) + " " + (pz - 6));
                    next(101);
                    break;
                }
                case 101:
                    mc.thePlayer.rotationPitch = 28.0F;
                    mc.thePlayer.rotationYaw = 0.0F;
                    mc.thePlayer.capabilities.isFlying = true;
                    if (elapsed() > 5000) {
                        wantShot = true;
                        line("block showcase screenshot (background building " + McplusOptions.threadedChunks + ")");
                        next(8);
                    }
                    break;
                case 151:
                    if (elapsed() > 1500) {
                        wantShot = true;
                        line("button mapping screenshot");
                        next(8);
                    }
                    break;
                case 152: {
                    long now = System.currentTimeMillis();
                    presetWorst = Math.max(presetWorst, now - presetLast);
                    presetLast = now;
                    if (elapsed() > 15000) {
                        line("preset: worst gap between client ticks " + presetWorst + " ms, fps " + Minecraft.mcplusFps());
                        wantShot = true;
                        next(8);
                    }
                    break;
                }
                case 360: {
                    // paintings on a wall in the sky: the client's copies must match the server's (art, place, facing),
                    // checked after 22 s (vanilla's forced teleport every 400 updates used to push them up the wall)
                    WorldServer w = MinecraftServer.getServer().worldServers[0];
                    int px = MathHelper.floor_double(mc.thePlayer.posX);
                    int pz = MathHelper.floor_double(mc.thePlayer.posZ);
                    int py = 120;
                    mc.thePlayer.sendChatMessage("/gamemode 1");
                    w.mcplusTasks.add(() -> {
                        for (int x = -14; x <= 14; x++) {
                            for (int z = -6; z <= 6; z++) {
                                for (int y = 0; y < 7; y++) {
                                    w.setBlock(px + x, py + y, pz + z, y == 0 || z == 6 || y == 4 ? Block.stoneBrick.blockID : 0, 0, 2);
                                }
                            }
                        }
                        String[] arts = {"Kebab", "Wanderer", "Sunset", "Match", "Fighters", "Skeleton"};
                        int[] xs = {-12, -10, -7, -3, 2, 9};
                        for (int i = 0; i < arts.length; i++) {
                            w.spawnEntityInWorld(new EntityPainting(w, px + xs[i], py + 2, pz + 6, 2, arts[i]));
                        }
                        // a roof right over them and torches: vanilla took the paintings' light from the roof (dark, no colour)
                        for (int x = -12; x <= 12; x += 4) {
                            w.setBlock(px + x, py + 1, pz + 4, Block.torchWood.blockID, 5, 3);
                        }
                    });
                    mc.thePlayer.sendChatMessage("/tp " + px + " " + (py + 1) + " " + (pz - 4));
                    mc.thePlayer.sendChatMessage("/time set 18000");
                    next(361);
                    break;
                }
                case 361:
                    mc.thePlayer.rotationYaw = 0.0F;
                    mc.thePlayer.rotationPitch = -8.0F;
                    if (elapsed() > 22000) {
                        WorldServer w = MinecraftServer.getServer().worldServers[0];
                        int n = 0;
                        java.util.List<String> bad = new java.util.ArrayList<String>();
                        for (Object o : mc.theWorld.loadedEntityList) {
                            if (!(o instanceof EntityPainting)) {
                                continue;
                            }
                            EntityPainting c = (EntityPainting) o;
                            Entity se = w.getEntityByID(c.entityId);
                            if (!(se instanceof EntityPainting)) {
                                bad.add("no server painting for " + c.entityId);
                                continue;
                            }
                            EntityPainting sp = (EntityPainting) se;
                            n++;
                            String d = c.art.title + ": art " + sp.art.title + "/" + c.art.title + " pos " + String.format("%.3f,%.3f,%.3f / %.3f,%.3f,%.3f", sp.posX, sp.posY, sp.posZ, c.posX, c.posY, c.posZ)
                                + " yaw " + sp.rotationYaw + "/" + c.rotationYaw + " dir " + sp.hangingDirection + "/" + c.hangingDirection;
                            if (sp.art != c.art || Math.abs(sp.posX - c.posX) > 1e-3 || Math.abs(sp.posY - c.posY) > 1e-3 || Math.abs(sp.posZ - c.posZ) > 1e-3
                                || sp.rotationYaw != c.rotationYaw || sp.hangingDirection != c.hangingDirection) {
                                bad.add(d);
                            }
                            line("  painting " + d);
                            line("    tint: vanilla light " + McplusColorLight.tintDebug(c, false) + ", ours " + McplusColorLight.tintDebug(c, true));
                        }
                        line("paintings client vs server: " + n + " seen, " + (bad.isEmpty() && n > 0 ? "PASS" : "FAIL " + bad));
                        mc.displayGuiScreen(null); // the minimised window opens the pause menu meanwhile
                        next(362);
                    }
                    break;
                case 362:
                case 363:
                    mc.thePlayer.rotationYaw = 0.0F;
                    mc.thePlayer.rotationPitch = -8.0F;
                    if (phase == 362 && elapsed() > 800) {
                        wantShot = true;
                        next(363);
                    } else if (phase == 363 && elapsed() > 1500) {
                        next(8);
                    }
                    break;
                case 370:
                case 371:
                case 372:
                case 373:
                case 374: {
                    // a player's name tag against the sky with smooth fog: screenshots in Console then Vanilla style
                    mc.thePlayer.rotationYaw = 0.0F;
                    mc.thePlayer.rotationPitch = -12.0F;
                    if (phase == 370) {
                        mc.displayGuiScreen(null);
                        EntityOtherPlayerMP o = new EntityOtherPlayerMP(mc.theWorld, "Chenyas");
                        o.setLocationAndAngles(mc.thePlayer.posX, mc.thePlayer.posY - 1.62, mc.thePlayer.posZ + 4.0, 180.0F, 0.0F);
                        o.rotationYawHead = 180.0F;
                        mc.theWorld.addEntityToWorld(-4242, o);
                        McplusOptions.consoleNameTags = true;
                        next(371);
                    } else if (elapsed() > 1500) {
                        if (phase == 371 || phase == 373) {
                            wantShot = true;
                            line("name tag screenshot, " + (McplusOptions.consoleNameTags ? "console" : "vanilla"));
                            next(phase + 1);
                        } else if (phase == 372) {
                            McplusOptions.consoleNameTags = false;
                            next(373);
                        } else {
                            McplusOptions.consoleNameTags = true;
                            next(8);
                        }
                    }
                    break;
                }
                case 375:
                    // .order=1, part 2: log out 3000 blocks from spawn and open the world again
                    if (elapsed() > 12000) {
                        mc.theWorld.sendQuittingDisconnectingPacket();
                        mc.loadWorld(null);
                        mc.displayGuiScreen(new GuiMainMenu());
                        next(376);
                    }
                    break;
                case 376:
                    if (elapsed() > 2000) {
                        orderShown.clear();
                        orderSeen.clear();
                        orderGot = orderBuilt = orderScreenGone = -1;
                        orderStart = System.currentTimeMillis();
                        mc.launchIntegratedServer("mcplus-autotest", "mcplus-autotest", null);
                        line("reopening the world 3000 blocks from spawn (nearest chunks first " + McplusOptions.nearestChunksFirst + "), times from the click:");
                        next(377);
                    }
                    break;
                case 398: {
                    // antialiasing kinds: FPS and a screenshot of each (first 12 s: let the terrain build)
                    mc.thePlayer.capabilities.isFlying = true;
                    mc.thePlayer.motionX = mc.thePlayer.motionY = mc.thePlayer.motionZ = 0.0;
                    mc.thePlayer.rotationPitch = 12.0F;
                    mc.thePlayer.rotationYaw = 30.0F;
                    if (aaStep < 0) {
                        if (elapsed() > 12000L) {
                            aaStep = 0;
                            McplusOptions.antialiasing = AA_MODES[0];
                            next(398);
                        }
                        break;
                    }
                    // runs every tick: FPS is sampled from the per-second counter between 2 and 6 s
                    if (elapsed() > 2000L && elapsed() <= 6000L) {
                        aaFrames++;
                        aaFps += Minecraft.mcplusFps();
                        aaPassNs += McplusPostAA.lastNanos;
                    } else if (elapsed() <= 2000L) {
                        aaFrames = 0;
                        aaFps = 0L;
                        aaPassNs = 0L;
                        aaShot = false;
                    }
                    if (elapsed() > 6000L && aaStep < 4 && !aaShot) {
                        aaShot = true; // screenshot of this mode first; the switch waits until it is taken
                        wantShot = true;
                    } else if (elapsed() > 6000L && !wantShot) {
                        int m = AA_MODES[aaStep];
                        String name = m == 0 ? "OFF" : m == -1 ? "FXAA" : m == -2 ? "SMAA" : m + "x";
                        line("antialiasing " + name + ": " + aaFps / Math.max(1, aaFrames) + " FPS" + (m < 0 ? ", pass CPU " + aaPassNs / Math.max(1, aaFrames) / 1000L + " us" : "")
                            + " (window " + mc.displayWidth + "x" + mc.displayHeight + ")");
                        aaStep++;
                        if (aaStep >= AA_MODES.length) {
                            McplusOptions.antialiasing = 0;
                            next(8);
                        } else {
                            McplusOptions.antialiasing = AA_MODES[aaStep];
                            next(398);
                        }
                    }
                    break;
                }
                case 397: {
                    // render distance changed while chunks are still being built, like dragging the slider; every
                    // other frame a block next to the player changes first (that chunk is rebuilt at once)
                    int[] steps = {32, 8, 24, 2, 32, 16, 12, 28, 6, 20};
                    if (elapsed() < 6000L) {
                        int x = MathHelper.floor_double(mc.thePlayer.posX) + 2, y = MathHelper.floor_double(mc.thePlayer.posY), z = MathHelper.floor_double(mc.thePlayer.posZ);
                        if (rdStep % 2 == 0) {
                            mc.theWorld.setBlock(x, y, z, mc.theWorld.getBlockId(x, y, z) == 0 ? Block.stone.blockID : 0, 0, 3);
                        } else {
                            mc.gameSettings.mcplusRenderChunks = steps[rdStep / 2 % steps.length];
                        }
                        rdStep++;
                    } else if (elapsed() > 8000L) {
                        mc.gameSettings.mcplusRenderChunks = 12;
                        line("render distance changed " + rdStep / 2 + " times while building, no crash  PASS");
                        next(8);
                    }
                    break;
                }
                case 910:
                case 911:
                case 912:
                case 913: { // chests and a lit furnace next to lights: coloured light on (910) and off (911); lit only by a held torch (912)
                    mc.thePlayer.capabilities.isFlying = true;
                    if (phase >= 912) {
                        mc.thePlayer.inventory.mainInventory[mc.thePlayer.inventory.currentItem] = new ItemStack(Block.torchWood);
                    }
                    mc.thePlayer.setPosition(boxX + 0.5 - (phase == 912 ? 2.0 : 0.0), 202.2 - (phase >= 912 ? 1.0 : 0.0), boxZ - 3.3 + (phase >= 912 ? 4.5 : 0.0));
                    mc.thePlayer.motionX = mc.thePlayer.motionY = mc.thePlayer.motionZ = 0.0;
                    mc.thePlayer.rotationYaw = 0.0F;
                    mc.thePlayer.rotationPitch = 22.0F;
                    mc.gameSettings.hideGUI = true;
                    if (elapsed() < 6000) {
                        break;
                    }
                    if (!clightShot) {
                        clightShot = true;
                        wantShot = true;
                        line("boxlight screenshot, " + (phase == 910 ? "coloured light on" : phase == 911 ? "coloured light off" : phase == 912 ? "held torch only" : "daylight through the roof"));
                    }
                    if (elapsed() < 7500) {
                        break;
                    }
                    clightShot = false;
                    if (phase == 910) {
                        McplusOptions.colouredLight = false;
                        McplusColorLight.update();
                        mc.renderGlobal.loadRenderers();
                        next(911);
                    } else if (phase == 911) {
                        McplusOptions.colouredLight = true;
                        McplusColorLight.update();
                        final WorldServer w = MinecraftServer.getServer().worldServers[0];
                        final int x = boxX, z = boxZ;
                        w.mcplusTasks.add(() -> {
                            for (int dx = -6; dx <= 6; dx++) {
                                for (int dz = -3; dz <= 6; dz++) {
                                    for (int y = 199; y <= 203; y++) {
                                        int id = w.getBlockId(x + dx, y, z + dz);
                                        if (Block.lightValue[id] > 0) {
                                            w.setBlock(x + dx, y, z + dz, id == Block.furnaceBurning.blockID ? Block.furnaceIdle.blockID : 0, 2, 3);
                                        }
                                    }
                                }
                            }
                        });
                        mc.renderGlobal.loadRenderers();
                        next(912);
                    } else if (phase == 912) {
                        final WorldServer w = MinecraftServer.getServer().worldServers[0];
                        final int x = boxX, z = boxZ;
                        w.mcplusTasks.add(() -> {
                            w.setWorldTime(6000L);
                            for (int dx = -3; dx <= 3; dx++) {
                                for (int dz = 0; dz <= 3; dz++) {
                                    w.setBlock(x + dx, 205, z + dz, 0, 0, 3);
                                }
                            }
                        });
                        next(913);
                    } else {
                        mc.gameSettings.hideGUI = false;
                        write(mc);
                        mc.shutdown();
                        phase = 9;
                    }
                    break;
                }
                case 930: { // the new commands, one at a time, each checked a moment later
                    if (elapsed() < (cmdStep < 0 ? 3000 : 600)) {
                        break;
                    }
                    final WorldServer w = MinecraftServer.getServer().worldServers[0];
                    final EntityPlayerMP p = (EntityPlayerMP) MinecraftServer.getServer().getConfigurationManager().playerEntityList.get(0);
                    cmdStep++;
                    w.mcplusTasks.add(() -> commandStep(w, p, cmdStep));
                    if (cmdStep == CMD_STEPS) {
                        next(931);
                    } else {
                        next(930);
                    }
                    break;
                }
                case 931:
                    if (elapsed() < 2000) {
                        break;
                    }
                    for (Object o : chatText(mc)) {
                        line("  chat: " + o);
                    }
                    write(mc);
                    mc.shutdown();
                    phase = 9;
                    break;
                case 940: // speech bubbles: two messages, seen from the front
                    McplusOptions.hideBubbleChat = true;
                    mc.thePlayer.rotationPitch = 0.0F;
                    mc.gameSettings.thirdPersonView = 2;
                    mc.thePlayer.sendChatMessage("Hello there!");
                    next(941);
                    break;
                case 941:
                    if (elapsed() < 800) {
                        break;
                    }
                    mc.thePlayer.sendChatMessage("This second message is long enough that the bubble has to wrap it on to more lines.");
                    next(942);
                    break;
                case 942:
                    if (elapsed() < 1500) {
                        break;
                    }
                    wantShot = true;
                    next(943);
                    break;
                case 943:
                    if (elapsed() < 1500) {
                        break;
                    }
                    mc.thePlayer.rotationPitch = 50.0F; // from above
                    next(944);
                    break;
                case 944:
                    if (elapsed() < 700) {
                        break;
                    }
                    wantShot = true;
                    next(945);
                    break;
                case 945: {
                    if (elapsed() < 500) {
                        break;
                    }
                    mc.thePlayer.rotationPitch = 0.0F;
                    final WorldServer ws = MinecraftServer.getServer().worldServers[0];
                    double yaw = Math.toRadians(mc.thePlayer.rotationYaw);
                    final int bx = MathHelper.floor_double(mc.thePlayer.posX - Math.sin(yaw) * 2.0);
                    final int bz = MathHelper.floor_double(mc.thePlayer.posZ + Math.cos(yaw) * 2.0);
                    final int by = MathHelper.floor_double(mc.thePlayer.boundingBox.minY);
                    ws.mcplusTasks.add(() -> {
                        for (int x = -2; x <= 2; x++) {
                            for (int y = 0; y <= 5; y++) {
                                for (int z = -2; z <= 2; z++) {
                                    if (Math.abs(x) + Math.abs(z) <= 1) {
                                        ws.setBlock(bx + x, by + y, bz + z, Block.stone.blockID);
                                    }
                                }
                            }
                        }
                    });
                    mc.thePlayer.sendChatMessage("Through the wall");
                    next(946);
                    break;
                }
                case 946:
                    if (elapsed() < 1500) {
                        break;
                    }
                    wantShot = true;
                    next(947);
                    break;
                case 947:
                    if (elapsed() < 700) {
                        break;
                    }
                    for (Object o : chatText(mc)) {
                        line("  chat: " + o);
                    }
                    McplusBubbles.receive(mc, new byte[0]); // a broken packet is ignored
                    write(mc);
                    mc.shutdown();
                    phase = 9;
                    break;
                case 970: { // Game Rules: Beta Food and No Sprinting on this world, checked, then off again
                    EntityPlayerMP sp = MinecraftServer.getServer().getConfigurationManager().getPlayerForUsername(mc.thePlayer.getCommandSenderName());
                    GameRules gr = MinecraftServer.getServer().worldServers[0].getGameRules();
                    gr.setOrCreateGameRule(McplusCheats.BETA_FOOD, "true");
                    gr.setOrCreateGameRule(McplusCheats.NO_SPRINTING, "true");
                    line("rules stack: " + (Item.porkCooked.getItemStackLimit() == 4 && Item.diamond.getItemStackLimit() == 64 ? "PASS" : "FAIL")
                        + " cooked pork " + Item.porkCooked.getItemStackLimit());
                    sp.setHealth(6.0F);
                    ItemStack food = new ItemStack(Item.porkCooked, 3);
                    food = Item.porkCooked.onItemRightClick(food, sp.worldObj, sp);
                    line("rules eat: " + (sp.getHealth() == 14.0F && food.stackSize == 2 && sp.getItemInUse() == null ? "PASS" : "FAIL")
                        + " health " + sp.getHealth() + ", left " + food.stackSize);
                    sp.setSprinting(true);
                    line("rules sprint: " + (!sp.isSprinting() ? "PASS" : "FAIL"));
                    gr.setOrCreateGameRule(McplusCheats.NO_XP, "true");
                    boolean orb = sp.worldObj.spawnEntityInWorld(new EntityXPOrb(sp.worldObj, sp.posX, sp.posY, sp.posZ, 5));
                    line("rules noxp: " + (!orb && McplusCheats.noXp() ? "PASS" : "FAIL"));
                    gr.setOrCreateGameRule(McplusCheats.NO_BLOCKING, "true");
                    ItemStack sword = new ItemStack(Item.swordIron);
                    Item.swordIron.onItemRightClick(sword, sp.worldObj, sp);
                    line("rules noblock: " + (sp.getItemInUse() == null ? "PASS" : "FAIL"));
                    gr.setOrCreateGameRule(McplusCheats.NO_BLOCKING, "false");
                    String tp = McplusGui.locateTp("The nearest village is at x -120, z 344 (52 blocks away)");
                    line("rules locate: " + ("/tp -120 ~ 344".equals(tp) && McplusGui.locateTp("hello is at x 1, z 2") == null ? "PASS" : "FAIL") + " " + tp);
                    StringBuilder bc = new StringBuilder();
                    int px = (int) Math.floor(sp.posX), pz = (int) Math.floor(sp.posZ);
                    for (int k = 0; k < 6; k++) {
                        bc.append(Integer.toHexString(McplusBiomeBlend.color(mc.theWorld, px + k * 400, pz, McplusBiomeBlend.GRASS))).append(' ');
                    }
                    line("rules beta world: " + (McplusBetaColour.betaWorld() != null) + " grass " + bc);
                    bc.setLength(0);
                    for (BiomeGenBase b : new BiomeGenBase[] {BiomeGenBase.plains, BiomeGenBase.forest, BiomeGenBase.extremeHills, BiomeGenBase.jungle, BiomeGenBase.taiga, BiomeGenBase.desert}) {
                        bc.append(b.biomeName).append('=').append(Integer.toHexString(McplusBetaColour.biome(b, McplusBiomeBlend.GRASS, b.getBiomeGrassColor()))).append(' ');
                    }
                    line("rules beta option: " + bc);
                    next(975);
                    break;
                }
                case 975: { // Minecart Speed: a cart pushed along 20 rails that then turn a corner, at 4x and at 1x
                    WorldServer ws = MinecraftServer.getServer().worldServers[0];
                    cartX = MathHelper.floor_double(mc.thePlayer.posX) + 3;
                    cartZ = MathHelper.floor_double(mc.thePlayer.posZ) + 3;
                    for (int i = 0; i <= 20; i++) {
                        ws.setBlock(cartX + i, 199, cartZ, Block.stone.blockID);
                        ws.setBlock(cartX + 20, 199, cartZ + i, Block.stone.blockID);
                    }
                    for (int i = 0; i <= 20; i++) {
                        ws.setBlock(cartX + i, 200, cartZ, Block.rail.blockID);
                    }
                    for (int i = 1; i <= 20; i++) {
                        ws.setBlock(cartX + 20, 200, cartZ + i, Block.rail.blockID);
                    }
                    ws.getGameRules().setOrCreateGameRule(McplusCartSpeed.RULE, "4");
                    cartA = testCart(ws);
                    next(976);
                    break;
                }
                case 976:
                case 977: {
                    WorldServer ws = MinecraftServer.getServer().worldServers[0];
                    if (ws.getTotalWorldTime() - cartT0 < 40) {
                        break;
                    }
                    if (phase == 976) {
                        cartAx = cartA.posX;
                        cartAz = cartA.posZ;
                        cartAy = cartA.posY;
                        cartA.setDead();
                        ws.getGameRules().setOrCreateGameRule(McplusCartSpeed.RULE, "1");
                        cartA = testCart(ws);
                        next(977);
                        break;
                    }
                    boolean turned = Math.abs(cartAx - (cartX + 20.5)) < 0.2 && cartAz > cartZ + 3 && MathHelper.floor_double(cartAy) == 200;
                    double run1 = cartA.posX - (cartX + 1.5);
                    line("rules cart speed: " + (turned && run1 > 10 && run1 < 18.4 && Math.abs(cartA.posZ - (cartZ + 0.5)) < 0.1 ? "PASS" : "FAIL")
                        + String.format(" 4x: round the corner, %.1f along; 1x: %.1f blocks, no corner", cartAz - cartZ - 0.5, run1));
                    line("rules cart parse: " + (McplusCartSpeed.parse("4.1") == 4.0F && McplusCartSpeed.parse("1.3") == 1.25F
                        && McplusCartSpeed.parse("x") == 1.0F && McplusCartSpeed.parse("0.5") == 1.0F ? "PASS" : "FAIL"));
                    cartA.setDead();
                    for (int i = 0; i <= 20; i++) {
                        for (int y = 199; y <= 200; y++) {
                            ws.setBlockToAir(cartX + i, y, cartZ);
                            ws.setBlockToAir(cartX + 20, y, cartZ + i);
                        }
                    }
                    next(971);
                    break;
                }
                case 971:
                    if (elapsed() > 1500 && !rulesLce) {
                        rulesLce = true;
                        wantShot = true; // no hunger bar
                    }
                    if (elapsed() > 2500) {
                        GameRules gr = MinecraftServer.getServer().worldServers[0].getGameRules();
                        gr.setOrCreateGameRule(McplusCheats.BETA_FOOD, "false");
                        gr.setOrCreateGameRule(McplusCheats.NO_SPRINTING, "false");
                        gr.setOrCreateGameRule(McplusCheats.NO_XP, "false");
                        mc.thePlayer.rotationPitch = 0;
                        rulesLce = McplusOptions.menuPanorama;
                        McplusOptions.menuPanorama = true; // LCE look (not saved: put back below)
                        next(972);
                    }
                    break;
                case 972: // Create World and Game Rules screens (they show the world behind while a world is open: fine for a look)
                    if (elapsed() < 200 && !(mc.currentScreen instanceof GuiCreateWorld)) {
                        GuiCreateWorld cw = new GuiCreateWorld(null);
                        mc.displayGuiScreen(cw);
                        rulesBeta = cw.mcplusTestBeta();
                        boolean all = true;
                        for (String r : McplusBeta.RULES) {
                            all &= "true".equals(rulesBeta.get(r));
                        }
                        line("rules: Game Style Beta sets its rules " + (all && "true".equals(rulesBeta.get(McplusCheats.BETA_FOOD)) && "true".equals(rulesBeta.get("doMobSpawning")) ? "PASS" : "FAIL " + rulesBeta));
                    }
                    if (elapsed() > 1500 && elapsed() < 1700) {
                        wantShot = true;
                    }
                    if (elapsed() > 2000 && elapsed() < 2200) {
                        GuiMcplusGameRules gr = new GuiMcplusGameRules(null, rulesBeta);
                        mc.displayGuiScreen(gr);
                        gr.actionPerformed(new GuiButton(111, 0, 0, "")); // the tab of Beta rules
                    }
                    if (elapsed() > 3500 && elapsed() < 3700) {
                        wantShot = true;
                    }
                    if (elapsed() > 4000 && elapsed() < 4200 && mc.currentScreen instanceof GuiMcplusGameRules) {
                        GuiCreateWorld cw = new GuiCreateWorld(null);
                        mc.displayGuiScreen(cw);
                        cw.mcplusTestMoreOptions(); // the World Type slider
                    }
                    if (elapsed() > 5000 && elapsed() < 5200) {
                        wantShot = true;
                    }
                    if (elapsed() > 5600 && !rulesDoneChecked && mc.currentScreen instanceof GuiCreateWorld) {
                        // Done on the More World Options page, clicked on its right half (where Game Rules sits on the first page)
                        rulesDoneChecked = true;
                        GuiCreateWorld cw = (GuiCreateWorld) mc.currentScreen;
                        for (Object o : cw.buttonList) {
                            GuiButton b = (GuiButton) o;
                            if (b.id == 3) {
                                cw.mouseClicked(b.xPosition + b.width - 8, b.yPosition + 10, 0);
                                break;
                            }
                        }
                        line("rules: Done on More World Options stays in Create World " + (mc.currentScreen instanceof GuiCreateWorld ? "PASS" : "FAIL (" + mc.currentScreen + ")"));
                    }
                    if (elapsed() > 6000) {
                        next(973);
                    }
                    break;
                case 973: { // the World tab in both menu styles, a preset of one's own saved and deleted again
                    long t973 = elapsed();
                    if (rulesShown == 0) {
                        rulesShown = 1;
                        rulesBeta = McplusCheats.defaults();
                        GuiMcplusGameRules gr = new GuiMcplusGameRules(null, rulesBeta);
                        mc.displayGuiScreen(gr);
                        line("rules presets: " + gr.testPresets());
                    } else if (rulesShown == 1 && t973 > 900) {
                        rulesShown = 2;
                        wantShot = true;
                    } else if (rulesShown == 2 && t973 > 1400) {
                        rulesShown = 3;
                        mc.displayGuiScreen(new GuiMcplusPresetName((GuiMcplusGameRules) mc.currentScreen, "My rules"));
                    } else if (rulesShown == 3 && t973 > 2000) {
                        rulesShown = 4;
                        wantShot = true;
                    } else if (rulesShown == 4 && t973 > 2500) {
                        rulesShown = 5;
                        McplusOptions.menuPanorama = false;
                        mc.displayGuiScreen(new GuiMcplusGameRules(null, rulesBeta));
                    } else if (rulesShown == 5 && t973 > 3100) {
                        rulesShown = 6;
                        wantShot = true;
                    } else if (rulesShown == 6 && t973 > 3600) {
                        rulesShown = 7;
                        GuiCreateWorld cw = new GuiCreateWorld(null);
                        mc.displayGuiScreen(cw);
                        cw.mcplusTestMoreOptions();
                    } else if (rulesShown == 7 && t973 > 4200) {
                        rulesShown = 8;
                        wantShot = true;
                    }
                    if (t973 > 4800) {
                        McplusOptions.menuPanorama = rulesLce;
                        mc.displayGuiScreen(null);
                        write(mc);
                        mc.shutdown();
                        phase = 9;
                    }
                    break;
                }
                case 1310:
                    if (McplusBlendTest.tick(mc)) {
                        write(mc);
                        mc.shutdown();
                        phase = 9;
                    }
                    break;
                case 1320:
                    if (McplusFlowTest.tick(mc)) {
                        next(5);
                    }
                    break;
                case 1321:
                    if (McplusPlayTest.tick(mc)) {
                        next(5);
                    }
                    break;
                case 1390:
                    if (McplusPlaceTest.tick(mc)) {
                        next(5);
                    }
                    break;
                case 1391:
                    if (McplusDropTest.tick(mc)) {
                        next(5);
                    }
                    break;
                case 1397:
                    if (SHADERFPS ? McplusShaderTest.speed(mc) : McplusShaderTest.tick(mc)) {
                        next(5);
                    }
                    break;
                case 1396:
                    if (McplusOreTest.tick(mc)) {
                        next(5);
                    }
                    break;
                case 1395:
                    if (McplusSpectatorTest.tick(mc)) {
                        next(5);
                    }
                    break;
                case 1300:
                    if (McplusSkinTest.tick(mc)) {
                        next(5);
                    }
                    break;
                case 1100: { // Screenshots gallery: a test picture (newest) shows first; view, next, copy, rename, delete
                    try {
                        java.awt.image.BufferedImage im = new java.awt.image.BufferedImage(1280, 720, java.awt.image.BufferedImage.TYPE_INT_RGB);
                        java.awt.Graphics2D g = im.createGraphics();
                        g.setPaint(new java.awt.GradientPaint(0, 0, java.awt.Color.ORANGE, 1280, 720, java.awt.Color.BLUE));
                        g.fillRect(0, 0, 1280, 720);
                        g.dispose();
                        galTest = new java.io.File(McplusShots.dir(mc), "zz gallery test.png");
                        javax.imageio.ImageIO.write(im, "png", galTest);
                        galTest.setLastModified(System.currentTimeMillis() + 3600000L);
                    } catch (Exception ex) {
                        line("gallery: couldn't make the test picture FAIL " + ex);
                    }
                    GuiMcplusShots.forceLce = false;
                    GuiMcplusShots.chosen = 0;
                    long t0 = System.nanoTime();
                    mc.displayGuiScreen(new GuiMcplusShots(null));
                    GuiMcplusShots gs = (GuiMcplusShots) mc.currentScreen;
                    line("gallery: " + gs.files().size() + " pictures listed in " + (System.nanoTime() - t0) / 1000000L + " ms, test picture first "
                        + (gs.files().size() > 0 && gs.files().get(0).equals(galTest) ? "PASS" : "FAIL"));
                    next(1101);
                    break;
                }
                case 1101:
                    if (elapsed() > 2500 && !wantShot && !dlcShot) {
                        McplusShots.Pic p = McplusShots.get(galTest, McplusShots.THUMB);
                        line("gallery: small copy loaded " + (p.tex >= 0 && p.w == 1280 ? "PASS" : "FAIL"));
                        dlcShot = true;
                        wantShot = true; // Java look
                    }
                    if (elapsed() > 3500) {
                        dlcShot = false;
                        GuiMcplusShots.forceLce = true;
                        McplusController.fake = true; // the controller look: prompts above the buttons
                        java.util.Arrays.fill(McplusController.fakeDown, false);
                        java.util.Arrays.fill(McplusController.fakeAxes, 0.0F);
                        mc.displayGuiScreen(new GuiMcplusShots(null));
                        next(1102);
                    }
                    break;
                case 1102:
                    if (elapsed() > 3400 && !dlcShot) {
                        dlcShot = true;
                        wantShot = true; // LCE look, controller layout (after the stick was used)
                    }
                    if (elapsed() > 2500 && elapsed() < 3200) {
                        McplusController.fakeAxes[3] = 1.0F; // right stick down: scrolls
                    }
                    if (elapsed() > 3200 && elapsed() < 4400) {
                        McplusController.fakeAxes[3] = 0.0F;
                    }
                    if (elapsed() > 3500 && galStep == 0) {
                        galStep = 1;
                        mc.currentScreen.mcplusPadButton(McplusController.DOWN);
                        line("gallery: D-pad goes to the buttons " + (((GuiMcplusShots) mc.currentScreen).padButton() == 0 ? "PASS" : "FAIL"));
                    }
                    if (elapsed() > 3700 && elapsed() < 3800) {
                        McplusController.fakeAxes[1] = 1.0F; // left stick down: back to the pictures
                    }
                    if (elapsed() > 3800 && galStep == 1) {
                        galStep = 2;
                        McplusController.fakeAxes[1] = 0.0F;
                        line("gallery: left stick goes back to the pictures " + (((GuiMcplusShots) mc.currentScreen).padButton() == -1 ? "PASS" : "FAIL"));
                    }
                    if (elapsed() > 4400) {
                        GuiMcplusShots g = (GuiMcplusShots) mc.currentScreen;
                        line("gallery: right stick scrolls " + (g.scrollNow() > 20.0F ? "PASS" : "FAIL " + g.scrollNow()));
                        g.choose(0);
                        dlcShot = false;
                        mc.currentScreen.mcplusPadButton(McplusController.A);
                        line("gallery: A opens the picture " + (mc.currentScreen instanceof GuiMcplusShotView ? "PASS" : "FAIL"));
                        next(1103);
                    }
                    break;
                case 1103:
                    if (elapsed() > 1500 && !dlcShot) {
                        McplusShots.Pic p = McplusShots.get(galTest, McplusShots.FULL);
                        line("gallery: full picture loaded " + (p.tex >= 0 ? "PASS" : "FAIL"));
                        dlcShot = true;
                        wantShot = true; // the viewer
                    }
                    if (elapsed() > 2500) {
                        dlcShot = false;
                        galView = (GuiMcplusShotView) mc.currentScreen;
                        mc.displayGuiScreen(new GuiRenameWorld(galView, mc.getIntegratedServer().getFolderName()));
                        next(1105);
                    }
                    break;
                case 1105:
                    if (elapsed() > 1000 && !dlcShot) {
                        dlcShot = true;
                        wantShot = true; // Rename World in the same window
                    }
                    if (elapsed() > 2000) {
                        dlcShot = false;
                        mc.displayGuiScreen(new GuiMcplusShotRename(galView, galTest));
                        next(1104);
                    }
                    break;
                case 1104:
                    if (elapsed() > 1000 && !dlcShot) {
                        dlcShot = true;
                        wantShot = true; // the rename window
                    }
                    if (elapsed() > 2000) {
                        dlcShot = false;
                        mc.displayGuiScreen(galView);
                        GuiMcplusShotView v = galView;
                        v.mcplusPadButton(McplusController.RB);
                        boolean moved = GuiMcplusShots.chosen == 1;
                        v.mcplusPadButton(McplusController.LB);
                        line("gallery: RB/LB next and back " + (moved && GuiMcplusShots.chosen == 0 ? "PASS" : "FAIL"));
                        v.actionPerformed((GuiButton) v.buttonList.get(3)); // Duplicate
                        java.io.File copy = new java.io.File(galTest.getParentFile(), "zz gallery test (copy).png");
                        line("gallery: Duplicate " + (copy.exists() ? "PASS" : "FAIL"));
                        line("gallery: bad name refused " + (McplusShots.badName(copy, "a/b") != null && McplusShots.badName(copy, "zz gallery test") != null ? "PASS" : "FAIL"));
                        java.io.File ren = McplusShots.rename(copy, "zz gallery renamed");
                        line("gallery: Rename " + (ren != null && ren.exists() && !copy.exists() ? "PASS" : "FAIL"));
                        line("gallery: Delete to the Recycle Bin " + (ren != null && McplusShots.recycle(ren) ? "PASS" : "FAIL"));
                        v.mcplusPadButton(McplusController.B);
                        line("gallery: B back to the grid " + (mc.currentScreen instanceof GuiMcplusShots ? "PASS" : "FAIL"));
                        mc.currentScreen.mcplusPadButton(McplusController.B);
                        McplusShots.forget(galTest);
                        galTest.delete();
                        GuiMcplusShots.forceLce = false;
                        McplusController.fake = false;
                        write(mc);
                        mc.shutdown();
                        phase = 9;
                    }
                    break;
                case 958: {
                    McplusOptionPages.applyLook(2);
                    boolean asks = McplusOptionPages.hasLook(2) && !McplusDlc.goldenDays(mc);
                    GuiScreen page = McplusOptionPages.misc(null);
                    mc.displayGuiScreen(page);
                    page.confirmClicked(true, 1);
                    line("gold: nothing there, then the list of packs: " + (asks && mc.currentScreen instanceof GuiMcplusDlc ? "PASS" : "FAIL"));
                    next(959);
                    break;
                }
                case 959:
                    if (McplusDlc.inUse(mc, McplusDlc.ENTRIES.get(1)) || elapsed() > 60000) {
                        boolean on = McplusDlc.inUse(mc, McplusDlc.ENTRIES.get(1)) && McplusOptions.goldenDays && McplusOptions.resourcePacks.endsWith("Golden Days.zip");
                        line("gold: downloaded and switched on " + (on ? "PASS" : "FAIL " + McplusDlc.ENTRIES.get(1).status));
                        line("gold: Silver Days came with it " + (McplusDlc.packFile(mc, McplusDlc.ENTRIES.get(0)).exists() ? "PASS" : "FAIL"));
                        McplusOptionPages.applyLook(0);
                        line("gold: off with another look " + (McplusOptionPages.hasLook(0) && !McplusDlc.inUse(mc, McplusDlc.ENTRIES.get(1)) && McplusDlc.goldenDays(mc) ? "PASS" : "FAIL"));
                        write(mc);
                        mc.shutdown();
                        phase = 9;
                    }
                    break;
                case 960: { // Downloadable Content: Golden Days fetched and translated into the cache (the player's packs untouched)
                    McplusController.fake = true;
                    McplusMouse.setPosition(mc.displayWidth / 2, mc.displayHeight / 2);
                    mc.displayGuiScreen(new GuiMcplusDlc(null));
                    dlcTest = new java.io.File(mc.mcDataDir, "mcplus-cache/dlc/test.zip");
                    dlcTest.delete();
                    dlcResult = null;
                    Thread th = new Thread(() -> {
                        try {
                            McplusDlc.fetch(mc, McplusDlc.ENTRIES.get(0), dlcTest); // Silver Days, which is Golden Days with less
                            silverTest = silverCheck(dlcTest);
                            McplusDlc.fetch(mc, McplusDlc.ENTRIES.get(1), dlcTest);
                            for (int i = 3; i < 5; i++) { // the old game's own pictures
                                java.io.File old = new java.io.File(mc.mcDataDir, "mcplus-cache/dlc/test" + i + ".zip");
                                McplusDlc.fetch(mc, McplusDlc.ENTRIES.get(i), old);
                                try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(old)) {
                                    if (z.getEntry("terrain.png") == null || z.getEntry("mob/zombie.png") == null || z.getEntry("gui/icons.png") != null) {
                                        throw new Exception("old pack " + i + " has the wrong files");
                                    }
                                }
                                try (McplusPackWrap wrap = new McplusPackWrap(new FileResourcePack(old))) {
                                    java.awt.image.BufferedImage zombie = javax.imageio.ImageIO.read(wrap.getInputStream(new ResourceLocation("textures/entity/zombie/zombie.png")));
                                    if (zombie.getWidth() != zombie.getHeight() || wrap.resourceExists(new ResourceLocation("textures/blocks/stonebrick.png"))) {
                                        throw new Exception("old pack " + i + " read wrongly");
                                    }
                                }
                                if (!Boolean.getBoolean("mcplus.keepdlc")) {
                                    old.delete();
                                }
                            }
                            dlcResult = "ok";
                        } catch (Exception ex) {
                            dlcResult = String.valueOf(ex);
                        }
                    });
                    th.setDaemon(true);
                    th.start();
                    next(961);
                    break;
                }
                case 961:
                    if (elapsed() > 1500 && !wantShot && !dlcShot) {
                        dlcShot = true;
                        wantShot = true; // the menu
                        dlcAt = elapsed() + 300;
                    }
                    if (dlcShot && dlcDown < McplusDlc.ENTRIES.size() * 2 - 2 && elapsed() > dlcAt) { // the D-pad down through the list, to its end and on to Done
                        dlcAt = elapsed() + 60;
                        McplusController.fakeDown[McplusController.DOWN] = dlcDown++ % 2 == 0;
                        if (dlcDown == McplusDlc.ENTRIES.size() * 2 - 2) {
                            wantShot = true;
                            int[] o = McplusController.selected();
                            line("dlc list: " + McplusDlc.ENTRIES.size() + " packs, the pad ends at the last " + (((GuiMcplusDlc) mc.currentScreen).testAtEnd() && o != null ? "PASS" : "FAIL " + ((GuiMcplusDlc) mc.currentScreen).testAtEnd() + " " + java.util.Arrays.toString(o)));
                        }
                    }
                    if (dlcResult != null && dlcDown == McplusDlc.ENTRIES.size() * 2 - 2 && elapsed() > dlcAt + 500 || elapsed() > 180000) {
                        McplusController.fake = false;
                        line("dlc silver days: " + silverTest);
                        line("dlc build: " + ("ok".equals(dlcResult) ? "PASS" : "FAIL " + dlcResult));
                        int oggs = 0;
                        String sounds = "";
                        try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(dlcTest)) {
                            for (java.util.Enumeration<? extends java.util.zip.ZipEntry> en = z.entries(); en.hasMoreElements();) {
                                oggs += en.nextElement().getName().endsWith(".ogg") ? 1 : 0;
                            }
                            java.util.zip.ZipEntry j = z.getEntry("assets/minecraft/sounds.json");
                            sounds = j == null ? "" : new String(org.apache.commons.io.IOUtils.toByteArray(z.getInputStream(j)), "UTF-8");
                        } catch (Exception ex) {
                            sounds = String.valueOf(ex);
                        }
                        line("dlc sounds: " + (oggs > 10 && sounds.contains("random.chestopen") && sounds.contains("goldendays/") ? "PASS" : "FAIL")
                            + " " + oggs + " files, " + (sounds.split("\"replace\"").length - 1) + " sound names: "
                            + sounds.substring(0, Math.min(300, sounds.length())));
                        boolean icons = true;
                        for (McplusDlc.Entry e : McplusDlc.ENTRIES) {
                            icons &= McplusDlc.iconFile(mc, e).exists();
                        }
                        line("dlc icons: " + (icons ? "PASS" : "FAIL"));
                        // the player's own packs as loaded now: where 1.6.4's sounds come from
                        for (String ev : new String[] {"step.grass", "dig.grass", "random.chestopen", "damage.hit"}) {
                            java.util.List<?> l = mc.sndManager.mcplusEntries(ev);
                            StringBuilder b = new StringBuilder();
                            for (Object o : l == null ? new ArrayList<Object>() : l) {
                                b.append(((SoundPoolEntry) o).getSoundName()).append(' ');
                            }
                            line("dlc now " + ev + ": " + b);
                        }
                        try (java.io.InputStream in = mc.getResourceManager().getResource(new ResourceLocation("sound/step/grass1.ogg")).getInputStream()) {
                            line("dlc now step/grass1.ogg: " + org.apache.commons.io.IOUtils.toByteArray(in).length + " bytes");
                        } catch (Exception ex) {
                            line("dlc now step/grass1.ogg: " + ex);
                        }
                        dlcTest.delete();
                        mc.displayGuiScreen(null);
                        if (flag("mcplus.autotest.packroom")) {
                            packRoom(mc);
                        } else {
                            mc.thePlayer.rotationPitch = 15.0F;
                        }
                        next(962);
                    }
                    break;
                case 962: // the world with the player's packs (Golden Days Alpha: grass not coloured twice), then Beta colours
                    if (elapsed() > 3000 && dlcShot) {
                        dlcShot = false;
                        wantShot = true;
                    }
                    if (elapsed() > 3500 && !McplusOptions.betaColours) {
                        McplusOptions.betaColours = true; // not saved: put back below
                        mc.renderGlobal.loadRenderers();
                    }
                    if (elapsed() > 7500 && !dlcShot) {
                        dlcShot = true;
                        wantShot = true;
                    }
                    if (elapsed() > 8500) {
                        StringBuilder bc = new StringBuilder();
                        for (int i = 0; i < 8; i++) {
                            int px = (int) mc.thePlayer.posX + i * 60, pz = (int) mc.thePlayer.posZ + i * 37;
                            bc.append(String.format("%06X/%06X ", McplusBiomeBlend.color(mc.theWorld, px, pz, McplusBiomeBlend.GRASS),
                                McplusBiomeBlend.color(mc.theWorld, px, pz, McplusBiomeBlend.FOLIAGE)));
                        }
                        line("dlc beta grass/leaf colours: " + bc);
                        McplusOptions.betaColours = false;
                        line("dlc tint: grass " + McplusPackTint.grass + ", oak leaves " + McplusPackTint.leaves[0] + ", tall grass " + McplusPackTint.tallGrass);
                        write(mc);
                        mc.shutdown();
                        phase = 9;
                    }
                    break;
                case 950: // statistics: each tab's screenshot
                case 951:
                case 952: {
                    if (elapsed() < 300) {
                        break;
                    }
                    if (!(mc.currentScreen instanceof GuiStats)) {
                        mc.displayGuiScreen(new GuiStats(new GuiIngameMenu(), mc.statFileWriter));
                        break;
                    }
                    if (elapsed() < 1500) {
                        break;
                    }
                    if (!clightShot) {
                        clightShot = true;
                        ((GuiStats) mc.currentScreen).mcplusTab(phase - 950);
                        break;
                    }
                    if (elapsed() < 2500) {
                        break;
                    }
                    if (!wantShot && elapsed() < 2600) {
                        wantShot = true;
                        break;
                    }
                    if (elapsed() < 3500) {
                        break;
                    }
                    clightShot = false;
                    if (phase < 952) {
                        next(phase + 1);
                    } else {
                        write(mc);
                        mc.shutdown();
                        phase = 9;
                    }
                    break;
                }
                case 990: { // isometric screenshots, with .isonether in the Nether, with .isoshaders with Silver Shaders
                    if (flag("mcplus.autotest.isoshaders")) {
                        McplusOptions.shaderPack = McplusShaderPack.BUILT_IN;
                    }
                    if (flag("mcplus.autotest.isonether")) {
                        if (!isoWent) {
                            isoWent = true;
                            EntityPlayerMP sp = (EntityPlayerMP) MinecraftServer.getServer().worldServers[0].playerEntities.get(0);
                            MinecraftServer.getServer().worldServers[0].mcplusTasks.add(() -> {
                                MinecraftServer.getServer().getConfigurationManager().transferPlayerToDimension(sp, -1);
                                sp.timeUntilPortal = 100000;
                            });
                        }
                        if (elapsed() < 12000) {
                            if (elapsed() > 8000 && mc.thePlayer.dimension == -1) { // out of the portal: it closes menus
                                WorldServer nw = MinecraftServer.getServer().worldServerForDimension(-1);
                                int nx = MathHelper.floor_double(mc.thePlayer.posX), ny = MathHelper.floor_double(mc.thePlayer.posY), nz = MathHelper.floor_double(mc.thePlayer.posZ);
                                nw.mcplusTasks.add(() -> {
                                    for (int i = -125; i < 125; i++) {
                                        if (nw.getBlockId(nx + i % 5 % 3, ny + i / 25, nz + i / 5 % 3) == Block.portal.blockID) {
                                            nw.setBlock(nx + i % 5 % 3, ny + i / 25, nz + i / 5 % 3, 0, 0, 2);
                                        }
                                    }
                                });
                            }
                            break;
                        }
                    } // isometric screenshots: pause menu button, pad flicks, sticks, triggers, A, B
                    GuiIngameMenu menu = new GuiIngameMenu();
                    mc.displayGuiScreen(menu);
                    boolean has = false;
                    for (Object o : menu.buttonList) {
                        has |= ((GuiButton) o).id == 71 && "Isometric Screenshot".equals(((GuiButton) o).displayString);
                    }
                    line("iso: pause menu button " + (has ? "PASS" : "FAIL"));
                    McplusController.fake = true;
                    java.util.Arrays.fill(McplusController.fakeDown, false);
                    java.util.Arrays.fill(McplusController.fakeAxes, 0.0F);
                    isoMeshes = isoMeshes(mc);
                    isoServer = mc.getIntegratedServer().worldServerForDimension(mc.thePlayer.dimension).theChunkProviderServer.getLoadedChunkCount();
                    isoPos = mc.thePlayer.posX;
                    mc.displayGuiScreen(new GuiMcplusIso(menu));
                    next(991);
                    break;
                }
                case 991:
                    if (elapsed() / 300L > isoLog.split(" ").length && elapsed() < 2500L) {
                        isoLog += " " + isoMeshes(mc);
                    }
                    if (elapsed() < 2500) {
                        break;
                    }
                    line("iso: meshes every 0.3 s after opening:" + isoLog);
                    line("iso: mode on, player shown by default " + (McplusIso.active && mc.gameSettings.thirdPersonView == 1 ? "PASS" : "FAIL"));
                    line("iso: paused " + (mc.currentScreen.doesGuiPauseGame() ? "PASS" : "FAIL") + ", area " + (McplusIso.areaX1 - McplusIso.areaX0) + "x" + (McplusIso.areaZ1 - McplusIso.areaZ0));
                    isoChunks = (McplusIso.areaX1 - McplusIso.areaX0) * (McplusIso.areaZ1 - McplusIso.areaZ0) / 256;
                    McplusController.markUsed();
                    wantShot = true; // the screen with its panel and pad prompts
                    isoA = McplusIso.targetYaw;
                    McplusController.fakeAxes[2] = 1.0F; // right stick flicked right
                    next(992);
                    break;
                case 992:
                    if (elapsed() < 600) {
                        break;
                    }
                    McplusController.fakeAxes[2] = 0.0F;
                    line("iso: right stick flick turns a step (45) " + (McplusIso.targetYaw == isoA + 45.0F ? "PASS" : "FAIL " + isoA + " -> " + McplusIso.targetYaw));
                    next(993);
                    break;
                case 993:
                    McplusController.fakeAxes[3] = elapsed() < 300 ? 0.0F : -1.0F; // back to the middle, then flicked up: top down
                    if (elapsed() < 900) {
                        break;
                    }
                    McplusController.fakeAxes[3] = 0.0F;
                    line("iso: flick up goes top down " + (McplusIso.targetPitch == McplusIso.TOP_TILT ? "PASS" : "FAIL " + McplusIso.targetPitch));
                    isoA = McplusIso.zoom;
                    isoX = McplusIso.cx + McplusIso.cz;
                    McplusController.fakeDown[McplusController.RT] = true;
                    McplusController.fakeAxes[0] = 1.0F;
                    next(994);
                    break;
                case 994: {
                    if (elapsed() < 800) {
                        break;
                    }
                    McplusController.fakeDown[McplusController.RT] = false;
                    McplusController.fakeAxes[0] = 0.0F;
                    line("iso: RT zooms in " + (McplusIso.zoom < isoA ? "PASS" : "FAIL " + isoA + " -> " + McplusIso.zoom));
                    line("iso: left stick moves " + (McplusIso.cx + McplusIso.cz != isoX ? "PASS" : "FAIL"));
                    McplusIso.zoomBy(mc, 2.5F);
                    McplusIso.tiltTo(McplusIso.ISO_TILT);
                    McplusIso.scale = 1;
                    String[] f = new java.io.File(mc.mcDataDir, "screenshots").list();
                    isoFiles = f == null ? 0 : f.length;
                    next(995);
                    break;
                }
                case 995:
                    if (elapsed() < 1500) {
                        break;
                    }
                    if (isoFiles >= 0 && elapsed() < 1800) { // the pad's A on Take Screenshot
                        GuiMcplusIso s = (GuiMcplusIso) mc.currentScreen;
                        for (Object o : s.buttonList) {
                            GuiButton b = (GuiButton) o;
                            if (b.id == 11) {
                                s.mcplusPadClick(b.xPosition + 10, b.yPosition + 10, 0, true);
                                s.mcplusPadClick(b.xPosition + 10, b.yPosition + 10, 0, false);
                            }
                        }
                        isoFiles = -1 - isoFiles; // pressed once
                    }
                    if (elapsed() < 5000) {
                        break;
                    }
                    isoFiles = -1 - isoFiles;
                    line("iso: Take Screenshot saves a 1x picture " + (isoCheck(mc, 1) ? "PASS" : "FAIL"));
                    McplusIso.scale = 2;
                    McplusIso.time = 1000L; // Day, client only
                    McplusIso.fog = 0; // the black edges show
                    McplusIso.showPlayer = true;
                    McplusIso.applyPlayer(mc);
                    McplusIso.setLayer(mc, true);
                    int isoSky = mc.theWorld.getTopSolidOrLiquidBlock(MathHelper.floor_double(mc.thePlayer.posX), MathHelper.floor_double(mc.thePlayer.posZ));
                    boolean open = isoSky <= mc.thePlayer.boundingBox.minY + 0.5;
                    line("iso: layer " + (open ? "nothing cut in the open " + (!McplusIso.layer() ? "PASS" : "FAIL at " + McplusIso.cutY)
                        : "cut at y " + McplusIso.cutY + " " + (McplusIso.cutY > mc.thePlayer.boundingBox.minY ? "PASS" : "FAIL")));
                    line("iso: shown area while paused " + isoChunks + " -> " + (McplusIso.areaX1 - McplusIso.areaX0) * (McplusIso.areaZ1 - McplusIso.areaZ0) / 256 + " chunks (square of loaded columns)");
                    GuiMcplusIso gs = (GuiMcplusIso) mc.currentScreen;
                    for (Object o : gs.buttonList) {
                        if (((GuiButton) o).id == 8) {
                            gs.actionPerformed((GuiButton) o);
                        }
                    }
                    line("iso: Game button runs the game " + (!gs.doesGuiPauseGame() ? "PASS" : "FAIL"));
                    for (Object o : gs.buttonList) {
                        if (((GuiButton) o).id == 8) {
                            gs.actionPerformed((GuiButton) o);
                        }
                    }
                    McplusIso.setLayer(mc, false);
                    McplusIso.zoom = McplusIso.targetZoom = McplusIso.maxZoom(mc); // the whole loaded area: fog round the middle, black edges
                    McplusController.fake = false;
                    next(9951);
                    break;
                case 9951:
                    if (elapsed() == 0 || elapsed() < 4000) { // the chunks rebuild without the cut blocks
                        break;
                    }
                    ((GuiMcplusIso) mc.currentScreen).keyTyped(' ', 57);
                    next(996);
                    break;
                case 996:
                    if (elapsed() < 6000) {
                        break;
                    }
                    if (isoFiles >= 0) {
                        line("iso: 2x picture is twice the window " + (isoCheck(mc, 2) ? "PASS" : "FAIL"));
                        isoFiles = -1;
                        phaseStart = System.currentTimeMillis() - 6000L; // reading the big picture takes longer than B is held
                    }
                    McplusController.fake = true;
                    McplusController.fakeDown[McplusController.B] = elapsed() < 6300;
                    if (elapsed() < 7000) {
                        break;
                    }
                    line("iso: chunk meshes before " + isoMeshes + ", after leaving " + isoMeshes(mc) + (isoMeshes(mc) >= isoMeshes * 0.97 ? " PASS" : " FAIL") + ", chunks on the server " + isoServer + " -> "
                        + mc.getIntegratedServer().worldServerForDimension(mc.thePlayer.dimension).theChunkProviderServer.getLoadedChunkCount() + ", player stayed " + (Math.abs(mc.thePlayer.posX - isoPos) < 2.0 ? "PASS" : "FAIL"));
                    line("iso: layer off again after leaving " + (!McplusIso.layer() ? "PASS" : "FAIL"));
                    line("iso: B goes back to the pause menu, mode off " + (!McplusIso.active && mc.currentScreen instanceof GuiIngameMenu ? "PASS" : "FAIL " + mc.currentScreen));
                    McplusController.fake = false;
                    write(mc);
                    mc.shutdown();
                    phase = 9;
                    break;
                case 915: { // a world dropped on the game's own window turns up in the world list
                    mc.displayGuiScreen(new GuiSelectWorld(null));
                    next(916);
                    break;
                }
                case 916:
                    if (elapsed() > 1500) {
                        java.io.File from = new java.io.File(mc.mcDataDir, "drop-test/Dropped W\u00f6rld");
                        from.mkdirs();
                        java.nio.file.Files.copy(new java.io.File(mc.mcDataDir,
                            "saves/" + mc.getIntegratedServer().getFolderName() + "/level.dat").toPath(), new java.io.File(from, "level.dat").toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                        McplusWindowDrop.testDrop(from);
                        next(917);
                    }
                    break;
                case 917:
                    if (elapsed() > 3000) {
                        java.io.File to = new java.io.File(mc.mcDataDir, "saves/Dropped W\u00f6rld");
                        line("dropped on the window: " + (new java.io.File(to, "level.dat").isFile() ? "PASS" : "FAIL"));
                        new java.io.File(to, "level.dat").delete();
                        to.delete();
                        wantShot = true;
                        next(918);
                    }
                    break;
                case 918:
                    if (elapsed() > 1000) {
                        write(mc);
                        mc.shutdown();
                        phase = 9;
                    }
                    break;
                case 920: { // notes: the pause menu's button, typing, Done, and reading it back
                    mc.displayGuiScreen(new GuiIngameMenu());
                    wantShot = true;
                    next(921);
                    break;
                }
                case 921:
                    if (elapsed() < 1000) {
                        break;
                    }
                    mc.displayGuiScreen(new GuiMcplusNotes(mc.currentScreen));
                    next(922);
                    break;
                case 922: {
                    if (elapsed() < 1000) {
                        break;
                    }
                    GuiMcplusNotes n = (GuiMcplusNotes) mc.currentScreen;
                    line("notes: host may edit " + (n.editable() ? "PASS" : "FAIL"));
                    for (char c : "Base: x 120, z -48".toCharArray()) {
                        n.keyTyped(c, 0);
                    }
                    n.keyTyped('\r', 28);
                    for (char c : "A long second line that has to wrap round inside the box, because it is much wider than the panel can show.".toCharArray()) {
                        n.keyTyped(c, 0);
                    }
                    n.keyTyped((char) 1, 30); // Ctrl+A: everything selected in the screenshot
                    wantShot = true;
                    next(923);
                    break;
                }
                case 923:
                    if (elapsed() < 1000) {
                        break;
                    }
                    ((GuiMcplusNotes) mc.currentScreen).keyTyped((char) 27, 1); // Escape saves and goes back
                    line("notes: Escape back to the pause menu " + (mc.currentScreen instanceof GuiIngameMenu ? "PASS" : "FAIL"));
                    next(924);
                    break;
                case 924: {
                    if (elapsed() < 1000) {
                        break;
                    }
                    String saved = McplusNotes.read(MinecraftServer.getServer());
                    line("notes: saved in the world " + (saved.startsWith("Base: x 120, z -48\nA long second") && saved.endsWith("can show.") ? "PASS" : "FAIL: " + saved));
                    mc.displayGuiScreen(new GuiMcplusNotes(mc.currentScreen));
                    next(925);
                    break;
                }
                case 925: {
                    if (elapsed() < 1000) {
                        break;
                    }
                    GuiMcplusNotes n = (GuiMcplusNotes) mc.currentScreen;
                    line("notes: read back " + (String.valueOf(n.typing()[0]).endsWith("can show.") ? "PASS" : "FAIL: " + n.typing()[0]));
                    n.keyTyped((char) 27, 1);
                    write(mc);
                    mc.shutdown();
                    phase = 9;
                    break;
                }
                case 900: { // water: a flat floor to place on and scoop from, bucket in hand
                    if (elapsed() < (waterRound == 0 ? 2000 : 800)) {
                        break;
                    }
                    if (waterRound == 12) {
                        line("water: " + waterOk + "/12 bucket uses seen by the server and the client " + (waterOk == 12 ? "PASS" : "FAIL"));
                        write(mc);
                        mc.shutdown();
                        phase = 9;
                        break;
                    }
                    int px = MathHelper.floor_double(mc.thePlayer.posX), py = MathHelper.floor_double(mc.thePlayer.boundingBox.minY + 0.01);
                    int pz = MathHelper.floor_double(mc.thePlayer.posZ);
                    int[][] at = {{3, 0}, {-3, 0}, {0, 3}, {0, -3}, {2, 2}, {-2, -2}};
                    waterX = px + at[waterRound % 6][0];
                    waterY = py;
                    waterZ = pz + at[waterRound % 6][1];
                    boolean scoop = waterRound % 2 == 1;
                    WorldServer w = MinecraftServer.getServer().worldServers[0];
                    int x = waterX, y = waterY, z = waterZ;
                    w.mcplusTasks.add(() -> {
                        for (int ix = px - 4; ix <= px + 4; ix++) {
                            for (int iz = pz - 4; iz <= pz + 4; iz++) {
                                w.setBlock(ix, py - 1, iz, Block.stone.blockID, 0, 2);
                                for (int iy = py; iy <= py + 2; iy++) {
                                    w.setBlock(ix, iy, iz, 0, 0, 2);
                                }
                            }
                        }
                        if (scoop) {
                            w.setBlock(x, y, z, Block.waterStill.blockID, 0, 2);
                        }
                        EntityPlayerMP sp = (EntityPlayerMP) w.playerEntities.get(0);
                        sp.setGameType(EnumGameType.SURVIVAL);
                        sp.inventory.clearInventory(-1, -1);
                        sp.inventory.setInventorySlotContents(sp.inventory.currentItem, new ItemStack(scoop ? Item.bucketEmpty : Item.bucketWater));
                        sp.sendContainerToPlayer(sp.inventoryContainer);
                    });
                    next(901);
                    break;
                }
                case 901: {
                    if (elapsed() < 150) { // before the placed source starts flowing
                        break;
                    }
                    ItemStack held = mc.thePlayer.inventory.getCurrentItem();
                    if (held == null) {
                        line("water round " + waterRound + ": no bucket in hand");
                        waterRound++;
                        next(900);
                        break;
                    }
                    double dx = waterX + 0.5 - mc.thePlayer.posX, dz = waterZ + 0.5 - mc.thePlayer.posZ;
                    double dy = waterY + (waterRound % 2 == 1 ? 0.5 : 0.0) - mc.thePlayer.posY;
                    // the look changes and the bucket is used in the same tick, as with a flick of the mouse
                    mc.thePlayer.rotationYaw = (float) (Math.atan2(dz, dx) * 180.0 / Math.PI) - 90.0F;
                    mc.thePlayer.rotationPitch = (float) -(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)) * 180.0 / Math.PI);
                    mc.playerController.sendUseItem(mc.thePlayer, mc.theWorld, held);
                    next(902);
                    break;
                }
                case 902: {
                    if (elapsed() < 600) {
                        break;
                    }
                    boolean scoop = waterRound % 2 == 1;
                    WorldServer w = MinecraftServer.getServer().worldServers[0];
                    EntityPlayerMP sp = (EntityPlayerMP) w.playerEntities.get(0);
                    ItemStack server = sp.inventory.getCurrentItem(), client = mc.thePlayer.inventory.getCurrentItem();
                    int want = scoop ? Item.bucketWater.itemID : Item.bucketEmpty.itemID;
                    boolean serverWet = w.getBlockMaterial(waterX, waterY, waterZ) == Material.water;
                    boolean clientWet = mc.theWorld.getBlockMaterial(waterX, waterY, waterZ) == Material.water;
                    if (server != null && server.itemID == want && client != null && client.itemID == want && serverWet != scoop && clientWet != scoop) {
                        waterOk++;
                    } else {
                        line("water round " + waterRound + (scoop ? " scoop" : " place") + ": server water " + serverWet + ", client water " + clientWet);
                    }
                    waterRound++;
                    next(900);
                    break;
                }
                case 400:
                case 401:
                case 402: {
                    // coloured light: 400 on, 401 off, 402 on again after a torch is removed
                    mc.thePlayer.capabilities.isFlying = true;
                    mc.thePlayer.setPosition(occX + (phase == 402 ? 9.5 : 4.5), phase == 402 ? 198.0 : 199.0, occZ + (phase == 402 ? -20.0 : 0.5)); // 402: the portal room
                    mc.thePlayer.motionX = mc.thePlayer.motionY = mc.thePlayer.motionZ = 0.0;
                    mc.thePlayer.rotationYaw = -90.0F;
                    mc.thePlayer.rotationPitch = phase == 402 ? 15.0F : 25.0F;
                    if (elapsed() < 7000) {
                        break;
                    }
                    if (!clightShot) {
                        clightShot = true;
                        if (phase != 401) {
                            // ours against vanilla: the brightest channel is vanilla's block light (every colour here has one channel at 1)
                            int lit = 0, diff = 0, warm = 0, vanillaMore = 0;
                            String firstDiff = "";
                            for (int x = occX - 14; x <= occX + 36; x++) {
                                for (int y = 180; y <= 220; y++) {
                                    for (int z = occZ - 25; z <= occZ + 25; z++) {
                                        int v = mc.theWorld.getSavedLightValue(EnumSkyBlock.Block, x, y, z);
                                        int c = McplusColorLight.levelAt(mc.theWorld, x, y, z);
                                        int m = Math.max(c & 15, Math.max(c >> 4 & 15, c >> 8 & 15));
                                        if (v > 0 || m > 0) {
                                            lit++;
                                            if (v != m) {
                                                if (v > m) vanillaMore++;
                                                if (diff++ % 300 == 0 && firstDiff.length() < 400) firstDiff += " [" + (x - occX) + " " + y + " " + (z - occZ) + " id " + mc.theWorld.getBlockId(x, y, z)
                                                    + ": vanilla " + v + ", ours " + Integer.toHexString(c) + "]";
                                            }
                                            if ((c & 15) > (c >> 8 & 15)) {
                                                warm++;
                                            }
                                        }
                                    }
                                }
                            }
                            int rt = McplusColorLight.levelAt(mc.theWorld, occX + 24, 197, occZ);
                            line(String.format(Locale.ROOT, "coloured light%s: %d lit blocks, %d differ from vanilla's level (%d where vanilla is brighter; the rest are blocks vanilla's light update left dark)%s, %d warmer than white; next to the redstone torch r%d g%d b%d  %s",
                                phase == 402 ? " (after removing a torch)" : "", lit, diff, vanillaMore, firstDiff, warm, rt & 15, rt >> 4 & 15, rt >> 8 & 15,
                                lit > 500 && vanillaMore == 0 && warm > lit / 3 && (rt & 15) > (rt >> 8 & 15) + 3 ? "PASS" : "FAIL"));
                            int ore = McplusColorLight.levelAt(mc.theWorld, occX + 30, 197, occZ);
                            boolean oreOn = McplusColorLight.emitColour(Block.oreDiamond.blockID) != 0; // ores in the light table
                            line(String.format(Locale.ROOT, "  glowing ore (Dynamic Lights %s): above a diamond ore r%d g%d b%d  %s", oreOn ? "on" : "off",
                                ore & 15, ore >> 4 & 15, ore >> 8 & 15,
                                oreOn ? (ore >> 4 & 15) >= 3 && (ore >> 4 & 15) > (ore & 15) ? "PASS" : "FAIL" : ore == 0 ? "PASS" : "FAIL"));
                            line(String.format(Locale.ROOT, "  coloured light work: new chunks %d in %.1f ms, resent chunks with new blocks %d in %.1f ms, block changes %d boxes in %.1f ms",
                                McplusColorLight.seeds, McplusColorLight.seedNanos / 1e6, McplusColorLight.refills, McplusColorLight.refillNanos / 1e6,
                                McplusColorLight.changeBoxes, McplusColorLight.changeNanos / 1e6));
                        }
                        wantShot = true;
                        phaseStart = System.currentTimeMillis() - 6000L; // 2 s for the screenshot
                        break;
                    }
                    if (elapsed() < 8000) {
                        break;
                    }
                    clightShot = false;
                    if (phase == 400) {
                        McplusOptions.colouredLight = false;
                        McplusColorLight.update();
                        mc.renderGlobal.loadRenderers();
                        next(401);
                    } else if (phase == 401) {
                        McplusOptions.colouredLight = true;
                        McplusColorLight.update();
                        mc.renderGlobal.loadRenderers();
                        final WorldServer w = MinecraftServer.getServer().worldServers[0];
                        final int bx = occX, bz = occZ;
                        w.mcplusTasks.add(() -> {
                            w.setBlock(bx + 10, 196, bz - 7, 0, 0, 3);
                            w.setBlock(bx + 10, 195, bz - 7, Block.stone.blockID, 0, 3);
                        });
                        next(402);
                    } else {
                        next(410);
                    }
                    break;
                }
                case 410:
                case 411:
                case 412:
                case 413:
                case 414: {
                    // dynamic lights in the dark room: 410 nothing, 411 held torch, 412 dropped glowstone + burning pig,
                    // 413 an explosion flash, 414 the option off
                    mc.thePlayer.capabilities.isFlying = true;
                    mc.thePlayer.setPosition(occX + 4.5, 199.0, occZ + 21.5);
                    mc.thePlayer.motionX = mc.thePlayer.motionY = mc.thePlayer.motionZ = 0.0;
                    mc.thePlayer.rotationYaw = -90.0F;
                    mc.thePlayer.rotationPitch = 25.0F;
                    final WorldServer w = MinecraftServer.getServer().worldServers[0];
                    final int bx = occX, bz = occZ;
                    if (!clightShot && elapsed() < 100) {
                        clightShot = true;
                        mc.thePlayer.inventory.currentItem = 0;
                        mc.thePlayer.inventory.setInventorySlotContents(0, phase == 411 ? new ItemStack(Block.torchWood) : null);
                        if (phase == 412) {
                            w.mcplusTasks.add(() -> {
                                EntityItem it = new EntityItem(w, bx + 10.5, 196.2, bz + 21.5, new ItemStack(Block.glowStone));
                                it.motionX = it.motionY = it.motionZ = 0.0;
                                it.delayBeforeCanPickup = 100000;
                                w.spawnEntityInWorld(it);
                                EntityPig pig = new EntityPig(w);
                                pig.setLocationAndAngles(bx + 14.5, 196.0, bz + 17.5, 0.0F, 0.0F);
                                pig.setFire(1000);
                                w.spawnEntityInWorld(pig);
                            });
                        }
                        if (phase == 414) {
                            McplusOptions.dynamicLights = false;
                        }
                    }
                    if (phase == 413 && elapsed() > 4000 && elapsed() < 4100 && !clightBoom) {
                        clightBoom = true;
                        w.mcplusTasks.add(() -> w.newExplosion(null, bx + 12.5, 197.0, bz + 25.5, 2.0F, false, false));
                    }
                    long shotAt = phase == 413 ? 4150 : 5000;
                    if (elapsed() > shotAt && clightShot) {
                        clightShot = false;
                        line(String.format(Locale.ROOT, "dynamic lights, %s: %d lights, level at the player %.1f",
                            new String[] {"nothing", "held torch", "dropped glowstone and a burning pig", "explosion flash", "option off"}[phase - 410],
                            McplusDynamicLight.count, McplusDynamicLight.levelAt(mc.thePlayer.posX, mc.thePlayer.posY, mc.thePlayer.posZ))
                            + " " + java.util.Arrays.toString(java.util.Arrays.copyOf(McplusDynamicLight.what, McplusDynamicLight.count)));
                        wantShot = true;
                    }
                    if (elapsed() > shotAt + 1500) {
                        clightShot = false;
                        clightBoom = false;
                        if (phase == 414) {
                            McplusOptions.dynamicLights = true;
                            next(415);
                        } else {
                            next(phase + 1);
                        }
                    }
                    break;
                }
                case 415: {
                    // a held torch where it meets the lava's and jack o'lantern's light (room 1)
                    mc.thePlayer.capabilities.isFlying = true;
                    mc.thePlayer.setPosition(occX + 8.5, 197.8, occZ + 4.5);
                    mc.thePlayer.motionX = mc.thePlayer.motionY = mc.thePlayer.motionZ = 0.0;
                    mc.thePlayer.rotationYaw = -60.0F;
                    mc.thePlayer.rotationPitch = 35.0F;
                    mc.thePlayer.inventory.setInventorySlotContents(0, new ItemStack(Block.torchWood));
                    if (elapsed() > 4000 && !clightShot) {
                        clightShot = true;
                        wantShot = true;
                    }
                    if (elapsed() > 5500) {
                        clightShot = false;
                        mc.thePlayer.inventory.setInventorySlotContents(0, null);
                        next(8);
                    }
                    break;
                }
                case 420: {
                    line("World Sync self-test (pretend devices in run/synctest):");
                    syncDone = false;
                    Thread th = new Thread(() -> {
                        syncFails = McplusSyncTest.run(new File(mc.mcDataDir, "synctest"), syncLines::add);
                        syncDone = true;
                    }, "World Sync test");
                    th.setDaemon(true);
                    th.start();
                    next(421);
                    break;
                }
                case 421: {
                    String l;
                    while ((l = syncLines.poll()) != null) {
                        line(l);
                    }
                    if (syncDone) {
                        line("World Sync engine: " + (syncFails == 0 ? "PASS" : "FAIL (" + syncFails + ")"));
                        try {
                            syncDeckHost = new McplusSyncTest.FakeHost(new File(mc.mcDataDir, "synctest/ui-deck"));
                            McplusSyncTest.makeWorld(new File(syncDeckHost.saves(), SYNC_WORLD), SYNC_WORLD, 77L, System.currentTimeMillis() - 7200000L, 11, 2000, 300);
                            syncDeck = new McplusWorldSync.Node("Test Deck", syncDeckHost);
                            syncDeck.start();
                        } catch (Exception e) {
                            fail("World Sync test device: " + e);
                            break;
                        }
                        next(422);
                    } else if (elapsed() > 120000) {
                        fail("World Sync engine test took over 2 minutes");
                    }
                    break;
                }
                case 422: {
                    McplusWorldSync.Node real = McplusSyncUi.node();
                    if (real == null) {
                        line("World Sync in the game: FAIL (not running; option " + McplusOptions.worldSync + ")");
                        next(429);
                        break;
                    }
                    if (real.peers.containsKey(syncDeck.id) && syncDeck.peers.containsKey(real.id)) {
                        line("the game and a test device find each other: PASS (" + elapsed() + " ms; this device is called \"" + real.name + "\")");
                        mc.displayGuiScreen(new GuiSelectWorld(null));
                        syncSeen = 0;
                        next(432);
                    } else if (elapsed() > 12000) {
                        line("the game and a test device find each other: FAIL");
                        next(429);
                    }
                    break;
                }
                case 423:
                    if (elapsed() > 2500 && elapsed() < 2600) {
                        wantShot = true; // Get from a Device: the device list
                    }
                    if (elapsed() > 3500) {
                        syncSeen = 0;
                        syncScreen.open(McplusSyncUi.node().peers.get(syncDeck.id));
                        next(424);
                    }
                    break;
                case 424: {
                    if (elapsed() > 3000 && elapsed() < 3100) {
                        wantShot = true; // the test device's worlds
                    }
                    McplusWorldSync.Peer me = syncDeck.peers.get(McplusSyncUi.node().id);
                    if (elapsed() > 3500 && syncSeen == 0) {
                        // sending while this game isn't receiving: refused without asking
                        syncSeen = 1;
                        syncT = new McplusWorldSync.Transfer(SYNC_WORLD, me.name, false);
                        syncDeck.push(me, SYNC_WORLD, syncT);
                        boolean ok = !syncT.ok && syncT.message.contains("isn't ready") && !(mc.currentScreen instanceof GuiMcplusSyncAsk);
                        line("sending to a game that isn't receiving: " + (ok ? "PASS (\"" + syncT.message + "\")" : "FAIL " + syncT.message));
                        mc.displayGuiScreen(new GuiMcplusSyncReceive(null));
                        syncShotAt = System.currentTimeMillis();
                    }
                    if (syncSeen == 1 && me.receiving) {
                        syncSeen = 2;
                        line("Receive World tells the other device: PASS (" + (System.currentTimeMillis() - syncShotAt) + " ms)");
                    }
                    if (syncSeen == 2 && System.currentTimeMillis() - syncShotAt > 1500) {
                        wantShot = true; // Receive World
                        syncSeen = 3;
                        syncShotAt = System.currentTimeMillis();
                    }
                    if (syncSeen == 3 && System.currentTimeMillis() - syncShotAt > 800) {
                        syncT = new McplusWorldSync.Transfer(SYNC_WORLD, me.name, false);
                        final McplusWorldSync.Transfer t = syncT;
                        new Thread(() -> syncDeck.push(me, SYNC_WORLD, t), "World Sync test push").start();
                        syncSeen = 0;
                        next(425);
                    }
                    if (elapsed() > 12000) {
                        line("Receive World tells the other device: FAIL");
                        next(429);
                    }
                    break;
                }
                case 425:
                case 427:
                    // the question shows in the game: picture, then No (first time) or Accept (second)
                    if (mc.currentScreen instanceof GuiMcplusSyncAsk) {
                        if (syncSeen == 0) {
                            syncSeen = System.currentTimeMillis();
                            if (phase == 425) {
                                wantShot = true;
                            }
                        } else if (System.currentTimeMillis() - syncSeen > 1500) {
                            int id = phase == 425 ? 200 : 0;
                            GuiMcplusSyncAsk ask = (GuiMcplusSyncAsk) mc.currentScreen;
                            for (Object o : ask.buttonList) {
                                if (((GuiButton) o).id == id) {
                                    ask.actionPerformed((GuiButton) o);
                                    break;
                                }
                            }
                            syncShotAt = 0;
                            next(phase + 1);
                        }
                    } else if (elapsed() > 10000) {
                        line("World Sync question shown in the game: FAIL (screen " + mc.currentScreen + ")");
                        next(429);
                    }
                    break;
                case 426:
                    if (syncT.finished) {
                        boolean ok = !syncT.ok && syncT.message.contains("said no") && !new File(mc.mcDataDir, "saves/" + SYNC_WORLD).exists();
                        line("saying no in the game: " + (ok ? "PASS (sender told \"" + syncT.message + "\")" : "FAIL " + syncT.message));
                        McplusWorldSync.Peer me = syncDeck.peers.get(McplusSyncUi.node().id);
                        syncT = new McplusWorldSync.Transfer(SYNC_WORLD, me.name, false);
                        final McplusWorldSync.Transfer t = syncT;
                        new Thread(() -> syncDeck.push(me, SYNC_WORLD, t), "World Sync test push").start();
                        syncSeen = 0;
                        next(427);
                    } else if (elapsed() > 10000) {
                        line("saying no in the game: FAIL (sender still waiting)");
                        next(429);
                    }
                    break;
                case 428: {
                    // accepted: the progress screen says Done, then the world is here
                    long now = System.currentTimeMillis();
                    if (syncT.finished && mc.currentScreen instanceof GuiMcplusSyncProgress) {
                        if (syncShotAt == 0) {
                            syncShotAt = now;
                        } else if (now - syncShotAt > 800 && now - syncShotAt < 900) {
                            wantShot = true; // Done
                        } else if (now - syncShotAt > 2000) {
                            String diff;
                            try {
                                diff = McplusSyncTest.compare(new File(syncDeckHost.saves(), SYNC_WORLD), new File(mc.mcDataDir, "saves/" + SYNC_WORLD));
                            } catch (Exception e) {
                                diff = e.toString();
                            }
                            line("accepting in the game: " + (syncT.ok && diff == null ? "PASS (\"" + syncT.message + "\")" : "FAIL " + syncT.message + " " + diff));
                            // the test device now plays it: the game's background check should notice and ask
                            try {
                                McplusSyncTest.makeWorld(new File(syncDeckHost.saves(), SYNC_WORLD), SYNC_WORLD, 77L, System.currentTimeMillis() - 60000L, 12, 2000, 300);
                            } catch (Exception e) {
                                line("FAIL " + e);
                            }
                            mc.displayGuiScreen(null);
                            next(430);
                        }
                    } else if (elapsed() > 20000) {
                        line("accepting in the game: FAIL (" + syncT.finished + " " + syncT.message + " " + mc.currentScreen + ")");
                        next(429);
                    }
                    break;
                }
                case 430: {
                    McplusSyncUi.Newer n = McplusSyncUi.get().takeNewerForTest();
                    if (n != null) {
                        line("newer copy on the other device noticed by itself: " + (n.theirs.folder.equals(SYNC_WORLD) ? "PASS (" + elapsed() + " ms)" : "FAIL " + n.theirs));
                        McplusSyncUi.get().askNewerForTest(n);
                        syncSeen = System.currentTimeMillis();
                        next(431);
                    } else if (elapsed() > 25000) {
                        line("newer copy on the other device noticed by itself: FAIL");
                        next(429);
                    }
                    break;
                }
                case 431:
                    if (System.currentTimeMillis() - syncSeen > 1500 && System.currentTimeMillis() - syncSeen < 1600) {
                        wantShot = true; // "has a newer copy"
                    }
                    if (System.currentTimeMillis() - syncSeen > 2500) {
                        line("newer copy question shown: " + (mc.currentScreen instanceof GuiMcplusSyncAsk ? "PASS" : "FAIL " + mc.currentScreen));
                        mc.displayGuiScreen(new GuiMcplusSyncRename(null));
                        next(433);
                    }
                    break;
                case 432: {
                    GuiScreen sel = mc.currentScreen;
                    if (elapsed() > 800 && syncSeen == 0 && sel instanceof GuiSelectWorld) {
                        syncSeen = 1;
                        GuiSelectWorld.onElementSelected((GuiSelectWorld) sel, 0); // a world chosen: Send World lights up
                    }
                    if (elapsed() > 1500 && elapsed() < 1600) {
                        wantShot = true; // Select World with Send World / Receive World
                    }
                    if (elapsed() > 2000 && syncSeen == 1) {
                        syncSeen = 2;
                        boolean lit = false;
                        for (Object o : sel.buttonList) {
                            if (((GuiButton) o).id == 8) {
                                lit = ((GuiButton) o).enabled;
                            }
                        }
                        line("Send World lit with a world chosen: " + (lit ? "PASS" : "FAIL"));
                        syncDeck.setReceiving(true);
                        mc.displayGuiScreen(new GuiMcplusSync(sel, "x", "Some World"));
                    }
                    if (elapsed() > 4500 && elapsed() < 4600) {
                        wantShot = true; // Send World: the test device is ready
                    }
                    if (elapsed() > 5000) {
                        McplusWorldSync.Peer deck = McplusSyncUi.node().peers.get(syncDeck.id);
                        line("the other device shows as ready to receive: " + (deck != null && deck.receiving ? "PASS" : "FAIL"));
                        syncDeck.setReceiving(false);
                        syncScreen = new GuiMcplusSync(null, null, null);
                        mc.displayGuiScreen(syncScreen);
                        syncSeen = 0;
                        next(423);
                    }
                    break;
                }
                case 433:
                    if (elapsed() > 1000 && elapsed() < 1100) {
                        wantShot = true; // naming this device
                    }
                    if (elapsed() > 1800) {
                        line("this device's name: \"" + McplusSyncUi.myName() + "\" (option \"" + McplusOptions.deviceName + "\")");
                        next(429);
                    }
                    break;
                case 429:
                    // tidy up: the test device, its folders and the world it sent into saves
                    if (syncDeck != null) {
                        syncDeck.stop();
                        syncDeck = null;
                    }
                    McplusWorldSync.Node.deleteTree(new File(mc.mcDataDir, "saves/" + SYNC_WORLD));
                    McplusWorldSync.Node.deleteTree(new File(mc.mcDataDir, "synctest"));
                    mc.displayGuiScreen(null);
                    next(8);
                    break;
                case 395: {
                    mc.thePlayer.capabilities.isFlying = true;
                    mc.thePlayer.setPosition(occX + 0.5, 121.0, occZ + 0.5);
                    mc.thePlayer.motionX = mc.thePlayer.motionY = mc.thePlayer.motionZ = 0.0;
                    if (elapsed() > 8000) {
                        List<Entity> onClient = platformPigs(mc.theWorld.loadedEntityList, mc.thePlayer);
                        int known = onClient.size(), drawn = 0;
                        for (Entity pig : onClient) {
                            if (pig.isInRangeToRenderDist(pig.getDistanceSqToEntity(mc.thePlayer))) {
                                drawn++;
                            }
                        }
                        boolean far = McplusOptions.mobDistance > 1;
                        // pigs still on the platform on the server (one may wander off)
                        int there = platformPigs(MinecraftServer.getServer().worldServers[0].loadedEntityList, mc.thePlayer).size();
                        line("mob distance " + McplusOptions.mobDistance + "x: of " + there + " pigs 115-125 blocks away, known to the client " + known + ", in drawing range " + drawn
                            + (far ? (there >= 5 && known == there && drawn == there ? "  PASS" : "  FAIL") : (drawn == 0 ? "  (vanilla: none, as expected)" : "  FAIL")));
                        next(8);
                    }
                    break;
                }
                case 390:
                case 391:
                case 392: {
                    mc.thePlayer.rotationYaw = -90.0F;
                    mc.thePlayer.rotationPitch = 5.0F;
                    if (phase == 390 && elapsed() < 1500) {
                        mc.thePlayer.capabilities.isFlying = true;
                        mc.thePlayer.setPosition(occX + 0.5, 120.0, occZ + 0.5);
                        mc.thePlayer.motionX = mc.thePlayer.motionY = mc.thePlayer.motionZ = 0.0;
                    }
                    int sec = (int) (elapsed() / 1000L);
                    if (sec >= 4 && sec != occSec) {
                        occSec = sec;
                        occSum += Minecraft.mcplusFps();
                        occN++;
                    }
                    if (elapsed() > 9000) {
                        String what = phase == 390 ? "closed room, Entity Culling ON" : phase == 391 ? "closed room, Entity Culling OFF" : "room with a hole, Entity Culling ON";
                        String res = String.format(Locale.ROOT, "%s: %d fps, %d entities drawn, hidden: %d entities, %d block entities (%d checks so far)",
                            what, occSum / Math.max(1, occN), mc.renderGlobal.mcplusEntitiesRendered(), McplusOcclusion.hiddenEntities, McplusOcclusion.hiddenTiles, McplusOcclusion.checks);
                        line(res);
                        line(String.format(Locale.ROOT, "  player at %.1f %.1f %.1f, room wall block %d, tile entities loaded %d",
                            mc.thePlayer.posX, mc.thePlayer.posY, mc.thePlayer.posZ, mc.theWorld.getBlockId(occX + 16, 120, occZ), mc.theWorld.loadedTileEntityList.size()));
                        occSum = occN = 0;
                        occSec = -1;
                        if (phase == 390) {
                            occHidEnt = McplusOcclusion.hiddenEntities;
                            occHidTile = McplusOcclusion.hiddenTiles;
                            McplusOptions.entityCulling = false;
                            next(391);
                        } else if (phase == 391) {
                            McplusOptions.entityCulling = true;
                            McplusOcclusion.testSlow = 2000000L; // as on a slow computer: chests must still come back
                            final WorldServer w = MinecraftServer.getServer().worldServers[0];
                            final int bx = occX, bz = occZ;
                            w.mcplusTasks.add(() -> {
                                for (int y = 116; y <= 122; y++) {
                                    for (int z = -4; z <= 4; z++) {
                                        w.setBlock(bx + 16, y, bz + z, 0, 0, 3);
                                        w.setBlock(bx + 17, y, bz + z, 0, 0, 3);
                                    }
                                }
                            });
                            next(392);
                        } else {
                            wantShot = true;
                            McplusOcclusion.testSlow = 0L;
                            boolean ok = occHidEnt >= 25 && occHidTile >= 50
                                && McplusOcclusion.hiddenEntities < 20 && McplusOcclusion.hiddenTiles < 40;
                            line("entity culling test (closed room hides most, a hole shows them again): " + (ok ? "PASS" : "FAIL"));
                            if (!ok) {
                                fail("entity culling test");
                            }
                            next(8);
                        }
                    }
                    break;
                }
                case 380: {
                    bot.tick();
                    EntityPlayerMP bp = mc.getIntegratedServer().getConfigurationManager().getPlayerForUsername("SlowFriend");
                    int q = -1;
                    if (bp != null && bp.playerNetServerHandler.netManager instanceof TcpConnection) {
                        q = ((TcpConnection) bp.playerNetServerHandler.netManager).mcplusQueuedBytes();
                        botMaxQueue = Math.max(botMaxQueue, q);
                    }
                    long t = elapsed() / 5000L;
                    if (t != botLast || bot.closed != null) {
                        mc.gameSettings.showDebugInfo = true;
                        wantShot = t == 2; // F3 shows the connection
                        botLast = t;
                        line(String.format(Locale.ROOT, "  %2d s: %s, %d chunks, %d KB read, host queue %d KB, ping %d ms, server tick %.1f ms",
                            elapsed() / 1000L, bot.closed != null ? "DISCONNECTED (" + bot.closed + ")" : bot.loggedIn ? "connected" : "joining",
                            bot.chunks, bot.bytesRead / 1024L, q / 1024, bp != null ? bp.ping : -1, mc.getIntegratedServer().tickTimeArray[mc.getIntegratedServer().getTickCounter() % 100] / 1.0E6));
                    }
                    if (bot.closed != null || elapsed() > 45000) {
                        boolean ok = bot.closed == null && bot.chunks > 300;
                        line("slow link test (" + bot.chunks + " chunks in " + elapsed() / 1000L + " s, largest host queue " + botMaxQueue / 1024 + " KB): " + (ok ? "PASS" : "FAIL"));
                        if (!ok) {
                            fail("slow link test");
                        }
                        bot.quit();
                        next(8);
                    }
                    break;
                }
                case 377:
                    if (mc.thePlayer != null && mc.theWorld != null && mc.renderGlobal != null && mc.thePlayer.posY > 0) {
                        if (!orderInWorld) {
                            orderInWorld = true;
                            line("player in the world after " + (System.currentTimeMillis() - orderStart) + " ms");
                            orderCx = MathHelper.floor_double(mc.thePlayer.posX) >> 4;
                            orderCz = MathHelper.floor_double(mc.thePlayer.posZ) >> 4;
                            next(377);
                        }
                        orderSample(mc);
                        if (elapsed() > 12000) {
                            orderReport(mc);
                            next(8);
                        }
                    } else if (elapsed() > 60000) {
                        fail("world did not reopen");
                    }
                    break;
                case 150:
                    mc.thePlayer.rotationPitch = 50.0F;
                    if (elapsed() > 2000) {
                        wantShot = true;
                        line("held grass screenshot");
                        int hx = MathHelper.floor_double(mc.thePlayer.posX), hz = MathHelper.floor_double(mc.thePlayer.posZ);
                        int held = McplusBetaColour.held(mc.thePlayer, new ItemStack(Block.grass)), ground = Block.grass.colorMultiplier(mc.theWorld, hx, 64, hz);
                        line("held grass " + Integer.toHexString(held) + ", ground " + Integer.toHexString(ground) + ", beta colours " + McplusOptions.betaColours
                            + ": " + (held == (McplusOptions.betaColours ? ground : -1) ? "PASS" : "FAIL"));
                        next(1501);
                    }
                    break;
                case 1501: // looking straight down: a block can't go where you stand, and the hand stays still; in front it goes
                    if (elapsed() < 600) {
                        mc.thePlayer.rotationPitch = 90.0F;
                    } else if (elapsed() < 1200) {
                        if (syncSeen == 0) {
                            syncSeen = 1;
                            line("nothing placed under you, hand still: " + (rightClickDips(mc) ? "FAIL" : "PASS"));
                        }
                        mc.thePlayer.rotationPitch = 50.0F;
                    } else {
                        line("block placed in front, hand dips: " + (rightClickDips(mc) ? "PASS" : "FAIL"));
                        next(8);
                    }
                    break;
                case 140: {
                    // one step every 400 ms: set the input at the start, check at the end
                    long t = elapsed();
                    int step = (int) (t / 400L);
                    if (step == padStep) {
                        break;
                    }
                    padStep = step;
                    EntityPlayerSP p = mc.thePlayer;
                    boolean[] d = McplusController.fakeDown;
                    float[] ax = McplusController.fakeAxes;
                    java.util.Arrays.fill(d, false);
                    String scr = String.valueOf(mc.currentScreen);
                    switch (step) {
                        case 1:
                            padCraftOpt = McplusOptions.consoleCrafting;
                            McplusOptions.consoleCrafting = 0; // With Controller (the default), whatever the saved options say
                            padX = p.posX;
                            padZ = p.posZ;
                            ax[1] = -1.0F; // left stick forward for 1.2 s
                            break;
                        case 2:
                        case 3:
                            padForward = p.movementInput.moveForward;
                            break;
                        case 4: {
                            ax[1] = 0.0F;
                            double moved = Math.sqrt((p.posX - padX) * (p.posX - padX) + (p.posZ - padZ) * (p.posZ - padZ));
                            if (padForward < 0.9F) padBad.add("left stick forward gave " + padForward + " (walked " + String.format(Locale.ROOT, "%.1f", moved) + " blocks)");
                            padYaw = p.rotationYaw;
                            ax[2] = 1.0F; // right stick right
                            break;
                        }
                        case 5:
                            ax[2] = 0.0F;
                            if (p.rotationYaw - padYaw < 40.0F) padBad.add("right stick turned " + (p.rotationYaw - padYaw) + " degrees");
                            padSlot = p.inventory.currentItem;
                            d[McplusController.RB] = true;
                            break;
                        case 6:
                            if (p.inventory.currentItem == padSlot) padBad.add("RB did not change the hotbar slot");
                            d[mc.playerController.isInCreativeMode() ? McplusController.X : McplusController.Y] = true; // creative: X is the item list
                            break;
                        case 7:
                            if (!(mc.currentScreen instanceof GuiContainer)) padBad.add("Y/X did not open the inventory (" + scr + ")");
                            if (mc.playerController.isInCreativeMode() && !(mc.currentScreen instanceof GuiMcplusCreative)) padBad.add("creative: X did not open the console creative menu (" + scr + ")");
                            if (mc.currentScreen instanceof GuiMcplusCreative) {
                                GuiMcplusCreative g = (GuiMcplusCreative) mc.currentScreen;
                                ItemStack want = g.inventorySlots.getSlot(0).getStack();
                                g.handleMouseClick(g.inventorySlots.getSlot(0), 0, 0, 1); // Y: a stack
                                ItemStack held = p.inventory.getItemStack() == null ? null : p.inventory.getItemStack().copy();
                                g.handleMouseClick(g.inventorySlots.getSlot(GuiMcplusCreative.COLS * GuiMcplusCreative.ROWS + 8), GuiMcplusCreative.COLS * GuiMcplusCreative.ROWS + 8, 0, 0); // into hotbar slot 9
                                ItemStack got = p.inventory.getStackInSlot(8);
                                if (want == null || held == null || held.stackSize != held.getMaxStackSize() || got == null || got.itemID != want.itemID || got.stackSize != got.getMaxStackSize()) padBad.add("console creative: taking a stack into the hotbar gave " + got + " (held " + held + ")");
                                p.inventory.setInventorySlotContents(8, null);
                                mc.playerController.sendSlotPacket(null, 44);
                            }
                            break;
                        case 8:
                            padCursor = McplusController.cursorX();
                            ax[0] = mc.currentScreen == null || padCursor > mc.currentScreen.width / 2 ? -1.0F : 1.0F; // towards the middle
                            break;
                        case 9:
                            ax[0] = 0.0F;
                            if (Math.abs(McplusController.cursorX() - padCursor) < 20.0F) padBad.add("cursor moved " + (McplusController.cursorX() - padCursor));
                            padCursor = McplusController.cursorX() + McplusController.cursorY() * 1000.0F;
                            d[mc.currentScreen != null && McplusController.cursorX() > mc.currentScreen.width / 2 ? McplusController.LEFT : McplusController.RIGHT] = true;
                            break;
                        case 10:
                            if (McplusController.cursorX() + McplusController.cursorY() * 1000.0F == padCursor) padBad.add("D-pad did not move the cursor (" + McplusController.cursorX() + "," + McplusController.cursorY() + " on " + scr + " " + (mc.currentScreen == null ? "" : mc.currentScreen.width + "x" + mc.currentScreen.height) + ")");
                            wantShot = true; // inventory with the crosshair cursor
                            d[McplusController.B] = true;
                            break;
                        case 11:
                            if (mc.currentScreen != null) padBad.add("B did not close the inventory (" + scr + ")");
                            mc.thePlayer.sendChatMessage("/give " + p.getCommandSenderName() + " 17 4");
                            padWasCreative = mc.playerController.isInCreativeMode();
                            if (padWasCreative) {
                                mc.thePlayer.sendChatMessage("/gamemode 0"); // X opens crafting in survival
                            }
                            break;
                        case 12:
                            padSlot = count(p, 5);
                            d[McplusController.X] = true;
                            break;
                        case 13:
                            if (!(mc.currentScreen instanceof GuiMcplusCrafting)) {
                                padBad.add("X did not open crafting (" + scr + ")");
                            } else {
                                GuiMcplusCrafting.selectFor((GuiMcplusCrafting) mc.currentScreen, 5);
                                d[McplusController.A] = true;
                            }
                            break;
                        case 14:
                            break;
                        case 15:
                            // A held 400 ms: one craft, then holding repeats after 0.3 s (so one to three)
                            int made = (count(p, 5) - padSlot) / 4;
                            if (made < 1 || made > 3 || count(p, 5) - padSlot != made * 4 || count(p, 17) != 4 - made) padBad.add("crafting planks: " + count(p, 5) + " planks, " + count(p, 17) + " logs");
                            wantShot = true;
                            break;
                        case 16:
                            d[McplusController.B] = true;
                            break;
                        case 17:
                            if (mc.currentScreen != null) padBad.add("B did not close crafting (" + scr + ")");
                            if (padWasCreative) {
                                mc.thePlayer.sendChatMessage("/gamemode 1");
                            }
                            d[McplusController.START] = true;
                            break;
                        case 18:
                            if (!(mc.currentScreen instanceof GuiIngameMenu)) padBad.add("Start did not pause (" + scr + ")");
                            else if (!McplusController.navSelected()) padBad.add("pause menu opened without a selected option");
                            padMusic = mc.gameSettings.fovSetting;
                            mc.gameSettings.fovSetting = 0.1F;
                            McplusOptions.panelMenus = false; // (the slider is the first thing there; .panel has the rest)
                            mc.displayGuiScreen(new GuiOptions(mc.currentScreen, mc.gameSettings));
                            break;
                        case 19:
                            d[McplusController.A] = true; // grab the first option (FOV slider)
                            break;
                        case 20:
                            d[McplusController.RIGHT] = true;
                            break;
                        case 21:
                            if (mc.gameSettings.fovSetting <= 0.105F) padBad.add("slider step: FOV " + mc.gameSettings.fovSetting);
                            padCursor = mc.gameSettings.fovSetting;
                            ax[0] = -0.4F; // a gentle push left: moves the slider a little
                            break;
                        case 22:
                            ax[0] = 0.0F;
                            if (mc.gameSettings.fovSetting >= padCursor - 0.005F && padCursor > 0.02F || mc.gameSettings.fovSetting < padCursor - 0.3F) padBad.add("stick on a slider: FOV " + padCursor + " -> " + mc.gameSettings.fovSetting);
                            d[McplusController.A] = true; // let go
                            break;
                        case 23:
                            mc.gameSettings.fovSetting = padMusic;
                            d[McplusController.B] = true;
                            break;
                        case 24:
                            if (!(mc.currentScreen instanceof GuiIngameMenu)) padBad.add("B in Options did not go back to the pause menu (" + scr + ")");
                            break;
                        case 25:
                            if (!McplusController.navSelected()) padBad.add("pause menu (after B) without a selected option");
                            padCursor = McplusController.cursorY();
                            McplusController.stickNav = false; // the cursor is locked by default: start free
                            d[McplusController.BACK] = true; // Select: the stick now steps between options
                            break;
                        case 26:
                            if (!McplusController.stickNav) padBad.add("Select did not switch the stick to options");
                            ax[1] = 1.0F; // stick down: one option down
                            break;
                        case 27:
                            ax[1] = 0.0F;
                            if (!McplusController.navSelected() || McplusController.cursorY() <= padCursor) padBad.add("stick in option mode did not step down (" + padCursor + " -> " + McplusController.cursorY() + ")");
                            d[McplusController.BACK] = true; // back to the pointer
                            break;
                        case 28:
                            if (McplusController.stickNav) padBad.add("Select did not switch the stick back to the pointer");
                            McplusController.stickNav = true;
                            d[McplusController.UP] = true;
                            break;
                        case 29:
                            d[McplusController.A] = true; // first option: Back to Game
                            break;
                        case 30:
                            if (mc.currentScreen != null) padBad.add("A on Back to Game did not close the pause menu (" + scr + ")");
                            for (String n : McplusUiSound.NAMES) {
                                if (!mc.sndManager.mcplusHas("mcplus." + n)) padBad.add("console sound missing: " + n);
                            }
                            d[McplusController.START] = true; // pause again
                            break;
                        case 31:
                            if (!(mc.currentScreen instanceof GuiIngameMenu)) padBad.add("Start in game did not open the pause menu (" + scr + ")");
                            break;
                        case 32:
                            d[McplusController.B] = true; // B: back to the game
                            break;
                        case 33: // the Crafting Menu key opens nothing unless Console Crafting is Always
                            if (mc.currentScreen != null) padBad.add("B did not close the pause menu (" + scr + ")");
                            McplusOptions.consoleCrafting = 0;
                            mc.gameSettings.keyBindCrafting.pressTime++;
                            break;
                        case 34:
                            if (mc.currentScreen != null) padBad.add("Crafting key opened " + scr + " with Console Crafting: With Controller");
                            mc.displayGuiScreen(null);
                            McplusOptions.consoleCrafting = 2;
                            mc.gameSettings.keyBindCrafting.pressTime++;
                            break;
                        case 35:
                            if (mc.currentScreen != null) padBad.add("Crafting key opened " + scr + " with Console Crafting: Off");
                            mc.displayGuiScreen(null);
                            McplusOptions.consoleCrafting = 1;
                            mc.gameSettings.keyBindCrafting.pressTime++;
                            break;
                        case 36:
                            if (mc.playerController.isInCreativeMode() ? !(mc.currentScreen instanceof GuiMcplusCreative)
                                    : !(mc.currentScreen instanceof GuiMcplusCrafting)) {
                                padBad.add("Crafting key did not open the console menu with Console Crafting: Always (" + scr + ")");
                            } else if (mc.currentScreen instanceof GuiMcplusCrafting) {
                                mc.currentScreen.keyTyped('g', mc.gameSettings.keyBindCrafting.keyCode); // and closes it again
                            } else {
                                mc.displayGuiScreen(null);
                            }
                            break;
                        case 37:
                            if (mc.currentScreen != null) padBad.add("Crafting key did not close the crafting menu (" + scr + ")");
                            mc.gameSettings.keyBindInventory.pressTime++; // Always must not turn the inventory into the crafting menu
                            break;
                        case 38:
                            if (mc.currentScreen == null || mc.currentScreen instanceof GuiMcplusCrafting) padBad.add("inventory key with Console Crafting: Always opened " + scr);
                            mc.displayGuiScreen(null);
                            McplusOptions.consoleCrafting = padCraftOpt;
                            break;
                        case 39:
                            if (mc.currentScreen != null) padBad.add("inventory did not close (" + scr + ")");
                            McplusController.fake = false;
                            line("controller self-test: " + (padBad.isEmpty() ? "PASS" : "FAIL " + padBad));
                            next(8);
                            break;
                        default:
                            break;
                    }
                    break;
                }
                case 130:
                    if (elapsed() > 5000) {
                        hostMaxTick = 0L;
                        hostSlow50 = hostSlow200 = hostTicks = 0;
                        hostTickSum = 0L;
                        ChunkProviderServer.mcplusSpreadSaved = 0;
                        MemoryConnection.mcplusBacklogTicks = 0;
                        serverPhase = 5;
                        next(131);
                    }
                    break;
                case 131:
                    if (elapsed() > 60000L) {
                        serverPhase = 0;
                        line(String.format(Locale.ROOT, "hosting test (LAN open, 16 chunks, flying 20 blocks/s over new land, 60 s): server tick avg %.1f ms, max %d ms, %d ticks over 50 ms, %d over 200 ms; %d chunks saved by spread autosave; client packet backlog on %d ticks",
                            hostTickSum / 1e6 / Math.max(1, hostTicks), hostMaxTick / 1000000L, hostSlow50, hostSlow200, ChunkProviderServer.mcplusSpreadSaved, MemoryConnection.mcplusBacklogTicks));
                        line("  slow ticks (tick:time):" + hostSlowAt + "; chunks loaded through the queue " + PlayerManager.mcplusQueuedLoads);
                        next(8);
                    }
                    break;
                case 120:
                    if (elapsed() > 100 && mc.gameSettings.thirdPersonView == 0) {
                        mc.gameSettings.thirdPersonView = 1; // see the body, as in the report
                        mc.getIntegratedServer().shareToLAN(EnumGameType.SURVIVAL, false);
                    }
                    if (elapsed() > 2000) {
                        deathRec = true;
                        next(121);
                    }
                    break;
                case 121:
                    if (elapsed() > 1000) {
                        mc.thePlayer.rotationYaw = 137.0F;
                        mc.thePlayer.rotationPitch = 20.0F;
                        mc.thePlayer.sendChatMessage("/kill"); // as reported: /kill while hosting LAN
                        next(122);
                    }
                    break;
                case 122:
                    if (elapsed() > 7000) {
                        deathRec = false;
                        try {
                            java.nio.file.Files.write(new File(mc.mcDataDir, "death-frames.txt").toPath(), deathFrames, java.nio.charset.StandardCharsets.UTF_8);
                        } catch (java.io.IOException ex) {
                            line("death frames: " + ex);
                        }
                        line("death test: " + deathFrames.size() + " frames recorded to death-frames.txt");
                        next(8);
                    }
                    break;
                case 110: {
                    // a small room deep underground: almost everything around is hidden behind stone
                    World w = MinecraftServer.getServer().worldServers[0];
                    int px = MathHelper.floor_double(mc.thePlayer.posX);
                    int pz = MathHelper.floor_double(mc.thePlayer.posZ);
                    int py = 20;
                    for (int x = -2; x <= 2; x++) {
                        for (int z = -2; z <= 2; z++) {
                            for (int y = 0; y < 4; y++) {
                                w.setBlock(px + x, py + y, pz + z, 0, 0, 2);
                            }
                        }
                    }
                    w.setBlock(px + 2, py + 1, pz + 2, Block.torchWood.blockID, 0, 2);
                    mc.thePlayer.sendChatMessage("/tp " + px + " " + (py + 1) + " " + pz);
                    McplusOptions.caveCulling = false;
                    cullFpsSum = 0L;
                    cullFpsN = 0;
                    next(111);
                    break;
                }
                case 113: {
                    // then on the surface, looking along the ground: nothing visible may go missing
                    int px = MathHelper.floor_double(mc.thePlayer.posX) + 40;
                    int pz = MathHelper.floor_double(mc.thePlayer.posZ);
                    int py = MinecraftServer.getServer().worldServers[0].getHeightValue(px, pz) + 2;
                    mc.thePlayer.sendChatMessage("/tp " + px + " " + py + " " + pz);
                    McplusOptions.caveCulling = false;
                    next(114);
                    break;
                }
                case 111:
                case 112:
                case 114:
                case 115: {
                    mc.thePlayer.capabilities.isFlying = true;
                    mc.thePlayer.rotationPitch = phase >= 114 ? 5.0F : 10.0F;
                    mc.thePlayer.rotationYaw = 45.0F;
                    long wait = phase == 111 || phase == 114 ? 10000L : 2000L;
                    if (elapsed() > wait) {
                        cullFpsSum += Minecraft.mcplusFps();
                        cullFpsN++;
                        cullRendered = Math.max(cullRendered, mc.renderGlobal.mcplusRenderedCount());
                    }
                    if (elapsed() > wait + 5000L) {
                        wantShot = true;
                        line((phase >= 114 ? "surface" : "underground") + ", cave culling " + (McplusOptions.caveCulling ? "ON" : "OFF") + ": " + cullFpsSum / Math.max(1, cullFpsN) + " fps, "
                            + mc.renderGlobal.mcplusRenderedCount() + " sections (walk reached " + (mc.renderGlobal.mcplusCuller == null ? 0 : mc.renderGlobal.mcplusCuller.reached) + "), " + mc.renderGlobal.mcplusEntitiesRendered() + " entities drawn, cull pass "
                            + mc.renderGlobal.mcplusCullNanos / Math.max(1, mc.renderGlobal.mcplusCullCalls) / 1000.0 + " us/frame, walks reused " + (mc.renderGlobal.mcplusCuller == null ? 0 : mc.renderGlobal.mcplusCuller.skipped));
                        if (mc.renderGlobal.mcplusCuller != null) {
                            mc.renderGlobal.mcplusCuller.skipped = 0;
                        }
                        line("  terrain draw calls (CPU) " + RenderGlobal.mcplusTerrainNanos / Math.max(1, RenderGlobal.mcplusTerrainCalls) / 1000.0 + " us per pass, GPU "
                            + RenderGlobal.mcplusGpuNanos / Math.max(1, RenderGlobal.mcplusGpuSamples) / 1000.0 + " us per pass");
                        RenderGlobal.mcplusGpuNanos = 0L;
                        RenderGlobal.mcplusGpuSamples = 0;
                        RenderGlobal.mcplusTerrainNanos = 0L;
                        RenderGlobal.mcplusTerrainCalls = 0;
                        mc.renderGlobal.mcplusCullNanos = 0L;
                        mc.renderGlobal.mcplusCullCalls = 0;
                        cullFpsSum = 0L;
                        cullFpsN = 0;
                        cullRendered = 0;
                        if (phase == 111 || phase == 114) {
                            McplusOptions.caveCulling = true;
                            next(phase + 1);
                        } else {
                            next(phase == 112 ? 113 : 8);
                        }
                    }
                    break;
                }
                case 95:
                    mc.thePlayer.sendChatMessage("/tp " + ((int) mc.thePlayer.posX + 3000) + " 110 " + (int) mc.thePlayer.posZ);
                    next(96);
                    break;
                case 96:
                case 97:
                case 98:
                case 99:
                    mc.thePlayer.rotationPitch = 25.0F;
                    mc.thePlayer.rotationYaw = 0.0F;
                    mc.thePlayer.capabilities.isFlying = true;
                    int fading = 0;
                    for (WorldRenderer wr : mc.renderGlobal.mcplusRenderers()) {
                        if (wr.mcplusFade() < 1.0F) {
                            fading++;
                        }
                    }
                    if (phase == 96 && elapsed() > 1000 && fading > 30 && fadeSeen == 0L) {
                        fadeSeen = System.currentTimeMillis();
                    }
                    if (phase == 96 ? (fadeSeen != 0L && System.currentTimeMillis() - fadeSeen > 400L) || elapsed() > 15000 : elapsed() > 250) {
                        wantShot = true;
                        int drawn = 0;
                        for (WorldRenderer wr : mc.renderGlobal.mcplusRenderers()) {
                            if (!wr.skipAllRenderPasses()) {
                                drawn++;
                            }
                        }
                        Chunk here = mc.theWorld.getChunkFromBlockCoords(MathHelper.floor_double(mc.thePlayer.posX), MathHelper.floor_double(mc.thePlayer.posZ));
                        line("fade screenshot: " + fading + " chunks fading, " + drawn + " with geometry, player chunk " + (here.isEmpty() ? "EMPTY" : "loaded") + ", y " + (int) mc.thePlayer.posY + ", clouds " + Math.round(mc.renderGlobal.mcplusCloudAlpha * 100) + "%, " + elapsed() + " ms");
                        next(phase == 99 ? 8 : phase + 1);
                    }
                    break;
                case 70:
                case 71:
                case 72:
                case 73:
                    // mipmaps / antialiasing screenshots: low view over terrain, toward the distance
                    mc.thePlayer.rotationPitch = 30.0F;
                    mc.thePlayer.rotationYaw = 0.0F;
                    mc.thePlayer.capabilities.isFlying = true;
                    if (phase == 70 && elapsed() < 100 && mc.thePlayer.posY < 200) {
                        mc.thePlayer.sendChatMessage("/tp " + (int) mc.thePlayer.posX + " " + ((int) mc.thePlayer.posY + 25) + " " + (int) mc.thePlayer.posZ);
                    }
                    if (phase == 70 && elapsed() > 8000) {
                        McplusOptions.mipmaps = 0;
                        McplusOptions.antialiasing = 0;
                        McplusMipmaps.apply();
                        next(71);
                    } else if (phase > 70 && elapsed() > 6000) {
                        wantShot = true;
                        line("screenshot mipmaps " + McplusOptions.mipmaps + ", antialiasing " + McplusOptions.antialiasing + " (active samples " + McplusMsaa.activeSamples() + ")");
                        if (phase == 71) {
                            McplusOptions.mipmaps = 3;
                            McplusMipmaps.apply();
                        } else if (phase == 72) {
                            McplusOptions.antialiasing = 4;
                        }
                        next(phase == 73 ? 8 : phase + 1);
                    }
                    break;
                case 51:
                case 53:
                    mc.thePlayer.rotationPitch = 70.0F;
                    mc.thePlayer.rotationYaw = 0.0F;
                    mc.thePlayer.capabilities.isFlying = true;
                    if (elapsed() > 8000) {
                        wantShot = true;
                        line("screenshot with biome blend " + mc.gameSettings.mcplusBiomeBlend);
                        next(phase + 1);
                    }
                    break;
                case 52:
                    if (elapsed() > 1500) {
                        mc.gameSettings.mcplusBiomeBlend = 1; // vanilla 3x3
                        mc.renderGlobal.loadRenderers();
                        next(53);
                    }
                    break;
                case 54:
                    if (elapsed() > 1500) {
                        mc.gameSettings.mcplusBiomeBlend = 5;
                        next(8);
                    }
                    break;
                case 240: {
                    WorldServer w = MinecraftServer.getServer().worldServers[0];
                    int px = MathHelper.floor_double(mc.thePlayer.posX);
                    int pz = MathHelper.floor_double(mc.thePlayer.posZ);
                    int py = 120;
                    knockId = -1;
                    w.mcplusTasks.add(() -> {
                    for (int x = -8; x <= 8; x++) {
                        for (int z = -4; z <= 16; z++) {
                            for (int y = 0; y < 4; y++) {
                                w.setBlock(px + x, py + y, pz + z, y == 0 ? Block.stone.blockID : 0, 0, 2);
                            }
                        }
                    }
                    EntityPig pig = new EntityPig(w);
                    pig.setLocationAndAngles(px + 0.5, py + 1, pz + 2.5, 0.0F, 0.0F);
                    pig.getEntityAttribute(SharedMonsterAttributes.movementSpeed).setAttribute(0.0);
                    w.spawnEntityInWorld(pig);
                    knockId = pig.entityId;
                    });
                    knockRound = 0;
                    mc.thePlayer.sendChatMessage("/tp " + px + ".5 " + (py + 1) + " " + pz + ".5");
                    next(241);
                    break;
                }
                case 241: {
                    mc.thePlayer.rotationYaw = 0.0F;
                    mc.thePlayer.rotationPitch = 20.0F;
                    Entity c = mc.theWorld.getEntityByID(knockId);
                    Entity s = MinecraftServer.getServer().worldServers[0].getEntityByID(knockId);
                    if (elapsed() > 3000 && c != null && s != null) {
                        knockCx = c.posX;
                        knockCz = c.posZ;
                        knockSx = s.posX;
                        knockSz = s.posZ;
                        knockTick = 0;
                        knockClientAt = knockServerAt = -1;
                        knockGap = 0.0;
                        EntityLivingBase.mcplusNoKnockPredict = knockRound < 2;
                        mc.playerController.attackEntity(mc.thePlayer, c);
                        next(242);
                    } else if (elapsed() > 15000) {
                        line("knockback test: FAIL (no pig)");
                        next(8);
                    }
                    break;
                }
                case 242: {
                    Entity c = mc.theWorld.getEntityByID(knockId);
                    Entity s = MinecraftServer.getServer().worldServers[0].getEntityByID(knockId);
                    knockTick++;
                    if (c != null && s != null) {
                        double cm = Math.hypot(c.posX - knockCx, c.posZ - knockCz);
                        double sm = Math.hypot(s.posX - knockSx, s.posZ - knockSz);
                        if (knockClientAt < 0 && cm > 0.1) {
                            knockClientAt = knockTick;
                        }
                        if (knockServerAt < 0 && sm > 0.1) {
                            knockServerAt = knockTick;
                        }
                        knockGap = Math.max(knockGap, Math.hypot(c.posX - s.posX, c.posZ - s.posZ));
                    }
                    if (knockTick >= 30) {
                        line(String.format(Locale.ROOT, "knockback %d (%s): client moves after %d ticks, server after %d, max client-server gap %.2f blocks, final gap %.3f",
                            knockRound + 1, EntityLivingBase.mcplusNoKnockPredict ? "old way" : "simulated", knockClientAt, knockServerAt, knockGap, c == null || s == null ? -1.0 : Math.hypot(c.posX - s.posX, c.posZ - s.posZ)));
                        if (++knockRound >= 4) {
                            next(8);
                        } else {
                            mc.thePlayer.sendChatMessage("/tp " + MathHelper.floor_double(s.posX) + ".5 " + MathHelper.floor_double(s.posY) + " " + (MathHelper.floor_double(s.posZ) - 2) + ".5");
                            next(241);
                        }
                    }
                    break;
                }
                case 350: {
                    // on-screen keyboard over chat: Shift, letters, the symbols page, Delete, then Enter sends it
                    GuiChat chat = new GuiChat();
                    mc.displayGuiScreen(chat);
                    GuiMcplusKeyboard.open(chat);
                    GuiMcplusKeyboard k = (GuiMcplusKeyboard) mc.currentScreen;
                    for (String key : new String[] {"Shift", "H", "i", "x", "Delete", "#+=", "!", "ABC"}) {
                        kbPress(k, key);
                    }
                    line("keyboard over chat: typed \"" + chat.inputField.getText() + "\" (expected \"Hi!\"): " + ("Hi!".equals(chat.inputField.getText()) ? "PASS" : "FAIL"));
                    wantShot = true;
                    next(351);
                    break;
                }
                case 351:
                    if (elapsed() > 1500) {
                        GuiMcplusKeyboard k = (GuiMcplusKeyboard) mc.currentScreen;
                        kbPress(k, "Enter");
                        java.util.List<?> sent = mc.ingameGUI.getChatGUI().getSentMessages();
                        boolean ok = !sent.isEmpty() && "Hi!".equals(sent.get(sent.size() - 1)) && mc.currentScreen == null;
                        line("keyboard Enter sends the message and closes chat: " + (ok ? "PASS" : "FAIL (screen " + mc.currentScreen + ")"));
                        GuiChat again = new GuiChat();
                        mc.displayGuiScreen(again);
                        GuiMcplusKeyboard.open(again);
                        ((GuiMcplusKeyboard) mc.currentScreen).mcplusPadButton(McplusController.B);
                        line("keyboard B closes chat in one press: " + (mc.currentScreen == null ? "PASS" : "FAIL (screen " + mc.currentScreen + ")"));
                        mc.thePlayer.sendChatMessage("/gamemode 1");
                        next(352);
                    }
                    break;
                case 352:
                    if (elapsed() > 1500 && mc.playerController.isInCreativeMode()) {
                        // creative search: the box is chosen with a pad click, which opens the keyboard by itself
                        GuiContainerCreative inv = new GuiContainerCreative(mc.thePlayer);
                        mc.displayGuiScreen(inv);
                        inv.mcplusSelectTab(CreativeTabs.tabAllSearch);
                        inv.mcplusPadClick(inv.guiLeft + 100, inv.guiTop + 8, 0, true);
                        inv.mcplusPadClick(inv.guiLeft + 100, inv.guiTop + 8, 0, false);
                        boolean opened = mc.currentScreen instanceof GuiMcplusKeyboard;
                        if (opened) {
                            for (String key : new String[] {"d", "i", "r", "t"}) {
                                kbPress((GuiMcplusKeyboard) mc.currentScreen, key);
                            }
                        }
                        line("keyboard opens from a pad click on the creative search box: " + (opened ? "PASS" : "FAIL"));
                        next(353);
                    }
                    break;
                case 353:
                    if (elapsed() > 1500) {
                        wantShot = true;
                        GuiMcplusKeyboard k = mc.currentScreen instanceof GuiMcplusKeyboard ? (GuiMcplusKeyboard) mc.currentScreen : null;
                        if (k != null) {
                            k.mcplusPadButton(McplusController.B);
                        }
                        line("keyboard B goes back to the inventory, still open: " + (mc.currentScreen instanceof GuiContainerCreative ? "PASS" : "FAIL"));
                        next(354);
                    }
                    break;
                case 354:
                    if (elapsed() > 1000) {
                        // controller Y: the keyboard over any menu with a text box, nothing on one without
                        boolean inv = GuiMcplusKeyboard.openFor(mc.currentScreen) && mc.currentScreen instanceof GuiMcplusKeyboard;
                        mc.displayGuiScreen(new GuiIngameMenu());
                        boolean none = !GuiMcplusKeyboard.openFor(mc.currentScreen) && mc.currentScreen instanceof GuiIngameMenu;
                        line("keyboard on Y: opens over the creative search " + (inv ? "PASS" : "FAIL") + ", nothing in the pause menu " + (none ? "PASS" : "FAIL"));
                        mc.displayGuiScreen(null);
                        next(8);
                    }
                    break;
                case 340:
                    // update notice on the title screen (-Dmcplus.update.instance=<fake instance>), then download and install
                    if (!(mc.currentScreen instanceof GuiMainMenu)) {
                        McplusOptions.checkUpdates = true;
                        mc.displayGuiScreen(new GuiMainMenu());
                    }
                    if (McplusUpdater.state != McplusUpdater.State.CHECKING && elapsed() > 2000) {
                        line("update check: " + McplusUpdater.state + ", latest " + McplusUpdater.latest + ", instance " + McplusUpdater.instance(mc));
                        wantShot = true;
                        next(341);
                    } else if (elapsed() > 20000) {
                        line("update check: still checking after 20 s");
                        next(8);
                    }
                    break;
                case 341:
                    if (elapsed() > 1000 && !(mc.currentScreen instanceof GuiMcplusUpdate)) {
                        mc.displayGuiScreen(new GuiMcplusUpdate(mc.currentScreen));
                        line("update notes: " + (McplusUpdater.notes == null ? "none" : McplusUpdater.notes.length() + " characters"));
                    }
                    if (elapsed() > 2500 && mc.currentScreen instanceof GuiMcplusUpdate && McplusUpdater.install == McplusUpdater.Install.NONE && !updateAsked) {
                        updateAsked = true;
                        wantShot = true; // the question, with the changelog
                    } else if (elapsed() > 4000 && updateAsked && McplusUpdater.install == McplusUpdater.Install.NONE) {
                        mc.currentScreen.mcplusScroll(-3);
                        McplusUpdater.startInstall(mc);
                    }
                    if (McplusUpdater.install == McplusUpdater.Install.READY || McplusUpdater.install == McplusUpdater.Install.FAILED) {
                        mc.currentScreen.initGui();
                        line("update download: " + McplusUpdater.install + (McplusUpdater.installError != null ? " (" + McplusUpdater.installError + ")" : ""));
                        next(342);
                    } else if (elapsed() > 60000) {
                        line("update download: not done after 60 s");
                        next(8);
                    }
                    break;
                case 342:
                    if (elapsed() > 1500) {
                        wantShot = true;
                        next(8);
                    }
                    break;
                case 330: {
                    // stairs against a wall in daylight, and a dark hut with a torch (reported: odd lighting on stairs)
                    World w = MinecraftServer.getServer().worldServers[0];
                    mc.thePlayer.sendChatMessage("/gamerule doDaylightCycle false");
                    mc.thePlayer.sendChatMessage("/time set 6000");
                    int px = stairsX = MathHelper.floor_double(mc.thePlayer.posX);
                    int pz = stairsZ = MathHelper.floor_double(mc.thePlayer.posZ) + 8;
                    int py = stairsY = 120;
                    for (int x = -8; x <= 8; x++) {
                        for (int z = -2; z <= 8; z++) {
                            for (int y = 0; y < 7; y++) {
                                w.setBlock(px + x, py + y, pz + z, y == 0 ? Block.stone.blockID : 0, 0, 2);
                            }
                        }
                    }
                    for (int x = -5; x <= 0; x++) {
                        w.setBlock(px + x, py + 1, pz + 1, Block.stairsCobblestone.blockID, 2, 2); // lower step
                        w.setBlock(px + x, py + 1, pz + 2, Block.cobblestone.blockID, 0, 2);
                        w.setBlock(px + x, py + 2, pz + 2, Block.stairsCobblestone.blockID, 2, 2); // upper step
                        for (int y = 1; y <= 4; y++) {
                            w.setBlock(px + x, py + y, pz + 3, Block.cobblestone.blockID, 0, 2); // wall behind
                        }
                    }
                    for (int y = 1; y <= 4; y++) {
                        w.setBlock(px - 6, py + y, pz + 1, Block.stoneBrick.blockID, 0, 2);
                        w.setBlock(px - 6, py + y, pz + 2, Block.stoneBrick.blockID, 0, 2);
                    }
                    // a hut: plank walls, stair roof, torch inside, open front
                    for (int x = 2; x <= 6; x++) {
                        for (int z = 0; z <= 5; z++) {
                            boolean edge = x == 2 || x == 6 || z == 5;
                            for (int y = 1; y <= 3; y++) {
                                if (edge && !(z == 0 && x > 2 && x < 6)) {
                                    w.setBlock(px + x, py + y, pz + z, Block.planks.blockID, 0, 2);
                                }
                            }
                            w.setBlock(px + x, py + 4, pz + z, Block.stairsWoodOak.blockID, z < 3 ? 2 : 3, 2);
                        }
                    }
                    w.setBlock(px + 4, py + 2, pz + 4, Block.torchWood.blockID, 4, 2);
                    w.setBlock(px + 3, py + 1, pz + 3, Block.stairsWoodOak.blockID, 1, 2);
                    // steps built over a closed hollow with a torch in it (reported: its light shows through the steps)
                    for (int x = -5; x <= -1; x++) {
                        w.setBlock(px + x, py + 1, pz + 5, Block.stairsCobblestone.blockID, 2, 2);
                        w.setBlock(px + x, py + 2, pz + 6, Block.stairsCobblestone.blockID, 2, 2);
                        w.setBlock(px + x, py + 1, pz + 6, x == -3 ? Block.torchWood.blockID : 0, x == -3 ? 5 : 0, 2);
                        w.setBlock(px + x, py + 3, pz + 7, Block.stairsCobblestone.blockID, 2, 2);
                        w.setBlock(px + x, py + 2, pz + 7, 0, 0, 2);
                        w.setBlock(px + x, py + 1, pz + 7, 0, 0, 2);
                        for (int y = 1; y <= 4; y++) {
                            w.setBlock(px + x, py + y, pz + 8, Block.cobblestone.blockID, 0, 2);
                        }
                    }
                    for (int z = 5; z <= 7; z++) {
                        for (int y = 1; y <= 3; y++) {
                            w.setBlock(px - 6, py + y, pz + z, Block.stoneBrick.blockID, 0, 2);
                            w.setBlock(px, py + y, pz + z, Block.stoneBrick.blockID, 0, 2);
                        }
                    }
                    mc.thePlayer.sendChatMessage("/tp " + px + " " + (py + 3) + " " + (pz - 6));
                    next(331);
                    break;
                }
                case 331:
                case 332:
                case 333:
                    mc.thePlayer.capabilities.isFlying = true;
                    mc.thePlayer.rotationYaw = 0.0F;
                    mc.thePlayer.rotationPitch = 18.0F;
                    if (elapsed() > 6000) {
                        // client light against the server's, block by block, over the scene
                        World w = MinecraftServer.getServer().worldServers[0];
                        int sky = 0, blk = 0, n = 0;
                        StringBuilder where = new StringBuilder();
                        for (int x = -8; x <= 8; x++) {
                            for (int z = -2; z <= 8; z++) {
                                for (int y = 0; y < 7; y++) {
                                    int ax = stairsX + x, ay = stairsY + y, az = stairsZ + z;
                                    n++;
                                    int cs = mc.theWorld.getSavedLightValue(EnumSkyBlock.Sky, ax, ay, az), ss = w.getSavedLightValue(EnumSkyBlock.Sky, ax, ay, az);
                                    int cb = mc.theWorld.getSavedLightValue(EnumSkyBlock.Block, ax, ay, az), sb = w.getSavedLightValue(EnumSkyBlock.Block, ax, ay, az);
                                    sky += cs != ss ? 1 : 0;
                                    blk += cb != sb ? 1 : 0;
                                    if ((cs != ss || cb != sb) && where.length() < 300) {
                                        where.append(String.format(Locale.ROOT, " [%d,%d,%d id %d sky %d/%d block %d/%d]", x, y, z, w.getBlockId(ax, ay, az), cs, ss, cb, sb));
                                    }
                                }
                            }
                        }
                        String[] what = {"background building", "main-thread building", "after block changes"};
                        line("stairs " + what[phase - 331] + ": client light differs from the server's at " + sky + " (sky) and " + blk + " (block) of " + n + " blocks" + where);
                        wantShot = true;
                        if (phase == 331) {
                            McplusOptions.threadedChunks = false;
                            mc.renderGlobal.loadRenderers();
                            next(332);
                        } else if (phase == 332) {
                            McplusOptions.threadedChunks = true;
                            mc.renderGlobal.loadRenderers();
                            // changes the way a player makes them (block change packets): stairs and slabs added, a block removed
                            w.setBlock(stairsX + 1, stairsY + 1, stairsZ + 2, Block.stairsCobblestone.blockID, 3, 3);
                            w.setBlock(stairsX + 1, stairsY + 1, stairsZ + 3, Block.stoneSingleSlab.blockID, 0, 3);
                            w.setBlock(stairsX - 2, stairsY + 4, stairsZ + 3, 0, 0, 3);
                            w.setBlock(stairsX + 4, stairsY + 4, stairsZ + 2, 0, 0, 3);
                            next(333);
                        } else if (McplusOptions.colouredLight) {
                            // the steps over the torch, from the wall in front of them
                            mc.thePlayer.sendChatMessage("/tp " + (stairsX - 3) + " " + (stairsY + 5) + " " + (stairsZ + 3));
                            next(336);
                        } else {
                            next(8);
                        }
                    }
                    break;
                case 336:
                    mc.thePlayer.capabilities.isFlying = true;
                    mc.thePlayer.rotationYaw = 0.0F;
                    mc.thePlayer.rotationPitch = 50.0F;
                    if (elapsed() > 3000) {
                        wantShot = true;
                        next(337);
                    }
                    break;
                case 337:
                    if (elapsed() > 1000) {
                        // the same with coloured light off (put back after its screenshot)
                        McplusOptions.colouredLight = false;
                        mc.renderGlobal.loadRenderers();
                        next(334);
                    }
                    break;
                case 334:
                    mc.thePlayer.rotationYaw = 0.0F;
                    mc.thePlayer.rotationPitch = 50.0F;
                    if (elapsed() > 3000) {
                        wantShot = true;
                        next(335);
                    }
                    break;
                case 335:
                    if (elapsed() > 1000) {
                        McplusOptions.colouredLight = true;
                        next(8);
                    }
                    break;
                case 320: {
                    // Player Locator Bar: three other players (ahead-left, ahead-right and high up, one behind)
                    McplusOptions.locatorBar = true;
                    mc.thePlayer.sendChatMessage("/gamemode 0");
                    mc.thePlayer.rotationYaw = 0.0F; // facing +z
                    mc.thePlayer.rotationPitch = 0.0F;
                    double px = mc.thePlayer.posX, py = mc.thePlayer.posY, pz = mc.thePlayer.posZ;
                    double[][] at = {{-12, 0, 20}, {18, 2, 30}, {3, 40, 15}, {0, 0, -20}};
                    for (int i = 0; i < at.length; i++) {
                        EntityOtherPlayerMP o = new EntityOtherPlayerMP(mc.theWorld, "Tester" + (i + 2));
                        o.setPositionAndRotation(px + at[i][0], py + at[i][1], pz + at[i][2], 0.0F, 0.0F);
                        mc.theWorld.addEntityToWorld(-1000 - i, o);
                    }
                    next(321);
                    break;
                }
                case 321:
                    mc.thePlayer.rotationYaw = 0.0F;
                    mc.thePlayer.rotationPitch = 0.0F;
                    if (elapsed() > 4000) {
                        line("locator bar: " + McplusLocatorBar.drawn + " faces drawn (3 expected: the one behind is left out), bar shown " + McplusLocatorBar.current());
                        wantShot = true;
                        mc.thePlayer.sendChatMessage("/xp 7");
                        next(322);
                    }
                    break;
                case 322:
                    if (elapsed() > 1000 && phaseStart != 0L) {
                        line("locator bar 1 s after gaining experience: " + (McplusLocatorBar.current() < 0.01F ? "experience bar shown: PASS" : "FAIL (" + McplusLocatorBar.current() + ")"));
                        wantShot = true;
                        next(323);
                    }
                    break;
                case 323:
                    if (elapsed() > 4000) {
                        line("locator bar 4 s later: " + (McplusLocatorBar.current() > 0.99F && McplusLocatorBar.drawn == 3 ? "back: PASS" : "FAIL (" + McplusLocatorBar.current() + ", " + McplusLocatorBar.drawn + " faces)"));
                        McplusOptions.locatorBar = false;
                        next(8);
                    }
                    break;
                case 310:
                    if (mc.gameSettings.mcplusRenderChunks != Integer.getInteger("mcplus.autotest.view", mc.gameSettings.mcplusRenderChunks)) {
                        mc.gameSettings.mcplusRenderChunks = Integer.getInteger("mcplus.autotest.view", mc.gameSettings.mcplusRenderChunks);
                        mc.gameSettings.mcplusSyncRenderDistance();
                        phaseStart = System.currentTimeMillis();
                    }
                    if (elapsed() < 2000L) {
                        break; // (making the bigger chunk grid isn't part of the flight)
                    }
                case 313: {
                    // flying through new land at 11 blocks/s for 30 s, recorded with /benchmark
                    boolean nether = phase == 313;
                    mc.gameSettings.mcplusRenderChunks = Integer.getInteger("mcplus.autotest.view", mc.gameSettings.mcplusRenderChunks);
                    mc.thePlayer.sendChatMessage("/gamemode 1");
                    McplusLightMaker.sentAgain.set(0);
                    travelX = mc.thePlayer.posX;
                    travelZ = mc.thePlayer.posZ;
                    travelTicks = 0;
                    McplusBenchmark.command(mc, "/benchmark");
                    next(nether ? 314 : 311);
                    break;
                }
                case 311:
                case 314: {
                    boolean nether = phase == 314;
                    travelTicks++;
                    mc.thePlayer.capabilities.isFlying = true;
                    mc.thePlayer.motionX = mc.thePlayer.motionY = mc.thePlayer.motionZ = 0.0;
                    mc.thePlayer.rotationYaw = -90.0F;
                    mc.thePlayer.rotationPitch = nether ? 0.0F : 15.0F;
                    double wantX = travelX + 0.55 * travelTicks;
                    int wallHalf = McplusWorldTypes.borderHalf(mc.theWorld);
                    if (wallHalf > 0) {
                        // a size world has a wall: fly back and forth inside it (going through it made the server pull the player back every tick,
                        // so the same chunks were unloaded and read again about 30 times: that was the "slow small worlds" of 2026-12-18)
                        double lim = Math.max(8, wallHalf - 24), u = (wantX + lim) % (4 * lim);
                        u = u < 0 ? u + 4 * lim : u;
                        wantX = (u > 2 * lim ? 4 * lim - u : u) - lim;
                    }
                    mc.thePlayer.setPosition(wantX, nether ? 40.0 : 100.0, travelZ);
                    if (elapsed() > 30000L) {
                        McplusBenchmark.command(mc, "/benchmark");
                        line("travel " + (nether ? "nether" : "overworld") + " (" + (McplusTickSync.OFF ? "vanilla timing" : "tick sync") + "): " + McplusBenchmark.lastSummary);
                        line("  " + ChunkProviderServer.mcplusStats());
                        line("  chunks sent again after a light fix: " + McplusLightMaker.sentAgain.get() + ", render " + mc.gameSettings.mcplusRenderChunks);
                        if (nether) {
                            next(8);
                        } else {
                            WorldServer w = MinecraftServer.getServer().worldServers[0];
                            EntityPlayerMP sp = (EntityPlayerMP) w.playerEntities.get(0);
                            w.mcplusTasks.add(() -> {
                                MinecraftServer.getServer().getConfigurationManager().transferPlayerToDimension(sp, -1);
                                sp.timeUntilPortal = 100000; // it arrives in a portal: in creative that sent it straight back
                            });
                            travelTicks = 0;
                            McplusBenchmark.command(mc, "/benchmark");
                            next(312);
                        }
                    }
                    break;
                }
                case 312: {
                    // entering the Nether: does the game run at full speed while it loads?
                    if (mc.theWorld.provider.dimensionId == -1) {
                        travelTicks++;
                    }
                    if (travelTicks > 0 && travelX != -1e9) {
                        travelX = -1e9; // first tick in the Nether: time from here
                        phaseStart = System.currentTimeMillis();
                        travelTicks = 0;
                    } else if (travelX == -1e9 && elapsed() > 5000L) {
                        McplusBenchmark.command(mc, "/benchmark");
                        line("music: overworld " + mc.sndManager.mcplusMusicSample(0) + ", nether " + mc.sndManager.mcplusMusicSample(-1) + ", end " + mc.sndManager.mcplusMusicSample(1));
                        line(String.format(Locale.ROOT, "entering the Nether: game ran %d ticks in the first 5 s (100 = full speed); from the switch: %s", travelTicks, McplusBenchmark.lastSummary));
                        next(313);
                    }
                    break;
                }
                case 300: {
                    // falling sand landing near (built here) and far (built in the background): frames with nothing drawn
                    WorldServer w = MinecraftServer.getServer().worldServers[0];
                    final int px = MathHelper.floor_double(mc.thePlayer.posX), py = 150, pz = MathHelper.floor_double(mc.thePlayer.posZ);
                    mc.thePlayer.sendChatMessage("/tp " + px + ".5 " + (py + 1) + " " + pz + ".5 -90 20");
                    mc.thePlayer.rotationYaw = -90.0F;
                    mc.thePlayer.rotationPitch = 20.0F;
                    landSpots.clear();
                    final int[] dist = {4, 7, 10, 24, 30, 36};
                    for (int d : dist) {
                        landSpots.add(new int[] {px + d, py + 1, pz, -1, 0, 0, 0});
                    }
                    w.mcplusTasks.add(() -> {
                        for (int x = -2; x <= 40; x++) {
                            for (int z = -3; z <= 3; z++) {
                                w.setBlock(px + x, py, pz + z, Block.stone.blockID, 0, 2);
                                for (int y = 1; y < 14; y++) {
                                    w.setBlock(px + x, py + y, pz + z, 0, 0, 2);
                                }
                            }
                        }
                    });
                    next(301);
                    break;
                }
                case 301: {
                    if (elapsed() < 3000) {
                        break; // the floor is drawn first
                    }
                    WorldServer w = MinecraftServer.getServer().worldServers[0];
                    final java.util.List<int[]> spots = new java.util.ArrayList<int[]>(landSpots);
                    w.mcplusTasks.add(() -> {
                        for (int[] sp : spots) {
                            w.setBlock(sp[0], sp[1] + 10, sp[2], Block.sand.blockID, 0, 3);
                        }
                    });
                    next(302);
                    break;
                }
                case 302: {
                    if (elapsed() < 5000) {
                        break;
                    }
                    StringBuilder sb = new StringBuilder();
                    int total = 0;
                    for (int[] sp : landSpots) {
                        sb.append(' ').append(sp[0] - MathHelper.floor_double(mc.thePlayer.posX)).append("m:").append(sp[4] == 0 ? "never seen falling" : sp[5] + "");
                        total += sp[5];
                    }
                    line(String.format(Locale.ROOT, "landing blocks (%s): frames with nothing drawn where sand landed: %d (by distance%s)",
                        McplusTickSync.OFF ? "vanilla" : "fixed", total, sb));
                    landSpots.clear();
                    next(8);
                    break;
                }
                case 290: {
                    // smoothness: a zombie walks 24 blocks to a survival player on a flat floor
                    WorldServer w = MinecraftServer.getServer().worldServers[0];
                    final int px = MathHelper.floor_double(mc.thePlayer.posX), py = 150, pz = MathHelper.floor_double(mc.thePlayer.posZ);
                    mc.thePlayer.sendChatMessage("/gamemode 0");
                    mc.thePlayer.sendChatMessage("/time set 14000");
                    mc.gameSettings.limitFramerate = 1; // a usual frame rate (uncapped, frames are under a millisecond)
                    McplusOptions.maxFps = 120;
                    mc.thePlayer.sendChatMessage("/tp " + px + ".5 " + (py + 1) + " " + pz + ".5");
                    smoothId = -1;
                    w.mcplusTasks.add(() -> {
                        for (int x = -4; x <= 30; x++) {
                            for (int z = -3; z <= 3; z++) {
                                w.setBlock(px + x, py, pz + z, Block.stone.blockID, 0, 2);
                                for (int y = 1; y < 5; y++) {
                                    w.setBlock(px + x, py + y, pz + z, 0, 0, 2);
                                }
                            }
                        }
                        EntityZombie zo = new EntityZombie(w);
                        zo.setLocationAndAngles(px + 26.5, py + 1, pz + 0.5, 90.0F, 0.0F);
                        w.spawnEntityInWorld(zo);
                        smoothId = zo.entityId;
                    });
                    smoothFrames.clear();
                    smoothTicks.clear();
                    smoothBehind = 0.0;
                    smoothBehindN = 0;
                    next(291);
                    break;
                }
                case 291: {
                    WorldServer w = MinecraftServer.getServer().worldServers[0];
                    Entity c = smoothId < 0 ? null : mc.theWorld.getEntityByID(smoothId);
                    Entity s = smoothId < 0 ? null : w.getEntityByID(smoothId);
                    if (c != null && s != null) {
                        smoothTicks.add(new double[] {c.posX, c.posZ});
                        double speed = Math.hypot(s.posX - s.prevPosX, s.posZ - s.prevPosZ);
                        if (speed > 0.05) {
                            smoothBehind += Math.hypot(s.posX - c.posX, s.posZ - c.posZ) / speed;
                            smoothBehindN++;
                        }
                    }
                    boolean near = s != null && s.getDistanceToEntity(mc.thePlayer) < 3.0;
                    if (near || elapsed() > 12000) {
                        // uneven steps: spread of the per-tick and per-frame (speed) movement while walking
                        java.util.List<Double> tick = new java.util.ArrayList<Double>();
                        for (int i = 21; i < smoothTicks.size(); i++) { // skip the first second (start, turning)
                            tick.add(Math.hypot(smoothTicks.get(i)[0] - smoothTicks.get(i - 1)[0], smoothTicks.get(i)[1] - smoothTicks.get(i - 1)[1]));
                        }
                        java.util.List<Double> frame = new java.util.ArrayList<Double>();
                        long t0 = smoothFrames.isEmpty() ? 0L : (long) smoothFrames.get(0)[0] + 1_000_000_000L;
                        for (int i = 1; i < smoothFrames.size(); i++) {
                            double[] a = smoothFrames.get(i - 1), b = smoothFrames.get(i);
                            double dt = (b[0] - a[0]) / 1e9;
                            if (a[0] >= t0 && dt > 0.0) {
                                frame.add(Math.hypot(b[1] - a[1], b[2] - a[2]) / dt);
                            }
                        }
                        line(String.format(Locale.ROOT, "smoothness (%s): walking zombie uneven per tick %.0f%%, per frame %.0f%% (%d frames), %.1f ticks behind the server%s",
                            McplusTickSync.OFF ? "vanilla timing" : "lockstep", spread(tick), spread(frame), frame.size(),
                            smoothBehindN == 0 ? -1.0 : smoothBehind / smoothBehindN, near ? "" : " (never arrived)"));
                        smoothId = -1;
                        final Entity fs = s;
                        w.mcplusTasks.add(() -> {
                            if (fs != null) {
                                fs.setDead();
                            }
                        });
                        mc.thePlayer.sendChatMessage("/gamemode 1");
                        next(8);
                    }
                    break;
                }
                case 1250: {
                    mc.thePlayer.capabilities.isFlying = true;
                    mc.thePlayer.motionX = mc.thePlayer.motionY = mc.thePlayer.motionZ = 0;
                    mc.thePlayer.setPosition(visX + 15.5, 180.0 + mc.thePlayer.yOffset, visZ + 2.5);
                    mc.thePlayer.rotationYaw = mc.thePlayer.prevRotationYaw = -6.0F;
                    mc.thePlayer.rotationPitch = mc.thePlayer.prevRotationPitch = 0.0F;
                    if (elapsed() < 8000L) {
                        break;
                    }
                    StringBuilder seen = new StringBuilder();
                    boolean ok = true;
                    for (int z = 0; z < 7; z++) {
                        boolean s = mc.renderGlobal.mcplusCuller.seenAt((visX >> 4) + 1, 11, (visZ >> 4) + z);
                        ok &= s;
                        seen.append(s ? '#' : '.');
                    }
                    line("long tunnel drawn to its end: " + (ok && !mc.renderGlobal.mcplusCuller.all ? "PASS " : "FAIL ") + seen);
                    if (!ok) {
                        fail("tunnel");
                    }
                    wantShot = true;
                    try {
                        File t = new File(mc.mcDataDir, "synctest/edit");
                        McplusSyncTest.makeWorld(t, "Before", 5L, 1000L, 1, 1);
                        java.util.Map<String, String> rules = GuiMcplusEditWorld.rules(t);
                        rules.put("keepInventory", "true");
                        GuiMcplusEditWorld.write(t, "Between", 1, true, rules);
                        GuiMcplusEditWorld.write(t, "After", 1, true, null); // rules not opened: they stay
                        NBTTagCompound d = CompressedStreamTools.readCompressed(new java.io.FileInputStream(new File(t, "level.dat"))).getCompoundTag("Data");
                        line("edit a world: " + (d.getString("LevelName").equals("After") && d.getInteger("GameType") == 1 && d.getBoolean("allowCommands")
                            && d.getCompoundTag("GameRules").getString("keepInventory").equals("true") && d.getCompoundTag("GameRules").getString("doMobLoot").equals("true")
                            && d.getLong("RandomSeed") == 5L ? "PASS" : "FAIL"));
                        McplusWorldSync.Node.deleteTree(new File(mc.mcDataDir, "synctest"));
                    } catch (java.io.IOException e) {
                        line("edit a world: FAIL " + e);
                    }
                    next(8);
                    break;
                }
                case 1240: {
                    bot.tick();
                    final WorldServer w = MinecraftServer.getServer().worldServers[0];
                    // where to stand (from the start point), where to look, how long to wait before the shot
                    float[][] views = {{0, 0, 0, -35, 6000}, {0, 0, 0, 0, 1500}, {0, 0, 30, 0, 1500}, {0, 0, 180, 5, 2500}, {0, 0, 160, -10, 8000},
                        {0, 0, 180, -10, 2500}, {0, 0, 180, 5, 2500}, {0, 0, 0, 0, 2500}, {0, 0, 0, 0, 2500}, {0, 0, 0, 0, 9000}, {0, 0, 40, 10, 1500}};
                    if (visStep == 0) {
                        visX = MathHelper.floor_double(mc.thePlayer.posX);
                        visZ = MathHelper.floor_double(mc.thePlayer.posZ);
                        mc.thePlayer.sendChatMessage("/time set 6000");
                        mc.thePlayer.sendChatMessage("/tp " + visX + ".5 180 " + visZ + ".5");
                        mc.thePlayer.sendChatMessage("/scoreboard objectives add vis dummy Points");
                        mc.thePlayer.sendChatMessage("/scoreboard objectives setdisplay belowName vis");
                        mc.thePlayer.capabilities.isFlying = true;
                        w.mcplusTasks.add(() -> {
                            for (int x = -8; x <= 8; x++) {
                                for (int z = -12; z <= 8; z++) {
                                    w.setBlock(visX + x, 179, visZ + z, Block.stone.blockID, 0, 2);
                                }
                            }
                            for (int x = -30; x <= 30; x++) {
                                for (int z = 10; z <= 110; z++) {
                                    w.setBlock(visX + x, 215, visZ + z, Block.glass.blockID, 0, 2); // a roof far above
                                }
                            }
                            for (int x = -80; x <= 80; x++) {
                                for (int y = 170; y <= 195; y++) {
                                    w.setBlock(visX + x, y, visZ + 100, Block.blockSnow.blockID, 0, 2); // a wall in the fog
                                }
                            }
                            w.setBlock(visX, 180, visZ + 1, Block.bed.blockID, 0, 2);
                            w.setBlock(visX, 180, visZ + 2, Block.bed.blockID, 8, 2);
                            EntityPlayerMP b = MinecraftServer.getServer().getConfigurationManager().getPlayerForUsername("SlowFriend");
                            if (b != null) {
                                b.playerNetServerHandler.setPlayerLocation(visX + 0.5, 180.0, visZ - 4.5, 0.0F, 0.0F);
                            }
                        });
                        visStep = 1;
                        phaseStart = System.currentTimeMillis();
                        break;
                    }
                    int k = visStep - 1;
                    if (k >= views.length) {
                        bot.quit();
                        write(mc);
                        mc.shutdown();
                        phase = 9;
                        break;
                    }
                    float[] v = views[k];
                    if (k < 7) {
                        mc.thePlayer.capabilities.isFlying = true;
                        mc.thePlayer.setPosition(visX + 0.5 + v[0], 180.0 + mc.thePlayer.yOffset, visZ + 0.5 + v[1]);
                        mc.thePlayer.motionX = mc.thePlayer.motionY = mc.thePlayer.motionZ = 0;
                    }
                    if (k >= 9) {
                        mc.thePlayer.capabilities.isFlying = true;
                        mc.thePlayer.motionX = k == 9 && elapsed() > 6000L && elapsed() < 8000L ? 0.3 : 0.0; // out of the portal
                        mc.thePlayer.motionZ = k == 9 && elapsed() > 6000L && elapsed() < 8000L ? 0.3 : 0.0;
                    }
                    if (k == 2 || k == 4) {
                        final double bz = k == 2 ? visZ - 4.5 : visZ - 7.5;
                        if (elapsed() < 400L) {
                            w.mcplusTasks.add(() -> MinecraftServer.getServer().getConfigurationManager().getPlayerForUsername("SlowFriend")
                                .playerNetServerHandler.setPlayerLocation(visX + 0.5, 180.0, bz, 0.0F, 0.0F));
                        }
                    }
                    mc.thePlayer.rotationYaw = mc.thePlayer.prevRotationYaw = v[2];
                    mc.thePlayer.rotationPitch = mc.thePlayer.prevRotationPitch = v[3];
                    if (elapsed() < (long) v[4]) {
                        break;
                    }
                    if (k == 1) {
                        line("smooth fog " + (McplusSkyFog.smooth(mc) ? "on PASS" : "off FAIL"));
                    }
                    line("shot " + visStep);
                    if (k == 3) {
                        bot.frozen = true;
                    } else if (k == 4) {
                        line("lagging player noticed: " + (McplusLag.lagging("SlowFriend") && bot.closed == null ? "PASS" : "FAIL " + bot.closed));
                        bot.frozen = false;
                    } else if (k == 5) {
                        line("back to normal after lagging: " + (!McplusLag.lagging("SlowFriend") && bot.closed == null ? "PASS" : "FAIL " + bot.closed));
                    }
                    wantShot = true;
                    switch (k) { // what the next view needs
                        case 2:
                            mc.thePlayer.sendChatMessage("/scoreboard players set SlowFriend vis 12");
                            break;
                        case 4:
                            bot.conn.addToSendQueue(new Packet3Chat("Hello! This message is long enough to need a few lines in its bubble."));
                            break;
                        case 5:
                            McplusOptions.hudOverChat = true;
                            for (int i = 0; i < 8; i++) {
                                mc.ingameGUI.getChatGUI().printChatMessage("A long chat line that reaches all the way under the hotbar and the hearts of the player " + i);
                            }
                            mc.gameSettings.chatWidth = 1.0F;
                            mc.thePlayer.sendChatMessage("/gamemode 0");
                            break;
                        case 6:
                            mc.thePlayer.sendChatMessage("/time set 14000");
                            mc.thePlayer.sleepInBedAt(visX, 180, visZ + 2);
                            break;
                        case 7:
                            mc.gameSettings.thirdPersonView = 1;
                            break;
                        case 8:
                            mc.gameSettings.thirdPersonView = 0;
                            mc.thePlayer.wakeUpPlayer(true, true, false);
                            mc.thePlayer.sendChatMessage("/gamemode 1");
                            w.mcplusTasks.add(() -> {
                                EntityPlayerMP me = MinecraftServer.getServer().getConfigurationManager().getPlayerForUsername(mc.thePlayer.getCommandSenderName());
                                me.travelToDimension(-1);
                                int px = MathHelper.floor_double(me.posX), py = MathHelper.floor_double(me.posY), pz = MathHelper.floor_double(me.posZ);
                                for (int x = -2; x <= 2; x++) {
                                    for (int z = -2; z <= 2; z++) {
                                        for (int y = 0; y < 3; y++) {
                                            me.worldObj.setBlockToAir(px + x, py + y, pz + z); // the portal, so it doesn't send us back
                                        }
                                    }
                                }
                            });
                            break;
                        default:
                    }
                    visStep++;
                    phaseStart = System.currentTimeMillis();
                    break;
                }
                case 1230:
                    if (McplusTrafficTest.tick(mc)) {
                        for (String s : McplusTrafficTest.LINES) {
                            line(s);
                        }
                        write(mc);
                        mc.shutdown();
                        phase = 9;
                    }
                    break;
                case 1229:
                    if (McplusRidesTest.tick(mc)) {
                        write(mc);
                        mc.shutdown();
                        phase = 9;
                    }
                    break;
                case 1228:
                    if (McplusStatsTest.tick(mc)) {
                        write(mc);
                        mc.shutdown();
                        phase = 9;
                    }
                    break;
                case 1227: {
                    final WorldServer w = MinecraftServer.getServer().worldServers[0];
                    final EntityPlayerMP sp = (EntityPlayerMP) w.playerEntities.get(0);
                    Entity r = mc.thePlayer.ridingEntity;
                    KeyBinding fwd = mc.gameSettings.keyBindForward;
                    if (dollStep == 0) {
                        horseX = MathHelper.floor_double(mc.thePlayer.posX);
                        horseZ = MathHelper.floor_double(mc.thePlayer.posZ);
                        mc.thePlayer.sendChatMessage("/tp " + horseX + ".5 151 " + horseZ + ".5");
                        mc.thePlayer.capabilities.isFlying = true;
                        w.mcplusTasks.add(() -> { // a road with one step up, and a wall at the end
                            for (int x = -4; x <= 4; x++) {
                                for (int z = -4; z <= 70; z++) {
                                    w.setBlock(horseX + x, 149, horseZ + z, Block.stone.blockID, 0, 2);
                                    for (int y = 150; y < 156; y++) {
                                        w.setBlock(horseX + x, y, horseZ + z, z == 60 || z > 12 && y == 150 ? Block.stone.blockID : 0, 0, 2);
                                    }
                                }
                            }
                        });
                        dollStep = 1;
                        phaseStart = System.currentTimeMillis();
                    } else if (dollStep == 1 && elapsed() > 4000L) {
                        w.mcplusTasks.add(() -> {
                            EntityHorse h = new EntityHorse(w);
                            h.setHorseType(0);
                            h.setHorseTamed(true);
                            h.setHorseSaddled(true);
                            h.getEntityAttribute(SharedMonsterAttributes.movementSpeed).setAttribute(0.225);
                            h.setLocationAndAngles(horseX + 0.5, 150, horseZ + 0.5, 0.0F, 0.0F);
                            w.spawnEntityInWorld(h);
                            sp.mountEntity(h);
                            rideServer = h;
                        });
                        dollStep = 2;
                        phaseStart = System.currentTimeMillis();
                    } else if (dollStep == 2 && elapsed() > 2000L && r != null) {
                        mc.displayGuiScreen(null);
                        mc.thePlayer.rotationYaw = mc.thePlayer.prevRotationYaw = 0.0F;
                        mc.thePlayer.rotationPitch = 0.0F;
                        rideX = r.posZ;
                        rideTick = 0;
                        rideTop = r.posY;
                        rideOff = 0;
                        McplusRide.refused = 0;
                        fwd.pressed = true;
                        dollStep = 3;
                        phaseStart = System.currentTimeMillis();
                    } else if (dollStep == 3 && r != null) {
                        rideTick++;
                        if (r.posZ > rideX + 0.02) {
                            line("horse moved " + rideTick + " ticks after the key" + (McplusRide.here(r) ? " (moved here)" : " (moved by the server)"));
                            dollStep = 4;
                        }
                    } else if (dollStep == 4 && r != null) {
                        fwd.pressed = true;
                        rideOff = Math.max(rideOff, Math.abs(r.posZ - rideServer.posZ));
                        if (elapsed() > 2500L) {
                            line("horse went " + (int) (r.posZ - rideX) + " blocks, up a step to y " + r.posY + ", at most " + (int) (rideOff * 100) + " cm from the server's "
                                + (r.posZ - rideX > 10 && Math.abs(r.posY - 151) < 0.1 && rideOff < 2.5 ? "PASS" : "FAIL"));
                            if (McplusRide.here(r)) {
                                ((EntityHorse) r).setJumpPower(100);
                            }
                            mc.getNetHandler().addToSendQueue(new Packet19EntityAction(mc.thePlayer, 6, 100));
                            dollStep = 5;
                            phaseStart = System.currentTimeMillis();
                        }
                    } else if (dollStep == 5 && r != null) {
                        rideTop = Math.max(rideTop, rideServer.posY);
                        if (elapsed() > 9000L) {
                            fwd.pressed = false;
                            line("horse jumped to y " + (int) (rideTop * 10) / 10.0 + " on the server, stopped by the wall at " + (int) (r.posZ - horseZ) + ", refused " + McplusRide.refused + " "
                                + (rideTop > 151.8 && r.posZ < horseZ + 60 && McplusRide.refused == 0 && Math.abs(r.posZ - rideServer.posZ) < 0.1 ? "PASS" : "FAIL"));
                            if (McplusRide.here(r)) {
                                r.setPosition(r.posX, r.posY, horseZ + 64); // through the wall
                            }
                            dollStep = 6;
                            phaseStart = System.currentTimeMillis();
                        }
                    } else if (dollStep == 6 && elapsed() > 1500L) {
                        line("horse put through the wall: back at " + (r == null ? "?" : (int) (r.posZ - horseZ)) + " " + (r != null && r.posZ < horseZ + 60 && rideServer.posZ < horseZ + 60 ? "PASS" : "FAIL"));
                        w.mcplusTasks.add(() -> sp.mountEntity(null));
                        dollStep = 7;
                        phaseStart = System.currentTimeMillis();
                    } else if (dollStep == 7 && elapsed() > 1500L || elapsed() > 20000L) {
                        line("horse left: " + (dollStep == 7 && r == null ? "PASS" : "FAIL at step " + dollStep));
                        fwd.pressed = false;
                        write(mc);
                        mc.shutdown();
                        phase = 9;
                    }
                    break;
                }
                case 1226: {
                    final WorldServer w = MinecraftServer.getServer().worldServers[0];
                    if (dollStep == 0) {
                        final int px = horseX = MathHelper.floor_double(mc.thePlayer.posX);
                        final int pz = horseZ = MathHelper.floor_double(mc.thePlayer.posZ);
                        mc.thePlayer.sendChatMessage("/time set 6000");
                        mc.thePlayer.sendChatMessage("/tp " + px + ".5 152 " + pz + ".5");
                        mc.thePlayer.capabilities.isFlying = true;
                        w.mcplusTasks.add(() -> { // dirt under five blocks of water, 110 each way, one block deep from half way
                            for (int x = -4; x <= 110; x++) {
                                for (int z = -4; z <= 110; z++) {
                                    boolean rim = x == -4 || x == 110 || z == -4 || z == 110;
                                    w.setBlock(px + x, 145, pz + z, Block.dirt.blockID, 0, 2);
                                    for (int y = 146; y < 151; y++) {
                                        boolean step = (z > 60 || x > 60) && y < 150;
                                        w.setBlock(px + x, y, pz + z, rim || step ? Block.dirt.blockID : Block.waterStill.blockID, 0, 2);
                                    }
                                }
                            }
                        });
                        mc.gameSettings.hideGUI = true;
                        dollStep = 1;
                        phaseStart = System.currentTimeMillis();
                        break;
                    }
                    mc.displayGuiScreen(null);
                    mc.thePlayer.capabilities.isFlying = true;
                    mc.thePlayer.setPosition(horseX + 0.5, 150.3 + mc.thePlayer.yOffset - mc.thePlayer.getEyeHeight() + 0.7, horseZ + 0.5);
                    mc.thePlayer.motionX = mc.thePlayer.motionY = mc.thePlayer.motionZ = 0;
                    mc.thePlayer.rotationYaw = dollStep < 3 ? 0.0F : dollStep < 5 ? -90.0F : -45.0F;
                    mc.thePlayer.rotationPitch = 0.0F;
                    if (elapsed() > (dollStep == 1 ? 6000L : 2500L)) {
                        if (dollStep % 2 == 1) {
                            wantShot = true; // south, east, between: run with -Dmcplus.opt.mipmaps=3
                            phaseStart = System.currentTimeMillis() - 2000L;
                        } else {
                            phaseStart = System.currentTimeMillis();
                        }
                        if (++dollStep > 6) {
                            write(mc);
                            mc.shutdown();
                            phase = 9;
                        }
                    }
                    break;
                }
                case 1225: { // on a horse, pig, cart and boat, looking a little to the side
                    if (dollStep >= 8) {
                        mc.thePlayer.ridingEntity = null;
                        write(mc);
                        mc.shutdown();
                        phase = 9;
                        break;
                    }
                    if (dollStep % 2 == 0) {
                        mc.displayGuiScreen(null);
                        Entity m = dollStep == 0 ? new EntityHorse(mc.theWorld) : dollStep == 2 ? new EntityPig(mc.theWorld)
                            : dollStep == 4 ? new EntityMinecartEmpty(mc.theWorld) : new EntityBoat(mc.theWorld);
                        m.setLocationAndAngles(mc.thePlayer.posX, mc.thePlayer.posY, mc.thePlayer.posZ, 70.0F, 0.0F);
                        if (m instanceof EntityLivingBase) {
                            EntityLivingBase l = (EntityLivingBase) m;
                            l.renderYawOffset = l.prevRenderYawOffset = l.rotationYawHead = l.prevRotationYawHead = 70.0F;
                        }
                        m.riddenByEntity = mc.thePlayer;
                        mc.thePlayer.ridingEntity = m; // only for the picture: the server knows nothing of it
                        mc.thePlayer.renderYawOffset = mc.thePlayer.prevRenderYawOffset = 70.0F;
                        mc.thePlayer.rotationYaw = mc.thePlayer.prevRotationYaw = mc.thePlayer.rotationYawHead = mc.thePlayer.prevRotationYawHead = 90.0F;
                        wantShot = true;
                        phaseStart = System.currentTimeMillis();
                        dollStep++;
                    } else if (elapsed() > 700L) {
                        dollStep++;
                    }
                    break;
                }
                case 1220: {
                    // Modern Horse Model: a horse (saddle, iron armour), a marked horse (diamond armour), a donkey
                    // (saddle, chest), a mule, a zombie and a skeleton horse and a foal, held still in a row; shots
                    // with the newer model, 1.6.4's, rearing and eating, and close up with each
                    final WorldServer w = MinecraftServer.getServer().worldServers[0];
                    if (horseStep == 0) {
                        final int px = horseX = MathHelper.floor_double(mc.thePlayer.posX);
                        final int pz = horseZ = MathHelper.floor_double(mc.thePlayer.posZ);
                        mc.thePlayer.sendChatMessage("/time set 6000");
                        mc.thePlayer.sendChatMessage("/tp " + (px + 9) + ".5 150 " + (pz + 11) + ".5");
                        mc.thePlayer.capabilities.isFlying = true;
                        w.mcplusTasks.add(() -> {
                            for (int x = -4; x <= 24; x++) {
                                for (int z = -6; z <= 14; z++) {
                                    w.setBlock(px + x, 149, pz + z, Block.grass.blockID, 0, 2);
                                    for (int y = 150; y < 160; y++) {
                                        w.setBlock(px + x, y, pz + z, 0, 0, 2);
                                    }
                                }
                            }
                            int[][] kinds = {{0, 0, 1, 1, 0, 0}, {0, 3 | 2 << 8, 0, 3, 0, 0}, {1, 0, 1, 0, 1, 0}, {2, 0, 0, 0, 1, 0},
                                {3, 0, 0, 0, 0, 0}, {4, 0, 0, 0, 0, 0}, {0, 1 | 1 << 8, 0, 0, 0, 1}}; // type, variant, saddle, armour, chest, foal
                            for (int i = 0; i < kinds.length; i++) {
                                int[] k = kinds[i];
                                EntityHorse h = new EntityHorse(w);
                                h.setHorseType(k[0]);
                                h.setHorseVariant(k[1]);
                                h.setHorseTamed(true);
                                h.setHorseSaddled(k[2] == 1);
                                h.func_110236_r(k[3]);
                                h.setChested(k[4] == 1);
                                if (k[5] == 1) {
                                    h.setGrowingAge(-24000);
                                }
                                h.setCustomNameTag("mcplus test " + i);
                                h.setLocationAndAngles(px + i * 3 + 0.5, 150, pz + 0.5, -90.0F, 0.0F);
                                w.spawnEntityInWorld(h);
                            }
                        });
                        mc.gameSettings.hideGUI = true;
                        mc.gameSettings.thirdPersonView = 0;
                        horseStep = 1;
                        phaseStart = System.currentTimeMillis();
                    } else if (horseStep < 11) {
                        // odd steps wait and take a shot (1 newer wide, 3 old wide, 5 newer rearing and eating,
                        // 7 newer close, 9 old close), even steps let the option settle
                        final int step = horseStep;
                        boolean close = step >= 7;
                        McplusOptions.modernHorse = step != 3 && step != 4 && step != 9 && step != 10;
                        mc.thePlayer.capabilities.isFlying = true;
                        mc.thePlayer.setPosition(horseX + (close ? 3.5 : 9.5), 150 + mc.thePlayer.yOffset + (close ? 0.5 : 1.5), horseZ + (close ? 5.0 : 13.0));
                        mc.thePlayer.motionX = mc.thePlayer.motionY = mc.thePlayer.motionZ = 0;
                        mc.thePlayer.rotationYaw = close ? 200.0F : 180.0F;
                        mc.thePlayer.rotationPitch = close ? 15.0F : 12.0F;
                        w.mcplusTasks.add(() -> {
                            for (Object o : w.loadedEntityList) {
                                if (o instanceof EntityHorse && ((EntityHorse) o).getCustomNameTag().startsWith("mcplus test ")) {
                                    EntityHorse h = (EntityHorse) o;
                                    int i = Integer.parseInt(h.getCustomNameTag().substring(12));
                                    h.setLocationAndAngles(horseX + i * 3 + 0.5, 150, horseZ + 0.5, -90.0F, 0.0F);
                                    h.rotationYawHead = h.renderYawOffset = -90.0F;
                                    h.motionX = h.motionZ = 0;
                                    h.getNavigator().clearPathEntity();
                                    h.setRearing(step == 5 || step == 6 ? i == 0 || i == 4 : false);
                                    h.setEatingHaystack(step == 5 || step == 6 ? i == 1 || i == 3 : false);
                                }
                            }
                        });
                        if (step == 1 && elapsed() > 5000L) {
                            RenderHorse r = (RenderHorse) RenderManager.instance.getEntityClassRenderObject(EntityHorse.class);
                            int seen = 0, made = 0;
                            for (Object o : mc.theWorld.loadedEntityList) {
                                if (o instanceof EntityHorse) {
                                    seen++;
                                    made += r.mcplusModernTexture((EntityHorse) o) != null ? 1 : 0;
                                }
                            }
                            line("horses " + seen + ", newer model textures made for " + made + " " + (seen >= 7 && made == seen ? "PASS" : "FAIL"));
                        }
                        if (elapsed() > (step == 1 ? 5000L : step % 2 == 1 ? 2500L : 300L)) {
                            if (step % 2 == 1) {
                                wantShot = true;
                            }
                            horseStep++;
                            phaseStart = System.currentTimeMillis();
                        }
                    } else {
                        McplusOptions.modernHorse = true;
                        write(mc);
                        mc.shutdown();
                        phase = 9;
                    }
                    break;
                }
                case 1210: {
                    // 3D skin layers: a made-up modern skin (cap, jacket with an open zip, sleeves, boots), seen from
                    // the front and the back, with the layers in 3D, flat, and far away
                    if (skinStep == 0) {
                        mc.thePlayer.sendChatMessage("/tp " + MathHelper.floor_double(mc.thePlayer.posX) + ".5 200 " + MathHelper.floor_double(mc.thePlayer.posZ) + ".5");
                        mc.thePlayer.capabilities.isFlying = true;
                        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(64, 64, java.awt.image.BufferedImage.TYPE_INT_ARGB);
                        java.awt.Graphics2D g = img.createGraphics();
                        g.setColor(new java.awt.Color(0xE0B090)); g.fillRect(0, 0, 32, 16); g.fillRect(40, 16, 16, 16); g.fillRect(32, 48, 16, 16);
                        g.setColor(java.awt.Color.WHITE); g.fillRect(16, 16, 24, 16);
                        g.setColor(java.awt.Color.GRAY); g.fillRect(0, 16, 16, 16); g.fillRect(16, 48, 16, 16);
                        g.setColor(new java.awt.Color(0x203060)); g.fillRect(8, 8, 2, 2); g.fillRect(12, 8, 2, 2); // eyes
                        g.setColor(new java.awt.Color(0xC02020)); g.fillRect(40, 0, 8, 8); g.fillRect(32, 8, 32, 2); // cap: top and a band
                        g.setColor(new java.awt.Color(0x208020)); g.fillRect(16, 32, 40, 16); g.fillRect(48, 48, 16, 16); // jacket, sleeves
                        g.setColor(new java.awt.Color(0x603010)); g.fillRect(0, 44, 16, 4); g.fillRect(0, 60, 16, 4); // boots
                        g.dispose();
                        for (int y = 36; y < 48; y++) {
                            img.setRGB(23, y, 0); // the jacket's open zip
                            img.setRGB(24, y, 0);
                        }
                        String name = mc.thePlayer.username;
                        java.awt.image.BufferedImage skin = new ImageBufferDownload(name).parseUserSkin(img);
                        mc.getTextureManager().loadTexture(mc.thePlayer.getLocationSkin(), new DynamicTexture(skin));
                        ModelBiped depthA = McplusSkinModels.get(name, false, true);
                        line("3D skin model made: " + (depthA != null ? "PASS" : "FAIL"));
                        McplusOptions.skin3dDepth = 12;
                        ModelBiped depthB = McplusSkinModels.get(name, false, true);
                        McplusOptions.skin3dDepth = 3;
                        ModelBiped depthC = McplusSkinModels.get(name, false, true);
                        line("3D skin depth rebuilds: " + (depthA != depthB && depthB != depthC && depthC == McplusSkinModels.get(name, false, true) ? "PASS" : "FAIL"));
                        mc.gameSettings.thirdPersonView = 2;
                        mc.gameSettings.hideGUI = true;
                        skinStep = 1;
                        phaseStart = System.currentTimeMillis();
                    } else if (skinStep < 7) {
                        mc.thePlayer.rotationPitch = 10.0F;
                        mc.thePlayer.rotationYaw = 30.0F;
                        McplusOptions.skin3d = skinStep < 5;
                        mc.gameSettings.thirdPersonView = skinStep == 3 || skinStep == 4 ? 1 : 2;
                        if (elapsed() > 1500L * skinStep) {
                            if (skinStep % 2 == 1) {
                                wantShot = true; // 1: 3D front, 3: 3D back, 5: flat front
                            }
                            skinStep += skinStep % 2 == 1 ? 1 : 1;
                        }
                    } else {
                        McplusOptions.skin3d = true;
                        write(mc);
                        mc.shutdown();
                        phase = 9;
                    }
                    break;
                }
                case 1200: {
                    // MC-201: the view turns with the cart through a corner, and back again after the cart bounces
                    final WorldServer w = MinecraftServer.getServer().worldServers[0];
                    if (cartStep == 0) {
                        final int px = MathHelper.floor_double(mc.thePlayer.posX);
                        final int pz = MathHelper.floor_double(mc.thePlayer.posZ);
                        mc.gameSettings.enableVsync = true; // also runs the VSync frame order
                        org.lwjgl.opengl.Display.setVSyncEnabled(true);
                        mc.thePlayer.sendChatMessage("/tp " + px + ".5 152 " + pz + ".5");
                        final String name = mc.thePlayer.username;
                        w.mcplusTasks.add(() -> {
                            for (int x = -2; x <= 12; x++) {
                                for (int z = -11; z <= 2; z++) {
                                    w.setBlock(px + x, 149, pz + z, Block.stone.blockID, 0, 2);
                                    for (int y = 150; y < 156; y++) {
                                        w.setBlock(px + x, y, pz + z, 0, 0, 2);
                                    }
                                }
                            }
                            for (int z = -8; z <= 0; z++) {
                                w.setBlock(px, 150, pz + z, Block.rail.blockID, 0, 2);
                            }
                            w.setBlock(px, 150, pz - 9, Block.rail.blockID, 6, 2);
                            for (int x = 1; x <= 9; x++) {
                                w.setBlock(px + x, 150, pz - 9, Block.rail.blockID, 1, 2);
                            }
                            w.setBlock(px + 10, 150, pz - 9, Block.stone.blockID, 0, 2);
                            EntityMinecart cart = EntityMinecart.createMinecart(w, px + 0.5, 150.5, pz + 0.5, 0);
                            w.spawnEntityInWorld(cart);
                            MinecraftServer.getServer().getConfigurationManager().getPlayerForUsername(name).mountEntity(cart);
                        });
                        cartStep = 1;
                    } else if (cartStep == 1 && mc.thePlayer.ridingEntity instanceof EntityMinecart) {
                        mc.thePlayer.rotationYaw = 180.0F; // looking north, the way the cart will go
                        mc.thePlayer.rotationPitch = 20.0F;
                        cartYaw = mc.thePlayer.rotationYaw;
                        w.mcplusTasks.add(() -> {
                            for (Object o : w.loadedEntityList) {
                                if (o instanceof EntityMinecart) {
                                    ((EntityMinecart) o).motionZ = -0.4;
                                }
                            }
                        });
                        cartStep = 2;
                        phaseStart = System.currentTimeMillis();
                    } else if (cartStep == 2 && elapsed() > 2600) {
                        double turned = mc.thePlayer.rotationYaw - cartYaw;
                        line("cart at " + String.format(Locale.ROOT, "%.1f %.1f", mc.thePlayer.posX, mc.thePlayer.posZ)
                            + ", fps " + mc.debug.split(" ")[0] + ", view turned " + Math.round(turned) + " (want 90) " + (Math.abs(turned - 90) < 3 ? "PASS" : "FAIL"));
                        wantShot = true;
                        cartStep = 3;
                    } else if (cartStep == 3 && elapsed() > 4000) {
                        w.mcplusTasks.add(() -> {
                            for (Object o : w.loadedEntityList) {
                                if (o instanceof EntityMinecart) {
                                    ((EntityMinecart) o).motionX = -0.4; // stopped at the block: sent back
                                }
                            }
                        });
                        cartStep = 4;
                    } else if (cartStep == 4 && elapsed() > 6500) {
                        double turned = mc.thePlayer.rotationYaw - cartYaw;
                        line("cart at " + String.format(Locale.ROOT, "%.1f %.1f", mc.thePlayer.posX, mc.thePlayer.posZ)
                            + " sent back, view turned " + Math.round(turned) + " (want 0) " + (Math.abs(turned) < 3 ? "PASS" : "FAIL"));
                        write(mc);
                        mc.shutdown();
                        phase = 9;
                    } else if (elapsed() > 20000) {
                        fail("cart test stuck at step " + cartStep);
                    }
                    break;
                }
                case 280: {
                    // projectiles: how far the client's projectile strays from the server's path
                    WorldServer w = MinecraftServer.getServer().worldServers[0];
                    if (projRound == 0) {
                        projPx = MathHelper.floor_double(mc.thePlayer.posX);
                        projPz = MathHelper.floor_double(mc.thePlayer.posZ);
                        projPy = 150;
                        mc.thePlayer.sendChatMessage("/tp " + projPx + ".5 " + (projPy + 1) + " " + projPz + ".5");
                    }
                    mc.thePlayer.rotationYaw = 90.0F; // looking towards -x: a punched fireball comes back this way
                    mc.thePlayer.rotationPitch = 0.0F;
                    final int round = projRound;
                    final int px = projPx, py = projPy, pz = projPz;
                    projId = -1;
                    w.mcplusTasks.add(() -> {
                        if (round == 0) {
                            for (int x = -4; x <= 40; x++) {
                                for (int z = -3; z <= 3; z++) {
                                    w.setBlock(px + x, py, pz + z, Block.stone.blockID, 0, 2);
                                    for (int y = 1; y < 12; y++) {
                                        w.setBlock(px + x, py + y, pz + z, 0, 0, 2);
                                    }
                                }
                            }
                        }
                        Entity e;
                        if (round == 4) {
                            e = new EntityLargeFireball(w, px + 2.5, py + 2.5, pz + 0.5, 1.0, 0.0, 0.0); // within reach
                        } else if (round <= 1) {
                            e = new EntityLargeFireball(w, px + 2.5, py + 8.0, pz + 0.5, 1.0, 0.0, 0.0);
                        } else {
                            if (round == 3) {
                                EntityPig pig = new EntityPig(w);
                                pig.setLocationAndAngles(px + 8.5, py + 1, pz + 0.5, 0.0F, 0.0F);
                                pig.getEntityAttribute(SharedMonsterAttributes.movementSpeed).setAttribute(0.0);
                                w.spawnEntityInWorld(pig);
                                pig.hurtResistantTime = 20; // the arrow can't hurt it: it bounces off
                                pig.lastDamage = 1000.0F;
                            }
                            EntityArrow a = new EntityArrow(w, px + 2.5, py + 1.5, pz + 0.5);
                            a.setThrowableHeading(1.0, round == 3 ? 0.02 : 0.25, 0.0, round == 3 ? 2.0F : 1.2F, 0.0F);
                            e = a;
                        }
                        w.spawnEntityInWorld(e);
                        projId = e.entityId;
                    });
                    projTick = 0;
                    projTurned = -1;
                    projOff = 0.0;
                    projMeasure = false;
                    projPath.clear();
                    next(281);
                    break;
                }
                case 281: {
                    if (projId < 0 || elapsed() < 1500 && projRound == 0) {
                        break;
                    }
                    WorldServer w = MinecraftServer.getServer().worldServers[0];
                    Entity c = mc.theWorld.getEntityByID(projId);
                    Entity s = w.getEntityByID(projId);
                    projTick++;
                    if (projTick == 6 && projRound == 1 && s instanceof EntityFireball) {
                        EntityPlayerMP sp = (EntityPlayerMP) w.playerEntities.get(0);
                        final Entity fs = s;
                        w.mcplusTasks.add(() -> fs.attackEntityFrom(DamageSource.causePlayerDamage(sp), 1.0F)); // punched back
                    }
                    if (projTick == 4 && projRound == 4 && c instanceof EntityFireball) {
                        mc.playerController.attackEntity(mc.thePlayer, c); // the player punches it, as with a click
                    }
                    if (projRound == 4 && projTick > 4 && projTurned < 0 && c != null && c.posX < c.lastTickPosX) {
                        projTurned = projTick - 5; // client ticks after the punch's own tick until it flew back
                    }
                    if (s != null && !s.isDead) {
                        projPath.add(new double[] {s.posX, s.posY, s.posZ});
                    }
                    projMeasure = true; // measured in frame(): as drawn, after the client's tick
                    if (projTick >= (projRound <= 1 || projRound == 4 ? 30 : 50)) {
                        String[] names = {"ghast fireball", "fireball punched back", "arrow landing", "arrow bouncing off a mob", "fireball punched by the player"};
                        if (projRound == 4) {
                            line("projectile fireball punched by the player: flew back " + (projTurned < 0 ? "never" : projTurned == 0 ? "at once" : projTurned + " tick(s) late")
                                + (McplusTickSync.OFF ? " (vanilla timing)" : ""));
                        }
                        double fin = c != null && s != null && !s.isDead ? Math.sqrt(c.getDistanceSqToEntity(s)) : -1.0;
                        line(String.format(Locale.ROOT, "projectile %s (%s): max gap from the server's path %.2f blocks, final gap %.2f (-1: gone)",
                            names[projRound], McplusProjectiles.VANILLA ? "vanilla" : "fixed", projOff, fin));
                        final Entity fs = s;
                        w.mcplusTasks.add(() -> {
                            if (fs != null) {
                                fs.setDead();
                            }
                            for (Object o : w.loadedEntityList) {
                                if (o instanceof EntityPig) {
                                    ((Entity) o).setDead();
                                }
                            }
                        });
                        projMeasure = false;
                        if (++projRound >= 5) {
                            next(8);
                        } else {
                            next(280);
                        }
                    }
                    break;
                }
                case 265: {
                    int step = (int) (elapsed() / 250L);
                    if (step == padStep) {
                        break;
                    }
                    padStep = step;
                    java.util.Arrays.fill(McplusController.fakeDown, false);
                    if (step % 2 == 0 && !panelStep(mc, step / 2)) {
                        McplusController.fake = false;
                        mc.displayGuiScreen(null);
                        line("side panel self-test: " + (padUiBad.isEmpty() ? "PASS" : "FAIL " + padUiBad));
                        next(8);
                    }
                    break;
                }
                case 260: {
                    // controller menus: up then down returns to the same option, X info panel, prompts, LAN row skipped
                    int step = (int) (elapsed() / 250L); // presses shorter than the 400 ms repeat delay
                    if (step == padStep) {
                        break;
                    }
                    padStep = step;
                    boolean[] d = McplusController.fakeDown;
                    java.util.Arrays.fill(d, false);
                    if (step % 2 == 1) {
                        break; // buttons released between presses
                    }
                    String scr = String.valueOf(mc.currentScreen);
                    int[] sel = McplusController.selected();
                    switch (step / 2) {
                        case 0:
                            McplusController.fake = true;
                            McplusController.touch();
                            mc.displayGuiScreen(new GuiVideoSettings(null, mc.gameSettings));
                            break;
                        case 1:
                            d[McplusController.DOWN] = true;
                            break;
                        case 2:
                            d[McplusController.RIGHT] = true;
                            break;
                        case 3:
                            padUiG = sel;
                            d[McplusController.UP] = true;
                            break;
                        case 4:
                            if (sel == null || padUiG == null || sel[1] >= padUiG[1]) padUiBad.add("up did not move to the row above");
                            d[McplusController.DOWN] = true;
                            break;
                        case 5:
                            if (sel == null || !java.util.Arrays.equals(sel, padUiG)) padUiBad.add("down did not return to the option it came from: " + java.util.Arrays.toString(sel) + " vs " + java.util.Arrays.toString(padUiG));
                            wantShot = true;
                            line("shot: video settings with prompts (pad)");
                            break;
                        case 6:
                            d[McplusController.X] = true;
                            break;
                        case 7:
                            if (!(mc.currentScreen instanceof GuiMcplusOptions) || !mc.currentScreen.mcplusOverlay()) padUiBad.add("X did not open the info panel (" + scr + ")");
                            wantShot = true;
                            line("shot: info panel");
                            break;
                        case 8:
                            d[McplusController.B] = true;
                            break;
                        case 9:
                            if (!(mc.currentScreen instanceof GuiMcplusOptions) || mc.currentScreen.mcplusOverlay()) padUiBad.add("B did not close the info panel (" + scr + ")");
                            mc.displayGuiScreen(new GuiIngameMenu());
                            break;
                        case 10:
                            wantShot = true;
                            line("shot: pause menu (pad)");
                            break;
                        case 11:
                            mc.displayGuiScreen(new GuiMultiplayer(null));
                            break;
                        case 12:
                        case 13:
                        case 14:
                            d[McplusController.DOWN] = true;
                            break;
                        case 15:
                            if (sel == null || sel[1] < mc.currentScreen.height - 64) padUiBad.add("multiplayer: selection stayed in the list (LAN scan row?) " + java.util.Arrays.toString(sel));
                            wantShot = true;
                            line("shot: multiplayer (pad)");
                            break;
                        case 16:
                            mc.displayGuiScreen(new GuiMainMenu());
                            McplusController.testIdle(8000L); // saving the world took 8 s
                            break;
                        case 17:
                            if (sel == null || Math.abs(sel[1] - (mc.currentScreen.height / 4 + 48)) > 60 || sel[0] > mc.currentScreen.width / 2) padUiBad.add("title screen: first option not chosen " + java.util.Arrays.toString(sel));
                            line("title screen after a slow save: chosen " + java.util.Arrays.toString(sel));
                            wantShot = true;
                            line("shot: main menu (pad)");
                            break;
                        default:
                            McplusController.fake = false;
                            mc.displayGuiScreen(null);
                            line("controller menu self-test: " + (padUiBad.isEmpty() ? "PASS" : "FAIL " + padUiBad));
                            next(8);
                    }
                    break;
                }
                case 270:
                    if (elapsed() > 12000) {
                        line("rain sounds with Minimal particles in 9 s: " + EntityRenderer.mcplusRainSounds + " (rain strength " + mc.theWorld.getRainStrength(1.0F) + ") " + (EntityRenderer.mcplusRainSounds > 5 ? "PASS" : "FAIL"));
                        mc.thePlayer.sendChatMessage("/toggledownfall");
                        next(8);
                    } else if (elapsed() < 3000) {
                        EntityRenderer.mcplusRainSounds = 0; // count once the rain has faded in
                    }
                    break;
                case 250: {
                    // mob self-test: a zombie chases a survival player and drops them on creative (MC-4592), a cow wanders
                    WorldServer w = MinecraftServer.getServer().worldServers[0];
                    int px = MathHelper.floor_double(mc.thePlayer.posX);
                    int pz = MathHelper.floor_double(mc.thePlayer.posZ);
                    int py = 120;
                    mobZombie = mobCow = -1;
                    w.mcplusTasks.add(() -> {
                    for (int x = -20; x <= 20; x++) {
                        for (int z = -20; z <= 20; z++) {
                            boolean edge = x == -20 || x == 20 || z == -20 || z == 20;
                            for (int y = 0; y < 4; y++) {
                                w.setBlock(px + x, py + y, pz + z, y == 0 || (edge && y < 3) ? Block.stone.blockID : 0, 0, 2);
                            }
                        }
                    }
                    EntityZombie zombie = new EntityZombie(w);
                    zombie.setLocationAndAngles(px + 0.5, py + 1, pz + 12.5, 0.0F, 0.0F);
                    zombie.setChild(false);
                    zombie.setVillager(false);
                    w.spawnEntityInWorld(zombie);
                    EntityCow cow = new EntityCow(w);
                    cow.setLocationAndAngles(px - 9.5, py + 1, pz - 9.5, 0.0F, 0.0F);
                    w.spawnEntityInWorld(cow);
                    mobZombie = zombie.entityId;
                    mobCow = cow.entityId;
                    mobCowX = cow.posX;
                    mobCowZ = cow.posZ;
                    });
                    mobWasCreative = mc.playerController.isInCreativeMode();
                    mc.thePlayer.sendChatMessage("/tp " + px + ".5 " + (py + 1) + " " + pz + ".5");
                    mc.thePlayer.sendChatMessage("/gamemode 0");
                    mc.thePlayer.sendChatMessage("/effect " + mc.thePlayer.username + " 11 60 4");
                    mobTick = 0;
                    mobReachedAt = -1;
                    next(251);
                    break;
                }
                case 251: {
                    WorldServer w = MinecraftServer.getServer().worldServers[0];
                    Entity z = w.getEntityByID(mobZombie);
                    EntityPlayer sp = w.getPlayerEntityByName(mc.thePlayer.username);
                    mobTick++;
                    if (z != null && sp != null && mobTick > 20 && z.getDistanceToEntity(sp) < 2.5F) {
                        mobReachedAt = mobTick;
                    }
                    if (mobReachedAt > 0 || mobTick > 600) {
                        line(mobReachedAt > 0 ? "mob test: zombie reached the player after " + (mobReachedAt / 20.0) + " s: OK"
                            : "mob test: zombie never reached the player: FAIL (" + (z == null ? "no zombie" : "dist " + (sp == null ? "?" : String.valueOf(z.getDistanceToEntity(sp)))) + ")");
                        mc.thePlayer.sendChatMessage("/gamemode 1");
                        mobTick = 0;
                        next(252);
                    }
                    break;
                }
                case 252: {
                    WorldServer w = MinecraftServer.getServer().worldServers[0];
                    if (++mobTick < 100) {
                        break;
                    }
                    Entity z = w.getEntityByID(mobZombie);
                    Entity c = w.getEntityByID(mobCow);
                    if (mobTick == 100) {
                        boolean dropped = z instanceof EntityLiving && ((EntityLiving)z).getAttackTarget() == null;
                        line("mob test: zombie drops a creative player as target: " + (dropped ? "OK" : "FAIL"));
                    }
                    double moved = c == null ? -1.0 : Math.hypot(c.posX - mobCowX, c.posZ - mobCowZ);
                    if (moved < 1.0 && mobTick < 800) {
                        break; // animals wander on a 1 in 120 chance per tick
                    }
                    line(String.format(Locale.ROOT, "mob test: cow wandered %.1f blocks within %.1f s: %s", moved, mobTick / 20.0, moved >= 1.0 ? "OK" : "FAIL"));
                    if (moved < 1.0 && c instanceof EntityCreature) {
                        EntityCreature cc = (EntityCreature)c;
                        line("  cow age " + cc.getAge() + " noPath " + cc.getNavigator().noPath() + " ground " + cc.onGround + " pos " + cc.posX + "," + cc.posY + "," + cc.posZ + " ticks " + cc.ticksExisted + " dead " + cc.isDead + " sim " + w.mcplusSimulated((int)cc.posX, (int)cc.posZ) + " chunkOK " + w.checkChunksExist((int)cc.posX - 32, 0, (int)cc.posZ - 32, (int)cc.posX + 32, 0, (int)cc.posZ + 32));
                    }
                    w.mcplusTasks.add(() -> {
                        if (z != null) {
                            z.setDead();
                        }
                        if (c != null) {
                            c.setDead();
                        }
                    });
                    if (!mobWasCreative) {
                        mc.thePlayer.sendChatMessage("/gamemode 0");
                    }
                    next(8);
                    break;
                }
                case 34:
                    if (elapsed() > 25000) {
                        next(32);
                    }
                    break;
                default:
                    break;
            }
        } catch (Throwable t) {
            t.printStackTrace();
            fail("exception: " + t);
        }
    }

    private static void type(GuiScreen s, String text) {
        for (char ch : text.toCharArray()) {
            s.keyTyped(ch, 0);
        }
    }

    /** One press (or look) of .panel; false when it's done. */
    private static boolean panelStep(Minecraft mc, int step) {
        boolean[] d = McplusController.fakeDown;
        GuiMcplusOptions g = mc.currentScreen instanceof GuiMcplusOptions ? (GuiMcplusOptions) mc.currentScreen : null;
        GuiMcplusGameRules rules = mc.currentScreen instanceof GuiMcplusGameRules ? (GuiMcplusGameRules) mc.currentScreen : null;
        String at = panelAt(mc);
        switch (step) {
            case 0:
                McplusController.fake = true;
                McplusController.touch();
                McplusOptions.panelMenus = true;
                for (Object[] side : GuiMcplusOptions.SIDE) {
                    @SuppressWarnings("unchecked")
                    GuiMcplusOptions page = (GuiMcplusOptions) ((java.util.function.Function<GuiScreen, GuiScreen>) side[2]).apply(null);
                    int n = page.testUngrouped();
                    if (n > 0) padUiBad.add(side[0] + ": " + n + " settings in no group");
                }
                mc.displayGuiScreen(new GuiOptions(null, mc.gameSettings));
                return true;
            case 1:
                panelWant(at, "General");
                d[McplusController.DOWN] = true;
                return true;
            case 2:
                panelWant(at, "Sound");
                d[McplusController.A] = true;
                return true;
            case 3:
                if (g == null || !g.title.equals("Sound Settings")) padUiBad.add("A did not open the tab");
                panelWant(at, "Sound"); // stays on what was pressed
                d[McplusController.RIGHT] = true;
                return true;
            case 4:
                panelWant(at, "Music: ");
                d[McplusController.DOWN] = true;
                return true;
            case 5:
                panelWant(at, "Sound: ");
                d[McplusController.LEFT] = true;
                return true;
            case 6:
                panelWant(at, "Sound");
                d[McplusController.RB] = true;
                return true;
            case 7:
                panelWant(at, "Display");
                d[McplusController.LB] = true;
                return true;
            case 8:
                panelWant(at, "Sound");
                d[McplusController.LB] = true;
                return true;
            case 9:
                panelWant(at, "General");
                d[McplusController.LB] = true;
                return true;
            case 10:
                panelWant(at, "Misc Settings");
                d[McplusController.RIGHT] = true;
                return true;
            case 11:
                panelWant(at, "Menu Style: ");
                wantShot = true;
                d[McplusController.DOWN] = true;
                return true;
            case 33: // (down to the last setting, scrolling)
                panelWant(at, "Riding Hand Fix: ");
                wantShot = true;
                return true;
            case 34:
                d[McplusController.BACK] = true; // free cursor
                return true;
            case 35:
                McplusController.fakeAxes[0] = -1.0F;
                return true;
            case 36:
                McplusController.fakeAxes[0] = 0.0F;
                return true;
            case 37:
                panelX = McplusController.cursorX();
                if (McplusController.navSelected()) padUiBad.add("the free cursor is still locked");
                d[McplusController.RB] = true; // another tab under a free cursor
                return true;
            case 38:
                if (g == null || !(g instanceof GuiOptions)) padUiBad.add("RB did not go round to General");
                if (Math.abs(McplusController.cursorX() - panelX) > 1.0F || McplusController.navSelected()) padUiBad.add("the free cursor jumped: " + panelX + " to " + McplusController.cursorX() + " " + at);
                wantShot = true;
                return true;
            case 39:
                d[McplusController.BACK] = true;
                return true;
            case 40: {
                // the scroll bar, then the question of Settings Layout
                g = (GuiMcplusOptions) McplusOptionPages.misc(null);
                mc.displayGuiScreen(g);
                String bar = g.testBar();
                if (!bar.isEmpty()) padUiBad.add(bar);
                for (McplusOption o : g.options) {
                    if (o.label.equals("Settings Layout")) {
                        o.setSlider(mc, 0.0F);
                        o.sliderReleased(mc);
                    }
                }
                if (!(mc.currentScreen instanceof GuiYesNo) || !McplusOptions.panelMenus) padUiBad.add("Settings Layout changed without asking");
                wantShot = true;
                return true;
            }
            case 41:
                mc.currentScreen.actionPerformed(new GuiButton(1, 0, 0, ""));
                if (!McplusOptions.panelMenus || !(mc.currentScreen instanceof GuiMcplusOptions)) padUiBad.add("No changed the layout");
                for (McplusOption o : ((GuiMcplusOptions) mc.currentScreen).options) {
                    if (o.label.equals("Settings Layout")) {
                        o.setSlider(mc, 0.0F);
                        o.sliderReleased(mc);
                    }
                }
                mc.currentScreen.actionPerformed(new GuiButton(0, 0, 0, ""));
                if (McplusOptions.panelMenus || !(mc.currentScreen instanceof GuiMcplusOptions)) padUiBad.add("Yes did not change the layout");
                return true;
            case 42:
                wantShot = true;
                return true;
            case 43:
                McplusOptions.panelMenus = true;
                mc.displayGuiScreen(new GuiMcplusGameRules(null, McplusCheats.defaults()));
                return true;
            case 44:
                panelWant(at, "World");
                d[McplusController.RB] = true;
                return true;
            case 45:
                panelWant(at, "Beta");
                if (rules == null || rules.testPage() != 1) padUiBad.add("RB did not open the Beta rules");
                wantShot = true;
                return true;
            case 46:
            case 48:
            case 50: // the largest GUI scale, in both styles
                panelScale = step == 45 ? mc.gameSettings.guiScale : panelScale;
                mc.gameSettings.guiScale = 0;
                McplusOptions.menuPanorama = step != 45;
                mc.displayGuiScreen(step == 49 ? new GuiMcplusGameRules(null, McplusCheats.defaults()) : McplusOptionPages.misc(null));
                return true;
            case 47:
            case 49:
            case 51:
                wantShot = true;
                return true;
            case 52: // the world list opened with the mouse, then the pad picked up: its prompts are clear of the buttons
                mc.gameSettings.guiScale = panelScale;
                McplusOptions.menuPanorama = false;
                McplusController.testIdle(60000L);
                mc.displayGuiScreen(new GuiSelectWorld(null));
                return true;
            case 53:
                if (panelLow(mc) != mc.currentScreen.height - 8) padUiBad.add("the world list made room without a pad");
                d[McplusController.DOWN] = true;
                return true;
            case 54:
                if (panelLow(mc) > mc.currentScreen.height - McplusController.PROMPT_UP - 3) padUiBad.add("the world list's buttons are under the prompts");
                wantShot = true;
                return true;
            case 55:
                return false;
            default:
                d[McplusController.DOWN] = true;
                return true;
        }
    }

    /** Where the lowest button of the screen ends. */
    private static int panelLow(Minecraft mc) {
        int y = 0;
        for (Object o : mc.currentScreen.buttonList) {
            y = Math.max(y, ((GuiButton) o).yPosition + 20);
        }
        return y;
    }

    private static float panelX;
    private static int panelScale;

    private static void panelWant(String at, String want) {
        if (want.endsWith(": ") ? !at.startsWith(want) : !at.equals(want)) {
            padUiBad.add("chosen: " + at + ", not " + want);
        }
    }

    /** What is written on the button the pad has chosen. */
    private static String panelAt(Minecraft mc) {
        int[] r = McplusController.selected();
        if (r != null && mc.currentScreen != null) {
            for (Object o : mc.currentScreen.buttonList) {
                GuiButton b = (GuiButton) o;
                if (b.drawButton && b.mcplusHas(r[0] + r[2] / 2, r[1] + r[3] / 2)) {
                    return b.displayString;
                }
            }
        }
        return "nothing";
    }

    private static void mouseAt(Minecraft mc, int gx, int gy) {
        ScaledResolution sr = new ScaledResolution(mc.gameSettings, mc.displayWidth, mc.displayHeight);
        double f = sr.mcplusScale();
        McplusMouse.setPosition((int) (gx * f + f / 2), (int) (mc.displayHeight - gy * f - f / 2 - 1));
    }

    /** Opens each new screen, saves a screenshot of it, then quits. */
    private static int mcplusFloor(World w, int x, int z) {
        for (int y = 127; y > 0; y--) {
            int id = w.getBlockId(x, y, z);
            if (id != 0 && id != Block.waterStill.blockID && id != Block.waterMoving.blockID && id != Block.ice.blockID) {
                return y;
            }
        }
        return 0;
    }

    private static final String[] RP_NAMES = {"0-mcplus-test-old14.zip", "0-mcplus-test-old15.zip", "0-mcplus-test-modern.zip", "0-mcplus-test-native.zip"};

    private static void packTest(Minecraft mc) {
        int i = shotStep++;
        ResourcePackRepository repo = mc.getResourcePackRepository();
        File dir = repo.getDirResourcepacks();
        try {
            switch (i) {
                case 0: {
                    makeTestPacks(dir);
                    repo.updateRepositoryEntriesAll();
                    repo.setRepositoryEntries(); // start with none selected (the player's own packs stay saved)
                    mc.refreshResources();
                    mc.displayGuiScreen(new GuiMcplusResourcePacks(null));
                    return;
                }
                case 1: {
                    GuiMcplusResourcePacks g = (GuiMcplusResourcePacks) mc.currentScreen;
                    line("pack screen: " + g.describe());
                    // drag modern into Selected, then click old14 over (goes on top), then drag old14 below modern
                    g.testDrag(0, rpRow(g, 0, "0-mcplus-test-modern.zip"), g.testPanelX(1), g.testRowY(1, 0));
                    g.testDrag(0, rpRow(g, 0, "0-mcplus-test-old14.zip"), -1, -1);
                    g.testDrag(1, 0, g.testPanelX(1), g.testRowY(1, 1) + 10);
                    String d = g.describe();
                    boolean ok = d.endsWith("selected [0-mcplus-test-modern.zip][0-mcplus-test-old14.zip]");
                    line("pack screen after drag, click, reorder: " + d + (ok ? " PASS" : " FAIL"));
                    if (!ok) {
                        rpBad++;
                    }
                    line("shot: pack screen");
                    wantShot = true;
                    return;
                }
                case 2: {
                    mc.displayGuiScreen(null);
                    // bottom first
                    rpStack(mc, "0-mcplus-test-old14.zip", "0-mcplus-test-modern.zip");
                    rpCheck(mc, "planks from the 1.13+ pack over the old one", "textures/blocks/planks_oak.png", 0x0000FF);
                    rpCheck(mc, "apple from old gui/items.png", "textures/items/apple.png", 0xFF8000);
                    {
                        java.awt.image.BufferedImage v = javax.imageio.ImageIO.read(McplusAutoTest.class.getResourceAsStream("/assets/minecraft/textures/blocks/emerald_block.png"));
                        rpCheck(mc, "emerald block not taken from an old chest slot", "textures/blocks/emerald_block.png", v.getRGB(v.getWidth() / 2, v.getHeight() / 4) & 0xFFFFFF);
                    }
                    rpCheck(mc, "1.8+ 64x64 player skin cut to 64x32", "textures/entity/steve.png", 0x00FF00);
                    int[] zs = rpSize(mc, "textures/entity/steve.png");
                    rpExpect("player skin size " + zs[0] + "x" + zs[1], zs[0] == 64 && zs[1] == 32);
                    rpStack(mc, "0-mcplus-test-modern.zip", "0-mcplus-test-old14.zip");
                    rpCheck(mc, "planks from old terrain.png over the 1.13+ pack", "textures/blocks/planks_oak.png", 0xFF0000);
                    rpStack(mc, "0-mcplus-test-old15.zip");
                    rpCheck(mc, "stone from a 1.5 pack", "textures/blocks/stone.png", 0x00C000);
                    AnimationMetadataSection a = (AnimationMetadataSection) mc.getResourceManager().getResource(new ResourceLocation("textures/blocks/water_still.png")).getMetadata("animation");
                    rpExpect("1.5 water.txt animation as .mcmeta (" + (a == null ? "none" : a.getFrameCount() + " frames") + ")", a != null && a.getFrameCount() == 4);
                    rpStack(mc, "0-mcplus-test-native.zip");
                    rpCheck(mc, "planks from a 1.6 pack", "textures/blocks/planks_oak.png", 0xFFFF00);
                    a = (AnimationMetadataSection) mc.getResourceManager().getResource(new ResourceLocation("textures/blocks/water_still.png")).getMetadata("animation");
                    rpExpect("strip without .mcmeta animates", a != null);
                    {
                        // sound resource packs
                        java.util.List grass = mc.sndManager.mcplusEntries("step.grass");
                        boolean extra = false;
                        for (Object o : grass) {
                            extra |= ((SoundPoolEntry) o).getSoundName().equals("step/grass9.ogg");
                        }
                        rpExpect("sound a pack adds is played (step.grass has " + grass.size() + " files)", extra && grass.size() == 7);
                        java.util.List click = mc.sndManager.mcplusEntries("random.click");
                        rpExpect("sounds.json replaces a sound (" + click.size() + " files)", click.size() == 1 && ((SoundPoolEntry) click.get(0)).getSoundName().equals("dig/stone1.ogg"));
                        String got = "";
                        if (click.size() == 1) {
                            java.io.InputStream in = ((SoundPoolEntry) click.get(0)).getSoundUrl().openStream();
                            got = new String(org.apache.commons.io.IOUtils.toByteArray(in), "UTF-8");
                            in.close();
                        }
                        rpExpect("sound read from the pack's sounds/ folder", got.equals("MCPLUSTEST-STONE"));
                        line("  pack sounds: " + SoundManager.mcplusPackSounds + " files, " + SoundManager.mcplusPackEvents + " sounds.json events");
                    }
                    ResourcePackRepositoryEntry m = rpEntry(repo, "0-mcplus-test-modern.zip");
                    String desc = m.getTexturePackDescription();
                    rpExpect("1.13+ JSON description flattened (" + desc + ")", desc.replaceAll("\u00a7.", "").equals("Modern test pack"));
                    rpStack(mc, "0-mcplus-test-native.zip", "0-mcplus-test-old15.zip", "0-mcplus-test-old14.zip", "0-mcplus-test-modern.zip");
                    mc.thePlayer.sendChatMessage("/gamerule doDaylightCycle false");
                    mc.thePlayer.sendChatMessage("/time set 6000");
                    mc.thePlayer.sendChatMessage("/tp " + MathHelper.floor_double(mc.thePlayer.posX) + " 100 " + MathHelper.floor_double(mc.thePlayer.posZ));
                    return;
                }
                case 3: {
                    WorldServer ws = mc.getIntegratedServer().worldServerForDimension(0);
                    int px = MathHelper.floor_double(mc.thePlayer.posX);
                    int pz = MathHelper.floor_double(mc.thePlayer.posZ);
                    int[] ids = {Block.planks.blockID, Block.stone.blockID, Block.dirt.blockID, Block.waterStill.blockID, Block.cobblestone.blockID};
                    for (int k = 0; k < ids.length; k++) {
                        for (int dy = 0; dy < 3; dy++) {
                            ws.setBlock(px - 4 + k * 2, 98 + dy, pz + 5, ids[k], 0, 3);
                            ws.setBlock(px - 3 + k * 2, 98 + dy, pz + 5, ids[k], 0, 3);
                        }
                    }
                    mc.thePlayer.capabilities.isFlying = true;
                    mc.thePlayer.rotationYaw = 0.0F;
                    mc.thePlayer.rotationPitch = 10.0F;
                    return;
                }
                case 4: case 5:
                    return;
                case 6:
                    line("shot: blocks with four stacked packs");
                    wantShot = true;
                    return;
                default:
                    break;
            }
        } catch (Exception e) {
            e.printStackTrace();
            rpBad++;
            line("resource pack self-test error: " + e);
        }
        repo.setRepositoryEntries();
        mc.refreshResources();
        repo.updateRepositoryEntriesAll();
        for (Object o : repo.getRepositoryEntriesAll()) {
            ((ResourcePackRepositoryEntry) o).closeResourcePack();
        }
        for (String n : RP_NAMES) {
            new File(dir, n).delete();
        }
        repo.updateRepositoryEntriesAll();
        line("resource pack self-test: " + (rpBad == 0 ? "PASS" : "FAIL (" + rpBad + ")"));
        if (rpBad > 0) {
            fail("resource pack self-test");
        }
        shotStep = 0;
        next(8);
    }

    private static int rpRow(GuiMcplusResourcePacks g, int side, String name) {
        String d = g.describe();
        String part = side == 0 ? d.substring(0, d.indexOf(", selected")) : d.substring(d.indexOf(", selected"));
        int n = 0;
        for (String s : part.split("\\[")) {
            if (s.startsWith(name)) {
                return n - 1;
            }
            n++;
        }
        return -1;
    }

    private static ResourcePackRepositoryEntry rpEntry(ResourcePackRepository repo, String name) {
        for (Object o : repo.getRepositoryEntriesAll()) {
            if (((ResourcePackRepositoryEntry) o).getResourcePackName().equals(name)) {
                return (ResourcePackRepositoryEntry) o;
            }
        }
        throw new IllegalStateException("no pack " + name);
    }

    private static void rpStack(Minecraft mc, String... names) {
        ResourcePackRepository repo = mc.getResourcePackRepository();
        ResourcePackRepositoryEntry[] e = new ResourcePackRepositoryEntry[names.length];
        for (int k = 0; k < names.length; k++) {
            e[k] = rpEntry(repo, names[k]);
        }
        repo.setRepositoryEntries(e);
        mc.refreshResources();
    }

    private static void rpExpect(String what, boolean ok) {
        line("  " + what + ": " + (ok ? "PASS" : "FAIL"));
        if (!ok) {
            rpBad++;
        }
    }

    private static void rpCheck(Minecraft mc, String what, String path, int rgb) throws java.io.IOException {
        java.awt.image.BufferedImage im = javax.imageio.ImageIO.read(mc.getResourceManager().getResource(new ResourceLocation(path)).getInputStream());
        int got = im.getRGB(im.getWidth() / 2, im.getHeight() / 4) & 0xFFFFFF;
        rpExpect(what + " (" + Integer.toHexString(got) + ")", got == rgb);
    }

    private static int[] rpSize(Minecraft mc, String path) throws java.io.IOException {
        java.awt.image.BufferedImage im = javax.imageio.ImageIO.read(mc.getResourceManager().getResource(new ResourceLocation(path)).getInputStream());
        return new int[]{im.getWidth(), im.getHeight()};
    }

    private static java.awt.image.BufferedImage rpImage(int w, int h, int rgb) {
        java.awt.image.BufferedImage im = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                im.setRGB(x, y, 0xFF000000 | rgb);
            }
        }
        return im;
    }

    private static void rpPut(java.util.zip.ZipOutputStream z, String name, Object data) throws java.io.IOException {
        z.putNextEntry(new java.util.zip.ZipEntry(name));
        if (data instanceof String) {
            z.write(((String) data).getBytes("UTF-8"));
        } else {
            javax.imageio.ImageIO.write((java.awt.image.BufferedImage) data, "png", z);
        }
        z.closeEntry();
    }

    private static void makeTestPacks(File dir) throws java.io.IOException {
        dir.mkdirs();
        // before 1.5: terrain.png and gui/items.png sheets
        try (java.util.zip.ZipOutputStream z = new java.util.zip.ZipOutputStream(new java.io.FileOutputStream(new File(dir, RP_NAMES[0])))) {
            rpPut(z, "pack.txt", "Test pack from 1.4\nterrain.png style");
            java.awt.image.BufferedImage t = rpImage(256, 256, 0x808080);
            for (int y = 0; y < 16; y++) {
                for (int x = 0; x < 16; x++) {
                    t.setRGB(4 % 16 * 16 + x, 4 / 16 * 16 + y, 0xFFFF0000); // planks
                    t.setRGB(1 * 16 + x, y, 0xFFFFFFFF); // stone
                    t.setRGB(25 % 16 * 16 + x, 25 / 16 * 16 + y, 0xFF8B5A2B); // a brown chest top, where 1.4 has the emerald block
                }
            }
            rpPut(z, "terrain.png", t);
            java.awt.image.BufferedImage it = new java.awt.image.BufferedImage(256, 256, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < 16; y++) {
                for (int x = 0; x < 16; x++) {
                    if ((x - 8) * (x - 8) + (y - 8) * (y - 8) <= 49) {
                        it.setRGB(10 * 16 + x, y, 0xFFFF8000); // apple: round, see-through corners like the real one
                    }
                }
            }
            rpPut(z, "gui/items.png", it);
        }
        // 1.5: separate files under textures/, .txt animations
        try (java.util.zip.ZipOutputStream z = new java.util.zip.ZipOutputStream(new java.io.FileOutputStream(new File(dir, RP_NAMES[1])))) {
            rpPut(z, "pack.txt", "Test pack from 1.5");
            rpPut(z, "textures/blocks/stone.png", rpImage(16, 16, 0x00C000));
            java.awt.image.BufferedImage w = rpImage(16, 64, 0x2040C0);
            for (int f = 0; f < 4; f++) {
                for (int x = 0; x < 16; x++) {
                    w.setRGB(x, f * 16 + f * 3, 0xFF80C0FF);
                }
            }
            rpPut(z, "textures/blocks/water.png", w);
            rpPut(z, "textures/blocks/water.txt", "0*2,1,2,3");
        }
        // 1.13+: flattened names, JSON description, 64x64 mob skins
        try (java.util.zip.ZipOutputStream z = new java.util.zip.ZipOutputStream(new java.io.FileOutputStream(new File(dir, RP_NAMES[2])))) {
            rpPut(z, "pack.mcmeta", "{\"pack\":{\"pack_format\":15,\"description\":{\"text\":\"Modern \",\"color\":\"gold\",\"extra\":[{\"text\":\"test pack\"}]}}}");
            rpPut(z, "assets/minecraft/textures/block/oak_planks.png", rpImage(16, 16, 0x0000FF));
            rpPut(z, "assets/minecraft/textures/block/dirt.png", rpImage(16, 16, 0x603000));
            java.awt.image.BufferedImage zo = rpImage(64, 64, 0x00FF00);
            for (int y = 32; y < 64; y++) {
                for (int x = 0; x < 64; x++) {
                    zo.setRGB(x, y, 0xFFFF00FF);
                }
            }
            rpPut(z, "assets/minecraft/textures/entity/steve.png", zo);
        }
        // 1.6-1.12: as is, but a water strip with no .mcmeta
        try (java.util.zip.ZipOutputStream z = new java.util.zip.ZipOutputStream(new java.io.FileOutputStream(new File(dir, RP_NAMES[3])))) {
            rpPut(z, "pack.mcmeta", "{\"pack\":{\"pack_format\":1,\"description\":\"Test pack for 1.6\"}}");
            rpPut(z, "assets/minecraft/textures/blocks/planks_oak.png", rpImage(16, 16, 0xFFFF00));
            rpPut(z, "assets/minecraft/textures/blocks/water_still.png", rpImage(16, 32, 0x3060FF));
            rpPut(z, "assets/minecraft/textures/blocks/cobblestone.png", rpImage(16, 16, 0x404040));
            // 1.7-style sounds: sounds/ folder, an extra grass step, and sounds.json pointing the click at a stone sound
            rpPut(z, "assets/minecraft/sounds/step/grass9.ogg", "MCPLUSTEST-GRASS");
            rpPut(z, "assets/minecraft/sounds/dig/stone1.ogg", "MCPLUSTEST-STONE");
            rpPut(z, "assets/minecraft/sounds.json", "{\"random.click\":{\"category\":\"master\",\"replace\":true,\"sounds\":[\"dig/stone1\"]}}");
        }
    }

    private static WorldType autotestWorldType() {
        WorldType t = WorldType.parseWorldType(System.getProperty("mcplus.autotest.worldtype", "default"));
        return t != null ? t : WorldType.DEFAULT;
    }

    /** .worlds + diverse=1: which biomes the island has and how big each is. */
    private static void diverseCheck(WorldServer ws) {
        boolean beta = ws.getWorldInfo().getTerrainType().mcplusTerrain() == WorldType.MCPLUS_BETA;
        WorldChunkManager m = beta ? new McplusBetaChunkManager(ws.getSeed(), McplusDiverse.of(ws, 11)) : new WorldChunkManager(ws);
        int half = McplusWorldTypes.borderHalf(ws), step = Math.max(4, half / 64), n = 0;
        java.util.TreeMap<String, Integer> count = new java.util.TreeMap<String, Integer>();
        for (int x = -half + step / 2; x < half; x += step) {
            for (int z = -half + step / 2; z < half; z += step) {
                count.merge(m.getBiomeGenAt(x, z).biomeName, 1, Integer::sum);
                n++;
            }
        }
        boolean mushroom = count.containsKey("MushroomIsland");
        int sea = count.containsKey("Ocean") ? count.remove("Ocean") : 0; // the coast, and the ring round the mushroom island
        if (count.containsKey("MushroomIslandShore")) {
            sea += count.remove("MushroomIslandShore");
        }
        if (mushroom) {
            count.remove("MushroomIsland"); // an island by design: small
        }
        int lo = Integer.MAX_VALUE, hi = 0;
        for (int c : count.values()) {
            lo = Math.min(lo, c);
            hi = Math.max(hi, c);
        }
        double even = Math.max(1, n - sea) / (double) Math.max(1, count.size() + (mushroom ? 1 : 0));
        boolean noOcean = !count.containsKey("River") && !count.containsKey("Beach") && (beta || mushroom);
        int want = beta ? 7 : 12; // Beta's table comes out as 7 different 1.6.4 biomes
        line("diverse biomes: " + (count.size() >= want && noOcean && hi < even * 2.6 && lo > even * 0.3 ? "PASS" : "FAIL") + " (" + count.size() + " biomes, smallest " + (int) (lo / even * 100) + "% and largest "
            + (int) (hi / even * 100) + "% of an even share, no ocean/river/beach " + noOcean + ") " + count.keySet());
    }

    /** .worlds: Tiny's Nether is an island ringed by lava: land in the middle, none of it far out, lava in the ring. */
    private static void netherIslandCheck(WorldServer nether) {
        IChunkProvider g = nether.provider.createChunkGenerator();
        int half = McplusWorldTypes.borderHalf(nether), land = McplusWorldTypes.netherIslandLand(nether);
        int inLand = 0, outLand = 0, ringLava = 0, ringCells = 0, centreRock = 0;
        for (int cx = -(half >> 4); cx < half >> 4; cx++) {
            for (int cz = -(half >> 4); cz < half >> 4; cz++) {
                Chunk c = g.provideChunk(cx, cz);
                for (int x = 0; x < 16; x++) {
                    for (int z = 0; z < 16; z++) {
                        double bx = cx * 16 + x + 0.5, bz = cz * 16 + z + 0.5, d = Math.sqrt(bx * bx + bz * bz);
                        boolean rock = false;
                        for (int y = 33; y < 80 && !rock; y++) {
                            rock = c.getBlockID(x, y, z) == Block.netherrack.blockID;
                        }
                        if (d < land * 0.6 && rock) {
                            inLand++;
                        }
                        if (d > half - 6 && d < half - 2) {
                            ringCells++;
                            outLand += rock ? 1 : 0;
                            ringLava += c.getBlockID(x, 31, z) == Block.lavaStill.blockID ? 1 : 0;
                        }
                    }
                }
            }
        }
        Chunk mid = g.provideChunk(0, 0);
        StringBuilder col = new StringBuilder();
        for (int y = 0; y < 128; y += 4) {
            col.append(mid.getBlockID(8, y, 8) == 0 ? '.' : mid.getBlockID(8, y, 8) == Block.netherrack.blockID ? '#' : mid.getBlockID(8, y, 8) == Block.lavaStill.blockID ? '~' : '?');
        }
        line("  Nether middle column, every 4 blocks from y 0: " + col);
        boolean ok = inLand > 50 && outLand == 0 && ringLava > ringCells * 0.95;
        line("Nether island: " + (ok ? "PASS" : "FAIL") + " (land radius " + land + ", rock above the lava in the middle " + inLand + " columns, in the ring " + outLand + " of " + ringCells + ", lava at y 31 in "
            + ringLava * 100 / Math.max(1, ringCells) + "% of the ring)");
    }

    private static void strongBench(WorldServer ws) {
        java.util.Random r = new java.util.Random(7L);
        int half = McplusWorldTypes.borderHalf(ws), reach = 0, n = 200;
        long t0 = System.nanoTime();
        for (int i = 0; i < n; i++) {
            StructureStrongholdStart s = new StructureStrongholdStart(ws, r, r.nextInt(16) - 8, r.nextInt(16) - 8);
            if (!s.getComponents().isEmpty() && ((ComponentStrongholdStairs2)s.getComponents().get(0)).strongholdPortalRoom != null && (half == 0 || MapGenStronghold.mcplusReachable(s, half))) {
                reach++;
            }
        }
        line("strongbench: " + n + " strongholds in " + (System.nanoTime() - t0) / 1000000L + " ms, " + reach + " usable (half " + half + ")");
    }

    /** .worlds + genbench=1: how long fresh chunk generators take per chunk (terrain, caves, structures) in the Overworld and Nether. */
    private static void genBench(Minecraft mc) {
        for (int dim = 0; dim >= -1; dim--) {
            WorldServer ws = mc.getIntegratedServer().worldServerForDimension(dim);
            int half = McplusWorldTypes.borderHalf(ws);
            int c = half > 0 ? Math.min(half >> 4, 10) : 10;
            if (dim == 0) {
                strongBench(ws);
            }
            IChunkProvider warm = ws.provider.createChunkGenerator();
            for (int x = 60; x < 66; x++) {
                for (int z = 60; z < 66; z++) {
                    warm.provideChunk(x, z);
                }
            }
            IChunkProvider g = ws.provider.createChunkGenerator();
            long total = 0L, max = 0L;
            int maxX = 0, maxZ = 0, n = 0;
            for (int x = -c; x < c; x++) {
                for (int z = -c; z < c; z++) {
                    long t = System.nanoTime();
                    g.provideChunk(x, z);
                    t = System.nanoTime() - t;
                    total += t;
                    n++;
                    if (t > max) {
                        max = t;
                        maxX = x;
                        maxZ = z;
                    }
                }
            }
            line("genbench dim " + dim + ": " + n + " chunks, avg " + String.format("%.2f", total / 1.0E6 / n) + " ms, slowest " + String.format("%.1f", max / 1.0E6) + " ms at " + maxX + "," + maxZ);
        }
    }

    /** .worlds=1: a look over the spawn area (or .lookx/.lookz, .looky; low down: looking level), then for island worlds the edge and a push against the wall. */
    private static void worldShots(Minecraft mc) {
        int i = shotStep++;
        EntityClientPlayerMP p = mc.thePlayer;
        int half = McplusWorldTypes.borderHalf(mc.theWorld);
        int sx = Integer.getInteger("mcplus.autotest.lookx", mc.theWorld.getWorldInfo().getSpawnX());
        int sz = Integer.getInteger("mcplus.autotest.lookz", mc.theWorld.getWorldInfo().getSpawnZ());
        p.capabilities.isFlying = true;
        switch (i) {
            case 0: {
                WorldServer ws = mc.getIntegratedServer().worldServerForDimension(0);
                line("world type " + ws.getWorldInfo().getTerrainType().getWorldTypeName() + ", generator " + ws.provider.createChunkGenerator().makeString() + ", spawn " + sx + "," + sz
                    + " biome " + ws.getBiomeGenForCoords(sx, sz).biomeName + ", border half " + half);
                if (ws.getWorldInfo().getTerrainType().mcplusModernOld()) {
                    try {
                        line("map: " + McplusModernOldProvider.mcplusMap(ws, new java.io.File(mc.mcDataDir, "screenshots/modernmap-" + ws.getWorldInfo().getTerrainType().getWorldTypeName() + ".png")));
                    } catch (Exception e) {
                        line("map FAIL " + e);
                    }
                }
                if (half > 0) {
                    WorldServer nether = mc.getIntegratedServer().worldServerForDimension(-1);
                    line("stronghold inside the wall: " + MapGenStronghold.mcplusCheck(mc.getIntegratedServer().worldServerForDimension(0)));
                    long mcplusT = System.nanoTime();
                    line("Nether fortress inside the wall: " + MapGenNetherBridge.mcplusCheck(nether) + " [" + (System.nanoTime() - mcplusT) / 1000000L + " ms to plan]");
                    if (flag("mcplus.autotest.diverse")) {
                        diverseCheck(mc.getIntegratedServer().worldServerForDimension(0));
                    }
                    IChunkProvider overworld = mc.getIntegratedServer().worldServerForDimension(0).theChunkProviderServer.mcplusGenerator();
                    mcplusT = System.nanoTime();
                    String mcplusV = (overworld instanceof ChunkProviderGenerate ? ((ChunkProviderGenerate)overworld).mcplusVillageCheck()
                        : overworld instanceof McplusBetaChunkProvider ? ((McplusBetaChunkProvider)overworld).mcplusVillageCheck() : "not checked for " + overworld.makeString());
                    line("village inside the wall: " + mcplusV + " [" + (System.nanoTime() - mcplusT) / 1000000L + " ms]");
                    if (McplusWorldTypes.netherIsland(nether)) {
                        netherIslandCheck(nether);
                    }
                    line("Nether fortress shapes: " + MapGenNetherBridge.mcplusFit(nether));
                }
                line("chunk loading so far: " + ChunkProviderServer.mcplusLoadCount + " loaded, " + ChunkProviderServer.mcplusGenCount + " generated, generating " + ChunkProviderServer.mcplusGenNs / 1000000L
                    + " ms, loading in all " + ChunkProviderServer.mcplusLoadNs / 1000000L + " ms");
                if (flag("mcplus.autotest.genbench")) {
                    genBench(mc);
                }
                p.sendChatMessage("/gamerule doDaylightCycle false");
                p.sendChatMessage("/time set 6000");
                p.sendChatMessage("/locate monolith"); // shows in the picture
                p.sendChatMessage("/tp " + sx + " " + Integer.getInteger("mcplus.autotest.looky", 110) + " " + sz);
                return;
            }
            case 1:
                p.rotationPitch = Integer.getInteger("mcplus.autotest.looky", 110) < 100 ? 0.0F : 35.0F;
                p.rotationYaw = 0.0F;
                return;
            case 2:
                line("shot: spawn area");
                wantShot = true;
                return;
            case 3:
                p.rotationYaw = 180.0F;
                return;
            case 4:
                line("shot: spawn area, other way");
                wantShot = true;
                return;
            default:
                break;
        }
        if (half > 0) {
            switch (i) {
                case 5:
                    p.sendChatMessage("/tp " + (half - 90) + " 150 0");
                    return;
                case 6:
                    p.rotationYaw = -90.0F; // facing +x, towards the edge
                    p.rotationPitch = 35.0F;
                    return;
                case 7: case 8: case 9:
                    return; // let the chunks load
                case 10:
                    line("shot: island edge");
                    wantShot = true;
                    return;
                case 11:
                    p.sendChatMessage("/tp " + (half - 3) + " 100 0");
                    return;
                case 12: case 13: case 14:
                    p.motionX = 2.0; // push hard against the wall
                    return;
                case 15: {
                    boolean ok = p.boundingBox.maxX <= half + 1.0E-6;
                    WorldServer ws = mc.getIntegratedServer().worldServerForDimension(0);
                    String ocean = ws.getBiomeGenForCoords(half + 40, 0).biomeName;
                    line("edge wall: x " + String.format("%.3f", p.posX) + " (edge " + half + ") " + (ok ? "held" : "CROSSED")
                        + ", biome outside " + ocean + ", sea floor outside at y " + mcplusFloor(ws, half + 64, 0) + " and " + mcplusFloor(ws, half + 200, 300));
                    if (!ok) {
                        fail("island wall crossed");
                    }
                    break;
                }
                case 16: {
                    int[] v = MapGenVillage.mcplusCheckedAt;
                    if (v != null) {
                        p.sendChatMessage("/tp " + (v[0] * 16 + 8) + " 120 " + (v[1] * 16 + 8));
                    }
                    return;
                }
                case 17:
                    return; // let the village generate
                case 18: {
                    int[] v = MapGenVillage.mcplusCheckedAt;
                    int planks = 0, cobble = 0, doors = 0, beds = 0;
                    for (int x = v[0] * 16 - 40; v != null && x < v[0] * 16 + 56; x++) {
                        for (int z = v[1] * 16 - 40; z < v[1] * 16 + 56; z++) {
                            for (int y = 50; y < 100; y++) {
                                int id = mc.theWorld.getBlockId(x, y, z);
                                planks += id == Block.planks.blockID || id == Block.sandStone.blockID ? 1 : 0; // desert villages are sandstone
                                cobble += id == Block.cobblestone.blockID ? 1 : 0;
                                doors += id == Block.doorWood.blockID ? 1 : 0;
                            }
                        }
                    }
                    boolean built = planks + cobble > 30 && doors > 2;
                    line("village built where the check says: " + (built ? "PASS" : "FAIL") + " (planks " + planks + ", cobblestone " + cobble + ", door halves " + doors + ")");
                    if (!built) {
                        fail("village not built");
                    }
                    wantShot = true;
                    return;
                }
                default:
                    break;
            }
            if (i < 19) {
                return;
            }
        }
        line("chunk loading at the end: " + ChunkProviderServer.mcplusLoadCount + " loaded, " + ChunkProviderServer.mcplusGenCount + " generated, generating " + ChunkProviderServer.mcplusGenNs / 1000000L
            + " ms, loading in all " + ChunkProviderServer.mcplusLoadNs / 1000000L + " ms");
        line("world type screenshots saved");
        shotStep = 0;
        next(8);
    }

    /**
     * Boot splash self-test (.splash=1): screenshots of each stage and of the menu fading in, at the window's size,
     * then 1600x600 and 900x1000. Also prints the console panorama order. Returns true while still running.
     */
    private static boolean splashTest(Minecraft mc) throws Exception {
        long now = System.nanoTime();
        if (splashStep == 0) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 15; i++) {
                sb.append(GuiMainMenu.mcplusNextPano());
            }
            line("panorama order (5 pictures, 15 menus): " + sb);
            splashStep = 1;
        }
        boolean inSplash = mc.currentScreen instanceof GuiMcplusSplash;
        if (splashT0 == 0L) {
            if (!inSplash) {
                if (mc.currentScreen instanceof GuiMainMenu) {
                    mc.displayGuiScreen(new GuiMcplusSplash()); // it finished before the test looked: show it again
                }
                return true;
            }
            splashT0 = now;
            splashMenu = false;
        }
        double t = (now - splashT0) / 1.0E9;
        double[] at = {0.2, 1.0, 2.0, 2.95};
        if (inSplash) {
            if (splashStep - 1 < at.length && t >= at[splashStep - 1]) {
                wantShot = true;
                line("shot: splash at " + at[splashStep - 1] + " s (" + mc.displayWidth + "x" + mc.displayHeight + ")");
                splashStep++;
            }
            return true;
        }
        if (!(mc.currentScreen instanceof GuiMainMenu)) {
            return true;
        }
        if (!splashMenu) {
            splashMenu = true;
            splashT0 = now;
            splashStep = 100;
            return true;
        }
        if (splashStep == 100 && t >= 0.2) {
            wantShot = true;
            line("shot: menu fading in from white");
            splashStep = 101;
        } else if (splashStep == 101 && t >= 1.5) {
            wantShot = true;
            line("shot: menu (" + mc.displayWidth + "x" + mc.displayHeight + "), music playing: " + mc.sndManager.mcplusMusicPlaying() + " (music volume " + mc.gameSettings.musicVolume + ")");
            splashStep = 102;
        } else if (splashStep == 102 && t >= 2.0) {
            int[][] sizes = {{1600, 600}, {900, 1000}};
            if (splashSize >= sizes.length) {
                return false; // done: carry on with the normal self-test
            }
            org.lwjgl.opengl.Display.setDisplayMode(new org.lwjgl.opengl.DisplayMode(sizes[splashSize][0], sizes[splashSize][1]));
            mc.resize(sizes[splashSize][0], sizes[splashSize][1]);
            splashSize++;
            splashT0 = 0L;
            splashStep = 1;
            mc.displayGuiScreen(new GuiMcplusSplash());
        }
        return true;
    }

    private static void shots(Minecraft mc) {
        if (wantShot || ++shotWait < 25) {
            return;
        }
        shotWait = 0;
        if (WORLDS) {
            worldShots(mc);
            return;
        }
        if (RP) {
            packTest(mc);
            return;
        }
        if (SCREENS) {
            // the title, pause, options and host screens, and the half-faded hotbar with a worn tool
            int i = shotStep++;
            GuiScreen[] screens = {new GuiMainMenu(), new GuiIngameMenu(), new GuiOptions(null, mc.gameSettings),
                new GuiVideoSettings(null, mc.gameSettings), new GuiShareToLan(null), new ScreenChatOptions(null, mc.gameSettings), GuiOptions.searching("fog"), McplusOptionPages.display(null),
                GuiMcplusCommands.open(null), new GuiAchievements(mc.statFileWriter), McplusSounds.page(null), McplusOptionPages.effects(null), McplusOptionPages.graphics(null), McplusOptionPages.performance(null), McplusOptionPages.misc(null), new GuiSelectWorld(null),
                new GuiMcplusEditWorld(null, "mcplus-autotest"), new GuiCreateWorld(null), McplusOptionPages.shaders(null), McplusOptionPages.shaderSettings(null, McplusShaderPack.BUILT_IN, 1)};
            if (VERTICAL) {
                McplusOptions.verticalMenus = true;
            }
            if (i < screens.length * 2) {
                if (i % 2 == 0) {
                    mc.displayGuiScreen(screens[i / 2]);
                    if (McplusOptions.panelMenus) {
                        McplusMouse.setPosition(mc.displayWidth * 2 / 5, mc.displayHeight * 5 / 8); // over a setting: its help shows
                    }
                } else {
                    if (mc.currentScreen instanceof GuiCreateWorld) {
                        ((GuiCreateWorld) mc.currentScreen).mcplusTestMoreOptions();
                    }
                    wantShot = true;
                }
                return;
            }
            if (i == screens.length * 2) {
                mc.displayGuiScreen(null);
                ItemStack pick = new ItemStack(Item.pickaxeDiamond);
                pick.setItemDamage(900);
                mc.thePlayer.inventory.mainInventory[0] = pick;
                mc.thePlayer.inventory.mainInventory[1] = new ItemStack(Block.dirt, 37);
                mc.playerController.sendSlotPacket(pick, 36);
                mc.playerController.sendSlotPacket(mc.thePlayer.inventory.mainInventory[1], 37);
                menusFade = McplusOptions.hotbarFade;
                McplusOptions.hotbarFade = true;
                menusAt = System.currentTimeMillis();
                return;
            }
            if (i == screens.length * 2 + 1) {
                if (System.currentTimeMillis() - menusAt < 300L) {
                    shotStep--;
                } else {
                    ItemStack held = mc.thePlayer.inventory.mainInventory[0];
                    line("hotbar slot 1: " + held + " damaged=" + (held != null && held.isItemDamaged()));
                    wantShot = true; // still fully shown
                }
                return;
            }
            if (i == screens.length * 2 + 2) {
                if (System.currentTimeMillis() - menusAt < 8000L) {
                    shotStep--;
                } else {
                    wantShot = true;
                }
                return;
            }
            if (i == screens.length * 2 + 3) {
                mc.displayGuiScreen(new GuiContainerCreative(mc.thePlayer)); // the worn tool in a menu too
                return;
            }
            if (i == screens.length * 2 + 4) {
                wantShot = true;
                return;
            }
            if (i == screens.length * 2 + 5) {
                // host the world (without the online address), then stop hosting as the pause menu does
                mc.displayGuiScreen(null);
                hostE4mc = mcplus.e4mc.E4mc.config.enabled;
                mcplus.e4mc.E4mc.config.enabled = false;
                String port = mc.getIntegratedServer().shareToLAN(EnumGameType.SURVIVAL, false);
                line("hosted on port " + port + ", public=" + mc.getIntegratedServer().getPublic());
                return;
            }
            if (i == screens.length * 2 + 6) {
                mc.displayGuiScreen(new GuiIngameMenu());
                return;
            }
            if (i == screens.length * 2 + 7) {
                for (Object o : mc.currentScreen.buttonList) {
                    GuiButton b = (GuiButton) o;
                    if (b.id == 7) {
                        mc.currentScreen.actionPerformed(b); // Host World while hosted: the question
                    }
                }
                return;
            }
            if (i == screens.length * 2 + 8) {
                wantShot = true;
                return;
            }
            if (i == screens.length * 2 + 9) {
                if (mc.currentScreen instanceof GuiYesNo) {
                    mc.currentScreen.actionPerformed((GuiButton) mc.currentScreen.buttonList.get(0)); // Stop Hosting
                }
                menusAt = System.currentTimeMillis();
                return;
            }
            if (i == screens.length * 2 + 10) {
                if (System.currentTimeMillis() - menusAt < 500L) {
                    shotStep--;
                    return;
                }
                mcplus.e4mc.E4mc.config.enabled = hostE4mc;
                line("stop hosting: " + (!mc.getIntegratedServer().getPublic() ? "PASS" : "FAIL (still public)"));
            }
            mc.displayGuiScreen(null);
            McplusOptions.hotbarFade = menusFade;
            line("screen screenshots saved");
            shotStep = 0;
            next(8);
            return;
        }
        if (MENUS) {
            // the console creative and crafting menus as a pad user sees them
            int i = shotStep++;
            McplusController.fake = true;
            McplusController.touch();
            if (i == 4) {
                mc.displayGuiScreen(new GuiMainMenu());
                return;
            }
            if (i == 5) {
                wantShot = true;
                return;
            }
            if (i == 6) {
                menusHostStage = 0;
                mc.displayGuiScreen(new GuiMcplusPlayers());
                return;
            }
            if (i == 7 || i == 9) {
                wantShot = true;
                return;
            }
            if (i == 8 && menusHostStage < 2) {
                // Host Options first: open it, then a screenshot, then on to the player's own menu
                if (menusHostStage++ == 0) {
                    mc.displayGuiScreen(new GuiMcplusHostOptions(mc.currentScreen));
                } else {
                    wantShot = true;
                }
                shotStep--;
                return;
            }
            if (i == 8) {
                mc.displayGuiScreen(new GuiMcplusPlayerActions(new GuiMcplusPlayers(), mc.thePlayer.getCommandSenderName()));
                return;
            }
            if (i == 10) {
                menusMode = mc.playerController.isInCreativeMode();
                GuiScreen g = mc.currentScreen;
                if (g instanceof GuiMcplusPlayerActions) {
                    ((McplusStepSlider) g.buttonList.get(0)).select(McplusModeSlider.place(menusMode ? 0 : 1)); // survival or creative
                    mc.thePlayer.sendChatMessage("/op McplusFriend"); // admins: /op exists in hosted worlds
                } else {
                    line("players menu self-test: FAIL (actions screen did not open: " + g + ")");
                }
                return;
            }
            if (i == 11) {
                boolean now = mc.playerController.isInCreativeMode();
                line("players menu self-test: " + (now != menusMode ? "PASS" : "FAIL (game mode did not change)"));
                net.minecraft.server.MinecraftServer srv = net.minecraft.server.MinecraftServer.getServer();
                boolean op = srv.getConfigurationManager().getOps().contains("mcplusfriend");
                boolean told = GuiMcplusPlayers.admin("McplusFriend") && McplusRoles.known() && McplusRoles.admin("McplusFriend");
                boolean tele = srv.getCommandManager().getCommands().containsKey("teleport");
                line("admin self-test: " + (op && told && tele ? "PASS" : "FAIL (op " + op + ", roles sent " + told + ", /teleport " + tele + ")"));
                mc.thePlayer.sendChatMessage("/deop McplusFriend");
                mc.thePlayer.sendChatMessage("/gamemode " + (menusMode ? 1 : 0));
                return;
            }
            if (i == 12) {
                McplusController.fake = false;
                mc.displayGuiScreen(null);
                menusFade = McplusOptions.hotbarFade;
                McplusOptions.hotbarFade = true;
                menusAt = System.currentTimeMillis();
                return;
            }
            if (i == 13) {
                if (System.currentTimeMillis() - menusAt < 6000L) {
                    shotStep--; // wait for the hotbar to fade
                } else {
                    wantShot = true;
                }
                return;
            }
            if (i >= 14) {
                McplusOptions.hotbarFade = menusFade;
                mc.displayGuiScreen(null);
                line("menu screenshots saved");
                shotStep = 0;
                next(8);
                return;
            }
            if (i % 2 == 0) {
                mc.displayGuiScreen(i == 0 ? new GuiMcplusCreative(mc.thePlayer) : new GuiMcplusCrafting(mc.thePlayer, false, 0, 0, 0));
            } else {
                wantShot = true;
            }
            return;
        }
        if (INVSKY) {
            // the sky behind the inventory while the pointer moves (reported: it goes dark)
            int i = shotStep++ - 1;
            if (i < 0) {
                mc.thePlayer.sendChatMessage("/gamerule doDaylightCycle false");
                mc.thePlayer.sendChatMessage("/time set 6000");
                mc.thePlayer.sendChatMessage("/weather clear");
                mc.thePlayer.sendChatMessage("/tp " + MathHelper.floor_double(mc.thePlayer.posX) + " 140 " + MathHelper.floor_double(mc.thePlayer.posZ));
                return;
            }
            mc.thePlayer.capabilities.isFlying = true;
            mc.thePlayer.rotationPitch = -15.0F;
            String[] what = {"no inventory", "pointer centre", "pointer top", "pointer bottom", "pointer left", "pointer right", "console crafting, pointer off items", "console crafting, item tooltip", "console crafting closed"};
            int[][] at = {{1, 1}, {1, 1}, {1, 0}, {1, 2}, {0, 1}, {2, 1}, {0, 0}, {1, 1}, {1, 1}};
            if (i >= 2 * what.length) {
                mc.displayGuiScreen(null);
                line("inventory sky screenshots saved");
                shotStep = 0;
                next(8);
                return;
            }
            int k = i / 2;
            if (i % 2 == 0) {
                if (k == 0 || k == 8) {
                    mc.displayGuiScreen(null);
                } else if (k == 6) {
                    mc.displayGuiScreen(new GuiMcplusCrafting(mc.thePlayer, false, 0, 0, 0));
                    McplusMouse.setPosition(5, 5);
                    return;
                } else if (k == 7) {
                    ScaledResolution sr = new ScaledResolution(mc.gameSettings, mc.displayWidth, mc.displayHeight);
                    int[] g = ((GuiMcplusCrafting) mc.currentScreen).firstItemAt();
                    McplusMouse.setPosition(g[0] * mc.displayWidth / sr.getScaledWidth(), mc.displayHeight - 1 - g[1] * mc.displayHeight / sr.getScaledHeight());
                    return;
                } else if (!(mc.currentScreen instanceof GuiInventory)) {
                    mc.displayGuiScreen(new GuiInventory(mc.thePlayer, true)); // survival-style, with the sort buttons
                }
                McplusMouse.setPosition(mc.displayWidth * (1 + 4 * at[k][0]) / 10, mc.displayHeight * (1 + 4 * at[k][1]) / 10);
            } else {
                java.nio.ByteBuffer px = org.lwjgl.BufferUtils.createByteBuffer(4);
                org.lwjgl.opengl.GL11.glReadPixels(mc.displayWidth / 2, mc.displayHeight - 20, 1, 1, org.lwjgl.opengl.GL11.GL_RGBA, org.lwjgl.opengl.GL11.GL_UNSIGNED_BYTE, px);
                line(String.format(Locale.ROOT, "inventory sky, %s: sky pixel %d %d %d", what[k], px.get(0) & 255, px.get(1) & 255, px.get(2) & 255));
                wantShot = true;
            }
            return;
        }
        if (SUNSET) {
            // clouds against the sunset, with and without the inventory open, both ways
            int i = shotStep++ - 1;
            if (i < 0) {
                mc.thePlayer.capabilities.isFlying = true;
                mc.thePlayer.sendChatMessage("/gamerule doDaylightCycle false");
                // .sunsethigh=true: high above the land at a deeper sunset, for the fog at the edge of the world
                mc.thePlayer.sendChatMessage("/time set " + Integer.getInteger("mcplus.autotest.sunsettime", SUNSET_HIGH ? 12700 : 12200));
                if (SUNSET_HIGH) {
                    McplusController.fake = true; // the in-game button prompts show in these shots
                    mc.thePlayer.sendChatMessage("/give " + mc.thePlayer.getCommandSenderName() + " 1 64");
                }
                int tx = MathHelper.floor_double(mc.thePlayer.posX), tz = MathHelper.floor_double(mc.thePlayer.posZ);
                if (Boolean.getBoolean("mcplus.autotest.sunsetocean")) {
                    // the middle of the nearest ocean, for a view across water to far land
                    ChunkPosition o = MinecraftServer.getServer().worldServers[0].getWorldChunkManager().findBiomePosition(tx, tz, 4000,
                        java.util.Arrays.asList(BiomeGenBase.ocean), new java.util.Random(1L));
                    line("ocean for the horizon shots: " + (o == null ? "none found" : o.x + " " + o.z));
                    if (o != null) {
                        tx = o.x;
                        tz = o.z;
                    }
                }
                mc.thePlayer.sendChatMessage("/tp " + tx + (SUNSET_HIGH ? " " + Integer.getInteger("mcplus.autotest.sunsety", 170) + " " : " 110 ") + tz);
                return;
            }
            if (i == 0 && elapsed() < Integer.getInteger("mcplus.autotest.sunsetwait", 0)) {
                shotStep--; // let far terrain load first
                if (shotWait == 0 && (elapsed() / 1000L) % 5L == 0L) {
                    line("loaded land reaches " + (int) mc.renderGlobal.mcplusLoadedEdge(mc.thePlayer.posX, mc.thePlayer.posZ) + " blocks");
                }
                mc.thePlayer.capabilities.isFlying = true;
                mc.thePlayer.motionY = 0.0;
                return;
            }
            if (i >= 8) {
                mc.displayGuiScreen(null);
                line("sunset screenshots saved, loaded land reaches " + (int) mc.renderGlobal.mcplusLoadedEdge(mc.thePlayer.posX, mc.thePlayer.posZ) + " blocks");
                shotStep = 0;
                next(8);
                return;
            }
            mc.thePlayer.rotationYaw = (i < 4 ? 90.0F : 270.0F) + Integer.getInteger("mcplus.autotest.sunsetyaw", 0); // yaw offset: the horizon beside the sun
            mc.thePlayer.renderYawOffset = mc.thePlayer.prevRenderYawOffset = mc.thePlayer.rotationYawHead = mc.thePlayer.prevRotationYawHead = mc.thePlayer.rotationYaw; // paperdoll head straight
            mc.thePlayer.rotationPitch = Integer.getInteger("mcplus.autotest.sunsetpitch", SUNSET_HIGH ? 12 : -8);
            if (SUNSET_HIGH) {
                McplusController.markUsed();
            }
            if (i % 4 == 0) {
                mc.displayGuiScreen(null);
            } else if (i % 4 == 2) {
                mc.displayGuiScreen(new GuiInventory(mc.thePlayer));
            } else {
                wantShot = true;
            }
            return;
        }
        if (OPTSHOTS) {
            GuiScreen video = new GuiVideoSettings(null, mc.gameSettings);
            GuiScreen[] pages = {new GuiOptions(null, mc.gameSettings), video, McplusOptionPages.display(video), McplusOptionPages.graphics(video), McplusOptionPages.effects(video), McplusOptionPages.performance(video)};
            int i = shotStep / 2;
            if (i >= pages.length) {
                mc.displayGuiScreen(null);
                line("option screenshots saved");
                shotStep = 0;
                next(8);
            } else if (shotStep++ % 2 == 0) {
                long t0 = System.nanoTime();
                mc.displayGuiScreen(pages[i]);
                line("opened " + pages[i].getClass().getSimpleName() + " " + (System.nanoTime() - t0) / 1000000L + " ms");
            } else {
                mouseAt(mc, mc.currentScreen.width / 2 - 100, 32 + 24 * 2 + 10); // hover a button for its tooltip
                wantShot = true;
            }
            return;
        }
        switch (shotStep++) {
            case 0:
                mc.displayGuiScreen(new GuiControls(new GuiOptions(null, mc.gameSettings), mc.gameSettings));
                break;
            case 1:
                wantShot = true;
                break;
            case 2:
                type(mc.currentScreen, "hot");
                break;
            case 3:
                wantShot = true;
                break;
            case 4:
                mc.displayGuiScreen(new GuiChat("/g"));
                break;
            case 5:
                wantShot = true;
                break;
            case 6:
                mc.displayGuiScreen(new GuiChat("/give "));
                break;
            case 7:
                wantShot = true;
                break;
            case 8:
                mc.ingameGUI.getChatGUI().printChatMessage("Your world is online at Â§acloudflared://quiet-river-maple.trycloudflare.comÂ§f (copied to clipboard).");
                mc.ingameGUI.getChatGUI().printChatMessage("Download: https://example.com/pack.zip");
                mc.displayGuiScreen(new GuiChat(""));
                break;
            case 9: {
                // hover the address in the second-to-last chat line
                GuiScreen s = mc.currentScreen;
                mouseAt(mc, 150, s.height - 48 + 8);
                wantShot = true;
                break;
            }
            case 10: {
                InventoryBasic chest = new InventoryBasic("Chest", false, 27);
                Random r = new Random(3);
                int[] ids = {1, 3, 4, 5, 17, 263, 264, 265, 280, 296, 331, 351};
                for (int i = 0; i < 18; i++) {
                    chest.setInventorySlotContents(r.nextInt(27), new ItemStack(ids[r.nextInt(ids.length)], 1 + r.nextInt(64), 0));
                }
                for (int i = 9; i < 30; i += 2) {
                    mc.thePlayer.inventory.mainInventory[i] = new ItemStack(ids[r.nextInt(ids.length)], 1 + r.nextInt(64), 0);
                }
                mc.thePlayer.rotationPitch = -25.0F; // some sky behind the screen
                mc.displayGuiScreen(new GuiChest(mc.thePlayer.inventory, chest));
                break;
            }
            case 11: {
                GuiContainer g = (GuiContainer) mc.currentScreen;
                mouseAt(mc, g.guiLeft + g.xSize + 11, g.guiTop + 17 + 18 + 8);
                wantShot = true;
                break;
            }
            case 12: {
                GuiContainer g = (GuiContainer) mc.currentScreen;
                mouseAt(mc, g.guiLeft + g.xSize + 11, g.guiTop + 84 + 8);
                wantShot = true;
                break;
            }
            default:
                for (int i = 0; i < 36; i++) {
                    mc.thePlayer.inventory.mainInventory[i] = null;
                }
                mc.displayGuiScreen(null);
                line("screenshots saved");
                next(8);
                break;
        }
    }

    /** Integrated server thread, once per server tick. */
    /** How far the client shows resting mobs and items from where the server has them. */
    private static void positionCheck(Minecraft mc) {
        WorldServer ws = MinecraftServer.getServer().worldServers[0];
        double sumMob = 0;
        double maxMob = 0;
        int nMob = 0;
        double sumItem = 0;
        double maxItem = 0;
        int nItem = 0;
        for (Object o : mc.theWorld.loadedEntityList) {
            Entity c = (Entity) o;
            if (c == mc.thePlayer) {
                continue;
            }
            Entity s = ws.getEntityByID(c.entityId);
            if (s == null || s.motionX * s.motionX + s.motionZ * s.motionZ > 1.0E-6 || !s.onGround) {
                continue; // only things standing still
            }
            double d = Math.sqrt((c.posX - s.posX) * (c.posX - s.posX) + (c.posY - s.posY) * (c.posY - s.posY) + (c.posZ - s.posZ) * (c.posZ - s.posZ));
            if (c instanceof EntityItem || c instanceof EntityXPOrb) {
                sumItem += d;
                maxItem = Math.max(maxItem, d);
                nItem++;
            } else if (c instanceof EntityLivingBase) {
                sumMob += d;
                maxMob = Math.max(maxMob, d);
                nMob++;
            }
        }
        line(String.format(Locale.ROOT, "client vs server position (exact positions %s): resting mobs avg %.4f max %.4f blocks (%d), items avg %.4f max %.4f (%d)",
            NetClientHandler.MCPLUS_EXACT ? "on" : "off", sumMob / Math.max(1, nMob), maxMob, nMob, sumItem / Math.max(1, nItem), maxItem, nItem));
    }

    private static volatile boolean syncChecksDone;

    /** Server thread: chunk packets survive a network round trip, entity boxes survive save/load. */
    private static void syncChecks(WorldServer world, EntityPlayerMP player) {
        syncChecksDone = true;
        try {
            int cx = MathHelper.floor_double(player.posX) >> 4;
            int cz = MathHelper.floor_double(player.posZ) >> 4;
            List<Chunk> chunks = new ArrayList<Chunk>();
            for (int i = 0; i < 3; i++) {
                chunks.add(world.getChunkFromChunkCoords(cx + i, cz));
            }
            Packet56MapChunks p56 = new Packet56MapChunks(chunks);
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            p56.writePacketData(new java.io.DataOutputStream(bo));
            Packet56MapChunks r56 = new Packet56MapChunks();
            r56.readPacketData(new DataInputStream(new java.io.ByteArrayInputStream(bo.toByteArray())));
            boolean ok56 = r56.getNumberOfChunkInPacket() == 3;
            for (int i = 0; ok56 && i < 3; i++) {
                ok56 = java.util.Arrays.equals(p56.getChunkCompressedData(i), r56.getChunkCompressedData(i));
            }
            Packet51MapChunk p51 = new Packet51MapChunk(chunks.get(0), true, 65535);
            bo = new java.io.ByteArrayOutputStream();
            p51.writePacketData(new java.io.DataOutputStream(bo));
            Packet51MapChunk r51 = new Packet51MapChunk();
            r51.readPacketData(new DataInputStream(new java.io.ByteArrayInputStream(bo.toByteArray())));
            // the reader sizes its array for the worst case (vanilla), so compare what was sent
            byte[] s51 = p51.getCompressedChunkData();
            byte[] g51 = r51.getCompressedChunkData();
            boolean ok51 = g51.length >= s51.length && java.util.Arrays.equals(s51, java.util.Arrays.copyOf(g51, s51.length));
            boolean ok = ok56 && ok51;
            line("chunk packets over network (lazy compression): " + (ok ? "PASS" : "FAIL (56 " + ok56 + ", 51 " + ok51 + ")") + ", " + bo.size() + " bytes for one chunk");

            int boxOk = 0;
            int boxVanilla = 0;
            Random r = new Random(3);
            for (int i = 0; i < 200; i++) {
                EntityZombie z = new EntityZombie(world);
                z.setPosition(player.posX + r.nextDouble() * 1000.0, 300.0 + r.nextDouble(), player.posZ + r.nextDouble() * 1000.0);
                for (int k = 0; k < 20; k++) {
                    z.moveEntity(r.nextDouble() * 0.6 - 0.3, r.nextDouble() * 0.2 - 0.1, r.nextDouble() * 0.6 - 0.3); // moving makes the box drift from the position
                }
                NBTTagCompound tag = new NBTTagCompound();
                z.writeToNBT(tag);
                EntityZombie z2 = new EntityZombie(world);
                z2.readFromNBT(tag);
                AxisAlignedBB a = z.boundingBox;
                AxisAlignedBB b = z2.boundingBox;
                if (a.minX == b.minX && a.minY == b.minY && a.minZ == b.minZ && a.maxX == b.maxX && a.maxY == b.maxY && a.maxZ == b.maxZ) {
                    boxOk++;
                }
                tag.removeTag("McplusBB");
                EntityZombie z3 = new EntityZombie(world);
                z3.readFromNBT(tag);
                AxisAlignedBB c = z3.boundingBox;
                if (a.minX == c.minX && a.minY == c.minY && a.minZ == c.minZ && a.maxX == c.maxX && a.maxY == c.maxY && a.maxZ == c.maxZ) {
                    boxVanilla++;
                }
            }
            line("entity collision box after save/load (MC-2025): " + (boxOk == 200 ? "PASS" : "FAIL") + " (" + boxOk + "/200 exact, vanilla " + boxVanilla + "/200)");
        } catch (Exception e) {
            line("sync checks: FAIL " + e);
        }
    }

    public static void serverTick(MinecraftServer server) {
        if (ENABLED && !syncChecksDone && server.worldServers != null && server.worldServers[0] != null && !server.worldServers[0].playerEntities.isEmpty()) {
            syncChecks(server.worldServers[0], (EntityPlayerMP) server.worldServers[0].playerEntities.get(0));
        }
        if (!ENABLED || serverPhase == 0 || server.worldServers == null || server.worldServers[0] == null) {
            return;
        }
        WorldServer world = server.worldServers[0];
        entityCount = world.loadedEntityList.size();
        if (world.playerEntities.isEmpty()) {
            return;
        }
        EntityPlayerMP player = (EntityPlayerMP) world.playerEntities.get(0);
        if (serverPhase == 4) {
            serverPhase = 0;
            lightErrors = McplusLight.countErrors(world, MathHelper.floor_double(player.posX), MathHelper.floor_double(player.posZ), 64);
            return;
        }
        if (tpAt != 0L) { // time from a teleport until the server has sent every chunk in view
            if (!player.loadedChunks.isEmpty()) {
                tpSeen = true;
            } else if (tpSeen) {
                tpTimes.add((System.nanoTime() - tpAt) / 1000000L);
                tpAt = 0L;
            }
        }
        if (serverPhase == 5) {
            long t = server.tickTimeArray[(server.getTickCounter() + 99) % 100];
            hostTicks++;
            hostTickSum += t;
            hostMaxTick = Math.max(hostMaxTick, t);
            if (t > 50000000L) {
                hostSlow50++;
            }
            if (t > 200000000L) {
                hostSlow200++;
            }
            if (t > 100000000L) {
                hostSlowAt.append(' ').append(hostTicks).append(':').append(t / 1000000L).append("ms");
            }
            player.capabilities.isFlying = true;
            player.playerNetServerHandler.setPlayerLocation(player.posX + 1.0, 110.0, player.posZ + 0.25, -76.0F, 10.0F);
            return;
        }
        if (serverPhase == 2) {
            if (server.getTickCounter() % 80 == 0 && teleportStep < 8) {
                if (tpAt != 0L) {
                    tpUnfinished++;
                }
                tpAt = System.nanoTime();
                tpSeen = false;
                teleportStep++;
                double x = teleportStep * 160 + 0.5;
                double z = (teleportStep % 2) * 160 + 0.5;
                player.capabilities.isFlying = true;
                player.playerNetServerHandler.setPlayerLocation(x, 120.0, z, player.rotationYaw, player.rotationPitch);
            }
        } else if (serverPhase == 1) {
            Random r = new Random(7);
            String[] mobs = {"Zombie", "Skeleton", "Cow", "Pig", "Sheep", "Chicken"};
            int px = MathHelper.floor_double(player.posX);
            int pz = MathHelper.floor_double(player.posZ);
            for (int i = 0; i < 300; i++) {
                int x = px + r.nextInt(49) - 24;
                int z = pz + r.nextInt(49) - 24;
                int y = world.getTopSolidOrLiquidBlock(x, z);
                Entity e = EntityList.createEntityByName(mobs[i % mobs.length], world);
                if (e instanceof EntityLiving) {
                    e.setLocationAndAngles(x + 0.5, y, z + 0.5, r.nextFloat() * 360.0F, 0.0F);
                    ((EntityLiving) e).onSpawnWithEgg(null);
                    ((EntityLiving) e).func_110163_bv(); // persistent
                    world.spawnEntityInWorld(e);
                }
            }
            serverPhase = 3;
        }
    }

    private static void summarize() {
        if (WorldRenderer.mcplusRebuilds > 0) {
            line(String.format(Locale.ROOT, "chunk mesh rebuilds: %d, avg %.0f us each%s", WorldRenderer.mcplusRebuilds,
                WorldRenderer.mcplusRebuildNanos / 1000.0 / WorldRenderer.mcplusRebuilds, NO_LIGHT_CACHE ? " (light cache OFF)" : ""));
        }
        int nb = McplusChunkBuilder.builds.get();
        if (nb > 0) {
            line(String.format(Locale.ROOT, "background chunk builds: %d on %d threads, avg %.0f us each", nb, McplusChunkBuilder.threadCount(),
                McplusChunkBuilder.buildNanos.get() / 1000.0 / nb));
        }
        if (RenderGlobal.mcplusTimedFrames > 0) {
            line(String.format(Locale.ROOT, "main thread per frame (whole run): cave culling %.1f us, rebuild scheduling %.1f us, uploads %.1f us, %d frames",
                RenderGlobal.mcplusWalkNanos / 1000.0 / RenderGlobal.mcplusTimedFrames, (RenderGlobal.mcplusSchedNanos - RenderGlobal.mcplusUploadNanos) / 1000.0 / RenderGlobal.mcplusTimedFrames,
                RenderGlobal.mcplusUploadNanos / 1000.0 / RenderGlobal.mcplusTimedFrames, RenderGlobal.mcplusTimedFrames));
        }
        line("chunk vertex buffers: " + McplusChunkVbo.sharedStats());
        if (RenderGlobal.mcplusTimedFrames > 0) {
            line(String.format(Locale.ROOT, "  of which: chunks next to the player built on the main thread %.1f us/frame (%d, %.0f us each), ranking %.1f us/frame",
                RenderGlobal.mcplusNearNanos / 1000.0 / RenderGlobal.mcplusTimedFrames, RenderGlobal.mcplusNearBuilds,
                RenderGlobal.mcplusNearNanos / 1000.0 / Math.max(1, RenderGlobal.mcplusNearBuilds), RenderGlobal.mcplusRankNanos / 1000.0 / RenderGlobal.mcplusTimedFrames));
        }
        int half = samples.size() / 2;
        line(String.format(Locale.ROOT, "%-20s %8s %10s %12s %8s %9s", "", "avg fps", "min fps", "server tick", "max MB", "entities"));
        stats("teleport/chunk load", samples.subList(0, half));
        if (!tpTimes.isEmpty() || tpUnfinished > 0) {
            long sum = 0;
            for (long t : tpTimes) {
                sum += t;
            }
            line("all chunks sent after a teleport: " + (tpTimes.isEmpty() ? "-" : sum / tpTimes.size() + " ms avg") + " (" + tpTimes.size() + " done, "
                + tpUnfinished + " still sending at the next teleport 4 s later)");
        }
        stats("300 extra mobs", samples.subList(Math.min(half + 3, samples.size()), samples.size()));
    }

    private static void stats(String name, List<int[]> s) {
        if (s.isEmpty()) {
            return;
        }
        long fps = 0, tick = 0;
        int minFps = Integer.MAX_VALUE, maxMb = 0, ent = 0;
        for (int[] v : s) {
            fps += v[0];
            tick += v[1];
            minFps = Math.min(minFps, v[0]);
            maxMb = Math.max(maxMb, v[3]);
            ent = Math.max(ent, v[4]);
        }
        line(String.format(Locale.ROOT, "%-20s %8.1f %10d %10.2fms %8d %9d", name, fps / (double) s.size(), minFps, tick / 1000.0 / s.size(), maxMb, ent));
    }

    /** 1.6 "server list ping" - exactly what a joining client's server list does. */
    private static String legacyPing(String host, int port) {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(host, port), 15000);
            s.setSoTimeout(15000);
            mcplus.e4mc.E4mc.preface(s, host, port); // as the game does for e4mc.link worlds
            OutputStream out = s.getOutputStream();
            // Exactly what a 1.6.4 client's server list sends: FE 01 + MC|PingHost(protocol, host, port)
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            java.io.DataOutputStream d = new java.io.DataOutputStream(bytes);
            d.writeByte(0xFE);
            d.writeByte(0x01);
            d.writeByte(0xFA);
            d.writeShort("MC|PingHost".length());
            d.writeChars("MC|PingHost");
            d.writeShort(7 + 2 * host.length());
            d.writeByte(78);
            d.writeShort(host.length());
            d.writeChars(host);
            d.writeInt(port);
            out.write(bytes.toByteArray());
            out.flush();
            DataInputStream in = new DataInputStream(s.getInputStream());
            int id = in.read();
            int len = in.readUnsignedShort();
            char[] chars = new char[len];
            for (int i = 0; i < len; i++) {
                chars[i] = in.readChar();
            }
            String body = new String(chars).replace('\u0000', '|');
            return id == 0xFF ? "OK (" + body + ")" : "unexpected packet " + id;
        } catch (Exception e) {
            return "FAILED: " + e;
        }
    }

    /** One menu every 2.5 s with a screenshot, then back to the title screen and on with the normal test. */
    private static void menuPanoTest(Minecraft mc) {
        if (menuTitle == null) {
            menuTitle = mc.currentScreen;
            menuAt = System.currentTimeMillis();
            // -Dmcplus.autotest.menuscale=0: the biggest GUI scale (426x240 at 1440p, about a Steam Deck's 426x266)
            mc.gameSettings.guiScale = Integer.getInteger("mcplus.autotest.menuscale", mc.gameSettings.guiScale);
        }
        long t = System.currentTimeMillis() - menuAt;
        if (flag("mcplus.panellook")) { // the same settings page in both menu styles: only the windows may differ
            int at = (int) (t / 400L);
            if (at == menuStep + 1) {
                menuStep++;
                if (at % 2 == 0) {
                    wantShot = true;
                } else if (at > 4) {
                    mc.shutdown();
                } else {
                    McplusOptions.menuPanorama = at == 3;
                    mc.displayGuiScreen(McplusOptionPages.misc(null));
                }
            }
            return;
        }
        if (t < 2500L) {
            if (t > 1800L && t < 1900L) {
                wantShot = true;
            }
            return;
        }
        menuAt = System.currentTimeMillis();
        int step = menuStep++;
        if (step == 0) {
            step = Integer.getInteger("mcplus.autotest.menufrom", 0); // start with a later menu
            menuStep = step + 1;
        }
        GuiScreen next;
        switch (step) {
            case 0: next = new GuiOptions(menuTitle, mc.gameSettings); break;
            case 1: next = new GuiSelectWorld(menuTitle); break;
            case 2: next = new GuiMultiplayer(menuTitle); break;
            case 3: next = new GuiCreateWorld(menuTitle); break;
            case 4: next = new GuiLanguage(menuTitle, mc.gameSettings, mc.getLanguageManager()); break;
            case 5:
                McplusOptions.panorama = 1 - McplusOptions.panorama; // the other kind of panorama
                next = new GuiSelectWorld(menuTitle);
                break;
            case 6:
                McplusOptions.panorama = 1 - McplusOptions.panorama;
                next = new GuiControls(menuTitle, mc.gameSettings);
                break;
            case 7:
                next = new GuiMcplusPadMapping(menuTitle);
                break;
            case 8:
                McplusController.fake = true; // a pretend controller: its prompts show
                McplusController.touch();
                next = new GuiSelectWorld(menuTitle);
                break;
            case 9:
                McplusController.touch();
                next = McplusOptionPages.controller(menuTitle, true); // Controls opened with a controller
                break;
            case 10:
                GuiCreateWorld more = new GuiCreateWorld(menuTitle);
                mc.displayGuiScreen(more);
                more.mcplusTestMoreOptions();
                next = more;
                McplusController.touch();
                break;
            case 11:
                McplusController.fake = false;
                McplusOptions.menuPanorama = false; // the option off: dirt as before
                next = new GuiSelectWorld(menuTitle);
                break;
            case 12:
                next = new GuiControls(menuTitle, mc.gameSettings);
                break;
            default:
                McplusOptions.menuPanorama = true;
                line("menu panorama screenshots: title, Options, Select World, Multiplayer, Create World, Language, Select World (other panorama), Controls, Button Mapping, Select World with controller prompts, Controller Settings, Select World and Controls with the option off");
                menuStep = 99;
                mc.displayGuiScreen(menuTitle);
                return;
        }
        if (next != mc.currentScreen) {
            mc.displayGuiScreen(next);
        }
        if (next instanceof GuiSelectWorld) {
            GuiSelectWorld.onElementSelected((GuiSelectWorld) next, 1); // a chosen world shows highlighted
        }
    }

    private static void fail(String why) {
        line("FAILED: " + why);
        write(Minecraft.getMinecraft());
        Minecraft.getMinecraft().shutdown();
        phase = 9;
    }

    private static void write(Minecraft mc) {
        try (FileWriter w = new FileWriter(new File(mc.mcDataDir, "autotest-result.txt"))) {
            w.write(report.toString());
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    static void deleteDir(File f) {
        McplusWorldSync.Node.deleteTree(f);
    }
}
