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
 * Order: merge partial stacks, then sort by item id, damage value, then larger
 * stacks first. Empty slots end up at the end.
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

    public static int compare(ItemStack a, ItemStack b) {
        if (a == null || b == null) {
            return a == null ? (b == null ? 0 : 1) : -1;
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
