package net.minecraft.src;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.server.MinecraftServer;

/**
 * mcplus: every command in console-style lists, like the Players menu (O key, or a controller button set in Button Mapping): pick a command, then what it should do.
 * Entries that need nothing more run straight away; the others open chat with the command typed in, ready for
 * the rest (an item, a player, a number). In your own world only the commands you may use are listed.
 */
public final class GuiMcplusCommands {
    private GuiMcplusCommands() {}

    /** One command: its name (as typed), a short description and its choices. */
    private static final class Cmd {
        final String name;
        /** As shown in the menu (tp is shown by its modern name, teleport). */
        String shown;
        final String help;
        final List<McplusOption> entries = new ArrayList<McplusOption>();

        Cmd(String name, String help) {
            this.name = name;
            this.shown = name;
            this.help = help;
        }

        /** Runs the command at once. */
        Cmd run(String label, String command, String... help) {
            this.entries.add(entry(label, command, true, help));
            return this;
        }

        /** Opens chat with the command typed in, for you to finish. */
        Cmd fill(String label, String command, String... help) {
            this.entries.add(entry(label, command, false, help));
            return this;
        }

        Cmd page(McplusOption o) {
            this.entries.add(o);
            return this;
        }
    }

    private static McplusOption entry(String label, String command, boolean run, String... help) {
        String[] h = new String[help.length + 1];
        System.arraycopy(help, 0, h, 0, help.length);
        h[help.length] = (run ? "Runs: " : "Types in chat: ") + command.replace("{me}", "<you>");
        return new McplusOption(label, h) {
            @Override
            public String text(Minecraft mc) {
                return label;
            }

            @Override
            public void click(Minecraft mc, GuiScreen screen, int dir) {
                String c = command.replace("{me}", mc.thePlayer != null ? mc.thePlayer.getCommandSenderName() : "@p");
                if (run) {
                    mc.displayGuiScreen(null);
                    if (mc.thePlayer != null) {
                        mc.thePlayer.sendChatMessage(c);
                    }
                } else {
                    mc.displayGuiScreen(new GuiChat(c));
                }
            }
        };
    }

    private static GuiScreen list(GuiScreen parent, String title, List<McplusOption> options) {
        return new GuiMcplusConsoleList(parent, title, options);
    }

    /** Other players in the world (from the player list), or just you when you're alone. */
    private static List<String> players(Minecraft mc, String except) {
        List<String> out = new ArrayList<String>();
        if (mc.thePlayer != null) {
            for (Object o : mc.thePlayer.sendQueue.playerInfoList) {
                String n = ((GuiPlayerInfo) o).name;
                if (!n.equalsIgnoreCase(except)) {
                    out.add(n);
                }
            }
        }
        return out;
    }

    /** A screen listing players; choosing one makes the entry from pick. */
    private static McplusOption pickPlayer(String label, String title, String except, Function<String, McplusOption> pick, String help) {
        return McplusOption.screen(label, s -> {
            Minecraft mc = Minecraft.getMinecraft();
            List<McplusOption> rows = new ArrayList<McplusOption>();
            for (String n : players(mc, except)) {
                rows.add(pick.apply(n));
            }
            if (rows.isEmpty()) {
                rows.add(new McplusOption("No other players here", "Nobody else is in this world right now.") {
                    @Override
                    public String text(Minecraft m) {
                        return "No other players here";
                    }

                    @Override
                    public void click(Minecraft m, GuiScreen screen, int dir) {
                    }
                });
            }
            return list(s, title, rows);
        }, help);
    }

    private static Cmd teleport(Minecraft mc) {
        // our own servers know /teleport; other 1.6.4 servers only /tp
        boolean ours = MinecraftServer.getServer() != null || McplusRoles.known();
        String tp = ours ? "/teleport" : "/tp";
        String me = mc.thePlayer != null ? mc.thePlayer.getCommandSenderName() : "";
        Cmd c = new Cmd("tp", "Teleport yourself or other players.");
        c.shown = ours ? "teleport" : "tp";
        c.page(pickPlayer("Me to a Player", "Teleport to...", me, n -> entry(n, tp + " {me} " + n, true), "Choose who to go to."));
        c.page(pickPlayer("A Player to Me", "Bring to you...", me, n -> entry(n, tp + " " + n + " {me}", true), "Choose who to bring to you."));
        c.page(pickPlayer("A Player to Another", "Teleport who?", "", a -> pickPlayer(a, "Send " + a + " to...", a,
            b -> entry(b, tp + " " + a + " " + b, true), "Then choose where they go."), "Choose who to move, then to whom."));
        c.fill("Me to a Place...", tp + " {me} ", "Type x y z.");
        return c;
    }

    private static List<Cmd> all() {
        List<Cmd> c = new ArrayList<Cmd>();
        c.add(new Cmd("time", "Change the time of day.")
            .run("Day", "/time set 1000").run("Noon", "/time set 6000").run("Sunset", "/time set 12000")
            .run("Sunrise", "/time set sunrise").run("Night", "/time set 13000").run("Midnight", "/time set 18000")
            .fill("Set to...", "/time set ", "A number: 0 is sunrise, 24000 a whole day.").fill("Add...", "/time add ", "Moves time forward, or back with a minus: -1000.").run("Pause / Go On", "/time pause")
            .run("What Day Is It?", "/time query day").run("What Time Is It?", "/time query daytime"));
        c.add(new Cmd("weather", "Change the weather.").run("Clear", "/weather clear").run("Rain", "/weather rain").run("Thunder", "/weather thunder")
            .run("Hold / Let Change", "/weather pause", "Keeps the weather as it is until you let it change again."));
        c.add(new Cmd("toggledownfall", "Starts or stops rain.").run("Toggle Rain", "/toggledownfall"));
        c.add(new Cmd("gamemode", "Change your game mode.")
            .run("Survival", "/gamemode 0").run("Adventure", "/gamemode 2").run("Spectator", "/gamemode 3").run("Creative", "/gamemode 1")
            .fill("For a player...", "/gamemode 1 ", "Type a player's name."));
        c.add(new Cmd("defaultgamemode", "Game mode for new players.")
            .run("Survival", "/defaultgamemode 0").run("Adventure", "/defaultgamemode 2").run("Creative", "/defaultgamemode 1"));
        c.add(new Cmd("difficulty", "Change the difficulty.")
            .run("Peaceful", "/difficulty 0").run("Easy", "/difficulty 1").run("Normal", "/difficulty 2").run("Hard", "/difficulty 3"));
        Cmd rules = new Cmd("gamerule", "Change how the world works.");
        String[][] gr = {
            {"doDaylightCycle", "The sun and moon move."}, {"doWeatherCycle", "The weather changes."}, {"doMobSpawning", "Mobs spawn."}, {"keepInventory", "Keep your items and experience when you die."}, {McplusModes.KEEP_ITEMS, "Keep only your items when you die."}, {McplusModes.KEEP_XP, "Keep only your experience when you die."},
            {"mobGriefing", "Creepers, Endermen and others change blocks."}, {"doFireTick", "Fire spreads and burns out."},
            {"naturalRegeneration", "Health comes back over time."}, {"doMobLoot", "Mobs drop items."}, {"doTileDrops", "Broken blocks drop items."},
            {"commandBlockOutput", "Command blocks report in chat."},
        };
        List<String[]> every = new ArrayList<String[]>(java.util.Arrays.asList(gr));
        for (String[] r : GuiMcplusGameRules.RULES) { // the mcplus rules, described as on Create World's Game Rules screen
            if (every.stream().noneMatch(e -> e[0].equals(r[0]))) {
                every.add(new String[] {r[0], r[2]});
            }
        }
        for (String[] r : every) {
            List<McplusOption> sub = new ArrayList<McplusOption>();
            sub.add(entry("On", "/gamerule " + r[0] + " true", true, r[1]));
            sub.add(entry("Off", "/gamerule " + r[0] + " false", true, r[1]));
            rules.page(McplusOption.screen(r[0], s -> list(s, "/gamerule " + r[0], sub), r[1]));
        }
        List<McplusOption> speeds = new ArrayList<McplusOption>();
        for (String v : McplusCartSpeed.steps()) {
            speeds.add(entry(v + "x", "/gamerule " + McplusCartSpeed.RULE + " " + v, true, McplusCartSpeed.HELP));
        }
        rules.page(McplusOption.screen(McplusCartSpeed.RULE, s -> list(s, "/gamerule " + McplusCartSpeed.RULE, speeds), McplusCartSpeed.HELP));
        c.add(rules);
        c.add(new Cmd("give", "Give items.").fill("Give Me...", "/give {me} ", "Type an item number, then how many.")
            .fill("Give a Player...", "/give ", "Player name, item number, how many."));
        c.add(new Cmd("clear", "Empty an inventory.").run("Clear My Inventory", "/clear").fill("Clear a Player's...", "/clear "));
        c.add(teleport(Minecraft.getMinecraft()));
        c.add(new Cmd("spawnpoint", "Where you come back after dying.").run("Here", "/spawnpoint").fill("For a Player...", "/spawnpoint "));
        c.add(new Cmd("setworldspawn", "Where new players start.").run("Here", "/setworldspawn"));
        c.add(new Cmd("xp", "Give experience.").run("5 Levels", "/xp 5L {me}").run("30 Levels", "/xp 30L {me}")
            .fill("Levels...", "/xp ", "Type the levels with an L (e.g. 10L), then a name.").fill("Points...", "/xp "));
        c.add(new Cmd("effect", "Potion effects.").run("Clear My Effects", "/effect {me} clear")
            .fill("Give Me an Effect...", "/effect {me} ", "Effect number, then seconds and strength.").fill("For a Player...", "/effect "));
        c.add(new Cmd("enchant", "Enchant the item you hold.").fill("Enchant...", "/enchant {me} ", "Enchantment number, then level."));
        c.add(new Cmd("kill", "Die (or kill something).").run("Myself", "/kill").fill("Kill...", "/kill ", "A player, or e.g. @e[type=Zombie]."));
        c.add(new Cmd("summon", "Make a mob or thing appear.").run("Pig", "/summon Pig").run("Horse", "/summon EntityHorse")
            .run("Zombie", "/summon Zombie").run("Lightning", "/summon LightningBolt").fill("Summon...", "/summon ", "A name (Tab lists them), then x y z."));
        c.add(new Cmd("ride", "Make something ride something else.").fill("Mount...", "/ride @s mount @e[type=Pig,c=1]")
            .run("Get Off", "/ride {me} dismount"));
        c.add(new Cmd("damage", "Hurt a player or mob.").fill("Damage...", "/damage ", "Who, how much, then a type."));
        c.add(new Cmd("locate", "Find the nearest structure or monolith.").run("Village", "/locate village").run("Stronghold", "/locate stronghold")
            .run("Temple", "/locate temple").run("Mineshaft", "/locate mineshaft").run("Nether Fortress", "/locate fortress")
            .run("Monolith", "/locate monolith", "Only in Alpha 1.1.2 and Modern Alpha worlds."));
        c.add(new Cmd("locatebiome", "Find the nearest biome.").run("Plains", "/locatebiome plains").run("Desert", "/locatebiome desert")
            .run("Jungle", "/locatebiome jungle").run("Forest", "/locatebiome forest").fill("Other...", "/locatebiome ", "A biome (Tab lists them)."));
        c.add(new Cmd("item", "Put an item straight into a slot.").fill("In My Hotbar...", "/item replace entity {me} hotbar.0 with ",
            "An item number or name, then how many.").fill("On My Head...", "/item replace entity {me} armor.head with ")
            .fill("Other...", "/item replace "));
        c.add(new Cmd("experience", "Levels and points.").run("My Levels", "/experience query {me} levels")
            .fill("Add...", "/experience add {me} ", "A number, then levels or points.").fill("Set...", "/experience set {me} "));
        c.add(new Cmd("warp", "Go to the Nether or back, without a portal.").run("Warp", "/warp"));
        c.add(new Cmd("pos1", "Mark an area by two corners. Edit Tool makes the item you hold do it in Creative: left and right click.").run("Edit Tool", "/tool").run("First Corner Here", "/pos1")
            .run("Second Corner Here", "/pos2").run("Unmark", "/deselect"));
        c.add(new Cmd("set", "Fill the marked area with a block, or swap one for another.").fill("Fill With...", "/set ", "A block's name or number (Tab lists them).").run("Empty It", "/set air"));
        c.add(new Cmd("replace", "Swap one block for another in the marked area.").fill("Replace...", "/replace ", "The block to look for (or #solid, #liquid, #all), then the new one."));
        c.add(new Cmd("walls", "Build the four walls of the marked area.").fill("Walls Of...", "/walls ", "A block's name or number (Tab lists them)."));
        c.add(new Cmd("copy", "Copy or cut out the marked area, chests and all, and put it down where you stand.").run("Copy", "/copy").run("Cut", "/cut").run("Paste", "/paste"));
        c.add(new Cmd("undo", "Take back the last fill, replace, walls, cut or paste (ten of them).").run("Undo", "/undo"));
        c.add(new Cmd("soundboard", "Play a sound for everyone.").run("Level Up", "/soundboard random.levelup")
            .run("Explosion", "/soundboard random.explode").run("Ghast", "/soundboard mob.ghast.scream").run("Villager No", "/soundboard mob.villager.no")
            .run("Creeper", "/soundboard mob.creeper.say").run("Wolf Howl", "/soundboard mob.wolf.howl").run("Thunder", "/soundboard ambient.weather.thunder")
            .fill("Other...", "/soundboard ", "A sound (Tab lists them), volume, pitch."));
        c.add(new Cmd("seed", "Shows the world's seed.").run("Show Seed", "/seed"));
        c.add(new Cmd("list", "Who is online.").run("List Players", "/list"));
        c.add(new Cmd("say", "Message to everyone.").fill("Say...", "/say "));
        c.add(new Cmd("me", "Describe what you are doing.").fill("Me...", "/me "));
        c.add(new Cmd("tell", "Private message.").fill("Tell...", "/tell ", "Player name, then the message."));
        c.add(new Cmd("kick", "Remove a player.").fill("Kick...", "/kick "));
        c.add(new Cmd("ban", "Ban a player.").fill("Ban...", "/ban "));
        c.add(new Cmd("pardon", "Unban a player.").fill("Unban...", "/pardon "));
        c.add(new Cmd("ban-ip", "Ban an address.").fill("Ban Address...", "/ban-ip "));
        c.add(new Cmd("pardon-ip", "Unban an address.").fill("Unban Address...", "/pardon-ip "));
        c.add(new Cmd("banlist", "Show bans.").run("Players", "/banlist players").run("Addresses", "/banlist ips"));
        c.add(new Cmd("op", "Make a player an admin.").fill("Make Admin...", "/op "));
        c.add(new Cmd("deop", "Remove an admin.").fill("Remove Admin...", "/deop "));
        c.add(new Cmd("whitelist", "Only listed players may join.").run("On", "/whitelist on").run("Off", "/whitelist off")
            .run("Show List", "/whitelist list").fill("Add...", "/whitelist add ").fill("Remove...", "/whitelist remove ").run("Reload", "/whitelist reload"));
        c.add(new Cmd("scoreboard", "Scores, objectives and teams.")
            .run("List Objectives", "/scoreboard objectives list").fill("Add Objective...", "/scoreboard objectives add ", "Name, then type (e.g. dummy).")
            .fill("Remove Objective...", "/scoreboard objectives remove ").fill("Show Objective...", "/scoreboard objectives setdisplay ", "sidebar, list or belowName, then the name.")
            .run("List Scores", "/scoreboard players list").fill("Set Score...", "/scoreboard players set ", "Player, objective, number.")
            .fill("Add to Score...", "/scoreboard players add ").run("List Teams", "/scoreboard teams list").fill("Add Team...", "/scoreboard teams add ")
            .fill("Join Team...", "/scoreboard teams join "));
        c.add(new Cmd("playsound", "Play a sound.").fill("Play...", "/playsound ", "Sound name (e.g. mob.cow.say), then the player."));
        c.add(new Cmd("spreadplayers", "Scatter players around a spot.").fill("Spread...", "/spreadplayers "));
        c.add(new Cmd("testfor", "Checks for a player.").fill("Test For...", "/testfor "));
        c.add(new Cmd("save-all", "Save the world now.").run("Save", "/save-all"));
        c.add(new Cmd("save-on", "Turn autosave on.").run("Autosave On", "/save-on"));
        c.add(new Cmd("save-off", "Turn autosave off.").run("Autosave Off", "/save-off"));
        c.add(new Cmd("debug", "Performance recording.").run("Start", "/debug start").run("Stop", "/debug stop"));
        c.add(new Cmd("e4mc", "The online address of your hosted world.").run("Show Address", "/e4mc"));
        c.add(new Cmd("stop", "Stops the server.").run("Stop Server", "/stop"));
        return c;
    }

    /** Commands you may use here; null when unknown (on someone else's server: everything is listed). */
    private static Set<String> allowed(Minecraft mc) {
        MinecraftServer server = MinecraftServer.getServer();
        if (server == null || mc.thePlayer == null || server.getConfigurationManager() == null) {
            return null;
        }
        EntityPlayerMP p = server.getConfigurationManager().getPlayerForUsername(mc.thePlayer.getCommandSenderName());
        if (p == null) {
            return null;
        }
        Set<String> names = new HashSet<String>();
        for (Object o : server.getCommandManager().getPossibleCommands(p)) {
            names.add(((ICommand) o).getCommandName());
        }
        return names;
    }

    /** Whether the menu can be used: in a world this game runs, only with cheats on (or as an admin); elsewhere unknown, so yes. */
    public static boolean available(Minecraft mc) {
        MinecraftServer server = MinecraftServer.getServer();
        if (server == null || mc.thePlayer == null || server.getConfigurationManager() == null) {
            // a world hosted by this game tells us who may use commands; elsewhere it's unknown
            return mc.thePlayer != null && (!McplusRoles.known() || McplusRoles.mayUseCommands(mc.thePlayer.getCommandSenderName()));
        }
        return server.getConfigurationManager().isPlayerOpped(mc.thePlayer.getCommandSenderName());
    }

    public static GuiScreen open(GuiScreen parent) {
        Minecraft mc = Minecraft.getMinecraft();
        Set<String> ok = allowed(mc);
        List<McplusOption> top = new ArrayList<McplusOption>();
        for (Cmd c : all()) {
            if (ok != null ? !ok.contains(c.name) : !McplusRoles.cheats() && McplusRoles.CHEATS.contains(c.name)) {
                continue;
            }
            top.add(McplusOption.screen("/" + c.shown, s -> list(s, "/" + c.shown, c.entries), c.help));
        }
        if (top.isEmpty()) {
            top.add(entry("No commands here (cheats are off)", "/help", true, "Turn on Allow Cheats when hosting, or open the world to", "LAN with cheats, to use commands."));
        }
        return list(parent, "Commands", top);
    }
}
