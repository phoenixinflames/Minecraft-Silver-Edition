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
        if (order.length != o.length) {
            throw new IllegalArgumentException(title + ": a setting is missing from the order"); // (two never showed on Misc)
        }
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
            "Sets all graphics settings and the render distance at once. Shows Custom if you change one afterwards.").steps(4));
        o.add(McplusOption.page("Performance", McplusOptionPages::performance, "Render and simulation distance, chunk loading, culling, autosave."));
        o.add(McplusOption.page("Display", McplusOptionPages::display, "Window mode, framerate, GUI scale, brightness, FPS overlay, vignette."));
        o.add(McplusOption.page("Graphics", McplusOptionPages::graphics, "How blocks look: graphics level, lighting, textures, smoothing."));
        o.add(McplusOption.page("Sky & Effects", McplusOptionPages::effects, "Sky, clouds, fog, weather, particles and chunk fade-in."));
        o.add(McplusOption.page("Shaders", McplusOptionPages::shaders, "Silver Shaders and other shader packs."));
        o.add(action("Reset Video Settings", McplusOptionPages::resetVideo, "Resets every video setting except window mode, resolution and GUI scale.").wide());
        return o;
    }

    static GuiMcplusOptions shaders(GuiScreen parent) {
        List<McplusOption> o = new ArrayList<McplusOption>();
        java.util.function.BooleanSupplier on = () -> !McplusOptions.shaderPack.isEmpty();
        o.add(McplusOption.toggle("Shaders", () -> !McplusOptions.shaderPack.isEmpty(), v -> McplusShaderWorld.toggle(), null,
            "Turns the selected shader pack on or off. K does the same while playing.").wide());
        o.add(new McplusOption("Shader Packs", "Choose which shader pack to use: Silver Shaders or one", "from the shaderpacks folder, with that pack's own options.") {
            @Override
            public String text(Minecraft mc) {
                return "Shader Pack: " + McplusOptions.shaderChoice + "...";
            }

            @Override
            public void click(Minecraft mc, GuiScreen screen, int dir) {
                mc.displayGuiScreen(shaderPacks(screen));
            }
        }.wide());
        silver = null; // (its file may have changed)
        o.add(McplusOption.slider("Shadows", () -> (shadowPreset() + 1) / 3.0F, v -> pendingShadows = Math.round(v * 3) - 1, () -> SHADOW_NAMES[shadowPreset() + 1],
            McplusOptionPages::applyShadows, "How far, sharp and soft shadows are. Lower is faster. Advanced Options has each on its own.").steps(3).def("Medium").when(on));
        o.add(renderScale().when(on));
        o.add(McplusOption.cycle("Upscaling", McplusUpscale.KINDS, McplusUpscale::kind, v -> McplusUpscale.choose(v, McplusUpscale.step()), null,
            "Draws the world smaller, then enlarges it. Faster, but less sharp. GSR 2 looks better; FSR 1 works on older graphics cards.").def("OFF").wide().when(on));
        o.add(McplusOption.page("Advanced Options...", p -> shaderSettings(p, McplusShaderPack.BUILT_IN), "The settings of Silver Shaders.", "Other packs have theirs under Shader Pack.").wide().when(() -> McplusOptions.shaderPack.equals(McplusShaderPack.BUILT_IN)));
        return new GuiMcplusOptions(parent, "Shaders", o);
    }

    /** The world's size with shaders; with upscaling on, how good that is. */
    private static McplusOption renderScale() {
        String[] scale = {"The size the world is drawn at, compared with the window. Lower is faster but blurrier."};
        String[] quality = {"The size the world is drawn at before it is enlarged. Performance is fastest."};
        return new McplusOption("Render Scale", scale) {
            @Override
            public boolean isSlider() {
                boolean up = McplusUpscale.kind() != 0; // (asked for all the time: the slider follows the Upscaling button)
                this.steps = up ? 3 : 10;
                this.help = up ? quality : scale;
                return true;
            }

            @Override
            public String text(Minecraft mc) {
                return McplusUpscale.kind() != 0 ? "Upscaling Quality: " + McplusUpscale.stepName() : "Render Scale: " + McplusOptions.shaderQuality + "%";
            }

            @Override
            public float getSlider(Minecraft mc) {
                return McplusUpscale.kind() != 0 ? McplusUpscale.step() / 3.0F : (McplusOptions.shaderQuality - 50) / 100.0F;
            }

            @Override
            public void setSlider(Minecraft mc, float v) {
                if (McplusUpscale.kind() != 0) {
                    McplusUpscale.choose(McplusUpscale.kind(), Math.round(v * 3));
                } else {
                    McplusOptions.shaderQuality = 50 + Math.round(v * 10) * 10;
                }
            }
        };
    }

    /** Which pack to use, and the options of a custom one. */
    static GuiMcplusOptions shaderPacks(GuiScreen parent) {
        List<McplusOption> o = new ArrayList<McplusOption>();
        for (String name : McplusShaderPack.list()) {
            boolean ours = name.equals(McplusShaderPack.BUILT_IN);
            o.add(new McplusOption(name, ours ? "The game's own shaders." : "A shader pack from the shaderpacks folder.", ours ? "Their settings are under Advanced Options." : "Not every pack works; if one doesn't, chat says why.") {
                @Override
                public String text(Minecraft mc) {
                    return name.equals(McplusOptions.shaderChoice) ? "\u00a7a> " + name + " <" : name;
                }

                @Override
                public void click(Minecraft mc, GuiScreen screen, int dir) {
                    McplusShaderWorld.choose(name);
                }
            }.wide());
        }
        o.add(new McplusOption("Pack Options", "The settings of the selected shader pack.") {
            @Override
            public String text(Minecraft mc) {
                return "Pack Options...";
            }

            @Override
            public void click(Minecraft mc, GuiScreen screen, int dir) {
                mc.displayGuiScreen(shaderSettings(screen, McplusOptions.shaderChoice));
            }
        }.newRow());
        o.add(action("Open Shaders Folder", () -> {
            McplusShaderPack.folder().mkdirs();
            GuiMcplusResourcePacks.openFolder(McplusShaderPack.folder());
        }, "Put shader packs here (zip files made for OptiFine),", "then open this menu again."));
        GuiMcplusOptions g = new GuiMcplusOptions(parent, "Shader Packs", o);
        g.note = "Custom shader loading is experimental: some packs may not work or look wrong.";
        return g;
    }

    private static McplusShaderPack silver;

    /** Silver Shaders' settings (the Shaders page and Advanced Options change the same ones). */
    private static McplusShaderPack silver() throws java.io.IOException {
        if (silver == null) {
            silver = new McplusShaderPack(McplusShaderPack.BUILT_IN);
        }
        return silver;
    }

    private static final String[] SHADOW_NAMES = {"Custom", "Low", "Medium", "High"};
    private static final String[] SHADOW_KEYS = {"SHADOWS", "SOFT_SHADOWS", "shadowMapResolution", "shadowDistance"};
    private static final String[][] SHADOW_VALUES = {{"true", "false", "1024", "64.0"}, {"true", "true", "2048", "96.0"}, {"true", "true", "4096", "160.0"}};
    private static final int[] SHADOW_SCALE = {50, 100, 200}; // for other packs, of their own size
    private static int pendingShadows = -2;

    /** Which of the shadow presets is on, or -1 (Custom). */
    static int shadowPreset() {
        if (pendingShadows != -2) {
            return pendingShadows;
        }
        if (!McplusOptions.shaderChoice.equals(McplusShaderPack.BUILT_IN)) {
            return Arrays.binarySearch(SHADOW_SCALE, McplusOptions.shadowQuality) < 0 ? -1 : Arrays.binarySearch(SHADOW_SCALE, McplusOptions.shadowQuality);
        }
        try {
            for (int i = 0; i < SHADOW_VALUES.length; i++) {
                boolean same = true;
                for (int k = 0; k < SHADOW_KEYS.length; k++) {
                    same &= silver().options.get(SHADOW_KEYS[k]).value.equals(SHADOW_VALUES[i][k]);
                }
                if (same) {
                    return i;
                }
            }
        } catch (java.io.IOException e) {
            mc().getLogAgent().logWarning("Shaders: " + e.getMessage());
        }
        return -1;
    }

    /** The Shadows slider was let go (at Custom: everything stays as it is). */
    static void applyShadows() {
        int p = pendingShadows;
        pendingShadows = -2;
        if (p < 0) {
            return;
        }
        if (!McplusOptions.shaderChoice.equals(McplusShaderPack.BUILT_IN)) {
            McplusOptions.shadowQuality = SHADOW_SCALE[p];
            return;
        }
        try {
            for (int k = 0; k < SHADOW_KEYS.length; k++) {
                silver().options.get(SHADOW_KEYS[k]).value = SHADOW_VALUES[p][k];
            }
            silver().saveOptions();
            McplusShaderWorld.changed();
        } catch (java.io.IOException e) {
            mc().getLogAgent().logWarning("Shaders: " + e.getMessage());
        }
    }

    /** Self-test: moves the Shadows slider to a preset. */
    static void setShadows(int p) {
        pendingShadows = p;
        applyShadows();
    }

    /** A pack's own words for a tooltip, in lines. */
    private static String[] wrap(String help) {
        if (help.isEmpty()) {
            return new String[0];
        }
        List<String> l = new ArrayList<String>();
        for (Object s : mc().fontRenderer.listFormattedStringToWidth(help, 220)) {
            if (l.size() == 10) {
                break;
            }
            l.add((String) s);
        }
        return l.toArray(new String[0]);
    }

    private static String shown(McplusShaderPack.Option s, String value) {
        if (s.shown.containsKey(value)) {
            return s.shown.get(value);
        }
        return (value.endsWith(".0") ? value.substring(0, value.length() - 2) : value) + s.suffix;
    }

    /** Greyed out while Ray Traced Lights are off. */
    /** Silver Shaders' settings with a page of their own; the rest are on the first. */
    private static final String[] GROUPS = {"Colours", "Ray Tracing", "Performance"};
    private static final List<List<String>> IN_GROUP = Arrays.asList(Arrays.asList("dayLight", "nightLight", "dayGamma", "nightGamma", "colouredLight", "WARMTH", "VIBRANCE", "naturalWater", "swampWater"),
        Arrays.asList("CAST_LIGHT", "HELD_RAYS", "MOB_RAYS", "RAY_QUALITY", "lampSoft", "rayDistance", "rayLight", "globalLight", "windowLight", "plainLight", "lightClump"),
        Arrays.asList("SOFT_SHADOWS", "shadowMapResolution", "shadowDistance"));

    /** The page of a setting: an index into GROUPS, -1 for the first. */
    private static int group(String name) {
        for (int i = 0; i < GROUPS.length; i++) {
            if (IN_GROUP.get(i).contains(name)) {
                return i;
            }
        }
        return -1;
    }

    /** What must be on for a setting of Silver Shaders to do anything (null: nothing). */
    private static java.util.function.BooleanSupplier needs(McplusShaderPack p, String name) {
        java.util.function.BooleanSupplier shadows = () -> p.options.get("SHADOWS").value.equals("true"), rays = () -> p.options.get("CAST_LIGHT").value.equals("true");
        switch (name) {
            case "SOFT_SHADOWS":
            case "PIXEL_SHADOWS":
            case "shadowMapResolution":
            case "shadowDistance":
            case "godRays":
                return shadows;
            case "CLOUD_SHADOWS":
                return () -> McplusOptions.clouds != 2;
            case "cloudClear":
                return () -> McplusOptions.clouds != 2;
            case "HIGH_CLOUDS":
                return () -> McplusOptions.sky != 2;
            case "highClear":
                return () -> McplusOptions.sky != 2 && p.options.get("HIGH_CLOUDS").value.equals("true");
            case "colouredLight":
                return () -> McplusOptions.colouredLight;
            case "HELD_RAYS":
                return () -> rays.getAsBoolean() && McplusOptions.dynamicLights;
            default:
                return group(name) == 1 && !name.equals("CAST_LIGHT") ? rays : null;
        }
    }

    /** Ray Traced Lights are on. */
    static boolean rays() {
        try {
            return silver().options.get("CAST_LIGHT").value.equals("true");
        } catch (java.io.IOException e) {
            return false;
        }
    }

    /** No preset has Ray Traced Lights: picking one turns them off. */
    private static void noRays() {
        if (rays()) {
            try {
                silver().options.get("CAST_LIGHT").value = "false";
                silver().saveOptions();
                McplusShaderWorld.changed();
            } catch (java.io.IOException e) {
                mc().getLogAgent().logWarning("Shaders: " + e.getMessage());
            }
        }
    }

    static GuiScreen shaderSettings(GuiScreen parent, String pack) {
        return shaderSettings(parent, pack, -1);
    }

    static GuiScreen shaderSettings(GuiScreen parent, String pack, int group) {
        List<McplusOption> o = new ArrayList<McplusOption>();
        boolean ours = pack.equals(McplusShaderPack.BUILT_IN);
        try {
            McplusShaderPack p = ours ? silver() : new McplusShaderPack(pack);
            // ours load at once, so changes show straight away; others can take seconds and wait until the menu closes
            Runnable after = ours ? () -> { p.saveOptions(); McplusShaderWorld.changed(); } : p::saveOptions;
            for (McplusShaderPack.Option s : p.options.values()) {
                if (ours && group(s.name) != group) {
                    continue;
                }
                if (s.values == null) {
                    o.add(McplusOption.toggle(s.label, () -> s.value.equals("true"), v -> s.value = String.valueOf(v), after, wrap(s.help)));
                    if (ours && s.name.equals("CAST_LIGHT")) {
                        o.get(o.size() - 1).newRow().wide();
                    }
                } else {
                    List<String> names = Arrays.asList(s.values);
                    int last = Math.max(1, names.size() - 1);
                    o.add(McplusOption.slider(s.label, () -> names.indexOf(s.value) / (float) last, v -> s.value = names.get(Math.min(names.size() - 1, Math.round(v * last))),
                        () -> shown(s, s.value), after, wrap(s.help)).steps(last).def(shown(s, s.first)));
                }
                if (ours) {
                    o.get(o.size() - 1).when(needs(p, s.name));
                }
            }
        } catch (java.io.IOException e) {
            mc().getLogAgent().logWarning("Shaders: " + e.getMessage());
        }
        if (ours && group == 2) {
            o.add(McplusOption.slider("Antialiasing", () -> antialiasing() / 5.0F, v -> setAntialiasing(Math.round(v * 5)), () -> ANTIALIASING[antialiasing()], null, ANTIALIASING_HELP).steps(5).def("SMAA"));
        }
        if (ours && group < 0 && !o.isEmpty()) {
            String[][] help = {{"Brightness, sunlight and colour strength."},
                {"Shadows from torches and other lights."}, {"Shadow detail and distance, and antialiasing."}};
            for (int i = 0; i < GROUPS.length; i++) {
                int g = i;
                o.add(i, McplusOption.page(GROUPS[i] + "...", p -> shaderSettings(p, pack, g), help[i]).wide());
            }
        }
        if (!o.isEmpty()) {
            Runnable reset = () -> {
                try {
                    McplusShaderPack p = ours ? silver() : new McplusShaderPack(pack);
                    for (McplusShaderPack.Option s : p.options.values()) {
                        s.value = ours && group(s.name) != group ? s.value : s.first;
                    }
                    p.saveOptions();
                    McplusShaderWorld.changed();
                } catch (java.io.IOException e) {
                    mc().getLogAgent().logWarning("Shaders: " + e.getMessage());
                }
                if (ours && group == 2) {
                    setAntialiasing(2);
                }
                mc().displayGuiScreen(shaderSettings(parent, pack, group));
            };
            o.add(action("Reset to Defaults", reset, "Resets every setting on this page.").wide());
        }
        return new GuiMcplusOptions(parent, ours && group >= 0 ? "Silver Shaders: " + GROUPS[group] : ours ? "Silver Shaders: Advanced Options" : pack, o) {
            @Override
            public void onGuiClosed() {
                super.onGuiClosed();
                if (!ours) {
                    McplusShaderWorld.changed();
                }
            }
        };
    }

    private static final String[] ANTIALIASING = {"OFF", "FXAA", "SMAA", "MSAA Low", "MSAA Medium", "MSAA High"};
    private static final String[] ANTIALIASING_HELP = {"Smooths jagged edges. FXAA and SMAA are fast. MSAA is sharper but much slower."};

    private static int antialiasing() {
        return McplusOptions.antialiasing <= 0 ? -McplusOptions.antialiasing : 2 + Integer.numberOfTrailingZeros(McplusOptions.antialiasing);
    }

    private static void setAntialiasing(int v) {
        McplusOptions.antialiasing = v <= 2 ? -v : 1 << (v - 2);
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
        return ordered(parent, "Misc Settings", false, new int[] {11, 0, 13, 19, 10, 5, 6, 1, 7, 2, 4, 3, 14, 15, 16, 17, 18, 8, 20, 21, 22, 23, 24, 9, 12},
            McplusOption.cycle("Menu Background", new String[] {"Classic", "Console"}, () -> McplusOptions.panorama, v -> McplusOptions.panorama = v, null,
                "Classic: the spinning panorama. Console: a wide picture that scrolls past."),
            McplusOption.toggle("Fading Hotbar", () -> McplusOptions.hotbarFade, v -> McplusOptions.hotbarFade = v, null,
                "Hides the hotbar after a few seconds, until something on it changes."),
            McplusOption.toggle("3D Skin Layers", () -> McplusOptions.skin3d, v -> McplusOptions.skin3d = v, null,
                "Shows the outer layer of skins in 3D, up to 12 blocks away."),
            McplusOption.slider("3D Skin Depth", () -> (McplusOptions.skin3dDepth - 1) / 11.0F,
                v -> McplusOptions.skin3dDepth = 1 + Math.round(v * 11),
                () -> new java.math.BigDecimal(McplusOptions.skin3dDepth / 8.0).stripTrailingZeros().toPlainString() + " px", null,
                "How far 3D skin layers stand out, in skin pixels.").steps(11).def("0.375 px").when(() -> McplusOptions.skin3d),
            McplusOption.toggle("Modern Horse Model", () -> McplusOptions.modernHorse, v -> McplusOptions.modernHorse = v, null,
                "Uses the horse model from Minecraft 1.15 and newer."),
            McplusOption.cycle("Paperdoll", new String[] {"OFF", "Auto", "Always"}, () -> McplusOptions.paperdoll, v -> McplusOptions.paperdoll = v, null,
                "Shows your character in the top left. Auto: only while you sprint, sneak, fly, ride and so on."),
            McplusOption.slider("Hotbar Height", () -> McplusOptions.hotbarHeight / 8.0F, v -> McplusOptions.hotbarHeight = Math.round(v * 8),
                () -> McplusOptions.hotbarHeight == 0 ? "Bottom" : McplusOptions.hotbarHeight == 8 ? "Console" : String.valueOf(McplusOptions.hotbarHeight), null,
                "How far the hotbar, health and chat are from the bottom of the screen.").steps(8).def("4"),
            McplusOption.cycle("Name Tags", new String[] {"Vanilla", "Console"}, () -> McplusOptions.consoleNameTags ? 1 : 0, v -> McplusOptions.consoleNameTags = v == 1, null,
                "Vanilla: a plain dark box. Console: a frame in the player's map colour."),
            McplusOption.toggle("Beta Grass Colours", () -> McplusOptions.betaColours, v -> McplusOptions.betaColours = v, McplusOptionPages::reloadChunks,
                "Grass and leaves a rich green like in Beta, still a little", "different in each biome; snowy places a duller green, only",
                "deserts brown. Beta 1.7.3 worlds always use Beta's own colours."),
            McplusOption.toggle("Riding Hand Fix", () -> McplusOptions.ridingHandFix, v -> McplusOptions.ridingHandFix = v, null,
                "Keeps your arm in its normal place while riding."),
            McplusOption.toggle("Check for Updates", () -> McplusOptions.checkUpdates, v -> McplusOptions.checkUpdates = v, null,
                "Looks for a new version on GitHub when the game starts."),
            McplusOption.cycle("Menu Style", new String[] {"Java", "LCE"}, () -> McplusOptions.menuPanorama ? 1 : 0, v -> McplusOptions.menuPanorama = v == 1, null,
                "Java: dirt backgrounds and plain lists. LCE: menus like the console editions."),
            McplusOption.toggle("World Sync", () -> McplusOptions.worldSync, v -> McplusOptions.worldSync = v, McplusSyncUi::optionChanged,
                "Copies worlds between your own devices on the same network, and tells you when one has a newer copy."),
            McplusOption.slider("Settings Layout", () -> layout() / 2.0F, v -> pendingLayout = Math.round(v * 2), () -> LAYOUTS[layout()], McplusOptionPages::askLayout,
                "Classic: two columns. Vertical: one column. Side Panel: tabs on the left, descriptions below.").steps(2).def("Side Panel"),
            McplusOption.toggle("Dynamic Ore Lighting", () -> McplusOptions.oreLighting, v -> McplusOptions.oreLighting = v,
                () -> { McplusColorLight.oresChanged(); reloadChunks(); },
                "Ores glow in their own colour. Needs Dynamic Lights.").when(() -> McplusOptions.dynamicLights && McplusOptions.vertexBuffers),
            McplusOption.toggle("3D Held Torch", () -> McplusOptions.heldTorch3d, v -> McplusOptions.heldTorch3d = v, null,
                "Shows held torches as 3D torches instead of flat pictures."),
            McplusOption.toggle("Void Fog", () -> McplusOptions.voidFog, v -> McplusOptions.voidFog = v, null,
                "Dark fog and grey specks near bedrock."),
            McplusOption.toggle("Underwater Overlay", () -> McplusOptions.waterOverlay, v -> McplusOptions.waterOverlay = v, null,
                "The water texture on screen while your head is under water."),
            McplusOption.toggle("Low Fire Overlay", () -> McplusOptions.lowFire, v -> McplusOptions.lowFire = v, null,
                "Lowers the flames on screen while you burn."),
            McplusOption.slider("Quick Settings", () -> quickLook() / 3.0F, v -> pendingLook = Math.round(v * 3), () -> LOOK_NAMES[quickLook()], () -> {
                int look = pendingLook;
                pendingLook = -1;
                if (look > 0) {
                    applyLook(look - 1);
                    if (look == 3 && !McplusDlc.goldenDays(mc())) {
                        mc().displayGuiScreen(new GuiYesNo(mc().currentScreen, "Download Golden Days for Beta's textures and sounds?", "A texture pack by PoeticRainbow, from Modrinth. It is switched on when it is ready.",
                            "Download", "Not Now", 1));
                    }
                }
            }, "Vanilla: the 1.6.4 look. Enhanced: shaders and the other added visuals. Beta: the Beta look, with the Golden Days pack. Quality settings stay as they are.").steps(3),
            McplusOption.toggle("Alpha Stars", () -> McplusOptions.alphaStars, v -> McplusOptions.alphaStars = v, null,
                "Bigger stars, as in Alpha and Beta."),
            McplusOption.toggle("Beta Chests", () -> McplusOptions.betaChests, v -> McplusOptions.betaChests = v, null,
                "Chests fill a whole block and their lids don't open."),
            McplusOption.toggle("Beta Lighting", () -> McplusOptions.betaLight, v -> McplusOptions.betaLight = v, null,
                "Light without colour, and darker nights. Only without shaders.").when(() -> McplusOptions.shaderPack.isEmpty()),
            McplusOption.toggle("Stepped Daylight", () -> McplusOptions.steppedLight, v -> McplusOptions.steppedLight = v, null,
                "Daylight changes one light level at a time at dusk and dawn, as in Beta. Only without shaders.").when(() -> McplusOptions.shaderPack.isEmpty()),
            McplusOption.toggle("Inventory Sorting", () -> McplusOptions.invSorting, v -> McplusOptions.invSorting = v, null,
                "Shows the sort and move buttons beside inventories and chests, and turns on the sort key."));
    }

    public static GuiScreen controller(GuiScreen parent) {
        return controller(parent, false);
    }

    /** Controller Settings; `keyboard` adds a way on to the keyboard's controls (Controls opened with a controller). */
    public static GuiScreen controller(GuiScreen parent, boolean keyboard) {
        String name = McplusController.padName();
        java.util.function.BooleanSupplier on = () -> McplusOptions.controller;
        List<McplusOption> o = new ArrayList<McplusOption>(Arrays.asList(
            McplusOption.toggle("Controller", () -> McplusOptions.controller, v -> McplusOptions.controller = v, null,
                name == null ? "No controller connected (plugging one in works any time)." : "Connected: " + name,
                "Left stick move, right stick look. Buttons: see Button Mapping.", "In menus: left stick or D-pad, A click, X right-click,",
                "Y quick move, B back, right stick scroll.").wide(),
            McplusOption.cycle("Console Crafting", new String[] {"With Controller", "Always", "Off"}, () -> McplusOptions.consoleCrafting,
                v -> McplusOptions.consoleCrafting = v, null, "When crafting tables open the console-style menu. The Crafting button on the controller always does.").wide(),
            McplusOption.cycle("Console Sounds", new String[] {"With Controller", "Always", "Off"}, () -> McplusOptions.consoleSounds,
                v -> McplusOptions.consoleSounds = v, null, "When to use the Xbox 360 Edition's menu sounds.").wide(),
            McplusOption.slider("Look Speed", () -> (McplusOptions.controllerLook - 1) / 9.0F,
                v -> McplusOptions.controllerLook = 1 + Math.round(v * 9), () -> String.valueOf(McplusOptions.controllerLook), null,
                "How fast the right stick turns the camera.").steps(9).def("5").when(on),
            McplusOption.slider("Cursor Speed", () -> (McplusOptions.controllerCursor - 1) / 9.0F,
                v -> McplusOptions.controllerCursor = 1 + Math.round(v * 9), () -> String.valueOf(McplusOptions.controllerCursor), null,
                "How fast the left stick moves the cursor in menus.").steps(9).def("5").when(on),
            McplusOption.toggle("Invert Look", () -> McplusOptions.controllerInvert, v -> McplusOptions.controllerInvert = v, null,
                "Push the right stick up to look down.").when(on),
            McplusOption.cycle("Button Icons", new String[] {"Auto", "Xbox", "PlayStation"}, () -> McplusOptions.controllerLayout,
                v -> McplusOptions.controllerLayout = v, null, "The button pictures shown in prompts. Auto picks them by controller.").when(on),
            McplusOption.toggle("Include Mouse in Controller Inputs", () -> McplusOptions.padMouse, v -> McplusOptions.padMouse = v, null,
                "While you use a controller, the mouse moves the controller's cursor instead of switching to the mouse. For trackpads.").wide().when(on),
            McplusOption.toggle("In-Game Button Prompts", () -> McplusOptions.padGamePrompts, v -> McplusOptions.padGamePrompts = v, null,
                "Shows what the main buttons do, at the bottom left.").when(on),
            McplusOption.page("Button Mapping", GuiMcplusPadMapping::new, "Choose which buttons do what in game.").wide().when(on)));
        if (keyboard) {
            o.add(McplusOption.page("Keyboard Controls", s -> new GuiControls(s, mc().gameSettings),
                "The keys for playing with a keyboard and mouse.").wide());
        }
        return new GuiMcplusOptions(parent, "Controller Settings", o);
    }

    public static GuiScreen display(GuiScreen parent) {
        return ordered(parent, "Display Settings", true, new int[] {5, 11, 4, 0, 1, 6, 8, 2, 3, 7, 9, 10},
            McplusOption.slider("Max Framerate", () -> fpsToSlider(McplusOptions.maxFps), v -> {
                McplusOptions.maxFps = sliderToFps(v);
                McplusOptions.applyMaxFps(mc().gameSettings, true);
            }, () -> McplusOptions.maxFps == 0 ? "VSync" : McplusOptions.maxFps >= 260 ? "Unlimited" : McplusOptions.maxFps + " fps", null,
                "VSync matches your monitor.").def("Unlimited"),
            McplusOption.toggle("Low Latency VSync", () -> McplusOptions.vsyncLowLatency, v -> McplusOptions.vsyncLowLatency = v, null,
                "Reads the mouse later in each frame, for less delay. Needs VSync. Turn it off if it stutters.").when(() -> McplusOptions.maxFps == 0),
            McplusOption.vanilla(EnumOptions.GAMMA, "Brightness of dark areas."),
            McplusOption.slider("Gamma", () -> McplusOptions.screenGamma, v -> McplusOptions.screenGamma = Math.round(v * 100) / 100.0F,
                () -> Math.abs(McplusOptions.screenGamma - 0.5F) < 0.01F ? "Normal" : Math.round(McplusOptions.screenGamma * 100) + "%", null,
                "Brightness of the whole screen, menus too.").steps(100).def("Normal"),
            McplusOption.slider("Resolution", () -> resolutionIndex() / (float) Math.max(1, Minecraft.mcplusResolutions().size() - 1),
                v -> pendingResolution = Math.round(v * (Minecraft.mcplusResolutions().size() - 1)), McplusOptionPages::resolutionText,
                McplusOptionPages::applyResolution,
                "The screen's resolution in fullscreen, or the window's size. Borderless always uses the screen's own. Lower is faster but blurrier.").wide().def("The screen's own"),
            McplusOption.slider("Window", () -> windowShown() / 2.0F, v -> pendingWindow = Math.round(v * 2),
                () -> WINDOW_NAMES[windowShown()], McplusOptionPages::applyWindow,
                "Borderless fills the screen and switches windows faster than Fullscreen. F11 switches between this and a window.").steps(2).wide().def("Borderless"),
            McplusOption.slider("GUI Scale", () -> guiScaleShown() / (float) guiScaleSteps(),
                v -> pendingGuiScale = Math.round(v * guiScaleSteps()),
                () -> guiScaleShown() == 0 ? "Auto (" + guiScaleFit() + ")" : guiScaleText(guiScaleShown()),
                McplusOptionPages::applyGuiScale,
                "Size of menus and the HUD. Auto goes by the height of the window.").def("Auto"),
            McplusOption.vanilla(EnumOptions.VIEW_BOBBING, "Camera bobs while walking."),
            McplusOption.cycle("FPS Overlay", new String[] {"OFF", "FPS", "FPS + Graph"}, () -> McplusOptions.overlay, v -> McplusOptions.overlay = v, null,
                "Shows the FPS in the corner. The graph shows how long each frame took."),
            McplusOption.toggle("Vignette", () -> McplusOptions.vignette, v -> McplusOptions.vignette = v, null,
                "Darkens the edges of the screen. Needs Fancy graphics.").when(() -> mc().gameSettings.fancyGraphics),
            McplusOption.vanilla(EnumOptions.USE_SERVER_TEXTURES, "Use resource packs offered by servers."),
            McplusOption.toggle("Borderless Adaptive Sync", () -> McplusOptions.borderlessSync, v -> McplusOptions.borderlessSync = v, () -> mc().mcplusBorderlessAgain(),
                "Lets FreeSync and G-Sync work in a borderless window. The screen may flash when you switch windows.").wide().when(() -> McplusOptions.windowMode == 2));
    }

    public static GuiScreen graphics(GuiScreen parent) {
        return ordered(parent, "Graphics Settings", true, new int[] {1, 0, 8, 9, 10, 7, 2, 3, 4, 12, 5, 6, 11},
            McplusOption.slider("Smooth Lighting", () -> mc().gameSettings.ambientOcclusion == 0 ? 0.0F : McplusOptions.aoLevel, v -> {
                int step = Math.round(v * 10);
                mc().gameSettings.ambientOcclusion = step == 0 ? 0 : 2;
                if (step > 0) {
                    McplusOptions.aoLevel = step / 10.0F;
                }
            }, () -> mc().gameSettings.ambientOcclusion == 0 ? "OFF" : Math.round(McplusOptions.aoLevel * 100) + "%", McplusOptionPages::reloadChunks,
                "Shade in corners and under blocks, and how dark it is.").def("100%"),
            McplusOption.vanilla(EnumOptions.GRAPHICS, "Fast: solid leaves, flat dropped items, simpler clouds.", "Fancy: see-through leaves, 3D items, screen vignette."),
            McplusOption.vanilla(EnumOptions.MCPLUS_BIOME_BLEND, "Blends grass, leaf and water colours across biome borders."),
            McplusOption.cycle("Better Grass", new String[] {"OFF", "Fast", "Fancy"}, () -> McplusOptions.betterGrass, v -> McplusOptions.betterGrass = v, McplusOptionPages::reloadChunks,
                "Grass and snow also cover the sides of blocks. Fast: every side. Fancy: only on slopes."),
            McplusOption.toggle("Natural Textures", () -> McplusOptions.naturalTextures, v -> McplusOptions.naturalTextures = v, McplusOptionPages::reloadChunks,
                "Turns grass, dirt, sand and stone textures at random to hide the grid."),
            McplusOption.cycle("Mipmaps", new String[] {"OFF", "Low", "High", "Max"}, () -> McplusOptions.mipmaps, v -> McplusOptions.mipmaps = v, McplusMipmaps::apply,
                "Smooths distant textures. Max also sharpens them at shallow angles."),
            McplusOption.cycle("Antialiasing", ANTIALIASING, McplusOptionPages::antialiasing, McplusOptionPages::setAntialiasing, null, ANTIALIASING_HELP),
            McplusOption.toggle("Animated Textures", () -> McplusOptions.animatedTextures, v -> McplusOptions.animatedTextures = v, null,
                "Animates water, lava, fire and portals."),
            McplusOption.toggle("Coloured Lighting", () -> McplusOptions.colouredLight, v -> McplusOptions.colouredLight = v, () -> { McplusColorLight.update(); reloadChunks(); },
                "Lights shine in their own colour. Needs Vertex Buffers.").when(() -> McplusOptions.vertexBuffers),
            McplusOption.slider("Colour Intensity", () -> McplusOptions.colourIntensity / 2.0F, v -> McplusOptions.colourIntensity = Math.round(v * 40) / 20.0F,
                () -> Math.round(McplusOptions.colourIntensity * 100) + "%", null,
                "Strength of Coloured Lighting. 0% is white light.").steps(40).def("150%").when(() -> McplusOptions.colouredLight && McplusOptions.vertexBuffers),
            McplusOption.toggle("Dynamic Lights", () -> McplusOptions.dynamicLights, v -> McplusOptions.dynamicLights = v,
                () -> { McplusColorLight.oresChanged(); reloadChunks(); },
                "Held and dropped torches, burning mobs and explosions give off light. Needs Vertex Buffers.").when(() -> McplusOptions.vertexBuffers),
            McplusOption.cycle("Mob Distance", new String[] {"Vanilla", "2x", "3x", "4x"}, () -> McplusOptions.mobDistance - 1, v -> McplusOptions.mobDistance = v + 1, null,
                "How far away mobs are drawn. Servers may send them from less far."),
            McplusOption.toggle("Connected Textures", () -> McplusOptions.connectedTextures, v -> McplusOptions.connectedTextures = v, () -> mc().refreshResources(),
                "Uses connected textures and random mob skins from resource packs that have them."));
    }

    public static GuiScreen effects(GuiScreen parent) {
        return ordered(parent, "Sky & Effects", true, new int[] {0, 10, 5, 1, 2, 3, 4, 6, 7, 8, 9},
            McplusOption.cycle("Sky", new String[] {"Full", "Plain", "OFF"}, () -> McplusOptions.sky, v -> McplusOptions.sky = v, null,
                "Plain hides the sun, moon and stars. OFF also hides the sky gradient."),
            McplusOption.cycle("Clouds", new String[] {"Fancy", "Fast", "OFF"}, () -> McplusOptions.clouds, v -> McplusOptions.clouds = v, null,
                "Fancy: thick clouds. Fast: flat clouds."),
            McplusOption.slider("Cloud Distance", () -> McplusOptions.cloudsFollowRender ? 0.0F : (1 + Math.round((McplusOptions.cloudDistance - 8) / 4.0F)) / 15.0F,
                v -> {
                    int s = Math.round(v * 15);
                    McplusOptions.cloudsFollowRender = s == 0;
                    if (s > 0) {
                        McplusOptions.cloudDistance = 8 + (s - 1) * 4;
                    }
                },
                () -> McplusOptions.cloudsFollowRender ? "Render Distance" : McplusOptions.cloudDistance + " chunks", null,
                "How far away clouds are drawn.").steps(15).def("Render Distance").when(() -> McplusOptions.clouds != 2),
            McplusOption.slider("Cloud Height", () -> (McplusOptions.cloudHeight - 64) / 256.0F, v -> McplusOptions.cloudHeight = 64 + Math.round(v * 32) * 8,
                () -> McplusOptions.cloudHeight == 128 ? "128 (Vanilla)" : String.valueOf(McplusOptions.cloudHeight), null,
                "Height of the clouds in blocks. 128 in 1.6.4, 192 in newer versions.").steps(32).def("128").when(() -> McplusOptions.clouds != 2),
            McplusOption.slider("Fog Start", () -> McplusOptions.fogStartAt / 100.0F, v -> McplusOptions.fogStartAt = Math.round(v * 20) * 5,
                () -> McplusOptions.fogOff() ? "No Fog" : McplusOptions.fogStartAt + "%", null,
                "Where fog begins, as a share of the render distance. 100% turns it off. Vanilla is 25%.").steps(20).def("50%"),
            McplusOption.cycle("Fog Style", new String[] {"Classic", "Smooth"}, () -> McplusOptions.skyFog ? 1 : 0, v -> McplusOptions.skyFog = v == 1, null,
                "Classic: vanilla fog. Smooth: round fog that takes the colour of the sky behind it."),
            McplusOption.cycle("Weather", new String[] {"Fancy", "Fast", "OFF"}, () -> McplusOptions.weather, v -> McplusOptions.weather = v, null,
                "How rain and snow are drawn. OFF only hides them."),
            McplusOption.vanilla(EnumOptions.PARTICLES, "How many particles are shown."),
            McplusOption.toggle("Ambient Particles", () -> McplusOptions.ambientParticles, v -> McplusOptions.ambientParticles = v, null,
                "Smoke, flames, drips, rain splashes and portal particles."),
            McplusOption.cycle("Chunk Fade-In", new String[] {"OFF", "Quick", "Smooth"}, () -> McplusOptions.chunkFade, v -> McplusOptions.chunkFade = v, null,
                "Newly loaded terrain fades in instead of popping in."),
            McplusOption.toggle("Smooth Sky Transitions", () -> McplusOptions.smoothSky, v -> McplusOptions.smoothSky = v, null,
                "The sky changes colour gradually between biomes.").when(() -> McplusOptions.sky != 2));
    }

    public static GuiScreen performance(GuiScreen parent) {
        return ordered(parent, "Performance Settings", true, new int[] {0, 1, 3, 2, 4, 7, 6, 5, 8},
            McplusOption.vanilla(EnumOptions.MCPLUS_RENDER_CHUNKS, "How far you can see, in chunks of 16 blocks. Over 16 needs a fast PC."),
            McplusOption.slider("Simulation Distance", () -> McplusOptions.simDistance <= 0 ? 1.0F : (McplusOptions.simDistance - 5) / 28.0F,
                v -> { int n = 5 + Math.round(v * 28); McplusOptions.simDistance = n > 32 ? 0 : n; },
                () -> McplusOptions.simDistance <= 0 ? "Vanilla" : McplusOptions.simDistance + " chunks", null,
                "How far from you mobs move, crops grow and furnaces run. Lower is faster. Not on servers.").def("Vanilla"),
            McplusOption.toggle("Background Chunk Building", () -> McplusOptions.threadedChunks, v -> McplusOptions.threadedChunks = v, null,
                "Builds terrain on other CPU cores. Turn it off only if terrain looks wrong."),
            McplusOption.cycle("Chunk Loading", new String[] {"Smooth", "Balanced", "Fast"}, () -> McplusOptions.chunkLoading, v -> McplusOptions.chunkLoading = v, null,
                "Smooth: steadier FPS. Fast: terrain appears sooner."),
            McplusOption.toggle("Entity Culling", () -> McplusOptions.entityCulling, v -> McplusOptions.entityCulling = v, null,
                "Doesn't draw mobs, items and chests hidden behind blocks."),
            McplusOption.toggle("Nearest Chunks First", () -> McplusOptions.nearestChunksFirst, v -> McplusOptions.nearestChunksFirst = v, null,
                "Loads terrain in a circle outward from you."),
            McplusOption.toggle("Vertex Buffers", () -> McplusOptions.vertexBuffers, v -> McplusOptions.vertexBuffers = v, () -> { McplusColorLight.update(); mc().renderGlobal.loadRenderers(); },
                "Keeps terrain in video memory, which is faster. Coloured Lighting and Dynamic Lights need it."),
            McplusOption.toggle("Cave Culling", () -> McplusOptions.caveCulling, v -> McplusOptions.caveCulling = v, null,
                "Doesn't draw caves and terrain hidden behind solid ground. Faster."),
            McplusOption.cycle("Autosave", McplusOptions.AUTOSAVE_NAMES, () -> McplusOptions.autosave, v -> McplusOptions.autosave = v, null,
                "How often single-player worlds save. Saving can cause a short lag spike."));
    }

    /** Slider positions: Custom keeps your own settings. */
    private static final String[] PRESET_NAMES = {"Custom", "Fast", "Normal", "Default", "Fancy"};
    /** The preset the defaults match (index into PRESET_VALUES). */
    static final int DEFAULT_PRESET = 2;
    private static int pendingPreset = -1;
    //                                 fancy  ao  blend grass natural mip  aa  anim  sky clouds fog weather particles ambient fade render colour dynamic shaders
    private static final int[][] PRESET_VALUES = {
        {0, 0, 0, 0, 0, 0, 0, 0, 1, 2, 25, 1, 2, 0, 0, 6, 0, 0, 0},
        {1, 2, 5, 0, 0, 1, -1, 1, 0, 0, 25, 0, 0, 1, 2, 12, 1, 0, 0},
        {1, 2, 5, 0, 1, 2, -2, 1, 0, 0, 50, 0, 0, 1, 2, 12, 1, 1, 1}, // Default: Normal with mipmaps 2, SMAA, coloured and dynamic light, shaders
        {1, 2, 7, 0, 1, 3, -2, 1, 0, 0, 50, 0, 0, 1, 2, 16, 1, 1, 1}}; // Better Grass off in every preset; aa -1 FXAA, -2 SMAA; coloured light in all but Fast

    private static int[] presetNow() {
        GameSettings g = mc().gameSettings;
        return new int[] {g.fancyGraphics ? 1 : 0, g.ambientOcclusion, g.mcplusBiomeBlend, McplusOptions.betterGrass, McplusOptions.naturalTextures ? 1 : 0,
            McplusOptions.mipmaps, McplusOptions.antialiasing, McplusOptions.animatedTextures ? 1 : 0, McplusOptions.sky, McplusOptions.clouds,
            McplusOptions.fogStartAt, McplusOptions.weather, g.particleSetting, McplusOptions.ambientParticles ? 1 : 0, McplusOptions.chunkFade, g.mcplusRenderChunks,
            McplusOptions.colouredLight ? 1 : 0, McplusOptions.dynamicLights ? 1 : 0, McplusOptions.shaderPack.isEmpty() ? 0 : rays() ? 2 : 1}; // (2: in no preset)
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
        McplusOptions.shaderPack = v[18] == 1 ? McplusOptions.shaderChoice : "";
        noRays();
        McplusColorLight.update();
        McplusColorLight.oresChanged();
        g.saveOptions();
        McplusOptions.save();
        McplusMipmaps.apply();
        reloadChunks();
    }

    /** Everything we added that changes how the game looks, at 1.6.4's look (0), ours (1) and Beta's (2); quality settings (antialiasing, mipmaps, distances) aren't touched. */
    private static final Object[][] LOOKS = {
        {"colouredLight", false, true, false}, {"dynamicLights", false, true, false}, {"oreLighting", false, true, false}, {"connectedTextures", false, true, false}, {"naturalTextures", false, true, false},
        {"betterGrass", 0, 0, 0}, {"skyFog", false, true, false}, {"smoothSky", false, true, false}, {"chunkFade", 0, 2, 0}, {"skin3d", false, true, false}, {"heldTorch3d", false, true, false}, {"lowFire", false, true, false},
        {"modernHorse", false, true, false}, {"ridingHandFix", false, true, false}, {"consoleNameTags", false, true, false}, {"cloudHeight", 128, null, 108}, {"betaColours", false, true, true},
        {"alphaStars", false, false, true}, {"betaChests", false, false, true}, {"betaLight", false, false, true}, {"steppedLight", false, false, true}, {"voidFog", null, null, false}};

    private static final String[] LOOK_NAMES = {"Custom", "Vanilla", "Enhanced", "Beta"}, LAYOUTS = {"Classic", "Vertical", "Side Panel"};
    /** Chosen on their sliders but not let go of yet; -1: nothing. */
    private static int pendingLook = -1, pendingLayout = -1;

    private static int quickLook() {
        return pendingLook >= 0 ? pendingLook : hasLook(0) ? 1 : hasLook(1) ? 2 : hasLook(2) ? 3 : 0;
    }

    private static int layoutNow() {
        return McplusOptions.panelMenus ? 2 : McplusOptions.verticalMenus ? 1 : 0;
    }

    private static int layout() {
        return pendingLayout >= 0 ? pendingLayout : layoutNow();
    }

    private static void askLayout() {
        if (layout() == layoutNow()) {
            pendingLayout = -1;
            return;
        }
        mc().displayGuiScreen(new GuiYesNo(mc().currentScreen, "Change the settings layout to " + LAYOUTS[layout()] + "?", "You can change it back in Misc Settings.",
            "Change", I18n.getString("gui.cancel"), 0));
    }

    static void layoutAnswer(boolean yes) {
        if (yes && pendingLayout >= 0) {
            McplusOptions.verticalMenus = pendingLayout == 1;
            McplusOptions.panelMenus = pendingLayout == 2;
            McplusOptions.save();
        }
        pendingLayout = -1;
    }

    static boolean hasLook(int look) {
        try {
            for (Object[] l : LOOKS) {
                if (l[1 + look] != null && !McplusOptions.class.getField((String) l[0]).get(null).equals(l[1 + look])) {
                    return false;
                }
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e); // a setting was renamed
        }
        return McplusOptions.shaderPack.isEmpty() == (look != 1) && (look != 1 || !rays());
    }

    static void applyLook(int look) {
        boolean pack = McplusDlc.betaLook(mc(), look == 2);
        if (hasLook(look)) {
            if (pack) {
                mc().refreshResources();
            }
            return;
        }
        boolean connected = McplusOptions.connectedTextures;
        if (look != 2 && hasLook(2)) {
            McplusOptions.cloudHeight = 128; // (Enhanced leaves the clouds where they are otherwise)
        }
        try {
            for (Object[] l : LOOKS) {
                if (l[1 + look] != null) {
                    McplusOptions.class.getField((String) l[0]).set(null, l[1 + look]);
                }
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        McplusOptions.shaderPack = look == 1 ? McplusOptions.shaderChoice : "";
        noRays();
        McplusColorLight.update();
        McplusColorLight.oresChanged();
        McplusOptions.save();
        if (pack || connected != McplusOptions.connectedTextures) {
            mc().refreshResources();
        }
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

    /** What Auto comes to (same rule as ScaledResolution). */
    private static int guiScaleFit() {
        Minecraft mc = mc();
        int s = 1;
        while (s < ScaledResolution.mcplusAuto(mc.displayHeight) && mc.displayWidth / (s + 1) >= 320 && mc.displayHeight / (s + 1) >= 240) {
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
