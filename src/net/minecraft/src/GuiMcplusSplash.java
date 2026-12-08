package net.minecraft.src;

import org.lwjgl.opengl.GL11;

/**
 * mcplus: boot splash. Black, fades into the Mojang logo on white, the logo fades to white, then the
 * main menu appears out of the white and the menu music starts. Any key or click skips it.
 */
public class GuiMcplusSplash extends GuiScreen {
    private static final ResourceLocation LOGO = new ResourceLocation("textures/mcplus/mojang_splash.png");
    /** Picture size (transparent around a white-backed logo). */
    private static final double PIC_W = 1000.0, PIC_H = 1010.0;
    // timeline in seconds
    private static final double BLACK = 0.4, FADE_IN = 0.8, HOLD = 1.4, FADE_OUT = 0.6;
    /** How long the main menu fades in from white. */
    static final long MENU_FADE_NANOS = 600_000_000L;
    /** When the menu's fade from white started (0 = none). */
    static long menuFadeStart;

    private long start;
    private boolean done;

    /** The first screen after loading: this splash, or the menu straight away in self-tests. */
    static GuiScreen first() {
        if (McplusAutoTest.ENABLED && !"1".equals(System.getProperty("mcplus.autotest.splash"))) {
            return new GuiMainMenu();
        }
        return new GuiMcplusSplash();
    }

    @Override
    public void initGui() {
        if (this.start == 0L) {
            this.start = System.nanoTime();
        }
    }

    @Override
    public void updateScreen() {
        if (this.seconds() >= BLACK + FADE_IN + HOLD + FADE_OUT) {
            this.finish();
        }
    }

    private double seconds() {
        return (System.nanoTime() - this.start) / 1.0E9;
    }

    private void finish() {
        if (this.done) {
            return;
        }
        this.done = true;
        menuFadeStart = System.nanoTime();
        this.mc.displayGuiScreen(new GuiMainMenu());
    }

    @Override
    protected void keyTyped(char c, int key) {
        this.finish();
    }

    @Override
    protected void mouseClicked(int x, int y, int button) {
        this.finish();
    }

    @Override
    public void drawScreen(int mx, int my, float partial) {
        double t = this.seconds();
        if (t >= BLACK + FADE_IN + HOLD + FADE_OUT) {
            this.finish();
        }
        drawRect(0, 0, this.width, this.height, 0xFFFFFFFF);
        // logo as big as fits in 60% of the screen, keeping its shape
        double h = Math.min(this.height * 0.6, this.width * 0.6 * PIC_H / PIC_W);
        double w = h * PIC_W / PIC_H;
        double x = (this.width - w) / 2.0;
        double y = (this.height - h) / 2.0;
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        this.mc.getTextureManager().bindTexture(LOGO);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        Tessellator tz = Tessellator.instance;
        tz.startDrawingQuads();
        tz.addVertexWithUV(x, y + h, this.zLevel, 0.0, 1.0);
        tz.addVertexWithUV(x + w, y + h, this.zLevel, 1.0, 1.0);
        tz.addVertexWithUV(x + w, y, this.zLevel, 1.0, 0.0);
        tz.addVertexWithUV(x, y, this.zLevel, 0.0, 0.0);
        tz.draw();
        if (t < BLACK + FADE_IN) {
            double a = t < BLACK ? 1.0 : 1.0 - smooth((t - BLACK) / FADE_IN);
            drawRect(0, 0, this.width, this.height, (int) Math.round(a * 255.0) << 24);
        } else if (t > BLACK + FADE_IN + HOLD) {
            double a = smooth(Math.min(1.0, (t - BLACK - FADE_IN - HOLD) / FADE_OUT));
            drawRect(0, 0, this.width, this.height, (int) Math.round(a * 255.0) << 24 | 0xFFFFFF);
        }
    }

    private static double smooth(double v) {
        return v * v * (3.0 - 2.0 * v);
    }

    /** Drawn over the main menu while it fades in from white. */
    static void drawMenuFade(GuiScreen s) {
        if (menuFadeStart == 0L) {
            return;
        }
        long e = System.nanoTime() - menuFadeStart;
        if (e >= MENU_FADE_NANOS) {
            menuFadeStart = 0L;
            return;
        }
        double a = 1.0 - smooth(e / (double) MENU_FADE_NANOS);
        Gui.drawRect(0, 0, s.width, s.height, (int) Math.round(a * 255.0) << 24 | 0xFFFFFF);
    }
}
