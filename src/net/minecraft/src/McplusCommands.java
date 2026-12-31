package net.minecraft.src;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import net.minecraft.server.MinecraftServer;

/**
 * mcplus: commands from newer versions (/summon, /ride, /damage, /locate, /locatebiome, /item, /experience) and our
 * own /soundboard. Messages are plain text (an unknown translation key is shown as it is, with %s filled in).
 */
final class McplusCommands {
    private McplusCommands() {}

    static void register(ServerCommandManager m) {
        m.registerCommand(new Summon());
        m.registerCommand(new Ride());
        m.registerCommand(new Damage());
        m.registerCommand(new Locate());
        m.registerCommand(new LocateBiome());
        m.registerCommand(new ItemCommand());
        m.registerCommand(new Experience());
        m.registerCommand(new Soundboard());
        m.registerCommand(new Warp());
        m.registerCommand(new Edit("pos1", "/pos1 [x y z]"));
        m.registerCommand(new Edit("pos2", "/pos2 [x y z]"));
        m.registerCommand(new Edit("tool", "/tool"));
        m.registerCommand(new Edit("set", "/set <block>, or /set <old> <new>"));
        m.registerCommand(new Edit("replace", "/replace <from> <to>"));
        m.registerCommand(new Edit("walls", "/walls <block>"));
        m.registerCommand(new Edit("copy", "/copy"));
        m.registerCommand(new Edit("cut", "/cut"));
        m.registerCommand(new Edit("paste", "/paste"));
        m.registerCommand(new Edit("undo", "/undo"));
        m.registerCommand(new Edit("deselect", "/deselect"));
    }

    private abstract static class Base extends CommandBase {
        private final String name, usage;

        Base(String name, String usage) {
            this.name = name;
            this.usage = usage;
        }

        @Override
        public String getCommandName() {
            return this.name;
        }

        @Override
        public String getCommandUsage(ICommandSender s) {
            return this.usage;
        }

        @Override
        public int getRequiredPermissionLevel() {
            return 2;
        }

        WrongUsageException usage() {
            return new WrongUsageException(this.usage);
        }
    }

    /** Everything a name or selector means (players by name; @p @a @r @s; @e any entity), never empty. */
    static List<Entity> entities(ICommandSender s, String arg) {
        List<Entity> out = new ArrayList<Entity>();
        if (arg.startsWith("@e")) {
            out.addAll(PlayerSelector.mcplusEntities(s, arg));
        } else if (PlayerSelector.hasArguments(arg)) {
            EntityPlayerMP[] players = PlayerSelector.matchPlayers(s, arg);
            if (players != null) {
                Collections.addAll(out, players);
            }
        } else {
            out.add(CommandBase.getPlayer(s, arg));
        }
        if (out.isEmpty()) {
            throw new CommandException("Nothing matched " + arg);
        }
        return out;
    }

    static Entity entity(ICommandSender s, String arg) {
        List<Entity> all = entities(s, arg);
        if (all.size() != 1) {
            throw new CommandException(arg + " matches more than one; add c=1, e.g. @e[type=Pig,c=1]");
        }
        return all.get(0);
    }

    private static List<String> targets() {
        List<String> out = new ArrayList<String>(Arrays.asList(MinecraftServer.getServer().getAllUsernames()));
        Collections.addAll(out, "@p", "@s", "@e");
        return out;
    }

    private static List matching(String[] args, List<String> options) {
        return CommandBase.getListOfStringsMatchingLastWord(args, options.toArray(new String[0]));
    }

    private static String name(Entity e) {
        return e.getEntityName();
    }

    private static double[] position(ICommandSender s, String[] args, int from) {
        ChunkCoordinates c = s.getPlayerCoordinates();
        Entity self = s instanceof Entity ? (Entity) s : null;
        double x = self != null ? self.posX : c.posX + 0.5, y = self != null ? self.boundingBox.minY : c.posY,
            z = self != null ? self.posZ : c.posZ + 0.5;
        if (args.length >= from + 3) {
            x = CommandBase.func_110666_a(s, x, args[from]);
            y = CommandBase.func_110665_a(s, y, args[from + 1], 0, 0);
            z = CommandBase.func_110666_a(s, z, args[from + 2]);
        }
        return new double[] {x, y, z};
    }

    // ---- /summon <entity> [x y z]

    private static List<String> summonable() {
        List<String> out = new ArrayList<String>();
        for (String n : EntityList.mcplusNames()) {
            // these need more than a position (or aren't real things)
            if (!n.equals("Item") && !n.equals("Painting") && !n.equals("ItemFrame") && !n.equals("FallingSand")
                && !n.equals("Mob") && !n.equals("Monster")) {
                out.add(n);
            }
        }
        out.add("LightningBolt");
        Collections.sort(out);
        return out;
    }

    private static final class Summon extends Base {
        Summon() {
            super("summon", "/summon <entity> [x y z]");
        }

        @Override
        public void processCommand(ICommandSender s, String[] args) {
            if (args.length != 1 && args.length != 4) {
                throw this.usage();
            }
            String type = null;
            for (String n : summonable()) {
                if (n.equalsIgnoreCase(args[0])) {
                    type = n;
                }
            }
            if (type == null) {
                throw new CommandException("There is no entity called " + args[0]);
            }
            double[] p = position(s, args, 1);
            World w = s.getEntityWorld();
            if (!w.blockExists(MathHelper.floor_double(p[0]), 64, MathHelper.floor_double(p[2]))) {
                throw new CommandException("That place isn't loaded");
            }
            if (type.equals("LightningBolt")) {
                w.addWeatherEffect(new EntityLightningBolt(w, p[0], p[1], p[2]));
            } else {
                Entity e = EntityList.createEntityByName(type, w);
                if (e == null) {
                    throw new CommandException("Can't summon " + type);
                }
                e.setLocationAndAngles(p[0], p[1], p[2], w.rand.nextFloat() * 360.0F, 0.0F);
                if (e instanceof EntityLiving) {
                    ((EntityLiving) e).onSpawnWithEgg(null); // equipment and variants, as from a spawn egg
                }
                w.spawnEntityInWorld(e);
            }
            notifyAdmins(s, "Summoned %s", type);
        }

        @Override
        public List addTabCompletionOptions(ICommandSender s, String[] args) {
            return args.length == 1 ? matching(args, summonable()) : null;
        }
    }

    // ---- /ride <target> mount <vehicle> | dismount

    private static final class Ride extends Base {
        Ride() {
            super("ride", "/ride <target> mount <vehicle> OR /ride <target> dismount");
        }

        @Override
        public void processCommand(ICommandSender s, String[] args) {
            if (args.length == 2 && args[1].equals("dismount")) {
                Entity rider = entity(s, args[0]);
                if (rider.ridingEntity == null) {
                    throw new CommandException("%s isn't riding anything", name(rider));
                }
                rider.mountEntity(null);
                notifyAdmins(s, "%s got off", name(rider));
            } else if (args.length == 3 && args[1].equals("mount")) {
                Entity rider = entity(s, args[0]), vehicle = entity(s, args[2]);
                if (rider.worldObj != vehicle.worldObj) {
                    throw new CommandException("They are in different dimensions");
                }
                for (Entity e = vehicle; e != null; e = e.ridingEntity) {
                    if (e == rider) {
                        throw new CommandException("That would make something ride itself");
                    }
                }
                if (vehicle.riddenByEntity != null) {
                    throw new CommandException("%s already has a rider", name(vehicle));
                }
                if (rider.ridingEntity != null) {
                    rider.mountEntity(null);
                }
                rider.mountEntity(vehicle);
                notifyAdmins(s, "%s now rides %s", name(rider), name(vehicle));
            } else {
                throw this.usage();
            }
        }

        @Override
        public List addTabCompletionOptions(ICommandSender s, String[] args) {
            if (args.length == 1 || args.length == 3) {
                return matching(args, targets());
            }
            return args.length == 2 ? getListOfStringsMatchingLastWord(args, "mount", "dismount") : null;
        }
    }

    // ---- /damage <target> <amount> [type] [by <entity>]

    private static final String[] DAMAGE = {"generic", "fire", "lava", "drown", "fall", "magic", "starve", "wither", "cactus", "void", "anvil"};

    private static DamageSource damage(String type) {
        DamageSource[] d = {DamageSource.generic, DamageSource.inFire, DamageSource.lava, DamageSource.drown, DamageSource.fall,
            DamageSource.magic, DamageSource.starve, DamageSource.wither, DamageSource.cactus, DamageSource.outOfWorld,
            DamageSource.anvil};
        int i = Arrays.asList(DAMAGE).indexOf(type);
        return i < 0 ? null : d[i];
    }

    private static final class Damage extends Base {
        Damage() {
            super("damage", "/damage <target> <amount> [type] [by <entity>]");
        }

        @Override
        public void processCommand(ICommandSender s, String[] args) {
            if (args.length < 2 || args.length == 4 && !args[2].equals("by") || args.length > 5 || args.length == 5 && !args[3].equals("by")) {
                throw this.usage();
            }
            List<Entity> targets = entities(s, args[0]);
            float amount = (float) parseDouble(s, args[1]);
            if (!(amount > 0.0F)) {
                throw new CommandException("The amount must be above 0");
            }
            int by = args.length == 4 ? 3 : args.length == 5 ? 4 : -1;
            DamageSource source = DamageSource.generic;
            if (args.length == 3 || args.length == 5) {
                source = damage(args[2]);
                if (source == null) {
                    throw new CommandException("Unknown damage type " + args[2]);
                }
            }
            if (by > 0) {
                Entity from = entity(s, args[by]);
                if (!(from instanceof EntityLivingBase)) {
                    throw new CommandException("Only players and mobs can deal damage");
                }
                source = from instanceof EntityPlayer ? DamageSource.causePlayerDamage((EntityPlayer) from)
                    : DamageSource.causeMobDamage((EntityLivingBase) from);
            }
            int hurt = 0;
            for (Entity e : targets) {
                if (e.attackEntityFrom(source, amount)) {
                    hurt++;
                }
            }
            if (hurt == 0) {
                throw new CommandException("Nothing was hurt (creative mode, or only just hit)");
            }
            notifyAdmins(s, "Damaged %s by %s", hurt == 1 ? name(targets.get(0)) : hurt + " entities", args[1]);
        }

        @Override
        public List addTabCompletionOptions(ICommandSender s, String[] args) {
            if (args.length == 1 || args.length > 3 && args[args.length - 2].equals("by")) {
                return matching(args, targets());
            }
            return args.length == 3 ? getListOfStringsMatchingLastWord(args, DAMAGE)
                : args.length == 4 ? getListOfStringsMatchingLastWord(args, "by") : null;
        }
    }

    // ---- /locate <structure>, /locatebiome <biome>

    private static void found(ICommandSender s, String what, int x, int z) {
        ChunkCoordinates c = s.getPlayerCoordinates();
        double dx = x - c.posX, dz = z - c.posZ;
        // the place underlined: clicking it in chat copies a /tp there (GuiChat, McplusGui.locateTp)
        s.sendChatToPlayer(ChatMessageComponent.createFromText(
            "The nearest " + what + " is at \u00a7nx " + x + ", z " + z + "\u00a7r (" + (int) Math.sqrt(dx * dx + dz * dz) + " blocks away)"));
    }

    private static final String[] STRUCTURES = {"village", "stronghold", "temple", "mineshaft", "fortress", "monolith"};

    private static final class Locate extends Base {
        Locate() {
            super("locate", "/locate <village|stronghold|temple|mineshaft|fortress|monolith>");
        }

        @Override
        public void processCommand(ICommandSender s, String[] args) {
            if (args.length != 1 || !Arrays.asList(STRUCTURES).contains(args[0])) {
                throw this.usage();
            }
            String what = args[0];
            World w = s.getEntityWorld();
            if (what.equals("fortress") != (w.provider.dimensionId == -1) || w.provider.dimensionId == 1) {
                throw new CommandException(what.equals("fortress") ? "Fortresses are only in the Nether" : "That is only in the Overworld");
            }
            boolean monolith = what.equals("monolith"); // land, not a structure
            if (!w.getWorldInfo().isMapFeaturesEnabled() && !what.equals("fortress") && !monolith) {
                throw new CommandException("This world was made without structures");
            }
            ChunkCoordinates c = s.getPlayerCoordinates();
            ChunkPosition p;
            if (monolith) {
                IChunkProvider g = ((WorldServer) w).theChunkProviderServer.mcplusGenerator();
                McplusBetaChunkProvider land = g instanceof McplusModernOldProvider ? ((McplusModernOldProvider) g).shape
                    : g instanceof McplusBetaChunkProvider ? (McplusBetaChunkProvider) g : null;
                if (land == null || !land.alpha) {
                    throw new CommandException("Monoliths are only in Alpha 1.1.2 and Modern Alpha worlds");
                }
                p = land.mcplusNearestMonolith(c.posX, c.posZ);
            } else if (what.equals("stronghold")) {
                p = ((WorldServer) w).getChunkProvider().findClosestStructure(w, "Stronghold", c.posX, c.posY, c.posZ);
            } else {
                MapGenStructure gen = what.equals("village") ? new MapGenVillage() : what.equals("temple") ? new MapGenScatteredFeature()
                    : what.equals("mineshaft") ? new MapGenMineshaft() : new MapGenNetherBridge();
                p = gen.mcplusNearest(w, c.posX >> 4, c.posZ >> 4, 200);
            }
            if (p == null) {
                throw new CommandException("No " + what + " found nearby");
            }
            found(s, what, p.x, p.z);
        }

        @Override
        public List addTabCompletionOptions(ICommandSender s, String[] args) {
            return args.length == 1 ? getListOfStringsMatchingLastWord(args, STRUCTURES) : null;
        }
    }

    private static String biomeName(BiomeGenBase b) {
        return b.biomeName.toLowerCase(Locale.ROOT).replace(' ', '_');
    }

    private static List<String> biomes() {
        List<String> out = new ArrayList<String>();
        for (BiomeGenBase b : BiomeGenBase.biomeList) {
            if (b != null) {
                out.add(biomeName(b));
            }
        }
        return out;
    }

    private static final class LocateBiome extends Base {
        LocateBiome() {
            super("locatebiome", "/locatebiome <biome>");
        }

        @Override
        public void processCommand(ICommandSender s, String[] args) {
            if (args.length != 1) {
                throw this.usage();
            }
            String want = args[0].toLowerCase(Locale.ROOT);
            if (!biomes().contains(want)) {
                throw new CommandException("There is no biome called " + args[0]);
            }
            WorldChunkManager m = s.getEntityWorld().getWorldChunkManager();
            ChunkCoordinates c = s.getPlayerCoordinates();
            int step = 48, rings = 6400 / step;
            long until = System.currentTimeMillis() + 5000L;
            // square rings outwards: the first hit is about the nearest
            for (int r = 0; r <= rings && System.currentTimeMillis() < until; r++) {
                for (int i = -r; i <= r; i++) {
                    int[][] at = {{i, -r}, {i, r}, {-r, i}, {r, i}};
                    for (int[] a : at) {
                        int x = c.posX + a[0] * step, z = c.posZ + a[1] * step;
                        if (biomeName(m.getBiomeGenAt(x, z)).equals(want)) {
                            found(s, want, x, z);
                            return;
                        }
                    }
                }
            }
            throw new CommandException("No " + want + " found nearby");
        }

        @Override
        public List addTabCompletionOptions(ICommandSender s, String[] args) {
            return args.length == 1 ? matching(args, biomes()) : null;
        }
    }

    // ---- /item replace entity <target> <slot> with <item> [count] [data]
    //      /item replace block <x> <y> <z> container.<n> with <item> [count] [data]

    private static List<String> slots() {
        List<String> out = new ArrayList<String>(Arrays.asList("weapon", "armor.head", "armor.chest", "armor.legs", "armor.feet"));
        for (int i = 0; i < 9; i++) {
            out.add("hotbar." + i);
        }
        for (int i = 0; i < 27; i++) {
            out.add("inventory." + i);
        }
        return out;
    }

    /** An item's number, or its name (diamond, swordDiamond); air or 0 empties the slot (null). */
    static Item item(String arg) {
        if (arg.equals("air") || arg.equals("0")) {
            return null;
        }
        for (Item i : Item.itemsList) {
            if (i != null) {
                String n = i.getUnlocalizedName();
                if (n != null && (n.equalsIgnoreCase("item." + arg) || n.equalsIgnoreCase("tile." + arg))) {
                    return i;
                }
            }
        }
        try {
            int id = Integer.parseInt(arg);
            if (id > 0 && id < Item.itemsList.length && Item.itemsList[id] != null) {
                return Item.itemsList[id];
            }
        } catch (NumberFormatException ignored) {
        }
        throw new CommandException("There is no item " + arg);
    }

    private static int slotNumber(String slot, String prefix, int size) {
        if (slot.startsWith(prefix)) {
            try {
                int n = Integer.parseInt(slot.substring(prefix.length()));
                if (n >= 0 && n < size) {
                    return n;
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return -1;
    }

    private static final class ItemCommand extends Base {
        ItemCommand() {
            super("item", "/item replace entity <target> <slot> with <item> [count] [data]");
        }

        private ItemStack stack(ICommandSender s, String[] args, int from) {
            if (!args[from - 1].equals("with")) {
                throw this.usage();
            }
            Item item = item(args[from]);
            if (item == null) {
                return null;
            }
            int count = args.length > from + 1 ? parseIntBounded(s, args[from + 1], 1, 64) : 1;
            int data = args.length > from + 2 ? parseInt(s, args[from + 2]) : 0;
            return new ItemStack(item.itemID, Math.min(count, item.getItemStackLimit()), data);
        }

        @Override
        public void processCommand(ICommandSender s, String[] args) {
            if (args.length >= 6 && args[0].equals("replace") && args[1].equals("entity")) {
                this.intoEntity(s, args);
            } else if (args.length >= 8 && args[0].equals("replace") && args[1].equals("block")) {
                this.intoBlock(s, args);
            } else {
                throw this.usage();
            }
        }

        private void intoEntity(ICommandSender s, String[] args) {
            String slot = args[3];
            ItemStack stack = this.stack(s, args, 5);
            int armor = Arrays.asList("armor.feet", "armor.legs", "armor.chest", "armor.head").indexOf(slot);
            int hot = slotNumber(slot, "hotbar.", 9), inv = slotNumber(slot, "inventory.", 27);
            if (armor < 0 && hot < 0 && inv < 0 && !slot.equals("weapon")) {
                throw new CommandException("There is no slot " + slot);
            }
            int done = 0;
            for (Entity e : entities(s, args[2])) {
                ItemStack copy = stack == null ? null : stack.copy();
                if (e instanceof EntityPlayerMP) {
                    EntityPlayerMP p = (EntityPlayerMP) e;
                    if (armor >= 0) {
                        p.inventory.armorInventory[armor] = copy;
                    } else {
                        p.inventory.mainInventory[hot >= 0 ? hot : inv >= 0 ? inv + 9 : p.inventory.currentItem] = copy;
                    }
                    p.sendContainerToPlayer(p.inventoryContainer);
                    done++;
                } else if (e instanceof EntityLiving && (armor >= 0 || slot.equals("weapon"))) {
                    ((EntityLiving) e).setCurrentItemOrArmor(armor >= 0 ? armor + 1 : 0, copy);
                    done++;
                }
            }
            if (done == 0) {
                throw new CommandException("None of those have the slot " + slot);
            }
            notifyAdmins(s, "Replaced %s for %s", slot, args[2]);
        }

        private void intoBlock(ICommandSender s, String[] args) {
            double[] p = position(s, args, 2);
            World w = s.getEntityWorld();
            TileEntity t = w.getBlockTileEntity(MathHelper.floor_double(p[0]), MathHelper.floor_double(p[1]), MathHelper.floor_double(p[2]));
            if (!(t instanceof IInventory)) {
                throw new CommandException("There is no container there");
            }
            IInventory inv = (IInventory) t;
            int n = slotNumber(args[5], "container.", inv.getSizeInventory());
            if (n < 0) {
                throw new CommandException("There is no slot " + args[5]);
            }
            inv.setInventorySlotContents(n, this.stack(s, args, 7));
            inv.onInventoryChanged();
            notifyAdmins(s, "Replaced %s in the container", args[5]);
        }

        @Override
        public List addTabCompletionOptions(ICommandSender s, String[] args) {
            if (args.length == 1) {
                return getListOfStringsMatchingLastWord(args, "replace");
            }
            if (args.length == 2) {
                return getListOfStringsMatchingLastWord(args, "entity", "block");
            }
            if (args[1].equals("entity")) {
                return args.length == 3 ? matching(args, targets()) : args.length == 4 ? matching(args, slots())
                    : args.length == 5 ? getListOfStringsMatchingLastWord(args, "with") : null;
            }
            return args.length == 7 ? getListOfStringsMatchingLastWord(args, "with") : null;
        }
    }

    // ---- /experience add|set <target> <amount> [levels|points], /experience query <target> levels|points

    private static final class Experience extends Base {
        Experience() {
            super("experience", "/experience add|set <player> <amount> [levels|points] OR /experience query <player> levels|points");
        }

        @Override
        public void processCommand(ICommandSender s, String[] args) {
            if (args.length == 3 && args[0].equals("query") && (args[2].equals("levels") || args[2].equals("points"))) {
                EntityPlayerMP p = getPlayer(s, args[1]);
                int v = args[2].equals("levels") ? p.experienceLevel : Math.round(p.experience * p.xpBarCap());
                s.sendChatToPlayer(ChatMessageComponent.createFromText(p.getEntityName() + " has " + v + " experience " + args[2]));
                return;
            }
            if (args.length != 3 && args.length != 4 || !args[0].equals("add") && !args[0].equals("set")) {
                throw this.usage();
            }
            boolean set = args[0].equals("set");
            boolean levels = args.length == 4 && args[3].equals("levels");
            if (args.length == 4 && !levels && !args[3].equals("points")) {
                throw this.usage();
            }
            List<Entity> targets = entities(s, args[1]);
            int amount = set || !levels ? parseIntWithMin(s, args[2], 0) : parseInt(s, args[2]);
            int done = 0;
            for (Entity e : targets) {
                if (!(e instanceof EntityPlayerMP)) {
                    continue;
                }
                EntityPlayerMP p = (EntityPlayerMP) e;
                if (levels) {
                    p.addExperienceLevel(set ? amount - p.experienceLevel : amount);
                } else if (set) {
                    p.experience = Math.min(amount, p.xpBarCap() - 1) / (float) p.xpBarCap();
                    p.addExperienceLevel(0); // sends it to the player
                } else {
                    p.addExperience(amount);
                }
                done++;
            }
            if (done == 0) {
                throw new CommandException("Only players have experience");
            }
            notifyAdmins(s, set ? "Set %s experience to %s %s" : "Gave %s %s experience %s", args[1], args[2], levels ? "levels" : "points");
        }

        @Override
        public List addTabCompletionOptions(ICommandSender s, String[] args) {
            if (args.length == 1) {
                return getListOfStringsMatchingLastWord(args, "add", "set", "query");
            }
            if (args.length == 2) {
                return matching(args, targets());
            }
            return args.length == 4 || args.length == 3 && args[0].equals("query")
                ? getListOfStringsMatchingLastWord(args, "levels", "points") : null;
        }
    }

    // ---- /soundboard <sound> [volume] [pitch]: everyone hears it, wherever they are

    /**
     * Added to a soundboard sound's volume: our game then plays it centred (NetClientHandler.handleLevelSound). A vanilla
     * game hears it at full volume from where it stood.
     */
    static final float CENTRED = 1000.0F;

    private static final String[] SOUNDS = {
        "ambient.cave.cave", "ambient.weather.thunder", "liquid.water", "liquid.splash", "mob.bat.idle", "mob.blaze.breathe",
        "mob.cat.meow", "mob.chicken.say", "mob.cow.say", "mob.creeper.say", "mob.enderdragon.growl", "mob.endermen.portal",
        "mob.endermen.scream", "mob.ghast.moan", "mob.ghast.scream", "mob.horse.idle", "mob.irongolem.death", "mob.pig.say",
        "mob.sheep.say", "mob.silverfish.say", "mob.skeleton.say", "mob.spider.say", "mob.villager.haggle", "mob.villager.no",
        "mob.villager.yes", "mob.wither.spawn", "mob.wolf.bark", "mob.wolf.howl", "mob.zombie.say", "note.harp", "note.pling",
        "portal.portal", "portal.travel", "random.anvil_land", "random.bow", "random.break", "random.burp", "random.chestopen",
        "random.click", "random.door_open", "random.drink", "random.eat", "random.explode", "random.fizz", "random.glass",
        "random.levelup", "random.orb", "random.pop", "random.successful_hit", "random.toast", "random.wood_click",
        "tile.piston.out"
    };

    /** To the matching place in the Nether or back, at once and without a portal. */
    private static final class Warp extends Base {
        Warp() {
            super("warp", "/warp [nether|overworld]");
        }

        @Override
        public void processCommand(ICommandSender s, String[] args) {
            EntityPlayerMP p = getCommandSenderAsPlayer(s);
            if (args.length > 1 || args.length == 1 && !args[0].equalsIgnoreCase("nether") && !args[0].equalsIgnoreCase("overworld")) {
                throw this.usage();
            }
            int to = args.length == 0 ? p.dimension == 0 ? -1 : 0 : args[0].equalsIgnoreCase("nether") ? -1 : 0;
            if (p.dimension == 1) {
                throw new CommandException("There is no warp out of the End");
            }
            if (!MinecraftServer.getServer().getAllowNether()) {
                throw new CommandException("The Nether is turned off here");
            }
            if (to == p.dimension) {
                throw new CommandException("You are there already");
            }
            p.mountEntity(null);
            Teleporter.mcplusWarp = true;
            try {
                p.travelToDimension(to);
            } finally {
                Teleporter.mcplusWarp = false;
            }
        }

        @Override
        public List addTabCompletionOptions(ICommandSender s, String[] args) {
            return args.length == 1 ? getListOfStringsMatchingLastWord(args, "nether", "overworld") : null;
        }
    }

    /** The commands of McplusEdit. */
    private static final class Edit extends Base {
        Edit(String name, String usage) {
            super(name, usage);
        }

        @Override
        public void processCommand(ICommandSender s, String[] args) {
            EntityPlayerMP p = getCommandSenderAsPlayer(s);
            String n = this.getCommandName();
            boolean corner = n.startsWith("pos");
            int want = n.equals("replace") ? 2 : n.equals("set") || n.equals("walls") ? 1 : 0;
            if (args.length != want && !(corner && args.length == 3) && !(n.equals("set") && args.length == 2)) {
                throw this.usage();
            }
            if (corner) {
                double[] at = position(s, args, 0);
                McplusEdit.corner(p, n.equals("pos2"), MathHelper.floor_double(at[0]), MathHelper.floor_double(at[1] + 0.01), MathHelper.floor_double(at[2]));
            } else if (args.length == 2) {
                McplusEdit.fill(p, McplusEdit.block(args[1]), McplusEdit.wanted(args[0]), false);
            } else if (want == 1) {
                McplusEdit.fill(p, McplusEdit.block(args[0]), null, n.equals("walls"));
            } else if (n.equals("tool")) {
                McplusEdit.makeTool(p);
            } else if (n.equals("copy")) {
                McplusEdit.copy(p);
            } else if (n.equals("cut")) {
                McplusEdit.cut(p);
            } else if (n.equals("paste")) {
                McplusEdit.paste(p);
            } else if (n.equals("undo")) {
                McplusEdit.undo(p);
            } else {
                McplusEdit.forgetCorners(p);
            }
        }

        @Override
        public List addTabCompletionOptions(ICommandSender s, String[] args) {
            String n = this.getCommandName();
            if (args.length == 1 && args[0].startsWith("#") && !n.equals("walls")) {
                return getListOfStringsMatchingLastWord(args, McplusEdit.GROUPS);
            }
            return n.equals("replace") || n.equals("set") || n.equals("walls") ? matching(args, McplusBlockNames.all()) : null;
        }
    }

    private static final class Soundboard extends Base {
        Soundboard() {
            super("soundboard", "/soundboard <sound> [volume] [pitch]");
        }

        @Override
        public void processCommand(ICommandSender s, String[] args) {
            if (args.length < 1 || args.length > 3) {
                throw this.usage();
            }
            float volume = args.length > 1 ? (float) func_110661_a(s, args[1], 0.0, 1.0) : 1.0F;
            float pitch = args.length > 2 ? (float) func_110661_a(s, args[2], 0.5, 2.0) : 1.0F;
            for (Object o : MinecraftServer.getServer().getConfigurationManager().playerEntityList) {
                EntityPlayerMP p = (EntityPlayerMP) o;
                p.playerNetServerHandler.sendPacketToPlayer(new Packet62LevelSound(args[0], p.posX, p.posY, p.posZ, CENTRED + volume, pitch));
            }
            notifyAdmins(s, "Played %s", args[0]);
        }

        @Override
        public List addTabCompletionOptions(ICommandSender s, String[] args) {
            return args.length == 1 ? getListOfStringsMatchingLastWord(args, SOUNDS) : null;
        }
    }
}
