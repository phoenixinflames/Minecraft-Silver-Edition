package net.minecraft.src;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.util.List;

/** Self-test (.skins): the Change Skin menu, the player's own packs, and skins seen by others in a hosted world. */
final class McplusSkinTest {
    private static int step;
    private static long at;
    private static boolean shot;
    private static boolean sneaked;
    private static McplusTestBot bot;
    private static File custom;

    private McplusSkinTest() {}

    private static void line(String what, boolean ok, Object more) {
        McplusAutoTest.testLine("skins: " + what + (ok ? " PASS" : " FAIL " + more));
    }

    private static void next() {
        step++;
        at = System.currentTimeMillis();
        shot = false;
    }

    /** After `wait` ms takes a screenshot; true once it is saved. */
    private static boolean shoot(long wait) {
        if (!shot && System.currentTimeMillis() - at > wait) {
            shot = true;
            McplusAutoTest.wantShot = true;
        }
        return shot && !McplusAutoTest.wantShot && System.currentTimeMillis() - at > wait + 300L;
    }

    private static void save(File f, byte[] b) {
        try (FileOutputStream o = new FileOutputStream(f)) {
            o.write(b);
        } catch (Exception e) {
            line("writing the test pack", false, e);
        }
    }

    private static final boolean TOUR = Boolean.getBoolean("mcplus.autotest.tour");
    private static int tourPack;
    private static int tourAt = 3;

    /** -Dmcplus.autotest.tour=true: a picture of every skin, seven at a time. */
    private static boolean tour(GuiMcplusSkins g) {
        if (!shoot(120L)) {
            return false;
        }
        tourAt += 7;
        if (tourAt - 3 >= g.testSkins()) {
            tourAt = 3;
            tourPack++;
        }
        if (tourPack >= g.testPacks() - 1) {
            return true;
        }
        g.testShow(tourPack, tourAt);
        at = System.currentTimeMillis();
        shot = false;
        return false;
    }

    /** Every client tick; true when done. */
    static boolean tick(Minecraft mc) {
        if (bot != null) {
            bot.tick();
        }
        GuiMcplusSkins g = mc.currentScreen instanceof GuiMcplusSkins ? (GuiMcplusSkins) mc.currentScreen : null;
        switch (step) {
            case 0: {
                McplusOptions.skin = "";
                McplusOptions.favouriteSkins = "";
                long t = System.nanoTime();
                mc.displayGuiScreen(new GuiMcplusSkins(null));
                McplusAutoTest.testLine("skins: menu opened in " + (System.nanoTime() - t) / 1000000L + " ms");
                List<McplusSkins.Pack> p = McplusSkins.packs(mc);
                int n = 0, bad = 0, slim = 0, capes = 0;
                for (McplusSkins.Pack k : p) {
                    for (McplusSkins.Skin s : k.skins) {
                        n++;
                        McplusSkins.Look l = s.look();
                        bad += l == null && !s.account() ? 1 : 0;
                        slim += l != null && l.slim ? 1 : 0;
                        capes += l != null && l.cape != null ? 1 : 0;
                    }
                }
                line(p.size() + " packs, " + n + " skins, " + slim + " slim, " + capes + " capes, all load", bad == 0 && n > 500 && capes == 17, bad);
                next();
                break;
            }
            case 1: // the account skin and Steve
                if (TOUR) {
                    return tour(g);
                }
                if (shoot(800L)) {
                    g.testShow(2, 5);
                    next();
                }
                break;
            case 2: // Skin Pack 1
                if (shoot(800L)) {
                    g.keyTyped(' ', 33);
                    McplusSkins.Skin s = g.testCurrent();
                    line("favourite kept", McplusSkins.favourites().contains(s.id()), McplusOptions.favouriteSkins);
                    g.testShow(g.testPacks() - 1, 0);
                    line("favourites pack shows it", g.testCurrent() == s, g.testCurrent());
                    g.testShow(3, 3);
                    next();
                }
                break;
            case 3: // the see-through skeleton, with the controller
                McplusController.fake = true;
                McplusController.fakeAxes[2] = System.currentTimeMillis() - at < 500L ? 1.0F : 0.0F;
                long since = System.currentTimeMillis() - at;
                McplusController.fakeAxes[3] = since > 600L && since < 800L ? 1.0F : since > 1500L && since < 1700L ? -1.0F : 0.0F;
                if (since > 1000L && since < 1400L && !sneaked) {
                    sneaked = true;
                    line("right stick down sneaks", g.testPose() == 1, g.testPose());
                }
                if (shoot(2000L)) {
                    McplusController.fakeAxes[2] = McplusController.fakeAxes[3] = 0.0F;
                    line("right stick up punches", g.testPose() == 2, g.testPose());
                    McplusSkins.Skin was = g.testCurrent();
                    g.mcplusPadButton(McplusController.RIGHT);
                    g.mcplusPadButton(McplusController.LEFT);
                    line("right then left comes back", g.testCurrent() == was, g.testCurrent().id());
                    StringBuilder levels = new StringBuilder();
                    for (int b : new int[] {McplusController.UP, McplusController.UP, McplusController.DOWN, McplusController.DOWN, McplusController.RIGHT, McplusController.DOWN, McplusController.UP, McplusController.DOWN, McplusController.RIGHT}) {
                        g.mcplusPadButton(b);
                        levels.append(g.testLevel());
                    }
                    line("down goes tabs, skins, buttons; left and right along them", levels.toString().equals("001233123"), levels);
                    int favs = McplusSkins.favourites().size();
                    g.mcplusPadButton(McplusController.A);
                    line("A presses the chosen button", McplusSkins.favourites().size() != favs, favs);
                    g.mcplusPadButton(McplusController.A);
                    custom = new File(McplusSkins.folder(mc), "zz Test Pack");
                    custom.mkdirs();
                    save(new File(custom, "My Own.png"), was.png);
                    save(new File(custom, "Not a skin.png"), new byte[] {1, 2, 3});
                    next();
                }
                break;
            case 4: // a pack added while the menu is open
                if (shoot(2500L)) { // a button lit
                    McplusSkins.Skin s = McplusSkins.find(mc, "zz Test Pack/My Own");
                    line("own pack appears by itself, bad file left out", s != null && McplusSkins.find(mc, "zz Test Pack/Not a skin") == null, s);
                    new File(custom, "My Own.png").delete();
                    new File(custom, "Not a skin.png").delete();
                    custom.delete();
                    new File(McplusSkins.folder(mc), "").delete(); // only when empty
                    McplusSkins.Skin cape = McplusSkins.find(mc, "Skin Pack 4/Knight 1");
                    McplusSkins.choose(mc, cape);
                    line("worn at once", mc.thePlayer.getLocationSkin() == cape.look().skin && mc.thePlayer.mcplusHasCape(), mc.thePlayer.getLocationSkin());
                    mc.displayGuiScreen(null);
                    mc.gameSettings.thirdPersonView = 1;
                    try {
                        bot = new McplusTestBot("SkinFriend", Integer.parseInt(mc.getIntegratedServer().shareToLAN(EnumGameType.CREATIVE, true)), 4000000);
                    } catch (Exception e) {
                        line("test bot connects", false, e);
                        return true;
                    }
                    next();
                }
                break;
            case 5: // your own skin from behind
                if (shoot(5000L)) {
                    String got = "nothing";
                    int size = 0;
                    boolean greeted = false;
                    for (byte[] b : bot.skins) {
                        if (b == null || b.length == 0) {
                            greeted = true;
                            continue;
                        }
                        try {
                            DataInputStream in = new DataInputStream(new ByteArrayInputStream(b));
                            got = in.readUTF();
                            size = in.readShort();
                        } catch (Exception e) {
                            got = e.toString();
                        }
                    }
                    line("a friend is greeted and told your skin (" + size + " bytes)", greeted && size > 500 && got.equals(mc.thePlayer.username), got);
                    McplusSkins.Skin s = McplusSkins.find(mc, "2nd Birthday/Banjo and Kazooie");
                    byte[] m = McplusSkins.testMessage(s);
                    bot.conn.addToSendQueue(new Packet250CustomPayload(McplusSkins.CHANNEL, m));
                    next();
                }
                break;
            case 6:
                if (System.currentTimeMillis() - at > 2000L) {
                    line("their skin arrives", McplusSkins.other("SkinFriend") != null && McplusSkins.of("SkinFriend") != null, "");
                    bot.quit();
                    bot = null;
                    next();
                }
                break;
            case 7:
                if (System.currentTimeMillis() - at > 2000L) {
                    line("forgotten when they leave", McplusSkins.other("SkinFriend") == null, "");
                    EntityPlayerMP host = (EntityPlayerMP) mc.getIntegratedServer().getConfigurationManager().playerEntityList.get(0);
                    ServerConfigurationManager m = mc.getIntegratedServer().getConfigurationManager();
                    StringBuilder can = new StringBuilder();
                    for (int i = 0; i < 3; i++) { // cheats on, off, off as an admin
                        try {
                            java.lang.reflect.Field f = WorldInfo.class.getDeclaredField("allowCommands");
                            f.setAccessible(true);
                            f.setBoolean(mc.getIntegratedServer().worldServers[0].getWorldInfo(), i == 0);
                        } catch (ReflectiveOperationException e) {
                            can.append(e);
                        }
                        m.setCommandsAllowedForAll(i == 0);
                        if (i == 2) {
                            m.getOps().add(host.username.toLowerCase());
                        }
                        can.append(host.canCommandSenderUseCommand(2, "tp") ? 't' : '-').append(host.canCommandSenderUseCommand(2, "gamemode") ? 'g' : '-').append(host.canCommandSenderUseCommand(2, "spreadplayers") || host.canCommandSenderUseCommand(2, "ride") ? 's' : '-').append(host.canCommandSenderUseCommand(3, "kick") ? 'k' : '-');
                    }
                    m.getOps().remove(host.username.toLowerCase());
                    line("cheats off: no teleport or game mode, not even for an admin", can.toString().equals("tgsk---k---k"), can);
                    McplusSkins.choose(mc, null);
                    line("back to the account skin", McplusSkins.of(mc.thePlayer.username) == null && McplusOptions.skin.isEmpty(), McplusOptions.skin);
                    mc.gameSettings.thirdPersonView = 0;
                    McplusController.fake = false;
                    return true;
                }
                break;
            default:
                return true;
        }
        return false;
    }
}
