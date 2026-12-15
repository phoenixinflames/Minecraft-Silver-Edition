package net.minecraft.src;

import org.lwjgl.opengl.GL11;

/**
 * mcplus: a slider over a few named choices (Game Rules presets, Create World's world type): drag or click to pick,
 * the controller moves it a step at a time. Subclasses say how many choices there are, which is picked, and pick one.
 */
abstract class McplusStepSlider extends GuiButton {
    private boolean dragging;

    McplusStepSlider(int id, int x, int y, int w) {
        super(id, x, y, w, 20, "");
    }

    abstract int choices();

    abstract int index();

    abstract void select(int i);

    /** Where the knob sits: the picked choice, or for "none of them" (-1 from index) wherever subclasses say. */
    int knob() {
        return index();
    }

    private float value() {
        return choices() < 2 ? 0.0F : Math.max(0, knob()) / (float) (choices() - 1);
    }

    private void set(float v) {
        int i = Math.round(Math.max(0.0F, Math.min(1.0F, v)) * (choices() - 1));
        if (i != index()) {
            select(i);
        }
    }

    @Override
    protected int getHoverState(boolean hover) {
        return 0;
    }

    @Override
    protected void mouseDragged(Minecraft mc, int mx, int my) {
        if (!this.drawButton) {
            return;
        }
        if (this.dragging) {
            this.set((float) (mx - (this.xPosition + 4)) / (this.width - 8));
        }
        int k = this.xPosition + (int) (this.value() * (this.width - 8));
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        this.drawTexturedModalRect(k, this.yPosition, 0, 66, 4, 20);
        this.drawTexturedModalRect(k + 4, this.yPosition, 196, 66, 4, 20);
    }

    @Override
    public boolean mousePressed(Minecraft mc, int mx, int my) {
        if (super.mousePressed(mc, mx, my)) {
            this.set((float) (mx - (this.xPosition + 4)) / (this.width - 8));
            this.dragging = true;
            return true;
        }
        return false;
    }

    @Override
    public void mouseReleased(int mx, int my) {
        this.dragging = false;
    }

    @Override
    float mcplusSliderValue(Minecraft mc) {
        return this.value();
    }

    @Override
    void mcplusSetSlider(Minecraft mc, float v) {
        this.set(v);
    }

    @Override
    int mcplusSliderSteps() {
        return this.choices();
    }
}
