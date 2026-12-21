package net.minecraft.src;

import java.util.List;
import java.util.regex.Pattern;
import org.lwjgl.opengl.GL11;

/** mcplus: small shared GUI helpers (tooltips, copyable chat links). */
public final class McplusGui {
    private static final Pattern WEB = ChatClickData.pattern;
    private static final Pattern SCHEME = Pattern.compile("^[a-zA-Z][a-zA-Z0-9+.-]*://\\S+$");
    private static final Pattern HOST_PORT = Pattern.compile("^[-\\w.]{2,}\\.[a-zA-Z]{2,}:\\d{1,5}$");

    private McplusGui() {}

    /** Returns the link/address in a clicked chat word, or null if it is not one. */
    private static final java.util.regex.Pattern LOCATE = java.util.regex.Pattern.compile("is at x (-?\\d+), z (-?\\d+)");

    /** mcplus: a /locate answer: the /tp command to go there (y kept), or null for other chat. */
    static String locateTp(String line) {
        if (line == null || !line.startsWith("The nearest ")) {
            return null;
        }
        java.util.regex.Matcher m = LOCATE.matcher(line);
        String y = line.startsWith("The nearest monolith") ? " 130 " : " ~ "; // on top: it is solid rock from about 70 to 128
        return m.find() ? "/tp " + m.group(1) + y + m.group(2) : null;
    }

    public static String copyable(String word) {
        if (word == null) {
            return null;
        }
        String w = word.trim();
        while (!w.isEmpty() && ".,;:!?)]}\"'>".indexOf(w.charAt(w.length() - 1)) >= 0) {
            w = w.substring(0, w.length() - 1);
        }
        while (!w.isEmpty() && "([{\"'<".indexOf(w.charAt(0)) >= 0) {
            w = w.substring(1);
        }
        if (w.length() < 4) {
            return null;
        }
        return WEB.matcher(w).matches() || SCHEME.matcher(w).matches() || HOST_PORT.matcher(w).matches() ? w : null;
    }

    /** Vanilla-style tooltip box (same look as item tooltips). */
    /**
     * After any screen's initGui: a lone Cancel or Back button goes just under the menu's other buttons with a
     * small gap, like Save and Quit in the pause menu (books, signs, yes/no questions and screens with their own
     * bottom row are left alone).
     */
    static void backToBottom(GuiScreen s) {
        if (s instanceof GuiYesNo || s instanceof GuiScreenBook || s instanceof GuiEditSign || s instanceof GuiContainer
            || s instanceof GuiMainMenu || s instanceof GuiIngameMenu || s instanceof GuiMcplusOptions
            || s.mcplusOwnsBottom()) {
            return;
        }
        java.util.List<String> names = java.util.Arrays.asList(I18n.getString("gui.cancel"), I18n.getString("gui.back"), "Back", "Cancel");
        for (Object o : s.buttonList) {
            GuiButton b = (GuiButton) o;
            if (!names.contains(b.displayString) || b.width < 150) {
                continue;
            }
            int lowest = Integer.MIN_VALUE;
            for (Object o2 : s.buttonList) {
                GuiButton c = (GuiButton) o2;
                if (c != b && c.drawButton) {
                    lowest = Math.max(lowest, c.yPosition);
                }
            }
            // only when it is already the last one (not in a row with others), and the gap fits on screen
            if (lowest != Integer.MIN_VALUE && lowest < b.yPosition - 10 && lowest + 32 + 20 <= s.height) {
                b.yPosition = lowest + 32;
            }
        }
    }

    public static void drawTooltip(Gui g, FontRenderer font, List<String> lines, int x, int y, int screenW, int screenH) {
        if (lines.isEmpty()) {
            return;
        }
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        int w = 0;
        for (String s : lines) {
            w = Math.max(w, font.getStringWidth(s));
        }
        int tx = x + 12;
        int ty = y - 12;
        int h = 8 + (lines.size() > 1 ? 2 + (lines.size() - 1) * 10 : 0);
        if (tx + w + 4 > screenW) {
            tx -= 28 + w;
        }
        if (ty + h + 6 > screenH) {
            ty = screenH - h - 6;
        }
        if (ty < 4) {
            ty = 4;
        }
        float oldZ = g.zLevel;
        g.zLevel = 300.0F;
        int bg = 0xF0100010;
        g.drawGradientRect(tx - 3, ty - 4, tx + w + 3, ty - 3, bg, bg);
        g.drawGradientRect(tx - 3, ty + h + 3, tx + w + 3, ty + h + 4, bg, bg);
        g.drawGradientRect(tx - 3, ty - 3, tx + w + 3, ty + h + 3, bg, bg);
        g.drawGradientRect(tx - 4, ty - 3, tx - 3, ty + h + 3, bg, bg);
        g.drawGradientRect(tx + w + 3, ty - 3, tx + w + 4, ty + h + 3, bg, bg);
        int b1 = 0x505000FF;
        int b2 = (b1 & 0xFEFEFE) >> 1 | b1 & 0xFF000000;
        g.drawGradientRect(tx - 3, ty - 2, tx - 2, ty + h + 2, b1, b2);
        g.drawGradientRect(tx + w + 2, ty - 2, tx + w + 3, ty + h + 2, b1, b2);
        g.drawGradientRect(tx - 3, ty - 3, tx + w + 3, ty - 2, b1, b1);
        g.drawGradientRect(tx - 3, ty + h + 2, tx + w + 3, ty + h + 3, b2, b2);
        for (int i = 0; i < lines.size(); i++) {
            font.drawStringWithShadow(lines.get(i), tx, ty + (i == 0 ? 0 : 2 + i * 10), -1);
        }
        g.zLevel = oldZ;
        GL11.glEnable(GL11.GL_DEPTH_TEST);
    }
}
