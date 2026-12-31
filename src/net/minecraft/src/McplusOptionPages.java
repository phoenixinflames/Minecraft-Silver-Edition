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
            "Sets all the graphics settings at once (render distance too).", "Fast: lowest, for slow PCs. Normal: medium.",
            "Default: the standard settings (Normal, sharper).", "Fancy: everything maxed out, with shaders.",
            "Changes when you let go of the slider; you can still adjust", "single settings afterwards (then it shows Custom).").steps(4));
        o.add(McplusOption.page("Performance", McplusOptionPages::performance, "Render and simulation distance, chunk loading, culling, autosave."));
        o.add(McplusOption.page("Display", McplusOptionPages::display, "Window mode, framerate, GUI scale, brightness, FPS overlay, vignette."));
        o.add(McplusOption.page("Graphics", McplusOptionPages::graphics, "How blocks look: graphics level, lighting, textures, smoothing."));
        o.add(McplusOption.page("Sky & Effects", McplusOptionPages::effects, "Sky, clouds, fog, weather, particles and chunk fade-in."));
        o.add(McplusOption.page("Shaders", McplusOptionPages::shaders, "Shadows, waving plants, water reflections: the built-in shaders", "or packs made for OptiFine."));
        o.add(action("Reset Video Settings", McplusOptionPages::resetVideo, "Every video setting back to default, graphics on the Default preset.", "Window mode, resolution and GUI scale are kept.").wide());
        return o;
    }

    static GuiMcplusOptions shaders(GuiScreen parent) {
        List<McplusOption> o = new ArrayList<McplusOption>();
        java.util.function.BooleanSupplier on = () -> !McplusOptions.shaderPack.isEmpty();
        o.add(McplusOption.toggle("Shaders", () -> !McplusOptions.shaderPack.isEmpty(), v -> McplusShaderWorld.toggle(), null,
            "Draws the world with the selected shader pack. Silver Shaders,", "the game's own, are made to run fast: sun and moon shadows,", "waving plants and water that mirrors the sky.",
            "K turns shaders on and off while playing (Controls).").wide());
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
            McplusOptionPages::applyShadows, "How far away, how sharp and how soft shadows are. Low is faster.", "Shows Custom when Shadows, Soft Shadows, Shadow Detail or",
            "Shadow Distance (Advanced Options) are set differently.", "With a custom pack: how detailed its shadows are.").steps(3).def("Medium").when(on));
        o.add(renderScale().when(on));
        o.add(McplusOption.cycle("Upscaling", McplusUpscale.KINDS, McplusUpscale::kind, v -> McplusUpscale.choose(v, McplusUpscale.step()), null,
            "Draws the world smaller, then enlarges it: faster with shaders.", "GSR 2 builds on earlier frames: clearer and calmer, and smooths", "edges itself. With other shader packs it is FSR 1.",
            "FSR 1 is for older graphics cards; best with Antialiasing on.", "The slider above sets the quality.").def("OFF").wide().when(on));
        o.add(McplusOption.page("Advanced Options...", p -> shaderSettings(p, McplusShaderPack.BUILT_IN), "The settings of Silver Shaders.", "Other packs have theirs under Shader Pack.").wide().when(() -> McplusOptions.shaderPack.equals(McplusShaderPack.BUILT_IN)));
        return new GuiMcplusOptions(parent, "Shaders", o);
    }

    /** The world's size with shaders; with upscaling on, how good that is. */
    private static McplusOption renderScale() {
        String[] scale = {"The size the world is drawn at with shaders, compared with the", "window. Lower is faster but blurrier, above 100% is slower", "and smooths edges.", "100% is default."};
        String[] quality = {"How large the world is drawn before Upscaling enlarges it to the", "window's size. Performance is fastest, the highest looks best.", "GSR 2 at Native only smooths edges.", "Quality is default."};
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
            String[][] help = {{"How bright days and nights are, how golden the sun is", "and how strong colours are."},
                {"Lamps that throw real shadows, and how good and how fast", "those are."}, {"How sharp and how far shadows are, and antialiasing:", "what costs the most speed. Ray Tracing has its own."}};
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
            o.add(action("Reset to Defaults", reset, "Puts every setting on this page back to its default.").wide());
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
    private static final String[] ANTIALIASING_HELP = {"Smooths jagged edges. Changes apply instantly. The same", "setting is used with Silver Shaders and without shaders.",
        "FXAA and SMAA are fast and also smooth leaves and grass;", "MSAA is sharpest but much slower (High halves FPS)."};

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
        return ordered(parent, "Misc Settings", false, new int[] {11, 0, 13, 19, 10, 5, 6, 1, 7, 2, 4, 3, 14, 15, 16, 17, 18, 8, 20, 21, 9, 12},
            McplusOption.cycle("Menu Background", new String[] {"Classic", "Console"}, () -> McplusOptions.panorama, v -> McplusOptions.panorama = v, null,
                "Classic: the spinning, blurred panorama.", "Console: a wide picture slowly scrolling past, like the console", "editions (a different one each time the menu opens)."),
            McplusOption.toggle("Fading Hotbar", () -> McplusOptions.hotbarFade, v -> McplusOptions.hotbarFade = v, null,
                "The hotbar fades away after a few seconds when nothing", "changes and comes back when you switch items, pick", "something up, or your health, food or armour changes."),
            McplusOption.toggle("3D Skin Layers", () -> McplusOptions.skin3d, v -> McplusOptions.skin3d = v, null,
                "Hats, jackets, sleeves and trousers on players' skins stand out", "in 3D instead of being painted flat (up to 12 blocks away)."),
            McplusOption.slider("3D Skin Depth", () -> (McplusOptions.skin3dDepth - 1) / 11.0F,
                v -> McplusOptions.skin3dDepth = 1 + Math.round(v * 11),
                () -> new java.math.BigDecimal(McplusOptions.skin3dDepth / 8.0).stripTrailingZeros().toPlainString() + " px", null,
                "How far 3D skin layers stand out, in skin pixels.").steps(11).def("0.375 px").when(() -> McplusOptions.skin3d),
            McplusOption.toggle("Modern Horse Model", () -> McplusOptions.modernHorse, v -> McplusOptions.modernHorse = v, null,
                "Horses, donkeys and mules have the newer shape from", "Minecraft 1.15 on: straight legs, a longer head and a hanging", "tail. Off: 1.6.4's own horse."),
            McplusOption.cycle("Paperdoll", new String[] {"OFF", "Auto", "Always"}, () -> McplusOptions.paperdoll, v -> McplusOptions.paperdoll = v, null,
                "A small model of you in the top left, like the console editions.", "Auto: while you sprint, sneak, fly, jump, ride, eat or get hurt."),
            McplusOption.slider("Hotbar Height", () -> McplusOptions.hotbarHeight / 8.0F, v -> McplusOptions.hotbarHeight = Math.round(v * 8),
                () -> McplusOptions.hotbarHeight == 0 ? "Bottom" : McplusOptions.hotbarHeight == 8 ? "Console" : String.valueOf(McplusOptions.hotbarHeight), null,
                "Lifts the hotbar, health and chat off the bottom edge.", "Bottom: at the edge like vanilla. Console: high up like the", "console editions.").steps(8).def("4"),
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
            McplusOption.slider("Settings Layout", () -> layout() / 2.0F, v -> pendingLayout = Math.round(v * 2), () -> LAYOUTS[layout()], McplusOptionPages::askLayout,
                "How settings pages look. Classic: two columns of buttons.", "Vertical: one column of long buttons, like the console editions.",
                "Side Panel: all pages as tabs on the left, with what each", "setting does in a window below.", "Asks first when you let go of the slider.").steps(2).def("Side Panel"),
            McplusOption.toggle("Dynamic Ore Lighting", () -> McplusOptions.oreLighting, v -> McplusOptions.oreLighting = v,
                () -> { McplusColorLight.oresChanged(); reloadChunks(); },
                "The ore in ore blocks glows in its own colour, and with", "Coloured Lighting it lights the stone round it.", "Needs Dynamic Lights (Graphics).").when(() -> McplusOptions.dynamicLights && McplusOptions.vertexBuffers),
            McplusOption.toggle("3D Held Torch", () -> McplusOptions.heldTorch3d, v -> McplusOptions.heldTorch3d = v, null,
                "A torch in your hand (and other players') is the 3D torch that", "stands on the ground, with its flame and smoke, instead of", "a flat picture."),
            McplusOption.toggle("Void Fog", () -> McplusOptions.voidFog, v -> McplusOptions.voidFog = v, null,
                "The dark fog and grey specks deep down near bedrock, as in", "vanilla. Spectator mode never has it."),
            McplusOption.toggle("Underwater Overlay", () -> McplusOptions.waterOverlay, v -> McplusOptions.waterOverlay = v, null,
                "The water picture that moves over the screen while your", "head is under water."),
            McplusOption.toggle("Low Fire Overlay", () -> McplusOptions.lowFire, v -> McplusOptions.lowFire = v, null,
                "The flames over the screen while you burn stay lower,", "so that you can see where you are going."),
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
            }, "A whole look at once, when you let go of the slider.", "Vanilla: 1.6.4's own look, everything Silver Edition adds to the graphics off.",
                "Enhanced: shaders, coloured and dynamic lights, 3D skins and torches, connected textures and more. Needs a decent graphics card.",
                "Beta: the plain look with Beta's grass colours, stars, chests and low clouds, and the Golden Days texture pack (asks before it downloads it).",
                "Antialiasing, mipmaps, distances and other quality settings stay as they are.").steps(3),
            McplusOption.toggle("Alpha Stars", () -> McplusOptions.alphaStars, v -> McplusOptions.alphaStars = v, null,
                "Big, chunky stars at night, as in Alpha and Beta."),
            McplusOption.toggle("Beta Chests", () -> McplusOptions.betaChests, v -> McplusOptions.betaChests = v, null,
                "Chests are as big as a whole block and their lids stay shut,", "as in Beta. Works with any texture pack."));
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
                v -> McplusOptions.consoleCrafting = v, null, "Crafting tables open the console-style crafting menu:", "only while you're using a controller, always, or never.",
                "The Crafting button on the pad always opens it (2x2).").wide(),
            McplusOption.cycle("Console Sounds", new String[] {"With Controller", "Always", "Off"}, () -> McplusOptions.consoleSounds,
                v -> McplusOptions.consoleSounds = v, null, "The Xbox 360 Edition's menu sounds: press, select, back,", "scroll and crafting. Only while you're using a controller,", "always, or never.").wide(),
            McplusOption.slider("Look Speed", () -> (McplusOptions.controllerLook - 1) / 9.0F,
                v -> McplusOptions.controllerLook = 1 + Math.round(v * 9), () -> String.valueOf(McplusOptions.controllerLook), null,
                "How fast the right stick turns the camera.").steps(9).def("5").when(on),
            McplusOption.slider("Cursor Speed", () -> (McplusOptions.controllerCursor - 1) / 9.0F,
                v -> McplusOptions.controllerCursor = 1 + Math.round(v * 9), () -> String.valueOf(McplusOptions.controllerCursor), null,
                "How fast the left stick moves the cursor in menus.").steps(9).def("5").when(on),
            McplusOption.toggle("Invert Look", () -> McplusOptions.controllerInvert, v -> McplusOptions.controllerInvert = v, null,
                "Push the right stick up to look down.").when(on),
            McplusOption.cycle("Button Icons", new String[] {"Auto", "Xbox", "PlayStation"}, () -> McplusOptions.controllerLayout,
                v -> McplusOptions.controllerLayout = v, null, "Which button pictures the prompts show. Auto picks PlayStation", "for Sony pads, Xbox for the rest. Only changes the pictures.").when(on),
            McplusOption.toggle("Include Mouse in Controller Inputs", () -> McplusOptions.padMouse, v -> McplusOptions.padMouse = v, null,
                "For trackpads (Steam Input, laptops): while you use a controller,", "the mouse moves the controller's cross in menus instead of",
                "switching back to the mouse pointer, so prompts and menus", "stay in controller mode.").wide().when(on),
            McplusOption.toggle("In-Game Button Prompts", () -> McplusOptions.padGamePrompts, v -> McplusOptions.padGamePrompts = v, null,
                "While playing with a controller, shows what the main buttons do", "at the bottom left (Crafting, Inventory, Place, Mine...).").when(on),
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
                "VSync matches your monitor. Unlimited has no cap.").def("Unlimited"),
            McplusOption.toggle("Low Latency VSync", () -> McplusOptions.vsyncLowLatency, v -> McplusOptions.vsyncLowLatency = v, null,
                "Only with Max Framerate on VSync. Starts each frame as late as it can", "and still make the monitor's next refresh, so the mouse is read", "just before the picture is shown. Turn it off if it stutters.").when(() -> McplusOptions.maxFps == 0),
            McplusOption.vanilla(EnumOptions.GAMMA, "Brightness of dark areas."),
            McplusOption.slider("Gamma", () -> McplusOptions.screenGamma, v -> McplusOptions.screenGamma = Math.round(v * 100) / 100.0F,
                () -> Math.abs(McplusOptions.screenGamma - 0.5F) < 0.01F ? "Normal" : Math.round(McplusOptions.screenGamma * 100) + "%", null,
                "Lightens or darkens the whole screen, menus too,", "like the console editions' Gamma. 50% changes nothing.").steps(100).def("Normal"),
            McplusOption.slider("Resolution", () -> resolutionIndex() / (float) Math.max(1, Minecraft.mcplusResolutions().size() - 1),
                v -> pendingResolution = Math.round(v * (Minecraft.mcplusResolutions().size() - 1)), McplusOptionPages::resolutionText,
                McplusOptionPages::applyResolution,
                "Fullscreen: the screen's mode (lower is faster but blurrier).", "Windowed: the window's size. Borderless always uses", "the screen's own. Changes when you let go of the slider.").wide().def("The screen's own"),
            McplusOption.slider("Window", () -> windowShown() / 2.0F, v -> pendingWindow = Math.round(v * 2),
                () -> WINDOW_NAMES[windowShown()], McplusOptionPages::applyWindow,
                "Borderless covers the screen like Fullscreen but alt-tabs instantly", "and is just as fast on Windows 10/11. Fullscreen changes the", "monitor's mode, which makes the screen blink for a moment.", "F11 switches between windowed and your fullscreen choice.", "Changes when you let go of the slider.").steps(2).wide().def("Borderless"),
            McplusOption.slider("GUI Scale", () -> guiScaleShown() / (float) guiScaleSteps(),
                v -> pendingGuiScale = Math.round(v * guiScaleSteps()),
                () -> guiScaleShown() == 0 ? "Auto (" + guiScaleFit() + ")" : guiScaleText(guiScaleShown()),
                McplusOptionPages::applyGuiScale,
                "Size of menus and the HUD, in half steps. Auto picks the biggest", "whole size that fits. Changes when you let go of the slider.").def("Auto"),
            McplusOption.vanilla(EnumOptions.VIEW_BOBBING, "Camera bobs while walking."),
            McplusOption.cycle("FPS Overlay", new String[] {"OFF", "FPS", "FPS + Graph"}, () -> McplusOptions.overlay, v -> McplusOptions.overlay = v, null,
                "FPS counter in the corner. Graph adds a frame time chart at the bottom", "(green = over 60 fps, yellow = over 30, red = slower)."),
            McplusOption.toggle("Vignette", () -> McplusOptions.vignette, v -> McplusOptions.vignette = v, null,
                "The dark shading around the edges of the screen in game", "(Fancy graphics only).").when(() -> mc().gameSettings.fancyGraphics),
            McplusOption.vanilla(EnumOptions.USE_SERVER_TEXTURES, "Use resource packs offered by servers."),
            McplusOption.toggle("Borderless Adaptive Sync", () -> McplusOptions.borderlessSync, v -> McplusOptions.borderlessSync = v, () -> mc().mcplusBorderlessAgain(),
                "Lets adaptive sync (FreeSync, G-Sync) work in a borderless window,", "for even frames. The screen may flash when you alt-tab or when", "a screen share starts: turn it off if that bothers you.").wide().when(() -> McplusOptions.windowMode == 2));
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
                "Soft shadows in corners and under blocks, and how dark they are.", "100% is vanilla Maximum.").def("100%"),
            McplusOption.vanilla(EnumOptions.GRAPHICS, "Fast: solid leaves, flat dropped items, simpler clouds.", "Fancy: see-through leaves, 3D items, screen vignette."),
            McplusOption.vanilla(EnumOptions.MCPLUS_BIOME_BLEND, "Blends grass, leaf and water colours across biome borders."),
            McplusOption.cycle("Better Grass", new String[] {"OFF", "Fast", "Fancy"}, () -> McplusOptions.betterGrass, v -> McplusOptions.betterGrass = v, McplusOptionPages::reloadChunks,
                "Grass and snowy blocks look grassy/snowy on the sides.", "Fast: every side. Fancy: only where the grass carries on down a slope."),
            McplusOption.toggle("Natural Textures", () -> McplusOptions.naturalTextures, v -> McplusOptions.naturalTextures = v, McplusOptionPages::reloadChunks,
                "Randomly turns grass, dirt, sand and stone tops to hide the tiling grid."),
            McplusOption.cycle("Mipmaps", new String[] {"OFF", "Low", "High", "Max"}, () -> McplusOptions.mipmaps, v -> McplusOptions.mipmaps = v, McplusMipmaps::apply,
                "Smooths distant textures and stops them shimmering.", "Max also sharpens textures seen at shallow angles."),
            McplusOption.cycle("Antialiasing", ANTIALIASING, McplusOptionPages::antialiasing, McplusOptionPages::setAntialiasing, null, ANTIALIASING_HELP),
            McplusOption.toggle("Animated Textures", () -> McplusOptions.animatedTextures, v -> McplusOptions.animatedTextures = v, null,
                "Moving water, lava, fire and portals."),
            McplusOption.toggle("Coloured Lighting", () -> McplusOptions.colouredLight, v -> McplusOptions.colouredLight = v, () -> { McplusColorLight.update(); reloadChunks(); },
                "Torches, lava, redstone, portals and other lights light", "their surroundings in their own colour. Needs Vertex Buffers.").when(() -> McplusOptions.vertexBuffers),
            McplusOption.slider("Colour Intensity", () -> McplusOptions.colourIntensity / 2.0F, v -> McplusOptions.colourIntensity = Math.round(v * 40) / 20.0F,
                () -> Math.round(McplusOptions.colourIntensity * 100) + "%", null,
                "How strong the colours of Coloured Lighting are.", "0% is white light, 100% natural, 200% twice as colourful.").steps(40).def("150%").when(() -> McplusOptions.colouredLight && McplusOptions.vertexBuffers),
            McplusOption.toggle("Dynamic Lights", () -> McplusOptions.dynamicLights, v -> McplusOptions.dynamicLights = v,
                () -> { McplusColorLight.oresChanged(); reloadChunks(); },
                "Torches and other glowing items light up their", "surroundings when held or dropped, as do burning mobs,",
                "fireballs, lit TNT and explosions. Needs Vertex Buffers.").when(() -> McplusOptions.vertexBuffers),
            McplusOption.cycle("Mob Distance", new String[] {"Vanilla", "2x", "3x", "4x"}, () -> McplusOptions.mobDistance - 1, v -> McplusOptions.mobDistance = v + 1, null,
                "How far away mobs are still drawn, so they don't pop in", "close by. In your own worlds they are also sent from further;",
                "on servers only up to what the server sends (about 80 blocks)."),
            McplusOption.toggle("Connected Textures", () -> McplusOptions.connectedTextures, v -> McplusOptions.connectedTextures = v, () -> mc().refreshResources(),
                "Uses connected glass, bookshelves and other joined or varied", "block pictures, and random mob skins, from resource packs made", "for MCPatcher or OptiFine. Does nothing with other packs."));
    }

    public static GuiScreen effects(GuiScreen parent) {
        return ordered(parent, "Sky & Effects", true, new int[] {0, 10, 5, 1, 2, 3, 4, 6, 7, 8, 9},
            McplusOption.cycle("Sky", new String[] {"Full", "Plain", "OFF"}, () -> McplusOptions.sky, v -> McplusOptions.sky = v, null,
                "Plain hides the sun, moon and stars. OFF also hides the sky gradient."),
            McplusOption.cycle("Clouds", new String[] {"Fancy", "Fast", "OFF"}, () -> McplusOptions.clouds, v -> McplusOptions.clouds = v, null,
                "Fancy: clouds you can see are thick. Fast: flat, a little faster.", "OFF: no clouds (and no Cloud Shadows with Silver Shaders)."),
            McplusOption.slider("Cloud Distance", () -> McplusOptions.cloudsFollowRender ? 0.0F : (1 + Math.round((McplusOptions.cloudDistance - 8) / 4.0F)) / 15.0F,
                v -> {
                    int s = Math.round(v * 15);
                    McplusOptions.cloudsFollowRender = s == 0;
                    if (s > 0) {
                        McplusOptions.cloudDistance = 8 + (s - 1) * 4;
                    }
                },
                () -> McplusOptions.cloudsFollowRender ? "Render Distance" : McplusOptions.cloudDistance + " chunks", null,
                "How far away clouds are drawn. They fade out at the edge.", "All the way down: as far as your render distance.").steps(15).def("Render Distance").when(() -> McplusOptions.clouds != 2),
            McplusOption.slider("Cloud Height", () -> (McplusOptions.cloudHeight - 64) / 256.0F, v -> McplusOptions.cloudHeight = 64 + Math.round(v * 32) * 8,
                () -> McplusOptions.cloudHeight == 128 ? "128 (Vanilla)" : String.valueOf(McplusOptions.cloudHeight), null,
                "How high up the clouds are, in blocks. 128 is normal for 1.6.4,", "newer versions have them at 192.").steps(32).def("128").when(() -> McplusOptions.clouds != 2),
            McplusOption.slider("Fog Start", () -> McplusOptions.fogStartAt / 100.0F, v -> McplusOptions.fogStartAt = Math.round(v * 20) * 5,
                () -> McplusOptions.fogOff() ? "No Fog" : McplusOptions.fogStartAt + "%", null,
                "How far out fog begins, as a share of your render distance (vanilla: 25%).", "All the way up turns distance fog off (not underwater, in lava or in the Nether).").steps(20).def("50%"),
            McplusOption.cycle("Fog Style", new String[] {"Classic", "Smooth"}, () -> McplusOptions.skyFog ? 1 : 0, v -> McplusOptions.skyFog = v == 1, null,
                "Smooth: round fog that stays put when you look around, coloured by the sunset glow in", "each direction, so far land melts into the dusk sky. Classic: vanilla's fog and sunset."),
            McplusOption.cycle("Weather", new String[] {"Fancy", "Fast", "OFF"}, () -> McplusOptions.weather, v -> McplusOptions.weather = v, null,
                "How falling rain and snow is drawn. OFF only hides it; it still rains."),
            McplusOption.vanilla(EnumOptions.PARTICLES, "How many particles are shown."),
            McplusOption.toggle("Ambient Particles", () -> McplusOptions.ambientParticles, v -> McplusOptions.ambientParticles = v, null,
                "Torch smoke and flames, drips, void specks, rain splashes and portal swirls."),
            McplusOption.cycle("Chunk Fade-In", new String[] {"OFF", "Quick", "Smooth"}, () -> McplusOptions.chunkFade, v -> McplusOptions.chunkFade = v, null,
                "Newly loaded terrain fades in instead of popping in."),
            McplusOption.toggle("Smooth Sky Transitions", () -> McplusOptions.smoothSky, v -> McplusOptions.smoothSky = v, null,
                "The sky changes colour gradually when you cross into a biome", "with a different sky, instead of all at once.").when(() -> McplusOptions.sky != 2));
    }

    public static GuiScreen performance(GuiScreen parent) {
        return ordered(parent, "Performance Settings", true, new int[] {0, 1, 3, 2, 4, 7, 6, 5, 8},
            McplusOption.vanilla(EnumOptions.MCPLUS_RENDER_CHUNKS, "How far you can see, in chunks (16 blocks each).", "Over 16 needs a fast PC and loads a lot of world."),
            McplusOption.slider("Simulation Distance", () -> McplusOptions.simDistance <= 0 ? 1.0F : (McplusOptions.simDistance - 5) / 28.0F,
                v -> { int n = 5 + Math.round(v * 28); McplusOptions.simDistance = n > 32 ? 0 : n; },
                () -> McplusOptions.simDistance <= 0 ? "Vanilla" : McplusOptions.simDistance + " chunks", null,
                "How far from you mobs move, crops grow and furnaces run", "(single player and worlds you host). Vanilla: everywhere that", "is loaded. Lower freezes the world further away = less lag.").def("Vanilla"),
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
    //                                 fancy  ao  blend grass natural mip  aa  anim  sky clouds fog weather particles ambient fade render colour dynamic shaders
    private static final int[][] PRESET_VALUES = {
        {0, 0, 0, 0, 0, 0, 0, 0, 1, 2, 25, 1, 2, 0, 0, 6, 0, 0, 0},
        {1, 2, 5, 0, 0, 1, -1, 1, 0, 0, 25, 0, 0, 1, 2, 12, 1, 0, 0},
        {1, 2, 5, 0, 1, 2, -2, 1, 0, 0, 50, 0, 0, 1, 2, 12, 1, 1, 0}, // Default: Normal with mipmaps 2, SMAA, coloured and dynamic light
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
        {"alphaStars", false, false, true}, {"betaChests", false, false, true}, {"voidFog", null, null, false}};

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
