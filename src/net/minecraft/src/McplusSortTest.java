package net.minecraft.src;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** Self-test for McplusInventorySorter using a local (client-only) chest container. */
final class McplusSortTest {
    private McplusSortTest() {}

    static void run(Minecraft mc, StringBuilder report) {
        final EntityPlayer p = mc.thePlayer;
        int[] ids = {Block.dirt.blockID, Block.cobblestone.blockID, Item.diamond.itemID, Item.arrow.itemID,
            Block.planks.blockID, Item.swordIron.itemID, Item.dyePowder.itemID, Item.egg.itemID};
        Random r = new Random(99);
        int failures = 0;
        for (int round = 0; round < 50; round++) {
            InventoryBasic chest = new InventoryBasic("test", false, 27);
            for (int i = 0; i < 27; i++) {
                if (r.nextInt(3) == 0) {
                    continue;
                }
                int id = ids[r.nextInt(ids.length)];
                Item it = Item.itemsList[id];
                int dmg = it.getHasSubtypes() ? r.nextInt(3) : 0;
                chest.setInventorySlotContents(i, new ItemStack(id, 1 + r.nextInt(it.getItemStackLimit()), dmg));
            }
            Map<String, Integer> before = totals(chest);
            final ContainerChest c = new ContainerChest(p.inventory, chest);
            List<Slot> region = McplusInventorySorter.regionFor(c, c.getSlot(0), p);
            McplusInventorySorter.sort(region, p.inventory, new McplusInventorySorter.Clicker() {
                @Override
                public void click(int slotNumber) {
                    c.slotClick(slotNumber, 0, 0, p);
                }
            });
            boolean ok = p.inventory.getItemStack() == null && before.equals(totals(chest));
            for (int i = 0; i + 1 < 27 && ok; i++) {
                ItemStack a = chest.getStackInSlot(i), b = chest.getStackInSlot(i + 1);
                if (McplusInventorySorter.compare(a, b) > 0) {
                    ok = false;
                }
                if (a != null && b != null && a.itemID == b.itemID && a.getItemDamage() == b.getItemDamage()
                    && a.isStackable() && a.stackSize < a.getMaxStackSize()) {
                    ok = false; // unmerged partial stack
                }
            }
            if (!ok) {
                failures++;
            }
            p.inventory.setItemStack(null);
        }
        // brick blocks, stairs and slabs next to each other, not spread out by id
        int[][] want = {{5, 0}, {53, 0}, {126, 0}, {5, 1}, {134, 0}, {126, 1}, {45, 0}, {108, 0}, {44, 4}, {24, 0}, {128, 0}, {44, 1}, {278, 0}, {257, 0}, {276, 0}, {364, 0}, {2256, 0}};
        for (int i = 0; i + 1 < want.length; i++) {
            if (McplusInventorySorter.compare(new ItemStack(want[i][0], 1, want[i][1]), new ItemStack(want[i + 1][0], 1, want[i + 1][1])) >= 0) {
                failures++;
            }
        }
        String msg = "inventory sort self-test: " + (failures == 0 ? "PASS (50 random chests)" : "FAIL " + failures + "/50");
        System.out.println("[autotest] " + msg);
        report.append(msg).append('\n');
    }

    private static Map<String, Integer> totals(IInventory inv) {
        Map<String, Integer> m = new HashMap<String, Integer>();
        for (int i = 0; i < inv.getSizeInventory(); i++) {
            ItemStack s = inv.getStackInSlot(i);
            if (s != null) {
                String k = s.itemID + ":" + s.getItemDamage();
                Integer v = m.get(k);
                m.put(k, (v == null ? 0 : v) + s.stackSize);
            }
        }
        return m;
    }
}
