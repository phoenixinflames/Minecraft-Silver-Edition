package net.minecraft.src;

import java.util.ArrayList;
import java.util.List;

/**
 * mcplus inventory sorting. Press R (configurable via controls: "Sort inventory")
 * while hovering over a storage area in any container screen. The sort is done
 * purely with normal slot clicks, so the server validates every step: it works in
 * singleplayer, on LAN/e4mc worlds and on unmodified multiplayer servers, and it
 * can never duplicate or lose items.
 *
 * Order: merge partial stacks, then sort by kind (ORDER: a material's blocks, stairs and slabs
 * together, tools together...), damage value, then larger stacks first. Empty slots end up at the end.
 */
public final class McplusInventorySorter {
    /** Performs one left click (mode 0) on a container slot number. */
    public interface Clicker {
        void click(int slotNumber);
    }

    private McplusInventorySorter() {}

    /** Collects the slots that should be sorted together with the hovered slot, or null. */
    public static List<Slot> regionFor(Container container, Slot hovered, EntityPlayer player) {
        if (hovered == null) {
            return null;
        }
        boolean playerInv = hovered.inventory == player.inventory;
        if (!playerInv && !(container instanceof ContainerChest || container instanceof ContainerDispenser
            || container instanceof ContainerHopper || container instanceof ContainerHorseInventory)) {
            return null; // never rearrange furnaces, crafting grids, anvils...
        }
        List<Slot> region = new ArrayList<Slot>();
        for (Object o : container.inventorySlots) {
            Slot s = (Slot) o;
            if (s.inventory != hovered.inventory) {
                continue;
            }
            if (playerInv) {
                int idx = s.getSlotIndex();
                if (idx < 9 || idx >= 36) {
                    continue; // keep hotbar and armour where the player put them
                }
            } else if (container instanceof ContainerHorseInventory && s.slotNumber < 2) {
                continue; // saddle / armour slots
            }
            region.add(s);
        }
        return region.size() > 1 ? region : null;
    }

    /**
     * Kinds in the order they are sorted into: blocks by id, items as i + their number, :n for one variant only.
     * Anything left out comes after these, by id.
     */
    private static final String ORDER =
        // wood: log, planks, stairs, slab, then what oak is made into
        "17:0 5:0 53 126:0 85 107 i68 96 143 72 17:1 5:1 134 126:1 17:2 5:2 135 126:2 17:3 5:3 136 126:3 44:2 "
        // stone, cobblestone, mossy, stone brick, brick, sandstone, nether brick, quartz
        + "1 44:0 70 77 4 67 44:3 139:0 48 139:1 98 109 44:5 45 i80 108 44:4 12 24 128 44:1 112 i149 114 113 44:6 155 156 44:7 "
        // clay, wool, carpet, glass, bars
        + "172 159 35 171 20 102 101 "
        // ground and plants
        + "2 110 3 13 82 80 78 i76 79 87 88 89 i92 121 49 7 18 6 31 32 37 38 39 40 99 100 106 111 81 i82 86 91 103 170 "
        // ores with what comes out of them and their blocks
        + "16 i7 173 15 i9 42 14 i10 i115 41 56 i8 57 129 i132 133 21 22 73 i75 152 153 i150 i143 "
        // furniture and useful blocks
        + "50 58 61 54 146 130 47 84 116 i123 i124 145 138 120 i99 65 i67 i65 i133 i134 i141 30 19 "
        // redstone, rails, carts
        + "76 69 131 147 148 151 i100 i148 123 33 29 23 158 154 25 46 66 27 28 157 i72 i86 i87 i152 i151 i77 "
        // tools by kind, best first
        + "i22 i1 i18 i29 i14 i23 i2 i19 i30 i15 i21 i0 i17 i28 i13 i37 i36 i35 i38 i34 i3 i103 i90 i142 i89 i91 i102 i139 "
        + "i69 i70 i71 i79 i73 i163 i161 i162 i164 i165 "
        // weapons, then armour by set
        + "i20 i11 i16 i27 i12 i5 i6 i54 i55 i56 i57 i50 i51 i52 i53 i46 i47 i48 i49 i58 i59 i60 i61 i42 i43 i44 i45 "
        // food: cooked, baked, fruit and vegetables, raw
        + "i66 i140 i108 i64 i110 i94 i41 i137 i144 i98 i101 i26 i4 i104 i135 i136 i107 i63 i109 i93 i138 i111 "
        // farming
        + "i39 i40 i105 i106 i116 i95";
    private static final java.util.Map<Integer, Integer> RANK = new java.util.HashMap<Integer, Integer>();

    static {
        int n = 0;
        for (String s : ORDER.split(" ")) {
            int colon = s.indexOf(':');
            String id = colon < 0 ? s : s.substring(0, colon);
            int number = id.charAt(0) == 'i' ? 256 + Integer.parseInt(id.substring(1)) : Integer.parseInt(id);
            RANK.put(number << 16 | (colon < 0 ? 0xFFFF : Integer.parseInt(s.substring(colon + 1))), n++);
        }
    }

    private static int rank(ItemStack s) {
        Integer r = RANK.get(s.itemID << 16 | s.getItemDamage() & 0xFFFF);
        if (r == null) {
            r = RANK.get(s.itemID << 16 | 0xFFFF);
        }
        return r == null ? 10000 + s.itemID : r;
    }

    public static int compare(ItemStack a, ItemStack b) {
        if (a == null || b == null) {
            return a == null ? (b == null ? 0 : 1) : -1;
        }
        int ra = rank(a), rb = rank(b);
        if (ra != rb) {
            return ra < rb ? -1 : 1;
        }
        if (a.itemID != b.itemID) {
            return a.itemID < b.itemID ? -1 : 1;
        }
        if (a.getItemDamage() != b.getItemDamage()) {
            return a.getItemDamage() < b.getItemDamage() ? -1 : 1;
        }
        String an = a.hasDisplayName() ? a.getDisplayName() : "";
        String bn = b.hasDisplayName() ? b.getDisplayName() : "";
        int c = an.compareTo(bn);
        if (c != 0) {
            return c;
        }
        return b.stackSize - a.stackSize;
    }

    static boolean canMerge(ItemStack a, ItemStack b) {
        return a != null && b != null && a.isStackable() && a.itemID == b.itemID
            && (!a.getHasSubtypes() || a.getItemDamage() == b.getItemDamage())
            && ItemStack.areItemStackTagsEqual(a, b);
    }

    /** Sorts the region. The cursor must be empty. Returns the number of clicks used. */
    public static int sort(List<Slot> region, InventoryPlayer inv, Clicker clicker) {
        if (region == null || inv.getItemStack() != null) {
            return 0;
        }
        int clicks = 0;
        // 1. merge partial stacks into the earliest slot holding the same item
        for (int i = 0; i < region.size(); i++) {
            Slot target = region.get(i);
            for (int j = i + 1; j < region.size(); j++) {
                ItemStack t = target.getStack();
                if (t == null || t.stackSize >= Math.min(t.getMaxStackSize(), target.getSlotStackLimit())) {
                    break;
                }
                Slot src = region.get(j);
                if (canMerge(t, src.getStack())) {
                    clicker.click(src.slotNumber);
                    clicker.click(target.slotNumber);
                    clicks += 2;
                    if (inv.getItemStack() != null) {
                        clicker.click(src.slotNumber); // put the remainder back
                        clicks++;
                    }
                }
            }
        }
        // 2. selection sort with swaps through the cursor (3 clicks per move)
        for (int i = 0; i < region.size(); i++) {
            int best = i;
            for (int j = i + 1; j < region.size(); j++) {
                if (compare(region.get(j).getStack(), region.get(best).getStack()) < 0) {
                    best = j;
                }
            }
            if (best != i && region.get(best).getHasStack()) {
                Slot a = region.get(best);
                Slot b = region.get(i);
                clicker.click(a.slotNumber); // pick up wanted stack
                clicker.click(b.slotNumber); // place it, picking up whatever was there
                clicks += 2;
                if (inv.getItemStack() != null) {
                    clicker.click(a.slotNumber); // drop the displaced stack into the freed slot
                    clicks++;
                }
            }
            if (inv.getItemStack() != null) {
                return clicks; // something unexpected (server-side restriction): stop safely
            }
        }
        return clicks;
    }

    /** Client entry point from GuiContainer. */
    public static void sortHovered(final Minecraft mc, final Container container, Slot hovered) {
        final EntityPlayer player = mc.thePlayer;
        List<Slot> region = regionFor(container, hovered, player);
        if (region == null) {
            return;
        }
        sort(region, player.inventory, new Clicker() {
            @Override
            public void click(int slotNumber) {
                mc.playerController.windowClick(container.windowId, slotNumber, 0, 0, player);
            }
        });
    }
}
