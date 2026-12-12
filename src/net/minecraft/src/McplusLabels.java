package net.minecraft.src;

import java.util.ArrayList;
import java.util.List;

/**
 * Name tags drawn after the smooth fog pass instead of with the mobs. Drawn with them, the fog pass treated the
 * see-through tag as whatever lay behind it: its background showed far terrain and parts of it faded or vanished.
 */
final class McplusLabels {
    /** True while the world's mobs are drawn and the smooth fog will run after them. */
    static boolean collecting;
    private static final List<Object[]> queue = new ArrayList<Object[]>();

    private McplusLabels() {
    }

    /** Keeps a tag for later; false when it should be drawn now. */
    static boolean defer(RendererLivingEntity r, EntityLivingBase e, String text, double x, double y, double z, int range) {
        if (!collecting) {
            return false;
        }
        queue.add(new Object[] {r, e, text, x, y, z, range});
        return true;
    }

    /** After the fog pass: draws the tags kept while the mobs were drawn. */
    static void flush() {
        collecting = false;
        if (queue.isEmpty()) {
            return;
        }
        for (Object[] q : queue) {
            ((RendererLivingEntity) q[0]).renderLivingLabel((EntityLivingBase) q[1], (String) q[2], (Double) q[3], (Double) q[4], (Double) q[5], (Integer) q[6]);
        }
        queue.clear();
        RenderHelper.disableStandardItemLighting(); // each tag turns lighting back on at its end
    }
}
