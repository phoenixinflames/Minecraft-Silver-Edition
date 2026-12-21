package net.minecraft.src;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * mcplus: Video Settings, split into four short pages (plus Reset). Related switches are folded into single
 * settings (e.g. Mipmaps covers level, filtering and anisotropy; Sky covers sun, moon and stars).
 */
public final class McplusOptionPages {
    private McplusOptionPages() {}

    private static Minecraft mc() {
        return Minecraft.getMinecraft();
    }

    private static void reloadChunks() {
        if (mc().renderGlobal != null) {
            mc().renderGlobal.loadRenderers();
        }
    }

    private static McplusOption action(String label, Runnable r, String... help) {
        return new McplusOption(label, help) {
            @Override
            public String text(Minecraft mc) {
                return label;
            }

            @Override
            public void click(Minecraft mc, GuiScreen screen, int dir) {
                r.run();
            }
        };
    }

    /** A page with its entries in the given order (indexes into the list below), pairs of related settings side by side. */
    private static GuiMcplusOptions ordered(GuiScreen parent, String title, boolean slidersHalf, int[] order, McplusOption... o) {
        List<McplusOption> l = new ArrayList<McplusOption>();
        for (int i : order) {
            l.add(o[i]);
        }
        GuiMcplusOptions g = new GuiMcplusOptions(parent, title, l);
        g.slidersHalf = slidersHalf;
        return g;
    }

    public static List<McplusOption> video() {
        List<McplusOption> o = new ArrayList<McplusOption>();
        o.add(McplusOption.slider("Graphics Preset", () -> (pendingPreset >= 0 ? pendingPreset : currentPreset() + 1) / 4.0F,
            v -> pendingPreset = Math.round(v * 4), () -> pendingPreset >= 0 ? PRESET_NAMES[pendingPreset] : PRESET_NAMES[currentPreset() + 1],
            McplusOptionPages::applyPreset,
            "Sets all the graphics settings at once (render distance too).", "Fast: lowest, for slow PCs. Normal: medium.",
            "Default: the standard settings (Normal, sharper, coloured light).", "Fancy: everything maxed out.",
            "Changes when you let go of the slider; you can still adjust", "single settings afterwards (then it shows Custom).").steps(4));
        o.add(McplusOption.page("Display", McplusOptionPages::display, "Window mode, framerate, GUI scale, brightness, FPS overlay, vignette."));
        o.add(McplusOption.page("Graphics", McplusOptionPages::graphics, "How blocks look: graphics level, lighting, textures, smoothing."));
        o.add(McplusOption.page("Sky & Effects", McplusOptionPages::effects, "Sky, clouds, fog, weather, particles and chunk fade-in."));
        o.add(McplusOption.page("Performance", McplusOptionPages::performance, "Render and simulation distance, chunk loading, culling, autosave."));
        o.add(action("Reset Video Settings", McplusOptionPages::resetVideo, "Every video setting back to default, graphics on the Default preset.", "Window mode, resolution and GUI scale are kept.").wide());
        return o;
    }

    /** Reset Video Settings: defaults, graphics on the Default preset; window, resolution and GUI scale kept. */
    static void resetVideo() {
        McplusOptions.resetDefaults();
        GameSettings g = mc().gameSettings; // vanilla's video options too
        g.gammaSetting = 0.0F;
        g.viewBobbing = true;
        g.showCape = true;
        g.serverTextures = true;
        applyPreset(DEFAULT_PRESET);
        g.saveOptions();
        McplusOptions.applyMaxFps(g, true);
        McplusMipmaps.apply();
        reloadChunks();
    }

    /** Self-test: the preset the settings match (Custom, Fast, Normal, Default, Fancy). */
    static String presetName() {
        return PRESET_NAMES[currentPreset() + 1];
    }

    public static GuiScreen misc(GuiScreen parent) {
        return ordered(parent, "Misc Settings", false, new int[] {11, 0, 13, 10, 5, 6, 1, 7, 2, 4, 3, 14, 8, 9, 12},
            McplusOption.cycle("Menu Background", new String[] {"Classic", "Console"}, () -> McplusOptions.panorama, v -> McplusOptions.panorama = v, null,
                "Classic: the spinning, blurred panorama.", "Console: a wide picture slowly scrolling past, like the console", "editions (a different one each time the menu opens)."),
            McplusOption.toggle("Fading Hotbar", () -> McplusOptions.hotbarFade, v -> McplusOptions.hotbarFade = v, null,
                "The hotbar fades away after a few seconds when nothing", "changes and comes back when you switch items, pick", "something up, or your health, food or armour changes."),
            McplusOption.toggle("3D Skin Layers", () -> McplusOptions.skin3d, v -> McplusOptions.skin3d = v, null,
                "Hats, jackets, sleeves and trousers on players' skins stand out", "in 3D instead of being painted flat (up to 12 blocks away)."),
            McplusOption.slider("3D Skin Depth", () -> (McplusOptions.skin3dDepth - 1) / 11.0F,
                v -> McplusOptions.skin3dDepth = 1 + Math.round(v * 11),
                () -> new java.math.BigDecimal(McplusOptions.skin3dDepth / 8.0).stripTrailingZeros().toPlainString() + " px", null,
                "How far 3D skin layers stand out, in skin pixels.").steps(11),
            McplusOption.toggle("Modern Horse Model", () -> McplusOptions.modernHorse, v -> McplusOptions.modernHorse = v, null,
                "Horses, donkeys and mules have the newer shape from", "Minecraft 1.15 on: straight legs, a longer head and a hanging", "tail. Off: 1.6.4's own horse."),
            McplusOption.cycle("Paperdoll", new String[] {"OFF", "Auto", "Always"}, () -> McplusOptions.paperdoll, v -> McplusOptions.paperdoll = v, null,
                "A small model of you in the top left, like the console editions.", "Auto: while you sprint, sneak, fly, jump, ride, eat or get hurt."),
            McplusOption.slider("Hotbar Height", () -> McplusOptions.hotbarHeight / 8.0F, v -> McplusOptions.hotbarHeight = Math.round(v * 8),
                () -> McplusOptions.hotbarHeight == 0 ? "Bottom" : McplusOptions.hotbarHeight == 8 ? "Console" : String.valueOf(McplusOptions.hotbarHeight), null,
                "Lifts the hotbar, health and chat off the bottom edge.", "Bottom: at the edge like vanilla. Console: high up like the", "console editions.").steps(8),
            McplusOption.cycle("Name Tags", new String[] {"Vanilla", "Console"}, () -> McplusOptions.consoleNameTags ? 1 : 0, v -> McplusOptions.consoleNameTags = v == 1, null,
                "How the names above other players look.", "Console: framed in each player's colour, the same colour", "as their arrow on maps. Vanilla: the plain dark box."),
            McplusOption.toggle("Beta Grass Colours", () -> McplusOptions.betaColours, v -> McplusOptions.betaColours = v, McplusOptionPages::reloadChunks,
                "Grass and leaves a rich green like in Beta, still a little", "different in each biome; snowy places a duller green, only",
                "deserts brown. Beta 1.7.3 worlds always use Beta's own colours."),
            McplusOption.toggle("Riding Hand Fix", () -> McplusOptions.ridingHandFix, v -> McplusOptions.ridingHandFix = v, null,
                "While riding a boat, minecart, horse or pig your arm", "in first person stays in its normal place (vanilla", "showed it raised up in front of you)."),
            McplusOption.toggle("Check for Updates", () -> McplusOptions.checkUpdates, v -> McplusOptions.checkUpdates = v, null,
                "When the game starts, ask GitHub whether a newer", "Minecraft SE is out. The title screen shows it top left", "with a button that installs it (worlds and settings kept)."),
            McplusOption.cycle("Menu Style", new String[] {"Java", "LCE"}, () -> McplusOptions.menuPanorama ? 1 : 0, v -> McplusOptions.menuPanorama = v == 1, null,
                "LCE: like the console editions, menus outside a world keep", "the title screen's moving background instead of dirt, lists",
                "of worlds and servers are buttons in a console border, and", "the background picture changes only after you leave a world.",
                "Java: dirt backgrounds and plain lists, as in vanilla."),
            McplusOption.toggle("World Sync", () -> McplusOptions.worldSync, v -> McplusOptions.worldSync = v, McplusSyncUi::optionChanged,
                "Copy worlds between your own devices (PC 1 and PC 2, say)", "on the same home network: Select World > Send",
                "World or Receive World. While both games are open, a newer copy of a world", "on the other device is offered on the title screen."),
            McplusOption.toggle("Vertical Menus", () -> McplusOptions.verticalMenus, v -> McplusOptions.verticalMenus = v, null,
                "Every options page as one column of long buttons, like", "the console editions, instead of two columns.",
                "Long pages scroll with the mouse wheel or right stick."),
            McplusOption.toggle("Dynamic Ore Lighting", () -> McplusOptions.oreLighting, v -> McplusOptions.oreLighting = v,
                () -> { McplusColorLight.oresChanged(); reloadChunks(); },
                "The ore in ore blocks glows in its own colour, and with", "Coloured Lighting it lights the stone round it.", "Needs Dynamic Lights (Graphics)."));
    }

    public static GuiScreen controller(GuiScreen parent) {
        return controller(parent, false);
    }

    /** Controller Settings; `keyboard` adds a way on to the keyboard's controls (Controls opened with a controller). */
    public static GuiScreen controller(GuiScreen parent, boolean keyboard) {
        String name = McplusController.padName();
        List<McplusOption> o = new ArrayList<McplusOption>(Arrays.asList(
            McplusOption.toggle("Controller", () -> McplusOptions.controller, v -> McplusOptions.controller = v, null,
                name == null ? "No controller connected (plugging one in works any time)." : "Connected: " + name,
                "Left stick move, right stick look. Buttons: see Button Mapping.", "In menus: left stick or D-pad, A click, X right-click,",
                "Y quick move, B back, right stick scroll.").wide(),
            McplusOption.cycle("Console Crafting", new String[] {"With Controller", "Always", "Off"}, () -> McplusOptions.consoleCrafting,
                v -> McplusOptions.consoleCrafting = v, null, "Crafting tables open the console-style crafting menu:", "only while you're using a controller, always, or never.",
                "The Crafting button on the pad always opens it (2x2).").wide(),
            McplusOption.cycle("Console Sounds", new String[] {"With Controller", "Always", "Off"}, () -> McplusOptions.consoleSounds,
                v -> McplusOptions.consoleSounds = v, null, "The Xbox 360 Edition's menu sounds: press, select, back,", "scroll and crafting. Only while you're using a controller,", "always, or never.").wide(),
            McplusOption.slider("Look Speed", () -> (McplusOptions.controllerLook - 1) / 9.0F,
                v -> McplusOptions.controllerLook = 1 + Math.round(v * 9), () -> String.valueOf(McplusOptions.controllerLook), null,
                "How fast the right stick turns the camera.").steps(9),
            McplusOption.slider("Cursor Speed", () -> (McplusOptions.controllerCursor - 1) / 9.0F,
                v -> McplusOptions.controllerCursor = 1 + Math.round(v * 9), () -> String.valueOf(McplusOptions.controllerCursor), null,
                "How fast the left stick moves the cursor in menus.").steps(9),
            McplusOption.toggle("Invert Look", () -> McplusOptions.controllerInvert, v -> McplusOptions.controllerInvert = v, null,
                "Push the right stick up to look down."),
            McplusOption.cycle("Button Icons", new String[] {"Auto", "Xbox", "PlayStation"}, () -> McplusOptions.controllerLayout,
                v -> McplusOptions.controllerLayout = v, null, "Which button pictures the prompts show. Auto picks PlayStation", "for Sony pads, Xbox for the rest. Only changes the pictures."),
            McplusOption.toggle("Include Mouse in Controller Inputs", () -> McplusOptions.padMouse, v -> McplusOptions.padMouse = v, null,
                "For trackpads (Steam Input, laptops): while you use a controller,", "the mouse moves the controller's cross in menus instead of",
                "switching back to the mouse pointer, so prompts and menus", "stay in controller mode.").wide(),
            McplusOption.toggle("In-Game Button Prompts", () -> McplusOptions.padGamePrompts, v -> McplusOptions.padGamePrompts = v, null,
                "While playing with a controller, shows what the main buttons do", "at the bottom left (Crafting, Inventory, Place, Mine...)."),
            McplusOption.page("Button Mapping", GuiMcplusPadMapping::new, "Choose which buttons do what in game.").wide()));
        if (keyboard) {
            o.add(McplusOption.page("Keyboard Controls", s -> new GuiControls(s, mc().gameSettings),
                "The keys for playing with a keyboard and mouse.").wide());
        }
        return new GuiMcplusOptions(parent, "Controller Settings", o);
    }

    public static GuiScreen display(GuiScreen parent) {
        return ordered(parent, "Display Settings", true, new int[] {5, 4, 0, 1, 6, 8, 2, 3, 7, 9, 10},
            McplusOption.slider("Max Framerate", () -> fpsToSlider(McplusOptions.maxFps), v -> {
                McplusOptions.maxFps = sliderToFps(v);
                McplusOptions.applyMaxFps(mc().gameSettings, true);
            }, () -> McplusOptions.maxFps == 0 ? "VSync" : McplusOptions.maxFps >= 260 ? "Unlimited" : McplusOptions.maxFps + " fps", null,
                "VSync matches your monitor. Unlimited has no cap."),
            McplusOption.toggle("Low Latency VSync", () -> McplusOptions.vsyncLowLatency, v -> McplusOptions.vsyncLowLatency = v, null,
                "Only with Max Framerate on VSync. Starts each frame as late as it can", "and still make the monitor's next refresh, so the mouse is read", "just before the picture is shown. Turn it off if it stutters."),
            McplusOption.vanilla(EnumOptions.GAMMA, "Brightness of dark areas."),
            McplusOption.slider("Gamma", () -> McplusOptions.screenGamma, v -> McplusOptions.screenGamma = Math.round(v * 100) / 100.0F,
                () -> Math.abs(McplusOptions.screenGamma - 0.5F) < 0.01F ? "Normal" : Math.round(McplusOptions.screenGamma * 100) + "%", null,
                "Lightens or darkens the whole screen, menus too,", "like the console editions' Gamma. 50% changes nothing.").steps(100),
            McplusOption.slider("Resolution", () -> resolutionIndex() / (float) Math.max(1, Minecraft.mcplusResolutions().size() - 1),
                v -> pendingResolution = Math.round(v * (Minecraft.mcplusResolutions().size() - 1)), McplusOptionPages::resolutionText,
                McplusOptionPages::applyResolution,
                "Fullscreen: the screen's mode (lower is faster but blurrier).", "Windowed: the window's size. Borderless always uses", "the screen's own. Changes when you let go of the slider.").wide(),
            McplusOption.slider("Window", () -> windowShown() / 2.0F, v -> pendingWindow = Math.round(v * 2),
                () -> WINDOW_NAMES[windowShown()], McplusOptionPages::applyWindow,
                "Borderless covers the screen like Fullscreen but alt-tabs instantly", "and is just as fast on Windows 10/11. Fullscreen changes the", "monitor's mode, which makes the screen blink for a moment.", "F11 switches between windowed and your fullscreen choice.", "Changes when you let go of the slider.").steps(2).wide(),
            McplusOption.slider("GUI Scale", () -> guiScaleShown() / (float) guiScaleSteps(),
                v -> pendingGuiScale = Math.round(v * guiScaleSteps()),
                () -> guiScaleShown() == 0 ? "Auto (" + guiScaleFit() + ")" : guiScaleText(guiScaleShown()),
                McplusOptionPages::applyGuiScale,
                "Size of menus and the HUD, in half steps. Auto picks the biggest", "whole size that fits. Changes when you let go of the slider."),
            McplusOption.vanilla(EnumOptions.VIEW_BOBBING, "Camera bobs while walking."),
            McplusOption.cycle("FPS Overlay", new String[] {"OFF", "FPS", "FPS + Graph"}, () -> McplusOptions.overlay, v -> McplusOptions.overlay = v, null,
                "FPS counter in the corner. Graph adds a frame time chart at the bottom", "(green = over 60 fps, yellow = over 30, red = slower)."),
            McplusOption.toggle("Vignette", () -> McplusOptions.vignette, v -> McplusOptions.vignette = v, null,
                "The dark shading around the edges of the screen in game", "(Fancy graphics only)."),
            McplusOption.vanilla(EnumOptions.USE_SERVER_TEXTURES, "Use resource packs offered by servers."));
    }

    public static GuiScreen graphics(GuiScreen parent) {
        return ordered(parent, "Graphics Settings", true, new int[] {1, 0, 8, 9, 10, 7, 2, 3, 4, 5, 6, 11},
            McplusOption.slider("Smooth Lighting", () -> mc().gameSettings.ambientOcclusion == 0 ? 0.0F : McplusOptions.aoLevel, v -> {
                int step = Math.round(v * 10);
                mc().gameSettings.ambientOcclusion = step == 0 ? 0 : 2;
                if (step > 0) {
                    McplusOptions.aoLevel = step / 10.0F;
                }
            }, () -> mc().gameSettings.ambientOcclusion == 0 ? "OFF" : Math.round(McplusOptions.aoLevel * 100) + "%", McplusOptionPages::reloadChunks,
                "Soft shadows in corners and under blocks, and how dark they are.", "100% is vanilla Maximum."),
            McplusOption.vanilla(EnumOptions.GRAPHICS, "Fast: solid leaves, flat dropped items, simpler clouds.", "Fancy: see-through leaves, 3D items, screen vignette."),
            McplusOption.vanilla(EnumOptions.MCPLUS_BIOME_BLEND, "Blends grass, leaf and water colours across biome borders."),
            McplusOption.cycle("Better Grass", new String[] {"OFF", "Fast", "Fancy"}, () -> McplusOptions.betterGrass, v -> McplusOptions.betterGrass = v, McplusOptionPages::reloadChunks,
                "Grass and snowy blocks look grassy/snowy on the sides.", "Fast: every side. Fancy: only where the grass carries on down a slope."),
            McplusOption.toggle("Natural Textures", () -> McplusOptions.naturalTextures, v -> McplusOptions.naturalTextures = v, McplusOptionPages::reloadChunks,
                "Randomly turns grass, dirt, sand and stone tops to hide the tiling grid."),
            McplusOption.cycle("Mipmaps", new String[] {"OFF", "Low", "High", "Max"}, () -> McplusOptions.mipmaps, v -> McplusOptions.mipmaps = v, McplusMipmaps::apply,
                "Smooths distant textures and stops them shimmering.", "Max also sharpens textures seen at shallow angles."),
            McplusOption.cycle("Antialiasing", new String[] {"OFF", "FXAA", "SMAA", "MSAA Low", "MSAA Medium", "MSAA High"},
                () -> McplusOptions.antialiasing <= 0 ? -McplusOptions.antialiasing : 2 + Integer.numberOfTrailingZeros(McplusOptions.antialiasing),
                v -> McplusOptions.antialiasing = v <= 2 ? -v : 1 << (v - 2), null, "Smooths jagged edges. Changes apply instantly.",
                "FXAA and SMAA are fast and also smooth leaves and grass;", "MSAA is sharpest but much slower (High halves FPS)."),
            McplusOption.toggle("Animated Textures", () -> McplusOptions.animatedTextures, v -> McplusOptions.animatedTextures = v, null,
                "Moving water, lava, fire and portals."),
            McplusOption.toggle("Coloured Lighting", () -> McplusOptions.colouredLight, v -> McplusOptions.colouredLight = v, () -> { McplusColorLight.update(); reloadChunks(); },
                "Torches, lava, redstone, portals and other lights light", "their surroundings in their own colour. Needs Vertex Buffers."),
            McplusOption.slider("Colour Intensity", () -> McplusOptions.colourIntensity / 2.0F, v -> McplusOptions.colourIntensity = Math.round(v * 20) / 10.0F,
                () -> Math.round(McplusOptions.colourIntensity * 100) + "%", null,
                "How strong the colours of Coloured Lighting are.", "0% is white light, 100% normal, 200% twice as colourful.").steps(20),
            McplusOption.toggle("Dynamic Lights", () -> McplusOptions.dynamicLights, v -> McplusOptions.dynamicLights = v,
                () -> { McplusColorLight.oresChanged(); reloadChunks(); },
                "Torches and other glowing items light up their", "surroundings when held or dropped, as do burning mobs,",
                "fireballs, lit TNT and explosions. Needs Vertex Buffers."),
            McplusOption.cycle("Mob Distance", new String[] {"Vanilla", "2x", "3x", "4x"}, () -> McplusOptions.mobDistance - 1, v -> McplusOptions.mobDistance = v + 1, null,
                "How far away mobs are still drawn, so they don't pop in", "close by. In your own worlds they are also sent from further;",
                "on servers only up to what the server sends (about 80 blocks)."));
    }

    public static GuiScreen effects(GuiScreen parent) {
        return ordered(parent, "Sky & Effects", true, new int[] {0, 5, 1, 2, 3, 4, 6, 7, 8, 9},
            McplusOption.cycle("Sky", new String[] {"Full", "Plain", "OFF"}, () -> McplusOptions.sky, v -> McplusOptions.sky = v, null,
                "Plain hides the sun, moon and stars. OFF also hides the sky gradient."),
            McplusOption.cycle("Clouds", new String[] {"Fancy", "Fast", "OFF"}, () -> McplusOptions.clouds, v -> McplusOptions.clouds = v, null),
            McplusOption.slider("Cloud Distance", () -> McplusOptions.cloudsFollowRender ? 0.0F : (1 + Math.round((McplusOptions.cloudDistance - 8) / 4.0F)) / 15.0F,
                v -> {
                    int s = Math.round(v * 15);
                    McplusOptions.cloudsFollowRender = s == 0;
                    if (s > 0) {
                        McplusOptions.cloudDistance = 8 + (s - 1) * 4;
                    }
                },
                () -> McplusOptions.cloudsFollowRender ? "Render Distance" : McplusOptions.cloudDistance + " chunks", null,
                "How far away clouds are drawn. They fade out at the edge.", "All the way down: as far as your render distance.").steps(15),
            McplusOption.slider("Cloud Height", () -> (McplusOptions.cloudHeight - 64) / 256.0F, v -> McplusOptions.cloudHeight = 64 + Math.round(v * 32) * 8,
                () -> McplusOptions.cloudHeight == 128 ? "128 (Vanilla)" : String.valueOf(McplusOptions.cloudHeight), null,
                "How high up the clouds are, in blocks. 128 is normal for 1.6.4,", "newer versions have them at 192.").steps(32),
            McplusOption.slider("Fog Start", () -> McplusOptions.fogStartAt / 100.0F, v -> McplusOptions.fogStartAt = Math.round(v * 20) * 5,
                () -> McplusOptions.fogOff() ? "No Fog" : McplusOptions.fogStartAt + "%", null,
                "How far out fog begins, as a share of your render distance (normally 25%).", "All the way up turns distance fog off (not underwater, in lava or in the Nether).").steps(20),
            McplusOption.cycle("Fog Style", new String[] {"Classic", "Smooth"}, () -> McplusOptions.skyFog ? 1 : 0, v -> McplusOptions.skyFog = v == 1, null,
                "Smooth: round fog that stays put when you look around, coloured by the sunset glow in", "each direction, so far land melts into the dusk sky. Classic: vanilla's fog and sunset."),
            McplusOption.cycle("Weather", new String[] {"Fancy", "Fast", "OFF"}, () -> McplusOptions.weather, v -> McplusOptions.weather = v, null,
                "How falling rain and snow is drawn. OFF only hides it; it still rains."),
            McplusOption.vanilla(EnumOptions.PARTICLES, "How many particles are shown."),
            McplusOption.toggle("Ambient Particles", () -> McplusOptions.ambientParticles, v -> McplusOptions.ambientParticles = v, null,
                "Torch smoke and flames, drips, void specks, rain splashes and portal swirls."),
            McplusOption.cycle("Chunk Fade-In", new String[] {"OFF", "Quick", "Smooth"}, () -> McplusOptions.chunkFade, v -> McplusOptions.chunkFade = v, null,
                "Newly loaded terrain fades in instead of popping in."));
    }

    public static GuiScreen performance(GuiScreen parent) {
        return ordered(parent, "Performance Settings", true, new int[] {0, 1, 3, 2, 4, 7, 6, 5, 8},
            McplusOption.vanilla(EnumOptions.MCPLUS_RENDER_CHUNKS, "How far you can see, in chunks (16 blocks each).", "Over 16 needs a fast PC and loads a lot of world."),
            McplusOption.slider("Simulation Distance", () -> McplusOptions.simDistance <= 0 ? 1.0F : (McplusOptions.simDistance - 5) / 28.0F,
                v -> { int n = 5 + Math.round(v * 28); McplusOptions.simDistance = n > 32 ? 0 : n; },
                () -> McplusOptions.simDistance <= 0 ? "Vanilla" : McplusOptions.simDistance + " chunks", null,
                "How far from you mobs move, crops grow and furnaces run", "(single player and worlds you host). Vanilla: everywhere that", "is loaded. Lower freezes the world further away = less lag."),
            McplusOption.toggle("Background Chunk Building", () -> McplusOptions.threadedChunks, v -> McplusOptions.threadedChunks = v, null,
                "Builds terrain on spare CPU cores instead of between frames:", "much smoother loading. Turn off only if terrain looks wrong."),
            McplusOption.cycle("Chunk Loading", new String[] {"Smooth", "Balanced", "Fast"}, () -> McplusOptions.chunkLoading, v -> McplusOptions.chunkLoading = v, null,
                "How much time each frame goes to building terrain.", "Smooth: steadiest FPS. Fast: terrain appears quickest.", "Balanced and Fast build extra while you stand still."),
            McplusOption.toggle("Entity Culling", () -> McplusOptions.entityCulling, v -> McplusOptions.entityCulling = v, null,
                "Mobs, items, chests, signs and heads hidden behind", "solid blocks aren't drawn. Faster near caves and bases."),
            McplusOption.toggle("Nearest Chunks First", () -> McplusOptions.nearestChunksFirst, v -> McplusOptions.nearestChunksFirst = v, null,
                "Terrain loads and generates in a circle outward from you,", "starting where you are when a world opens (vanilla first", "prepared the area around the world spawn, then a square)."),
            McplusOption.toggle("Vertex Buffers", () -> McplusOptions.vertexBuffers, v -> McplusOptions.vertexBuffers = v, () -> { McplusColorLight.update(); mc().renderGlobal.loadRenderers(); },
                "Keeps terrain in compact video memory buffers instead of display", "lists: chunks appear faster and draw a bit quicker. Off = vanilla way."),
            McplusOption.toggle("Cave Culling", () -> McplusOptions.caveCulling, v -> McplusOptions.caveCulling = v, null,
                "Skips terrain, mobs and chests hidden behind solid ground", "(caves, mountains, underground). Big FPS gain, looks the same."),
            McplusOption.cycle("Autosave", McplusOptions.AUTOSAVE_NAMES, () -> McplusOptions.autosave, v -> McplusOptions.autosave = v, null,
                "How often single-player worlds save. Less often means fewer lag spikes."));
    }

    /** Slider positions: Custom keeps your own settings. */
    private static final String[] PRESET_NAMES = {"Custom", "Fast", "Normal", "Default", "Fancy"};
    /** The preset the defaults match (index into PRESET_VALUES). */
    static final int DEFAULT_PRESET = 2;
    private static int pendingPreset = -1;
    //                                 fancy  ao  blend grass natural mip  aa  anim  sky clouds fog weather particles ambient fade render
    private static final int[][] PRESET_VALUES = {
        {0, 0, 0, 0, 0, 0, 0, 0, 1, 2, 25, 1, 2, 0, 0, 6, 0, 0},
        {1, 2, 5, 0, 0, 1, -1, 1, 0, 0, 25, 0, 0, 1, 2, 12, 0, 0},
        {1, 2, 5, 0, 0, 2, -2, 1, 0, 0, 25, 0, 0, 1, 2, 12, 1, 1}, // Default: Normal with mipmaps 2, SMAA, coloured and dynamic light
        {1, 2, 7, 0, 1, 3, -2, 1, 0, 0, 25, 0, 0, 1, 2, 16, 1, 1}}; // Better Grass off in every preset; aa -1 FXAA, -2 SMAA; coloured and dynamic light in Default and Fancy

    private static int[] presetNow() {
        GameSettings g = mc().gameSettings;
        return new int[] {g.fancyGraphics ? 1 : 0, g.ambientOcclusion, g.mcplusBiomeBlend, McplusOptions.betterGrass, McplusOptions.naturalTextures ? 1 : 0,
            McplusOptions.mipmaps, McplusOptions.antialiasing, McplusOptions.animatedTextures ? 1 : 0, McplusOptions.sky, McplusOptions.clouds,
            McplusOptions.fogStartAt, McplusOptions.weather, g.particleSetting, McplusOptions.ambientParticles ? 1 : 0, McplusOptions.chunkFade, g.mcplusRenderChunks,
            McplusOptions.colouredLight ? 1 : 0, McplusOptions.dynamicLights ? 1 : 0};
    }

    /** Which preset the settings match, or -1 (Custom). */
    private static int currentPreset() {
        int[] now = presetNow();
        for (int p = 0; p < PRESET_VALUES.length; p++) {
            if (java.util.Arrays.equals(now, PRESET_VALUES[p])) {
                return p;
            }
        }
        return -1;
    }

    private static void applyPreset() {
        int p = pendingPreset;
        pendingPreset = -1;
        if (p >= 1) {
            applyPreset(p - 1);
        }
    }

    /** 0 Fast, 1 Normal, 2 Default, 3 Fancy. */
    static void applyPreset(int p) {
        int[] v = PRESET_VALUES[Math.max(0, Math.min(PRESET_VALUES.length - 1, p))];
        if (java.util.Arrays.equals(v, presetNow())) {
            return;
        }
        GameSettings g = mc().gameSettings;
        g.fancyGraphics = v[0] == 1;
        g.ambientOcclusion = v[1];
        McplusOptions.aoLevel = 1.0F;
        g.mcplusBiomeBlend = v[2];
        McplusOptions.betterGrass = v[3];
        McplusOptions.naturalTextures = v[4] == 1;
        McplusOptions.mipmaps = v[5];
        McplusOptions.antialiasing = v[6];
        McplusOptions.animatedTextures = v[7] == 1;
        McplusOptions.sky = v[8];
        McplusOptions.clouds = v[9];
        McplusOptions.fogStartAt = v[10];
        McplusOptions.weather = v[11];
        g.particleSetting = v[12];
        McplusOptions.ambientParticles = v[13] == 1;
        McplusOptions.chunkFade = v[14];
        g.mcplusRenderChunks = v[15];
        g.mcplusSyncRenderDistance();
        McplusOptions.colouredLight = v[16] == 1;
        McplusOptions.dynamicLights = v[17] == 1;
        McplusColorLight.update();
        McplusColorLight.oresChanged();
        g.saveOptions();
        McplusOptions.save();
        McplusMipmaps.apply();
        reloadChunks();
    }

    /** Resolution chosen on the slider but not applied yet (index into Minecraft.mcplusResolutions). */
    private static int pendingResolution = -1;

    private static int resolutionIndex() {
        if (pendingResolution >= 0) {
            return pendingResolution;
        }
        java.util.List<org.lwjgl.opengl.DisplayMode> l = Minecraft.mcplusResolutions();
        for (int i = 0; i < l.size(); i++) {
            if (l.get(i).getWidth() == McplusOptions.resolutionW && l.get(i).getHeight() == McplusOptions.resolutionH) {
                return i;
            }
        }
        return l.size() - 1;
    }

    private static final String[] WINDOW_NAMES = {"Windowed", "Fullscreen", "Borderless"};
    private static int pendingWindow = -1;

    private static int windowShown() {
        return pendingWindow >= 0 ? pendingWindow : McplusOptions.windowMode;
    }

    private static void applyWindow() {
        int mode = pendingWindow;
        pendingWindow = -1;
        if (mode >= 0 && mode != McplusOptions.windowMode) {
            mc().mcplusChooseWindowMode(mode);
        }
    }

    private static String resolutionText() {
        java.util.List<org.lwjgl.opengl.DisplayMode> l = Minecraft.mcplusResolutions();
        int i = Math.max(0, Math.min(l.size() - 1, resolutionIndex()));
        org.lwjgl.opengl.DisplayMode m = l.get(i);
        return m.getWidth() + "x" + m.getHeight() + (i == l.size() - 1 ? " (native)" : "");
    }

    private static void applyResolution() {
        if (pendingResolution < 0) {
            return;
        }
        java.util.List<org.lwjgl.opengl.DisplayMode> l = Minecraft.mcplusResolutions();
        int i = Math.max(0, Math.min(l.size() - 1, pendingResolution));
        pendingResolution = -1;
        McplusOptions.resolutionW = i == l.size() - 1 ? 0 : l.get(i).getWidth();
        McplusOptions.resolutionH = i == l.size() - 1 ? 0 : l.get(i).getHeight();
        McplusOptions.save();
        mc().mcplusApplyResolution();
    }

    /** mcplus: GUI scale chosen on the slider but not applied yet (rescaling mid-drag would move the slider). */
    private static int pendingGuiScale = -1;

    /** Biggest scale that still fits the window (same rule as ScaledResolution). */
    private static int guiScaleFit() {
        Minecraft mc = mc();
        int s = 1;
        while (mc.displayWidth / (s + 1) >= 320 && mc.displayHeight / (s + 1) >= 240) {
            s++;
        }
        return s;
    }

    /** Slider steps: 0 = Auto, then 1, 1.5, 2... up to the biggest half step that fits (at least one step). */
    private static int guiScaleSteps() {
        Minecraft mc = mc();
        int h = 2; // half steps: 2 = scale 1
        while (mc.displayWidth / ((h + 1) / 2.0) >= 320 && mc.displayHeight / ((h + 1) / 2.0) >= 240) {
            h++;
        }
        return Math.max(2, h - 1);
    }

    /** The slider's position: 0 Auto, k = scale 1 + (k - 1) / 2. */
    private static int guiScaleShown() {
        int v = pendingGuiScale >= 0 ? pendingGuiScale : mc().gameSettings.guiScale == 0 ? 0
            : mc().gameSettings.guiScale * 2 - 1 + (McplusOptions.guiScaleHalf ? 1 : 0);
        return Math.min(v, guiScaleSteps());
    }

    private static String guiScaleText(int k) {
        int h = k + 1;
        return h % 2 == 0 ? String.valueOf(h / 2) : h / 2 + ".5";
    }

    private static void applyGuiScale() {
        Minecraft mc = mc();
        int k = guiScaleShown();
        pendingGuiScale = -1;
        int scale = k == 0 ? 0 : (k + 1) / 2;
        boolean half = k != 0 && (k + 1) % 2 == 1;
        if (scale != mc.gameSettings.guiScale || half != McplusOptions.guiScaleHalf) {
            mc.gameSettings.guiScale = scale;
            McplusOptions.guiScaleHalf = half;
            McplusOptions.save();
            mc.gameSettings.saveOptions();
            if (mc.currentScreen != null) {
                ScaledResolution sr = new ScaledResolution(mc.gameSettings, mc.displayWidth, mc.displayHeight);
                mc.currentScreen.setWorldAndResolution(mc, sr.getScaledWidth(), sr.getScaledHeight());
            }
        }
    }

    /** Slider positions: 0 VSync, 1..25 = 10..250 fps, 26 = unlimited. */
    private static float fpsToSlider(int fps) {
        int i = fps == 0 ? 0 : fps >= 260 ? 26 : Math.max(1, Math.min(25, fps / 10));
        return i / 26.0F;
    }

    private static int sliderToFps(float v) {
        int i = Math.round(v * 26);
        return i == 0 ? 0 : i >= 26 ? 260 : i * 10;
    }
}
