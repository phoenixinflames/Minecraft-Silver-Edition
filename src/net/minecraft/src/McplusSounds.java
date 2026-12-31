package net.minecraft.src;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.lwjgl.opengl.Display;

/** mcplus: Sound Settings: a volume for each kind of sound (by the sound's name), and the music choices. */
final class McplusSounds {
    private static final String[] MUSIC = {"Default", "Frequent", "Constant"};
    private static final String[] HOSTILE = {"blaze", "creeper", "endermen", "enderdragon", "ghast", "magmacube", "silverfish", "skeleton", "slime",
        "spider", "wither", "zombie", "zombiepig", "guardian", "witch"};

    private McplusSounds() {
    }

    /** How loud this sound is (0-1) by its kind. */
    static float volume(String name) {
        if (name.startsWith("mob.")) {
            for (String h : HOSTILE) {
                if (name.startsWith(h, 4)) {
                    return McplusOptions.volHostile;
                }
            }
            return McplusOptions.volFriendly;
        }
        if (name.startsWith("note.") || name.startsWith("records.")) {
            return McplusOptions.volRecords;
        }
        if (name.startsWith("ambient.weather.")) {
            return McplusOptions.volWeather;
        }
        if (name.startsWith("ambient.") || name.startsWith("portal.") || name.startsWith("fire.fire") || name.equals("liquid.water")
                || name.startsWith("liquid.lava")) {
            return McplusOptions.volAmbient;
        }
        if (name.startsWith("damage.") || name.startsWith("liquid.s") || name.equals("random.eat") || name.equals("random.drink") || name.equals("random.burp")
                || name.equals("random.breath") || name.equals("random.classic_hurt") || name.startsWith("random.bow") || name.equals("random.levelup")
                || name.equals("random.orb") || name.equals("random.pop") || name.equals("random.splash") || name.equals("random.successful_hit")
                || name.equals("random.break")) {
            return McplusOptions.volPlayers;
        }
        return McplusOptions.volBlocks;
    }

    /** The same for sounds played in the player's ears: button clicks are the menus'. */
    static float screenVolume(String name) {
        return name.startsWith("mcplus.") || name.equals("random.click") ? McplusOptions.volMenu : volume(name);
    }

    private static boolean quiet;

    /** Every client tick: Mute in Background. */
    static void tick(SoundManager s) {
        boolean q = McplusOptions.muteInBackground && !Display.isActive();
        if (q != quiet) {
            quiet = q;
            s.mcplusMaster(q ? 0.0F : 1.0F);
        }
    }

    private static McplusOption slider(String label, Supplier<Float> get, Consumer<Float> set, String sample, String... help) {
        return McplusOption.slider(label, get::get, v -> set.accept(Math.round(v * 20.0F) / 20.0F),
            () -> get.get() <= 0.0F ? "Off" : Math.round(get.get() * 100.0F) + "%", () -> {
                SoundManager s = Minecraft.getMinecraft().sndManager;
                if (sample == null) {
                    s.onSoundOptionsChanged(); // a record that is playing
                } else {
                    s.mcplusSample(sample);
                }
            }, help).def("100%");
    }

    static GuiMcplusOptions page(GuiScreen parent) {
        List<McplusOption> o = new ArrayList<McplusOption>();
        o.add(McplusOption.vanilla(EnumOptions.MUSIC, "Music volume."));
        o.add(McplusOption.vanilla(EnumOptions.SOUND, "Volume of everything else. The sliders below work on top of this one."));
        o.add(slider("Blocks", () -> McplusOptions.volBlocks, v -> McplusOptions.volBlocks = v, "dig.stone", "Breaking and placing blocks, footsteps, doors, chests and minecarts."));
        o.add(slider("Players", () -> McplusOptions.volPlayers, v -> McplusOptions.volPlayers = v, "random.pop", "Eating, getting hurt, bows, swimming, items and experience."));
        o.add(slider("Hostile Mobs", () -> McplusOptions.volHostile, v -> McplusOptions.volHostile = v, "mob.zombie.say", "Zombies, skeletons, Endermen and other monsters."));
        o.add(slider("Friendly Mobs", () -> McplusOptions.volFriendly, v -> McplusOptions.volFriendly = v, "mob.cow.say", "Animals, villagers and golems."));
        o.add(slider("Ambient", () -> McplusOptions.volAmbient, v -> McplusOptions.volAmbient = v, "liquid.lavapop", "Caves, water, lava, fire and portals."));
        o.add(slider("Weather", () -> McplusOptions.volWeather, v -> McplusOptions.volWeather = v, "ambient.weather.rain", "Rain and thunder."));
        o.add(slider("Jukebox and Notes", () -> McplusOptions.volRecords, v -> McplusOptions.volRecords = v, null, "Music discs and note blocks."));
        o.add(slider("Menu Sounds", () -> McplusOptions.volMenu, v -> McplusOptions.volMenu = v, "random.click", "Button clicks and the console menu sounds."));
        o.add(McplusOption.cycle("Music Frequency", MUSIC, () -> McplusOptions.musicFrequency % 3, v -> McplusOptions.musicFrequency = v, null,
            "How often music plays.", "Default: now and then, like vanilla. Frequent: more often.", "Constant: one song after another."));
        o.add(McplusOption.toggle("Menu Music", () -> McplusOptions.menuMusic, v -> McplusOptions.menuMusic = v, null,
            "Music on the title screen and in the menus before you", "open a world."));
        o.add(McplusOption.toggle("New Music", () -> McplusOptions.newMusic, v -> McplusOptions.newMusic = v, null,
            "Plays the extra tracks added to the game (Beginning, Excuse,", "Kyoto, Equinoxe and the creative ones: Chris, Door, Flake)."));
        o.add(McplusOption.toggle("Gamemode Music", () -> McplusOptions.gamemodeMusic, v -> McplusOptions.gamemodeMusic = v, null,
            "Creative-mode tracks (the creative ones and the creative-only", "new ones) play only in creative mode. Off: in every game mode."));
        o.add(McplusOption.cycle("Console Sounds", new String[] {"With Controller", "Always", "Off"}, () -> McplusOptions.consoleSounds,
            v -> McplusOptions.consoleSounds = v, null, "The Xbox 360 Edition's menu sounds: press, select, back,", "scroll and crafting."));
        o.add(McplusOption.toggle("Mute in Background", () -> McplusOptions.muteInBackground, v -> McplusOptions.muteInBackground = v, null,
            "No sound while another window is in front."));
        GuiMcplusOptions g = new GuiMcplusOptions(parent, "Sound Settings", o);
        g.slidersHalf = true;
        return g;
    }
}
