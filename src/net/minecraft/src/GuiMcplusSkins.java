package net.minecraft.src;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

/**
 * mcplus: Change Skin, like the console editions': the packs across the top, the pack's skins standing in a row
 * with the chosen one big in the middle, its name below. Left/right walks through the skins, LB/RB
 * through the packs; dragging or the right stick turns the figure, right-click or the stick up/down makes it sneak
 * or punch. Up/down goes between the tabs, the skins and the buttons, left/right moves along whichever it is on.
 * With Menu Style LCE the screen is the console's.
 */
public class GuiMcplusSkins extends GuiScreen {
    /** Figures on each side of the middle one. */
    private static final int SIDE = 3;
    private static final int RESCALE_NORMAL = 32826;
    private static final ModelBiped STEVE = new ModelBiped(0.0F);

    private final GuiScreen parent;
    private List<McplusSkins.Pack> packs = new ArrayList<McplusSkins.Pack>();
    private Set<String> favourites;
    private int pack;
    private int at;
    /** Where the row stands now: glides to `at`. */
    private float shown;
    private float turn;
    private float step;
    /** Seconds into the punch. */
    private float punch;
    private long lastFrame;
    private int pressX;
    private int pressY;
    private float dragX;
    /** Left/right changes the pack, not the skin. */
    private boolean onPacks;
    /** The button chosen with the keys or the controller, or -1 (on the skins or tabs). */
    private int onButton = -1;
    /** 0 walking, 1 sneaking, 2 punching. */
    private int pose;
    private boolean flicked;
    private boolean pressed;
    private boolean dragged;
    private long folderState;
    private int ticks;
    private GuiButton select;
    private GuiButton favourite;
    private String account;

    public GuiMcplusSkins(GuiScreen parent) {
        this.parent = parent;
    }

    @Override
    public void initGui() {
        this.buttonList.clear();
        int w = Math.min(100, (this.width - 20) / 4 - 4);
        int x = this.width / 2 - 2 * w - 6;
        int y = this.buttonY();
        this.buttonList.add(this.select = new GuiButton(1, x, y, w, 20, "Select"));
        this.buttonList.add(this.favourite = new GuiButton(2, x + w + 4, y, w, 20, "Favorite"));
        this.buttonList.add(new GuiButton(3, x + 2 * w + 8, y, w, 20, "Add Skins..."));
        this.buttonList.add(new GuiButton(200, x + 3 * w + 12, y, w, 20, I18n.getString("gui.done")));
        if (this.packs.isEmpty()) {
            this.account = this.mc.thePlayer != null ? this.mc.thePlayer.username : this.mc.getSession().getUsername();
            // the account skin may not have been asked for yet (title screen)
            AbstractClientPlayer.getDownloadImageSkin(AbstractClientPlayer.getLocationSkin(this.account), this.account);
            this.folderState = this.readFolderState();
            McplusSkins.reload(this.mc);
            this.list();
            McplusSkins.Skin own = McplusSkins.own(this.mc);
            this.show(own == null ? this.packs.get(0).skins.get(0) : own);
            this.shown = this.at;
        }
        this.buttons();
    }

    private void list() {
        this.packs = new ArrayList<McplusSkins.Pack>(McplusSkins.packs(this.mc));
        this.packs.add(McplusSkins.favouritePack(this.mc));
        this.favourites = McplusSkins.favourites();
    }

    /** Goes to a skin in its own pack. */
    private void show(McplusSkins.Skin s) {
        this.pack = 0;
        this.at = 0;
        for (int i = 0; i < this.packs.size() - 1; i++) {
            if (this.packs.get(i).name.equals(s.pack)) {
                for (int j = 0; j < this.packs.get(i).skins.size(); j++) {
                    if (this.packs.get(i).skins.get(j).name.equals(s.name)) {
                        this.pack = i;
                        this.at = j;
                    }
                }
            }
        }
    }

    private List<McplusSkins.Skin> skins() {
        return this.packs.get(this.pack).skins;
    }

    private McplusSkins.Skin current() {
        return this.skins().isEmpty() ? null : this.skins().get(this.at);
    }

    private boolean wearing(McplusSkins.Skin s) {
        McplusSkins.Skin own = McplusSkins.own(this.mc);
        return own == null ? s.account() : own.id().equals(s.id());
    }

    private void buttons() {
        McplusSkins.Skin s = this.current();
        this.select.enabled = s != null && !this.wearing(s);
        this.select.displayString = s != null && this.wearing(s) ? "Selected" : "Select";
        this.favourite.enabled = s != null;
        this.favourite.displayString = s != null && this.favourites.contains(s.id()) ? "Unfavorite" : "Favorite";
        if (this.onButton >= 0 && !this.chosen().enabled) {
            this.onButton = this.nextButton(this.onButton, 1);
        }
    }

    private void move(int by) {
        int n = this.skins().size();
        if (n < 2 || by == 0) {
            return;
        }
        int to = this.at + by;
        if (n >= this.round()) {
            this.shown -= Math.floorDiv(to, n) * n; // keep gliding the short way round the end
        }
        this.at = Math.floorMod(to, n);
        this.turn = 0.0F;
        McplusUiSound.skinScroll(this.mc);
        this.buttons();
    }

    private void changePack(int by) {
        this.pack = Math.floorMod(this.pack + by, this.packs.size());
        this.at = 0;
        List<McplusSkins.Skin> l = this.skins();
        for (int i = 0; i < l.size(); i++) {
            if (this.wearing(l.get(i))) {
                this.at = i;
            }
        }
        this.shown = this.at;
        this.turn = 0.0F;
        McplusUiSound.tabSwitch(this.mc);
        this.buttons();
    }

    /** Left/right. */
    private void across(int by) {
        if (this.onButton >= 0) {
            this.onButton = this.nextButton(this.onButton, by);
            McplusUiSound.focus(this.mc);
        } else if (this.onPacks) {
            this.changePack(by);
        } else {
            this.move(by);
        }
    }

    /** Up/down: between the tabs, the skins and the buttons. */
    private void upDown(int by) {
        int was = this.onPacks ? 0 : this.onButton < 0 ? 1 : 2, to = Math.max(0, Math.min(2, was + by));
        if (to != was) {
            this.onPacks = to == 0;
            this.onButton = to == 2 ? this.nextButton(-1, 1) : -1;
            McplusUiSound.focus(this.mc);
        }
    }

    private GuiButton chosen() {
        return (GuiButton) this.buttonList.get(this.onButton);
    }

    /** The next button that can be pressed. */
    private int nextButton(int from, int by) {
        int n = this.buttonList.size();
        do {
            from = Math.floorMod(from + by, n);
        } while (!((GuiButton) this.buttonList.get(from)).enabled); // Done always can
        return from;
    }

    private void pose(int to) {
        this.pose = to;
        this.punch = 0.0F; // only the punch starts over: the row goes on walking as it was
    }

    private void wear() {
        McplusSkins.Skin s = this.current();
        if (s != null && !this.wearing(s)) {
            McplusSkins.choose(this.mc, s);
            this.buttons();
        }
    }

    private boolean inFavourites() {
        return this.pack == this.packs.size() - 1;
    }

    private void favour() {
        McplusSkins.Skin s = this.current();
        if (s == null) {
            return;
        }
        McplusSkins.toggleFavourite(s);
        boolean fav = this.inFavourites();
        this.list();
        if (fav) {
            this.stayInFavourites();
        }
        this.buttons();
    }

    private void stayInFavourites() {
        this.pack = this.packs.size() - 1;
        this.at = Math.max(0, Math.min(this.at, this.skins().size() - 1));
        this.shown = this.at;
    }

    @Override
    protected void actionPerformed(GuiButton b) {
        if (b.id == 1) {
            this.wear();
        } else if (b.id == 2) {
            this.favour();
        } else if (b.id == 3) {
            this.openFolder();
        } else if (b.id == 200) {
            this.mc.displayGuiScreen(this.parent);
        }
    }

    private void openFolder() {
        File dir = new File(McplusSkins.folder(this.mc), "My Skins");
        dir.mkdirs();
        GuiMcplusResourcePacks.openFolder(dir);
    }

    /** Select by key, pad or a click on the figure: with the press sound a button would make. */
    private void press() {
        if (this.onButton >= 0) {
            McplusUiSound.press(this.mc);
            this.actionPerformed(this.chosen());
        } else if (this.select.enabled) {
            McplusUiSound.press(this.mc);
            this.wear();
        }
    }

    @Override
    protected void keyTyped(char c, int key) {
        switch (key) {
            case 1:
                this.mc.displayGuiScreen(this.parent);
                break;
            case 203: // arrows
                this.across(-1);
                break;
            case 205:
                this.across(1);
                break;
            case 200:
                this.upDown(-1);
                break;
            case 208:
                this.upDown(1);
                break;
            case 57: // space
                this.pose((this.pose + 1) % 3);
                break;
            case 201:
                this.changePack(-1);
                break;
            case 209:
                this.changePack(1);
                break;
            case 28:
            case 156:
                this.press();
                break;
            case 33: // F
                McplusUiSound.press(this.mc);
                this.favour();
                break;
            default:
        }
    }

    // ---- controller ----

    @Override
    boolean mcplusPadButton(int b) {
        switch (b) {
            case McplusController.A:
                this.press();
                return true;
            case McplusController.X:
                McplusUiSound.press(this.mc);
                this.favour();
                return true;
            case McplusController.LEFT:
                this.across(-1);
                return true;
            case McplusController.RIGHT:
                this.across(1);
                return true;
            case McplusController.UP:
                this.upDown(-1);
                return true;
            case McplusController.DOWN:
                this.upDown(1);
                return true;
            case McplusController.RS:
                this.turn = 0.0F;
                return true;
            case McplusController.LB:
                this.changePack(-1);
                return true;
            case McplusController.RB:
                this.changePack(1);
                return true;
            case McplusController.Y:
                McplusUiSound.press(this.mc);
                this.openFolder();
                return true;
            default:
                return false;
        }
    }

    @Override
    boolean mcplusPadCursor() {
        return false;
    }

    /** Holding a direction steps slowly at first. */
    @Override
    boolean mcplusSlowRepeat() {
        return true;
    }

    @Override
    void mcplusScroll(int notches) {
        // the right stick turns the figure instead
    }

    // ---- mouse ----

    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        if (Mouse.getEventDX() != 0 || Mouse.getEventDY() != 0) {
            this.onButton = -1;
        }
        int w = Mouse.getEventDWheel();
        if (w != 0) {
            this.move(w > 0 ? -1 : 1);
        }
    }

    @Override
    protected void mouseClicked(int x, int y, int button) {
        super.mouseClicked(x, y, button);
        this.onButton = -1;
        boolean room = y > this.roomTop() && y < this.feet() + 4;
        if (button == 1 && room && this.mc.currentScreen == this) {
            this.pose((this.pose + 1) % 3);
        }
        if (button != 0 || this.mc.currentScreen != this) {
            return;
        }
        this.onPacks = false;
        if (this.tabAt(x, y) != 0) {
            this.changePack(this.tabAt(x, y));
        } else if (room) {
            this.pressed = true;
            this.dragged = false;
            this.pressX = x;
            this.dragX = McplusMouse.x() * (float) this.width / this.mc.displayWidth;
            this.pressY = y;
        }
    }

    @Override
    protected void mouseClickMove(int x, int y, int button, long time) {
        if (this.pressed) {
            if (Math.abs(x - this.pressX) + Math.abs(y - this.pressY) > 3) {
                this.dragged = true;
            }
        }
    }

    @Override
    protected void mouseMovedOrUp(int x, int y, int button) {
        super.mouseMovedOrUp(x, y, button);
        if (button != 0 || !this.pressed) {
            return;
        }
        this.pressed = false;
        if (this.dragged || this.current() == null) {
            return;
        }
        // a click: on the middle figure wears it, on another brings it to the middle
        for (int d = 0; d <= this.side(); d++) {
            for (int s = -1; s <= 1; s += 2) {
                if (this.exists(d * s) && Math.abs(x - (this.width / 2.0F + this.place(d * s))) < this.size() * this.scaleAt(d) * 0.55F) {
                    if (d == 0) {
                        this.press();
                    } else {
                        this.move(d * s);
                    }
                    return;
                }
            }
        }
    }

    private boolean exists(int d) {
        int n = this.skins().size();
        return n >= this.round() || this.at + d >= 0 && this.at + d < n;
    }

    // ---- the player's own packs ----

    /** Changes when a file in the skinpacks folder does. */
    private long readFolderState() {
        long h = 7L;
        File[] top = McplusSkins.folder(this.mc).listFiles();
        for (File f : top == null ? new File[0] : top) {
            h = h * 31L + f.getName().hashCode() + f.lastModified() + f.length();
            File[] in = f.isDirectory() ? f.listFiles() : null;
            for (File g : in == null ? new File[0] : in) {
                h = h * 31L + g.getName().hashCode() + g.lastModified() + g.length();
            }
        }
        return h;
    }

    @Override
    public void updateScreen() {
        if (++this.ticks % 30 != 0) {
            return;
        }
        long now = this.readFolderState();
        if (now == this.folderState) {
            return;
        }
        this.folderState = now;
        McplusSkins.Skin s = this.current();
        boolean fav = this.inFavourites();
        McplusSkins.reload(this.mc);
        this.list();
        if (fav) {
            this.stayInFavourites();
        } else if (s != null) {
            this.show(s);
            this.shown = this.at;
        }
        this.buttons();
    }

    // ---- drawing ----

    // Menu Style LCE: the console editions' own layout (SkinSelectMenu1080: places on a 1920x1080 picture, 30 frames a second)
    private static final float[] LCE_X = {0.0F, 328.0F, 593.0F, 807.0F, 980.0F, 1124.0F};
    private static final float[] LCE_SIZE = {1.0F, 0.8F, 0.637F, 0.508F, 0.404F, 0.323F};
    /** Where the feet are. */
    private static final float[] LCE_Y = {657.0F, 616.0F, 581.0F, 554.0F, 532.0F, 515.0F};
    /** A skin slides to the next place in 8 of the console's frames. */
    private static final float SLIDES = 30.0F / 8.0F;
    private static final ResourceLocation[][] LCE_ART = {art(""), art("_selected")};

    private static ResourceLocation[] art(String state) {
        String[] n = {"tabbar", "tabover", "tabnormal", "bottombar"};
        ResourceLocation[] r = new ResourceLocation[n.length];
        for (int i = 0; i < n.length; i++) {
            r[i] = new ResourceLocation("textures/mcplus/lce/skin_" + n[i] + state + ".png");
        }
        return r;
    }

    private static boolean lce() {
        return McplusConsoleUi.lce();
    }

    private int side() {
        return lce() ? 4 : SIDE;
    }

    /** With this many skins or more the row goes round. */
    private int round() {
        return lce() ? 9 : 2 * SIDE + 2;
    }

    private static float along(float[] f, float d) {
        d = Math.min(Math.abs(d), f.length - 1.001F);
        int i = (int) d;
        return f[i] + (f[i + 1] - f[i]) * (d - i);
    }

    /** GUI units per pixel of the 1920x1080 picture; it is centred in windows of another shape. */
    private float s() {
        return Math.min(this.width / 1920.0F, this.height / 1080.0F);
    }

    private float left() {
        return (this.width - 1920.0F * this.s()) / 2.0F;
    }

    private float down(float y) {
        return (this.height - 1080.0F * this.s()) / 2.0F + y * this.s();
    }

    private void picture(ResourceLocation r, float x, float y, float w, float h) {
        this.part(r, x, y, w, h, 0.0F, 1.0F);
    }

    /** In the picture's places; u0 to u1 across. */
    private void part(ResourceLocation r, float x, float y, float w, float h, float u0, float u1) {
        this.mc.getTextureManager().bindTexture(r);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        Tessellator t = Tessellator.instance;
        t.startDrawingQuads();
        t.addVertexWithUV(x, y + h, 0.0, u0, 1.0);
        t.addVertexWithUV(x + w, y + h, 0.0, u1, 1.0);
        t.addVertexWithUV(x + w, y, 0.0, u1, 0.0);
        t.addVertexWithUV(x, y, 0.0, u0, 0.0);
        t.draw();
    }

    /** A console label: the letters three pixels to a dot, centred on x, the top of the capitals at y. */
    private void label(String text, float x, float y, int colour, int shadow, float most) {
        float k = 3.0F;
        int w = this.fontRenderer.getStringWidth(text);
        if (w * k > most) {
            k = Math.max(2.0F, most / w);
            text = this.fontRenderer.trimStringToWidth(text, (int) (most / k));
            w = this.fontRenderer.getStringWidth(text);
        }
        GL11.glPushMatrix();
        GL11.glTranslatef(x - w * k / 2.0F, y, 0.0F);
        GL11.glScalef(k, k, 1.0F);
        if (shadow != 0) {
            this.fontRenderer.drawString(text, 1, 1, shadow);
        }
        this.fontRenderer.drawString(text, 0, 0, colour);
        GL11.glPopMatrix();
    }

    /** A sunk panel: dark above and left, bright below and right. */
    private static void panel(int x, int y, int w, int h, int fill, int dark, int light) {
        drawRect(x, y, x + w, y + h, light);
        drawRect(x, y, x + w - 4, y + h - 4, dark);
        drawRect(x + 4, y + 4, x + w - 4, y + h - 4, fill);
    }

    private void lceWindow(int mx, int my) {
        float s = this.s(), l = this.left();
        ResourceLocation[] a = LCE_ART[this.onPacks ? 1 : 0];
        GL11.glPushMatrix();
        GL11.glTranslatef(l, this.down(0.0F), 0.0F);
        GL11.glScalef(s, s, 1.0F);
        float more = l / s; // a wider window: the bars go on to its edges
        drawRect((int) -more - 2, 180, 1922 + (int) more, 855, 0x94000000);
        this.part(a[3], -more - 2.0F, 852.0F, 1924.0F + 2.0F * more, 30.0F, 0.0F, 1.0F);
        this.picture(a[2], 156.0F, 89.0F, 522.0F, 63.0F);
        this.picture(a[2], 1240.0F, 89.0F, 522.0F, 63.0F);
        this.picture(a[0], 0.0F, 89.0F, 1920.0F, 93.0F);
        if (more > 0.0F) {
            this.part(a[0], -more - 2.0F, 89.0F, more + 2.5F, 93.0F, 0.0F, 0.02F);
            this.part(a[0], 1919.5F, 89.0F, more + 2.5F, 93.0F, 0.98F, 1.0F);
        }
        this.picture(a[1], 677.0F, 74.0F, 564.0F, 87.0F);
        int over = McplusController.padInUse() ? 0 : this.tabAt(mx, my);
        for (int d = -1; d <= 1; d++) {
            String n = this.packs.get(Math.floorMod(this.pack + d, this.packs.size())).name;
            n = n.equals(McplusSkins.DEFAULT_PACK) ? "No Pack: Default Skins" : n;
            int c = d == 0 ? this.onPacks ? 0xFF141414 : 0xFF2C2C2C : over == d ? 0xFFFFFFFF : this.onPacks ? 0xFF3C3C3C : 0xFF5C5C5C;
            this.label(n, d < 0 ? 417.0F : d == 0 ? 959.0F : 1501.0F, d == 0 ? this.onPacks ? 102.0F : 106.0F : 109.0F, c, 0, d == 0 ? 530.0F : 490.0F);
        }
        GL11.glPopMatrix();
    }

    private void lceCaption(McplusSkins.Skin s) {
        GL11.glPushMatrix();
        GL11.glTranslatef(this.left(), this.down(0.0F), 0.0F);
        GL11.glScalef(this.s(), this.s(), 1.0F);
        if (this.wearing(s)) {
            GL11.glEnable(GL11.GL_BLEND);
            panel(796, 679, 326, 43, 0xCC0E5F86, 0x66184A60, 0xC0808A88);
            this.label("Selected", 959.0F, 690.0F, 0xFFE8EEF0, 0xFF2A3A40, 310.0F);
        }
        if (!this.onPacks && this.onButton < 0) {
            drawRect(657, 737, 1263, 823, 0xFFE7E512);
        }
        panel(661, 741, 598, 78, 0xFFA7A6A6, 0xFF3A383C, 0xFFFFFFFF);
        int text = this.onPacks ? 0xFFD3D2D2 : 0xFFFFFFFF, shadow = this.onPacks ? 0xFF737272 : 0xFF3F3F3F;
        String name = s.account() ? "Auto Selected" : s.name;
        String second = s.account() ? this.account : s.shape == null ? "" : s.shape.theme;
        this.label(name, 960.0F, 754.0F, text, shadow, 540.0F);
        this.label(second, 960.0F, 784.0F, text, shadow, 560.0F);
        if (this.favourites.contains(s.id())) {
            GL11.glTranslatef(674.0F, 753.0F, 0.0F);
            GL11.glScalef(3.0F, 3.0F, 1.0F);
            star(0, 0);
        }
        GL11.glPopMatrix();
    }

    /** -1 or 1 for the tab of the pack before or after, else 0. */
    private int tabAt(int mx, int my) {
        if (lce()) {
            float x = (mx - this.left()) / this.s(), y = (my - this.down(0.0F)) / this.s();
            return y < 89.0F || y >= 160.0F ? 0 : x >= 156.0F && x < 677.0F ? -1 : x >= 1241.0F && x < 1762.0F ? 1 : 0;
        }
        int w = this.tabW(), x = mx - this.width / 2;
        return my < this.tabY() || my >= this.tabY() + 20 || Math.abs(x) >= w * 3 / 2 + 8 ? 0 : x < -w / 2 ? -1 : x >= w / 2 ? 1 : 0;
    }

    private int tabY() {
        return Math.max(8, this.height / 20);
    }

    private int tabW() {
        return Math.min(150, (this.width - 24) / 3);
    }

    /** Top of the space for the skins. */
    private int roomTop() {
        return lce() ? (int) this.down(182.0F) : this.tabY() + 20;
    }

    /** Where the middle figure stands. */
    private float feet() {
        return lce() ? this.down(LCE_Y[0]) : this.height - 80;
    }

    private float feetAt(float d) {
        if (lce()) {
            return this.down(along(LCE_Y, d));
        }
        return this.feet() - (1.0F - Math.max(0.0F, 1.0F - Math.abs(d))) * this.size() * 0.12F;
    }

    /** GUI units per block of the middle figure (a player is 1.875 blocks high here). */
    private float size() {
        if (lce()) {
            return 197.0F * this.s();
        }
        return Math.min((this.feet() - this.tabY() - 34) / 2.0F, this.width * 0.16F);
    }

    /** How big a figure is d places from the middle. */
    private float scaleAt(float d) {
        if (lce()) {
            return along(LCE_SIZE, d);
        }
        d = Math.abs(d);
        return d < 1.0F ? 1.0F - 0.38F * d : Math.max(0.3F, 0.62F - 0.08F * (d - 1.0F));
    }

    /** How far from the middle the figure d places along stands. */
    private float place(float d) {
        if (lce()) {
            return Math.signum(d) * this.s() * along(LCE_X, d);
        }
        float a = Math.abs(d);
        float s = this.size();
        return Math.signum(d) * (Math.min(a, 1.0F) * s * 1.05F + Math.max(0.0F, a - 1.0F) * s * 0.72F);
    }

    @Override
    public void drawScreen(int mx, int my, float partial) {
        McplusUiSound.skinTick(this.mc);
        if (!lce() || this.mc.theWorld == null) {
            this.drawDefaultBackground(); // the console editions leave the world as it is behind this screen
        }
        long now = System.nanoTime();
        float dt = this.lastFrame == 0L ? 0.0F : Math.min(0.1F, (now - this.lastFrame) / 1.0E9F);
        this.lastFrame = now;
        float way = this.at - this.shown;
        if (lce()) {
            float go = dt * SLIDES * Math.max(1.0F, Math.abs(way)); // further behind (held stick): faster
            this.shown = Math.abs(way) <= go ? this.at : this.shown + Math.signum(way) * go;
        } else {
            this.shown += way * (1.0F - (float) Math.exp(-dt * 14.0F));
        }
        this.step += dt;
        this.punch += dt;
        boolean pad = McplusController.padInUse();
        if (pad) {
            if (Math.abs(McplusController.rightX()) > 0.1F) {
                this.turn += McplusController.rightX() * 220.0F * dt;
            }
            float up = McplusController.rightY();
            if (Math.abs(up) > 0.6F && Math.abs(McplusController.rightX()) < 0.5F) {
                if (!this.flicked) {
                    this.flicked = true;
                    int to = up > 0.0F ? 1 : 2; // down sneaks, up punches; again stops
                    this.pose(this.pose == to ? 0 : to);
                }
            } else if (Math.abs(up) < 0.3F) {
                this.flicked = false;
            }
        }
        if (this.pressed && this.dragged) {
            // every frame, to the pixel (clicks are only looked at 20 times a second)
            float x = McplusMouse.x() * (float) this.width / this.mc.displayWidth;
            this.turn += (x - this.dragX) * 2.0F;
            this.dragX = x;
        }
        if (lce()) {
            this.lceWindow(mx, my);
        } else {
            // a dark band behind the figures, like the console editions' window
            drawRect(0, this.tabY() + 10, this.width, (int) this.feet() + 30, 0x90000000);
            this.tabs(mx, my);
        }
        McplusSkins.Skin s = this.current();
        if (s == null) {
            this.drawCenteredString(this.fontRenderer, "No favorites yet. Choose Favorite on a skin you like.", this.width / 2, (this.roomTop() + (int) this.feet()) / 2, 0xC0C0C0);
        } else {
            this.figures();
            if (lce()) {
                this.lceCaption(s);
            } else {
                this.caption(s);
            }
        }
        if (this.onButton >= 0) { // lit as if the mouse were on it
            mx = this.chosen().xPosition + 2;
            my = this.chosen().yPosition + 2;
        } else if (pad) {
            mx = my = -1;
        }
        super.drawScreen(mx, my, partial);
        if (pad) {
            this.prompts(s);
        }
    }

    private void tabs(int mx, int my) {
        int w = this.tabW();
        int y = this.tabY();
        for (int d = -1; d <= 1; d++) {
            int x = this.width / 2 - w / 2 + d * (w + 4);
            String name = this.packs.get(Math.floorMod(this.pack + d, this.packs.size())).name;
            boolean over = d != 0 && !McplusController.padInUse() && mx >= x && mx < x + w && my >= y && my < y + 20;
            GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
            GuiSlot.mcplusButton(this.mc, x, y, w, 20, d == 0 || over);
            String t = this.fontRenderer.trimStringToWidth(name, w - 22);
            this.drawCenteredString(this.fontRenderer, t, x + w / 2, y + 6, d == 0 ? this.onPacks ? McplusConsoleUi.ARROW : McplusConsoleUi.NAME_LIT : 0xA0A0A0);
            if (d != 0) {
                this.drawString(this.fontRenderer, d < 0 ? "<" : ">", d < 0 ? x + 5 : x + w - 10, y + 6, this.onPacks ? McplusConsoleUi.ARROW : 0xE0E0E0);
            }
        }
    }

    private void caption(McplusSkins.Skin s) {
        int y = (int) this.feet() + 6;
        int w = this.fontRenderer.getStringWidth(s.name);
        this.drawCenteredString(this.fontRenderer, s.name, this.width / 2, y, 0xFFFFFF);
        if (this.favourites.contains(s.id())) {
            star(this.width / 2 - w / 2 - 13, y - 1);
        }
        String note = this.wearing(s) ? "Selected" : (this.at + 1) + " / " + this.skins().size();
        if (s.shape != null && !s.shape.theme.isEmpty()) {
            note = s.shape.theme + "  -  " + note;
        }
        this.drawCenteredString(this.fontRenderer, note, this.width / 2, y + 12, this.wearing(s) ? 0x80FF80 : 0x909090);
    }

    /** A small yellow star, 9x9. */
    private static void star(int x, int y) {
        int[][] rows = {{4, 5}, {4, 5}, {3, 6}, {0, 9}, {1, 8}, {2, 7}, {2, 7}, {1, 4, 5, 8}, {1, 3, 6, 8}};
        for (int i = 0; i < rows.length; i++) {
            for (int j = 0; j < rows[i].length; j += 2) {
                drawRect(x + rows[i][j], y + i, x + rows[i][j + 1], y + i + 1, McplusConsoleUi.ARROW);
            }
        }
    }

    private void figures() {
        List<McplusSkins.Skin> l = this.skins();
        int n = l.size();
        int side = this.side();
        GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glDepthMask(true);
        GL11.glEnable(GL11.GL_COLOR_MATERIAL);
        GL11.glPushMatrix();
        GL11.glRotatef(135.0F, 0.0F, 1.0F, 0.0F);
        RenderHelper.enableStandardItemLighting();
        GL11.glPopMatrix();
        GL11.glEnable(RESCALE_NORMAL);
        int from = (int) Math.floor(this.shown) - side;
        for (int i = from; i <= from + 2 * side + 1; i++) {
            float d = i - this.shown;
            if (n < this.round() && (i < 0 || i >= n) || Math.abs(d) > side + (lce() ? 0.99F : 0.5F)) {
                continue;
            }
            int k = Math.floorMod(i, n);
            float near = Math.max(0.0F, 1.0F - Math.abs(d));
            // the console's others look towards the middle, half sideways
            float facing = lce() ? (d < 0.0F ? 45.0F : -45.0F) * Math.min(1.0F, Math.abs(d)) : 0.0F;
            this.figure(l.get(k), this.width / 2.0F + this.place(d), this.feetAt(d),
                this.size() * this.scaleAt(d), 60.0F + 120.0F * near, (k == this.at ? this.turn : 0.0F) + facing, near, k == this.at ? this.pose : 0);
        }
        GL11.glDisable(RESCALE_NORMAL);
        GL11.glDisable(GL11.GL_COLOR_MATERIAL);
        RenderHelper.disableStandardItemLighting();
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glEnable(GL11.GL_CULL_FACE);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }

    /** One skin standing at x, y (its feet), size GUI units per block. near: 1 in the middle, 0 at the sides. pose: 0 walks, 1 sneaks, 2 punches. */
    private void figure(McplusSkins.Skin s, float x, float y, float size, float z, float turn, float near, int pose) {
        ModelBiped m;
        ResourceLocation skin;
        ResourceLocation cape = null;
        boolean voxels = McplusOptions.skin3d && near > 0.5F;
        if (s.account()) {
            skin = AbstractClientPlayer.getLocationSkin(this.account);
            m = McplusSkinModels.get(this.account, mcplus.Skins.slim(this.account), voxels);
        } else {
            McplusSkins.Look l = s.look();
            if (l == null) {
                return;
            }
            skin = l.skin;
            cape = l.cape;
            m = McplusSkinModels.get(l.key, l.slim, voxels);
        }
        if (m == null) {
            m = STEVE; // still downloading
        }
        this.mc.getTextureManager().bindTexture(skin);
        GL11.glPushMatrix();
        GL11.glTranslatef(x, y, z);
        GL11.glScalef(-size, size, size);
        GL11.glRotatef(180.0F, 0.0F, 0.0F, 1.0F);
        GL11.glRotatef(180.0F - (lce() ? 0.0F : 20.0F * near) - turn, 0.0F, 1.0F, 0.0F);
        GL11.glScalef(-0.9375F, -0.9375F, 0.9375F);
        GL11.glTranslatef(0.0F, -24.0F * 0.0625F - 0.0078125F + (pose == 1 ? 0.1875F : 0.0F), 0.0F);
        GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glEnable(GL11.GL_ALPHA_TEST);
        float bright = lce() ? 1.0F : 0.45F + 0.55F * near;
        GL11.glColor4f(bright, bright, bright, 1.0F);
        m.isRiding = false;
        m.isSneak = pose == 1;
        m.isChild = false;
        m.aimedBow = false;
        m.heldItemLeft = m.heldItemRight = 0;
        m.onGround = pose == 2 ? this.punch / 0.3F % 1.0F : 0.0F; // as fast as in the game (6 ticks)
        if (lce()) {
            m.render(null, this.step * 8.6F, 0.13F, this.step * 20.0F, 0.0F, 0.0F, 0.0625F); // all of them, small steps
        } else {
            // the one in the middle walks on the spot, the others stand still
            m.render(null, this.step * 6.0F, 0.6F * near, this.step * 20.0F, 0.0F, 0.0F, 0.0625F);
        }
        m.isSneak = false;
        m.onGround = 0.0F;
        if (cape != null) {
            this.mc.getTextureManager().bindTexture(cape);
            GL11.glPushMatrix();
            GL11.glTranslatef(0.0F, 0.0F, 0.125F);
            GL11.glRotatef(6.0F + 14.0F * near + (pose == 1 ? 25.0F : 0.0F), 1.0F, 0.0F, 0.0F);
            GL11.glRotatef(180.0F, 0.0F, 1.0F, 0.0F);
            m.renderCloak(0.0625F);
            GL11.glPopMatrix();
        }
        GL11.glPopMatrix();
    }

    /** The buttons, above the line of the controller's prompts. */
    private int buttonY() {
        return lce() ? Math.min(this.height - 40, (int) this.down(882.0F) + 4) : this.height - 44;
    }

    /** A and B at the left edge, X and Y at the right (this screen draws its own). */
    private void prompts(McplusSkins.Skin s) {
        boolean fav = s != null && this.favourites.contains(s.id());
        int[] b = {McplusController.A, McplusController.B, McplusController.X, McplusController.Y};
        String[] t = {"Select", "Back", fav ? "Unfavorite" : "Favorite", "Skins Folder"};
        int y = (this.buttonY() + 20 + this.height) / 2 - 4;
        McplusController.drawPrompts(this.mc, 10, y, b[0], t[0], b[1], t[1]);
        int w = 16 + this.fontRenderer.getStringWidth(t[2]) + 10 + 16 + this.fontRenderer.getStringWidth(t[3]);
        McplusController.drawPrompts(this.mc, this.width - 10 - w, y, b[2], t[2], b[3], t[3]);
    }

    // ---- self-test ----

    /** Goes to a pack and skin by number. */
    void testShow(int pack, int skin) {
        this.pack = Math.floorMod(pack, this.packs.size());
        this.at = Math.floorMod(skin, Math.max(1, this.skins().size()));
        this.shown = this.at;
        this.buttons();
    }

    /** 0 tabs, 1 skins, 2 and up the buttons. */
    int testLevel() {
        return this.onPacks ? 0 : this.onButton < 0 ? 1 : 2 + this.onButton;
    }

    int testPose() {
        return this.pose;
    }

    McplusSkins.Skin testCurrent() {
        return this.current();
    }

    int testSkins() {
        return this.skins().size();
    }

    int testPacks() {
        return this.packs.size();
    }
}
