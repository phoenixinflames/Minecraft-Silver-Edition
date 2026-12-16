package net.minecraft.src;

import java.util.ArrayList;
import java.util.List;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/** mcplus: the world's notes page (pause menu), a console-style panel with a small text editor. */
class GuiMcplusNotes extends GuiScreen {
    private static final int LINE = 10, PAD = 6;

    private final GuiScreen parent;
    private String text = "";
    private boolean loaded, canEdit, changed;
    private int cursor, scroll, ticks;
    /** Where a selection starts (it ends at the cursor); -1 for none. */
    private int sel = -1;
    /** The page (long names: after renaming for release, short ones like h could hide the screen's own width and height). */
    private int pageX, pageY, pageW, pageH, rows;
    /** The lines as drawn: {start, end} in text (the newline or the space wrapped at is left out). */
    private final List<int[]> lines = new ArrayList<int[]>();

    GuiMcplusNotes(GuiScreen parent) {
        this.parent = parent;
    }

    @Override
    public void initGui() {
        Keyboard.enableRepeatEvents(true);
        this.pageW = Math.min(440, this.width - 20); // mcplus: bigger page (was 320 x 220)
        this.pageH = Math.min(300, this.height - 40);
        this.pageX = (this.width - this.pageW) / 2;
        this.pageY = (this.height - this.pageH) / 2 - 6;
        this.rows = (this.pageH - 24 - 28 - PAD * 2 + 2) / LINE;
        this.buttonList.clear();
        this.buttonList.add(new GuiButton(0, this.width / 2 - 50, this.pageY + this.pageH - 26, 100, 20, I18n.getString("gui.done")));
        this.wrap();
        if (!this.loaded) {
            McplusNotes.ask(this.mc);
        }
    }

    /** The server's copy arrived; typing not yet saved is kept. */
    void loaded(String t, boolean edit) {
        this.canEdit = edit;
        if (!this.changed) {
            this.text = t;
            this.cursor = this.loaded ? Math.min(this.cursor, t.length()) : t.length();
            this.loaded = true;
            this.wrap();
            this.follow();
        }
    }

    boolean editable() {
        return this.loaded && this.canEdit;
    }

    /** {the cursor's line, the cursor's place in it}, for the on-screen keyboard's box. */
    Object[] typing() {
        if (this.lines.isEmpty()) {
            return new Object[] {"", -1};
        }
        int[] l = this.lines.get(this.cursorLine());
        return new Object[] {this.text.substring(l[0], l[1]), Math.min(this.cursor, l[1]) - l[0]};
    }

    private void wrap() {
        this.lines.clear();
        int max = this.pageW - 20 - PAD * 2;
        int n = this.text.length(), start = 0;
        while (true) {
            int nl = this.text.indexOf('\n', start);
            int end = nl < 0 ? n : nl;
            while (this.fontRenderer.getStringWidth(this.text.substring(start, end)) > max) {
                int fit = start + 1;
                while (fit < end && this.fontRenderer.getStringWidth(this.text.substring(start, fit + 1)) <= max) {
                    fit++;
                }
                int space = this.text.lastIndexOf(' ', fit);
                if (space > start) {
                    this.lines.add(new int[] {start, space});
                    start = space + 1;
                } else {
                    this.lines.add(new int[] {start, fit});
                    start = fit;
                }
            }
            this.lines.add(new int[] {start, end});
            if (nl < 0) {
                break;
            }
            start = nl + 1;
        }
    }

    private int cursorLine() {
        for (int i = this.lines.size() - 1; i > 0; i--) {
            if (this.cursor >= this.lines.get(i)[0]) {
                return i;
            }
        }
        return 0;
    }

    /** Scrolls so the cursor's line shows. */
    private void follow() {
        int line = this.cursorLine();
        if (!this.canEdit) {
            this.scroll = 0;
        } else if (line < this.scroll) {
            this.scroll = line;
        } else if (line >= this.scroll + this.rows) {
            this.scroll = line - this.rows + 1;
        }
        this.clampScroll();
    }

    private void clampScroll() {
        this.scroll = Math.max(0, Math.min(this.scroll, this.lines.size() - this.rows));
    }

    private boolean selecting() {
        return this.sel >= 0 && this.sel != this.cursor;
    }

    private String selected() {
        return this.text.substring(Math.min(this.sel, this.cursor), Math.max(this.sel, this.cursor));
    }

    private void deleteSelection() {
        int lo = Math.min(this.sel, this.cursor), hi = Math.max(this.sel, this.cursor);
        this.text = this.text.substring(0, lo) + this.text.substring(hi);
        this.cursor = lo;
        this.sel = -1;
        this.edited();
    }

    /** Before the cursor moves: Shift keeps (or starts) a selection, otherwise it goes. */
    private void moving() {
        if (isShiftKeyDown()) {
            if (this.sel < 0) {
                this.sel = this.cursor;
            }
        } else {
            this.sel = -1;
        }
    }

    private void insert(String s) {
        if (this.selecting()) {
            this.deleteSelection();
        }
        this.sel = -1;
        s = s.substring(0, Math.min(s.length(), McplusNotes.MAX - this.text.length()));
        this.text = this.text.substring(0, this.cursor) + s + this.text.substring(this.cursor);
        this.cursor += s.length();
        this.edited();
    }

    private void edited() {
        this.changed = true;
        this.wrap();
        this.follow();
    }

    /** The cursor up or down a line, at about the same place across. */
    private void moveLine(int by) {
        int from = this.cursorLine(), to = from + by;
        if (to < 0 || to >= this.lines.size()) {
            return;
        }
        int[] a = this.lines.get(from);
        int across = this.fontRenderer.getStringWidth(this.text.substring(a[0], Math.min(this.cursor, a[1])));
        this.cursor = this.placeIn(this.lines.get(to), across);
        this.follow();
    }

    private int placeIn(int[] l, int across) {
        return l[0] + this.fontRenderer.trimStringToWidth(this.text.substring(l[0], l[1]), Math.max(0, across)).length();
    }

    @Override
    protected void keyTyped(char c, int key) { // (the self-test types through this)
        if (key == Keyboard.KEY_ESCAPE) {
            this.mc.displayGuiScreen(this.parent);
            return;
        }
        if (!this.editable()) {
            if (key == Keyboard.KEY_UP || key == Keyboard.KEY_DOWN) {
                this.scroll += key == Keyboard.KEY_UP ? -1 : 1;
                this.clampScroll();
            }
            return;
        }
        if (c == 1) { // Ctrl+A
            this.sel = 0;
            this.cursor = this.text.length();
        } else if (c == 3) { // Ctrl+C: the selection, or the whole page
            setClipboardString(this.selecting() ? this.selected() : this.text);
        } else if (c == 24) { // Ctrl+X
            if (this.selecting()) {
                setClipboardString(this.selected());
                this.deleteSelection();
            }
        } else if (c == 22) { // Ctrl+V
            if (this.selecting()) {
                this.deleteSelection();
            }
            for (char p : getClipboardString().toCharArray()) {
                if (p == '\n' || ChatAllowedCharacters.isAllowedCharacter(p)) {
                    this.insert(String.valueOf(p));
                }
            }
        } else if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) {
            this.insert("\n");
        } else if ((key == Keyboard.KEY_BACK || key == Keyboard.KEY_DELETE) && this.selecting()) {
            this.deleteSelection();
        } else if (key == Keyboard.KEY_BACK) {
            if (this.cursor > 0) {
                this.text = this.text.substring(0, this.cursor - 1) + this.text.substring(this.cursor);
                this.cursor--;
                this.edited();
            }
        } else if (key == Keyboard.KEY_DELETE) {
            if (this.cursor < this.text.length()) {
                this.text = this.text.substring(0, this.cursor) + this.text.substring(this.cursor + 1);
                this.edited();
            }
        } else if (key == Keyboard.KEY_LEFT || key == Keyboard.KEY_RIGHT) {
            this.moving();
            this.cursor = Math.max(0, Math.min(this.text.length(), this.cursor + (key == Keyboard.KEY_LEFT ? -1 : 1)));
            this.follow();
        } else if (key == Keyboard.KEY_UP || key == Keyboard.KEY_DOWN) {
            this.moving();
            this.moveLine(key == Keyboard.KEY_UP ? -1 : 1);
        } else if (key == Keyboard.KEY_HOME || key == Keyboard.KEY_END) {
            this.moving();
            this.cursor = this.lines.get(this.cursorLine())[key == Keyboard.KEY_HOME ? 0 : 1];
        } else if (ChatAllowedCharacters.isAllowedCharacter(c)) {
            this.insert(String.valueOf(c));
        }
    }

    @Override
    protected void mouseClicked(int x, int y, int button) {
        super.mouseClicked(x, y, button);
        int top = this.pageY + 24 + PAD;
        if (button == 0 && this.editable() && x >= this.pageX + 10 && x < this.pageX + this.pageW - 10
            && y >= top && y < top + this.rows * LINE) {
            this.moving();
            this.cursor = this.placeAt(x, y);
            if (this.sel < 0) {
                this.sel = this.cursor; // dragging from here selects
            }
            this.dragging = true;
        }
    }

    private boolean dragging;

    @Override
    protected void mouseClickMove(int x, int y, int button, long time) {
        if (this.dragging && button == 0) {
            this.cursor = this.placeAt(x, y);
            this.follow();
        }
    }

    @Override
    protected void mouseMovedOrUp(int x, int y, int button) {
        super.mouseMovedOrUp(x, y, button);
        if (button == 0) {
            this.dragging = false;
        }
    }

    /** The place in the text under a point of the box (above or below it: the first or last line shown). */
    private int placeAt(int x, int y) {
        int top = this.pageY + 24 + PAD;
        int row = Math.max(0, Math.min(this.rows - 1, Math.floorDiv(y - top, LINE)));
        int i = Math.max(0, Math.min(this.lines.size() - 1, this.scroll + row));
        return this.placeIn(this.lines.get(i), x - this.pageX - 10 - PAD + 2);
    }

    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        int d = Mouse.getEventDWheel();
        if (d != 0) {
            this.mcplusScroll(d);
        }
    }

    @Override
    void mcplusScroll(int d) {
        this.scroll -= d > 0 ? 2 : -2;
        this.clampScroll();
    }

    @Override
    protected void actionPerformed(GuiButton b) {
        if (b.id == 0) {
            this.mc.displayGuiScreen(this.parent);
        }
    }

    @Override
    public void updateScreen() {
        this.ticks++;
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
        // saved however the screen is left, so nothing typed is lost
        if (this.changed && this.canEdit && this.mc.thePlayer != null) {
            McplusNotes.save(this.mc, this.text);
            this.changed = false;
        }
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false; // the server has to answer
    }

    /** The D-pad (and the stick when it steps like one) moves the text cursor like the arrow keys. */
    @Override
    boolean mcplusPadButton(int button) {
        int key = button == McplusController.UP ? Keyboard.KEY_UP : button == McplusController.DOWN ? Keyboard.KEY_DOWN
            : button == McplusController.LEFT ? Keyboard.KEY_LEFT : button == McplusController.RIGHT ? Keyboard.KEY_RIGHT : -1;
        if (key < 0) {
            return false;
        }
        this.keyTyped((char) 0, key);
        return true;
    }

    @Override
    Object[] mcplusPrompts() {
        return this.editable() ? new Object[] {McplusController.A, "Select", McplusController.Y, "Keyboard", McplusController.B, "Back"}
            : new Object[] {McplusController.B, "Back"};
    }

    @Override
    public void drawScreen(int mx, int my, float partial) {
        this.drawDefaultBackground();
        McplusConsoleUi.panel(this.pageX, this.pageY, this.pageW, this.pageH);
        this.fontRenderer.drawString("Notes", this.pageX + 10, this.pageY + 10, McplusConsoleUi.TEXT);
        if (this.loaded && !this.canEdit) {
            String s = "Only the host and admins can edit";
            this.fontRenderer.drawString(s, this.pageX + this.pageW - 10 - this.fontRenderer.getStringWidth(s), this.pageY + 10, McplusConsoleUi.TEXT);
        }
        int bx = this.pageX + 10, by = this.pageY + 24;
        McplusConsoleUi.inset(bx, by, this.pageW - 20, this.rows * LINE + PAD * 2 - 2);
        drawRect(bx + 1, by + 1, bx + this.pageW - 21, by + this.rows * LINE + PAD * 2 - 3, 0xFF2A2A2A); // dark, so the text reads well
        if (this.selecting()) {
            int lo = Math.min(this.sel, this.cursor), hi = Math.max(this.sel, this.cursor);
            for (int i = this.scroll; i < Math.min(this.lines.size(), this.scroll + this.rows); i++) {
                int[] l = this.lines.get(i);
                int a = Math.max(lo, l[0]), b = Math.min(hi, l[1]);
                boolean newline = hi > l[1] && lo <= l[1]; // the selection carries on past this line's end
                if (a < b || newline) {
                    int x0 = bx + PAD + this.fontRenderer.getStringWidth(this.text.substring(l[0], Math.max(l[0], a)));
                    int x1 = bx + PAD + this.fontRenderer.getStringWidth(this.text.substring(l[0], Math.max(a, b))) + (newline ? 3 : 0);
                    int y = by + PAD + (i - this.scroll) * LINE;
                    drawRect(x0, y - 1, x1, y + 9, 0xFF3A62B8);
                }
            }
        }
        String hint = !this.loaded ? "Loading..." : this.text.isEmpty() ? this.canEdit ? "Type here..." : "No notes yet." : null;
        if (hint != null) {
            this.fontRenderer.drawStringWithShadow(hint, bx + PAD, by + PAD, 0x909090);
        }
        for (int i = this.scroll; i < Math.min(this.lines.size(), this.scroll + this.rows); i++) {
            int[] l = this.lines.get(i);
            this.fontRenderer.drawStringWithShadow(this.text.substring(l[0], l[1]), bx + PAD, by + PAD + (i - this.scroll) * LINE, 0xFFFFFF);
        }
        if (this.editable() && this.ticks / 6 % 2 == 0) {
            int i = this.cursorLine();
            if (i >= this.scroll && i < this.scroll + this.rows) {
                int[] l = this.lines.get(i);
                int cx = bx + PAD + this.fontRenderer.getStringWidth(this.text.substring(l[0], Math.min(this.cursor, l[1])));
                int cy = by + PAD + (i - this.scroll) * LINE;
                drawRect(cx, cy - 1, cx + 1, cy + 9, 0xFFFFFFFF);
            }
        }
        if (this.scroll > 0) {
            McplusConsoleUi.arrow(this.pageX + this.pageW - 24, by + 3, -1, McplusConsoleUi.ARROW);
        }
        if (this.scroll + this.rows < this.lines.size()) {
            McplusConsoleUi.arrow(this.pageX + this.pageW - 24, by + this.rows * LINE - 2, 1, McplusConsoleUi.ARROW);
        }
        super.drawScreen(mx, my, partial);
    }
}
