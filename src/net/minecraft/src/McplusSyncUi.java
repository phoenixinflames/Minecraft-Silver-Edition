package net.minecraft.src;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * mcplus: the game's side of World Sync (McplusWorldSync): runs the node while the option is on, shows the
 * "someone wants to send you a world" question, progress screens, and every 10 seconds checks the other devices
 * for newer copies of worlds that are here too and asks (in the title screen or world list only) whether to get
 * them.
 */
final class McplusSyncUi implements McplusWorldSync.Host {
    private static McplusSyncUi instance;
    private final Minecraft mc;
    private final ConcurrentLinkedQueue<Runnable> mainTasks = new ConcurrentLinkedQueue<Runnable>();
    /** Newer copies found on other devices, waiting for a moment to ask. */
    private final ConcurrentLinkedQueue<Newer> newer = new ConcurrentLinkedQueue<Newer>();
    /** Already asked this session (device | folder | last played), so a "no" sticks. */
    private final Set<String> asked = java.util.Collections.synchronizedSet(new HashSet<String>());
    /** A world is arriving here right now (not to be opened meanwhile). */
    static boolean arriving(String folder) {
        McplusWorldSync.Node n = node();
        return n != null && n.arriving.contains(folder);
    }
    private boolean asking;

    private McplusSyncUi(Minecraft mc) {
        this.mc = mc;
    }

    static final class Newer {
        final McplusWorldSync.Peer peer;
        final McplusWorldSync.World theirs;

        Newer(McplusWorldSync.Peer peer, McplusWorldSync.World theirs) {
            this.peer = peer;
            this.theirs = theirs;
        }
    }

    /** Every client tick: starts or stops the node with the option, runs queued UI work and asks about newer copies. */
    static void tick(Minecraft mc) {
        if (instance == null) {
            instance = new McplusSyncUi(mc);
            instance.apply();
        }
        instance.tick0();
    }

    static McplusWorldSync.Node node() {
        return McplusWorldSync.get();
    }

    /** Applies the World Sync option now (Misc Settings). */
    static void optionChanged() {
        if (instance != null) {
            instance.apply();
        }
    }

    private void apply() {
        // self-tests other than the sync test stay off the network, so they never show up on a real game
        boolean test = System.getProperty("mcplus.autotest") != null && System.getProperty("mcplus.autotest.sync") == null;
        boolean on = McplusOptions.worldSync && !Boolean.getBoolean("mcplus.nosync") && !test;
        McplusWorldSync.setRunning(on, this, myName());
        if (on && !this.checking) {
            this.checking = true;
            McplusWorldSync.daemon("World Sync check", this::checkLoop);
        }
    }

    private boolean checking;

    /** This device's name: the player's own, else the computer's. */
    static String myName() {
        String n = McplusOptions.deviceName == null ? "" : McplusOptions.deviceName.trim();
        return n.isEmpty() ? McplusWorldSync.deviceName() : n;
    }

    /** A new name: restart the node so others see it. */
    static void renamed() {
        if (instance != null && McplusWorldSync.get() != null) {
            McplusWorldSync.setRunning(false, null, null);
            instance.apply();
        }
    }

    private void tick0() {
        Runnable r;
        while ((r = this.mainTasks.poll()) != null) {
            r.run();
        }
        GuiScreen s = this.mc.currentScreen;
        if (!this.asking && this.mc.theWorld == null && (s instanceof GuiMainMenu || s instanceof GuiSelectWorld) && !this.newer.isEmpty()) {
            Newer n = this.newer.poll();
            if (n != null && node() != null) {
                this.askNewer(n, s);
            }
        }
    }

    void main(Runnable r) {
        this.mainTasks.add(r);
    }

    // ---- automatic check

    private void checkLoop() {
        while (true) {
            try {
                Thread.sleep(10000L);
                McplusWorldSync.Node n = node();
                if (n == null || n.peers.isEmpty()) {
                    continue; // nobody to compare with
                }
                List<McplusWorldSync.World> mine = McplusWorldSync.listWorlds(this.saves(), this);
                for (McplusWorldSync.Peer p : n.peers()) {
                    try {
                        List<McplusWorldSync.World> theirs = n.list(p);
                        for (McplusWorldSync.World t : McplusWorldSync.newerThere(mine, theirs)) {
                            String key = p.name + "|" + t.folder + "|" + t.lastPlayed;
                            if (this.asked.add(key)) {
                                this.newer.add(new Newer(p, t));
                            }
                        }
                    } catch (Exception ignored) {
                        // the other device went away or is busy: try again next time
                    }
                }
            } catch (InterruptedException e) {
                return;
            } catch (Exception e) {
                // keep checking
            }
        }
    }

    /** Self-test: a newer copy the background check found (or null), and asking about it now. */
    Newer takeNewerForTest() {
        return this.newer.poll();
    }

    void askNewerForTest(Newer n) {
        this.askNewer(n, null);
    }

    private void askNewer(Newer n, GuiScreen back) {
        // still newer? (it may have been fetched by hand meanwhile)
        McplusWorldSync.World mine = McplusWorldSync.readWorld(new File(this.saves(), n.theirs.folder));
        if (mine == null || mine.seed != n.theirs.seed || n.theirs.lastPlayed <= mine.lastPlayed + 5000L) {
            return;
        }
        this.asking = true;
        String[] lines = {
            n.peer.name + " has a newer copy of \"" + n.theirs.name + "\".",
            "",
            "There: played " + McplusWorldSync.whenText(n.theirs.lastPlayed) + ".",
            "Here: played " + McplusWorldSync.whenText(mine.lastPlayed) + ".",
            "",
            "Get it? Your copy here is moved to the backups folder first."};
        this.mc.displayGuiScreen(new GuiMcplusSyncAsk(back, "World Sync", lines, "Get It", "Not Now", yes -> {
            this.asking = false;
            if (yes) {
                this.pull(n.peer, n.theirs, back);
            }
        }));
    }

    // ---- starting transfers from the game

    /** Gets a world from a device, showing progress, then back to `back`. */
    void pull(McplusWorldSync.Peer p, McplusWorldSync.World w, GuiScreen back) {
        McplusWorldSync.Node n = node();
        if (n == null) {
            return;
        }
        McplusWorldSync.Transfer t = new McplusWorldSync.Transfer(w.name, p.name, true);
        t.total = w.size;
        this.mc.displayGuiScreen(new GuiMcplusSyncProgress(back, t));
        McplusWorldSync.daemon("World Sync get", () -> n.pull(p, w.folder, t));
    }

    /** Sends a world here to a device, showing progress, then back to `back`. */
    void push(McplusWorldSync.Peer p, String folder, String name, GuiScreen back) {
        McplusWorldSync.Node n = node();
        if (n == null) {
            return;
        }
        McplusWorldSync.Transfer t = new McplusWorldSync.Transfer(name, p.name, false);
        this.mc.displayGuiScreen(new GuiMcplusSyncProgress(back, t));
        McplusWorldSync.daemon("World Sync send", () -> n.push(p, folder, t));
    }

    static McplusSyncUi get() {
        return instance;
    }

    // ---- Host

    @Override
    public File saves() {
        return new File(this.mc.mcDataDir, "saves");
    }

    @Override
    public File backups() {
        return new File(this.mc.mcDataDir, "backups");
    }

    @Override
    public boolean isOpen(String folder) {
        IntegratedServer s = this.mc.getIntegratedServer();
        return s != null && folder.equals(s.getFolderName());
    }

    @Override
    public void offered(McplusWorldSync.Offer offer) {
        this.main(() -> {
            GuiScreen back = this.mc.currentScreen;
            List<String> lines = new ArrayList<String>();
            lines.add(offer.device + " wants to send you a world:");
            lines.add("\"" + offer.world.name + "\" (" + McplusWorldSync.sizeText(offer.world.size) + ", played " + McplusWorldSync.whenText(offer.world.lastPlayed) + ").");
            lines.add("");
            if (offer.replaces) {
                McplusWorldSync.World here = McplusWorldSync.readWorld(new File(this.saves(), offer.world.folder));
                lines.add("You have this world too" + (here != null ? " (played " + McplusWorldSync.whenText(here.lastPlayed) + ")" : "") + ".");
                lines.add("Your copy will be moved to the backups folder.");
            } else if (offer.otherWorld) {
                lines.add("A different world here has the same folder name;");
                lines.add("this one will be added next to it.");
            } else {
                lines.add("It will be added to your worlds.");
            }
            this.asking = true;
            this.mc.displayGuiScreen(new GuiMcplusSyncAsk(back, "World Sync", lines.toArray(new String[0]), "Accept", "Decline", yes -> {
                this.asking = false;
                offer.answer(yes);
            }));
        });
    }

    @Override
    public void started(McplusWorldSync.Transfer t) {
        if (!t.incoming) {
            return; // another device fetching a world from here: nothing to show
        }
        this.main(() -> {
            GuiScreen back = this.mc.currentScreen instanceof GuiMcplusSyncAsk ? ((GuiMcplusSyncAsk) this.mc.currentScreen).back : this.mc.currentScreen;
            this.mc.displayGuiScreen(new GuiMcplusSyncProgress(back, t));
        });
    }

    @Override
    public void changed() {
        this.main(() -> {
            GuiScreen s = this.mc.currentScreen;
            if (s instanceof GuiSelectWorld) {
                s.setWorldAndResolution(this.mc, s.width, s.height);
            }
        });
    }

    @Override
    public void beforeMove() {
        // region files of a world played earlier stay open until the next world loads; Windows won't move them
        if (this.mc.getIntegratedServer() == null) {
            RegionFileCache.clearRegionFileReferences();
        }
    }
}
