package net.minecraft.src;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/**
 * mcplus: Isometric Screenshot screen (pause menu, or the I key / a controller button if bound). The world in an
 * orthographic view: left-drag (WASD, left stick) moves it, right-drag (Q/E, right stick flicks) turns it a step
 * (diagonal, head on, ...) or flips between isometric and top down, middle-drag turns and tilts freely, the wheel
 * (triggers) zooms. Panel on the right: Reset Camera, Show Player, Layer, Hide UI, Time of Day, Fog, picture size;
 * Take Screenshot and Done at the bottom. Key and button prompts stacked in the bottom left.
 */
public class GuiMcplusIso extends GuiScreen {
    private final GuiScreen parent;
    private GuiButton[] panel;
    private boolean hidden;
    private long hiddenAt;
    private int dragButton = -1;
    private int lastPX, lastPY;
    private float accX, accY;
    private boolean tiltFlicked;
    private long lastNanos;
    private boolean flicked;
    private String message;
    private long messageAt;
    /** The Game button: the world keeps going (single player only; multiplayer never pauses). */
    private boolean running;
    /** Select on the pad: the right stick turns and tilts smoothly instead of flicking. */
    private static boolean precise;

    /** parent null: Done goes back to the game. */
    public GuiMcplusIso(GuiScreen parent) {
        this.parent = parent;
    }

    @Override
    public void initGui() {
        McplusIso.enter(this.mc);
        if (McplusIso.moved) {
            this.running = true; // the chunks need loading
        }
        this.buttonList.clear();
        int px = this.width - 152;
        int y = 2;
        GuiButton reset = new GuiButton(1, px, y, 150, 20, "Reset Camera");
        GuiButton player = new GuiButton(2, px, y += 21, 150, 20, "");
        GuiButton layer = new GuiButton(3, px, y += 21, 150, 20, "");
        GuiButton hide = new GuiButton(4, px, y += 21, 150, 20, "Hide UI");
        GuiButton game = new GuiButton(8, px, y += 21, 150, 20, "");
        game.enabled = this.canPause();
        GuiButton time = new McplusStepSlider(5, px, y += 21, 150) {
            int choices() {
                return McplusIso.TIMES.length;
            }

            int index() {
                for (int i = 0; i < McplusIso.TIMES.length; i++) {
                    if (McplusIso.TIMES[i] == McplusIso.time) {
                        return i;
                    }
                }
                return 0;
            }

            void select(int i) {
                McplusIso.time = McplusIso.TIMES[i];
            }
        };
        GuiButton fog = new McplusStepSlider(6, px, y += 21, 150) {
            int choices() {
                return 11;
            }

            int index() {
                return McplusIso.fog / 10;
            }

            void select(int i) {
                McplusIso.fog = i * 10;
            }
        };
        GuiButton size = new GuiButton(7, px, y += 21, 150, 20, "");
        GuiButton rays = new GuiButton(9, px, y += 21, 150, 20, "");
        rays.enabled = McplusShaderWorld.on() && McplusShaderWorld.gameFog();
        this.panel = new GuiButton[] {reset, player, layer, hide, game, time, fog, size, rays};
        for (GuiButton b : this.panel) {
            this.buttonList.add(b);
        }
        this.buttonList.add(new GuiButton(11, this.width / 2 - 75, this.height - 48, 150, 20, "Take Screenshot"));
        this.buttonList.add(new GuiButton(12, this.width / 2 - 75, this.height - 26, 150, 20, I18n.getString("gui.done")));
        this.labels();
        this.showButtons(!this.hidden);
    }

    private void labels() {
        this.panel[1].displayString = "Show Player: " + (McplusIso.showPlayer ? "ON" : "OFF");
        this.panel[2].displayString = "Layer: " + (McplusIso.layer() ? "ON" : "OFF");
        int t = 0;
        for (int i = 0; i < McplusIso.TIMES.length; i++) {
            if (McplusIso.TIMES[i] == McplusIso.time) {
                t = i;
            }
        }
        this.panel[4].displayString = "Game: " + (this.running || !this.canPause() ? "Running" : "Paused");
        this.panel[5].displayString = "Time of Day: " + McplusIso.TIME_NAMES[t];
        this.panel[6].displayString = "Fog: " + (McplusIso.fog == 0 ? "OFF" : McplusIso.fog + "%");
        int n = McplusIso.scale;
        this.panel[8].displayString = "Ray Traced: " + (this.panel[8].enabled && McplusIso.rayTraced ? "ON" : "OFF");
        this.panel[7].displayString = "Size: " + n + "x (" + this.mc.displayWidth * n + "x" + this.mc.displayHeight * n + ")";
    }

    private void showButtons(boolean show) {
        for (Object o : this.buttonList) {
            ((GuiButton) o).drawButton = show;
        }
    }

    private void setHidden(boolean h) {
        this.hidden = h;
        this.hiddenAt = System.currentTimeMillis();
        this.dragButton = -1;
        this.showButtons(!h);
    }

    /** Single player, not opened to others: the game can pause. */
    private boolean canPause() {
        return this.mc.isSingleplayer() && this.mc.getIntegratedServer() != null && !this.mc.getIntegratedServer().getPublic();
    }

    @Override
    public boolean doesGuiPauseGame() {
        return !this.running;
    }

    @Override
    boolean mcplusOwnsBottom() {
        return true;
    }

    @Override
    protected void actionPerformed(GuiButton b) {
        if (b instanceof McplusStepSlider) {
            return; // a click already moved it to where it was clicked
        }
        this.change(b, 1);
    }

    /** A click (dir 1) or right-click (dir -1) on an option: sliders step, Size goes round either way, the rest act. */
    private void change(GuiButton b, int dir) {
        switch (b.id) {
            case 1:
                McplusIso.reset(this.mc);
                break;
            case 2:
                McplusIso.showPlayer = !McplusIso.showPlayer;
                McplusIso.applyPlayer(this.mc);
                break;
            case 3:
                McplusIso.setLayer(this.mc, !McplusIso.layer());
                if (!McplusIso.layer() && b.displayString.endsWith("OFF")) {
                    this.say("Nothing above you to cut away");
                }
                break;
            case 8:
                this.running = !this.running;
                break;
            case 4:
                this.setHidden(true);
                break;
            case 5:
            case 6:
                McplusStepSlider s = (McplusStepSlider) b;
                s.select(Math.max(0, Math.min(s.choices() - 1, s.index() + dir)));
                break;
            case 7:
                int i = 0;
                while (McplusIso.SCALES[i] != McplusIso.scale) {
                    i++;
                }
                int k = McplusIso.SCALES.length;
                McplusIso.scale = McplusIso.SCALES[(i + dir + k) % k];
                break;
            case 11:
                this.shoot();
                break;
            case 9:
                McplusIso.rayTraced = !McplusIso.rayTraced;
                break;
            case 12:
                this.close();
                break;
            default:
                break;
        }
        if (this.mc.currentScreen == this) {
            this.labels();
        }
    }

    private void shoot() {
        if (McplusIso.saving || McplusIso.shot != null) {
            return;
        }
        if (McplusIso.rayTraced && this.panel[8].enabled) {
            this.running &= !this.canPause(); // (nothing may move until it is done)
            McplusIso.startTracing(this.mc, 1.0F);
            return;
        }
        McplusIso.captureWanted = true; // drawn at the start of the next frame, without this screen
        this.say("Saving screenshot...");
    }

    private void say(String m) {
        this.message = m;
        this.messageAt = System.currentTimeMillis();
    }

    private void close() {
        if (this.parent != null) {
            this.mc.displayGuiScreen(this.parent);
        } else {
            this.mc.displayGuiScreen(null);
            this.mc.setIngameFocus();
        }
    }

    @Override
    public void onGuiClosed() {
        McplusIso.exit(this.mc);
    }

    @Override
    protected void keyTyped(char c, int key) {
        if (key == Keyboard.KEY_ESCAPE) {
            if (this.hidden) {
                this.setHidden(false);
            } else {
                this.close();
            }
        } else if (key == Keyboard.KEY_F1) {
            this.setHidden(!this.hidden);
        } else if (key == Keyboard.KEY_Q) {
            McplusIso.step(-1);
        } else if (key == Keyboard.KEY_E) {
            McplusIso.step(1);
        } else if (key == Keyboard.KEY_R) {
            McplusIso.reset(this.mc);
        } else if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_SPACE) {
            this.shoot();
        }
    }

    private GuiButton buttonAt(int x, int y) {
        for (Object o : this.buttonList) {
            GuiButton b = (GuiButton) o;
            if (b.drawButton && x >= b.xPosition && y >= b.yPosition && x < b.xPosition + b.width && y < b.yPosition + b.height) {
                return b;
            }
        }
        return null;
    }

    @Override
    protected void mouseClicked(int x, int y, int button) {
        GuiButton b = this.buttonAt(x, y);
        if (b != null) {
            if (button == 0) {
                super.mouseClicked(x, y, button);
            } else if (button == 1 && b.enabled) { // right click: the option the other way
                this.mc.sndManager.playSoundFX("random.click", 1.0F, 1.0F);
                this.change(b, -1);
            }
        } else if (!GuiScreen.mcplusPadClicking && button >= 0 && button <= 2) {
            this.dragButton = button;
            this.lastPX = McplusMouse.x();
            this.lastPY = McplusMouse.y();
            this.accX = 0.0F;
            this.accY = 0.0F;
            this.tiltFlicked = false;
        }
    }

    @Override
    protected void mouseMovedOrUp(int x, int y, int button) {
        super.mouseMovedOrUp(x, y, button);
        if (button == this.dragButton) {
            this.dragButton = -1;
        }
    }

    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) {
            McplusIso.zoomBy(this.mc, wheel > 0 ? 0.88F : 1.0F / 0.88F);
        }
    }

    // ---- controller: the D-pad picks options (they light up like the console editions), A selects ----

    @Override
    boolean mcplusPadCursor() {
        return !this.hidden;
    }

    @Override
    boolean mcplusOwnSticks() {
        return true;
    }

    @Override
    boolean mcplusPadButton(int b) {
        switch (b) {
            case McplusController.B:
                if (this.hidden) {
                    this.setHidden(false);
                } else {
                    this.close();
                }
                return true;
            case McplusController.Y:
                this.setHidden(!this.hidden);
                return true;
            case McplusController.X:
                McplusIso.reset(this.mc);
                return true;
            case McplusController.BACK:
                precise = !precise;
                McplusUiSound.focus(this.mc);
                return true;
            case McplusController.LB:
                McplusIso.step(-1);
                return true;
            case McplusController.RB:
                McplusIso.step(1);
                return true;
            default:
                return false;
        }
    }

    @Override
    Object[] mcplusPrompts() {
        return null; // drawn by this screen, stacked in the bottom left
    }

    /** Sticks, triggers, keys and mouse drags, every frame. */
    private void steer(float dt) {
        while (!McplusAutoTest.ENABLED && Mouse.next()) { // (the game itself asks only 20 times a second: scrolling came late)
            this.handleMouseInput();
            if (this.mc.currentScreen != this) {
                return;
            }
        }
        McplusIso.ease(dt);
        if (this.dragButton >= 0) {
            if (!Mouse.isButtonDown(this.dragButton)) {
                this.dragButton = -1;
            } else {
                int px = McplusMouse.x();
                int py = McplusMouse.y();
                float dx = px - this.lastPX;
                float dy = py - this.lastPY; // up = positive
                this.lastPX = px;
                this.lastPY = py;
                float h = Math.max(1, this.mc.displayHeight);
                if (this.dragButton == 0) {
                    McplusIso.pan(this.mc, -dx / h, -dy / h); // the world follows the pointer
                } else if (this.dragButton == 1) {
                    // a flick, like the right stick: a step round, or up/down between top down and isometric
                    this.accX += dx;
                    this.accY += dy;
                    float far = h / 12.0F;
                    if (Math.abs(this.accX) >= far && Math.abs(this.accX) > Math.abs(this.accY)) {
                        McplusIso.step(this.accX > 0.0F ? -1 : 1);
                        this.accX = 0.0F;
                        this.accY = 0.0F;
                    } else if (!this.tiltFlicked && Math.abs(this.accY) >= far) {
                        McplusIso.tiltTo(this.accY > 0.0F ? McplusIso.ISO_TILT : McplusIso.TOP_TILT);
                        this.tiltFlicked = true;
                        this.accX = 0.0F;
                    }
                } else if (dx != 0.0F || dy != 0.0F) { // middle: free turn and tilt
                    McplusIso.targetYaw -= dx * 0.3F;
                    McplusIso.yaw = McplusIso.targetYaw;
                    McplusIso.tiltTo(McplusIso.targetPitch + dy * 0.3F);
                    McplusIso.pitch = McplusIso.targetPitch;
                }
            }
        }
        float kx = 0.0F;
        float ky = 0.0F;
        if (!McplusAutoTest.ENABLED) {
            kx = (Keyboard.isKeyDown(Keyboard.KEY_D) ? 1 : 0) - (Keyboard.isKeyDown(Keyboard.KEY_A) ? 1 : 0);
            ky = (Keyboard.isKeyDown(Keyboard.KEY_W) ? 1 : 0) - (Keyboard.isKeyDown(Keyboard.KEY_S) ? 1 : 0);
        }
        if (McplusController.inUse()) {
            float lx = McplusController.leftX();
            float ly = McplusController.leftY();
            kx += lx * Math.abs(lx);
            ky -= ly * Math.abs(ly);
            float rx = McplusController.rightX();
            float ry = McplusController.rightY();
            if (precise) {
                if (rx != 0.0F || ry != 0.0F) {
                    McplusIso.targetYaw += rx * Math.abs(rx) * 120.0F * dt;
                    McplusIso.yaw = McplusIso.targetYaw;
                    McplusIso.tiltTo(McplusIso.targetPitch - ry * Math.abs(ry) * 60.0F * dt); // up: towards top down
                    McplusIso.pitch = McplusIso.targetPitch;
                }
            } else if (!this.flicked && (Math.abs(rx) > 0.7F || Math.abs(ry) > 0.7F)) {
                this.flicked = true;
                if (Math.abs(rx) > Math.abs(ry)) {
                    McplusIso.step(rx > 0.0F ? 1 : -1);
                } else {
                    McplusIso.tiltTo(ry < 0.0F ? McplusIso.TOP_TILT : McplusIso.ISO_TILT);
                }
            } else if (Math.abs(rx) < 0.3F && Math.abs(ry) < 0.3F) {
                this.flicked = false;
            }
            if (McplusController.held(McplusController.LT)) {
                McplusIso.zoomBy(this.mc, (float) Math.exp(dt * 1.6));
            }
            if (McplusController.held(McplusController.RT)) {
                McplusIso.zoomBy(this.mc, (float) Math.exp(-dt * 1.6));
            }
        }
        if (kx != 0.0F || ky != 0.0F) {
            McplusIso.pan(this.mc, kx * 0.6F * dt, ky * 0.6F * dt);
        }
    }

    /** A key cap with its name; returns its width. */
    private int key(int x, int y, String name) {
        int w = this.fontRenderer.getStringWidth(name) + 6;
        drawRect(x, y - 2, x + w, y + 10, 0xFFA0A0A0);
        drawRect(x + 1, y - 1, x + w - 1, y + 9, 0xFF303030);
        this.fontRenderer.drawStringWithShadow(name, x + 3, y, 0xFFFFFF);
        return w + 3;
    }

    private static final String[][] KEYS_LEFT = {
        {"Space", "Take Screenshot"},
        {"Esc", "Back"},
        {"Scroll", "Zoom"},
        {"Middle Drag", "Free Rotate"}};
    private static final String[][] KEYS_RIGHT = {
        {"W A S D", "Left Drag", "Move"},
        {"Q", "E", "Right Drag", "Rotate / Top Down"},
        {"R", "Reset Camera"},
        {"F1", "Hide UI"}};

    /** Key prompt rows stacked up from the bottom, on the left or (right-aligned) on the right. */
    private void keyRows(String[][] rows, boolean right) {
        int y = this.height - McplusController.PROMPT_UP;
        for (int i = 0; i < rows.length; i++) {
            String[] r = rows[i];
            int ry = y - (rows.length - 1 - i) * 14;
            int w = this.fontRenderer.getStringWidth(r[r.length - 1]) + 4;
            for (int j = 0; j < r.length - 1; j++) {
                w += this.fontRenderer.getStringWidth(r[j]) + 9;
            }
            int x = right ? this.width - 10 - w : 10;
            for (int j = 0; j < r.length - 1; j++) {
                x = x + this.key(x, ry, r[j]);
            }
            this.fontRenderer.drawStringWithShadow(r[r.length - 1], x + 4, ry, 0xFFFFFF);
        }
    }

    /** Pad prompt rows stacked up from the bottom, on the left or (right-aligned) on the right. */
    private void padRows(Object[][] rows, boolean right) {
        int y = this.height - McplusController.PROMPT_UP;
        for (int i = 0; i < rows.length; i++) {
            Object[] r = rows[i];
            int w = 0;
            for (int j = 0; j + 1 < r.length; j += 2) {
                String l = (String) r[j + 1];
                w += 16 + (l.isEmpty() ? 2 : this.fontRenderer.getStringWidth(l) + 10);
            }
            McplusController.drawPrompts(this.mc, right ? this.width - w : 10, y - (rows.length - 1 - i) * 16, r);
        }
    }

    private void prompts() {
        if (McplusController.inUse()) {
            this.padRows(new Object[][] {
                {McplusController.STICK_L, "Move"},
                {McplusController.LT, "", McplusController.RT, "Zoom"},
                {McplusController.A, "Select"},
                {McplusController.B, "Back"}}, false);
            this.padRows(new Object[][] {
                {McplusController.STICK_R, precise ? "Rotate / Tilt" : "Rotate / Top Down"},
                {McplusController.BACK, precise ? "Flick Camera" : "Precise Camera"},
                {McplusController.X, "Reset Camera"},
                {McplusController.Y, "Hide UI"}}, true);
        } else {
            this.keyRows(KEYS_LEFT, false);
            this.keyRows(KEYS_RIGHT, true);
        }
    }

    @Override
    public void drawScreen(int mx, int my, float partial) {
        long now = System.nanoTime();
        float dt = this.lastNanos == 0L ? 0.0F : Math.min(0.1F, (now - this.lastNanos) / 1.0E9F);
        this.lastNanos = now;
        this.steer(dt);
        this.labels(); // sliders dragged with the mouse, the size after a window resize
        String done = McplusIso.done;
        if (done != null) {
            McplusIso.done = null;
            this.say(done);
            this.mc.ingameGUI.getChatGUI().printChatMessage(done);
        }
        if (McplusIso.shot != null) {
            this.say(McplusIso.tracing());
        }
        long since = System.currentTimeMillis() - this.messageAt;
        if (this.message != null && (since < 4000L || McplusIso.saving)) {
            int w = this.fontRenderer.getStringWidth(this.message);
            int y = 8;
            drawRect(this.width / 2 - w / 2 - 6, y - 5, this.width / 2 + w / 2 + 6, y + 13, 0xA0000000);
            this.drawCenteredString(this.fontRenderer, this.message, this.width / 2, y, 0xFFFFFF);
        }
        if (this.hidden) {
            long h = System.currentTimeMillis() - this.hiddenAt;
            int a = (int) (255 * Math.min(1.0, (3000L - h) / 500.0));
            if (a > 8) {
                String s = McplusController.inUse() ? "Press B or Y to show the menu" : "Press F1 or Esc to show the menu";
                this.drawCenteredString(this.fontRenderer, s, this.width / 2, this.height - 20, 0xFFFFFF | a << 24);
            }
            return;
        }
        super.drawScreen(mx, my, partial);
        this.prompts();
    }
}
