package net.minecraft.src;

/**
 * mcplus: the console editions' menu sounds (press, focus, back, scroll, craft, craft fail), from the
 * Xbox 360 Edition sound files in sound/mcplus. Option Console Sounds: with a controller, always, off.
 * When on, the normal menu click becomes the console "press".
 */
public final class McplusUiSound {
    static final String[] NAMES = {"press", "focus", "back", "scroll", "craft", "craftfail"};

    private McplusUiSound() {}

    static void register(SoundManager sm) {
        for (String n : NAMES) {
            sm.addSound("mcplus/" + n + ".wav");
        }
    }

    static boolean active() {
        return (McplusOptions.consoleSounds == 1 || McplusOptions.consoleSounds == 0 && McplusController.inUse()) && !regularInventory();
    }

    /** Vanilla inventories (player, chests, furnaces...) keep vanilla's sounds; only the console menus get these. */
    private static boolean regularInventory() {
        GuiScreen s = Minecraft.getMinecraft().currentScreen;
        return s instanceof GuiContainer && !(s instanceof GuiMcplusCrafting) && !(s instanceof GuiMcplusCreative);
    }

    private static void play(Minecraft mc, String name) {
        if (active() && mc != null && mc.sndManager != null) {
            mc.sndManager.playSoundFX("mcplus." + name, 1.0F, 1.0F);
        }
    }

    /** The menu click: console press when on, else vanilla's. */
    static String click(String name) {
        return "random.click".equals(name) && active() ? "mcplus.press" : name;
    }

    static void press(Minecraft mc) {
        if (active()) {
            play(mc, "press");
        } else if (mc != null) {
            mc.sndManager.playSoundFX("random.click", 1.0F, 1.0F);
        }
    }

    /**
     * A menu opened from the game (inventory, chest, furnace, crafting, creative, Players, Commands): the console press
     * sound, like LCE. Vanilla inventories count here even though their clicks stay vanilla's.
     */
    static void opened(Minecraft mc, GuiScreen before, GuiScreen now) {
        if (before == null && mc.theWorld != null && mc.sndManager != null
            && (now instanceof GuiContainer || now instanceof GuiMcplusPlayers || now instanceof GuiMcplusConsoleList)
            && (McplusOptions.consoleSounds == 1 || McplusOptions.consoleSounds == 0 && McplusController.inUse())) {
            mc.sndManager.playSoundFX("mcplus.press", 1.0F, 1.0F);
        }
    }

    /** Opening the pause menu (console sounds only). */
    static void pause(Minecraft mc) {
        play(mc, "press");
    }

    static void focus(Minecraft mc) {
        if (Minecraft.getMinecraft().currentScreen instanceof GuiMcplusCreative) {
            return; // moving between items in the console creative menu is silent (like the inventories)
        }
        play(mc, "focus");
    }

    /** Changing tab in the console creative menu (still makes the move sound). */
    static void tab(Minecraft mc) {
        play(mc, "focus");
    }

    static void back(Minecraft mc) {
        play(mc, "back");
    }

    static void scroll(Minecraft mc) {
        play(mc, "scroll");
    }

    private static long lastSkin;
    private static int skinStep;

    /**
     * One soft tick per skin passing in the skin selector: quieter, a little different in pitch each step (so fast
     * scrolling reads as a smooth run, not one loud stack), and never more than one every 45 ms.
     */
    static void skinScroll(Minecraft mc) {
        long now = System.currentTimeMillis();
        if (!active() || mc == null || mc.sndManager == null || now - lastSkin < 45) {
            return;
        }
        float fast = now - lastSkin < 120 ? 0.7F : 1.0F;
        lastSkin = now;
        float[] pitch = {0.94F, 1.0F, 1.07F, 1.13F, 1.04F};
        mc.sndManager.playSoundFX("mcplus.scroll", 0.55F * fast, pitch[skinStep++ % pitch.length]);
    }

    /** Switching a tab: the console move sound, or vanilla's click with Java sounds. */
    static void tabSwitch(Minecraft mc) {
        if (active()) {
            play(mc, "focus");
        } else if (mc != null && mc.sndManager != null) {
            mc.sndManager.playSoundFX("random.click", 1.0F, 1.0F);
        }
    }

    static void craft(Minecraft mc, boolean ok) {
        play(mc, ok ? "craft" : "craftfail");
    }
}
