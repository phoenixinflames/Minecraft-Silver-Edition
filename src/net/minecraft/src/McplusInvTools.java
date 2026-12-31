package net.minecraft.src;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.lwjgl.input.Keyboard;

/**
 * mcplus inventory tools for container screens:
 *  - slot-sized buttons beside each storage area, on its slot rows: Sort, Fill stacks, Move matching, Move all
 *  - Mouse-Tweaks-style controls: shift + drag quick-moves every slot you pass over;
 *    the scroll wheel over an item moves one item at a time between inventories.
 * Everything is done with normal slot clicks, so it works on any server and
 * cannot dupe or lose items.
 */
public final class McplusInvTools {
    /** Buttons are slot-sized and sit on the slot rows. */
    private static final int SIZE = 18;
    private static final ResourceLocation BUTTON_TEX = new ResourceLocation("textures/mcplus/sort_button.png");


    private static final int SORT = 0, FILL = 1, MATCH = 2, ALL = 3;
    private static final String[] LETTERS = {"S", "F", "M", "A"};
    private static final String[] NAMES_UP = {"Sort", "Fill existing stacks above", "Move matching items up", "Move all items up"};
    private static final String[] NAMES_DOWN = {"Sort", "Fill existing stacks below", "Move matching items down", "Move all items down"};

    /** One button: which section it acts on and what it does. */
    private static final class Btn {
        final int x, y, action;
        final boolean container; // acts on the container section (moves go down to the player)

        Btn(int x, int y, int action, boolean container) {
            this.x = x;
            this.y = y;
            this.action = action;
            this.container = container;
        }
    }

    private static final Set<Slot> dragged = new HashSet<Slot>();
    private static boolean swallow;
    /** The hand was empty when the current mouse button went down. */
    private static boolean pressedEmpty;
    /** Right button held: drop one item into each slot entered. */
    private static boolean rightDrag;
    private static Slot lastEntered;

    /** The mouse release after a button click must not reach vanilla (it would drop the held item). */
    static boolean swallowRelease(int button) {
        if (button < 0 || !swallow) {
            return false;
        }
        swallow = false;
        return true;
    }

    private McplusInvTools() {}

    static boolean enabledFor(GuiContainer gui) {
        return !(gui instanceof GuiContainerCreative) && !(gui instanceof GuiMcplusCreative);
    }

    static boolean isStorage(Container c) {
        return c instanceof ContainerChest || c instanceof ContainerDispenser || c instanceof ContainerHopper
            || c instanceof ContainerHorseInventory;
    }

    private static boolean isOutput(Slot s) {
        return s instanceof SlotCrafting || s instanceof SlotFurnace || s instanceof SlotMerchantResult;
    }

    /** Player main inventory (not hotbar, not armour). */
    static List<Slot> playerMain(Container c, EntityPlayer p) {
        List<Slot> r = new ArrayList<Slot>();
        for (Object o : c.inventorySlots) {
            Slot s = (Slot) o;
            if (s.inventory == p.inventory && s.getSlotIndex() >= 9 && s.getSlotIndex() < 36) {
                r.add(s);
            }
        }
        return r;
    }

    static List<Slot> playerHotbar(Container c, EntityPlayer p) {
        List<Slot> r = new ArrayList<Slot>();
        for (Object o : c.inventorySlots) {
            Slot s = (Slot) o;
            if (s.inventory == p.inventory && s.getSlotIndex() < 9) {
                r.add(s);
            }
        }
        return r;
    }

    static List<Slot> storage(Container c, EntityPlayer p) {
        List<Slot> r = new ArrayList<Slot>();
        if (!isStorage(c)) {
            return r;
        }
        for (Object o : c.inventorySlots) {
            Slot s = (Slot) o;
            if (s.inventory != p.inventory && !isOutput(s) && !(c instanceof ContainerHorseInventory && s.slotNumber < 2)) {
                r.add(s);
            }
        }
        return r;
    }

    private static List<Btn> buttons(GuiContainer gui) {
        List<Btn> list = new ArrayList<Btn>();
        if (!McplusOptions.invSorting || !enabledFor(gui)) {
            return list;
        }
        Container c = gui.inventorySlots;
        EntityPlayer p = gui.mc.thePlayer;
        List<Slot> store = storage(c, p);
        List<Slot> main = playerMain(c, p);
        int x = gui.guiLeft + gui.xSize + 2;
        if (!store.isEmpty()) {
            place(list, gui, x, rows(store), ALL, true);
        }
        if (main.size() > 1) {
            List<Integer> r = rows(main);
            r.addAll(rows(playerHotbar(c, p)));
            place(list, gui, x, r, store.isEmpty() ? SORT : ALL, false);
        }
        return list;
    }

    /** One button per slot row; with fewer rows than buttons they make a neat block (2x2 beside a chest). */
    private static void place(List<Btn> list, GuiContainer gui, int x, List<Integer> rows, int last, boolean container) {
        int n = last - SORT + 1;
        int cols = (n + rows.size() - 1) / rows.size();
        int perCol = (n + cols - 1) / cols;
        for (int a = SORT; a <= last; a++) {
            int i = a - SORT;
            int y = rows.get(i % perCol);
            list.add(new Btn(x + i / perCol * SIZE, gui.guiTop + y - 1, a, container));
        }
    }

    /** The y of each slot row, top to bottom. */
    private static List<Integer> rows(List<Slot> slots) {
        java.util.TreeSet<Integer> ys = new java.util.TreeSet<Integer>();
        for (Slot s : slots) {
            ys.add(s.yDisplayPosition);
        }
        return new ArrayList<Integer>(ys);
    }

    /** The buttons as controller D-pad targets. */
    static void navTargets(GuiContainer gui, List<int[]> targets) {
        for (Btn b : buttons(gui)) {
            targets.add(new int[] {b.x + SIZE / 2, b.y + SIZE / 2, b.x, b.y, SIZE, SIZE});
        }
    }

    /** The pointer is over one of the side buttons (Sort, Fill...). */
    static boolean overButton(GuiContainer gui, int mx, int my) {
        return at(buttons(gui), mx, my) != null;
    }

    private static Btn at(List<Btn> list, int mx, int my) {
        for (Btn b : list) {
            if (mx >= b.x && mx < b.x + SIZE && my >= b.y && my < b.y + SIZE) {
                return b;
            }
        }
        return null;
    }

    /** Draws the buttons, under the slots' items, the held item and tooltips. Called after the GuiScreen buttons. */
    static void drawButtons(GuiContainer gui, int mx, int my) {
        List<Btn> list = buttons(gui);
        if (list.isEmpty()) {
            return;
        }
        org.lwjgl.opengl.GL11.glDisable(org.lwjgl.opengl.GL11.GL_LIGHTING);
        org.lwjgl.opengl.GL11.glDisable(org.lwjgl.opengl.GL11.GL_DEPTH_TEST);
        Btn hover = at(list, mx, my);
        for (Btn b : list) {
            boolean h = b == hover;
            int ink = h ? 0xFFFFFFA0 : 0xFFE0E0E0;
            // button picture (textures/mcplus/sort_button.png: normal on top, hovered below, outline included)
            gui.mc.getTextureManager().bindTexture(BUTTON_TEX);
            org.lwjgl.opengl.GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
            double v0 = h ? 0.5 : 0.0;
            Tessellator t = Tessellator.instance;
            t.startDrawingQuads();
            t.addVertexWithUV(b.x - 1, b.y + SIZE + 1, 0.0, 0.0, v0 + 0.5);
            t.addVertexWithUV(b.x + SIZE + 1, b.y + SIZE + 1, 0.0, 1.0, v0 + 0.5);
            t.addVertexWithUV(b.x + SIZE + 1, b.y - 1, 0.0, 1.0, v0);
            t.addVertexWithUV(b.x - 1, b.y - 1, 0.0, 0.0, v0);
            t.draw();
            // a letter per button (the tooltip says what it does and which way)
            String letter = LETTERS[b.action];
            gui.fontRenderer.drawStringWithShadow(letter, b.x + (SIZE - gui.fontRenderer.getStringWidth(letter)) / 2, b.y + (SIZE - 8) / 2, ink); // letter + shadow centred
        }
        org.lwjgl.opengl.GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }

    /** Draws the hovered button's tooltip, on top of everything. Called at the end of GuiContainer.drawScreen. */
    static void draw(GuiContainer gui, int mx, int my) {
        List<Btn> list = buttons(gui);
        Btn hover = list.isEmpty() || gui.mc.thePlayer.inventory.getItemStack() != null ? null : at(list, mx, my);
        if (hover != null) {
            org.lwjgl.opengl.GL11.glDisable(org.lwjgl.opengl.GL11.GL_LIGHTING);
            org.lwjgl.opengl.GL11.glDisable(org.lwjgl.opengl.GL11.GL_DEPTH_TEST);
            String name = (hover.container ? NAMES_DOWN : NAMES_UP)[hover.action];
            List<String> lines = new ArrayList<String>();
            lines.add(name);
            if (hover.action == SORT) {
                lines.add("§7Shortcut: " + GameSettings.getKeyDisplayString(gui.mc.gameSettings.keyBindSortInventory.keyCode));
            }
            McplusGui.drawTooltip(gui, gui.fontRenderer, lines, mx, my, gui.width, gui.height);
            org.lwjgl.opengl.GL11.glEnable(org.lwjgl.opengl.GL11.GL_DEPTH_TEST);
        }
    }

    /** Returns true if a button was clicked (the click is then consumed). */
    static boolean mouseClicked(GuiContainer gui, int mx, int my, int button, Slot slot) {
        dragged.clear();
        rightDrag = false;
        Btn b = at(buttons(gui), mx, my);
        if (b == null) {
            return tweakClick(gui, slot, button);
        }
        swallow = true;
        if (button != 0) {
            return true;
        }
        gui.mc.sndManager.playSoundFX("random.click", 1.0F, 1.0F);
        EntityPlayer p = gui.mc.thePlayer;
        if (p.inventory.getItemStack() != null) {
            return true; // only with an empty cursor
        }
        Container c = gui.inventorySlots;
        List<Slot> store = storage(c, p);
        List<Slot> main = playerMain(c, p);
        List<Slot> from = b.container ? store : main;
        List<Slot> to = b.container ? new ArrayList<Slot>(main) : store;
        if (b.container) {
            to.addAll(playerHotbar(c, p));
        }
        switch (b.action) {
            case SORT:
                McplusInventorySorter.sort(from, p.inventory, clicker(gui));
                break;
            case FILL:
                fillStacks(gui, from, to);
                break;
            case MATCH:
                for (Slot s : from) {
                    if (s.getHasStack() && containsType(to, s.getStack())) {
                        click(gui, s, 0, 1);
                    }
                }
                break;
            case ALL:
                for (Slot s : from) {
                    if (s.getHasStack()) {
                        click(gui, s, 0, 1);
                    }
                }
                break;
            default:
                break;
        }
        return true;
    }

    /**
     * Quick Loot: shift-clicks every filled slot of the open block or vehicle (chest, furnace, brewing stand, dispenser,
     * hopper, horse...) into the player's inventory, the same clicks a player would make, so it works on any server and
     * a furnace's output still gives its experience. Not in crafting grids, anvils or villager trades (a shift-click on
     * their output would craft, repair or trade), nor on a horse's saddle and armour. False when there was nothing to
     * take.
     */
    static boolean quickLoot(GuiContainer gui) {
        Container c = gui.inventorySlots;
        EntityPlayer p = gui.mc.thePlayer;
        if (!enabledFor(gui) || p.inventory.getItemStack() != null || c instanceof ContainerPlayer || c instanceof ContainerWorkbench
            || c instanceof ContainerRepair || c instanceof ContainerMerchant) {
            return false;
        }
        boolean any = false;
        for (Object o : new ArrayList<Object>(c.inventorySlots)) {
            Slot s = (Slot) o;
            if (s.inventory != p.inventory && s.getHasStack() && !(c instanceof ContainerHorseInventory && s.slotNumber < 2)) {
                click(gui, s, 0, 1);
                any = true;
            }
        }
        if (any) {
            gui.mc.sndManager.playSoundFX("random.pop", 0.3F, 1.2F);
        }
        return any;
    }

    private static McplusInventorySorter.Clicker clicker(final GuiContainer gui) {
        return new McplusInventorySorter.Clicker() {
            @Override
            public void click(int slotNumber) {
                gui.mc.playerController.windowClick(gui.inventorySlots.windowId, slotNumber, 0, 0, gui.mc.thePlayer);
            }
        };
    }

    private static void click(GuiContainer gui, Slot s, int button, int mode) {
        gui.handleMouseClick(s, s.slotNumber, button, mode); // the screen's own handling (Creative sends its own packets)
    }

    private static boolean containsType(List<Slot> slots, ItemStack st) {
        for (Slot s : slots) {
            if (McplusInventorySorter.canMerge(s.getStack(), st) || sameType(s.getStack(), st)) {
                return true;
            }
        }
        return false;
    }

    private static boolean sameType(ItemStack a, ItemStack b) {
        return a != null && b != null && a.itemID == b.itemID && (!a.getHasSubtypes() || a.getItemDamage() == b.getItemDamage());
    }

    private static int limit(Slot s, ItemStack st) {
        return Math.min(st.getMaxStackSize(), s.getSlotStackLimit());
    }

    /** Tops up partial stacks in `to` with matching items from `from`. */
    private static void fillStacks(GuiContainer gui, List<Slot> from, List<Slot> to) {
        InventoryPlayer inv = gui.mc.thePlayer.inventory;
        for (Slot t : to) {
            for (Slot f : from) {
                ItemStack ts = t.getStack();
                if (ts == null || ts.stackSize >= limit(t, ts)) {
                    break;
                }
                if (McplusInventorySorter.canMerge(ts, f.getStack())) {
                    click(gui, f, 0, 0);
                    click(gui, t, 0, 0);
                    if (inv.getItemStack() != null) {
                        click(gui, f, 0, 0);
                    }
                    if (inv.getItemStack() != null) {
                        return; // something unexpected: stop safely
                    }
                }
            }
        }
    }

    /** Creative screens only allow tweaks on the player's own slots (not the item list or the bin). */
    private static boolean usable(GuiContainer gui, Slot s) {
        return s != null && (!(gui instanceof GuiContainerCreative) && !(gui instanceof GuiMcplusCreative) || s.inventory == gui.mc.thePlayer.inventory);
    }

    /** Shift-click in Creative item tabs deletes hotbar items, so shift tweaks only run on the Inventory tab there. */
    private static boolean shiftTweaksOk(GuiContainer gui) {
        return !(gui instanceof GuiMcplusCreative) && (!(gui instanceof GuiContainerCreative) || GuiContainerCreative.mcplusInventoryTab());
    }

    private static boolean shiftDown() {
        return Keyboard.isKeyDown(Keyboard.KEY_LSHIFT) || Keyboard.isKeyDown(Keyboard.KEY_RSHIFT);
    }

    private static Slot lastClickSlot;
    private static long lastClickTime;
    private static int lastClickButton = -1;

    /**
     * Presses that behave like modern Minecraft with Mouse Tweaks (returns true when handled here):
     * - double-click: collects that item into the held stack straight away (vanilla waited for the
     *   release and gave up if the mouse moved a pixel);
     * - right-click holding an item: drops one, and dragging on keeps dropping one per slot.
     */
    private static boolean tweakClick(GuiContainer gui, Slot slot, int button) {
        long now = Minecraft.getSystemTime();
        boolean dbl = slot != null && slot == lastClickSlot && button == lastClickButton && now - lastClickTime < 300L;
        lastClickSlot = slot;
        lastClickButton = button;
        lastClickTime = now;
        EntityPlayer p = gui.mc.thePlayer;
        ItemStack held = p.inventory.getItemStack();
        if (!usable(gui, slot) || isOutput(slot) || held == null) {
            return false;
        }
        if (button == 0 && dbl && !shiftDown() && !slot.getHasStack() && shiftTweaksOk(gui)) {
            click(gui, slot, 0, 6);
            lastClickTime = 0L;
            swallow = true;
            return true;
        }
        if (button == 1) {
            click(gui, slot, 1, 0); // same as vanilla's right click, but done now so dragging can continue
            dragged.add(slot);
            lastEntered = slot;
            rightDrag = true;
            swallow = true;
            return true;
        }
        return false;
    }

    /**
     * Mouse Tweaks style dragging (button held, mouse moving over slots). Returns true if handled.
     * - Shift + left drag, empty hand: quick-move every slot passed over.
     * - Shift + left drag holding an item: quick-move every slot with that item.
     * - Left click a stack, keep holding and drag: collect that item from the slots passed over.
     * - Right button held with an item: one item into each slot entered (entering a slot again adds another).
     * Left-dragging a stack that was already held is vanilla's even split, unchanged.
     */
    static boolean mouseDragged(GuiContainer gui, Slot slot, int button) {
        EntityPlayer p = gui.mc.thePlayer;
        ItemStack held = p.inventory.getItemStack();
        if (button == 1 && rightDrag) {
            if (held != null && slot != null && slot != lastEntered && usable(gui, slot) && !isOutput(slot)) {
                ItemStack st = slot.getStack();
                if (st == null ? slot.isItemValid(held) : McplusInventorySorter.canMerge(st, held) && st.stackSize < limit(slot, st)) {
                    click(gui, slot, 1, 0);
                }
            }
            lastEntered = slot; // null between slots, so going back into a slot counts again
            return true;
        }
        boolean fresh = slot != null && !dragged.contains(slot);
        if (button == 0 && shiftDown() && shiftTweaksOk(gui)) {
            if (fresh) {
                dragged.add(slot);
                ItemStack st = slot.getStack();
                if (held != null) {
                    gui.mcplusCancelVanillaDrag();
                }
                if (usable(gui, slot) && st != null && slot.canTakeStack(p) && (held == null || sameType(st, held))) {
                    click(gui, slot, 0, 1);
                }
            }
            return true;
        }
        if (button != 0 || !pressedEmpty || held == null) {
            return false; // vanilla
        }
        if (fresh) {
            dragged.add(slot);
            ItemStack st = slot.getStack();
            if (usable(gui, slot) && st != null && McplusInventorySorter.canMerge(st, held) && !isOutput(slot) && slot.canTakeStack(p)
                && held.stackSize + st.stackSize <= limit(slot, st)) {
                click(gui, slot, 0, 0); // drop the held stack onto it (they merge)
                click(gui, slot, 0, 0); // pick the merged stack back up
            }
        }
        return true;
    }

    /** A mouse button went down over `slot` and vanilla is about to handle it. */
    static void dragStarted(GuiContainer gui, Slot slot, int button) {
        dragged.clear();
        pressedEmpty = gui.mc.thePlayer.inventory.getItemStack() == null;
        rightDrag = button == 1 && pressedEmpty && usable(gui, slot); // right-click picks up half: then drag drops one each
        lastEntered = slot;
        if (slot != null) {
            dragged.add(slot);
        }
    }

    /** Where items scrolled from `slot` go to, and come from. */
    private static List<Slot> otherSide(GuiContainer gui, Slot slot) {
        Container c = gui.inventorySlots;
        EntityPlayer p = gui.mc.thePlayer;
        List<Slot> store = storage(c, p);
        if (!store.isEmpty()) {
            if (store.contains(slot)) {
                List<Slot> r = new ArrayList<Slot>(playerHotbar(c, p));
                r.addAll(playerMain(c, p));
                return r;
            }
            return slot.inventory == p.inventory ? store : new ArrayList<Slot>();
        }
        if (slot.inventory != p.inventory) {
            return new ArrayList<Slot>();
        }
        return slot.getSlotIndex() < 9 ? playerMain(c, p) : playerHotbar(c, p);
    }

    /** Scroll wheel over a slot: down pushes one item to the other side, up pulls one in. */
    static boolean wheel(GuiContainer gui, Slot slot, int dir) {
        if (!usable(gui, slot) || !shiftTweaksOk(gui) || isOutput(slot) || gui.mc.thePlayer.inventory.getItemStack() != null) {
            return false;
        }
        ItemStack st = slot.getStack();
        if (st == null) {
            return false;
        }
        List<Slot> other = otherSide(gui, slot);
        if (other.isEmpty()) {
            return false;
        }
        if (dir < 0) {
            Slot target = null;
            for (Slot s : other) {
                ItemStack os = s.getStack();
                if (os != null && McplusInventorySorter.canMerge(os, st) && os.stackSize < limit(s, os)) {
                    target = s;
                    break;
                }
            }
            if (target == null) {
                for (Slot s : other) {
                    if (!s.getHasStack() && s.isItemValid(st)) {
                        target = s;
                        break;
                    }
                }
            }
            if (target != null && slot.canTakeStack(gui.mc.thePlayer)) {
                moveOne(gui, slot, target);
            }
        } else {
            if (st.stackSize >= limit(slot, st)) {
                return true;
            }
            for (Slot s : other) {
                if (s != slot && McplusInventorySorter.canMerge(s.getStack(), st) && s.canTakeStack(gui.mc.thePlayer)) {
                    moveOne(gui, s, slot);
                    break;
                }
            }
        }
        return true;
    }

    private static void moveOne(GuiContainer gui, Slot from, Slot to) {
        InventoryPlayer inv = gui.mc.thePlayer.inventory;
        click(gui, from, 0, 0); // pick up the stack
        click(gui, to, 1, 0); // right click: drop one
        if (inv.getItemStack() != null) {
            click(gui, from, 0, 0); // put the rest back
        }
    }
}
