package net.minecraft.src;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import org.lwjgl.input.Mouse;

/**
 * mcplus: World Sync's device screens. Send World (Select World, a world chosen): the other devices, each marked
 * ready (its Receive World screen is open) or not; a click sends the world. Get from a Device (Receive World):
 * the other devices, then one device's worlds, each marked newer / older / the same as the copy here, to get.
 */
public class GuiMcplusSync extends GuiScreen {
    private static final int W = 300;
    private static final int ROW = 22;
    private final GuiScreen parent;
    /** The world chosen in the world list (to send), or null. */
    private final String sendFolder;
    private final String sendName;
    /** The device being looked at, or null for the list of devices. */
    private McplusWorldSync.Peer peer;
    private final List<Item> items = new ArrayList<Item>();
    private int scroll;
    private int rows;
    private int py;
    private int ticks;
    private String shownKey = "";
    private volatile boolean listing;
    private volatile String listError;

    public GuiMcplusSync(GuiScreen parent, String sendFolder, String sendName) {
        this.parent = parent;
        this.sendFolder = sendFolder;
        this.sendName = sendName;
    }

    /** One row: text left, a note right, what a click does (null = not clickable). */
    private static final class Item {
        final String left;
        final String right;
        final int rightColour;
        final Runnable action;

        Item(String left, String right, int rightColour, Runnable action) {
            this.left = left;
            this.right = right;
            this.rightColour = rightColour;
            this.action = action;
        }
    }

    private McplusSyncUi ui() {
        return McplusSyncUi.get();
    }

    /** What the list shows now, so it is rebuilt only when that changes. */
    private String key() {
        McplusWorldSync.Node n = McplusSyncUi.node();
        StringBuilder sb = new StringBuilder(n == null ? "off" : "on");
        if (n != null && this.peer == null) {
            for (McplusWorldSync.Peer p : n.peers()) {
                sb.append('|').append(p.id).append(p.name).append(p.worlds == null ? -1 : p.worlds.size()).append(p.receiving);
            }
        } else if (this.peer != null) {
            List<McplusWorldSync.World> ws = this.peer.worlds;
            if (ws != null) {
                for (McplusWorldSync.World w : ws) {
                    sb.append('|').append(w.folder).append(w.lastPlayed).append(w.open);
                }
            }
            sb.append(this.listing).append(this.listError).append(n != null && n.peers.containsKey(this.peer.id));
        }
        return sb.toString();
    }

    private void build() {
        this.items.clear();
        McplusWorldSync.Node n = McplusSyncUi.node();
        if (n == null) {
            return;
        }
        if (this.peer == null && this.sendFolder != null) {
            // Send World: a click sends the chosen world to a device that is ready to receive
            for (McplusWorldSync.Peer p : n.peers()) {
                this.items.add(new Item(p.name, p.receiving ? "Ready" : "Not Receiving", p.receiving ? 0x60E060 : 0xA0A0A0,
                    p.receiving ? () -> this.ui().push(p, this.sendFolder, this.sendName, this) : null));
            }
            return;
        }
        if (this.peer == null) {
            for (McplusWorldSync.Peer p : n.peers()) {
                List<McplusWorldSync.World> ws = p.worlds;
                this.items.add(new Item(p.name, ws == null ? "" : ws.size() + (ws.size() == 1 ? " World" : " Worlds"), 0xA0A0A0, () -> this.open(p)));
            }
            return;
        }
        McplusWorldSync.Peer p = this.peer;
        List<McplusWorldSync.World> theirs = p.worlds;
        if (theirs == null) {
            return;
        }
        File saves = new File(this.mc.mcDataDir, "saves");
        for (McplusWorldSync.World t : theirs) {
            McplusWorldSync.World mine = McplusWorldSync.readWorld(new File(saves, t.folder));
            String note;
            int colour;
            if (t.open) {
                note = "Being Played";
                colour = 0xA0A0A0;
            } else if (mine == null) {
                note = "Not Here";
                colour = 0xFFFFFF;
            } else if (mine.seed != t.seed) {
                note = "Different World Here";
                colour = 0xA0A0A0;
            } else if (t.lastPlayed > mine.lastPlayed + 5000L) {
                note = "Newer There";
                colour = 0x60E060;
            } else if (mine.lastPlayed > t.lastPlayed + 5000L) {
                note = "Older There";
                colour = 0xE0A040;
            } else {
                note = "Same";
                colour = 0xA0A0A0;
            }
            Runnable get = t.open ? null : () -> this.confirmGet(p, t, mine);
            this.items.add(new Item(t.name, note, colour, get));
        }
    }

    void open(McplusWorldSync.Peer p) {
        this.peer = p;
        this.scroll = 0;
        this.refreshList();
        this.initGui();
    }

    /** Asks the device for its worlds in the background. */
    private void refreshList() {
        McplusWorldSync.Node n = McplusSyncUi.node();
        McplusWorldSync.Peer p = this.peer;
        if (n == null || p == null || this.listing) {
            return;
        }
        this.listing = true;
        McplusWorldSync.daemon("World Sync list", () -> {
            try {
                n.list(p);
                this.listError = null;
            } catch (Exception e) {
                // the real reason: a firewall only explains a failed connection
                this.listError = e instanceof java.io.IOException ? McplusWorldSync.Node.failText(p, (java.io.IOException) e)
                    : "Couldn't list " + p.name + "'s worlds (" + e + ").";
                System.out.println("[mcplus] World Sync list from " + p.name + " failed: " + e);
            } finally {
                this.listing = false;
            }
        });
    }

    private void confirmGet(McplusWorldSync.Peer p, McplusWorldSync.World t, McplusWorldSync.World mine) {
        List<String> lines = new ArrayList<String>();
        lines.add("Get \"" + t.name + "\" from " + p.name + "?");
        lines.add(McplusWorldSync.sizeText(t.size) + ", played there " + McplusWorldSync.whenText(t.lastPlayed) + ".");
        lines.add("");
        if (mine != null && mine.seed == t.seed) {
            lines.add("Your copy here (played " + McplusWorldSync.whenText(mine.lastPlayed) + ") is moved to the backups folder first.");
        } else if (mine != null) {
            lines.add("A different world here has the same folder name; this one is added next to it.");
        } else {
            lines.add("It will be added to your worlds.");
        }
        this.mc.displayGuiScreen(new GuiMcplusSyncAsk(this, "World Sync", lines.toArray(new String[0]), "Get It", "Cancel", yes -> {
            if (yes) {
                this.ui().pull(p, t, this);
            }
        }));
    }

    @Override
    public void initGui() {
        this.buttonList.clear();
        this.build();
        this.shownKey = this.key();
        int maxRows = Math.max(1, (this.height - 120) / ROW);
        this.rows = Math.max(1, Math.min(Math.max(this.items.size(), 3), maxRows));
        this.scroll = Math.max(0, Math.min(this.scroll, this.items.size() - this.rows));
        int ph = this.panelH();
        this.py = Math.max(4, (this.height - ph - 30) / 2);
        int x = (this.width - W) / 2 + 10;
        for (int i = 0; i < this.rows && this.scroll + i < this.items.size(); i++) {
            Item it = this.items.get(this.scroll + i);
            Row r = new Row(i, x, this.py + 30 + i * ROW, W - 20, it);
            r.enabled = it.action != null;
            this.buttonList.add(r);
        }
        if (this.peer == null) {
            this.buttonList.add(new GuiButton(1, this.width / 2 - 154, this.py + ph + 6, 150, 20, "Rename This Device"));
            this.buttonList.add(new GuiButton(200, this.width / 2 + 4, this.py + ph + 6, 150, 20, "Done"));
        } else {
            this.buttonList.add(new GuiButton(200, this.width / 2 - 75, this.py + ph + 6, 150, 20, "Other Devices"));
        }
    }

    private int panelH() {
        return 34 + this.rows * ROW + 26;
    }

    @Override
    public void updateScreen() {
        this.ticks++;
        if (this.peer != null && this.ticks % 100 == 0) {
            this.refreshList(); // every 5 s while looking at a device
        }
        if (this.peer == null && this.sendFolder == null && this.ticks % 60 == 1) {
            // device list: also learn how many worlds each has
            McplusWorldSync.Node n = McplusSyncUi.node();
            if (n != null) {
                for (McplusWorldSync.Peer p : n.peers()) {
                    if (!p.busy && (p.worlds == null || System.currentTimeMillis() - p.listed > 10000L)) {
                        p.busy = true; // a device that doesn't answer is asked again only after this one gives up
                        McplusWorldSync.daemon("World Sync list", () -> {
                            try {
                                n.list(p);
                            } catch (Exception ignored) {
                            } finally {
                                p.busy = false;
                            }
                        });
                    }
                }
            }
        }
        if (this.ticks % 10 == 0 && !this.key().equals(this.shownKey)) {
            this.initGui();
        }
    }

    @Override
    protected void actionPerformed(GuiButton b) {
        if (b instanceof Row) {
            Runnable r = ((Row) b).item.action;
            if (r != null) {
                r.run();
            }
        } else if (b.id == 200) {
            this.goBack();
        } else if (b.id == 1) {
            this.mc.displayGuiScreen(new GuiMcplusSyncRename(this));
        }
    }

    private void goBack() {
        if (this.peer != null) {
            this.peer = null;
            this.scroll = 0;
            this.initGui();
        } else {
            this.mc.displayGuiScreen(this.parent);
        }
    }

    @Override
    protected void keyTyped(char c, int key) {
        if (key == 1) {
            this.goBack();
        }
    }

    @Override
    void mcplusScroll(int notches) {
        int s = Math.max(0, Math.min(this.items.size() - this.rows, this.scroll - Integer.signum(notches)));
        if (s != this.scroll) {
            this.scroll = s;
            this.initGui();
        }
    }

    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        int w = Mouse.getEventDWheel();
        if (w != 0) {
            this.mcplusScroll(w);
        }
    }

    @Override
    public void drawScreen(int mx, int my, float partial) {
        McplusConsoleUi.background(this);
        int px = (this.width - W) / 2;
        int ph = this.panelH();
        McplusConsoleUi.panel(px, this.py, W, ph);
        McplusWorldSync.Node n = McplusSyncUi.node();
        String title = this.peer != null ? this.peer.name : this.sendFolder != null ? "Send \"" + this.sendName + "\"" : "Get from a Device";
        McplusConsoleUi.centred(this.fontRenderer, title, px, W, this.py + 10, McplusConsoleUi.TEXT);
        String empty = null;
        if (n == null) {
            empty = "World Sync is off (Options > Misc Settings).";
        } else if (this.peer == null && this.items.isEmpty()) {
            empty = "Looking for other devices...";
        } else if (this.peer != null && this.peer.worlds == null) {
            empty = this.listError != null ? this.listError : "Asking for its worlds...";
        } else if (this.peer != null && this.items.isEmpty()) {
            empty = "No worlds there.";
        }
        if (empty != null) {
            McplusConsoleUi.centred(this.fontRenderer, empty, px, W, this.py + 40, McplusConsoleUi.TEXT);
        }
        // a line under the list saying what this is
        String hint = n == null ? "" : this.sendFolder != null ? "On the other device, open Receive World."
            : this.peer == null ? "Open Minecraft SE on your other device too." : "Choose a world to get it.";
        McplusConsoleUi.centred(this.fontRenderer, hint, px, W, this.py + ph - 16, 0x606060);
        if (n != null && this.peer == null) {
            String me = "This device: " + n.name;
            this.drawCenteredString(this.fontRenderer, me, this.width / 2, this.py - 12, 0xA0A0A0);
        }
        super.drawScreen(mx, my, partial);
        if (this.scroll > 0) {
            McplusConsoleUi.arrow(px + W / 2, this.py + 22, -1, McplusConsoleUi.ARROW);
        }
        if (this.scroll + this.rows < this.items.size()) {
            McplusConsoleUi.arrow(px + W / 2, this.py + 34 + this.rows * ROW - 1, 1, McplusConsoleUi.ARROW);
        }
    }

    /** A dark row like the Players menu's, with a note on the right. */
    private static final class Row extends GuiButton {
        final Item item;

        Row(int id, int x, int y, int w, Item item) {
            super(id, x, y, w, ROW - 2, item.left);
            this.item = item;
        }

        @Override
        public void drawButton(Minecraft mc, int mx, int my) {
            if (!this.drawButton) {
                return;
            }
            boolean over = McplusConsoleUi.row(this, mx, my) && this.enabled;
            int rw = mc.fontRenderer.getStringWidth(this.item.right);
            String left = mc.fontRenderer.trimStringToWidth(this.item.left, this.width - rw - 24);
            mc.fontRenderer.drawStringWithShadow(left, this.xPosition + 8, this.yPosition + 6, !this.enabled ? 0xA0A0A0 : over ? McplusConsoleUi.NAME_LIT : 0xFFFFFF);
            mc.fontRenderer.drawStringWithShadow(this.item.right, this.xPosition + this.width - rw - 8, this.yPosition + 6, this.item.rightColour);
        }
    }
}
