package net.minecraft.src;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * mcplus: falling sand, gravel and anvils no longer blink out when they land (an idea from Smooth Singleplayer).
 *
 * The falling block stopped being drawn as soon as the block arrived (or the entity was removed), but the
 * chunk's new mesh with the block in it comes a frame or more later, so for a moment nothing was there.
 * Now the falling block is drawn until the mesh that holds the block is on screen (at most a second, and
 * at most a few ticks if the block never arrives, e.g. sand that broke on a torch).
 * Off with -Dmcplus.vanillasync=true (comparisons).
 */
final class McplusLandingBlocks {
    private static final List<EntityFallingSand> landed = new ArrayList<EntityFallingSand>();

    private McplusLandingBlocks() {}

    /** Whether the block this falling block turns into is in the world and drawn by its chunk. */
    static boolean shown(EntityFallingSand e) {
        World w = e.worldObj;
        int x = MathHelper.floor_double(e.posX), y = MathHelper.floor_double(e.posY), z = MathHelper.floor_double(e.posZ);
        if (McplusTickSync.OFF) {
            return w.getBlockId(x, y, z) == e.blockID;
        }
        if (w.getBlockId(x, y, z) != e.blockID) {
            e.mcplusMeshWait = -1;
            return false;
        }
        WorldRenderer r = Minecraft.getMinecraft().renderGlobal.mcplusRendererAt(x, y, z);
        if (r == null) {
            return true;
        }
        if (e.mcplusMeshWait < 0) {
            // the block's change marked the chunk for a build: wait for that build, or the one already under way
            e.mcplusMeshWait = r.needsUpdate ? r.mcplusBuildVersion() + 1 : r.mcplusBuildVersion();
        }
        return r.mcplusShownVersion() >= e.mcplusMeshWait;
    }

    /** Client: the server removed this entity. */
    static void removed(Entity e) {
        if (e instanceof EntityFallingSand && e.worldObj.isRemote && !McplusTickSync.OFF) {
            e.lastTickPosX = e.prevPosX = e.posX;
            e.lastTickPosY = e.prevPosY = e.posY;
            e.lastTickPosZ = e.prevPosZ = e.posZ;
            e.ticksExisted = 0; // now counts ticks since it landed
            landed.add((EntityFallingSand) e);
        }
    }

    static List<EntityFallingSand> landed() {
        return landed;
    }

    /** Client tick: drop landed blocks that are done (or waited too long). */
    static void tick(World w) {
        for (Iterator<EntityFallingSand> it = landed.iterator(); it.hasNext();) {
            EntityFallingSand e = it.next();
            e.ticksExisted++;
            if (e.worldObj != w || e.ticksExisted > 20 || e.ticksExisted > 3 && e.mcplusMeshWait < 0 && !shown(e)) {
                it.remove();
            }
        }
    }

    /** Draws the landed blocks whose block isn't on screen yet (with the other entities). */
    static void render(float partial) {
        for (Iterator<EntityFallingSand> it = landed.iterator(); it.hasNext();) {
            EntityFallingSand e = it.next();
            if (shown(e)) {
                it.remove();
            } else {
                RenderManager.instance.renderEntity(e, partial);
            }
        }
    }
}
