package net.minecraft.src;

import java.util.ArrayList;
import java.util.List;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

/**
 * mcplus: the creative inventory like the console editions: eight groups as picture tabs along the top
 * (LB/RB or a click to change), ten items a row with a scroll bar, your hotbar underneath. Opens instead of
 * the normal creative inventory while console menus are on (option Console Crafting).
 *
 * Taking items works like the normal creative inventory: click (A) takes one, again adds one, Shift
 * (Y) takes a stack, right-click takes one less; clicking the list with something else in hand deletes
 * it, clicking outside drops it.
 */
public class GuiMcplusCreative extends GuiContainer {
    static final String[] NAMES = {"Building Blocks", "Decoration", "Redstone & Transport", "Materials", "Food",
        "Tools, Weapons & Armour", "Brewing", "Miscellaneous"};
    private static final CreativeTabs[][] TABS = {
        {CreativeTabs.tabBlock}, {CreativeTabs.tabDecorations}, {CreativeTabs.tabRedstone, CreativeTabs.tabTransport},
        {CreativeTabs.tabMaterials}, {CreativeTabs.tabFood}, {CreativeTabs.tabTools, CreativeTabs.tabCombat},
        {CreativeTabs.tabBrewing}, {CreativeTabs.tabMisc}};
    private static final ResourceLocation[] ICONS = new ResourceLocation[NAMES.length];
    static final int COLS = 10;
    static final int ROWS = 5;
    /** Slot pitch: roomier than the normal 18, like the console editions. */
    private static final int P = 20;
    private static final int W = GuiMcplusCrafting.W; // as wide as the crafting menu, so the tabs look the same
    private static final int GRID_X = (W - COLS * P - 18) / 2;
    private static final int GRID_Y = 50; // under the tabs (McplusConsoleUi.TAB_H) and the title
    private static final int BAR_X = GRID_X + COLS * P + 6;
    private static final int HOTBAR_X = GRID_X + (COLS - 9) * P / 2;
    private static final int HOTBAR_Y = GRID_Y + ROWS * P + 8;
    private static final int H = HOTBAR_Y + P + 10;

    static {
        String[] files = {"structures", "decoration", "redstone_and_transport", "materials", "food", "tools", "brewing", "misc"};
        for (int i = 0; i < files.length; i++) {
            ICONS[i] = new ResourceLocation("textures/mcplus/crafting/" + files[i] + ".png");
        }
    }

    private static int tab;
    private static final int[] scrollRow = new int[NAMES.length];
    private boolean dragging;

    public GuiMcplusCreative(EntityPlayer p) {
        super(new Box(p));
        p.openContainer = this.inventorySlots;
        this.allowUserInput = true;
        p.addStat(AchievementList.openInventory, 1);
        this.xSize = W;
        this.ySize = H;
    }

    private Box box() {
        return (Box) this.inventorySlots;
    }

    @Override
    public void initGui() {
        if (!this.mc.playerController.isInCreativeMode()) {
            this.mc.displayGuiScreen(new GuiInventory(this.mc.thePlayer));
            return;
        }
        super.initGui();
        this.guiTop = Math.max(2, (this.height - H - 14) / 2); // room for the prompts underneath
        this.setTab(tab);
    }

    @Override
    public void updateScreen() {
        if (!this.mc.playerController.isInCreativeMode()) {
            this.mc.displayGuiScreen(new GuiInventory(this.mc.thePlayer));
        }
    }

    private void setTab(int t) {
        tab = (t + NAMES.length) % NAMES.length;
        List<ItemStack> items = new ArrayList<ItemStack>();
        for (CreativeTabs ct : TABS[tab]) {
            ct.displayAllReleventItems(items);
        }
        this.box().items = items;
        this.scrollTo(scrollRow[tab]);
    }

    private int maxRow() {
        return Math.max(0, (this.box().items.size() + COLS - 1) / COLS - ROWS);
    }

    private void scrollTo(int row) {
        scrollRow[tab] = Math.max(0, Math.min(this.maxRow(), row));
        this.box().show(scrollRow[tab]);
    }

    @Override
    void mcplusScroll(int notches) {
        this.scrollTo(scrollRow[tab] - Integer.signum(notches));
    }

    @Override
    boolean mcplusPadButton(int b) {
        if (b == McplusController.LB || b == McplusController.RB) {
            this.setTab(tab + (b == McplusController.RB ? 1 : -1));
            McplusUiSound.tab(this.mc);
            return true;
        }
        return false;
    }

    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        int w = Mouse.getEventDWheel();
        if (w != 0) {
            this.mcplusScroll(Integer.signum(w));
        }
    }

    @Override
    protected void mouseClicked(int x, int y, int button) {
        int gx = this.guiLeft;
        int gy = this.guiTop;
        if (button == 0 && y >= gy && y < gy + McplusConsoleUi.TAB_H) {
            for (int c = 0; c < NAMES.length; c++) {
                if (x >= McplusConsoleUi.tabLeft(gx, W, NAMES.length, c) && x < McplusConsoleUi.tabLeft(gx, W, NAMES.length, c + 1)) {
                    if (c != tab) {
                        this.setTab(c);
                        McplusUiSound.tab(this.mc);
                    }
                    return;
                }
            }
        }
        if (button == 0 && this.onBar(x, y)) {
            this.dragging = true;
            this.dragTo(y);
            return;
        }
        super.mouseClicked(x, y, button);
    }

    private boolean onBar(int x, int y) {
        int bx = this.guiLeft + BAR_X;
        int by = this.guiTop + GRID_Y;
        return this.maxRow() > 0 && x >= bx && x < bx + 12 && y >= by && y < by + ROWS * P;
    }

    private void dragTo(int y) {
        float f = (y - (this.guiTop + GRID_Y) - 7) / (float) (ROWS * P - 15);
        this.scrollTo(Math.round(Math.max(0.0F, Math.min(1.0F, f)) * this.maxRow()));
    }

    @Override
    protected void handleMouseClick(Slot slot, int slotId, int button, int mode) {
        InventoryPlayer inv = this.mc.thePlayer.inventory;
        boolean shift = mode == 1;
        mode = slotId == -999 && mode == 0 ? 4 : mode;
        if (slot == null && mode != 5) {
            // outside: drop what's in hand (all, or one with right-click)
            ItemStack held = inv.getItemStack();
            if (held != null && mode == 4) {
                ItemStack drop = button == 1 ? held.splitStack(1) : held;
                this.mc.thePlayer.dropPlayerItem(drop);
                this.mc.playerController.func_78752_a(drop);
                if (button != 1 || held.stackSize <= 0) {
                    inv.setItemStack(null);
                }
            }
            return;
        }
        if (slot != null && slot.inventory == this.box().list && mode != 5) {
            ItemStack held = inv.getItemStack();
            ItemStack here = slot.getStack();
            if (mode == 2) { // number key: a full stack into that hotbar slot
                if (here != null && button >= 0 && button < 9) {
                    ItemStack s = here.copy();
                    s.stackSize = s.getMaxStackSize();
                    inv.setInventorySlotContents(button, s);
                    this.mc.playerController.sendSlotPacket(s, 36 + button);
                }
                return;
            }
            if (mode == 3 || mode == 4) { // pick block (full stack) / drop key
                if (here != null && mode == 3 && held == null) {
                    ItemStack s = here.copy();
                    s.stackSize = s.getMaxStackSize();
                    inv.setItemStack(s);
                } else if (here != null && mode == 4) {
                    ItemStack s = here.copy();
                    s.stackSize = button == 0 ? 1 : s.getMaxStackSize();
                    this.mc.thePlayer.dropPlayerItem(s);
                    this.mc.playerController.func_78752_a(s);
                }
                return;
            }
            if (held != null && here != null && held.isItemEqual(here) && ItemStack.areItemStackTagsEqual(held, here)) {
                if (button == 0) {
                    held.stackSize = shift ? held.getMaxStackSize() : Math.min(held.getMaxStackSize(), held.stackSize + 1);
                } else if (held.stackSize <= 1) {
                    inv.setItemStack(null);
                } else {
                    held.stackSize--;
                }
            } else if (here != null && held == null) {
                ItemStack s = here.copy();
                s.stackSize = shift ? s.getMaxStackSize() : 1;
                inv.setItemStack(s);
            } else {
                inv.setItemStack(null); // something else in hand: the list takes it away
            }
            return;
        }
        // the hotbar: real slots, told to the server like the normal creative inventory does
        this.inventorySlots.slotClick(slot == null ? slotId : slot.slotNumber, button, mode, this.mc.thePlayer);
        for (int i = 0; i < 9; i++) {
            this.mc.playerController.sendSlotPacket(inv.getStackInSlot(i), 36 + i);
        }
    }

    @Override
    public void onGuiClosed() {
        super.onGuiClosed();
        if (this.mc.thePlayer != null) {
            this.mc.thePlayer.inventoryContainer.detectAndSendChanges();
        }
    }

    @Override
    public void drawScreen(int mx, int my, float partial) {
        if (this.dragging) {
            if (Mouse.isButtonDown(0)) {
                this.dragTo(my);
            } else {
                this.dragging = false;
            }
        }
        super.drawScreen(mx, my, partial);
        if (McplusController.inUse()) {
            RenderHelper.disableStandardItemLighting();
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
            McplusController.drawPromptsFit(this.mc, this.guiLeft + W / 2, this.guiTop + H + 5, this.width, this.height, McplusController.A, "Take", McplusController.Y, "Take Stack",
                McplusController.B, "Exit", McplusController.LB, "", McplusController.RB, "Change Group");
        }
    }

    @Override
    public void drawDefaultBackground() {
        McplusConsoleUi.background(this);
    }

    @Override
    protected void drawGuiContainerBackgroundLayer(float partial, int mx, int my) {
        int x = this.guiLeft;
        int y = this.guiTop;
        GL11.glDisable(GL11.GL_LIGHTING);
        McplusConsoleUi.tabs(this.mc, ICONS, tab, x, y, W, H);
        String title = NAMES[tab];
        this.fontRenderer.drawString(title, x + (W - this.fontRenderer.getStringWidth(title)) / 2, y + McplusConsoleUi.TAB_H + 6, McplusConsoleUi.TEXT);
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLS; c++) {
                McplusConsoleUi.slot(x + GRID_X + c * P, y + GRID_Y + r * P, P, McplusConsoleUi.SLOT);
            }
        }
        for (int i = 0; i < 9; i++) {
            McplusConsoleUi.slot(x + HOTBAR_X + i * P, y + HOTBAR_Y, P, McplusConsoleUi.SLOT);
        }
        // scroll bar: a track, a raised knob, yellow arrows where there's more
        int bx = x + BAR_X;
        int by = y + GRID_Y;
        int bh = ROWS * P;
        McplusConsoleUi.slot(bx, by, 12, 0xFF8B8B8B);
        Gui.drawRect(bx, by + 12, bx + 12, by + bh, 0xFF373737);
        Gui.drawRect(bx + 1, by + 12, bx + 12, by + bh, 0xFFFFFFFF);
        Gui.drawRect(bx + 1, by + 12, bx + 11, by + bh - 1, 0xFF8B8B8B);
        int max = this.maxRow();
        int ky = by + (max == 0 ? 0 : Math.round((bh - 15) * scrollRow[tab] / (float) max));
        McplusConsoleUi.panel(bx, ky, 12, 15);
        if (scrollRow[tab] > 0) {
            McplusConsoleUi.arrow(bx + 6, by - 6, -1, McplusConsoleUi.ARROW);
        }
        if (scrollRow[tab] < max) {
            McplusConsoleUi.arrow(bx + 6, by + bh + 2, 1, McplusConsoleUi.ARROW);
        }
    }

    /** Self-test access. */
    /** The list (an item grid that shows a window of the group's items) and the hotbar. */
    static final class Box extends Container {
        final InventoryBasic list = new InventoryBasic("mcplus creative", true, COLS * ROWS);
        List<ItemStack> items = new ArrayList<ItemStack>();

        Box(EntityPlayer p) {
            for (int r = 0; r < ROWS; r++) {
                for (int c = 0; c < COLS; c++) {
                    this.addSlotToContainer(new Slot(this.list, r * COLS + c, GRID_X + 2 + c * P, GRID_Y + 2 + r * P));
                }
            }
            for (int i = 0; i < 9; i++) {
                this.addSlotToContainer(new Slot(p.inventory, i, HOTBAR_X + 2 + i * P, HOTBAR_Y + 2));
            }
        }

        void show(int row) {
            for (int i = 0; i < COLS * ROWS; i++) {
                int k = row * COLS + i;
                this.list.setInventorySlotContents(i, k < this.items.size() ? this.items.get(k) : null);
            }
        }

        @Override
        public boolean canInteractWith(EntityPlayer p) {
            return true;
        }

        @Override
        protected void retrySlotClick(int a, int b, boolean c, EntityPlayer p) {
        }

        @Override
        public ItemStack transferStackInSlot(EntityPlayer p, int i) {
            // shift-click on the hotbar clears it, like the normal creative inventory
            if (i >= COLS * ROWS && i < this.inventorySlots.size()) {
                Slot s = (Slot) this.inventorySlots.get(i);
                if (s != null && s.getHasStack()) {
                    s.putStack(null);
                }
            }
            return null;
        }

        @Override
        public boolean func_94530_a(ItemStack s, Slot slot) {
            return slot.inventory != this.list; // double-click collecting: not from the list
        }

        @Override
        public boolean canDragIntoSlot(Slot slot) {
            return slot.inventory != this.list;
        }
    }
}
