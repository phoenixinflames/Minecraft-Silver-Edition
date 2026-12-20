package net.minecraft.src;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

/**
 * mcplus: crafting menu in the style of the console editions. Recipes are grouped into categories
 * (LB/RB or the tabs); things of one kind (all shovels, all stairs) share a slot of the strip, Up/Down
 * picks which. You pick what to make (D-pad, left stick or click) and press A (or click the result, or
 * Enter) to make one: the ingredients are taken from your inventory. Things you lack ingredients for
 * are dimmed and the missing ingredients are red.
 *
 * It crafts with normal inventory clicks (fill the grid, shift-click the result), so it works on any
 * server. With X it uses the 2x2 grid; on a crafting table (with a controller in use, or always if
 * set) the 3x3 grid.
 */
public class GuiMcplusCrafting extends GuiContainer {
    private static final String[] CATEGORY_NAMES = {"Structures", "Tools", "Food", "Armour", "Mechanisms", "Transport", "Decoration"};
    private static final String[] CATEGORY_ICONS = {"structures", "tools", "food", "armour", "mechanisms", "transport", "decoration"};
    private static final ResourceLocation[] ICONS = new ResourceLocation[CATEGORY_ICONS.length];
    private static final int CATS = CATEGORY_NAMES.length;
    /** Per category, the groups (one strip slot each: all shovels, all stairs...) with their variants. */
    private static List<List<Entry>>[] all;
    private static final int[] selected = new int[CATS];
    private static final Map<String, Integer> variantSel = new HashMap<String, Integer>();
    private static int category;

    static {
        for (int i = 0; i < ICONS.length; i++) {
            ICONS[i] = new ResourceLocation("textures/mcplus/crafting/" + CATEGORY_ICONS[i] + ".png");
        }
    }

    private final EntityPlayer player;
    private final boolean table;
    private final List<List<Entry>> shown = new ArrayList<List<Entry>>();
    private int px;
    private int py;
    static final int W = 296;
    private static final int H = 218;
    private static final int STRIP = 14;
    private static final int STRIP_Y = 66; // the pop-up above the chosen item stays clear of the tabs
    private static final int LOW_Y = 118;
    /** Over things you can't make yet: faded into the slot, like the console editions. */
    private static final int GREYED = 0xA08B8B8B;
    private long nextCraft;
    /** What is holding craft down for repeats: 0 nothing, 1 the pad's A, 2 Enter/Space, 3 the left mouse button. */
    private int holdBy;
    private long holdStart;

    /** One craftable thing. */
    static final class Entry {
        final ItemStack out;
        /** 3x3 (or w x h) layout for shaped recipes; for shapeless just the list. */
        final ItemStack[] items;
        final int w;
        final int h;
        final boolean shapeless;
        final int cat;
        final String group;
        /** Order of the group in its tab, and of this inside its group. */
        final int groupRank;
        final int rank;

        Entry(ItemStack out, ItemStack[] items, int w, int h, boolean shapeless) {
            this.out = out;
            this.items = items;
            this.w = w;
            this.h = h;
            this.shapeless = shapeless;
            int[] place = placeOf(out);
            this.cat = place[0];
            this.group = place[1] >= 0 ? LISTING[place[1]][1] : "id" + out.itemID;
            this.groupRank = place[1] >= 0 ? place[1] : 10000 + out.itemID;
            this.rank = place[2];
        }

        boolean fits(boolean table) {
            return table || (this.shapeless ? this.items.length <= 4 : this.w <= 2 && this.h <= 2);
        }
    }

    /**
     * The pad's crafting button / the Crafting Menu key: this menu, or in creative the item list. The key works only with
     * Console Crafting set to Always; the pad button opens the vanilla inventory or item list when console menus are off.
     */
    public static void openFor(Minecraft mc, boolean key) {
        if (key && McplusOptions.consoleCrafting != 1) {
            return;
        }
        EntityPlayer p = mc.thePlayer;
        if (p.mcplusSpectator()) {
            return;
        }
        boolean console = McplusConsoleUi.on();
        mc.displayGuiScreen(mc.playerController.isInCreativeMode()
            ? console ? new GuiMcplusCreative(p) : new GuiContainerCreative(p)
            : console ? new GuiMcplusCrafting(p, false, 0, 0, 0) : new GuiInventory(p));
    }

    public GuiMcplusCrafting(EntityPlayer p, boolean table, int x, int y, int z) {
        super(table ? new ContainerWorkbench(p.inventory, p.worldObj, x, y, z) : p.inventoryContainer);
        this.player = p;
        this.table = table;
        this.xSize = W;
        this.ySize = H;
        this.allowUserInput = false;
    }

    /**
     * Where things go, after Legacy4J's crafting_tab_listing.json (itself after the console editions),
     * cut down to what 1.6.4 has. Each row: tab, group, then members in order: item id, "id:damage",
     * or a kind (@stairs, @slab, @pickaxe, @shovel, @axe, @hoe, @sword, @armour0-3 by slot). Things of
     * one group share a strip slot (Up/Down picks among them); a group of one is a plain slot.
     */
    private static final String[][] LISTING = {
        {"0", "planks", "5"},
        {"0", "stick", "280", "65"},
        {"0", "compact_stone", "155", "98"},
        {"0", "compact", "24", "80", "78", "82", "45", "112"},
        {"0", "utility", "58", "61", "116", "145", "379"},
        {"0", "chest", "54", "146", "130"},
        {"0", "bed", "355"},
        {"0", "barrier", "85", "139", "101", "113"},
        {"0", "gate", "107"},
        {"0", "door", "324", "330", "96"},
        {"0", "stairs", "@stairs"},
        {"0", "slab", "@slab"},
        {"1", "pickaxe", "@pickaxe"},
        {"1", "shovel", "@shovel"},
        {"1", "axe", "@axe"},
        {"1", "hoe", "@hoe"},
        {"1", "misc", "359", "46", "259"},
        {"1", "rod", "346", "398"},
        {"1", "archery", "261", "262"},
        {"1", "sword", "@sword"},
        {"1", "container", "325", "281", "374", "380"},
        {"1", "lighting", "50", "89", "385", "91"},
        {"1", "location", "347", "381", "420", "345", "395"},
        {"2", "golden", "322", "382", "396"},
        {"2", "stew", "282"},
        {"2", "cookie", "357"},
        {"2", "melon", "103"},
        {"2", "seeds", "362", "361"},
        {"2", "pumpkin_pie", "400"},
        {"2", "fermented_spider_eye", "376"},
        {"2", "blaze_powder", "377"},
        {"2", "magma_cream", "378"},
        {"2", "cake", "354"},
        {"2", "sugar", "353"},
        {"2", "bread", "297"},
        {"3", "helmet", "@armour0"},
        {"3", "chestplate", "@armour1"},
        {"3", "leggings", "@armour2"},
        {"3", "boots", "@armour3"},
        {"4", "activatable", "123", "25"},
        {"4", "effect", "138"},
        {"4", "emitter", "69", "131"},
        {"4", "redstone_torch", "76"},
        {"4", "repeaters", "356", "404"},
        {"4", "sensor", "151"},
        {"4", "item_transport", "154", "23", "158"},
        {"4", "button", "77", "143"},
        {"4", "pressure_plate", "72", "70", "148", "147"},
        {"4", "piston", "33", "29"},
        {"5", "rail", "66", "27", "28", "157"},
        {"5", "minecart", "328"},
        {"5", "chest_minecart", "342"},
        {"5", "furnace_minecart", "343"},
        {"5", "tnt_minecart", "407"},
        {"5", "hopper_minecart", "408"},
        {"5", "boat", "333"},
        {"6", "glass", "102"},
        {"6", "compact_deco", "170", "41", "42", "57", "133", "22", "152", "173"},
        {"6", "stained_clay", "159"},
        {"6", "wool", "35"},
        {"6", "dye", "351:1", "351:2", "351:3", "351:5", "351:6", "351:7", "351:8", "351:9", "351:10", "351:11", "351:12", "351:13", "351:14", "351:0", "351"},
        {"6", "carpet", "171"},
        {"6", "deco_misc", "390", "84"},
        {"6", "deco_utility", "321", "389", "323"},
        {"6", "library", "339", "340", "386", "47"},
        {"6", "unboxing", "266", "265", "264", "388", "351:4", "331", "263", "296", "351:15", "371"},
    };
    /** "id" or "id:damage" or "@kind" -> {tab, group index, member index}. */
    private static final Map<String, int[]> PLACE = new HashMap<String, int[]>();

    static {
        for (int g = 0; g < LISTING.length; g++) {
            for (int m = 2; m < LISTING[g].length; m++) {
                PLACE.put(LISTING[g][m], new int[] {Integer.parseInt(LISTING[g][0]), g, m});
            }
        }
    }

    /** {tab, group (index into LISTING, or -1), order} for a crafted thing. */
    private static int[] placeOf(ItemStack s) {
        int[] p = PLACE.get(s.itemID + ":" + s.getItemDamage());
        if (p == null) {
            p = PLACE.get(String.valueOf(s.itemID));
        }
        Item it = s.getItem();
        int sub = 0; // order inside a kind: by material
        if (p == null) {
            String kind = null;
            Block b = s.itemID < Block.blocksList.length ? Block.blocksList[s.itemID] : null;
            if (b instanceof BlockStairs) {
                kind = "@stairs";
            } else if (b instanceof BlockHalfSlab) {
                kind = "@slab";
            } else if (it instanceof ItemPickaxe) {
                kind = "@pickaxe";
            } else if (it instanceof ItemSpade) {
                kind = "@shovel";
            } else if (it instanceof ItemAxe) {
                kind = "@axe";
            } else if (it instanceof ItemHoe) {
                kind = "@hoe";
            } else if (it instanceof ItemSword) {
                kind = "@sword";
            } else if (it instanceof ItemArmor) {
                kind = "@armour" + ((ItemArmor) it).armorType;
            }
            p = kind == null ? null : PLACE.get(kind);
            sub = toolOrder(it);
        }
        if (p == null) {
            return new int[] {fallbackTab(it), -1, s.itemID};
        }
        return new int[] {p[0], p[1], p[2] * 1000 + sub * 64 + (s.getItemDamage() & 63)};
    }

    /** Wood, stone, iron, diamond, gold; leather, iron, diamond, gold (like the console editions). */
    private static int toolOrder(Item it) {
        String m = it instanceof ItemTool ? ((ItemTool) it).getToolMaterialName() : it instanceof ItemSword ? ((ItemSword) it).getToolMaterialName()
            : it instanceof ItemHoe ? ((ItemHoe) it).getMaterialName() : null;
        if (m != null) {
            try {
                return EnumToolMaterial.valueOf(m).ordinal();
            } catch (IllegalArgumentException e) {
                return 9;
            }
        }
        if (it instanceof ItemArmor) {
            EnumArmorMaterial a = ((ItemArmor) it).getArmorMaterial();
            return a == EnumArmorMaterial.CLOTH ? 0 : a == EnumArmorMaterial.CHAIN ? 1 : a == EnumArmorMaterial.IRON ? 2 : a == EnumArmorMaterial.DIAMOND ? 3 : 4;
        }
        return 0;
    }

    /** Things the listing doesn't know (other mods' recipes): by creative tab. */
    private static int fallbackTab(Item it) {
        CreativeTabs t = it.getCreativeTab();
        return t == CreativeTabs.tabTools || t == CreativeTabs.tabCombat ? 1 : t == CreativeTabs.tabFood || t == CreativeTabs.tabBrewing ? 2
            : t == CreativeTabs.tabRedstone ? 4 : t == CreativeTabs.tabTransport ? 5 : t == CreativeTabs.tabDecorations ? 6 : 0;
    }

    /** Self-test: every tab's groups and what is in them ("?" = not in the listing). */
    static List<String> describe() {
        List<String> out = new ArrayList<String>();
        List<List<Entry>>[] lists = entries();
        for (int c = 0; c < lists.length; c++) {
            StringBuilder sb = new StringBuilder("crafting tab " + c + ":");
            for (List<Entry> g : lists[c]) {
                sb.append(g.get(0).group.startsWith("id") ? " ?" : " ").append(g.get(0).group).append('[');
                for (Entry e : g) {
                    sb.append(e.out.getDisplayName()).append(e == g.get(g.size() - 1) ? "" : ", ");
                }
                sb.append(']');
            }
            out.add(sb.toString());
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    static List<List<Entry>>[] entries() {
        if (all != null) {
            return all;
        }
        List<List<Entry>>[] lists = new List[CATS];
        List<Map<String, List<Entry>>> byGroup = new ArrayList<Map<String, List<Entry>>>();
        for (int i = 0; i < CATS; i++) {
            lists[i] = new ArrayList<List<Entry>>();
            byGroup.add(new HashMap<String, List<Entry>>());
        }
        Set<Integer> seen = new HashSet<Integer>();
        for (Object o : CraftingManager.getInstance().getRecipeList()) {
            Entry e = null;
            if (o instanceof ShapedRecipes) {
                ShapedRecipes r = (ShapedRecipes) o;
                e = r.getRecipeOutput() == null || r.getRecipeOutput().getItem() == null ? null
                    : new Entry(r.getRecipeOutput(), r.mcplusItems(), r.mcplusWidth(), r.mcplusHeight(), false);
            } else if (o instanceof ShapelessRecipes) {
                ShapelessRecipes r = (ShapelessRecipes) o;
                List l = r.mcplusItems();
                e = r.getRecipeOutput() == null || r.getRecipeOutput().getItem() == null ? null
                    : new Entry(r.getRecipeOutput(), (ItemStack[]) l.toArray(new ItemStack[l.size()]), 0, 0, true);
            }
            if (e == null) {
                continue; // special recipes (dyed armour, fireworks, map copies) need the real grid
            }
            int key = e.out.itemID << 16 | e.out.getItemDamage() & 0xFFFF;
            if (!seen.add(key)) {
                continue;
            }
            List<Entry> g = byGroup.get(e.cat).get(e.group);
            if (g == null) {
                g = new ArrayList<Entry>();
                byGroup.get(e.cat).put(e.group, g);
                lists[e.cat].add(g);
            }
            g.add(e);
        }
        for (List<List<Entry>> l : lists) {
            for (List<Entry> g : l) {
                g.sort((a, b) -> Integer.compare(a.rank, b.rank));
            }
            l.sort((a, b) -> Integer.compare(a.get(0).groupRank, b.get(0).groupRank));
        }
        all = lists;
        return lists;
    }

    @Override
    public void initGui() {
        super.initGui();
        this.px = (this.width - W) / 2;
        this.py = Math.max(2, (this.height - H - 14) / 2);
        this.refresh();
    }

    private void refresh() {
        this.shown.clear();
        for (List<Entry> g : entries()[category]) {
            List<Entry> fit = new ArrayList<Entry>();
            for (Entry e : g) {
                if (e.fits(this.table) && (!craftableOnly || this.canMake(e))) {
                    fit.add(e);
                }
            }
            if (!fit.isEmpty()) {
                this.shown.add(fit);
            }
        }
        selected[category] = Math.max(0, Math.min(selected[category], this.shown.size() - 1));
    }

    private List<Entry> group() {
        return this.shown.isEmpty() ? null : this.shown.get(selected[category]);
    }

    private int variant(List<Entry> g) {
        Integer v = variantSel.get(g.get(0).group);
        return v == null ? 0 : Math.max(0, Math.min(g.size() - 1, v));
    }

    private Entry current() {
        List<Entry> g = this.group();
        return g == null ? null : g.get(this.variant(g));
    }

    private void setCategory(int c) {
        category = (c + CATS) % CATS;
        this.refresh();
        if (McplusUiSound.active()) {
            McplusUiSound.focus(this.mc);
        } else {
            this.mc.sndManager.playSoundFX("random.click", 0.5F, 1.2F);
        }
    }

    private void select(int d) {
        if (this.shown.isEmpty()) {
            return;
        }
        int old = selected[category];
        selected[category] = Math.max(0, Math.min(this.shown.size() - 1, selected[category] + d));
        if (selected[category] != old) {
            McplusUiSound.scroll(this.mc);
        }
    }

    /** Y: only things you can make right now. */
    private static boolean craftableOnly;

    private void toggleCraftable() {
        craftableOnly = !craftableOnly;
        this.refresh();
        McplusUiSound.press(this.mc);
    }

    private void cycleVariant(int d) {
        List<Entry> g = this.group();
        if (g == null || g.size() < 2) {
            return;
        }
        variantSel.put(g.get(0).group, (this.variant(g) + d + g.size()) % g.size());
        if (McplusUiSound.active()) {
            McplusUiSound.scroll(this.mc);
        } else {
            this.mc.sndManager.playSoundFX("random.click", 0.3F, 1.5F);
        }
    }

    // ---- ingredients ----

    private static boolean matches(ItemStack want, ItemStack have) {
        return have != null && want.itemID == have.itemID && (want.getItemDamage() == 32767 || want.getItemDamage() == have.getItemDamage());
    }

    /** Which ingredients are missing (by position in items), counting what's in the inventory. */
    private boolean[] missing(Entry e) {
        ItemStack[] inv = this.player.inventory.mainInventory;
        int[] left = new int[inv.length];
        for (int i = 0; i < inv.length; i++) {
            left[i] = inv[i] == null ? 0 : inv[i].stackSize;
        }
        boolean[] miss = new boolean[e.items.length];
        for (int k = 0; k < e.items.length; k++) {
            ItemStack want = e.items[k];
            if (want == null) {
                continue;
            }
            boolean found = false;
            for (int i = 0; i < inv.length && !found; i++) {
                if (left[i] > 0 && matches(want, inv[i])) {
                    left[i]--;
                    found = true;
                }
            }
            miss[k] = !found;
        }
        return miss;
    }

    private boolean canMake(Entry e) {
        for (boolean m : this.missing(e)) {
            if (m) {
                return false;
            }
        }
        return true;
    }

    // ---- crafting through container clicks ----

    private void click(int slot, int button, int mode) {
        this.mc.playerController.windowClick(this.inventorySlots.windowId, slot, button, mode, this.mc.thePlayer);
    }

    private List<Slot> gridSlots() {
        List<Slot> grid = new ArrayList<Slot>();
        for (Object o : this.inventorySlots.inventorySlots) {
            Slot s = (Slot) o;
            if (s.inventory instanceof InventoryCrafting) {
                grid.add(s);
            }
        }
        grid.sort((a, b) -> a.getSlotIndex() - b.getSlotIndex());
        return grid;
    }

    private Slot resultSlot() {
        for (Object o : this.inventorySlots.inventorySlots) {
            if (o instanceof SlotCrafting) {
                return (Slot) o;
            }
        }
        return null;
    }

    private Slot inventorySlotWith(ItemStack want) {
        for (Object o : this.inventorySlots.inventorySlots) {
            Slot s = (Slot) o;
            if (s.inventory == this.player.inventory && s.getSlotIndex() < 36 && matches(want, s.getStack())) {
                return s;
            }
        }
        return null;
    }

    private void clearGrid() {
        for (Slot s : this.gridSlots()) {
            if (s.getHasStack()) {
                this.click(s.slotNumber, 0, 1); // shift-click back into the inventory
            }
        }
    }

    /** Makes one of the selected thing. */
    boolean craft() {
        Entry e = this.current();
        if (e == null || !this.canMake(e) || this.player.inventory.getItemStack() != null) {
            McplusUiSound.craft(this.mc, false);
            return false;
        }
        this.clearGrid();
        List<Slot> grid = this.gridSlots();
        int gw = grid.size() == 9 ? 3 : 2;
        for (int k = 0; k < e.items.length; k++) {
            ItemStack want = e.items[k];
            if (want == null) {
                continue;
            }
            int gi = e.shapeless ? (gw == 3 ? k : k) : (k / e.w) * gw + k % e.w;
            if (gi >= grid.size()) {
                return false;
            }
            Slot from = this.inventorySlotWith(want);
            if (from == null) {
                this.clearGrid();
                return false;
            }
            this.click(from.slotNumber, 0, 0);               // pick up the stack
            this.click(grid.get(gi).slotNumber, 1, 0);       // put one in the grid
            if (this.player.inventory.getItemStack() != null) {
                this.click(from.slotNumber, 0, 0);           // the rest goes back
            }
        }
        Slot result = this.resultSlot();
        if (result == null || !result.getHasStack()) {
            this.clearGrid();
            return false;
        }
        this.click(result.slotNumber, 0, 1); // shift-click: exactly one set is in the grid, so one craft
        this.clearGrid(); // leftovers such as empty buckets
        if (McplusUiSound.active()) {
            McplusUiSound.craft(this.mc, true);
        } else {
            this.mc.sndManager.playSoundFX("random.pop", 0.4F, 1.4F);
        }
        if (craftableOnly) {
            this.refresh(); // what you can make may have changed
        }
        return true;
    }

    // ---- input ----

    @Override
    boolean mcplusPadButton(int b) {
        switch (b) {
            case McplusController.A:
                this.craftAndHold(1);
                return true;
            case McplusController.B:
            case McplusController.START:
                this.mc.thePlayer.closeScreen();
                return true;
            case McplusController.LB:
                this.setCategory(category - 1);
                return true;
            case McplusController.RB:
                this.setCategory(category + 1);
                return true;
            case McplusController.UP:
                this.cycleVariant(-1);
                return true;
            case McplusController.DOWN:
                this.cycleVariant(1);
                return true;
            case McplusController.LEFT:
                this.select(-1);
                return true;
            case McplusController.RIGHT:
                this.select(1);
                return true;
            case McplusController.Y:
                this.toggleCraftable();
                return true;
            default:
                return true; // X does nothing here
        }
    }

    @Override
    boolean mcplusPadCursor() {
        return false;
    }

    @Override
    protected void keyTyped(char c, int key) {
        if (key == 1 || key == this.mc.gameSettings.keyBindInventory.keyCode || key == this.mc.gameSettings.keyBindCrafting.keyCode) {
            this.mc.thePlayer.closeScreen();
        } else if (key == Keyboard.KEY_LEFT || key == Keyboard.KEY_A) {
            this.select(-1);
        } else if (key == Keyboard.KEY_RIGHT || key == Keyboard.KEY_D) {
            this.select(1);
        } else if (key == Keyboard.KEY_UP || key == Keyboard.KEY_W) {
            this.cycleVariant(-1);
        } else if (key == Keyboard.KEY_DOWN || key == Keyboard.KEY_S) {
            this.cycleVariant(1);
        } else if (key == Keyboard.KEY_Q || key == Keyboard.KEY_PRIOR) {
            this.setCategory(category - 1);
        } else if (key == Keyboard.KEY_E || key == Keyboard.KEY_NEXT || key == Keyboard.KEY_TAB) {
            this.setCategory(category + 1);
        } else if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_SPACE) {
            if (!Keyboard.isRepeatEvent()) {
                this.craftAndHold(2);
            }
        } else if (key == Keyboard.KEY_C) {
            this.toggleCraftable();
        }
    }

    @Override
    public void handleMouseInput() {
        int x = McplusMouse.eventX() * this.width / this.mc.displayWidth;
        int y = this.height - McplusMouse.eventY() * this.height / this.mc.displayHeight - 1;
        if (Mouse.getEventButtonState()) {
            this.mouseClicked(x, y, Mouse.getEventButton());
        }
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) {
            this.select(wheel > 0 ? -1 : 1);
        }
    }

    /** Self-test: GUI position of the middle of the strip's first item. */
    int[] firstItemAt() {
        return new int[] {this.stripX(0) + 10, this.py + STRIP_Y + 10};
    }

    private int stripX(int i) {
        return this.px + (W - STRIP * 20) / 2 + i * 20;
    }

    @Override
    protected void mouseClicked(int x, int y, int button) {
        for (int c = 0; c < CATS; c++) {
            int tx = this.tabX(c);
            if (x >= tx && x < this.tabX(c + 1) && y >= this.py && y < this.py + McplusConsoleUi.TAB_H) {
                this.setCategory(c);
                return;
            }
        }
        List<Entry> g = this.group();
        if (g != null && g.size() > 1) {
            int sx = this.stripX(selected[category] - this.firstVisible());
            int sy = this.py + STRIP_Y;
            if (x >= sx - 3 && x < sx + 23) {
                if (y >= sy - 29 && y < sy - 1) {
                    this.cycleVariant(-1);
                    return;
                }
                if (y >= sy + 21 && y < sy + 49) {
                    this.cycleVariant(1);
                    return;
                }
            }
        }
        int first = this.firstVisible();
        for (int i = 0; i < STRIP && first + i < this.shown.size(); i++) {
            int sx = this.stripX(i);
            if (x >= sx && x < sx + 20 && y >= this.py + STRIP_Y && y < this.py + STRIP_Y + 20) {
                if (selected[category] == first + i) {
                    this.craftAndHold(3);
                } else {
                    selected[category] = first + i;
                }
                return;
            }
        }
        int rx = this.px + 84;
        int ry = this.py + LOW_Y + 34;
        if (x >= rx && x < rx + 26 && y >= ry && y < ry + 26) {
            this.craftAndHold(3);
        }
    }

    @Override
    protected void mouseMovedOrUp(int x, int y, int button) {
    }

    @Override
    protected void mouseClickMove(int x, int y, int button, long time) {
    }

    @Override
    public void updateScreen() {
        super.updateScreen();
        if (craftableOnly && this.mc.thePlayer.ticksExisted % 10 == 0) {
            this.refresh(); // picked something up
        }
    }

    /** Makes one, and keeps making more while the same button stays held (see {@link #repeatCraft}). */
    private void craftAndHold(int by) {
        long now = System.currentTimeMillis();
        this.holdBy = this.craft() ? by : 0;
        this.holdStart = now;
        this.nextCraft = now + 300L;
    }

    /**
     * Held craft: after a 0.3 s pause it repeats, 9 a second at first and faster the longer it's held, up to 40 a
     * second. Checked every frame, so it isn't held back by the 20 ticks a second.
     */
    private void repeatCraft() {
        if (this.holdBy == 0) {
            return;
        }
        boolean down = this.holdBy == 1 ? McplusController.heldNow(McplusController.A)
            : this.holdBy == 2 ? Keyboard.isKeyDown(Keyboard.KEY_RETURN) || Keyboard.isKeyDown(Keyboard.KEY_SPACE)
            : Mouse.isButtonDown(0);
        long now = System.currentTimeMillis();
        if (!down) {
            this.holdBy = 0;
        } else if (now >= this.nextCraft) {
            if (this.craft()) {
                this.nextCraft = now + Math.max(25L, 110L - (now - this.holdStart) / 20L);
            } else {
                this.holdBy = 0; // ran out
            }
        }
    }

    // ---- drawing ----

    private int tabX(int c) {
        return McplusConsoleUi.tabLeft(this.px, W, CATS, c);
    }

    private int firstVisible() {
        int sel = selected[category];
        return Math.max(0, Math.min(sel - STRIP / 2, this.shown.size() - STRIP));
    }

    private void item(ItemStack s, int x, int y, boolean count) {
        if (s == null) {
            return;
        }
        if (s.getItemDamage() == 32767) {
            s = new ItemStack(s.itemID, s.stackSize, 0);
        }
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        RenderHelper.enableGUIStandardItemLighting();
        GL11.glEnable(32826);
        itemRenderer.zLevel = 100.0F;
        itemRenderer.renderItemAndEffectIntoGUI(this.fontRenderer, this.mc.getTextureManager(), s, x, y);
        if (count) {
            itemRenderer.renderItemOverlayIntoGUI(this.fontRenderer, this.mc.getTextureManager(), s, x, y);
        }
        itemRenderer.zLevel = 0.0F;
        RenderHelper.disableStandardItemLighting();
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
    }

    @Override
    public void drawScreen(int mx, int my, float partial) {
        this.repeatCraft();
        this.drawDefaultBackground();
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        Entry cur = this.current();
        McplusConsoleUi.tabs(this.mc, ICONS, category, this.px, this.py, W, H);
        String title = CATEGORY_NAMES[category] + (craftableOnly ? " (craftable)" : "");
        this.fontRenderer.drawString(title, this.px + (W - this.fontRenderer.getStringWidth(title)) / 2, this.py + McplusConsoleUi.TAB_H + 6, 0x404040);
        // the strip: one slot per kind of thing
        int first = this.firstVisible();
        int sy = this.py + STRIP_Y;
        for (int i = 0; i < STRIP; i++) {
            McplusConsoleUi.slot(this.stripX(i), sy, 20, 0xFF8B8B8B);
        }
        for (int i = 0; i < STRIP && first + i < this.shown.size(); i++) {
            List<Entry> g = this.shown.get(first + i);
            Entry e = g.get(this.variant(g));
            int sx = this.stripX(i);
            this.item(e.out, sx + 2, sy + 2, false);
            if (!this.canMake(e)) {
                drawRect(sx + 1, sy + 1, sx + 19, sy + 19, GREYED);
            }
        }
        if (first > 0) {
            this.fontRenderer.drawString("<", this.stripX(0) - 7, sy + 6, 0x404040);
        }
        if (first + STRIP < this.shown.size()) {
            this.fontRenderer.drawString(">", this.stripX(STRIP - 1) + 23, sy + 6, 0x404040);
        }
        // lower left: what it takes
        int ly = this.py + LOW_Y;
        McplusConsoleUi.inset(this.px + 4, ly, 116, H - LOW_Y - 4);
        boolean ok = cur != null && this.canMake(cur);
        if (cur != null) {
            String name = this.fontRenderer.trimStringToWidth(cur.out.getDisplayName(), 110);
            this.fontRenderer.drawString(name, this.px + 61 - this.fontRenderer.getStringWidth(name) / 2, ly + 6, 0x404040);
        }
        int gw = this.table ? 3 : 2;
        int gx = this.px + 10 + (3 - gw) * 9;
        int gy = ly + 20 + (3 - gw) * 9;
        boolean[] miss = cur == null ? new boolean[0] : this.missing(cur);
        ItemStack[] cells = new ItemStack[9];
        boolean[] cellMiss = new boolean[9];
        if (cur != null) {
            for (int k = 0; k < cur.items.length; k++) {
                int gi = cur.shapeless ? k : (k / cur.w) * gw + k % cur.w;
                if (gi < gw * gw) {
                    cells[gi] = cur.items[k];
                    cellMiss[gi] = miss[k];
                }
            }
        }
        for (int i = 0; i < gw * gw; i++) {
            McplusConsoleUi.slot(gx + i % gw * 18, gy + i / gw * 18, 18, cellMiss[i] ? McplusConsoleUi.MISSING : 0xFF8B8B8B);
        }
        for (int i = 0; i < gw * gw; i++) {
            this.item(cells[i], gx + i % gw * 18 + 1, gy + i / gw * 18 + 1, false);
            if (cellMiss[i]) {
                McplusConsoleUi.badge(gx + i % gw * 18 + 1, gy + i / gw * 18 + 1);
            }
        }
        // arrow
        int ax = this.px + 67;
        int ay = ly + 46;
        drawRect(ax, ay - 2, ax + 7, ay + 3, 0xFF8E8E8E);
        for (int r = 0; r < 7; r++) {
            drawRect(ax + 7 + r, ay - 6 + r, ax + 8 + r, ay + 7 - r, 0xFF8E8E8E);
        }
        McplusConsoleUi.slot(this.px + 84, ly + 34, 26, ok || cur == null ? 0xFF8B8B8B : McplusConsoleUi.MISSING);
        if (cur != null) {
            this.item(cur.out, this.px + 89, ly + 39, true);
            if (!ok) {
                McplusConsoleUi.badge(this.px + 85, ly + 35);
            }
        }
        // lower right: inventory
        int ix0 = this.px + 123;
        McplusConsoleUi.inset(ix0, ly, W - 127, H - LOW_Y - 4);
        String invName = I18n.getString("container.inventory");
        this.fontRenderer.drawString(invName, ix0 + (W - 127 - this.fontRenderer.getStringWidth(invName)) / 2, ly + 6, 0x404040);
        int ix = ix0 + (W - 127 - 162) / 2;
        int iy = ly + 18;
        ItemStack[] inv = this.player.inventory.mainInventory;
        for (int i = 0; i < 36; i++) {
            int row = i < 9 ? 3 : (i - 9) / 9;
            McplusConsoleUi.slot(ix + i % 9 * 18, iy + row * 18 + (i < 9 ? 4 : 0), 18, 0xFF8B8B8B);
        }
        for (int i = 0; i < 36; i++) {
            int row = i < 9 ? 3 : (i - 9) / 9;
            this.item(inv[i], ix + i % 9 * 18 + 1, iy + row * 18 + (i < 9 ? 4 : 0) + 1, true);
        }
        // the chosen strip slot: highlighted, with its variants above and below
        List<Entry> g = this.group();
        if (g != null) {
            GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
            int sx = this.stripX(selected[category] - first);
            if (g.size() > 1) {
                int v = this.variant(g);
                // the console editions' pop-up: the kinds above and below, arrows at the ends, kept clear of the name below
                McplusConsoleUi.panel(sx - 3, sy - 29, 26, 78);
                McplusConsoleUi.arrow(sx + 10, sy - 26, -1, 0xFF404040);
                McplusConsoleUi.arrow(sx + 10, sy + 43, 1, 0xFF404040);
                McplusConsoleUi.slot(sx, sy - 21, 20, 0xFF8B8B8B);
                McplusConsoleUi.slot(sx, sy + 21, 20, 0xFF8B8B8B);
                Entry up = g.get((v - 1 + g.size()) % g.size());
                Entry down = g.get((v + 1) % g.size());
                this.item(up.out, sx + 2, sy - 19, false);
                this.item(down.out, sx + 2, sy + 23, false);
                if (!this.canMake(up)) {
                    drawRect(sx + 1, sy - 20, sx + 19, sy - 2, GREYED);
                }
                if (!this.canMake(down)) {
                    drawRect(sx + 1, sy + 22, sx + 19, sy + 40, GREYED);
                }
                GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
            }
            // chosen: a dark frame with a light line inside, like the console editions
            drawRect(sx - 1, sy - 1, sx + 21, sy + 21, 0xFF3A3A3A);
            drawRect(sx, sy, sx + 20, sy + 20, 0xFFBDBDBD);
            drawRect(sx + 1, sy + 1, sx + 19, sy + 19, 0xFF8B8B8B);
            if (cur != null) {
                this.item(cur.out, sx + 2, sy + 2, false);
                if (!ok) {
                    drawRect(sx + 1, sy + 1, sx + 19, sy + 19, GREYED); // greyed like the rest of the row
                }
            }
        }
        // prompts
        int by = this.py + H + 5;
        if (McplusController.inUse()) {
            McplusController.drawPromptsFit(this.mc, this.px + W / 2, by, this.width, this.height, McplusController.A, "Create", McplusController.B, "Exit",
                McplusController.LB, "", McplusController.RB, "Change Group", McplusController.STICK_L, "Select",
                McplusController.Y, craftableOnly ? "Show All" : "Craftable Only");
        } else {
            McplusController.drawPromptsFit(this.mc, this.px + W / 2, by, this.width, this.height, -1, "Enter: craft", -1, "Arrows: select",
                -1, "Q/E: tab", -1, "C: " + (craftableOnly ? "show all" : "craftable only"));
        }
        // tooltip for what the mouse is over
        if (!McplusController.inUse()) {
            for (int i = 0; i < STRIP && first + i < this.shown.size(); i++) {
                int x = this.stripX(i);
                if (mx >= x && mx < x + 20 && my >= sy && my < sy + 20) {
                    List<Entry> h = this.shown.get(first + i);
                    this.drawItemStackTooltip(h.get(this.variant(h)).out, mx, my);
                }
            }
        }
        GL11.glEnable(GL11.GL_DEPTH_TEST);
    }

    @Override
    public void drawDefaultBackground() {
        McplusConsoleUi.background(this);
    }

    @Override
    protected void drawGuiContainerBackgroundLayer(float partial, int mx, int my) {
    }

    /** Self-test access. */
    static void selectFor(GuiMcplusCrafting g, int itemID) {
        for (int c = 0; c < CATS; c++) {
            category = c;
            g.refresh();
            for (int i = 0; i < g.shown.size(); i++) {
                List<Entry> grp = g.shown.get(i);
                for (int v = 0; v < grp.size(); v++) {
                    if (grp.get(v).out.itemID == itemID) {
                        selected[c] = i;
                        variantSel.put(grp.get(0).group, v);
                        return;
                    }
                }
            }
        }
    }
}
