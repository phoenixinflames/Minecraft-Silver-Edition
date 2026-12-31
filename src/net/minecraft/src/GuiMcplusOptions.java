package net.minecraft.src;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

/**
 * mcplus: a two-column options page built from McplusOption entries. Left click cycles forward,
 * right click backwards; hover for a description; scrolls with the mouse wheel when the page is
 * taller than the screen.
 */
public class GuiMcplusOptions extends GuiScreen {
    protected final GuiScreen parent;
    protected final String title;
    /** A line of text under the title, or null. */
    String note;
    protected final List<McplusOption> options;
    private final List<OptButton> optButtons = new ArrayList<OptButton>();
    private float scroll;
    private float scrollTarget;
    private long lastNanos;
    private int hoverX;
    private int hoverY;
    private long hoverSince;

    public GuiMcplusOptions(GuiScreen parent, String title, List<McplusOption> options) {
        this.parent = parent;
        this.title = title;
        this.options = options;
    }

    public GuiMcplusOptions(GuiScreen parent, String title, McplusOption... options) {
        this(parent, title, Arrays.asList(options));
    }

    // ---- Settings Layout: Side Panel

    private static final java.util.function.Function<GuiScreen, GuiScreen> GENERAL = p -> new GuiOptions(p, Minecraft.getMinecraft().gameSettings),
        CHAT = p -> new ScreenChatOptions(p, Minecraft.getMinecraft().gameSettings), SOUND = McplusSounds::page, DISPLAY = McplusOptionPages::display,
        PERFORMANCE = McplusOptionPages::performance, GRAPHICS = McplusOptionPages::graphics, EFFECTS = McplusOptionPages::effects,
        SHADERS = McplusOptionPages::shaders, MISC = McplusOptionPages::misc;
    /** The tabs on the left: name, title, how it is opened, then its settings in groups (name of the group, settings by label or language key). */
    static final Object[][] SIDE = {
        {"General", null, GENERAL, "Controls and View|options.fov|options.sensitivity|options.invertMouse|options.controls", "Game|options.difficulty|Change Skin...|options.resourcepack",
            "Video|Graphics Preset|Reset Video Settings"},
        {"Sound", "Sound Settings", SOUND, "Volume|options.music|options.sound|Blocks|Players|Hostile Mobs|Friendly Mobs|Ambient|Weather|Jukebox and Notes|Menu Sounds",
            "Music|Music Frequency|Menu Music|New Music|Gamemode Music", "Other|Console Sounds|Mute in Background"},
        {"Display", "Display Settings", DISPLAY, "Window|Window|Resolution|GUI Scale|Borderless Adaptive Sync", "Frame Rate|Max Framerate|Low Latency VSync|FPS Overlay",
            "Picture|options.gamma|Gamma|options.viewBobbing|Vignette|options.serverTextures"},
        {"Performance", "Performance Settings", PERFORMANCE, "Distance|options.renderDistance|Simulation Distance", "Chunks|Background Chunk Building|Chunk Loading|Nearest Chunks First|Vertex Buffers",
            "Culling|Entity Culling|Cave Culling", "Saving|Autosave"},
        {"Graphics", "Graphics Settings", GRAPHICS, "Lighting|Smooth Lighting|Coloured Lighting|Colour Intensity|Dynamic Lights",
            "Blocks and Textures|options.graphics|options.mcplus.biomeBlend|Better Grass|Natural Textures|Connected Textures|Animated Textures", "Smoothing|Antialiasing|Mipmaps", "Mobs|Mob Distance"},
        {"Sky & Effects", "Sky & Effects", EFFECTS, "Sky and Clouds|Sky|Smooth Sky Transitions|Clouds|Cloud Distance|Cloud Height", "Fog|Fog Start|Fog Style",
            "Weather and Particles|Weather|options.particles|Ambient Particles", "Chunks|Chunk Fade-In"},
        {"Shaders", "Shaders", SHADERS, "Shader Pack|Shaders|Shader Packs|Advanced Options...", "Quality|Shadows|Upscaling|Render Scale"},
        {"Chat & Online", null, CHAT, "Chat|options.chat.visibility|options.chat.color|options.chat.links|options.chat.links.prompt",
            "Look and Size|options.chat.opacity|Background Opacity|options.chat.scale|options.chat.width|options.chat.height.focused|options.chat.height.unfocused|HUD Over Chat",
            "Bubbles and Sounds|Speech Bubbles|Hide Chat in Bubbles|My Chat Sound|Chat Sound Volume", "Multiplayer|Player Locator Bar|Host World Service|options.showCape"},
        {"Misc Settings", "Misc Settings", MISC, "Menus|Menu Style|Menu Background|Settings Layout|Check for Updates|World Sync", "Look|Quick Settings|Beta Grass Colours|Alpha Stars|Beta Chests|Beta Lighting|Stepped Daylight|Dynamic Ore Lighting|Void Fog|Underwater Overlay|Low Fire Overlay",
            "Screen|Hotbar Height|Fading Hotbar|Paperdoll|Name Tags|Inventory Sorting", "Players and Mobs|3D Skin Layers|3D Skin Depth|3D Held Torch|Modern Horse Model|Riding Hand Fix"}};
    private static final int SIDE_W = 104, HELP_H = 50, PANEL_TOP = 22;
    private int sideX, listX, listW, rowW;
    /** Names of the groups, by the setting they stand above. */
    private final java.util.Map<Integer, String> heads = new java.util.HashMap<Integer, String>();

    private boolean panel() {
        return McplusOptions.panelMenus && this.width >= 320;
    }

    private static boolean lce() {
        return McplusOptions.menuPanorama;
    }

    /** Room between a window's edge and what is in it: the same in both menu styles, so nothing moves between them. */
    private static int pad() {
        return 7;
    }

    private int floor() {
        return this.height - 6 - mcplusPadLift();
    }

    /** The tab this page is; -1: none. */
    private int ownSide() {
        for (int i = 0; i < SIDE.length; i++) {
            if (i == 0 ? this instanceof GuiOptions || this instanceof GuiVideoSettings : SIDE[i][1] == null ? this instanceof ScreenChatOptions : this.title.equals(SIDE[i][1])) {
                return i;
            }
        }
        return -1;
    }

    /** The tab this page is, or is reached from; -1: none. */
    private int side() {
        int own = this.ownSide();
        return own >= 0 ? own : this.parent instanceof GuiMcplusOptions ? ((GuiMcplusOptions) this.parent).side() : -1;
    }

    /** The tab was just opened with the pad: it stays chosen on the new page. */
    private static boolean padTab;

    private void openSide(int i) {
        GuiScreen out = this;
        while (out instanceof GuiMcplusOptions) {
            out = ((GuiMcplusOptions) out).parent;
        }
        padTab = true;
        this.mc.gameSettings.saveOptions();
        this.mc.displayGuiScreen(((java.util.function.Function<GuiScreen, GuiScreen>) SIDE[i][2]).apply(out));
    }

    /** The page's own settings in their groups, without links to pages that have a tab; General has Video's too. */
    private List<McplusOption> sideOptions() {
        List<McplusOption> all = new ArrayList<McplusOption>(this.options), left = new ArrayList<McplusOption>(), out = new ArrayList<McplusOption>();
        if (this instanceof GuiOptions) {
            all.addAll(McplusOptionPages.video());
        }
        for (McplusOption o : all) {
            GuiScreen page = o.searchInside ? o.pageOpen.apply(this) : null;
            if (!(page instanceof GuiVideoSettings) && !(page instanceof GuiMcplusOptions && ((GuiMcplusOptions) page).side() != this.side())) {
                left.add(o);
            }
        }
        for (int g = 3, own = this.ownSide(); own >= 0 && g < SIDE[own].length; g++) {
            String[] names = ((String) SIDE[own][g]).split("\\|");
            for (int i = 1; i < names.length; i++) {
                for (McplusOption o : left) {
                    if (o.label.equals(names[i]) || o.label.equals(I18n.getString(names[i]))) {
                        if (!this.heads.containsValue(names[0])) {
                            this.heads.put(out.size(), names[0]);
                        }
                        out.add(o);
                        left.remove(o);
                        break;
                    }
                }
            }
        }
        if (!left.isEmpty() && !out.isEmpty()) {
            this.heads.put(out.size(), "More");
        }
        out.addAll(left);
        return out;
    }

    /** Self-test: takes the scroll bar to the bottom with the mouse; what's wrong, or nothing. */
    String testBar() {
        int[] b = this.bar();
        this.mouseClicked(b[0] + 5, b[3] + 5, 0);
        boolean stays = this.scroll == 0.0F;
        this.dragBar(this.height);
        this.mouseMovedOrUp(0, 0, 0);
        return this.maxScroll() == 0 ? "" : !stays ? "the scroll bar jumped when taken" : this.scroll != this.maxScroll() || !Float.isNaN(this.barHeld) ? "the scroll bar did not reach the bottom" : "";
    }

    /** Self-test: this tab's settings that are in no group. */
    int testUngrouped() {
        this.heads.clear();
        int n = this.sideOptions().size();
        for (java.util.Map.Entry<Integer, String> e : this.heads.entrySet()) {
            if (e.getValue().equals("More")) {
                return n - e.getKey();
            }
        }
        return 0;
    }

    private void panelLayout() {
        int all = Math.min(this.width - 12, 640), p = pad();
        this.sideX = (this.width - all) / 2;
        this.listX = this.sideX + SIDE_W + 4 + p;
        this.listW = all - SIDE_W - 4 - 2 * p;
        int y = this.top() - Math.round(this.scroll), n = 0;
        for (int i = 0; i < this.optButtons.size(); i++) {
            OptButton b = this.optButtons.get(i);
            b.displayString = b.opt.text(this.mc);
            b.enabled = b.opt.usable == null || b.opt.usable.getAsBoolean();
            if (this.heads.containsKey(i)) {
                y += 18;
                n = 0;
            }
            this.rowW = this.listW - (this.maxScroll() > 0 ? 13 : 0);
            b.width = Math.max(84, Math.min(170, this.rowW * 45 / 100)); // the button or slider only: the name beside it can't be clicked
            b.xPosition = this.listX + this.rowW - b.width - 2;
            b.yPosition = y + 1;
            b.dark = n++ % 2 == 0;
            b.drawButton = this.inList(b);
            y += 22;
        }
        int step = this.sideStep();
        for (Object o : this.buttonList) {
            if (o instanceof McplusTab) {
                McplusTab b = (McplusTab) o;
                b.xPosition = this.sideX + p;
                b.width = SIDE_W - 2 * p;
                b.height = step - 2;
                b.yPosition = b.id == 200 ? this.floor() - p - b.height : PANEL_TOP + p + (b.id - 300) * step;
            }
        }
    }

    /** How far apart the tabs are: they, the search box and Done fit, with the pad's prompts too. */
    private int sideStep() {
        return Math.min(22, (this.height - 18 - PANEL_TOP - 2 * pad()) / (SIDE.length + 2));
    }

    /** Some of it shows in the list. */
    private boolean inList(OptButton b) {
        return b.yPosition + 20 > this.top() && b.yPosition < this.bottom();
    }

    /** A window: a light grey one like the console editions', or darkened dirt like vanilla's lists. */
    private void window(int x, int y, int w, int h, float moved) {
        if (lce()) {
            McplusConsoleUi.panel(x, y, w, h);
            return;
        }
        drawRect(x - 1, y - 1, x + w + 1, y + h + 1, 0xFF000000);
        this.mc.getTextureManager().bindTexture(optionsBackground);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        Tessellator t = Tessellator.instance;
        t.startDrawingQuads();
        t.setColorOpaque_I(0x383838);
        t.addVertexWithUV(x, y + h, 0.0, x / 32.0F, (y + h + moved) / 32.0F);
        t.addVertexWithUV(x + w, y + h, 0.0, (x + w) / 32.0F, (y + h + moved) / 32.0F);
        t.addVertexWithUV(x + w, y, 0.0, (x + w) / 32.0F, (y + moved) / 32.0F);
        t.addVertexWithUV(x, y, 0.0, x / 32.0F, (y + moved) / 32.0F);
        t.draw();
    }

    private void drawPanel() {
        int p = pad(), floor = this.floor(), w = this.listW + 2 * p;
        this.window(this.sideX, PANEL_TOP, SIDE_W, floor - PANEL_TOP, 0.0F);
        this.window(this.listX - p, PANEL_TOP, w, floor - HELP_H - 4 - PANEL_TOP, this.scroll - this.glide);
        this.window(this.listX - p, floor - HELP_H, w, HELP_H, 0.0F);
        this.drawPanelHelp(this.listX - p + 7, floor - HELP_H + 6, w - 14);
    }

    /** What the setting under the pointer does, under the list (smaller when it's long). */
    private void drawPanelHelp(int x, int y, int w) {
        OptButton h = this.hovered();
        StringBuilder text = new StringBuilder();
        if (h != null) {
            for (String s : h.opt.help) {
                text.append(text.length() == 0 ? "" : " ").append(s);
            }
            McplusTab.text(this.fontRenderer, GuiButton.mcplusNoDots(h.opt.label), x, y, w, 0.0F, lce() ? 0x202020 : 0xFFFFA0, !lce());
        } else if (this.note != null) {
            text.append(this.note);
        }
        for (float k = 1.0F; text.length() > 0; k -= 0.125F) {
            List<String> lines = this.fontRenderer.listFormattedStringToWidth(text.toString(), (int) (w / k));
            if (k > 0.5F && lines.size() * 10 * k > HELP_H - 22) {
                continue;
            }
            GL11.glPushMatrix();
            GL11.glTranslatef(x, y + 11.0F, 0.0F);
            GL11.glScalef(k, k, 1.0F);
            for (int i = 0; i < lines.size(); i++) {
                this.fontRenderer.drawString(lines.get(i), 0, i * 10, lce() ? McplusConsoleUi.TEXT : 0xC0C0C0, !lce());
            }
            GL11.glPopMatrix();
            return;
        }
    }

    /** The name of a group between two lines. */
    private void drawHead(String name, int y, int w) {
        int tw = this.fontRenderer.getStringWidth(name), mid = this.listX + w / 2, l = lce() ? 0xFF8B8B8B : 0xFF707070;
        for (int side = 0; side < 2; side++) {
            int a = side == 0 ? this.listX + 2 : mid + tw / 2 + 6, b = side == 0 ? mid - tw / 2 - 6 : this.listX + w - 2;
            drawRect(a, y + 8, b, y + 9, l);
            drawRect(a, y + 9, b, y + 10, lce() ? 0xFFFFFFFF : 0xFF000000);
        }
        McplusTab.text(this.fontRenderer, name, mid, y + 5, w, 0.5F, lce() ? 0x202020 : 0xFFFFFF, !lce());
    }

    // ---- The pad in a list longer than its window, and between it and the tabs

    /** How far the list still has to slide after the pad moved it: it is already there for clicks. */
    private float glide;
    /** The column the pad is in (two columns of settings): kept while it passes a long bar. */
    private int padX;

    private void padPick(GuiButton b) {
        if (b instanceof OptButton) {
            float to = this.scroll + mcplusRevealDelta(b.yPosition, 20, this.top(), this.bottom());
            to = b == this.optButtons.get(0) ? 0.0F : Math.max(0.0F, Math.min(this.maxScroll(), to));
            this.glide += to - this.scroll;
            this.scroll = this.scrollTarget = to;
            this.layout();
        }
        McplusController.pointAt(this, padTarget(b));
    }

    private static int[] padTarget(GuiButton b) {
        return new int[] {b.xPosition + b.width / 2, b.yPosition + b.height / 2, b.xPosition, b.yPosition, b.width, b.height};
    }

    private GuiButton tab(int i) {
        for (Object o : this.buttonList) {
            if (((GuiButton) o).id == 300 + i) {
                return (GuiButton) o;
            }
        }
        return null;
    }

    /** The setting the pad goes to: the nearest row above or below, or beside it; null: none. */
    private OptButton padNext(OptButton from, int dx, int dy) {
        OptButton best = null;
        int far = Integer.MAX_VALUE;
        for (OptButton b : this.optButtons) {
            int along = dy != 0 ? (b.yPosition - from.yPosition) * dy : b.yPosition == from.yPosition ? (b.xPosition - from.xPosition) * dx : 0;
            int score = along * 1000 + (dy != 0 ? Math.abs(b.xPosition - this.padX) : 0);
            if (b.enabled && along > 0 && score < far) {
                far = score;
                best = b;
            }
        }
        return best;
    }

    /** The D-pad (or the stick as one) among the settings and tabs; false: nothing is chosen yet. */
    private boolean padMove(int dir) {
        int[] r = McplusController.selected();
        if (r == null) {
            return false;
        }
        GuiButton at = null;
        for (Object o : this.buttonList) {
            GuiButton b = (GuiButton) o;
            if (b.mcplusHas(r[0] + r[2] / 2, r[1] + r[3] / 2)) {
                at = b;
                break;
            }
        }
        int dx = dir == McplusController.LEFT ? -1 : dir == McplusController.RIGHT ? 1 : 0, dy = dir == McplusController.UP ? -1 : dir == McplusController.DOWN ? 1 : 0;
        GuiButton to = null;
        if (at instanceof OptButton) {
            this.padX = dx == 0 && at.width >= 310 ? this.padX : at.xPosition;
            to = this.padNext((OptButton) at, dx, dy);
            if (to == null && this.panel() && dx < 0) {
                to = this.tab(Math.max(0, this.side()));
            } else if (to == null && !this.panel() && dy > 0) {
                to = this.done;
            } else if (to != null && dx != 0) {
                this.padX = to.xPosition;
            }
        } else if (at != null && this.panel()) {
            if (dx > 0) {
                for (int i = this.optButtons.size() - 1; i >= 0; i--) {
                    to = this.optButtons.get(i).enabled ? this.optButtons.get(i) : to;
                }
            } else if (dy != 0) {
                int i = (at == this.done ? SIDE.length : at.id - 300) + dy;
                to = i == SIDE.length ? this.done : i < 0 || i > SIDE.length ? null : this.tab(i);
            }
        } else if (at == this.done && dy < 0) {
            for (OptButton b : this.optButtons) {
                to = b.enabled ? b : to; // the last one
            }
        } else if (at == null) {
            return false;
        }
        if (to != null) {
            this.padPick(to);
            McplusUiSound.focus(this.mc);
        }
        return true;
    }

    @Override
    int[] mcplusFirstTarget(String last) {
        boolean tab = padTab;
        padTab = false;
        if (!this.panel()) {
            return null;
        }
        for (OptButton b : this.optButtons) {
            if (!tab && b.enabled && b.displayString.equals(last)) {
                this.padPick(b); // back from the page it opened
                return padTarget(b);
            }
        }
        return padTarget(this.tab(Math.max(0, this.side())));
    }

    // ---- The scroll bar

    /** Where on its handle the scroll bar is held; NaN: it isn't. */
    private float barHeld = Float.NaN;

    /** The scroll bar: x, top, height, the handle's top and height. */
    private int[] bar() {
        int top = this.top(), h = this.bottom() - top, bh = Math.max(20, h * h / (this.contentHeight() + 4));
        return new int[] {this.panel() ? this.listX + this.listW - 10 : this.width / 2 + 161, top, h, top + Math.round((h - bh) * (this.scroll - this.glide) / Math.max(1, this.maxScroll())), bh};
    }

    private void dragBar(int my) {
        int[] b = this.bar();
        this.glide = 0.0F;
        this.scroll = this.scrollTarget = Math.max(0.0F, Math.min(1.0F, (my - this.barHeld - b[1]) / Math.max(1, b[2] - b[4]))) * this.maxScroll();
    }

    private void drawBar(int mx, int my) {
        int[] b = this.bar();
        int x = b[0], y = b[3], h = b[4];
        if (lce()) {
            McplusConsoleUi.slot(x, b[1], 10, b[2], McplusConsoleUi.SLOT);
            boolean lit = !Float.isNaN(this.barHeld) || mx >= x && mx < x + 10 && my >= y && my < y + h;
            GuiSlot.mcplusButton(this.mc, x + 1, y + 1, 8, h - 2, lit ? 2 : 1);
        } else {
            drawRect(x, b[1], x + 10, b[1] + b[2], 0xFF000000);
            drawRect(x, y, x + 10, y + h, 0xFF808080);
            drawRect(x, y, x + 9, y + h - 1, 0xFFC0C0C0);
        }
    }

    private int top() {
        if (this.panel()) {
            return PANEL_TOP + pad();
        }
        return this.search != null ? 56 : this.note != null ? 44 : 32;
    }

    /** The search box (on pages that return searchRoots, i.e. the main Options menu, and on every page of the Side Panel). */
    private GuiTextField search;
    /** Text the search box starts with. */
    String mcplusSearchText = "";
    /** What is shown: the page's options, or the search results. */
    private List<McplusOption> shown;
    /** Every setting reachable from searchRoots, found once when the search is first used. */
    private List<McplusOption> searchAll;

    /** The options the search box looks through (with the pages they link to); null for no search box. */
    protected List<McplusOption> searchRoots() {
        return null;
    }

    private int bottom() {
        if (this.panel()) {
            return this.floor() - HELP_H - 4 - pad();
        }
        return this.height - 32 - mcplusPadLift();
    }

    private int contentHeight() {
        return this.panel() ? this.optButtons.size() * 22 + this.heads.size() * 18 - 4 : Math.max(1, this.rows) * 24 - 4;
    }

    private int maxScroll() {
        return Math.max(0, this.contentHeight() - (this.bottom() - this.top()) + 4);
    }

    @Override
    public void initGui() {
        Keyboard.enableRepeatEvents(true);
        McplusOptionPages.layoutAnswer(false); // (the question was left without an answer)
        String text = this.search == null ? this.mcplusSearchText : this.search.getText();
        this.search = null;
        if (this.panel()) {
            int step = this.sideStep(), p = pad();
            this.panelLayout(); // (where the tabs are)
            this.search = new GuiTextField(this.fontRenderer, this.sideX + p + 1, PANEL_TOP + p + SIDE.length * step + 1, SIDE_W - 2 * p - 2, step - 4);
        } else if (this.searchRoots() != null) {
            this.search = new GuiTextField(this.fontRenderer, this.width / 2 - 100, 28, 200, 20);
        }
        if (this.search != null) {
            this.search.mcplusBar = true;
            this.search.setMaxStringLength(40);
            this.search.setFocused(true);
            this.search.setText(text);
        }
        this.rebuild();
    }

    private void rebuild() {
        String q = this.search == null ? "" : this.search.getText().trim().toLowerCase();
        this.heads.clear();
        this.shown = !q.isEmpty() ? this.searchResults(q) : this.panel() ? this.sideOptions() : this.options;
        this.buttonList.clear();
        this.optButtons.clear();
        for (int i = 0; i < this.shown.size(); i++) {
            OptButton b = new OptButton(i, this.shown.get(i));
            this.optButtons.add(b);
            this.buttonList.add(b);
        }
        if (this.panel()) {
            this.buttonList.add(this.done = new McplusTab(200, 0, 0, 0, 0, I18n.getString(this.parent instanceof GuiMcplusOptions ? "gui.back" : "gui.done"), () -> false));
            for (int i = 0; i < SIDE.length; i++) {
                int side = i;
                this.buttonList.add(new McplusTab(300 + i, 0, 0, 0, 0, (String) SIDE[i][0], () -> side == this.side()));
            }
        } else {
            this.buttonList.add(this.done = new GuiButton(200, this.width / 2 - 100, this.height - 27, I18n.getString("gui.done")));
        }
        this.layout();
        this.scroll = this.scrollTarget = Math.min(this.scrollTarget, this.maxScroll());
        this.layout();
    }

    private List<McplusOption> searchResults(String q) {
        if (this.searchAll == null) {
            this.searchAll = new ArrayList<McplusOption>();
            List<McplusOption> roots = this.searchRoots();
            this.collect(roots != null ? roots : new GuiOptions(null, this.mc.gameSettings).searchRoots(), new HashSet<String>(), 0);
        }
        List<McplusOption> out = new ArrayList<McplusOption>();
        for (McplusOption o : this.searchAll) {
            if (o.label.toLowerCase().contains(q) || o.text(this.mc).toLowerCase().contains(q)) {
                out.add(o);
            }
        }
        return out;
    }

    /** Self-test: what a search finds. */
    static List<McplusOption> testSearch(String q) {
        GuiOptions g = new GuiOptions(null, Minecraft.getMinecraft().gameSettings);
        g.mc = Minecraft.getMinecraft();
        return ((GuiMcplusOptions) g).searchResults(q);
    }

    private void collect(List<McplusOption> list, Set<String> seen, int depth) {
        for (McplusOption o : list) {
            if (!o.label.equals("Reset to Defaults") && seen.add(o.text(this.mc))) { // (which page's? The shown text: two settings can share a name)
                this.searchAll.add(o);
            }
            if (o.searchInside && depth < 4) {
                GuiScreen page = o.pageOpen.apply(this);
                if (page instanceof GuiMcplusOptions) {
                    this.collect(((GuiMcplusOptions) page).options, seen, depth + 1);
                }
            }
        }
    }

    @Override
    protected void keyTyped(char c, int key) {
        if (this.search != null && key != Keyboard.KEY_ESCAPE) {
            String before = this.search.getText();
            if (c != ' ' || !before.isEmpty()) { // (a space first only moved the cursor in)
                this.search.textboxKeyTyped(c, key);
            }
            if (!before.equals(this.search.getText())) {
                this.scroll = this.scrollTarget = 0.0F;
                this.rebuild();
            }
            return;
        }
        super.keyTyped(c, key);
    }

    @Override
    public void updateScreen() {
        super.updateScreen();
        if (this.search != null) {
            this.search.updateCursorCounter();
        }
    }

    /** Sliders take half a row like other settings (vanilla's Options menu) instead of a whole row. */
    protected boolean slidersHalf;
    private GuiButton done;

    /** mcplus: rows used by the buttons (sliders, and labels too long for a half-width button, get a whole row). */
    private int rows;

    private void layout() {
        if (this.panel()) {
            this.panelLayout();
            return;
        }
        int areaTop = this.top();
        int areaBottom = this.bottom();
        int n = this.optButtons.size();
        int[] row = new int[n];
        int[] col = new int[n]; // 0 left, 1 right, 2 whole row, 4 one long button per row (Vertical Menus)
        int r = 0;
        int pending = -1; // a half-width entry still waiting for a partner
        boolean vert = McplusOptions.verticalMenus;
        for (int i = 0; i < n; i++) {
            OptButton b = this.optButtons.get(i);
            b.displayString = b.opt.text(this.mc);
            b.enabled = b.opt.usable == null || b.opt.usable.getAsBoolean();
            if (vert) {
                row[i] = r++;
                col[i] = 4;
                continue;
            }
            // sliders always: their text changes while dragging and the layout must not jump
            boolean wide = b.opt.wide || b.opt.isSlider() && !this.slidersHalf || !b.opt.isSlider() && this.fontRenderer.getStringWidth(b.displayString.contains(": ") ? b.displayString.substring(0, b.displayString.indexOf(": ") + 2) : b.displayString) > (b.displayString.contains(": ") ? 115 : 140); // by the name only, or buttons jump about as their setting changes; a slider's width never depends on its text
            if (pending >= 0 && (b.opt.newRow || wide && i == n - 1)) {
                row[pending] = r++; // alone: a long bar (only before a forced break or a last wide entry like Reset)
                col[pending] = 2;
                pending = -1;
            }
            if (wide) {
                // a waiting half entry stays waiting, so long bars never split a pair and lone ones end up last
                row[i] = r++;
                col[i] = 2;
            } else if (pending >= 0) {
                row[pending] = r;
                col[pending] = 0;
                row[i] = r++;
                col[i] = 1;
                pending = -1;
            } else {
                pending = i;
            }
        }
        if (pending >= 0) {
            row[pending] = r++;
            col[pending] = 2;
        }
        this.rows = r;
        // Done goes right under the options, a little apart (like Save and Quit), and the whole block is centred;
        // a page too tall for the screen scrolls between the title and Done at the bottom
        int floor = this.height - 4 - mcplusPadLift();
        boolean fits = this.contentHeight() + 32 <= floor - areaTop;
        int y0 = fits ? areaTop + (floor - areaTop - this.contentHeight() - 32) / 2
            : areaTop + Math.max(0, (areaBottom - areaTop - this.contentHeight()) / 2);
        if (this.done != null) {
            this.done.yPosition = fits ? y0 + this.contentHeight() + 12 : this.height - 27 - mcplusPadLift();
        }
        for (int i = 0; i < n; i++) {
            OptButton b = this.optButtons.get(i);
            int k = col[i];
            if (k == 4) {
                // long button like the pause menu (text that does not fit is drawn smaller)
                b.width = 200;
                b.xPosition = this.width / 2 - 100;
            } else {
                b.width = k == 2 ? 310 : 150;
                b.xPosition = this.width / 2 - 155 + (k == 1 ? 160 : 0);
            }
            b.yPosition = y0 + row[i] * 24 - Math.round(this.scroll);
            b.drawButton = this.inList(b);
        }
    }

    @Override
    protected void actionPerformed(GuiButton b) {
        if (!b.enabled) {
            return;
        }
        if (b instanceof McplusTab && b.id >= 300) {
            this.openSide(b.id - 300);
            return;
        }
        if (b.id == 200) {
            this.mc.gameSettings.saveOptions();
            this.mc.displayGuiScreen(this.parent);
            return;
        }
        if (b instanceof OptButton && !((OptButton) b).opt.isSlider()) {
            this.clickOption(((OptButton) b).opt, isShiftKeyDown() ? -1 : 1); // shift-click goes backwards
        }
    }

    private void clickOption(McplusOption opt, int dir) {
        int guiScale = this.mc.gameSettings.guiScale;
        opt.click(this.mc, this, dir);
        if (this.mc.currentScreen != this) {
            return; // opened a sub-page
        }
        if (this.mc.gameSettings.guiScale != guiScale) {
            ScaledResolution sr = new ScaledResolution(this.mc.gameSettings, this.mc.displayWidth, this.mc.displayHeight);
            this.setWorldAndResolution(this.mc, sr.getScaledWidth(), sr.getScaledHeight());
        }
    }

    /** mcplus: the option whose info panel is open (controller X), or null. */
    private OptButton info;
    private int lastMx, lastMy;

    private OptButton hovered() {
        for (OptButton b : this.optButtons) {
            if (b.drawButton && b.mcplusHas(this.lastMx, this.lastMy)) {
                return b;
            }
        }
        return null;
    }

    @Override
    boolean mcplusOverlay() {
        return this.info != null;
    }

    @Override
    Object[] mcplusPrompts() {
        if (this.info != null) {
            return new Object[] {McplusController.B, "Close"};
        }
        OptButton h = this.hovered();
        if (this.panel()) { // (what a setting does is always in the window below)
            return new Object[] {McplusController.A, "Select", McplusController.B, "Back", McplusController.LB, "", McplusController.RB, "Tab"};
        }
        return h != null && h.opt.help.length > 0
            ? new Object[] {McplusController.A, "Select", McplusController.B, "Back", McplusController.X, "Info"}
            : new Object[] {McplusController.A, "Select", McplusController.B, "Back"};
    }

    @Override
    boolean mcplusPadButton(int button) {
        if (this.info != null) {
            if (button == McplusController.A || button == McplusController.B || button == McplusController.X) {
                this.info = null;
                McplusUiSound.back(this.mc);
            }
            return true;
        }
        if (button == McplusController.X) {
            OptButton h = this.hovered();
            if (h != null && h.opt.help.length > 0) {
                this.info = h;
                McplusUiSound.press(this.mc);
            }
            return true; // (Y = shift-click still steps an option backwards)
        }
        if (this.panel() && (button == McplusController.LB || button == McplusController.RB)) {
            McplusUiSound.press(this.mc);
            this.openSide((Math.max(0, this.side()) + (button == McplusController.LB ? SIDE.length - 1 : 1)) % SIDE.length);
            return true;
        }
        return button >= McplusController.UP && button <= McplusController.RIGHT && this.padMove(button);
    }

    /** The option's full description in a large panel over the menu (controller X). */
    private void drawInfo() {
        int w = Math.min(300, this.width - 40);
        List<String> lines = new ArrayList<String>();
        for (String h : this.info.opt.help) {
            lines.addAll(this.fontRenderer.listFormattedStringToWidth(h, w - 24));
        }
        int h = 40 + lines.size() * 11;
        int x0 = (this.width - w) / 2;
        int y0 = Math.max(4, (this.height - h) / 2 - 8);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glPushMatrix();
        GL11.glTranslatef(0.0F, 0.0F, 450.0F);
        drawRect(0, 0, this.width, this.height, 0xA0000000);
        drawRect(x0 - 1, y0 - 1, x0 + w + 1, y0 + h + 1, 0xFF5028A0);
        drawRect(x0, y0, x0 + w, y0 + h, 0xF0100010);
        this.drawCenteredString(this.fontRenderer, this.info.opt.label, this.width / 2, y0 + 10, 0xFFFFFF);
        drawRect(x0 + 12, y0 + 23, x0 + w - 12, y0 + 24, 0x605028A0);
        int y = y0 + 30;
        for (String l : lines) {
            this.fontRenderer.drawStringWithShadow(l, x0 + 12, y, 0xD0D0D0);
            y += 11;
        }
        GL11.glPopMatrix();
        GL11.glEnable(GL11.GL_DEPTH_TEST);
    }

    @Override
    protected void mouseClicked(int x, int y, int button) {
        if (this.info != null) {
            this.info = null; // any click closes the info panel
            return;
        }
        if (button == 0 && this.maxScroll() > 0) {
            int[] b = this.bar();
            if (x >= b[0] - 1 && x < b[0] + 11 && y >= b[1] && y < b[1] + b[2]) {
                this.barHeld = y >= b[3] && y < b[3] + b[4] ? y - b[3] : b[4] / 2.0F; // beside the handle: it jumps there
                this.dragBar(y);
                return;
            }
        }
        if (this.search != null) {
            this.search.mouseClicked(x, y, button);
            this.search.setFocused(true); // always typing into it: the page has no other keys
        }
        if (button == 1) {
            for (OptButton b : this.optButtons) {
                if (b.drawButton && b.enabled && !b.opt.isSlider() && b.mousePressed(this.mc, x, y)) {
                    this.mc.sndManager.playSoundFX("random.click", 1.0F, 1.0F);
                    this.clickOption(b.opt, -1);
                    return;
                }
            }
        }
        super.mouseClicked(x, y, button);
    }

    @Override
    protected void mouseMovedOrUp(int x, int y, int button) {
        super.mouseMovedOrUp(x, y, button);
        if (button == 0) {
            this.barHeld = Float.NaN;
        }
    }

    /** Answer to "Change the settings layout?" (0) or "Download Golden Days?" (1) */
    @Override
    public void confirmClicked(boolean yes, int id) {
        if (id == 1) {
            if (yes) {
                McplusDlc.getGoldenDays(this.mc);
            }
            this.mc.displayGuiScreen(yes ? new GuiMcplusDlc(this) : this); // (shows how far it is)
            return;
        }
        McplusOptionPages.layoutAnswer(yes);
        this.scroll = this.scrollTarget = 0.0F;
        this.mc.displayGuiScreen(this);
    }

    @Override
    void mcplusScroll(int notches) {
        this.scrollTarget = Math.max(0, Math.min(this.maxScroll(), this.scrollTarget - notches * 24));
    }

    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) {
            this.scrollTarget = Math.max(0, Math.min(this.maxScroll(), this.scrollTarget - Integer.signum(wheel) * 24));
        }
    }

    @Override
    public void drawScreen(int mx, int my, float partial) {
        long now = System.nanoTime();
        float dt = this.lastNanos == 0 ? 0.0F : (now - this.lastNanos) / 1.0E9F;
        this.lastNanos = now;
        this.scroll += (this.scrollTarget - this.scroll) * (1.0F - (float) Math.exp(-dt * 16.0F));
        if (Math.abs(this.scrollTarget - this.scroll) < 0.5F) {
            this.scroll = this.scrollTarget;
        }
        this.glide *= (float) Math.exp(-dt * 16.0F);
        if (Math.abs(this.glide) < 0.5F) {
            this.glide = 0.0F;
        }
        if (!Float.isNaN(this.barHeld)) {
            this.dragBar(my);
        }
        this.layout();
        this.drawDefaultBackground();
        this.drawCenteredString(this.fontRenderer, this.title, this.width / 2, this.panel() ? 8 : this.search != null ? 12 : 15, 0xFFFFFF);
        this.lastMx = mx;
        this.lastMy = my;
        if (this.panel()) {
            this.drawPanel();
        } else if (this.note != null) {
            this.drawCenteredString(this.fontRenderer, this.note, this.width / 2, 29, 0xFFD070);
        }
        if (this.search != null) {
            this.search.drawTextBox();
            if (this.search.getText().isEmpty()) {
                int step = this.sideStep();
                this.fontRenderer.drawStringWithShadow(this.panel() ? "Search..." : "Search all settings...", this.panel() ? this.sideX + pad() + 5 : this.width / 2 - 94,
                    this.panel() ? PANEL_TOP + pad() + SIDE.length * step + 1 + (step - 12) / 2 : 34, 0x707070);
            } else if (this.shown.isEmpty()) {
                this.drawCenteredString(this.fontRenderer, "No settings found", this.panel() ? this.listX + this.listW / 2 : this.width / 2, this.top() + 20, 0xA0A0A0);
            }
        }
        // rows at the edges of the list are cut off there instead of coming and going whole
        GuiSlot.mcplusClip(this.mc, this.top(), this.bottom());
        GL11.glPushMatrix();
        GL11.glTranslatef(0.0F, Math.round(this.glide), 0.0F);
        for (int i = 0; i < this.optButtons.size(); i++) {
            OptButton b = this.optButtons.get(i);
            if (this.panel() && this.heads.containsKey(i)) {
                this.drawHead(this.heads.get(i), b.yPosition - 19, this.rowW);
            }
            b.drawButton |= this.glide != 0.0F; // (still sliding past)
            b.drawButton(this.mc, mx, my);
            b.drawButton = this.inList(b);
        }
        GL11.glPopMatrix();
        GL11.glDisable(GL11.GL_SCISSOR_TEST);
        for (Object o : this.buttonList) {
            if (!(o instanceof OptButton)) {
                ((GuiButton) o).drawButton(this.mc, mx, my);
            }
        }
        if (this.maxScroll() > 0) {
            this.drawBar(mx, my);
        }
        if (this.info != null) {
            this.drawInfo();
            return;
        }
        // tooltip after hovering still for a moment (not with a controller: X shows the info panel instead)
        if (Math.abs(mx - this.hoverX) > 4 || Math.abs(my - this.hoverY) > 4) {
            this.hoverX = mx;
            this.hoverY = my;
            this.hoverSince = System.currentTimeMillis();
        }
        if (System.currentTimeMillis() - this.hoverSince > 900 && !org.lwjgl.input.Mouse.isButtonDown(0) && !McplusController.padInUse()) {
            for (OptButton b : this.optButtons) {
                if (!this.panel() && b.drawButton && b.mcplusHas(mx, my) && b.opt.help.length > 0) {
                    // next to the pointer, like item tooltips
                    List<String> lines = new ArrayList<String>();
                    lines.add(b.opt.label);
                    for (String h : b.opt.help) {
                        lines.addAll(this.fontRenderer.listFormattedStringToWidth("§7" + h, 220));
                    }
                    List<int[]> sliders = new ArrayList<int[]>();
                    for (OptButton s : this.optButtons) {
                        if (s.drawButton && (s.opt.isSlider() || s == b)) {
                            sliders.add(new int[] {s.xPosition, s.yPosition, s.xPosition + s.width, s.yPosition + 20, s == b ? 10 : 1});
                        }
                    }
                    McplusGui.drawTooltip(this, this.fontRenderer, lines, mx, my, this.width, this.height, sliders); // at the pointer
                    break;
                }
            }
        }
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
        McplusOptions.save();
    }

    /** Cycle button or slider for one option. */
    private class OptButton extends GuiButton {
        final McplusOption opt;
        boolean dragging;
        /** Every other row of the Side Panel is darker. */
        boolean dark;

        OptButton(int index, McplusOption opt) {
            super(index, 0, 0, 150, 20, "");
            this.opt = opt;
        }

        @Override
        protected int getHoverState(boolean hover) {
            return this.opt.isSlider() ? 0 : super.getHoverState(hover);
        }

        /** Rows only partly in the list can't be clicked where they're cut off. */
        @Override
        boolean mcplusHas(int x, int y) {
            return y >= GuiMcplusOptions.this.top() && y < GuiMcplusOptions.this.bottom() && super.mcplusHas(x, y);
        }

        /** Side Panel: a page or something to do rather than a setting: its name is on the button. */
        private boolean plain() {
            return !this.displayString.contains(": ");
        }

        /** Text too long for the button is drawn smaller instead of making the button wider. */
        @Override
        public void drawButton(Minecraft mc, int mx, int my) {
            if (GuiMcplusOptions.this.panel()) {
                this.drawRow(mc, mx, my);
                return;
            }
            if (!this.drawButton || mc.fontRenderer.getStringWidth(this.displayString) <= this.width - 8) {
                super.drawButton(mc, mx, my);
                return;
            }
            // the label is blanked while the button is drawn; dragging a slider (mouseDragged, called from inside) must not put it back
            this.blanking = true;
            this.displayString = "";
            super.drawButton(mc, mx, my);
            this.blanking = false;
            this.displayString = this.opt.text(mc);
            String text = this.displayString;
            boolean hover = mx >= this.xPosition && my >= this.yPosition && mx < this.xPosition + this.width && my < this.yPosition + this.height;
            int color = !this.enabled ? 0xA0A0A0 : hover && !this.opt.isSlider() ? 0xFFFFA0 : 0xE0E0E0;
            int tw = mc.fontRenderer.getStringWidth(text);
            float sc = Math.min(1.0F, (this.width - 8) / (float) tw);
            GL11.glPushMatrix();
            GL11.glTranslatef(this.xPosition + this.width / 2.0F, this.yPosition + 10.0F, 0.0F);
            GL11.glScalef(sc, sc, 1.0F);
            mc.fontRenderer.drawStringWithShadow(text, -tw / 2, -4, color);
            GL11.glPopMatrix();
        }

        /** Side Panel: the name on the left, a vanilla button or slider with what it is set to on the right. */
        private void drawRow(Minecraft mc, int mx, int my) {
            if (!this.drawButton) {
                return;
            }
            if (this.dragging) {
                this.setFromMouse(mc, mx);
            }
            boolean lce = lce(), over = this.field_82253_i = this.enabled && (this.dragging || this.mcplusHas(mx, my)), plain = this.plain();
            int x = GuiMcplusOptions.this.listX, y = this.yPosition, px = this.xPosition, pw = this.width, state = !this.enabled ? 0 : over ? 2 : 1;
            int colour = !this.enabled ? 0xA0A0A0 : over ? 0xFFFFA0 : 0xE0E0E0;
            drawRect(x, y - 1, x + GuiMcplusOptions.this.rowW, y + 21, this.dark ? lce ? 0x20000000 : 0x70000000 : 0);
            if (plain) {
                GuiSlot.mcplusButton(mc, px, y, pw, 20, state);
                McplusTab.text(mc.fontRenderer, mcplusNoDots(this.displayString), px + pw / 2.0F, y + 6, pw - 8, 0.5F, colour, true);
                return;
            }
            int cut = this.displayString.indexOf(": ");
            String name = this.displayString.substring(0, cut), value = mcplusNoDots(this.displayString.substring(cut + 2));
            McplusTab.text(mc.fontRenderer, name, x + 6, y + 6, px - x - 12, 0.0F, lce ? this.enabled ? 0x202020 : 0x808080 : this.enabled ? 0xE0E0E0 : 0xA0A0A0, !lce);
            GuiSlot.mcplusButton(mc, px, y, pw, 20, this.opt.isSlider() ? 0 : state);
            if (this.opt.isSlider()) {
                this.knob(mc, px, pw);
                if (over) {
                    drawRect(px, y, px + pw, y + 1, 0xFFFFFFFF);
                    drawRect(px, y + 19, px + pw, y + 20, 0xFFFFFFFF);
                    drawRect(px, y, px + 1, y + 20, 0xFFFFFFFF);
                    drawRect(px + pw - 1, y, px + pw, y + 20, 0xFFFFFFFF);
                }
            }
            McplusTab.text(mc.fontRenderer, value, px + pw / 2.0F, y + 6, pw - 8, 0.5F, colour, true);
            GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        }

        private void knob(Minecraft mc, int px, int pw) {
            mc.getTextureManager().bindTexture(buttonTextures);
            GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
            int at = px + (int) (this.opt.getSlider(mc) * (pw - 8)), v = this.enabled ? 66 : 46;
            this.drawTexturedModalRect(at, this.yPosition, 0, v, 4, 20);
            this.drawTexturedModalRect(at + 4, this.yPosition, 196, v, 4, 20);
        }

        private void setFromMouse(Minecraft mc, int mx) {
            float v = (float) (mx - (this.xPosition + 4)) / (this.width - 8);
            this.opt.setSlider(mc, Math.max(0.0F, Math.min(1.0F, v)));
            if (!this.blanking) {
                this.displayString = this.opt.text(mc);
            }
        }

        private boolean blanking;

        @Override
        protected void mouseDragged(Minecraft mc, int mx, int my) {
            if (!this.drawButton || !this.opt.isSlider()) {
                return;
            }
            if (this.dragging) {
                this.setFromMouse(mc, mx);
            }
            this.knob(mc, this.xPosition, this.width);
        }

        @Override
        public boolean mousePressed(Minecraft mc, int mx, int my) {
            if (this.enabled && this.drawButton && this.mcplusHas(mx, my)) {
                if (this.opt.isSlider()) {
                    this.setFromMouse(mc, mx);
                    this.dragging = true;
                }
                return true;
            }
            return false;
        }

        @Override
        float mcplusSliderValue(Minecraft mc) {
            return this.opt.isSlider() ? this.opt.getSlider(mc) : -1.0F;
        }

        @Override
        void mcplusSetSlider(Minecraft mc, float v) {
            if (!this.enabled) {
                return;
            }
            this.opt.setSlider(mc, v);
            this.displayString = this.opt.text(mc);
        }

        @Override
        int mcplusSliderSteps() {
            return this.opt.steps;
        }

        @Override
        boolean mcplusSliderSound() {
            return this.opt.soundOnRelease();
        }

        @Override
        void mcplusSliderDone(Minecraft mc) {
            this.opt.sliderReleased(mc);
        }

        @Override
        public void mouseReleased(int mx, int my) {
            if (this.dragging) {
                this.dragging = false;
                this.opt.sliderReleased(GuiMcplusOptions.this.mc);
            }
        }
    }
}
