package net.minecraft.src;

/**
 * mcplus: loads the mobs' pictures while the world loads. The game read each from disk when the first mob of its kind
 * came into view, in the middle of a frame: the longest frames while exploring (5 to 20 ms, more with big packs).
 */
final class McplusMobPictures {
    /** Drawn over a mob, so no mob names them as its own. */
    private static final String[] MORE = {"sheep/sheep.png", "sheep/sheep_fur.png", "spider_eyes.png", "enderman/enderman_eyes.png",
        "arrow.png", "experience_orb.png", "explosion.png", "minecart.png", "boat.png", "sign.png", "lead_knot.png", "enchanting_table_book.png",
        "chest/normal.png", "chest/normal_double.png", "chest/trapped.png", "chest/trapped_double.png", "chest/ender.png", "wolf/wolf_tame.png",
        "wolf/wolf_angry.png", "wolf/wolf_collar.png", "pig/pig_saddle.png", "zombie/zombie_villager.png", "ghast/ghast_shooting.png"};
    /** Not mobs, but just as well read before they are needed: menus, the sky, weather. */
    private static final String[] OTHERS = {"misc/enchanted_item_glint.png", "misc/underwater.png", "misc/shadow.png", "misc/vignette.png", "misc/pumpkinblur.png",
        "particle/footprint.png", "particle/particles.png", "map/map_background.png", "environment/rain.png", "environment/snow.png", "environment/clouds.png",
        "environment/sun.png", "environment/moon_phases.png", "gui/widgets.png", "gui/icons.png", "gui/book.png", "gui/achievement/achievement_background.png",
        "gui/container/inventory.png", "gui/container/crafting_table.png", "gui/container/generic_54.png", "gui/container/furnace.png",
        "gui/container/enchanting_table.png", "gui/container/anvil.png", "gui/container/brewing_stand.png", "gui/container/dispenser.png",
        "gui/container/hopper.png", "gui/container/beacon.png", "gui/container/villager.png", "gui/container/horse.png",
        "gui/container/creative_inventory/tabs.png", "gui/container/creative_inventory/tab_items.png",
        "gui/container/creative_inventory/tab_inventory.png", "gui/container/creative_inventory/tab_item_search.png"};
    private static boolean done;

    private McplusMobPictures() {}

    /** Once a game: loaded pictures stay, and a new texture pack loads them all again. */
    static void load(Minecraft mc, World w) {
        if (done) {
            return;
        }
        done = true;
        long t0 = System.nanoTime();
        for (String s : MORE) {
            mc.getTextureManager().bindTexture(new ResourceLocation("textures/entity/" + s));
        }
        for (String s : OTHERS) {
            mc.getTextureManager().bindTexture(new ResourceLocation("textures/" + s));
        }
        EntityLargeExplodeFX.mcplusTexture();
        for (Item i : Item.itemsList) { // armor
            if (i instanceof ItemArmor) {
                for (int layer = 1; layer <= 2; layer++) {
                    mc.getTextureManager().bindTexture(RenderBiped.func_110857_a((ItemArmor) i, layer));
                    if (((ItemArmor) i).getArmorMaterial() == EnumArmorMaterial.CLOTH) {
                        mc.getTextureManager().bindTexture(RenderBiped.func_110858_a((ItemArmor) i, layer, "overlay"));
                    }
                }
            }
        }
        for (Object id : EntityList.entityEggs.keySet()) {
            try {
                Entity e = EntityList.createEntityByID((Integer) id, w);
                if (e != null) {
                    Render r = RenderManager.instance.getEntityRenderObject(e);
                    ResourceLocation at = r == null ? null : r.getEntityTexture(e);
                    if (at != null) {
                        mc.getTextureManager().bindTexture(at);
                    }
                }
            } catch (RuntimeException x) {
                mc.getLogAgent().logWarning("Couldn't load the picture of mob " + id + " early: " + x);
            }
        }
        mc.getLogAgent().logInfo("Pictures loaded early in " + (System.nanoTime() - t0) / 1000000L + " ms");
    }
}
