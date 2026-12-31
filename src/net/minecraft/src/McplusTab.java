package net.minecraft.src;

import java.util.function.BooleanSupplier;
import org.lwjgl.opengl.GL11;

/** mcplus: a stone button of any height, held down while its page is the open one (Side Panel, Game Rules). */
class McplusTab extends GuiButton {
    private final BooleanSupplier open;

    McplusTab(int id, int x, int y, int w, int h, String text, BooleanSupplier open) {
        super(id, x, y, w, h, text);
        this.open = open;
    }

    @Override
    public void drawButton(Minecraft mc, int mx, int my) {
        if (!this.drawButton) {
            return;
        }
        boolean here = this.open.getAsBoolean(), over = this.field_82253_i = this.enabled && this.mcplusHas(mx, my);
        GuiSlot.mcplusButton(mc, this.xPosition, this.yPosition, this.width, this.height, over ? 2 : here || !this.enabled ? 0 : 1);
        text(mc.fontRenderer, mcplusNoDots(this.displayString), this.xPosition + this.width / 2.0F, this.yPosition + (this.height - 8) / 2, this.width - 8, 0.5F, !this.enabled ? 0xA0A0A0 : here || over ? 0xFFFFA0 : 0xE0E0E0, true);
    }

    /** Text made smaller when it's wider than the room; `at` 0: x is its left end, 0.5: its middle, 1: its right end. */
    static void text(FontRenderer f, String s, float x, int y, int room, float at, int colour, boolean shadow) {
        int w = f.getStringWidth(s);
        float k = Math.min(1.0F, room / (float) Math.max(1, w));
        GL11.glPushMatrix();
        GL11.glTranslatef(k == 1.0F ? Math.round(x - w * at) : x - w * k * at, y + 4.0F - 4.0F * k, 0.0F);
        GL11.glScalef(k, k, 1.0F);
        f.drawString(s, 0, 0, colour, shadow);
        GL11.glPopMatrix();
    }
}
