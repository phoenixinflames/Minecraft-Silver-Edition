package net.minecraft.src;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.lwjgl.input.Keyboard;

/**
 * mcplus: an on-screen QWERTY keyboard for typing with a controller (or the mouse), in a console-style
 * panel like the Players and Commands menus: a title, a sunken box showing what is being typed, and keys
 * made of the game's normal buttons. It sits over the screen being typed into and sends that screen the same
 * key presses a real keyboard would (keyTyped), so it works for chat, signs, search boxes, world and server
 * names, the anvil and anything else that takes typing.
 * <p>
 * Opens when a text box is chosen with the controller's A (GuiTextField), with Y in any menu that has a
 * text box, and by itself when chat or a sign opens from the controller. The screen underneath stays open
 * and keeps its state: the keyboard swaps itself in and out without closing it (closing a container screen
 * would close the anvil).
 * <p>
 * Pad: A presses the key under the pointer, X deletes, Y types a space, LB/RB move the text cursor,
 * Start presses Enter, B closes the keyboard.
 */
class GuiMcplusKeyboard extends GuiScreen {
    private static final String[] LETTERS = {"1234567890", "qwertyuiop", "asdfghjkl", "zxcvbnm,."};
    private static final String[] SYMBOLS = {"!@#$%^&*()", "-_=+[]{}/\\", ";:'\"<>?~`", "|,.!?@#$%"};
    private static final int KEY = 20, GAP = 2, STEP = KEY + GAP, WIDE = 42;
    /** Panel: widest row (10 keys + Delete) plus margins; title, text box, five key rows. */
    private static final int W = 10 * STEP + WIDE + 20, H = 46 + 5 * STEP + 6;
    private static final int BACKSPACE = 100, ENTER = 101, SHIFT = 102, PAGE = 103, SPACE = 104, LEFT = 105, RIGHT = 106, DONE = 107;
    /** Set by a text box that was chosen with the controller; GuiScreen.mcplusPadClick opens the keyboard. */
    static boolean requested;
    /** Text box fields per screen class (found once). */
    private static final Map<Class<?>, Field[]> FIELDS = new HashMap<Class<?>, Field[]>();

    final GuiScreen parent;
    /** 0 off, 1 the next letter only, 2 caps lock. */
    private int shift;
    private boolean symbols;
    private int px, py;
    private int ticks;
    /** Holding X: when it started, and when the next letter goes (0 when not held). */
    private long deleteHeld, nextDelete;

    /** Held X deletes like held A crafts: after 0.3 s, 9 a second rising to 40. Checked every frame. */
    private void repeatDelete() {
        if (this.deleteHeld == 0L) {
            return;
        }
        long now = System.currentTimeMillis();
        if (!McplusController.heldNow(McplusController.X)) {
            this.deleteHeld = 0L;
        } else if (now >= this.nextDelete) {
            this.type('\b', Keyboard.KEY_BACK);
            this.nextDelete = now + Math.max(25L, 110L - (now - this.deleteHeld) / 20L);
        }
    }

    private GuiMcplusKeyboard(GuiScreen parent) {
        this.parent = parent;
    }

    /** Puts the keyboard over the screen without closing it (its text, focus and container stay as they are). */
    static void open(GuiScreen parent) {
        Minecraft mc = Minecraft.getMinecraft();
        if (parent == null || parent instanceof GuiMcplusKeyboard || mc.currentScreen != parent) {
            return;
        }
        GuiMcplusKeyboard k = new GuiMcplusKeyboard(parent);
        mc.currentScreen = k;
        k.setWorldAndResolution(mc, parent.width, parent.height);
        McplusUiSound.press(mc);
    }

    /** The screen's text boxes that take typing now (shown and enabled). */
    private static List<GuiTextField> textBoxes(GuiScreen s) {
        Field[] fs = FIELDS.get(s.getClass());
        if (fs == null) {
            List<Field> found = new ArrayList<Field>();
            for (Class<?> c = s.getClass(); c != null && c != GuiScreen.class; c = c.getSuperclass()) {
                for (Field f : c.getDeclaredFields()) {
                    if (GuiTextField.class.isAssignableFrom(f.getType()) && !Modifier.isStatic(f.getModifiers())) {
                        f.setAccessible(true);
                        found.add(f);
                    }
                }
            }
            fs = found.toArray(new Field[0]);
            FIELDS.put(s.getClass(), fs);
        }
        List<GuiTextField> out = new ArrayList<GuiTextField>(2);
        for (Field f : fs) {
            try {
                GuiTextField t = (GuiTextField) f.get(s);
                if (t != null && t.getVisible() && t.mcplusEnabled()) {
                    out.add(t);
                }
            } catch (IllegalAccessException ignored) {
            }
        }
        return out;
    }

    /** Whether the screen takes typing (the controller's Y opens the keyboard; its prompt shows). */
    static boolean typeable(GuiScreen s) {
        return s != null && !(s instanceof GuiMcplusKeyboard)
            && (s instanceof GuiChat || s instanceof GuiEditSign
                || s instanceof GuiMcplusNotes && ((GuiMcplusNotes) s).editable() || !textBoxes(s).isEmpty());
    }

    /** The box being typed in: the focused one, else the first. */
    private static GuiTextField pick(List<GuiTextField> all) {
        GuiTextField pick = null;
        for (GuiTextField t : all) {
            if (pick == null || t.isFocused() && !pick.isFocused()) {
                pick = t;
            }
        }
        return pick;
    }

    /**
     * Controller Y in a menu: focuses the screen's text box (the focused one, else the first shown) and opens
     * the keyboard over it. False when the screen has no text box to type in.
     */
    static boolean openFor(GuiScreen s) {
        if (s == null || s instanceof GuiMcplusKeyboard) {
            return false;
        }
        if (s instanceof GuiChat || s instanceof GuiEditSign || s instanceof GuiMcplusNotes && ((GuiMcplusNotes) s).editable()) {
            open(s);
            return true;
        }
        List<GuiTextField> all = textBoxes(s);
        GuiTextField pick = pick(all);
        if (pick == null) {
            return false;
        }
        for (GuiTextField t : all) {
            if (t != pick && t.isFocused()) {
                t.setFocused(false);
            }
        }
        pick.setFocused(true);
        open(s);
        return true;
    }

    /**
     * Back to the screen underneath, which was never closed. Chat and signs have nothing else to show,
     * so they close with it (a sign is saved as with its Done button).
     */
    void close() {
        if (this.mc.currentScreen == this && (this.parent instanceof GuiChat || this.parent instanceof GuiEditSign)) {
            McplusUiSound.back(this.mc);
            this.mc.displayGuiScreen(null); // onGuiClosed passes on to chat / the sign
        } else if (this.mc.currentScreen == this) {
            this.mc.currentScreen = this.parent;
            McplusUiSound.back(this.mc);
        }
    }

    @Override
    public void initGui() {
        if (this.parent.width != this.width || this.parent.height != this.height) {
            this.parent.setWorldAndResolution(this.mc, this.width, this.height); // the window was resized
        }
        Keyboard.enableRepeatEvents(true);
        this.buttonList.clear();
        this.px = (this.width - W) / 2;
        // centred, but kept clear of chat's typing line at the bottom
        this.py = Math.max(2, Math.min((this.height - H) / 2, this.height - H - 30));
        String[] rows = this.symbols ? SYMBOLS : LETTERS;
        int y = this.py + 46;
        int cx = this.width / 2;
        for (int r = 0; r < 4; r++) {
            String keys = rows[r];
            int w = keys.length() * STEP - GAP;
            if (r == 0 || r == 2 || r == 3) {
                w += GAP + WIDE; // Delete / Enter / Shift
            }
            int x = cx - w / 2;
            if (r == 3) {
                this.buttonList.add(new GuiButton(SHIFT, x, y, WIDE, KEY, ""));
                x += WIDE + GAP;
            }
            for (int i = 0; i < keys.length(); i++) {
                this.buttonList.add(new GuiButton(r * 16 + i, x, y, KEY, KEY, ""));
                x += STEP;
            }
            if (r == 0) {
                this.buttonList.add(new GuiButton(BACKSPACE, x, y, WIDE, KEY, "Delete"));
            } else if (r == 2) {
                this.buttonList.add(new GuiButton(ENTER, x, y, WIDE, KEY, "Enter"));
            }
            y += STEP;
        }
        int spaceW = 4 * STEP - GAP + 20;
        int w = WIDE + GAP + spaceW + GAP + KEY + GAP + KEY + GAP + WIDE;
        int x = cx - w / 2;
        this.buttonList.add(new GuiButton(PAGE, x, y, WIDE, KEY, ""));
        x += WIDE + GAP;
        this.buttonList.add(new GuiButton(SPACE, x, y, spaceW, KEY, "Space"));
        x += spaceW + GAP;
        this.buttonList.add(new GuiButton(LEFT, x, y, KEY, KEY, "<"));
        x += STEP;
        this.buttonList.add(new GuiButton(RIGHT, x, y, KEY, KEY, ">"));
        x += STEP;
        this.buttonList.add(new GuiButton(DONE, x, y, WIDE, KEY, "Done"));
        this.labels();
    }

    /** Key labels follow Shift and the symbols page. */
    private void labels() {
        String[] rows = this.symbols ? SYMBOLS : LETTERS;
        for (Object o : this.buttonList) {
            GuiButton b = (GuiButton) o;
            if (b.id < 64) {
                char c = rows[b.id / 16].charAt(b.id % 16);
                b.displayString = String.valueOf(this.shift > 0 ? Character.toUpperCase(c) : c);
            } else if (b.id == SHIFT) {
                b.displayString = this.shift == 2 ? "§eCAPS" : this.shift == 1 ? "§eShift" : "Shift";
                b.enabled = !this.symbols;
            } else if (b.id == PAGE) {
                b.displayString = this.symbols ? "ABC" : "#+=";
            }
        }
    }

    @Override
    protected void actionPerformed(GuiButton b) {
        if (b.id < 64) {
            char c = (this.symbols ? SYMBOLS : LETTERS)[b.id / 16].charAt(b.id % 16);
            this.type(this.shift > 0 ? Character.toUpperCase(c) : c, 0);
            if (this.shift == 1 && Character.isLetter(c)) {
                this.shift = 0;
                this.labels();
            }
            return;
        }
        switch (b.id) {
            case BACKSPACE: this.type('\b', Keyboard.KEY_BACK); break;
            case ENTER: this.type('\r', Keyboard.KEY_RETURN); break;
            case SPACE: this.type(' ', 0); break;
            case LEFT: this.type('\0', Keyboard.KEY_LEFT); break;
            case RIGHT: this.type('\0', Keyboard.KEY_RIGHT); break;
            case DONE: this.close(); break;
            case SHIFT:
                this.shift = (this.shift + 1) % 3;
                this.labels();
                break;
            case PAGE:
                this.symbols = !this.symbols;
                this.initGui(); // rows differ in length
                break;
            default:
                break;
        }
    }

    /** One key press for the screen underneath, as a real keyboard would send it. */
    private void type(char c, int key) {
        this.parent.keyTyped(c, key);
        this.ticks = 0; // cursor shows while typing
        // the screen may have closed itself (chat sent) or opened another one: the keyboard goes with it
        if (this.mc.currentScreen == this.parent) {
            this.mc.currentScreen = this;
        }
    }

    @Override
    protected void keyTyped(char c, int key) {
        if (key == Keyboard.KEY_ESCAPE) {
            this.close();
        } else {
            this.type(c, key); // a real keyboard still works
        }
    }

    @Override
    boolean mcplusWrapNav() {
        return true;
    }

    @Override
    boolean mcplusPadButton(int button) {
        switch (button) {
            case McplusController.B: this.close(); return true;
            case McplusController.X:
                this.type('\b', Keyboard.KEY_BACK);
                this.deleteHeld = System.currentTimeMillis();
                this.nextDelete = this.deleteHeld + 300L;
                return true;
            case McplusController.Y: this.type(' ', 0); return true;
            case McplusController.LB: this.type('\0', Keyboard.KEY_LEFT); return true;
            case McplusController.RB: this.type('\0', Keyboard.KEY_RIGHT); return true;
            case McplusController.START: this.type('\r', Keyboard.KEY_RETURN); return true;
            default: return false;
        }
    }

    @Override
    Object[] mcplusPrompts() {
        return new Object[] {McplusController.A, "Type", McplusController.X, "Delete", McplusController.Y, "Space",
            McplusController.START, "Enter", McplusController.B, "Close"};
    }

    @Override
    public void updateScreen() {
        this.parent.updateScreen(); // the screen underneath keeps running (its own cursor blinks)
        this.ticks++;
    }

    /** What is being typed, with the cursor position (-1: at the end), for the box in the panel. */
    private Object[] typed() {
        if (this.parent instanceof GuiChat) {
            GuiTextField f = ((GuiChat) this.parent).inputField;
            return new Object[] {f.getText(), f.getCursorPosition()};
        }
        if (this.parent instanceof GuiEditSign) {
            GuiEditSign g = (GuiEditSign) this.parent;
            return new Object[] {g.mcplusLine(), -1};
        }
        if (this.parent instanceof GuiMcplusNotes) {
            return ((GuiMcplusNotes) this.parent).typing();
        }
        GuiTextField f = pick(textBoxes(this.parent));
        return f == null ? new Object[] {"", -1} : new Object[] {f.getText(), f.getCursorPosition()};
    }

    @Override
    public void drawScreen(int mx, int my, float partial) {
        this.repeatDelete();
        this.parent.drawScreen(-1, -1, partial);
        // a console-style panel, like the Players and Commands menus
        McplusConsoleUi.panel(this.px, this.py, W, H);
        String title = this.parent instanceof GuiChat ? "Chat"
            : this.parent instanceof GuiEditSign ? "Edit Sign: Line " + (((GuiEditSign) this.parent).mcplusLineNumber() + 1) + " of 4" : this.parent instanceof GuiMcplusNotes ? "Notes" : "Keyboard";
        this.fontRenderer.drawString(title, this.px + (W - this.fontRenderer.getStringWidth(title)) / 2, this.py + 8, McplusConsoleUi.TEXT);
        // the text so far in a sunken box, its end kept in view
        int bx = this.px + 10;
        int bw = W - 20;
        McplusConsoleUi.slot(bx, this.py + 22, bw, 18, 0xFF000000);
        Object[] t = this.typed();
        String text = (String) t[0];
        int cur = (Integer) t[1];
        if (cur < 0 || cur > text.length()) {
            cur = text.length();
        }
        String before = text.substring(0, cur);
        int room = bw - 12;
        while (this.fontRenderer.getStringWidth(before) > room && !before.isEmpty()) {
            before = before.substring(1);
        }
        String shown = this.fontRenderer.trimStringToWidth(before + text.substring(cur), room);
        this.fontRenderer.drawStringWithShadow(shown, bx + 5, this.py + 27, 0xFFFFFF);
        if (this.ticks / 6 % 2 == 0) {
            int cx = bx + 5 + this.fontRenderer.getStringWidth(before);
            drawRect(cx, this.py + 26, cx + 1, this.py + 36, 0xFFD0D0D0);
        }
        super.drawScreen(mx, my, partial);
    }

    @Override
    public void onGuiClosed() {
        // something closed the whole thing (chat sent, server closed the anvil): the screen underneath closes too
        this.parent.onGuiClosed();
    }

    @Override
    public boolean doesGuiPauseGame() {
        return this.parent.doesGuiPauseGame();
    }
}
