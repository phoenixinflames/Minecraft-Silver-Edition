package net.minecraft.src;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.PrintWriter;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

/**
 * mcplus: the extra video settings (our own OptiFine-style options). Every public static field is
 * saved to optionsplus.txt by name, so adding a setting is just adding a field here.
 */
public final class McplusOptions {
    // ---- window ----
    /** 0 windowed, 1 fullscreen (exclusive), 2 borderless fullscreen. */
    public static int windowMode = 2;
    /** With VSync: wait for each frame to be shown before starting the next. */
    public static boolean vsyncLowLatency = true;
    /** A borderless window exactly as large as the screen: the driver shows it directly, which adaptive sync needs. */
    public static boolean borderlessSync = true;
    /** Players' outer skin layers (hat, jacket, sleeves, trousers) built in 3D. */
    public static boolean skin3d = true;
    /** Torches in the hand as the 3D torch that stands on the ground, with flame and smoke. */
    public static boolean heldTorch3d = true;
    /** The sky's colour glides from one biome's to the next (McplusSkyFog.biomeSky). */
    public static boolean smoothSky = true;
    /** The dark fog and specks near the bottom of the world; never in Spectator mode. */
    public static boolean voidFog = false;
    /** The water picture over the screen while the head is under water. */
    public static boolean waterOverlay = true;
    /** The flames over the screen while burning are lower, so that one sees more. */
    public static boolean lowFire = true;
    public static boolean alphaStars;
    /** Golden Days was switched on by Quick Settings: Beta (and goes with it). */
    public static boolean goldenDays = false;
    public static boolean betaChests;
    /** The buttons beside inventories and the sort key (McplusInvTools). */
    public static boolean invSorting = true;
    /** Block and sky light as in Beta 1.7.3 (EntityRenderer.updateLightmap). */
    public static boolean betaLight;
    /** Daylight changes a whole light level at a time, as in Beta. */
    public static boolean steppedLight;

    static boolean voidFogShown() {
        EntityClientPlayerMP p = Minecraft.getMinecraft().thePlayer;
        return voidFog && (p == null || !p.mcplusSpectator());
    }
    /** How far 3D skin layers stand out, in eighths of a pixel (1 to 12). */
    public static int skin3dDepth = 3;
    /** Horses, donkeys and mules drawn with the newer (1.15+) shape (McplusModelHorse). */
    public static boolean modernHorse = true;
    /** What F11 switches to from windowed (1 or 2). */
    public static int lastFullMode = 2;

    // ---- display ----
    /** 0 = VSync, 10..250 = cap, 260 = unlimited. */
    public static int maxFps = 260;
    /** 0 off, 1 FPS counter, 2 FPS counter + frame time graph. */
    public static int overlay = 0;

    // ---- world ----
    /** Smooth lighting shadow strength 0.1..1 (vanilla 1); OFF is the vanilla ambientOcclusion setting. */
    public static float aoLevel = 1.0F;
    /** 0 near, 1 normal, 2 far, 3 off. */
    /** Fog Start, percent of the render distance (vanilla 25); 100 = no distance fog. */
    public static int fogStartAt = 50;
    /** Before 1.10: Near, Normal, Far, OFF. Only read to carry an old file over (upgrade 5). */
    public static int fog = 1;
    /** 0 fancy, 1 fast, 2 off. */
    public static int clouds = 0;
    /** How far clouds reach, in chunks (vanilla fancy clouds: about 24). */
    public static int cloudDistance = 24;
    /** How high the clouds are in the Overworld (vanilla: 128). */
    public static int cloudHeight = 128;
    /** Clouds reach as far as the render distance (then cloudDistance is unused). */
    public static boolean cloudsFollowRender = true;
    /** Grass and leaf colours drift across the land like Beta's instead of following biomes (McplusBetaColour). */
    public static boolean betaColours = true;

    /** How far clouds reach now, in chunks. */
    static int cloudChunks() {
        return cloudsFollowRender ? Math.max(4, Minecraft.getMinecraft().gameSettings.mcplusRenderChunks) : cloudDistance;
    }
    /** 0 full, 1 plain (no sun, moon, stars), 2 off. */
    public static int sky = 0;
    /** 0 fancy, 1 fast, 2 off (only hides rain/snow; it still rains in the game). */
    public static int weather = 0;
    /** New chunks fade in: 0 off, 1 quick, 2 smooth. */
    public static int chunkFade = 2;

    // ---- quality ----
    /** 0 off, 1 low, 2 high, 3 max (adds anisotropic filtering). */
    public static int mipmaps = 2; // the Default preset's level
    /** 0 = off, 2, 4, 8 (needs restart). */
    public static int antialiasing = -2; // default = Default preset (SMAA); 2/4/8 multisampling (McplusMsaa), -1 FXAA, -2 SMAA (McplusPostAA)
    /** 0 off, 1 fast, 2 fancy (also makes snowy grass snowy on the sides). */
    public static int betterGrass = 0;
    public static boolean naturalTextures = true;
    /** Connected textures and random mob skins of resource packs (McplusCtm). */
    public static boolean connectedTextures = true;
    /** The shader pack in use: a file or folder in shaderpacks, or McplusShaderPack.BUILT_IN; empty = none. */
    public static String shaderPack = McplusShaderPack.BUILT_IN; // (Quick Settings: Enhanced is the default)
    /** The pack that turning shaders on uses. */
    public static String shaderChoice = McplusShaderPack.BUILT_IN;
    /** Shaders: the world's and the shadow map's resolution, in percent. */
    public static int shaderQuality = 100;
    /** With shaders: 0 off, 1 to 4 FSR 1 Ultra Quality to Performance, 5 to 8 GSR 2 Native to Performance (McplusUpscale). */
    public static int upscaling = 0;
    public static int shadowQuality = 100;
    public static boolean animatedTextures = true;
    /** Torch smoke and flames, drips, void specks, rain splashes, portal swirls. */
    public static boolean ambientParticles = true;

    // ---- other ----
    /** 0 smooth, 1 balanced, 2 fast. */
    public static int chunkLoading = 1;
    /** Build chunk meshes on background threads. */
    public static boolean threadedChunks = true;
    /** Chunk meshes in vertex buffers (McplusChunkVbo) instead of display lists. */
    public static boolean vertexBuffers = true;
    public static boolean caveCulling = true;
    /** Chunks around each player where mobs, machines and crops are updated (single player and LAN host).
     *  0 = every loaded chunk, as in vanilla (default; saved under a new name so old saves of 10 don't stick). */
    public static int simDistance = 0;

    // ---- controller ----
    public static boolean controller = true;
    /** Camera speed 1..10. */
    public static int controllerLook = 5;
    /** Menu cursor speed with the left stick, 1-10. */
    public static int controllerCursor = 5;
    /** Console menu sounds: 0 with a controller, 1 always, 2 off. */
    public static int consoleSounds = 0;
    /** Paperdoll in the top left: 0 off, 1 auto (while doing things), 2 always. */
    public static int paperdoll = 1;
    /** Display: the dark screen-edge shading in game (Fancy graphics). */
    public static boolean vignette = true;
    /** Fog Style: true = Smooth (McplusSkyFog: real distance, dusk-coloured by direction, glow below the horizon), false = Classic. */
    public static boolean skyFog = true;
    /** Performance: chunks load and are sent nearest first in a circle, starting where the player is (McplusChunkOrder). */
    public static boolean nearestChunksFirst = true;
    /** Performance: mobs, chests, signs... hidden behind solid blocks aren't drawn (McplusOcclusion). */
    public static boolean entityCulling = true;
    /** Graphics: light sources light their surroundings in their own colour (McplusColorLight). */
    public static boolean colouredLight = true; // on in the Default and Fancy presets
    /** How far coloured light is from white: 0 white, 1 natural, 2 twice as much. */
    public static float colourIntensity = 1.5F;
    public static boolean dynamicLights = true;
    /** Misc: ores glow in their own colour while Dynamic Lights are on (McplusOreGlow, McplusColorLight). */
    public static boolean oreLighting = true;
    /**
     * Mobs are sent (when we host) and drawn this many times as far as vanilla (1-4): vanilla sends them within
     * 80 blocks and draws a pig within about 57, so at high render distances they popped in close by.
     */
    public static int mobDistance = 2;
    /** Player name tags: true = Console (a frame in the player's colour), false = Vanilla. */
    public static boolean consoleNameTags = true;
    /** In game with a controller: what the main buttons do, bottom left (McplusController.drawGameHints). */
    /** Include Mouse in Controller Inputs: with a controller in use, the mouse (a trackpad) moves the controller's cross in menus. */
    public static boolean padMouse = false;
    public static boolean padGamePrompts = false; // (was padGameHints, on: renamed so it starts off)
    /** Hotbar, bars and chat off the bottom edge: 0 at the edge (vanilla), 1 a little, 2 high like the console editions. */
    public static int hotbarHeight = 4; // 0 (bottom) to 8 (console)
    /** Misc: the first-person arm keeps its normal pose while riding (vanilla showed it raised). */
    public static boolean ridingHandFix = true;
    /** Look for a newer release on GitHub when the game starts (title screen, top left). */
    public static boolean checkUpdates = true;
    /** World Sync: copy worlds between your own devices on the home network (McplusWorldSync). */
    public static boolean worldSync = true;
    /** Menus with no world loaded show the title screen's panorama instead of dirt, and lists get a console border. */
    public static boolean menuPanorama = true;
    /** World Sync: this device's name as other devices show it (empty = the computer's name). */
    public static String deviceName = "";
    /** Resolution for fullscreen (and the window size when windowed); 0 = the screen's own. */
    public static int resolutionW = 0;
    public static int resolutionH = 0;
    public static boolean controllerInvert = false;
    /** Misc: main menu background (0 classic spinning cube, 1 console-style scrolling picture). */
    public static int panorama = 1;
    /** The console panorama shown last, so the next launch doesn't start with it again. */
    public static int lastPanorama = -1;
    /** Misc: the hotbar fades out when nothing changes, like the console editions. */
    public static boolean hotbarFade = false;
    /** Multiplayer: other players' faces on a bar in place of the experience bar (McplusLocatorBar). */
    public static boolean locatorBar = true;
    /** Host World's online service (mcplus.e4mc.E4mc.SERVICE_*): 0 Auto, 1 Cloudflare, 2 e4mc, 3 e4mc Retro. */
    public static int hostService = 0;
    /** Words over speakers' heads, the sound sent with your own messages (McplusBubbles.SOUNDS), and the two chat choices. */
    public static boolean speechBubbles = false;
    public static int chatSound = 0;
    /** The hotbar and bars drawn over the chat instead of under it. */
    public static boolean hudOverChat = true;
    /** How dark the bar behind the chat text is (0-1; 1 = vanilla). */
    public static float chatBgOpacity = 0.0F; // 50% = vanilla's look; 100% = solid black
    public static boolean hearChatSounds = true;
    /** How loud other players' chat sounds are (0-1). */
    public static float chatSoundVolume = 1.0F;
    /** Leave out the chat line of a message whose bubble is wholly on screen. */
    public static boolean hideBubbleChat = true;
    /** Misc: every options page as one column of long buttons. */
    public static boolean verticalMenus = false;
    /** Settings pages with a list of all pages beside them (GuiMcplusOptions.panel). */
    public static boolean panelMenus = true;
    /** GUI Scale is half a step bigger than gameSettings.guiScale (2.5 for 2). */
    public static boolean guiScaleHalf = false;
    /** Screen gamma like the console editions (0..1, 0.5 = unchanged; McplusGamma). */
    public static float screenGamma = 0.5F;
    /** Resource pack stack, bottom first, names split by |. Empty = the one in options.txt (skin). */
    public static String resourcePacks = "";
    /** Resource packs change menus and the HUD too (Resource Packs screen). */
    public static boolean packInterface = false;
    /** Change Skin: the pack skin worn ("Pack/Skin", URL-encoded; empty = the account's own) and the favourites. */
    public static String skin = "";
    public static String favouriteSkins = "";
    /** Modern Textures was made and put on (once; taking it off later is kept). */
    public static boolean modernPackBuilt = false;
    /** 0 auto, 1 Xbox, 2 PlayStation. */
    public static int controllerLayout = 0;
    /** Console-style crafting menu: 0 with a controller, 1 always, 2 off. */
    public static int consoleCrafting = 0;
    // controller buttons for each action (McplusController button numbers, -1 = none)
    public static int padJump = 0;          // A
    public static int padDrop = 1;          // B
    public static int padCrafting = 2;      // X
    public static int padInventory = 3;     // Y
    public static int padHotbarLeft = 4;    // LB
    public static int padHotbarRight = 5;   // RB
    public static int padPerspective = 6;   // Back
    public static int padPause = 7;         // Start
    public static int padSprint = 8;        // left stick click
    public static int padSneak = 9;         // right stick click (toggles)
    public static int padPlayerList = -1;   // unbound (the Players menu on D-pad left lists everyone)
    public static int padPlayers = 12;      // D-pad left: the Players menu
    public static int padChat = 10;         // D-pad up: chat (with the on-screen keyboard; "/" for commands)
    /** Saved controller layout version: 0 = before chat moved to D-pad up (load() moves the old defaults). */
    public static int padLayout = 0;
    public static int padCommandsMenu = 13; // the Commands menu: D-pad right
    public static int padIsometric = -1;    // isometric screenshots: not bound
    public static int padPickBlock = 11;    // D-pad down
    public static int padAttack = 15;       // RT
    public static int padUse = 14;          // LT

    // ---- sound ----
    /** Time between music tracks: 0 default (10-20 min), 1 frequent (2.5-5 min), 2 constant. */
    public static int musicFrequency = 0;
    /** Music on the title screen and menus (in game it follows the frequency). */
    public static boolean menuMusic = true;
    /** Plays the unused tracks added to the game (run/assets/sounds/music/game/new, creative_new). */
    public static boolean newMusic = true;
    /** Creative-mode tracks play only in creative mode (off: in every game mode). */
    public static boolean gamemodeMusic = true;
    /** Silent while another window is in front. */
    public static boolean muteInBackground = false;
    /** How loud each kind of sound is (0-1), on top of the Sound slider. See McplusSounds. */
    public static float volRecords = 1.0F;
    public static float volWeather = 1.0F;
    public static float volBlocks = 1.0F;
    public static float volHostile = 1.0F;
    public static float volFriendly = 1.0F;
    public static float volPlayers = 1.0F;
    public static float volAmbient = 1.0F;
    public static float volMenu = 1.0F;
    /** Index into AUTOSAVE_TICKS. */
    public static int autosave = 0;
    public static final int[] AUTOSAVE_TICKS = {900, 2400, 6000, 12000};
    public static final String[] AUTOSAVE_NAMES = {"45 s", "2 min", "5 min", "10 min"};

    private static File file;
    private static boolean loadedFromFile;

    private McplusOptions() {}

    public static boolean wasLoaded() {
        return loadedFromFile;
    }

    // ---- derived values ----

    public static int mipmapLevel() {
        return mipmaps == 0 ? 0 : mipmaps == 1 ? 2 : 4;
    }

    public static boolean mipmapLinear() {
        return mipmaps >= 2;
    }

    public static int anisotropic() {
        return mipmaps == 3 ? 16 : 1;
    }

    public static float fogStart() {
        return Math.min(95, fogStartAt) / 100.0F;
    }

    public static boolean fogOff() {
        return fogStartAt >= 100;
    }

    public static long chunkBudgetNanos(boolean standingStill) {
        long ms = chunkLoading == 0 ? 500000L : chunkLoading == 1 ? 1000000L : 3000000L;
        return chunkLoading > 0 && standingStill ? ms * 3 : ms;
    }

    private static final java.util.Map<String, Object> DEFAULTS = new java.util.HashMap<String, Object>();

    static {
        for (Field f : McplusOptions.class.getFields()) {
            if (Modifier.isStatic(f.getModifiers()) && !Modifier.isFinal(f.getModifiers())) {
                try {
                    DEFAULTS.put(f.getName(), f.get(null));
                } catch (Exception e) {
                    // cannot happen for public fields
                }
            }
        }
    }

    static Object defaultValue(String field) {
        return DEFAULTS.get(field);
    }

    /** Kept by Reset Video Settings: the window, its size, GUI scale halves, packs and the menu picture rotation. */
    private static final java.util.Set<String> KEEP_ON_RESET = new java.util.HashSet<String>(java.util.Arrays.asList(
        "windowMode", "lastFullMode", "resolutionW", "resolutionH", "guiScaleHalf", "resourcePacks", "packInterface", "modernPackBuilt", "lastPanorama", "settingsVersion"));

    /** Back to defaults (window, resolution and GUI scale are left alone). */
    public static void resetDefaults() {
        for (Field f : McplusOptions.class.getFields()) {
            // the controller settings have their own page and reset
            if (DEFAULTS.containsKey(f.getName()) && !KEEP_ON_RESET.contains(f.getName())
                && !f.getName().startsWith("pad") && !f.getName().startsWith("controller")) {
                try {
                    f.set(null, DEFAULTS.get(f.getName()));
                } catch (Exception e) {
                    // ignore
                }
            }
        }
        save();
    }


    public static void load(File dir) {
        file = new File(dir, "optionsplus.txt");
        boolean fresh = !file.exists() || file.length() == 0;
        loadFile();
        upgrade(fresh);
        if (padLayout < 1) {
            // chat took D-pad up from the player list, which moved to D-pad right (only where they were the defaults)
            if (padPlayerList == 10) {
                padPlayerList = 13;
            }
            if (padChat == 13) {
                padChat = 10;
            }
            padLayout = 1;
        }
        if (padLayout < 2) {
            if (padPlayerList == 13) {
                padPlayerList = -1; // the player list is unbound by default now
            }
            padLayout = 2;
        }
        if (padLayout < 3) {
            // 1.7: the Commands menu on D-pad right by default (if nothing else has it)
            if (padCommandsMenu == -1 && padPlayerList != 13 && padChat != 13 && padPlayers != 13 && padPickBlock != 13) {
                padCommandsMenu = 13;
            }
            padLayout = 3;
        }
        // self-test overrides: -Dmcplus.opt.<field>=<value>
        for (Field f : McplusOptions.class.getFields()) {
            String v = System.getProperty("mcplus.opt." + f.getName());
            if (v != null && !Modifier.isFinal(f.getModifiers())) {
                try {
                    if (f.getType() == int.class) {
                        f.setInt(null, Integer.parseInt(v));
                    } else if (f.getType() == float.class) {
                        f.setFloat(null, Float.parseFloat(v));
                    } else if (f.getType() == boolean.class) {
                        f.setBoolean(null, Boolean.parseBoolean(v));
                    } else if (f.getType() == String.class) {
                        f.set(null, v);
                    }
                } catch (Exception e) {
                    // ignore
                }
            }
        }
    }

    private static void loadFile() {
        if (!file.exists()) {
            return;
        }
        shaderPack = ""; // settings from before there were shaders: none, as they had
        try (BufferedReader r = new BufferedReader(new FileReader(file))) {
            String line;
            while ((line = r.readLine()) != null) {
                int c = line.indexOf(':');
                if (c <= 0) {
                    continue;
                }
                try {
                    Field f = McplusOptions.class.getField(line.substring(0, c));
                    if (!Modifier.isStatic(f.getModifiers()) || Modifier.isFinal(f.getModifiers())) {
                        continue;
                    }
                    String v = line.substring(c + 1).trim();
                    if (f.getType() == int.class) {
                        f.setInt(null, Integer.parseInt(v));
                    } else if (f.getType() == float.class) {
                        f.setFloat(null, Float.parseFloat(v));
                    } else if (f.getType() == boolean.class) {
                        f.setBoolean(null, Boolean.parseBoolean(v));
                    } else if (f.getType() == String.class) {
                        f.set(null, v);
                    }
                } catch (Exception e) {
                    // unknown or bad line: ignore
                }
            }
            loadedFromFile = true;
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    /**
     * Which settings upgrades this file has had (saved like any option). Settings saved by an older version keep
     * their old values, so features that became on by default later would stay off after updating: each upgrade
     * below turns them on once. New files start at SETTINGS_VERSION (the defaults already have them).
     */
    public static int settingsVersion = 0;
    private static final int SETTINGS_VERSION = 13;

    private static void upgrade(boolean fresh) {
        if (fresh) {
            settingsVersion = SETTINGS_VERSION;
            return;
        }
        if (settingsVersion < 1) {
            // 1.6: Coloured Lighting and Dynamic Lights on by default; the Default preset (mipmaps 2, SMAA)
            // replaces Normal as the defaults, so untouched Normal settings move to it
            colouredLight = true;
            dynamicLights = true;
            if (mipmaps == 1 && antialiasing == -1) {
                mipmaps = 2;
                antialiasing = -2;
            }
        }
        if (settingsVersion < 2) {
            cloudsFollowRender = true; // 1.7: clouds reach the render distance by default
        }
        if (settingsVersion < 3) {
            modernHorse = true; // 1.9: the newer horse shape by default
        }
        if (settingsVersion < 4) {
            // 1.9: Background Chunk Building and Low Latency VSync on for everyone
            threadedChunks = true;
            vsyncLowLatency = true;
        }
        if (settingsVersion < 5) {
            fogStartAt = fog == 0 ? 5 : fog == 2 ? 60 : fog == 3 ? 100 : 25; // the Fog Start slider took over from Fog
        }
        if (settingsVersion < 7) {
            fogStartAt = 25; // the default Fog Start
            if (hotbarHeight >= 2) {
                hotbarHeight = 8; // Hotbar Height became a slider: the old Console step
            }
        }
        if (settingsVersion < 8) {
            chatBgOpacity *= 0.5F; // the slider now reaches solid black: the old 100% (vanilla) is 50%
        }
        if (settingsVersion < 9 && colourIntensity == 1.0F) {
            colourIntensity = 1.25F; // the new default
        }
        if (settingsVersion < 6) {
            hudOverChat = true; // HUD Over Chat on by default
        }
        if (settingsVersion < 10) { // new defaults, where the old ones were kept
            betaColours = true;
            naturalTextures = true;
            locatorBar = true;
            voidFog = false;
            colourIntensity = colourIntensity == 1.25F ? 1.5F : colourIntensity;
            hotbarHeight = hotbarHeight == 1 ? 4 : hotbarHeight;
            chatSound = chatSound == 2 ? 1 : chatSound;
            chatBgOpacity = chatBgOpacity == 0.5F ? 0.0F : chatBgOpacity;
            fogStartAt = fogStartAt == 25 ? 50 : fogStartAt;
        }
        if (settingsVersion < 11) {
            lowFire = !shaderPack.isEmpty() || heldTorch3d; // part of the Enhanced look, not of Vanilla's
        }
        if (settingsVersion < 12 && !verticalMenus) {
            panelMenus = true; // Settings Layout: Side Panel by default
        }
        if (settingsVersion < 13) {
            speechBubbles = false; // both off by default
            chatSound = chatSound == 1 ? 0 : chatSound;
        }
        if (settingsVersion != SETTINGS_VERSION) {
            settingsVersion = SETTINGS_VERSION;
            save();
        }
    }

    public static void save() {
        if (file == null) {
            return;
        }
        try (PrintWriter w = new PrintWriter(file)) {
            for (Field f : McplusOptions.class.getFields()) {
                if (Modifier.isStatic(f.getModifiers()) && !Modifier.isFinal(f.getModifiers())) {
                    w.println(f.getName() + ":" + f.get(null));
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    // ---- helpers used by the render code ----

    /** Ambient Particles OFF hides these (by vanilla particle name). */
    public static boolean particleAllowed(String name) {
        if (ambientParticles) {
            return true;
        }
        switch (name) {
            case "smoke":
            case "largesmoke":
            case "flame":
            case "depthsuspend":
            case "suspended":
            case "townaura":
            case "dripWater":
            case "dripLava":
            case "portal":
                return false;
            default:
                return true;
        }
    }

    /** Max framerate slider -> vanilla VSync / limit fields (limitFramerate 1 means "use maxFps"). */
    public static void applyMaxFps(GameSettings gs, boolean live) {
        gs.enableVsync = maxFps == 0;
        gs.limitFramerate = maxFps == 0 || maxFps >= 260 ? 0 : 1;
        if (live) {
            org.lwjgl.opengl.Display.setVSyncEnabled(gs.enableVsync);
        }
    }

}
