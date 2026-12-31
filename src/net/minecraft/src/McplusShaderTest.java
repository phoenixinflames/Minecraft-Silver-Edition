package net.minecraft.src;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import javax.imageio.ImageIO;
import org.lwjgl.opengl.GL11;

/** Self-test (.shaders): connected textures, the built-in shaders and a small pack that uses every kind of pass, each with a picture. */
final class McplusShaderTest {
    private static int ticks;
    private static final String PACK = "mcplus-test.zip", TEXTURES = "0-mcplus-test-ctm.zip";

    private McplusShaderTest() {}

    private static void check(String what, boolean ok) {
        McplusAutoTest.testLine("shaders: " + what + (ok ? ": PASS" : ": FAIL"));
    }

    private static void zip(File f, Object... namesAndData) throws Exception {
        f.getParentFile().mkdirs();
        try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(f))) {
            for (int i = 0; i < namesAndData.length; i += 2) {
                z.putNextEntry(new ZipEntry((String) namesAndData[i]));
                Object d = namesAndData[i + 1];
                z.write(d instanceof byte[] ? (byte[]) d : ((String) d).getBytes("UTF-8"));
            }
        }
    }

    /** A 16x16 pane with a frame: sides 1 left, 2 right, 4 top, 8 bottom, 16 corners only. */
    private static byte[] tile(int sides, int rgb) throws Exception {
        BufferedImage im = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i < 256; i++) {
            int x = i % 16, y = i / 16;
            boolean l = x < 2, r = x > 13, t = y < 2, b = y > 13;
            if (l && (sides & 1) != 0 || r && (sides & 2) != 0 || t && (sides & 4) != 0 || b && (sides & 8) != 0 || (l || r) && (t || b) && (sides & 16) != 0) {
                im.setRGB(x, y, 0xFF000000 | rgb);
            }
        }
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        ImageIO.write(im, "png", o);
        return o.toByteArray();
    }

    private static void textures(Minecraft mc, boolean on) {
        ResourcePackRepository repo = mc.getResourcePackRepository();
        repo.updateRepositoryEntriesAll();
        repo.setRepositoryEntries();
        for (Object o : repo.getRepositoryEntriesAll()) {
            if (on && ((ResourcePackRepositoryEntry) o).getResourcePackName().equals(TEXTURES)) {
                repo.setRepositoryEntries((ResourcePackRepositoryEntry) o);
            }
        }
        mc.refreshResources();
        mc.renderGlobal.loadRenderers();
    }

    private static void look(Minecraft mc, double x, double y, double z, float yaw, float pitch) {
        mc.thePlayer.setPosition(x, y, z);
        mc.thePlayer.rotationYaw = mc.thePlayer.prevRotationYaw = yaw;
        mc.thePlayer.rotationPitch = mc.thePlayer.prevRotationPitch = pitch;
    }

    private static void pack(String name) {
        McplusOptions.shaderPack = name;
        McplusShaderWorld.changed();
    }

    private static void result(String what) {
        int e = GL11.glGetError();
        McplusAutoTest.testLine("  " + what + ": GL error " + e + ", problem \"" + McplusShaderWorld.problem + "\", shadow maps " + McplusShaderWorld.shadowMaps + ", sections in the last "
            + McplusShaderWorld.shadowSections + ", FPS " + Minecraft.getMinecraft().debug.split(" ")[0]);
        check(what, e == 0 && McplusShaderWorld.problem.isEmpty() && McplusShaderWorld.on() != McplusOptions.shaderPack.isEmpty());
    }

    static boolean tick(Minecraft mc) {
        final WorldServer w = mc.getIntegratedServer().worldServerForDimension(0);
        mc.thePlayer.capabilities.isFlying = true;
        mc.thePlayer.motionY = 0.0;
        try {
            if ("8".equals(System.getProperty("mcplus.part"))) {
                return spots(mc, w);
            }
            if ("16".equals(System.getProperty("mcplus.part"))) {
                return flight(mc);
            }
            if ("15".equals(System.getProperty("mcplus.part"))) {
                return netherIso(mc);
            }
            if ("14".equals(System.getProperty("mcplus.part"))) {
                return menus(mc);
            }
            if ("13".equals(System.getProperty("mcplus.part"))) {
                return isoTraced(mc);
            }
            if ("12".equals(System.getProperty("mcplus.part"))) {
                return lampsAndSun(mc, w);
            }
            if ("9".equals(System.getProperty("mcplus.part"))) {
                return feel(mc, w);
            }
            if ("11".equals(System.getProperty("mcplus.part"))) {
                return upscaled(mc, w);
            }
            if ("10".equals(System.getProperty("mcplus.part"))) {
                return motion(mc, w);
            }
            if ("7".equals(System.getProperty("mcplus.part"))) {
                if (Boolean.getBoolean("mcplus.bow")) { // the shine on what a player or mob holds, seen from the front
                    ItemStack bow = new ItemStack(Item.bow);
                    bow.addEnchantment(Enchantment.power, 1);
                    mc.thePlayer.inventory.mainInventory[mc.thePlayer.inventory.currentItem] = bow;
                    mc.gameSettings.thirdPersonView = 2;
                }
                return places(mc);
            }
            return "5".equals(System.getProperty("mcplus.part")) || "6".equals(System.getProperty("mcplus.part")) ? round6(mc, w) : "2".equals(System.getProperty("mcplus.part")) ? edges(mc, w) : "3".equals(System.getProperty("mcplus.part")) ? round4(mc, w) : "4".equals(System.getProperty("mcplus.part")) ? round5(mc, w) : System.getProperty("mcplus.part") != null ? round3(mc, w) : step(mc, w);
        } catch (Exception e) {
            e.printStackTrace();
            check("ran through (" + e + ")", false);
            return true;
        }
    }

    /** Part 8: the player's shadow next to a lamp and further off, a minecart's and a boat's, lamps boxed in with trapdoors, crops. */
    private static boolean spots(Minecraft mc, final WorldServer w) throws Exception {
        File settings = new File(McplusShaderPack.folder(), McplusShaderPack.BUILT_IN + ".txt");
        int t = ticks++, n = (t - 100) / 50, at = (t - 100) % 50;
        double[][] views = {{1.6, 12.5, 90, 45, 1}, {3.0, 12.5, 90, 45, 1}, {5.0, 12.5, 90, 45, 1}, {8.0, 12.5, 60, 45, 1}, {24.5, 8.0, 0, 30, 0}, {44.5, 6.0, 0, 25, 0}, {44.5, 9.0, 0, 5, 0}, {64.5, 8.0, 0, 30, 0}, {89.5, 5.5, -35, 12, 0}, {91.5, 11.5, -90, 25, 0}};
        if (t == 0) {
            own = settings.isFile() ? java.nio.file.Files.readAllBytes(settings.toPath()) : null;
            silver("CAST_LIGHT", "true", "RAY_QUALITY", System.getProperty("mcplus.quality", "3"), "rayDistance", "24.0");
            gamma = mc.gameSettings.gammaSetting;
            mc.gameSettings.gammaSetting = 0.5F;
            pack(McplusShaderPack.BUILT_IN);
            time(mc, 18000);
            mc.gameSettings.limitFramerate = 0;
            mc.thePlayer.sendChatMessage("/tp 20.5 153 4");
            mc.thePlayer.inventory.setInventorySlotContents(0, null);
            mc.thePlayer.inventory.currentItem = 0;
            w.mcplusTasks.add(() -> {
                for (int x = -12; x <= 80; x++) {
                    for (int z = -2; z <= 30; z++) {
                        w.setBlock(x, 149, z, Block.planks.blockID, 0, 2);
                        for (int y = 150; y < 160; y++) {
                            w.setBlock(x, y, z, 0, 0, 2);
                        }
                    }
                }
                w.setBlock(0, 150, 12, Block.glowStone.blockID, 0, 2);
                w.setBlock(24, 150, 15, Block.glowStone.blockID, 0, 2);
                w.spawnEntityInWorld(EntityMinecart.createMinecart(w, 23.0, 150.5, 13.0, 0));
                w.spawnEntityInWorld(new EntityBoat(w, 26.5, 150.4, 13.5));
                for (int i = 0; i < 3; i++) { // glowstone up on a post in a box of trapdoors, and one of fences
                    int x = 40 + i * 4;
                    w.setBlock(x, 150, 14, Block.fence.blockID, 0, 2);
                    w.setBlock(x, 151, 14, Block.fence.blockID, 0, 2);
                    w.setBlock(x, 152, 14, Block.glowStone.blockID, 0, 2);
                    for (int k = 0; k < 4 && i < 2; k++) { // open: flat against the lamp
                        w.setBlock(x + (k == 2 ? -1 : k == 3 ? 1 : 0), 152, 14 + (k == 0 ? -1 : k == 1 ? 1 : 0), Block.trapdoor.blockID, k | 4, 2);
                    }
                    w.setBlock(x, 153, 14, Block.stone.blockID, 0, 2);
                }
                for (int x = 58; x < 72; x++) {
                    for (int z = 10; z < 20; z++) {
                        w.setBlock(x, 149, z, Block.tilledField.blockID, 7, 2);
                        w.setBlock(x, 150, z, Block.crops.blockID, 7, 2);
                    }
                }
                for (int x = 86; x < 100; x++) { // a room with a wall of glowstone behind bars and two pools of lava
                    for (int z = 3; z < 19; z++) {
                        for (int y = 149; y < 155; y++) {
                            boolean wall = y == 149 || y == 154 || x == 86 || x == 99 || z == 3 || z == 18 || x > 95 && (z < 10 || z > 13);
                            w.setBlock(x, y, z, wall ? Block.stone.blockID : x == 98 && y < 153 ? Block.glowStone.blockID : x == 96 && y < 152 ? Block.fenceIron.blockID : 0, 0, 2);
                        }
                    }
                }
                w.setBlock(93, 149, 16, Block.lavaStill.blockID, 0, 2);
                w.setBlock(88, 149, 9, Block.lavaStill.blockID, 0, 2);
                w.setBlock(64, 150, 14, Block.fence.blockID, 0, 2);
                w.setBlock(64, 151, 14, Block.torchWood.blockID, 5, 2);
            });
        }
        if (t < 100) {
            look(mc, 20.5, 153.0, 4.0, 0, 20);
            return false;
        }
        if (n == views.length) {
            mc.gameSettings.thirdPersonView = 0;
            mc.gameSettings.gammaSetting = gamma;
            settings.delete();
            if (own != null) {
                java.nio.file.Files.write(settings.toPath(), own);
            }
            return true;
        }
        double[] v = views[n];
        mc.gameSettings.thirdPersonView = (int) v[4];
        look(mc, v[0], v[4] > 0 ? 150.0 + mc.thePlayer.yOffset : 152.0, v[1], (float) v[2], (float) v[3]);
        mc.thePlayer.motionX = mc.thePlayer.motionY = mc.thePlayer.motionZ = 0.0;
        if (at == 30) {
            SEEN.clear();
            want = 32;
        }
        if (at == 40) {
            McplusAutoTest.wantShot = true;
            float[] last = SEEN.get(SEEN.size() - 1);
            McplusAutoTest.testLine(String.format(java.util.Locale.ROOT, "  spot %d trembles %.3f", n, Math.max(apart(last, SEEN.get(0)), apart(last, SEEN.get(1)))));
            result("spot " + n + " (" + McplusCastLight.mobCount + " in the way)");
        }
        return false;
    }

    /** Part 16, with .copyworld: a /benchmark with the player's own shader settings: walking round where they stood, then flying out and back (-Dmcplus.speed= blocks a second). */
    private static boolean flight(Minecraft mc) {
        int t = ticks++;
        if (t == 0) {
            stood = new double[] {mc.thePlayer.posX, mc.thePlayer.posY, mc.thePlayer.posZ};
            pack(System.getProperty("mcplus.pack", McplusShaderPack.BUILT_IN));
            time(mc, Integer.getInteger("mcplus.time", 18000));
            mc.gameSettings.limitFramerate = Integer.getInteger("mcplus.limit", 0) > 0 ? 1 : 0; // (1: maxFps)
            McplusOptions.maxFps = Integer.getInteger("mcplus.limit", McplusOptions.maxFps);
        }
        mc.thePlayer.capabilities.isFlying = true;
        mc.thePlayer.motionX = mc.thePlayer.motionY = mc.thePlayer.motionZ = 0.0;
        if (t < 400) {
            mc.thePlayer.setPosition(stood[0], stood[1], stood[2]);
            return false;
        }
        int at = t - 400, half = 260;
        if (at == 0 || at == half + 40 || at == half * 3 + 40) {
            if (at > 0) {
                McplusBenchmark.command(mc, "/benchmark");
                McplusAutoTest.testLine((at < half * 2 ? "  walking: " : "  flying: ") + McplusBenchmark.lastSummary);
            }
            if (at > half * 2) {
                return true;
            }
            McplusBenchmark.command(mc, "/benchmark");
        }
        mc.thePlayer.rotationYaw = (float) (at * 1.5);
        if (System.getProperty("mcplus.fade") != null && at > half + 40) { // pictures of land fading in ahead and out behind
            mc.thePlayer.rotationYaw = at / 60 % 2 == 0 ? -90.0F : 90.0F;
            McplusAutoTest.wantShot = at % 60 == 50 && at < half * 2;
        }
        mc.thePlayer.rotationPitch = 15.0F;
        if (at < half + 40) {
            double a = at * 0.05;
            mc.thePlayer.setPosition(stood[0] + 4.0 * Math.sin(a), stood[1], stood[2] + 4.0 * (Math.cos(a) - 1.0));
        } else {
            double out = (half - Math.abs(at - half * 2 - 40)) * Double.parseDouble(System.getProperty("mcplus.speed", "11")) / 20.0;
            mc.thePlayer.setPosition(stood[0] + out, stood[1] + Math.min(20.0, out), stood[2]);
        }
        return false;
    }

    /** Part 15: isometric in the Nether: a picture while the camera moves and one of the same view when it has stood still, without and with shaders. */
    private static boolean netherIso(Minecraft mc) throws Exception {
        int t = ticks++;
        if (t == 0) {
            mc.thePlayer.capabilities.isCreativeMode = true;
            final EntityPlayerMP sp = (EntityPlayerMP) net.minecraft.server.MinecraftServer.getServer().worldServers[0].playerEntities.get(0);
            net.minecraft.server.MinecraftServer.getServer().worldServers[0].mcplusTasks.add(() -> {
                net.minecraft.server.MinecraftServer.getServer().getConfigurationManager().transferPlayerToDimension(sp, -1);
                sp.timeUntilPortal = 100000;
            });
            pack("");
        }
        if (t == 120) { // out of the portal: it closes menus
            final WorldServer w = net.minecraft.server.MinecraftServer.getServer().worldServerForDimension(-1);
            final int x = MathHelper.floor_double(mc.thePlayer.posX), y = MathHelper.floor_double(mc.thePlayer.posY), z = MathHelper.floor_double(mc.thePlayer.posZ);
            w.mcplusTasks.add(() -> {
                for (int i = 0; i < 9 * 9 * 9; i++) {
                    if (w.getBlockId(x + i % 9 - 4, y + i / 81 - 4, z + i / 9 % 9 - 4) == Block.portal.blockID) {
                        w.setBlock(x + i % 9 - 4, y + i / 81 - 4, z + i / 9 % 9 - 4, 0, 0, 2);
                    }
                }
            });
        }
        if (t < 260) {
            return false;
        }
        int n = (t - 260) / 200, at = (t - 260) % 200;
        if (n == 2) {
            mc.displayGuiScreen(null);
            return true;
        }
        if (at == 0) {
            pack(n == 0 ? "" : McplusShaderPack.BUILT_IN);
            GuiMcplusIso g = new GuiMcplusIso(null);
            mc.displayGuiScreen(g);
            g.keyTyped((char) 0, org.lwjgl.input.Keyboard.KEY_F1);
            McplusIso.zoom = McplusIso.targetZoom = Float.parseFloat(System.getProperty("mcplus.zoom", "40"));
        } else if (at >= 80 && at <= 90) {
            McplusIso.pan(mc, 0.013F, 0.007F);
        } else if (at >= 120 && at <= 130) {
            McplusIso.yaw = McplusIso.targetYaw += 1.3F;
        } else if (at >= 160 && at <= 170) {
            McplusIso.zoomBy(mc, 0.97F);
        }
        if (at == 90 || at == 91 || at == 112 || at == 130 || at == 131 || at == 152 || at == 170 || at == 192) {
            McplusAutoTest.wantShot = true;
        }
        return false;
    }

    /** Part 14: pictures of the settings (rays off, then on with upscaling) and of the isometric screen. */
    private static boolean menus(Minecraft mc) throws Exception {
        int t = ticks++, n = t / 30;
        File settings = new File(McplusShaderPack.folder(), McplusShaderPack.BUILT_IN + ".txt");
        if (t == 0) {
            own = settings.isFile() ? java.nio.file.Files.readAllBytes(settings.toPath()) : null;
            silver("CAST_LIGHT", "false");
            pack(McplusShaderPack.BUILT_IN);
        } else if (t == 180) {
            McplusOptionPages.applyPreset(2);
            check("a preset turns ray traced lights off", !McplusOptionPages.rays());
            mc.displayGuiScreen(null);
            time(mc, 1500);
            look(mc, 0.5, 90.0, 0.5, 60.0F, 14.0F);
            pack("ComplementaryReimagined_r5.10.1.zip"); // (the user's own; only there on this computer)
        } else if (n == 9 && t % 30 == 0) {
            result("another pack");
            McplusAutoTest.wantShot = true;
        } else if (t % 30 == 0 && n < 6) {
            if (n == 3) {
                silver("CAST_LIGHT", "true");
                McplusOptions.upscaling = 6;
            }
            mc.displayGuiScreen(n == 5 ? new GuiMcplusIso(null) : n % 2 == 1 ? McplusOptionPages.shaders(null) : McplusOptionPages.shaderSettings(null, McplusShaderPack.BUILT_IN));
        } else if (t % 30 == 5 && (n == 2 || n == 4)) {
            mc.currentScreen.mcplusScroll(-50);
        } else if (t % 30 == 20 && n > 0 && n < 6) {
            McplusAutoTest.wantShot = true;
        } else if (n == 10) {
            settings.delete();
            if (own != null) {
                java.nio.file.Files.write(settings.toPath(), own);
            }
            return true;
        }
        return false;
    }

    private static double sunChange;
    private static long tracedFrom;
    private static int tracedCell;

    /** Part 13, with .copyworld: an isometric screenshot as it always was and one with every light traced, by night. */
    private static boolean isoTraced(Minecraft mc) throws Exception {
        int t = ticks++;
        File settings = new File(McplusShaderPack.folder(), McplusShaderPack.BUILT_IN + ".txt");
        if (t == 0) {
            own = settings.isFile() ? java.nio.file.Files.readAllBytes(settings.toPath()) : null;
            silver("lightClump", "3.0");
            pack(System.getProperty("mcplus.pack", McplusShaderPack.BUILT_IN));
            time(mc, Integer.getInteger("mcplus.time", 18000));
            mc.thePlayer.sendChatMessage("/gamerule doDaylightCycle false");
        } else if (t == 200) {
            mc.displayGuiScreen(new GuiMcplusIso(null));
            McplusIso.zoom = McplusIso.targetZoom = Float.parseFloat(System.getProperty("mcplus.zoom", "40"));
        } else if (t == 260) {
            McplusIso.scale = 1;
            McplusIso.captureWanted = true;
        } else if (t == 300) {
            tracedFrom = System.nanoTime();
            McplusIso.rayTraced = true;
            ((GuiMcplusIso) mc.currentScreen).keyTyped(' ', 57);
        } else if (t > 300 && McplusIso.shot == null && !McplusIso.saving) {
            McplusAutoTest.testLine(String.format(java.util.Locale.ROOT, "  traced picture took %.1f s, %d pieces", (System.nanoTime() - tracedFrom) / 1.0E9, tracedCell));
            check("ray traced isometric screenshot", tracedCell > 1 && McplusIso.traced == null && McplusShaderPack.OVERRIDE == null && !McplusShaderWorld.rays("CAST_LIGHT"));
            mc.displayGuiScreen(null);
            settings.delete();
            if (own != null) {
                java.nio.file.Files.write(settings.toPath(), own);
            }
            return true;
        }
        tracedCell = McplusIso.shot == null ? tracedCell : McplusIso.shot.pieces.size();
        return false;
    }

    /** Part 12: lamps in corners, behind bars and in trapdoors, held light, and sun shadows as the player moves (the camera stands still, only the shadow map is moved). */
    private static boolean lampsAndSun(Minecraft mc, final WorldServer w) throws Exception {
        File settings = new File(McplusShaderPack.folder(), McplusShaderPack.BUILT_IN + ".txt");
        double[][] views = {{122.5, 151.0, 3.5, 50, 5}, {124.5, 151.0, 12.5, 100, 5}, {139.5, 151.0, 8.5, 90, 5}, {137.5, 151.0, 4.5, 40, 15}, {150.5, 152.0, 6.5, 0, 25}, {160.5, 152.0, 6.5, 0, 25},
            {118.5, 160.0, 40.5, 0, 45}, {118.5, 200.0, 30.5, 0, 50}, {118.5, 151.0, 45.5, 30, 10},
            {118.5, 151.0, 45.5, -60, -15}, {118.5, 151.0, 95.5, -100, -8}, {0.5, 90.0, 0.5, 60, 14}, {115.0, 151.2, 37.0, -140, 20}, {168.5, 154.0, 70.5, 90, -12}};
        int t = ticks++, n = (t - 100) / 50, at = (t - 100) % 50;
        if (t == 0) {
            own = settings.isFile() ? java.nio.file.Files.readAllBytes(settings.toPath()) : null;
            silver("CAST_LIGHT", "true", "RAY_QUALITY", "3", "lightClump", "1.0", "shadowMapResolution", "4096", "shadowDistance", "160.0", "eyeAdapt", "0.0", "globalLight", "0.0");
            gamma = mc.gameSettings.gammaSetting;
            mc.gameSettings.gammaSetting = 0.3F;
            pack(McplusShaderPack.BUILT_IN);
            time(mc, 18000);
            mc.thePlayer.sendChatMessage("/gamerule doDaylightCycle false");
            mc.gameSettings.limitFramerate = 0;
            mc.thePlayer.sendChatMessage("/tp 130.5 153 4");
            mc.thePlayer.inventory.currentItem = 0;
            mc.thePlayer.inventory.setInventorySlotContents(0, null);
            w.mcplusTasks.add(() -> {
                for (int x = 106; x <= 170; x++) {
                    for (int z = -4; z <= 100; z++) {
                        w.setBlock(x, 149, z, z < 24 ? Block.planks.blockID : Block.stone.blockID, 0, 2);
                        for (int y = 150; y < 200; y++) {
                            boolean first = x >= 108 && x <= 127 && z >= 0 && z <= 17, second = x >= 130 && x <= 143 && z >= 0 && z <= 17;
                            boolean wall = z < 18 && y < 155 && (y == 154 && (first || second) || first && (x == 108 || x == 127 || z == 0 || z == 17 || x <= 117 && z >= 8) || second && (x <= 131 || x == 143 || z == 0 || z == 17));
                            boolean tower = z >= 50 && z % 12 < 4 && x % 14 < 4 && y < 165 + x % 31;
                            w.setBlock(x, y, z, wall || tower ? x == 117 && z == 8 ? Block.wood.blockID : Block.stoneBrick.blockID : 0, 0, 2);
                        }
                    }
                }
                for (int x = 112; x < 126; x++) { // a pool to dive in
                    for (int z = 26; z < 40; z++) {
                        for (int y = 150; y < 153; y++) {
                            w.setBlock(x, y, z, x == 112 || x == 125 || z == 26 || z == 39 ? Block.sand.blockID : Block.waterStill.blockID, 0, 2);
                        }
                    }
                }
                w.setBlock(118, 151, 8, Block.torchWood.blockID, 1, 2);
                w.setBlock(117, 151, 7, Block.torchWood.blockID, 4, 2);
                for (int y = 150; y < 153; y++) {
                    w.setBlock(131, y, 8, Block.fenceIron.blockID, 0, 2);
                    w.setBlock(130, y, 8, Block.lavaStill.blockID, 0, 2);
                }
                for (int i = 0; i < 2; i++) { // glowstone in closed trapdoors, on the second lamp one stands open
                    int x = 150 + i * 10;
                    for (int k = 0; k < 8; k++) {
                        w.setBlock(x - 4 + k, 150, 15, Block.stoneBrick.blockID, 0, 2);
                        w.setBlock(x - 4 + k, 151, 15, Block.stoneBrick.blockID, 0, 2);
                        w.setBlock(x - 4 + k, 152, 15, Block.stoneBrick.blockID, 0, 2);
                    }
                    w.setBlock(x, 150, 12, Block.fence.blockID, 0, 2);
                    w.setBlock(x, 151, 12, Block.glowStone.blockID, 0, 2);
                    for (int k = i; k < 4; k++) {
                        w.setBlock(x + (k == 2 ? -1 : k == 3 ? 1 : 0), 151, 12 + (k == 0 ? -1 : k == 1 ? 1 : 0), Block.trapdoor.blockID, k | 4, 2);
                    }
                    w.setBlock(x, 152, 12, Block.stone.blockID, 0, 2);
                }
            });
        }
        if (t < 100) {
            look(mc, 130.5, 158.0, 4.0, 0, 20);
            return false;
        }
        if (n == views.length) {
            mc.gameSettings.gammaSetting = gamma;
            McplusShaderWorld.shadowMoved = 0.0;
            mc.thePlayer.inventory.setInventorySlotContents(0, null);
            settings.delete();
            if (own != null) {
                java.nio.file.Files.write(settings.toPath(), own);
            }
            return true;
        }
        double[] v = views[n];
        look(mc, v[0], v[1], v[2], (float) v[3], (float) v[4]);
        mc.thePlayer.motionX = mc.thePlayer.motionY = mc.thePlayer.motionZ = 0.0;
        if (at == 0) {
            time(mc, n == 6 ? 3000 : n == 7 || n == 9 ? 1500 : n == 10 ? 800 : n == 11 ? 300 : n == 12 ? 5000 : n == 13 ? 10800 : 18000);
            mc.thePlayer.inventory.setInventorySlotContents(0, n == 8 ? new ItemStack(Block.torchWood) : null);
        }
        if (n == 6 || n == 7) {
            if (at == 23) {
                SEEN.clear();
                want = 1;
            } else if (at >= 24 && at < 44 && at % 4 == 0) { // (the map is made anew on the way)
                McplusShaderWorld.shadowMoved = (at - 20) * 0.83;
            } else if (at >= 24 && at < 44 && at % 4 == 3) {
                want = 1;
            } else if (at == 45) {
                double most = 0.0, sum = 0.0;
                StringBuilder each = new StringBuilder(); // (from the first / from the one before)
                for (int i = 1; i < SEEN.size(); i++) {
                    double a = apart(SEEN.get(0), SEEN.get(i));
                    most = Math.max(most, a);
                    sum += a / (SEEN.size() - 1);
                    each.append(String.format(java.util.Locale.ROOT, " %.3f/%.3f", a, apart(SEEN.get(i - 1), SEEN.get(i))));
                }
                McplusAutoTest.testLine(String.format(java.util.Locale.ROOT, "  sun %d changes by %.3f, at most %.3f, as the player moves (%d pictures):%s", n, sum, most, SEEN.size(), each));
                McplusShaderWorld.shadowMoved = 0.0;
                sunChange = sum;
            }
        }
        if (n == 9 && at >= 42) { // settings on the go: a number, a switch, the same switch back
            if (at == 42 || at == 44 || at == 46) {
                McplusShaderWorld.tuned = -1.0;
                silver("CAST_LIGHT", "true", "RAY_QUALITY", "3", "lightClump", "1.0", "shadowMapResolution", "4096", "shadowDistance", "160.0", "eyeAdapt", "0.0", "globalLight", "0.0", "bloom", "80.0", "WAVING", at == 44 ? "false" : "true");
            } else if (at == 43 || at == 45 || at == 47) {
                double ms = McplusShaderWorld.tuned;
                check((at == 43 ? "a slider" : at == 45 ? "a switch" : "the switch back") + " takes " + Math.round(ms) + " ms", ms >= 0.0 && (at == 45 || ms < 40.0));
            }
        }
        if (n >= 10 && n <= 12 && at >= 41) { // the upscaler on the go: GSR 2, FSR 1, off
            if (at == 41) {
                times = new long[20000];
                times[0] = System.nanoTime();
                timesN = 1;
                upWas = n == 10 ? McplusOptions.upscaling : upWas;
                McplusOptions.upscaling = n == 10 ? 6 : n == 11 ? 2 : 0;
            } else if (at == 49) {
                double worst = 0.0;
                for (int i = 1; i < timesN; i++) {
                    worst = Math.max(worst, (times[i] - times[i - 1]) / 1.0E6);
                }
                check("upscaling " + McplusUpscale.NAMES[McplusOptions.upscaling] + ": the longest frame " + Math.round(worst) + " ms of " + timesN, timesN > 9 && worst < 100.0);
                McplusOptions.upscaling = n == 12 ? upWas : McplusOptions.upscaling;
                times = null;
            }
        }
        if (n == 7 && at == 48) {
            check("sun shadows stay as the player moves", sunChange < 0.25);
        }
        if (at == 40) {
            McplusAutoTest.wantShot = true;
            result("lamps and sun " + n);
        }
        return false;
    }

    private static long[] times;
    private static int timesN, upWas;
    private static double[] cartWas = new double[4];
    private static final StringBuilder CART_S = new StringBuilder(), CART_C = new StringBuilder();

    /** The gaps between frames: average, how uneven, the worst. */
    private static String gaps(int from) {
        double sum = 0.0, off = 0.0;
        double[] g = new double[Math.max(1, timesN - from - 1)];
        for (int i = 0; i < g.length && from + i + 1 < timesN; i++) {
            sum += g[i] = (times[from + i + 1] - times[from + i]) / 1.0E6;
        }
        for (double v : g) {
            off += (v - sum / g.length) * (v - sum / g.length);
        }
        int at = 0;
        for (int i = 0; i < g.length; i++) {
            at = g[i] > g[at] ? i : at;
        }
        String when = String.format(java.util.Locale.ROOT, " (the worst %.2f s in)", (times[from + at] - times[from]) / 1.0E9);
        java.util.Arrays.sort(g);
        return String.format(java.util.Locale.ROOT, "average %.2f ms, uneven by %.2f, 1 in 100 over %.2f, worst %.2f %.2f %.2f", sum / g.length, Math.sqrt(off / g.length), g[g.length * 99 / 100], g[g.length - 1], g[Math.max(0, g.length - 2)], g[Math.max(0, g.length - 3)]) + when;
    }

    /** Part 9: a minecart ride on a loop (how far it goes each tick), taking a torch in hand and away again, a 120 FPS limit. */
    private static boolean feel(Minecraft mc, final WorldServer w) throws Exception {
        File settings = new File(McplusShaderPack.folder(), McplusShaderPack.BUILT_IN + ".txt");
        final int t = ticks++;
        if (t == 0) {
            own = settings.isFile() ? java.nio.file.Files.readAllBytes(settings.toPath()) : null;
            silver("CAST_LIGHT", "true", "RAY_QUALITY", "3", "rayDistance", "24.0");
            pack(McplusShaderPack.BUILT_IN);
            time(mc, 18000);
            mc.gameSettings.limitFramerate = 0;
            mc.thePlayer.sendChatMessage("/tp 4.5 152 6.5");
            mc.thePlayer.sendChatMessage("/gamerule doMobSpawning false");
            mc.thePlayer.sendChatMessage("/gamerule minecartSpeed " + System.getProperty("mcplus.cart", "1"));
            mc.thePlayer.inventory.setInventorySlotContents(0, null);
            mc.thePlayer.inventory.setInventorySlotContents(1, new ItemStack(Block.torchWood));
            mc.thePlayer.inventory.currentItem = 0;
            w.mcplusTasks.add(() -> {
                for (int x = -4; x <= 44; x++) {
                    for (int z = -4; z <= 24; z++) {
                        w.setBlock(x, 149, z, Block.stone.blockID, 0, 2);
                        for (int y = 150; y < 158; y++) {
                            w.setBlock(x, y, z, 0, 0, 2);
                        }
                    }
                }
                for (int x = 0; x <= 40; x++) {
                    for (int z = 0; z <= 20; z += 20) {
                        boolean corner = x == 0 || x == 40;
                        boolean fast = x % 8 == 4;
                        w.setBlock(x, 149, z, fast ? Block.blockRedstone.blockID : Block.stone.blockID, 0, 2);
                        w.setBlock(x, 150, z, fast ? Block.railPowered.blockID : Block.rail.blockID, corner ? x == 0 ? z == 0 ? 6 : 9 : z == 0 ? 7 : 8 : fast ? 9 : 1, 2);
                    }
                }
                for (int z = 1; z < 20; z++) {
                    w.setBlock(0, 150, z, Block.rail.blockID, 0, 2);
                    w.setBlock(40, 150, z, Block.rail.blockID, 0, 2);
                }
                for (int i = 0; i < 6; i++) {
                    w.setBlock(6 + i * 5, 150, 10, Block.torchWood.blockID, 5, 2);
                }
            });
        }
        if (t == 100) {
            w.mcplusTasks.add(() -> {
                EntityMinecart c = EntityMinecart.createMinecart(w, 6.5, 150.5, 0.5, 0);
                c.motionX = 0.5;
                w.spawnEntityInWorld(c);
                ((Entity) w.playerEntities.get(0)).mountEntity(c);
            });
        }
        if (t > 110 && t < 450 && mc.thePlayer.ridingEntity != null) {
            Entity c = mc.thePlayer.ridingEntity, s = w.getEntityByID(c.entityId);
            CART_C.append(Math.round(Math.hypot(c.posX - cartWas[0], c.posZ - cartWas[1]) * 100.0)).append(' ');
            cartWas[0] = c.posX;
            cartWas[1] = c.posZ;
            if (s != null) {
                CART_S.append(Math.round(Math.hypot(s.posX - cartWas[2], s.posZ - cartWas[3]) * 100.0)).append(' ');
                cartWas[2] = s.posX;
                cartWas[3] = s.posZ;
            }
        }
        if (t == 450) {
            McplusAutoTest.testLine("  cart server " + CART_S);
            McplusAutoTest.testLine("  cart client " + CART_C);
            w.mcplusTasks.add(() -> ((Entity) w.playerEntities.get(0)).mountEntity(null));
            times = new long[200000];
        }
        if (t > 460) {
            look(mc, 4.5, 152.0, 6.5, -60, 15);
            mc.thePlayer.motionY = 0.0;
        }
        if (t == 520) {
            timesN = 0;
        }
        if (t >= 520 && t < 760 && (t - 520) % 20 == 0) {
            mc.thePlayer.inventory.currentItem = (t - 520) / 20 % 2;
        }
        if (t == 640 || t == 760) {
            McplusAutoTest.testLine("  torch in hand and away: " + gaps(0));
            timesN = 0;
        }
        if (t >= 760) {
            int round = (t - 760) / 60, at = (t - 760) % 60;
            if (round == 4) {
                times = null;
                mc.gameSettings.limitFramerate = 0;
                settings.delete();
                if (own != null) {
                    java.nio.file.Files.write(settings.toPath(), own);
                }
                return true;
            }
            mc.gameSettings.limitFramerate = 1;
            McplusOptions.maxFps = 120;
            if (at == 10) {
                timesN = 0;
            } else if (at == 59) {
                McplusAutoTest.testLine("  limit of 120: " + gaps(0));
            }
        }
        return false;
    }

    private static final String[][] SETUPS = {{"CAST_LIGHT", "false"}, {"CAST_LIGHT", "true", "RAY_QUALITY", "1"}, {"CAST_LIGHT", "true", "RAY_QUALITY", "2"}, {"CAST_LIGHT", "true", "RAY_QUALITY", "3"},
        {"CAST_LIGHT", "true", "RAY_QUALITY", "3", "MOB_RAYS", "false"}, {"CAST_LIGHT", "true", "RAY_QUALITY", "3", "HELD_RAYS", "false"},
        {"CAST_LIGHT", "true", "RAY_QUALITY", "3", "lightClump", "0.0"}, {"CAST_LIGHT", "true", "RAY_QUALITY", "3", "lightClump", "3.0"},
        {"CAST_LIGHT", "false", "godRays", "0.0", "mist", "0.0"}};
    private static double[] stood;
    private static double[][] took;

    /** The player's own settings with these changes. */
    private static void setup(String[] s, File settings) throws Exception {
        if (own != null) {
            java.nio.file.Files.write(settings.toPath(), own);
        }
        McplusShaderPack p = new McplusShaderPack(McplusShaderPack.BUILT_IN);
        for (int i = 0; i < s.length; i += 2) {
            p.options.get(s[i]).value = s[i + 1];
        }
        p.saveOptions();
        McplusShaderWorld.changed();
    }

    private static float[][] last, now;
    private static float[] nowM, wasM, stepM;
    private static float[] lastN, nowN;
    private static boolean taking, turning;

    /** At the end of each frame: keeps this one and the one before (part 10). */
    static void take() {
        if (taking) {
            last = now;
            lastN = nowN;
            now = McplusShaderWorld.taken();
            nowN = new float[] {McplusShaderWorld.nudgeX, McplusShaderWorld.nudgeY};
            nowM = mul(McplusShaderWorld.value("gbufferProjection"), McplusShaderWorld.value("gbufferModelView"));
            wasM = mul(McplusShaderWorld.value("gbufferPreviousProjection"), McplusShaderWorld.value("gbufferPreviousModelView"));
            stepM = McplusShaderWorld.value("silverStep").clone();
            if (last != null && (!turning || !java.util.Arrays.equals(nowM, wasM))) { // (turning: two frames that differ)
                taking = false;
            }
        }
    }

    /** What each pixel's place in the last frame says it looked like, against how it looks: {average difference (steps of 255), with the camera's nudge the wrong way, without looking for its place, pixels}. */
    private static double[] fits(boolean moved) {
        int w = McplusShaderWorld.size()[0], h = McplusShaderWorld.size()[1];
        java.nio.FloatBuffer b = org.lwjgl.BufferUtils.createFloatBuffer(16);
        b.put(nowM).flip();
        float[] inv = McplusSkyFog.invert(b), was = wasM, step = stepM;
        double[] sum = new double[4];
        for (int y = 8; y < h - 8; y += 3) {
            for (int x = 8; x < w - 8; x += 3) {
                int i = y * w + x;
                boolean m = now[2][i * 2] > 0.0F;
                if (m != moved || now[1][i] < 0.5626F || now[1][i] == 1.0F) {
                    continue;
                }
                for (int k = 0; k < 3; k++) {
                    float s = k == 0 ? 1.0F : -1.0F;
                    double nx = (x + 0.5 - s * nowN[0]) / w * 2.0 - 1.0, ny = (y + 0.5 - s * nowN[1]) / h * 2.0 - 1.0, px, py;
                    if (m) {
                        px = nx - (now[2][i * 2] - 0.5) / 0.2495;
                        py = ny - (now[2][i * 2 + 1] - 0.5) / 0.2495;
                    } else {
                        double[] p = by(inv, nx, ny, now[1][i] * 2.0 - 1.0, 1.0);
                        p = by(was, p[0] / p[3] + step[0], p[1] / p[3] + step[1], p[2] / p[3] + step[2], 1.0);
                        px = p[0] / p[3];
                        py = p[1] / p[3];
                    }
                    double fx = k == 2 ? x : (px + 1.0) / 2.0 * w + s * lastN[0] - 0.5, fy = k == 2 ? y : (py + 1.0) / 2.0 * h + s * lastN[1] - 0.5;
                    int ix = (int) Math.floor(fx), iy = (int) Math.floor(fy);
                    if (ix < 0 || iy < 0 || ix >= w - 1 || iy >= h - 1) {
                        continue;
                    }
                    double ax = fx - ix, ay = fy - iy, off = 0.0;
                    for (int c = 0; c < 3; c++) {
                        int o = (iy * w + ix) * 3 + c;
                        off += Math.abs(now[0][i * 3 + c] - (last[0][o] * (1 - ax) + last[0][o + 3] * ax) * (1 - ay) - (last[0][o + w * 3] * (1 - ax) + last[0][o + w * 3 + 3] * ax) * ay);
                    }
                    sum[k] += off * 85.0;
                    sum[3] += k == 0 ? 1.0 : 0.0;
                }
            }
        }
        for (int k = 0; k < 3; k++) {
            sum[k] /= Math.max(1.0, sum[3]);
        }
        return sum;
    }

    private static float[] mul(float[] a, float[] b) {
        float[] o = new float[16];
        for (int i = 0; i < 64; i++) {
            o[(i >> 4) * 4 + (i & 3)] += a[(i >> 2 & 3) * 4 + (i & 3)] * b[(i >> 4) * 4 + (i >> 2 & 3)];
        }
        return o;
    }

    private static double[] by(float[] m, double x, double y, double z, double w) {
        double[] o = new double[4];
        for (int i = 0; i < 4; i++) {
            o[i] = m[i] * x + m[4 + i] * y + m[8 + i] * z + m[12 + i] * w;
        }
        return o;
    }

    private static final List<float[]> SEEN = new ArrayList<float[]>();
    private static int want;

    /** At the end of the world's part of a frame: the window as it is (part 11). */
    static void window() {
        if (want > 0 && --want % 8 == 0) { // (every eighth frame: another nudge each time)
            Minecraft mc = Minecraft.getMinecraft();
            java.nio.FloatBuffer b = org.lwjgl.BufferUtils.createFloatBuffer(mc.displayWidth * mc.displayHeight * 3);
            GL11.glReadPixels(0, 0, mc.displayWidth, mc.displayHeight, GL11.GL_RGB, GL11.GL_FLOAT, b);
            float[] f = new float[b.capacity()];
            b.get(f);
            SEEN.add(f);
        }
    }

    private static double apart(float[] a, float[] b) {
        double s = 0.0;
        for (int i = 0; i < a.length; i++) {
            s += Math.abs(a[i] - b[i]);
        }
        return s * 255.0 / a.length;
    }

    private static final int[] WAYS = {-1, 0, 2, 5, 6, 7, 8};
    private static float[] best;
    private static double fsrOff;

    /** Part 11: how near each way of upscaling comes to the picture drawn at 150%, standing still, and how much it trembles; then a cart passing and turning, as pictures. */
    private static boolean upscaled(Minecraft mc, final WorldServer w) throws Exception {
        final int t = ticks++, n = (t - 100) / 40, at = (t - 100) % 40;
        if (t == 0) {
            pack(McplusShaderPack.BUILT_IN);
            time(mc, 6000);
            mc.gameSettings.limitFramerate = 0;
            mc.thePlayer.sendChatMessage("/tp 4.5 152 2.5");
            w.mcplusTasks.add(() -> {
                for (int x = -20; x <= 40; x++) {
                    for (int z = -4; z <= 40; z++) {
                        w.setBlock(x, 149, z, (x * 7 + z * 5) % 11 == 0 ? Block.blockGold.blockID : Block.stoneBrick.blockID, 0, 2);
                        for (int y = 150; y < 158; y++) {
                            w.setBlock(x, y, z, z == 16 && x % 5 == 0 ? Block.brick.blockID : z == 16 && y < 153 ? Block.fenceIron.blockID : 0, 0, 2);
                        }
                        if (z == 6) {
                            w.setBlock(x, 150, z, Block.rail.blockID, 1, 2);
                        } else if (z == 10 && x % 3 == 0) {
                            w.setBlock(x, 150, z, x % 2 == 0 ? Block.sapling.blockID : Block.torchWood.blockID, x % 2 == 0 ? 0 : 5, 2);
                        }
                    }
                }
            });
        }
        if (n < WAYS.length || t < 100) {
            look(mc, 4.5, 152.0, 2.5, 0.0F, 15.0F);
            mc.thePlayer.motionX = mc.thePlayer.motionY = mc.thePlayer.motionZ = 0.0;
            if (t >= 100 && at == 0) {
                McplusOptions.shaderQuality = WAYS[n] < 0 ? 150 : 100;
                McplusOptions.upscaling = Math.max(0, WAYS[n]);
                SEEN.clear();
            } else if (t >= 100 && at == 30) {
                want = 32;
            } else if (t >= 100 && at == 38) {
                float[] f = SEEN.get(SEEN.size() - 1);
                double trembles = Math.max(apart(f, SEEN.get(0)), apart(f, SEEN.get(1)));
                if (n == 0) {
                    best = f;
                } else {
                    double off = apart(f, best);
                    fsrOff = WAYS[n] == 2 ? off : fsrOff;
                    McplusAutoTest.testLine(String.format(java.util.Locale.ROOT, "  %s: off by %.2f, trembles %.3f", McplusUpscale.NAMES[WAYS[n]], off, trembles));
                    if (WAYS[n] >= McplusUpscale.GSR) {
                        check(McplusUpscale.NAMES[WAYS[n]] + " stands still" + (WAYS[n] == 6 ? " and is nearer the full picture than FSR 1" : ""), McplusUpscale.temporal() && trembles < 1.3 /* (nudged the wrong way: 1.6 to 3) */ && (WAYS[n] != 6 || off < fsrOff));
                    }
                }
                McplusAutoTest.wantShot = true;
            }
            return false;
        }
        int m = n - WAYS.length;
        McplusOptions.upscaling = 6;
        if (m == 0 && at == 0) {
            w.mcplusTasks.add(() -> {
                EntityMinecart c = EntityMinecart.createMinecart(w, -3.5, 150.5, 6.5, 0);
                c.motionX = 0.4;
                w.spawnEntityInWorld(c);
            });
        }
        float yaw = m == 1 ? at * 4.0F - 80.0F : 0.0F;
        if (m != 2 || at == 0) {
            look(mc, 4.5, 152.0, 2.5, yaw, 15.0F);
        }
        mc.thePlayer.motionX = m == 2 ? 0.25 : 0.0;
        mc.thePlayer.motionY = mc.thePlayer.motionZ = 0.0;
        if (m == 1) {
            mc.thePlayer.prevRotationYaw = yaw - 4.0F;
        }
        if (at == 20) {
            McplusAutoTest.wantShot = m < 3;
        }
        if (m == 3) {
            result("GSR 2, all of it");
            McplusOptions.upscaling = 0;
            return true;
        }
        return false;
    }

    /** Part 10 with -Dmcplus.temporal=true: each pixel's place in the last frame, standing, turning, walking, and of a cart that passes. */
    private static boolean motion(Minecraft mc, final WorldServer w) throws Exception {
        final int t = ticks++, n = (t - 100) / 30, at = (t - 100) % 30;
        if (t == 0) {
            pack(McplusShaderPack.BUILT_IN);
            time(mc, 6000);
            mc.gameSettings.limitFramerate = 0;
            mc.thePlayer.sendChatMessage("/tp 4.5 152 2.5");
            w.mcplusTasks.add(() -> {
                for (int x = -20; x <= 40; x++) {
                    for (int z = -4; z <= 40; z++) {
                        w.setBlock(x, 149, z, (x * 7 + z * 5) % 11 == 0 ? Block.blockGold.blockID : Block.stoneBrick.blockID, 0, 2);
                        for (int y = 150; y < 158; y++) {
                            w.setBlock(x, y, z, z == 16 && x % 5 == 0 ? Block.brick.blockID : 0, 0, 2);
                        }
                        if (z == 6) {
                            w.setBlock(x, 150, z, Block.rail.blockID, 1, 2);
                        }
                    }
                }
            });
        }
        double go = t < 100 ? 0 : at;
        if (n != 2 || at == 0) {
            look(mc, 4.5, 152.0, 2.5, n == 1 ? (float) go * 4.0F : 0.0F, 20.0F);
        }
        mc.thePlayer.motionX = n == 2 ? 0.3 : 0.0;
        mc.thePlayer.motionY = 0.0;
        if (n == 1) { // (smooth between two ticks, as when playing)
            mc.thePlayer.prevRotationYaw = (float) go * 4.0F - 4.0F;
        }
        if (t >= 100 && n == 3 && at == 0) {
            w.mcplusTasks.add(() -> {
                EntityMinecart c = EntityMinecart.createMinecart(w, 0.5, 150.5, 6.5, 0);
                c.motionX = 0.4;
                w.spawnEntityInWorld(c);
            });
        }
        if (t >= 100 && at == 14) {
            last = now = null;
            taking = true;
            turning = n == 1;
        } else if (t >= 100 && at == 20) {
            String what = new String[] {"standing", "turning", "walking", "a cart passing"}[n];
            boolean ok = now != null && last != null;
            double[] f = ok ? fits(n == 3) : new double[4];
            McplusAutoTest.testLine(String.format(java.util.Locale.ROOT, "  %s: off by %.2f; nudged the wrong way %.2f; not looking for its place %.2f; %.0f pixels, camera step %s", what, f[0], f[1], f[2], f[3], java.util.Arrays.toString(stepM)));
            check("each pixel's place in the last frame, " + what, ok && f[3] > 1000 && f[0] < f[1] && (n == 0 || f[0] < f[2] * 0.7));
            McplusAutoTest.wantShot = n == 3;
        }
        return n == 4;
    }

    private static final boolean WALK = Boolean.getBoolean("mcplus.walk");

    /** Part 7 with -Dmcplus.walk=true: the same, walking to and fro and turning once round, and what the graphics card spends its time on. */
    private static boolean walk(Minecraft mc, String which, int t, File settings) throws Exception {
        int n = t / 120, at = t % 120, k = n % which.length();
        double a = at / 100.0 * Math.PI * 2.0;
        String[] door = System.getProperty("mcplus.door", "").split(","); // x,z: so far to and fro, through a doorway, looking that way
        if (door.length == 2) {
            double dx = Double.parseDouble(door[0]), dz = Double.parseDouble(door[1]);
            mc.thePlayer.setPosition(stood[0] + dx * Math.sin(a * 2.0), stood[1], stood[2] + dz * Math.sin(a * 2.0));
            mc.thePlayer.rotationYaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        } else {
            mc.thePlayer.setPosition(stood[0] + 1.5 * Math.sin(a * 2.0), stood[1], stood[2]);
            mc.thePlayer.rotationYaw = (float) Math.toDegrees(a); // (from last tick's: smooth in between)
        }
        mc.thePlayer.rotationPitch = 12.0F;
        if (n == which.length() * 2) {
            times = null;
            settings.delete();
            if (own != null) {
                java.nio.file.Files.write(settings.toPath(), own);
            }
            return true;
        }
        if (at == 0) {
            times = new long[60000];
            setup(SETUPS[which.charAt(k) - '0'], settings);
        } else if (at == 19) {
            timesN = 0;
            java.util.Arrays.fill(SPENT, 0L);
            spentN = roughN = 0;
            java.util.Arrays.fill(JUMP, 0.0);
            java.util.Arrays.fill(JUMPS, 0);
            rough = lastDone = 0.0;
            timing = true;
            if (McplusHitch.ON) {
                McplusBenchmark.command(mc, "/benchmark");
            }
        } else if ((at == 40 || at == 80) && System.getProperty("mcplus.opens") != null) { // x,y,z: a door that opens and closes
            final int[] d = java.util.Arrays.stream(System.getProperty("mcplus.opens").split(",")).mapToInt(Integer::parseInt).toArray();
            final WorldServer w = mc.getIntegratedServer().worldServerForDimension(0);
            final boolean open = at == 40;
            w.mcplusTasks.add(() -> ((BlockDoor) Block.doorWood).onPoweredBlockChange(w, d[0], d[1], d[2], open));
        } else if (at == 40 || at == 80) { // a torch comes and goes
            final int x = MathHelper.floor_double(stood[0]) + 2, y = MathHelper.floor_double(stood[1]), z = MathHelper.floor_double(stood[2]), id = at == 40 ? Block.glowStone.blockID : 0;
            final WorldServer w = mc.getIntegratedServer().worldServerForDimension(0);
            McplusCastLight.late = "";
            McplusCastLight.since = 0L;
            w.mcplusTasks.add(() -> w.setBlock(x, y, z, id, 0, 3));
        } else if (at == 70 || at == 110) {
            McplusAutoTest.testLine("  shadows of a new or lost light after ms (of that finding out what is known):" + McplusCastLight.late);
        } else if (at == 119) {
            timing = false;
            if (McplusHitch.ON) {
                McplusBenchmark.command(mc, "/benchmark");
            }
            McplusAutoTest.testLine("  walk " + (McplusUpscale.on() ? McplusUpscale.NAMES[McplusOptions.upscaling] + (McplusUpscale.temporal() ? " (temporal) " : " ") : "") + String.join(" ", SETUPS[which.charAt(k) - '0']) + ": " + gaps(0));
            StringBuilder b = new StringBuilder();
            double all = 0.0;
            for (int i = 0; i < SPENT.length; i++) {
                double ms = SPENT[i] / 1.0E6 / Math.max(1, spentN);
                all += ms;
                b.append(ms < 0.02 ? "" : String.format(java.util.Locale.ROOT, ", %s %.2f", STEPS[i], ms));
            }
            McplusAutoTest.testLine(String.format(java.util.Locale.ROOT, "    graphics card %.2f ms%s; motion rough by %.2f ms, a frame differs from the last by %.2f with a tick, %.2f after it, else %.2f", all, b, rough / Math.max(1, roughN), JUMP[0] / Math.max(1, JUMPS[0]), JUMP[1] / Math.max(1, JUMPS[1]), JUMP[2] / Math.max(1, JUMPS[2])));
        }
        return false;
    }

    /** What mark() can say comes next: McplusShaderPack's kinds + 1, then the passes over the whole picture. */
    static final int SHADOW = 20, FINISH = 21, UPSCALE = 22, REST = 23, SWAP = 24;
    private static final String[] STEPS = new String[25];
    private static final long[] SPENT = new long[25];
    private static final int[][] QUERY = new int[5][512], NEXT = new int[5][512];
    private static final int[] QUERIES = new int[5];
    private static int spentN, ring;
    static boolean timing;
    /** Each frame's moment (what the things in it are drawn as of), and how evenly these follow the moments frames are finished: what looks rough. */
    private static final double[] MOMENT = new double[5];
    private static double lastMoment, lastDone, rough, lastGap;
    /** How much a frame's time on the screen differs from the one before: those in which the game ran a tick, those after one, all others. */
    private static final double[] JUMP = new double[3];
    private static final int[] JUMPS = new int[3];
    private static final boolean[] TICKED = new boolean[5];
    private static int roughN;

    static {
        for (int i = 0; i < 20; i++) {
            STEPS[i] = "kind " + (i - 1);
        }
        STEPS[0] = "other";
        STEPS[McplusShaderPack.TERRAIN + 1] = "land";
        STEPS[McplusShaderPack.ENTITIES + 1] = "mobs";
        STEPS[McplusShaderPack.BLOCK + 1] = "chests";
        STEPS[McplusShaderPack.HAND + 1] = "hand";
        STEPS[McplusShaderPack.WATER + 1] = "water";
        STEPS[McplusShaderPack.TEXTURED_LIT + 1] = "particles";
        STEPS[McplusShaderPack.SKY_BASIC + 1] = "sky";
        STEPS[McplusShaderPack.CLOUDS + 1] = "clouds";
        STEPS[SHADOW] = "shadow map";
        STEPS[FINISH] = "bloom, colours";
        STEPS[UPSCALE] = "antialiasing, upscaling";
        STEPS[REST] = "menus, rest";
        STEPS[SWAP] = "waiting";
    }

    /** From here on the graphics card draws this step (only while part 7 walks). */
    static void mark(int step) {
        if (timing && QUERIES[ring] < 512) {
            int i = QUERIES[ring]++;
            QUERY[ring][i] = QUERY[ring][i] != 0 ? QUERY[ring][i] : org.lwjgl.opengl.GL15.glGenQueries();
            NEXT[ring][i] = step;
            org.lwjgl.opengl.GL33.glQueryCounter(QUERY[ring][i], org.lwjgl.opengl.GL33.GL_TIMESTAMP);
        }
    }

    /** A new frame: reads the times of the one four frames back, done long since. */
    static void markFrame() {
        if (!timing) {
            java.util.Arrays.fill(QUERIES, 0);
            return;
        }
        mark(REST);
        ring = (ring + 1) % 5;
        long was = 0L;
        for (int i = 0; i < QUERIES[ring]; i++) {
            long now = org.lwjgl.opengl.GL33.glGetQueryObjecti64(QUERY[ring][i], org.lwjgl.opengl.GL15.GL_QUERY_RESULT);
            if (i > 0) {
                SPENT[NEXT[ring][i - 1]] += now - was;
            }
            was = now;
            if (NEXT[ring][i] == SWAP) {
                double done = now / 1.0E9;
                if (lastDone != 0.0) {
                    rough += Math.abs(done - lastDone - (MOMENT[ring] - lastMoment)) * 1000.0;
                    roughN++;
                    int k = TICKED[ring] ? 0 : TICKED[(ring + 4) % 5] ? 1 : 2;
                    JUMP[k] += Math.abs(done - lastDone - lastGap) * 1000.0;
                    JUMPS[k]++;
                    lastGap = done - lastDone;
                }
                lastDone = done;
                lastMoment = MOMENT[ring];
            }
        }
        double moment = Minecraft.getMinecraft().timer.mcplusTime();
        spentN += QUERIES[ring] > 0 ? 1 : 0;
        QUERIES[ring] = 0;
        MOMENT[ring] = moment;
        TICKED[ring] = Minecraft.getMinecraft().timer.elapsedTicks > 0;
    }

    /** Part 7, with .copyworld: how long a frame takes with each kind of ray tracing where the player last stood, looking four ways (-Dmcplus.at=x,y,z for elsewhere). */
    private static boolean places(Minecraft mc) throws Exception {
        File settings = new File(McplusShaderPack.folder(), McplusShaderPack.BUILT_IN + ".txt");
        String which = System.getProperty("mcplus.rays", "0123");
        int t = ticks++ - 200, n = t / 24, k = n % which.length(), way = n / which.length() % 4, round = n / which.length() / 4, at = t % 24;
        if (t == -200) {
            own = settings.isFile() ? java.nio.file.Files.readAllBytes(settings.toPath()) : null;
            took = new double[which.length()][4];
            String to = System.getProperty("mcplus.at");
            stood = to == null ? new double[] {mc.thePlayer.posX, mc.thePlayer.posY, mc.thePlayer.posZ} : java.util.Arrays.stream(to.split(",")).mapToDouble(Double::parseDouble).toArray();
            for (String s : System.getProperty("mcplus.say", "").split(";")) {
                if (!s.isEmpty()) {
                    mc.thePlayer.sendChatMessage(s);
                }
            }
            if (Boolean.getBoolean("mcplus.nether")) { // the spots are there; whatever .finds says in chat (/locate fortress) too
                mc.thePlayer.sendChatMessage("/warp nether");
            }
            if (to != null) {
                mc.thePlayer.sendChatMessage("/tp " + stood[0] + " " + stood[1] + " " + stood[2]);
            }
            pack(System.getProperty("mcplus.pack", McplusShaderPack.BUILT_IN));
            time(mc, Integer.getInteger("mcplus.time", 18000));
            mc.gameSettings.limitFramerate = 0;
            scene(mc);
        }
        if (WALK && t >= 0) {
            return walk(mc, which, t, settings);
        }
        if (System.getProperty("mcplus.spots") != null) { // x,y,z,yaw,pitch[,time];...: a picture from each, with the player's own settings
            String[] spots = System.getProperty("mcplus.spots").split(";");
            mc.gameSettings.hideGUI = Boolean.getBoolean("mcplus.clean"); // (pictures without the HUD and hand)
            mc.gameSettings.fovSetting = (Float.parseFloat(System.getProperty("mcplus.fov", String.valueOf(70.0F + mc.gameSettings.fovSetting * 40.0F))) - 70.0F) / 40.0F;
            int s = Math.max(0, t) / 40;
            if (s == spots.length) {
                McplusAutoTest.testLine("  bounced light: " + McplusBounce.rounds + " rounds, " + McplusBounce.ms + " ms the last, " + McplusBounce.placesN + " places; window rays " + McplusBounce.windowMs + " ms, " + McplusBounce.openings.size() + " windows");
                return true;
            }
            double[] v = java.util.Arrays.stream(spots[s].split(",")).mapToDouble(Double::parseDouble).toArray();
            look(mc, v[0], v[1], v[2], (float) v[3], (float) v[4]);
            if (t == 0 && System.getProperty("mcplus.place") != null) { // x,y,z,x2,y2,z2,block,data;...: boxes of blocks (block -1: a cow)
                World w = mc.getIntegratedServer().worldServerForDimension(mc.thePlayer.dimension);
                for (String p : System.getProperty("mcplus.place").split(";")) {
                    int[] b = java.util.Arrays.stream(p.split(",")).mapToInt(Integer::parseInt).toArray();
                    if (b[6] < 0) {
                        EntityCow cow = new EntityCow(w);
                        cow.setLocationAndAngles(b[0] + 0.5, b[1], b[2] + 0.5, 90.0F, 0.0F);
                        w.spawnEntityInWorld(b[6] == -2 ? new EntityMinecartEmpty(w, b[0] + 0.5, b[1] + 0.5, b[2] + 0.5) : cow); // (-2: a minecart)
                        continue;
                    }
                    for (int x = b[0]; x <= b[3]; x++) {
                        for (int y = b[1]; y <= b[4]; y++) {
                            for (int z = b[2]; z <= b[5]; z++) {
                                w.setBlock(x, y, z, b[6], b[7], 3);
                            }
                        }
                    }
                }
            }
            if (v.length > 5 && t % 40 == 0) { // a sixth number: the time of day
                time(mc, (int) v[5]);
            }
            float spin = Float.parseFloat(System.getProperty("mcplus.spin", "0")); // degrees a tick, there when the picture is taken
            double slide = Double.parseDouble(System.getProperty("mcplus.slide", "0")) * (t % 40 - 34); // blocks a tick, to the side
            if (slide != 0.0) {
                mc.gameSettings.limitFramerate = Integer.getInteger("mcplus.limit", 0) > 0 ? 1 : 0;
                McplusOptions.maxFps = Integer.getInteger("mcplus.limit", McplusOptions.maxFps);
                look(mc, v[0] + Math.cos(Math.toRadians(v[3])) * slide, v[1], v[2] + Math.sin(Math.toRadians(v[3])) * slide, (float) v[3], (float) v[4]);
                double step = Double.parseDouble(System.getProperty("mcplus.slide"));
                mc.thePlayer.prevPosX = mc.thePlayer.lastTickPosX = mc.thePlayer.posX - Math.cos(Math.toRadians(v[3])) * step;
                mc.thePlayer.prevPosZ = mc.thePlayer.lastTickPosZ = mc.thePlayer.posZ - Math.sin(Math.toRadians(v[3])) * step;
            }
            mc.thePlayer.rotationYaw += spin * (t % 40 - 34);
            mc.thePlayer.prevRotationYaw = mc.thePlayer.rotationYaw - spin;
            mc.thePlayer.renderYawOffset = mc.thePlayer.prevRenderYawOffset = (float) v[3];
            McplusAutoTest.wantShot = t % 40 == 34;
            return false;
        }
        look(mc, stood[0], stood[1], stood[2], (t < 0 ? 0 : way) * 90.0F + 30.0F, 12.0F);
        if (t < 0) {
            return false;
        }
        if (round == 2) {
            for (int i = 0; i < which.length(); i++) {
                McplusAutoTest.testLine(String.format(java.util.Locale.ROOT, "  place %s: %.2f %.2f %.2f %.2f ms", String.join(" ", SETUPS[which.charAt(i) - '0']), took[i][0] / 2.0, took[i][1] / 2.0, took[i][2] / 2.0, took[i][3] / 2.0));
            }
            McplusAutoTest.testLine("  wrongly dark: " + McplusCastLight.wrong(stood[0], stood[1], stood[2]));
            McplusAutoTest.testLine("  place has " + McplusCastLight.lampCount + " lamps, lit " + McplusCastLight.knownLit + ", dark " + McplusCastLight.knownDark + ", edge " + McplusCastLight.knownEdge + ", " + McplusCastLight.mobCount + " mobs traced of " + mc.theWorld.loadedEntityList.size() + " entities, " + McplusDynamicLight.count + " dynamic lights");
            settings.delete();
            if (own != null) {
                java.nio.file.Files.write(settings.toPath(), own);
            }
            return true;
        }
        if (at == 0) {
            setup(SETUPS[which.charAt(k) - '0'], settings);
        } else if (at == 10) {
            GL11.glFinish();
            frames = 0;
            rayFrom = System.nanoTime();
        } else if (at == 22) {
            GL11.glFinish();
            took[k][way] += (System.nanoTime() - rayFrom) / 1.0E6 / Math.max(1, frames);
            McplusAutoTest.wantShot = round == 0 && k == which.length() - 1;
        }
        return false;
    }

    /** mcplus.blocks: boxes of blocks "x0,y0,z0,x1,y1,z1,id,data;..." or "cart,x,y,z"; mcplus.hold: an item; mcplus.dim: another dimension. */
    private static void scene(Minecraft mc) {
        final net.minecraft.server.MinecraftServer server = net.minecraft.server.MinecraftServer.getServer();
        final int dim = Integer.getInteger("mcplus.dim", 0), hold = Integer.getInteger("mcplus.hold", -1);
        final String blocks = System.getProperty("mcplus.blocks");
        final EntityPlayerMP p = (EntityPlayerMP) server.getConfigurationManager().playerEntityList.get(0);
        for (String s : System.getProperty("mcplus.say", "").split(";")) {
            if (!s.isEmpty()) {
                mc.thePlayer.sendChatMessage(s);
            }
        }
        mc.gameSettings.thirdPersonView = Integer.getInteger("mcplus.third", 0);
        KeyBinding.setKeyBindState(mc.gameSettings.keyBindSneak.keyCode, Boolean.getBoolean("mcplus.sneak"));
        if (dim != 0) {
            p.travelToDimension(dim);
        }
        if (hold >= 0) {
            p.inventory.mainInventory[p.inventory.currentItem] = hold == 0 ? null : new ItemStack(hold, 1, 0);
            mc.thePlayer.inventory.mainInventory[mc.thePlayer.inventory.currentItem] = hold == 0 ? null : new ItemStack(hold, 1, 0);
        }
        for (String s : blocks == null ? new String[0] : blocks.split(";")) {
            String[] v = s.split(",");
            WorldServer w = server.worldServers[0];
            if (v[0].equals("painting")) { // 1x2, on this block's side v[4]
                Entity c = new EntityPainting(w, Integer.parseInt(v[1]), Integer.parseInt(v[2]), Integer.parseInt(v[3]), Integer.parseInt(v[4]), "Wanderer");
                w.mcplusTasks.add(() -> w.spawnEntityInWorld(c));
                continue;
            } else if (v[0].equals("cart")) {
                Entity c = EntityMinecart.createMinecart(w, Double.parseDouble(v[1]), Double.parseDouble(v[2]), Double.parseDouble(v[3]), 0);
                c.forceSpawn = true;
                w.mcplusTasks.add(() -> w.spawnEntityInWorld(c));
                continue;
            }
            int[] n = java.util.Arrays.stream(v).mapToInt(Integer::parseInt).toArray();
            for (int x = n[0]; x <= n[3]; x++) {
                for (int y = n[1]; y <= n[4]; y++) {
                    for (int z = n[2]; z <= n[5]; z++) {
                        w.setBlock(x, y, z, n[6], n[7], 2);
                    }
                }
            }
        }
    }

    private static final String[] STATES = {"off", "built-in", "built-in without shadows"};
    private static final int ROUNDS = Integer.getInteger("mcplus.rounds", 4);
    private static final double[][] MS = new double[3][ROUNDS];
    private static long from;
    private static int frames;
    private static byte[] own;
    private static int aa;

    /** Counts frames (called for each one). */
    static void frame() {
        frames++;
    }

    /** Each time a frame is shown. */
    static void shown() {
        if (times != null && timesN < times.length) {
            times[timesN++] = System.nanoTime();
        }
    }

    /** Self-test (.shaderfps): shaders off and on in turns over the same land, four rounds. */
    static boolean speed(Minecraft mc) throws Exception {
        mc.thePlayer.capabilities.isFlying = true;
        mc.thePlayer.motionY = 0.0;
        File settings = new File(McplusShaderPack.folder(), McplusShaderPack.BUILT_IN + ".txt"); // the player's: put back at the end
        if (ticks == 0) {
            own = settings.isFile() ? java.nio.file.Files.readAllBytes(settings.toPath()) : null;
            mc.thePlayer.sendChatMessage("/tp 0.5 120 0.5");
            mc.thePlayer.sendChatMessage("/time set 3000");
            mc.thePlayer.sendChatMessage("/weather clear");
            mc.gameSettings.limitFramerate = 0;
            mc.gameSettings.mcplusRenderChunks = 32; // (not -Rd: that is the old 0-3 setting, and more than 3 draws everything black)
            mc.gameSettings.sendSettingsToServer();
        }
        look(mc, 0.5, Math.max(95.0, mc.theWorld.getHeightValue(0, 0) + 20.0), 0.5, 30.0F, 15.0F); // (95 can be inside a hill)
        if (ticks == 280) {
            check("over the land, y " + mc.thePlayer.posY + ", height " + mc.theWorld.getHeightValue(0, 0), mc.thePlayer.posY > 64.0 && mc.theWorld.getHeightValue(0, 0) > 0);
        }
        int t = ticks++ - 500; // the land loads first
        if (t < 0) {
            return false;
        }
        int state = t / 90 % 3, round = t / 270;
        if (t % 90 == 0) {
            McplusShaderPack p = new McplusShaderPack(McplusShaderPack.BUILT_IN);
            p.options.get("SHADOWS").value = String.valueOf(state != 2);
            p.saveOptions();
            pack(state == 0 ? "" : McplusShaderPack.BUILT_IN);
        } else if (t % 90 == 60) {
            from = System.nanoTime();
            frames = 0;
        } else if (t % 90 == 88) {
            MS[state][round] = (System.nanoTime() - from) / 1.0E6 / frames;
            if (round == ROUNDS - 1) {
                McplusAutoTest.wantShot = true;
            }
        } else if (t % 90 == 89 && round == ROUNDS - 1 && state == 2) {
            for (int s = 0; s < 3; s++) {
                StringBuilder b = new StringBuilder("  " + STATES[s] + ", ms per frame:");
                double sum = 0.0;
                for (double m : MS[s]) {
                    b.append(String.format(java.util.Locale.ROOT, " %.2f", m));
                    sum += m;
                }
                McplusAutoTest.testLine(b + String.format(java.util.Locale.ROOT, " = %.0f FPS", 1000.0 * ROUNDS / sum) + (McplusChunkVbo.portals ? ", portals" : ""));
            }
            pack("");
            if (own == null) {
                settings.delete();
            } else {
                java.nio.file.Files.write(settings.toPath(), own);
            }
            return true;
        }
        return false;
    }

    private static void silver(String... namesAndValues) throws Exception {
        new File(McplusShaderPack.folder(), McplusShaderPack.BUILT_IN + ".txt").delete(); // (kept in own)
        McplusShaderPack p = new McplusShaderPack(McplusShaderPack.BUILT_IN);
        for (int i = 0; i < namesAndValues.length; i += 2) {
            p.options.get(namesAndValues[i]).value = namesAndValues[i + 1];
        }
        p.saveOptions();
        McplusShaderWorld.changed();
    }

    private static float gamma;

    private static void time(Minecraft mc, int at) {
        mc.thePlayer.sendChatMessage("/time set " + at);
    }

    /** Self-test (.shaders with -Dmcplus.part=3): brightness by day, light colours, dusk, portals, inside lava, Quick Settings. */
    private static boolean round4(Minecraft mc, final WorldServer w) throws Exception {
        File settings = new File(McplusShaderPack.folder(), McplusShaderPack.BUILT_IN + ".txt");
        int t = ticks++;
        if (t < 300) {
            look(mc, 0.5, 110.0, 0.5, 30.0F, 25.0F); // the land
        } else if (t < 428) {
            look(mc, 20.5, 161.0, 6.5, 0.0F, 42.0F); // a row of lights
        } else if (t < 460) {
            look(mc, 20.5, 151.62, 34.5, 0.0F, 25.0F); // away from them
        } else if (t < 540) {
            look(mc, 43.0, 152.5, 8.5 + (t % 4) * 0.01, 0.0F, 18.0F); // a portal, a spider
        } else if (t < 580) {
            look(mc, 74.5, 151.0, 10.5, 0.0F, 20.0F); // in lava
        } else if (t < 800) {
            look(mc, 0.5, 118.0, 0.5, t < 640 || t >= 700 ? 0.0F : t < 670 ? 90.0F : -45.0F, -8.0F); // dusk (the sun sets in the west, 90)
        }
        boolean shot = false;
        switch (t) {
            case 0:
                own = settings.isFile() ? java.nio.file.Files.readAllBytes(settings.toPath()) : null;
                silver();
                gamma = mc.gameSettings.gammaSetting;
                mc.gameSettings.gammaSetting = 0.0F;
                pack(McplusShaderPack.BUILT_IN);
                mc.thePlayer.sendChatMessage("/tp 0.5 110 0.5");
                time(mc, 1000);
                mc.thePlayer.sendChatMessage("/weather clear");
                mc.thePlayer.inventory.setInventorySlotContents(0, null);
                mc.thePlayer.inventory.currentItem = 0;
                break;
            case 160:
                shot = true;
                result("day at Moody");
                break;
            case 165:
                mc.gameSettings.gammaSetting = 1.0F;
                break;
            case 185:
                shot = true;
                break;
            case 190:
                mc.gameSettings.gammaSetting = 0.0F;
                pack("");
                break;
            case 240:
                shot = true;
                break;
            case 245:
                pack(McplusShaderPack.BUILT_IN);
                time(mc, 18000);
                w.mcplusTasks.add(() -> {
                    for (int x = 0; x <= 80; x++) {
                        for (int z = 6; z <= 46; z++) {
                            w.setBlock(x, 149, z, Block.grass.blockID, 0, 2);
                            for (int y = 150; y < 172; y++) {
                                w.setBlock(x, y, z, 0, 0, 2);
                            }
                        }
                    }
                    int[] lights = {Block.pumpkinLantern.blockID, Block.lavaStill.blockID, Block.torchWood.blockID, Block.glowStone.blockID, Block.redstoneLampActive.blockID, Block.beacon.blockID};
                    for (int i = 0; i < 6; i++) {
                        w.setBlock(3 + i * 7, i == 1 ? 149 : 150, 16, lights[i], i == 2 ? 5 : 0, 2);
                        w.setBlock(3 + i * 7, i == 1 ? 149 : 150, 16, lights[i], i == 2 ? 5 : 0, 3);
                    }
                    w.setBlock(31, 149, 16, Block.blockRedstone.blockID, 0, 3);
                    w.setBlock(31, 150, 16, Block.redstoneLampActive.blockID, 0, 3);
                    for (int x = 38; x < 44; x++) {
                        for (int y = 150; y < 155; y++) {
                            boolean in = x > 39 && x < 42 && y > 150 && y < 154;
                            if (x > 38 && x < 43) {
                                w.setBlock(x, y, 12, in ? Block.portal.blockID : Block.obsidian.blockID, 0, 2);
                            }
                        }
                    }
                    for (int x = 72; x < 78; x++) {
                        for (int z = 8; z < 18; z++) {
                            for (int y = 150; y < 155; y++) {
                                w.setBlock(x, y, z, z > 14 && (x + y) % 3 != 0 ? Block.stoneBrick.blockID : Block.lavaStill.blockID, 0, 2);
                            }
                        }
                    }
                });
                break;
            case 295:
                shot = true;
                result("night at Moody");
                break;
            case 300:
                mc.thePlayer.sendChatMessage("/tp 20.5 158 4.5");
                break;
            case 350:
                shot = true;
                result("light colours");
                break;
            case 352:
                pack("");
                break;
            case 395:
                shot = true;
                pack(McplusShaderPack.BUILT_IN);
                break;
            case 400:
                mc.thePlayer.inventory.setInventorySlotContents(0, new ItemStack(Item.bucketLava));
                break;
            case 425:
                shot = true;
                result("a held lava bucket");
                break;
            case 428:
                for (int i = 0; i < 5; i++) {
                    ItemStack s = new ItemStack(new Item[] {Item.swordDiamond, Item.bootsDiamond, Item.legsDiamond, Item.plateDiamond, Item.helmetDiamond}[i]);
                    s.addEnchantment(Enchantment.unbreaking, 1);
                    mc.thePlayer.inventory.setInventorySlotContents(i == 0 ? 0 : 35 + i, s);
                }
                break;
            case 455:
                shot = true;
                result("enchanted gear");
                break;
            case 460:
                for (int i = 0; i < 5; i++) {
                    mc.thePlayer.inventory.setInventorySlotContents(i == 0 ? 0 : 35 + i, null);
                }
                mc.thePlayer.sendChatMessage("/tp 40.5 151.5 8.5");
                w.mcplusTasks.add(() -> {
                    EntitySpider s = new EntitySpider(w);
                    s.setLocationAndAngles(45.0, 150.0, 12.5, 180.0F, 0.0F);
                    s.addPotionEffect(new PotionEffect(Potion.moveSlowdown.id, 9999, 100));
                    w.spawnEntityInWorld(s);
                });
                break;
            case 500:
            case 503:
            case 506:
            case 509:
                shot = true;
                break;
            case 520:
                pack("");
                break;
            case 535:
                shot = true;
                pack(McplusShaderPack.BUILT_IN);
                break;
            case 540:
                mc.thePlayer.sendChatMessage("/tp 74.5 151 10.5");
                break;
            case 575:
                shot = true;
                result("inside lava");
                break;
            case 580:
                mc.thePlayer.sendChatMessage("/tp 0.5 118 0.5");
                time(mc, 12800);
                break;
            case 638:
            case 668:
            case 698:
                shot = true;
                result("dusk");
                break;
            case 700:
                time(mc, 13300);
                break;
            case 730:
                shot = true;
                pack("");
                time(mc, 12800);
                break;
            case 775:
                shot = true;
                result("dusk without shaders");
                break;
            case 800:
                McplusOptionPages.applyLook(0);
                check("Vanilla look", McplusOptionPages.hasLook(0) && !McplusOptions.colouredLight && !McplusShaderWorld.on());
                McplusOptionPages.applyLook(1);
                check("Enhanced look", McplusOptionPages.hasLook(1) && !McplusOptionPages.hasLook(0) && McplusOptions.modernHorse);
                String packs = McplusOptions.resourcePacks;
                McplusOptionPages.applyLook(2);
                check("Beta look", McplusOptionPages.hasLook(2) && !McplusShaderWorld.on() && McplusOptions.betaChests && McplusDlc.goldenDays(mc) == McplusOptions.resourcePacks.endsWith("Golden Days.zip"));
                McplusOptionPages.applyLook(1);
                check("Beta look off", McplusOptionPages.hasLook(1) && !McplusOptions.alphaStars && packs.equals(McplusOptions.resourcePacks));
                mc.displayGuiScreen(McplusOptionPages.misc(null));
                break;
            case 830:
                shot = true;
                result("Enhanced");
                break;
            case 832:
                McplusOptionPages.applyPreset(3);
                check("Fancy has shaders (" + McplusOptionPages.presetName() + ")", !McplusOptions.shaderPack.isEmpty() && McplusOptionPages.presetName().equals("Fancy"));
                McplusOptionPages.applyPreset(1);
                check("Normal has coloured light, no shaders", McplusOptions.shaderPack.isEmpty() && McplusOptions.colouredLight);
                silver("bloom", "100.0");
                mc.displayGuiScreen(McplusOptionPages.shaderSettings(null, McplusShaderPack.BUILT_IN));
                McplusMouse.setPosition(mc.displayWidth / 2, mc.displayHeight * 605 / 1000);
                break;
            case 860:
                shot = true;
                break;
            case 863:
                ((GuiMcplusOptions) mc.currentScreen).options.get(((GuiMcplusOptions) mc.currentScreen).options.size() - 1).click(mc, mc.currentScreen, 1);
                check("Reset to Defaults", new McplusShaderPack(McplusShaderPack.BUILT_IN).options.get("bloom").value.equals("50.0")); // (antialiasing is on the Performance page)
                mc.displayGuiScreen(new GuiVideoSettings(null, mc.gameSettings));
                break;
            case 885:
                shot = true;
                break;
            case 890:
                mc.displayGuiScreen(null);
                mc.gameSettings.gammaSetting = gamma;
                pack("");
                break;
            case 900:
                result("off at the end");
                settings.delete();
                if (own != null) {
                    java.nio.file.Files.write(settings.toPath(), own);
                }
                return true;
        }
        if (shot) {
            McplusAutoTest.wantShot = true;
        }
        return false;
    }

    /** Self-test (.shaders with -Dmcplus.part=5): lights of two colours, bars, a cage, mobs and held lights before lamps, a portal, isometric lava. */
    private static boolean round6(Minecraft mc, final WorldServer w) throws Exception {
        File settings = new File(McplusShaderPack.folder(), McplusShaderPack.BUILT_IN + ".txt");
        int t = ticks++, n = (t - 80) / 60, at = (t - 80) % 60;
        double[][] views = {{4.5, 151.7, 11.6, 0, 8}, {4.5, 152.2, 13.0, 0, 40}, {23.5, 151.7, 12.5, -20, 12}, {25.5, 152.2, 19.0, 180, 35}, {42.0, 151.7, 12.5, -30, 25},
            {63.0, 152.0, 9.0, 0, 28}, {70.5, 151.7, 9.0, 0, 20}, {92.0, 151.7, 8.0, 0, 0}, {110.5, 150.2, 14.5, 0, 0}, {110.5, 150.2, 14.5, 0, 0}};
        if (t >= 80 && "6".equals(System.getProperty("mcplus.part"))) {
            if (raySpeed(mc, w, t - 80)) {
                t = 80 + views.length * 60;
                n = views.length;
            } else {
                return false;
            }
        } else if (t >= 80 && n < views.length) {
            look(mc, views[n][0], views[n][1], views[n][2], (float) views[n][3], (float) views[n][4]);
        } else if (t < 80) {
            look(mc, 40.5, 158.0, 4.0, 0, 40);
        }
        if (t == 0) {
            own = settings.isFile() ? java.nio.file.Files.readAllBytes(settings.toPath()) : null;
            silver("CAST_LIGHT", "true");
            gamma = mc.gameSettings.gammaSetting;
            mc.gameSettings.gammaSetting = 0.5F;
            pack(McplusShaderPack.BUILT_IN);
            mc.thePlayer.sendChatMessage("/tp 40.5 158 4");
            mc.thePlayer.sendChatMessage("/weather clear");
            time(mc, 18000);
            mc.thePlayer.sendChatMessage("/gamerule doMobSpawning false");
            mc.gameSettings.limitFramerate = 0;
            mc.thePlayer.inventory.setInventorySlotContents(0, null);
            mc.thePlayer.inventory.currentItem = 0;
            w.mcplusTasks.add(() -> {
                for (Object o : w.loadedEntityList) {
                    if (o instanceof EntityLiving) {
                        ((Entity) o).setDead();
                    }
                }
                for (int x = -4; x <= 125; x++) {
                    for (int z = 2; z <= 30; z++) {
                        w.setBlock(x, 149, z, Block.stone.blockID, 0, 2);
                        for (int y = 150; y < 160; y++) {
                            boolean room = z >= 10 && z <= 22 && y <= 153 && (x >= 0 && x <= 8 || x >= 20 && x <= 30 || x >= 40 && x <= 48);
                            boolean wall = room && (z == 10 || z == 22 || y == 153 || x == 0 || x == 8 || x == 20 || x == 30 || x == 40 || x == 48);
                            w.setBlock(x, y, z, wall || room && x == 4 && z > 15 ? Block.stone.blockID : 0, 0, 2);
                        }
                    }
                }
                for (int i = 0; i < 9; i++) { // glowstone and redstone lamps at the ends of two passages
                    w.setBlock(1 + i % 3, 150 + i / 3, 22, Block.glowStone.blockID, 0, 2);
                    w.setBlock(5 + i % 3, 150 + i / 3, 23, Block.blockRedstone.blockID, 0, 2);
                    w.setBlock(5 + i % 3, 150 + i / 3, 22, Block.redstoneLampActive.blockID, 0, 2);
                    w.setBlock(24 + i % 3, 150 + i / 3, 21, Block.lavaStill.blockID, 0, 2); // lava behind bars
                    w.setBlock(24 + i % 3, 150 + i / 3, 20, Block.fenceIron.blockID, 0, 2);
                    w.setBlock(23 + i % 2 * 4, 150 + i / 3, 21, Block.stone.blockID, 0, 2);
                }
                w.setBlock(44, 154, 16, Block.glowStone.blockID, 0, 2); // a lamp over a cage in the ceiling
                w.setBlock(44, 153, 16, Block.mobSpawner.blockID, 0, 2);
                for (int i = 0; i < 4; i++) {
                    w.setBlock(i < 2 ? 43 + i * 2 : 44, 154, i < 2 ? 16 : 11 + i * 2, Block.stone.blockID, 0, 2);
                }
                w.setBlock(63, 150, 15, Block.glowStone.blockID, 0, 2);
                w.setBlock(72, 150, 12, Block.fence.blockID, 0, 2);
                w.setBlock(70, 150, 13, Block.fence.blockID, 0, 2);
                w.setBlock(68, 150, 12, Block.fenceIron.blockID, 0, 2);
                for (int i = 0; i < 20; i++) {
                    int x = i % 4, y = i / 4;
                    boolean frame = x == 0 || x == 3 || y == 0 || y == 4;
                    w.setBlock(90 + x, 150 + y, 13, frame ? Block.obsidian.blockID : Block.portal.blockID, 0, 2);
                }
                for (int i = 0; i < 60; i++) { // lava: pools, one a step down, a stream
                    w.setBlock(104 + i % 6, 149 - i / 30, 8 + i % 30 / 6, Block.lavaStill.blockID, 0, 2);
                }
                w.setBlock(116, 153, 16, Block.stone.blockID, 0, 2);
                w.setBlock(117, 153, 16, Block.lavaMoving.blockID, 0, 3);
            });
        } else if (t >= 80 && n < views.length) {
            if (at == 0) {
                mc.thePlayer.sendChatMessage("/tp " + views[n][0] + " " + views[n][1] + " " + views[n][2]);
                mc.thePlayer.inventory.setInventorySlotContents(0, n == 6 ? new ItemStack(Block.torchWood) : null);
                if (n == 5) {
                    w.mcplusTasks.add(() -> {
                        EntityLiving[] mobs = {new EntityVillager(w), new EntityPig(w), new EntityCow(w)}; // (hostile ones vanish on Peaceful)
                        for (int i = 0; i < 3; i++) {
                            mobs[i].setLocationAndAngles(61.0 + i * 2.2, 150.0, 13.0 - i % 2, 30.0F, 0.0F);
                            w.spawnEntityInWorld(mobs[i]);
                        }
                    });
                } else if (n == 8) {
                    time(mc, 6000);
                    mc.displayGuiScreen(new GuiMcplusIso(null));
                } else if (n == 9) {
                    pack("");
                }
            } else if (n == 9 && at == 20) {
                mc.displayGuiScreen(McplusOptionPages.shaderSettings(null, McplusShaderPack.BUILT_IN));
                ((GuiMcplusOptions) mc.currentScreen).mcplusScroll(-1000);
            } else if (at == (n == 5 ? 20 : 50)) {
                McplusAutoTest.wantShot = true;
                result("lights " + n + " (" + McplusCastLight.lampCount + " lamps, " + McplusCastLight.shapesMade + " shapes, " + McplusCastLight.mobCount + " mobs)");
                if (n == 0) {
                    pages(mc);
                    check("a wall of lamps is one light: " + McplusCastLight.near(2.5, 151.5, 21.7), McplusCastLight.near(2.5, 151.5, 21.7).equals("2.5 151.5 21.7 level 15.0"));
                } else if (n == 5) {
                    check("mobs before a lamp", McplusCastLight.mobCount >= 3);
                    check("open air to a lamp is known", McplusCastLight.clear(64, 152, 5, 63.5F, 154.5F, 5.5F, 0.1F, 0.1F, 0.1F) && !McplusCastLight.hidden(64, 152, 5, 63.5F, 154.5F, 5.5F, 0.1F, 0.1F, 0.1F));
                    check("a floor between hides it", McplusCastLight.hidden(64, 150, 5, 64.5F, 147.5F, 5.5F, 0.1F, 0.1F, 0.1F) && !McplusCastLight.clear(64, 150, 5, 64.5F, 147.5F, 5.5F, 0.1F, 0.1F, 0.1F));
                }
            }
        } else if (t == 80 + views.length * 60) {
            mc.displayGuiScreen(null);
            mc.gameSettings.gammaSetting = gamma;
            settings.delete();
            if (own != null) {
                java.nio.file.Files.write(settings.toPath(), own);
            }
            return true;
        }
        return false;
    }

    /** Self-test (.shaders with -Dmcplus.part=4): traced lamp light, void fog, the shine and light of enchantments, plants in shade. */
    private static boolean round5(Minecraft mc, final WorldServer w) throws Exception {
        File settings = new File(McplusShaderPack.folder(), McplusShaderPack.BUILT_IN + ".txt");
        int t = ticks++;
        double[][] views = {{4.5, 156.5, 4.0, 0, 48}, {18.5, 154.0, 5.0, 0, 35}, {32.5, 151.7, 13.5, 0, 8}, {46.5, 153.5, 6.5, 0, 28}, {60.5, 156.0, 5.0, 0, 35}};
        int v = t < 60 ? 0 : t < 460 ? (t - 60) / 80 : t < 620 ? 5 : 6;
        if (v < 5) {
            look(mc, views[v][0], views[v][1], views[v][2], (float) views[v][3], (float) views[v][4]);
        } else if (v == 5) {
            look(mc, 75.5, t < 540 ? 151.7 : 152.6, 10.5, 0.0F, t < 540 ? 20.0F : 30.0F);
        } else {
            look(mc, 0.5, 6.0, 0.5, 0.0F, 10.0F);
        }
        boolean shot = false;
        if (t == 0) {
            own = settings.isFile() ? java.nio.file.Files.readAllBytes(settings.toPath()) : null;
            silver("CAST_LIGHT", "true");
            gamma = mc.gameSettings.gammaSetting;
            mc.gameSettings.gammaSetting = 0.0F;
            pack(McplusShaderPack.BUILT_IN);
            mc.thePlayer.sendChatMessage("/tp 4.5 156.5 4");
            mc.thePlayer.sendChatMessage("/weather clear");
            time(mc, 18000);
            mc.thePlayer.inventory.setInventorySlotContents(0, null);
            mc.thePlayer.inventory.currentItem = 0;
            w.mcplusTasks.add(() -> {
                for (int x = -4; x <= 90; x++) {
                    for (int z = 2; z <= 30; z++) {
                        w.setBlock(x, 149, z, Block.stone.blockID, 0, 2);
                        for (int y = 150; y < 175; y++) {
                            w.setBlock(x, y, z, 0, 0, 2);
                        }
                    }
                }
                for (int i = 0; i < 25; i++) { // lamps in a pen of fences
                    int x = 2 + i % 5, z = 8 + i / 5;
                    if (x == 2 || x == 6 || z == 8 || z == 12) {
                        w.setBlock(x, 150, z, Block.fence.blockID, 0, 3);
                    }
                }
                w.setBlock(4, 151, 10, Block.glowStone.blockID, 0, 3);
                w.setBlock(4, 150, 10, Block.fence.blockID, 0, 3);
                for (int x = 15; x < 22; x++) { // a wall of bars, stairs and leaves before a torch
                    w.setBlock(x, 150, 11, x < 18 ? Block.fenceIron.blockID : x < 20 ? Block.stairsWoodOak.blockID : Block.leaves.blockID, x < 20 ? 0 : 4, 3);
                    w.setBlock(x, 151, 11, x < 18 ? Block.fenceIron.blockID : x == 21 ? Block.leaves.blockID : 0, x < 20 ? 0 : 4, 3);
                }
                w.setBlock(18, 150, 13, Block.torchWood.blockID, 5, 3);
                for (int x = 28; x < 38; x++) { // a room with a torch round the corner
                    for (int z = 12; z < 24; z++) {
                        for (int y = 150; y < 154; y++) {
                            w.setBlock(x, y, z, x == 28 || x == 37 || z == 23 || y == 153 || z == 18 && x > 32 ? Block.stoneBrick.blockID : 0, 0, 2);
                        }
                    }
                }
                w.setBlock(35, 151, 19, Block.torchWood.blockID, 3, 3);
                w.setBlock(45, 150, 11, Block.pumpkinLantern.blockID, 0, 3); // two colours, posts between
                w.setBlock(49, 150, 13, Block.beacon.blockID, 0, 3);
                w.setBlock(47, 150, 11, Block.fence.blockID, 0, 3);
                w.setBlock(46, 150, 9, Block.fence.blockID, 0, 3);
                for (int x = 56; x < 66; x++) { // lava in the floor, a lamp in the floor
                    for (int z = 9; z < 17; z++) {
                        w.setBlock(x, 149, z, x < 60 && x > 56 && z > 10 && z < 15 ? Block.lavaStill.blockID : x == 63 && z == 12 ? Block.glowStone.blockID : Block.stone.blockID, 0, 2);
                    }
                }
                w.setBlock(61, 150, 12, Block.stone.blockID, 0, 3);
                w.setBlock(63, 150, 14, Block.doorIron.blockID, 0, 2);
            });
        } else if (v < 5 && t >= 60) {
            int at = (t - 60) % 80;
            if (at == 0) {
                mc.thePlayer.sendChatMessage("/tp " + views[v][0] + " " + views[v][1] + " " + views[v][2]);
                silver("CAST_LIGHT", "true");
            } else if (at == 52) {
                shot = true;
                result("traced light " + v + " (" + McplusCastLight.lampCount + " lamps, " + McplusCastLight.shapesMade + " shapes)");
                if (v == 4) {
                    McplusAutoTest.testLine("  floor lamp at 63.5 149.5 12.5: " + McplusCastLight.near(63.5, 150.3, 12.5) + "; lava: " + McplusCastLight.near(58.5, 150.3, 12.5));
                    check("lamps in the floor shine from above it", McplusCastLight.near(63.5, 150.3, 12.5).startsWith("63.5 150.3") && McplusCastLight.near(58.5, 150.3, 12.5).contains(" 150.3 "));
                }
                check("lamps found", McplusCastLight.lampCount > 0 && McplusCastLight.shapesMade > 0);
            } else if (at == 54) {
                silver();
            } else if (at == 78) {
                shot = true;
                result("without " + v);
            }
        } else if (t == 460) {
            mc.thePlayer.sendChatMessage("/tp 75.5 151.7 10.5");
            for (int i = 0; i < 5; i++) {
                ItemStack s = new ItemStack(new Item[] {Item.swordDiamond, Item.bootsDiamond, Item.legsDiamond, Item.plateDiamond, Item.helmetDiamond}[i]);
                s.addEnchantment(Enchantment.unbreaking, 1);
                mc.thePlayer.inventory.setInventorySlotContents(i == 0 ? 0 : 35 + i, s);
            }
        } else if (t == 500 || t == 515) {
            shot = true;
            result("enchanted gear");
            mc.gameSettings.thirdPersonView = t == 500 ? 2 : 0;
        } else if (t == 518) {
            for (int i = 0; i < 5; i++) {
                mc.thePlayer.inventory.setInventorySlotContents(i == 0 ? 0 : 35 + i, null);
            }
            time(mc, 3500);
            w.mcplusTasks.add(() -> {
                for (int x = 68; x < 84; x++) {
                    for (int z = 8; z < 22; z++) {
                        w.setBlock(x, 149, z, Block.grass.blockID, 0, 2);
                        if ((x * 7 + z * 3) % 5 < 2) {
                            w.setBlock(x, 150, z, Block.tallGrass.blockID, 1, 2);
                        }
                    }
                }
                for (int y = 150; y < 154; y++) {
                    w.setBlock(74, y, 14, Block.wood.blockID, 0, 2);
                }
                for (int i = 0; i < 25; i++) {
                    w.setBlock(72 + i % 5, 154, 12 + i / 5, Block.leaves.blockID, 4, 2);
                }
                w.setBlock(78, 150, 13, Block.mobSpawner.blockID, 0, 3);
            });
        } else if (t == 575 || t == 600) {
            shot = true;
            result(t == 575 ? "grass in shade" : "the same without shaders");
        } else if (t == 577) {
            pack("");
        } else if (t == 620) {
            pack(McplusShaderPack.BUILT_IN);
            time(mc, 6000);
            mc.thePlayer.sendChatMessage("/tp 0.5 6 0.5");
            w.mcplusTasks.add(() -> {
                for (int i = 0; i < 9 * 40 * 6; i++) {
                    w.setBlock(i % 9 - 4, 5 + i / 360, i / 9 % 40 - 1, i / 360 == 0 ? Block.stone.blockID : i / 360 == 1 && i % 9 == 4 && i / 9 % 6 == 5 ? Block.torchWood.blockID : 0, 0, 3);
                }
            });
        } else if (t == 670) {
            shot = true;
            McplusOptions.voidFog = true;
            result("void fog");
        } else if (t == 672) {
            McplusOptions.voidFog = false;
        } else if (t == 700) {
            shot = true;
            check("Void Fog off", !McplusOptions.voidFogShown());
            McplusOptions.voidFog = true;
            check("Void Fog on", McplusOptions.voidFogShown());
            mc.thePlayer.sendChatMessage("/gamemode 3");
        } else if (t == 702) {
            mc.displayGuiScreen(new GuiVideoSettings(null, mc.gameSettings));
        } else if (t == 720) {
            shot = true;
        } else if (t == 722) {
            check("no void fog in Spectator", mc.thePlayer.mcplusSpectator() && !McplusOptions.voidFogShown());
            mc.thePlayer.sendChatMessage("/gamemode 1");
        } else if (t == 723) {
            mc.displayGuiScreen(McplusOptionPages.effects(null));
        } else if (t == 740) {
            shot = true;
        } else if (t == 745) {
            mc.displayGuiScreen(null);
            mc.gameSettings.gammaSetting = gamma;
            pack("");
        } else if (t == 755) {
            settings.delete();
            if (own != null) {
                java.nio.file.Files.write(settings.toPath(), own);
            }
            return true;
        }
        if (shot) {
            McplusAutoTest.wantShot = true;
        }
        return false;
    }

    /** Self-test (.shaders with -Dmcplus.part=2): a field of plants, drawn larger than the window: no rows of other pictures at their edges. */
    private static boolean edges(Minecraft mc, final WorldServer w) throws Exception {
        File settings = new File(McplusShaderPack.folder(), McplusShaderPack.BUILT_IN + ".txt");
        int t = ticks++;
        look(mc, 20.5 + (t - 200) * 0.13, 158.0 + t % 7 * 0.4, 10.5, 0.0F, 25.0F + t % 5);
        if (t == 0) {
            quality = McplusOptions.shaderQuality;
            own = settings.isFile() ? java.nio.file.Files.readAllBytes(settings.toPath()) : null;
            silver("WAVING", "false", "CLOUD_SHADOWS", "false");
            McplusOptions.shaderQuality = 150;
            pack(McplusShaderPack.BUILT_IN);
            mc.thePlayer.sendChatMessage("/tp 20.5 158 10.5");
            mc.thePlayer.sendChatMessage("/time set 6000");
            mc.thePlayer.sendChatMessage("/weather clear");
            mc.thePlayer.inventory.setInventorySlotContents(0, null);
        } else if (t == 60) {
            w.mcplusTasks.add(() -> {
                for (int i = 0; i < 90 * 90; i++) {
                    int x = i % 90 - 25, z = i / 90 + 5;
                    w.setBlock(x, 149, z, Block.grass.blockID, 0, 2);
                    int[] plants = {Block.tallGrass.blockID, 1, Block.tallGrass.blockID, 2, Block.plantYellow.blockID, 0, Block.plantRed.blockID, 0, Block.sapling.blockID, 0};
                    int k = Math.floorMod(x * 5 + z * 3, 12);
                    w.setBlock(x, 150, z, k < 5 ? plants[k * 2] : 0, k < 5 ? plants[k * 2 + 1] : 0, 2);
                }
            });
        } else if (t == 300) {
            McplusOptions.shaderQuality = quality;
            result("edges");
            settings.delete();
            if (own != null) {
                java.nio.file.Files.write(settings.toPath(), own);
            }
            return true;
        } else if (t >= 200 && t % 12 == 8) {
            McplusAutoTest.wantShot = true;
        }
        return false;
    }

    /** Every settings page: each option says what it does, and names start with capitals. */
    private static void pages(Minecraft mc) {
        java.util.Set<String> small = new java.util.HashSet<String>(java.util.Arrays.asList("a", "an", "and", "as", "at", "by", "for", "from", "in", "of", "on", "or", "the", "to", "with", "px"));
        GuiScreen[] all = {McplusOptionPages.misc(null), McplusOptionPages.controller(null), McplusOptionPages.display(null), McplusOptionPages.graphics(null), McplusOptionPages.effects(null),
            McplusOptionPages.performance(null), McplusOptionPages.shaders(null), McplusOptionPages.shaderSettings(null, McplusShaderPack.BUILT_IN, 0), McplusOptionPages.shaderSettings(null, McplusShaderPack.BUILT_IN, 1), McplusOptionPages.shaderSettings(null, McplusShaderPack.BUILT_IN, 2), McplusOptionPages.shaderPacks(null), McplusOptionPages.shaderSettings(null, McplusShaderPack.BUILT_IN)};
        List<McplusOption> l = new ArrayList<McplusOption>(McplusOptionPages.video());
        for (GuiScreen g : all) {
            l.addAll(((GuiMcplusOptions) g).options);
        }
        String bad = "";
        for (McplusOption o : l) {
            boolean ok = o.help != null && o.help.length > 0 && !o.help[0].isEmpty();
            String text = (o.label + " " + o.text(mc)).replaceAll("\u00a7.", "");
            for (String word : text.split("[ :]+")) {
                ok &= word.isEmpty() || !Character.isLowerCase(word.charAt(0)) || small.contains(word) || text.matches(".*[0-9] (blocks|chunks|s)$") || text.contains(".zip");
            }
            bad += ok ? "" : " [" + text + (o.help == null || o.help.length == 0 ? ", no tooltip" : "") + "]";
        }
        check("tooltips and capitals (" + l.size() + " options)" + bad, bad.isEmpty());
    }

    private static final String[][] RAYS = { // (the last: with FSR Quality)
        {}, {"CAST_LIGHT", "true", "RAY_QUALITY", "1"}, {"CAST_LIGHT", "true"}, {"CAST_LIGHT", "true", "RAY_QUALITY", "3"}, {"CAST_LIGHT", "true", "MOB_RAYS", "false"}, {"CAST_LIGHT", "true"}};
    private static final double[][] RAY_MS = new double[RAYS.length][4];

    /** Part 6: how long a frame takes with each kind of ray tracing, in three places, in turns twice over. */
    private static boolean raySpeed(Minecraft mc, final WorldServer w, int t) throws Exception {
        String which = System.getProperty("mcplus.rays", "012345"), where = System.getProperty("mcplus.places", "0123"); // (fewer: a quicker run)
        int n = t / 30, k = which.charAt(n % which.length()) - '0', place = where.charAt(n / which.length() % where.length()) - '0', round = n / which.length() / where.length(), at = t % 30;
        double[][] from = {{4.5, 151.7, 11.6, 8}, {25.5, 151.7, 12.0, 10}, {63.0, 153.0, 8.0, 25}, {-20.5, 158.0, 4.0, 35}};
        look(mc, from[place][0], from[place][1], from[place][2], 0.0F, (float) from[place][3]);
        if (t == 0) {
            w.mcplusTasks.add(() -> {
                for (int x = -42; x < 0; x++) { // a castle roof: battlements with a torch on every other one
                    for (int z = 2; z < 44; z++) {
                        boolean edge = x == -40 || x == -4 || z == 5 || z == 40 || x == -22 && z > 20;
                        for (int y = 150; y < 160; y++) {
                            w.setBlock(x, y, z, 0, 0, 2);
                        }
                        w.setBlock(x, 149, z, Block.cobblestone.blockID, 0, 2);
                        w.setBlock(x, 150, z, edge ? Block.stoneBrick.blockID : 0, 0, 2);
                        w.setBlock(x, 151, z, edge && (x + z) % 2 == 0 ? Block.stoneBrick.blockID : 0, 0, 2);
                        w.setBlock(x, 152, z, edge && (x + z) % 4 == 0 ? Block.torchWood.blockID : 0, 5, 2);
                    }
                }
                for (int i = 0; i < 6; i++) {
                    EntityLiving pig = new EntityPig(w);
                    pig.setLocationAndAngles(59.0 + i * 1.6, 150.0, 12.0 + i % 3 * 2, 30.0F * i, 0.0F);
                    w.spawnEntityInWorld(pig);
                }
            });
        }
        if (round == 2) {
            String[] names = {"off", "low", "medium", "high", "medium without mobs", "medium with FSR"};
            for (int i = 0; i < RAYS.length; i++) {
                McplusAutoTest.testLine(String.format(java.util.Locale.ROOT, "  rays %s, ms per frame: %.2f %.2f %.2f %.2f", names[i], RAY_MS[i][0] / 2.0, RAY_MS[i][1] / 2.0, RAY_MS[i][2] / 2.0, RAY_MS[i][3] / 2.0));
            }
            return true;
        }
        if (at == 0) {
            silver(RAYS[k]);
            McplusOptions.upscaling = k == 5 ? 2 : 0;
        } else if (at == 14) {
            org.lwjgl.opengl.GL11.glFinish();
            frames = 0;
            rayFrom = System.nanoTime();
        } else if (at == 28) {
            org.lwjgl.opengl.GL11.glFinish();
            if (k == 2) {
                McplusAutoTest.testLine("  known place " + place + ": lit " + McplusCastLight.knownLit + ", dark " + McplusCastLight.knownDark + ", edge " + McplusCastLight.knownEdge + ", last took " + McplusCastLight.knownMs + " ms, " + McplusCastLight.lampCount + " lamps");
                McplusAutoTest.wantShot = round == 0;
            } else if (k == 5 || k == 0) {
                McplusAutoTest.wantShot = round == 0 && place > 1;
            }
            RAY_MS[k][place] += (System.nanoTime() - rayFrom) / 1.0E6 / Math.max(1, frames);
        }
        return false;
    }

    private static long rayFrom;
    private static int quality;
    private static GuiScreen lastPage;

    /** Self-test (.shaders with -Dmcplus.part=1): stairs, eyes, bloom, ambient occlusion, cloud shadows, the held torch, the menus. */
    private static boolean round3(Minecraft mc, final WorldServer w) throws Exception {
        File settings = new File(McplusShaderPack.folder(), McplusShaderPack.BUILT_IN + ".txt");
        int t = ticks++;
        if (t > 60 && t < 330) {
            look(mc, 10.5, 150.6, 6.5, 0.0F, -20.0F); // the stairs overhead
        } else if (t >= 330 && t < 420) {
            look(mc, 20.5, 151.6, 9.5, 0.0F, 5.0F); // eyes
        } else if (t >= 420 && t < 700) {
            look(mc, 30.5, 153.0, 9.0, 0.0F, 25.0F); // lights and grass
        } else if (t >= 700 && t < 900) {
            look(mc, 0.5, 110.0, 0.5, 30.0F, 25.0F); // the land
        } else if (t >= 900 && t < 1000) {
            look(mc, 0.5, Math.max(80.0, mc.theWorld.getHeightValue(0, 0) + 4.0), 0.5, 30.0F, 12.0F);
        }
        boolean shot = false;
        switch (t) {
            case 0:
                own = settings.isFile() ? java.nio.file.Files.readAllBytes(settings.toPath()) : null;
                settings.delete();
                aa = McplusOptions.antialiasing;
                pack("");
                mc.thePlayer.sendChatMessage("/tp 10.5 152 6.5");
                mc.thePlayer.sendChatMessage("/time set 18000");
                mc.thePlayer.sendChatMessage("/weather clear");
                mc.thePlayer.inventory.setInventorySlotContents(0, null);
                mc.thePlayer.inventory.currentItem = 0;
                break;
            case 60:
                w.mcplusTasks.add(() -> {
                    for (int x = 2; x <= 38; x++) {
                        for (int z = 2; z <= 26; z++) {
                            for (int y = 148; y <= 160; y++) {
                                boolean room = x > 5 && x < 16 && z < 16;
                                int id = y < 150 ? y == 149 ? Block.grass.blockID : Block.stone.blockID : room && (x == 6 || x == 15 || z == 2 || z == 15 || y > 156) ? Block.stoneBrick.blockID : 0;
                                w.setBlock(x, y, z, id, 0, 2);
                            }
                            if (x > 24 && z > 8 && (x * 7 + z * 13) % 4 == 0) {
                                w.setBlock(x, 150, z, (x + z) % 5 == 0 ? Block.plantYellow.blockID : Block.tallGrass.blockID, (x + z) % 5 == 0 ? 0 : 1, 2);
                            }
                        }
                    }
                    for (int i = 0; i < 6; i++) { // upside-down stairs up the wall, as under a staircase
                        for (int x = 7; x < 15; x++) {
                            w.setBlock(x, 151 + i, 14 - i, Block.stairsStoneBrick.blockID, 6, 2);
                            for (int y = 152 + i; y < 157; y++) {
                                w.setBlock(x, y, 14 - i, Block.stoneBrick.blockID, 0, 2);
                            }
                        }
                    }
                    w.setBlock(8, 150, 8, Block.torchWood.blockID, 5, 3);
                    w.setBlock(13, 150, 10, Block.torchWood.blockID, 5, 3);
                    w.setBlock(27, 150, 14, Block.torchWood.blockID, 5, 3);
                    w.setBlock(30, 150, 15, Block.glowStone.blockID, 0, 3);
                    w.setBlock(33, 149, 13, Block.lavaStill.blockID, 0, 3);
                    w.setBlock(34, 149, 13, Block.lavaStill.blockID, 0, 3);
                    w.setBlock(36, 150, 14, Block.pumpkinLantern.blockID, 2, 3);
                    w.setBlock(28, 150, 17, Block.wood.blockID, 0, 2);
                    w.setBlock(29, 150, 17, Block.chest.blockID, 2, 2);
                    EntityLiving[] mobs = {new EntitySpider(w), new EntityEnderman(w), new EntityMagmaCube(w)};
                    for (int i = 0; i < 3; i++) {
                        mobs[i].setLocationAndAngles(18.5 + i * 2, 150.0, 14.5, 180.0F, 0.0F);
                        mobs[i].rotationYawHead = mobs[i].renderYawOffset = 180.0F;
                        w.spawnEntityInWorld(mobs[i]);
                    }
                });
                break;
            case 200:
                shot = true;
                break;
            case 210:
                pack(McplusShaderPack.BUILT_IN);
                break;
            case 280:
                shot = true;
                result("stairs with Silver Shaders");
                break;
            case 345:
                shot = true;
                result("eyes and bloom");
                break;
            case 350:
                silver("bloom", "0.0");
                break;
            case 375:
                shot = true;
                break;
            case 380:
                silver("bloom", "100.0");
                break;
            case 405:
                shot = true;
                break;
            case 415:
                silver();
                break;
            case 460:
                shot = true;
                result("lights at night");
                break;
            case 465:
                mc.thePlayer.sendChatMessage("/time set 3000");
                break;
            case 500:
                shot = true;
                break;
            case 505:
                silver("ambientOcclusion", "0.0");
                break;
            case 530:
                shot = true;
                result("no ambient occlusion");
                break;
            case 535:
                silver("ambientOcclusion", "100.0");
                McplusOptions.antialiasing = 8;
                break;
            case 560:
                shot = true;
                result("ambient occlusion and bloom with MSAA");
                break;
            case 565:
                silver();
                mc.thePlayer.inventory.setInventorySlotContents(0, new ItemStack(Block.torchWood));
                mc.thePlayer.sendChatMessage("/time set 18000");
                break;
            case 600:
                shot = true;
                result("a held torch");
                break;
            case 605:
                pack("");
                mc.gameSettings.thirdPersonView = 2;
                break;
            case 640:
                shot = true;
                break;
            case 645:
                mc.gameSettings.thirdPersonView = 0;
                break;
            case 660:
                shot = true;
                break;
            case 665:
                McplusOptions.heldTorch3d = false;
                break;
            case 675:
                shot = true;
                break;
            case 680:
                McplusOptions.heldTorch3d = true;
                mc.thePlayer.inventory.setInventorySlotContents(0, null);
                mc.thePlayer.sendChatMessage("/time set 5000");
                pack(McplusShaderPack.BUILT_IN);
                break;
            case 860:
                shot = true;
                result("cloud shadows");
                break;
            case 865:
                silver("CLOUD_SHADOWS", "false");
                break;
            case 890:
                shot = true;
                break;
            case 895:
                silver();
                mc.thePlayer.inventory.setInventorySlotContents(0, new ItemStack(Block.torchWood));
                mc.thePlayer.sendChatMessage("/time set 12900");
                break;
            case 990:
                shot = true; // no bright dashes on the hills
                break;
            case 1000:
                McplusOptions.antialiasing = aa;
                mc.displayGuiScreen(McplusOptionPages.shaders(null));
                check("shadow preset Medium at first (" + McplusOptionPages.shadowPreset() + ")", McplusOptionPages.shadowPreset() == 1);
                McplusOptionPages.setShadows(2);
                check("shadow preset High", McplusOptionPages.shadowPreset() == 2);
                silver("SOFT_SHADOWS", "false");
                mc.displayGuiScreen(McplusOptionPages.shaders(null));
                check("shadow preset Custom", McplusOptionPages.shadowPreset() == -1);
                McplusOptionPages.setShadows(0);
                check("shadow preset Low", McplusOptionPages.shadowPreset() == 0);
                break;
            case 1010:
                shot = true;
                break;
            case 1015:
                mc.displayGuiScreen(McplusOptionPages.shaderSettings(null, McplusShaderPack.BUILT_IN));
                McplusMouse.setPosition(mc.displayWidth / 2, mc.displayHeight * 605 / 1000); // Bloom, for its tooltip
                break;
            case 1042:
                shot = true;
                break;
            case 1045:
                McplusOptions.shaderChoice = McplusShaderPack.list().get(McplusShaderPack.list().size() - 1);
                mc.displayGuiScreen(McplusOptionPages.shaderPacks(null));
                break;
            case 1050:
                shot = true;
                break;
            case 1055:
                McplusOptions.shaderChoice = McplusShaderPack.BUILT_IN;
                mc.displayGuiScreen(McplusOptionPages.shaderPacks(null));
                break;
            case 1060:
                shot = true;
                break;
            case 1065:
                lastPage = mc.currentScreen;
                mc.displayGuiScreen(null);
                KeyBinding.onTick(41); // `
                break;
            case 1068:
                check("` opens the last settings page", lastPage != null && mc.currentScreen == lastPage);
                mc.displayGuiScreen(new GuiControls(null, mc.gameSettings));
                break;
            case 1072:
                mc.displayGuiScreen(null);
                KeyBinding.onTick(41);
                break;
            case 1075:
                check("` opens Controls after Controls", mc.currentScreen instanceof GuiControls);
                mc.displayGuiScreen(null);
                pack("");
                break;
            case 1080:
                result("off at the end");
                settings.delete();
                if (own != null) {
                    java.nio.file.Files.write(settings.toPath(), own);
                }
                return true;
        }
        if (shot) {
            McplusAutoTest.wantShot = true;
        }
        return false;
    }

    private static boolean step(Minecraft mc, final WorldServer w) throws Exception {
        if (ticks >= 780 && ticks < 830) {
            look(mc, 27.5, 153.2, 12.0, 0.0F, 12.0F); // over the pool
        } else if (ticks >= 830 && ticks < 850) {
            look(mc, 30.5, 151.5, 18.0, 0.0F, -10.0F); // eyes in it
        } else if (ticks > 60 && ticks < 860 || ticks >= 1100 && ticks < 1500) {
            look(mc, 20.5, 154.6, 8.5, 0.0F, 18.0F);
        } else if (ticks >= 1500 && ticks < 1560) {
            look(mc, 13.5, 154.0, 14.5, 0.0F, 55.0F); // the tree's shadow from close by
        } else if (ticks >= 1560 && ticks < 1700) {
            look(mc, 0.5, 95.0, 0.5, 90.0F, 5.0F); // towards the sunset
        }
        McplusShaderPack p;
        switch (ticks++) {
            case 0:
                check("connected texture table", McplusCtm.selfCheck());
                check("pack settings reader", McplusShaderPack.selfCheck());
                mc.thePlayer.sendChatMessage("/tp 20.5 154 8.5");
                mc.thePlayer.sendChatMessage("/time set 3000");
                mc.thePlayer.sendChatMessage("/weather clear");
                mc.thePlayer.inventory.setInventorySlotContents(0, new ItemStack(Item.swordDiamond));
                mc.thePlayer.inventory.currentItem = 0;
                String v = "#version 120\nvarying vec2 t; varying vec4 c; void main() { t = (gl_TextureMatrix[0] * gl_MultiTexCoord0).st; c = gl_Color; gl_Position = ftransform(); }\n";
                String screen = "#version 120\n#include \"/lib/s.glsl\"\n#define t texcoord\nvarying vec2 texcoord; uniform sampler2D colortex0, colortex1, depthtex0, depthtex1, shadowtex0; uniform sampler2D noisetex;\n";
                zip(new File(McplusShaderPack.folder(), PACK), "shaders/lib/s.glsl", "#define TINT 1.0 // [0.5 1.0]\n//#define GREY\nconst int RGB16F = 0;\nconst int colortex1Format = RGB16F;\n",
                    "shaders/gbuffers_textured.vsh", v, "shaders/gbuffers_textured.fsh",
                    "#version 120\nvarying vec2 t; varying vec4 c; uniform sampler2D texture;\n/* DRAWBUFFERS:01 */\nvoid main() { gl_FragData[0] = texture2D(texture, t) * c; gl_FragData[1] = vec4(1.0, 0.5, 0.0, gl_FragData[0].a); }\n",
                    "shaders/deferred.fsh", screen + "/* DRAWBUFFERS:0 */\nvoid main() { gl_FragData[0] = texture2D(colortex0, t) * (texture2D(depthtex1, t).r < 1.0 ? vec4(1.0, 0.9, 0.8, 1.0) : vec4(1.0)); }\n",
                    "shaders/composite.fsh", screen + "/* DRAWBUFFERS:01 */\nvoid main() { gl_FragData[0] = texture2D(colortex0, t); gl_FragData[1] = texture2D(noisetex, t); }\n",
                    "shaders/composite1.fsh", screen + "/* DRAWBUFFERS:0 */\nvoid main() { vec4 c = texture2D(colortex0, t);\n#ifdef GREY\nc = c.rrra;\n#endif\n"
                        + "if (t.x < 0.25 && t.y < 0.25) c = vec4(vec3(texture2D(shadowtex0, t * 4.0).r), 1.0);\nelse if (t.x > 0.75 && t.y < 0.25) c = texture2D(colortex1, t * 4.0);\ngl_FragData[0] = c * TINT; }\n",
                    "shaders/shadow.vsh", v, "shaders/shadow.fsh", "#version 120\nvarying vec2 t; varying vec4 c; uniform sampler2D texture; void main() { gl_FragData[0] = texture2D(texture, t) * c; }\n",
                    "shaders/final.fsh", screen + "void main() { gl_FragColor = texture2D(colortex0, t); }\n");
                String ctm = "assets/minecraft/mcpatcher/ctm/";
                zip(new File(mc.getResourcePackRepository().getDirResourcepacks(), TEXTURES), "pack.mcmeta", "{\"pack\":{\"pack_format\":1,\"description\":\"test\"}}",
                    ctm + "glass/glass.properties", "matchBlocks=20\nmethod=ctm_compact\ntiles=0-4\n", ctm + "glass/0.png", tile(15, 0xFF0000), ctm + "glass/1.png", tile(0, 0), ctm + "glass/2.png",
                    tile(3, 0xFF0000), ctm + "glass/3.png", tile(12, 0xFF0000), ctm + "glass/4.png", tile(16, 0xFF0000),
                    ctm + "gold/gold.properties", "matchTiles=gold_block\nmethod=repeat\nwidth=2\nheight=1\ntiles=0 1\n", ctm + "gold/0.png", tile(31, 0x00FF00), ctm + "gold/1.png", tile(31, 0x0000FF));
                break;
            case 60:
                w.mcplusTasks.add(() -> {
                    for (int x = 2; x <= 39; x++) {
                        for (int z = 6; z <= 44; z++) {
                            for (int y = 150; y <= 162; y++) {
                                w.setBlock(x, y, z, y > 151 ? 0 : y == 151 ? Block.grass.blockID : Block.stone.blockID, 0, 2);
                            }
                            boolean pool = x > 24 && x < 36 && z > 14 && z < 26;
                            if (pool) {
                                w.setBlock(x, 151, z, Block.waterStill.blockID, 0, 2);
                            } else if ((x * 7 + z * 13) % 5 == 0 && z > 12) {
                                w.setBlock(x, 152, z, Block.tallGrass.blockID, 1, 2);
                            } else if ((x * 11 + z * 5) % 17 == 0 && z > 12) {
                                w.setBlock(x, 152, z, Block.plantRed.blockID, 0, 2);
                            }
                        }
                    }
                    for (int y = 152; y < 158; y++) {
                        w.setBlock(12, y, 20, Block.wood.blockID, 0, 2);
                        w.setBlock(22, y, 30, Block.stoneBrick.blockID, 0, 2);
                        for (int i = 0; i < 25 && y > 155; i++) {
                            if (i != 12) {
                                w.setBlock(10 + i % 5, y, 18 + i / 5, Block.leaves.blockID, 0, 2);
                            }
                        }
                    }
                    for (int i = 0; i < 15; i++) {
                        w.setBlock(15 + i % 5, 152 + i / 5, 24, Block.glass.blockID, 0, 2);
                    }
                    for (int i = 0; i < 4; i++) {
                        w.setBlock(21 + i, 152, 22, Block.blockGold.blockID, 0, 2);
                    }
                    w.setBlock(17, 152, 17, Block.chest.blockID, 2, 2);
                    w.setBlock(19, 152, 16, Block.torchWood.blockID, 5, 2);
                    EntityCow cow = new EntityCow(w);
                    cow.setLocationAndAngles(22.5, 152.0, 16.5, 120.0F, 0.0F);
                    w.spawnEntityInWorld(cow);
                });
                break;
            case 160:
                pack("");
                break;
            case 200:
                McplusAutoTest.wantShot = true;
                result("shaders off");
                break;
            case 210:
                pack(McplusShaderPack.BUILT_IN);
                break;
            case 280:
                McplusAutoTest.wantShot = true;
                result("built-in shaders");
                break;
            case 290:
                textures(mc, true);
                check("connected textures loaded (" + McplusCtm.count + ")", McplusCtm.on && McplusCtm.count > 0);
                break;
            case 350:
                McplusAutoTest.wantShot = true;
                result("connected textures with shaders");
                break;
            case 360:
                pack("");
                break;
            case 420:
                McplusAutoTest.wantShot = true;
                result("connected textures without shaders");
                break;
            case 430:
                textures(mc, false);
                pack(PACK);
                break;
            case 500:
                McplusAutoTest.wantShot = true;
                result("a pack with every kind of pass");
                p = new McplusShaderPack(PACK);
                check("its two settings are found " + p.options.keySet(), p.options.size() == 2);
                break;
            case 510:
                p = new McplusShaderPack(PACK);
                p.options.get("GREY").value = "true";
                p.saveOptions();
                McplusShaderWorld.changed();
                break;
            case 530:
                McplusAutoTest.wantShot = true;
                result("a pack's own setting changed (grey)");
                break;
            case 540:
                pack(McplusShaderPack.BUILT_IN);
                mc.thePlayer.sendChatMessage("/time set 11600");
                break;
            case 600:
                McplusAutoTest.wantShot = true;
                result("evening");
                break;
            case 610:
                mc.thePlayer.sendChatMessage("/time set 18000");
                break;
            case 660:
                McplusAutoTest.wantShot = true;
                result("night");
                break;
            case 670:
                mc.thePlayer.sendChatMessage("/time set 6000");
                McplusOptions.shaderQuality = 50;
                break;
            case 700:
                McplusAutoTest.wantShot = true;
                result("half quality");
                break;
            case 710:
                McplusOptions.shaderQuality = 100;
                mc.displayGuiScreen(McplusOptionPages.shaders(null));
                break;
            case 720:
                McplusAutoTest.wantShot = true;
                break;
            case 730:
                mc.displayGuiScreen(McplusOptionPages.shaderSettings(null, McplusShaderPack.BUILT_IN));
                break;
            case 740:
                McplusAutoTest.wantShot = true;
                break;
            case 742:
                mc.displayGuiScreen(McplusOptionPages.shaderPacks(null));
                break;
            case 748:
                McplusAutoTest.wantShot = true;
                break;
            case 750:
                mc.displayGuiScreen(null);
                mc.gameSettings.thirdPersonView = 1;
                break;
            case 770:
                McplusAutoTest.wantShot = true;
                break;
            case 780:
                mc.gameSettings.thirdPersonView = 0;
                mc.thePlayer.sendChatMessage("/weather rain");
                w.mcplusTasks.add(() -> {
                    w.setBlock(30, 150, 18, Block.waterStill.blockID, 0, 2);
                    EntityCow cow = new EntityCow(w);
                    cow.setLocationAndAngles(27.5, 152.0, 13.9, 90.0F, 0.0F);
                    w.spawnEntityInWorld(cow);
                });
                break;
            case 818:
                for (Object o : mc.theWorld.loadedEntityList) {
                    if (o instanceof EntityCow) {
                        ((EntityCow) o).hurtTime = ((EntityCow) o).maxHurtTime = 10;
                    }
                }
                break;
            case 820:
                McplusAutoTest.wantShot = true;
                result("water, rain and a hurt cow");
                break;
            case 845:
                McplusAutoTest.wantShot = true;
                result("under water");
                break;
            case 860:
                mc.thePlayer.sendChatMessage("/weather clear");
                w.mcplusTasks.add(() -> mc.getIntegratedServer().getConfigurationManager().transferPlayerToDimension(
                    (EntityPlayerMP) mc.getIntegratedServer().getConfigurationManager().playerEntityList.get(0), -1));
                break;
            case 1000:
                McplusAutoTest.wantShot = true;
                result("the Nether");
                break;
            case 1010:
                mc.getIntegratedServer().worldServerForDimension(-1).mcplusTasks.add(() -> mc.getIntegratedServer().getConfigurationManager().transferPlayerToDimension(
                    (EntityPlayerMP) mc.getIntegratedServer().getConfigurationManager().playerEntityList.get(0), 0));
                break;
            case 1100:
                pack("");
                break;
            case 1120:
                result("off again");
                mc.thePlayer.sendChatMessage("/time set 18000");
                mc.thePlayer.inventory.setInventorySlotContents(0, null);
                w.mcplusTasks.add(() -> {
                    w.setBlock(19, 152, 16, 0, 0, 2);
                    w.setBlock(17, 152, 15, Block.torchRedstoneActive.blockID, 5, 2);
                    w.setBlock(24, 152, 18, Block.glowStone.blockID, 0, 2);
                    for (int i = 0; i < 6; i++) {
                        w.setBlock(20 + i % 2, 152 + i / 2, 21, Block.portal.blockID, 1, 2);
                    }
                });
                break;
            case 1190:
                McplusAutoTest.wantShot = true; // these four are compared: 1 and 3 and 4 the same
                check("coloured light there (" + McplusColorLight.levelAt(mc.theWorld, 20, 152, 19) + ")", McplusColorLight.levelAt(mc.theWorld, 20, 152, 19) != 0);
                break;
            case 1200:
                KeyBinding.onTick(mc.gameSettings.keyBindShaders.keyCode); // the key itself
                break;
            case 1250:
                McplusAutoTest.wantShot = true;
                result("coloured light with Silver Shaders");
                break;
            case 1255:
                McplusShaderWorld.toggle();
                break;
            case 1310:
                McplusAutoTest.wantShot = true;
                check("coloured light still there after shaders", McplusColorLight.packing() && McplusColorLight.levelAt(mc.theWorld, 20, 152, 19) != 0);
                break;
            case 1315:
                McplusOptions.colouredLight = false;
                McplusColorLight.update();
                mc.renderGlobal.loadRenderers();
                break;
            case 1350:
                McplusOptions.colouredLight = true;
                McplusColorLight.update();
                mc.renderGlobal.loadRenderers();
                break;
            case 1410:
                McplusAutoTest.wantShot = true;
                check("coloured light back after its own switch", McplusColorLight.levelAt(mc.theWorld, 20, 152, 19) != 0);
                break;
            case 1415:
                mc.thePlayer.inventory.setInventorySlotContents(0, new ItemStack(Block.torchWood));
                McplusShaderWorld.toggle();
                break;
            case 1450:
                McplusAutoTest.wantShot = true;
                result("a torch in the hand");
                check("dynamic lights (" + McplusDynamicLight.count + ")", McplusDynamicLight.count > 0);
                break;
            case 1455:
                mc.thePlayer.inventory.setInventorySlotContents(0, null);
                mc.thePlayer.sendChatMessage("/time set 4000");
                aa = McplusOptions.antialiasing;
                McplusOptions.antialiasing = 4;
                break;
            case 1490:
                McplusAutoTest.wantShot = true;
                result("MSAA");
                break;
            case 1500:
                McplusOptions.antialiasing = aa;
                break;
            case 1530:
                McplusAutoTest.wantShot = true;
                result("pixel shadows");
                break;
            case 1535:
                mc.thePlayer.sendChatMessage("/time set 12300");
                break;
            case 1640:
                McplusAutoTest.wantShot = true;
                result("fog at sunset");
                break;
            case 1645:
                McplusShaderWorld.toggle();
                break;
            case 1695:
                McplusAutoTest.wantShot = true;
                break;
            case 1700:
                McplusShaderWorld.toggle();
                mc.thePlayer.sendChatMessage("/time set 3000");
                break;
            case 1720:
                mc.displayGuiScreen(new GuiMcplusIso(null));
                break;
            case 1790:
                McplusAutoTest.wantShot = true;
                result("isometric");
                McplusOptions.antialiasing = 4;
                break;
            case 1800:
                McplusIso.captureWanted = true;
                break;
            case 1840:
                McplusAutoTest.wantShot = true;
                result("isometric picture saved, MSAA (" + McplusIso.done + ")");
                McplusOptions.antialiasing = aa;
                mc.displayGuiScreen(null);
                break;
            case 1850:
                for (String n : McplusShaderPack.list()) { // a real pack, if the player has one
                    if (!n.equals(McplusShaderPack.BUILT_IN) && !n.equals(PACK)) {
                        pack(n);
                        break;
                    }
                }
                break;
            case 1990:
                McplusAutoTest.wantShot = true;
                result("the player's own pack " + McplusOptions.shaderPack);
                break;
            case 1995:
                mc.displayGuiScreen(McplusOptionPages.shaderSettings(null, McplusOptions.shaderPack));
                break;
            case 2005:
                McplusAutoTest.wantShot = true;
                break;
            case 2010:
                mc.displayGuiScreen(null);
                pack("");
                break;
            case 2050:
                result("off at the end");
                new File(McplusShaderPack.folder(), PACK).delete();
                new File(McplusShaderPack.folder(), PACK + ".txt").delete();
                for (Object o : mc.getResourcePackRepository().getRepositoryEntriesAll()) {
                    ((ResourcePackRepositoryEntry) o).closeResourcePack();
                }
                new File(mc.getResourcePackRepository().getDirResourcepacks(), TEXTURES).delete();
                return true;
        }
        return false;
    }
}
