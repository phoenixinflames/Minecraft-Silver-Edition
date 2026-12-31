package net.minecraft.src;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.List;
import net.java.games.input.Component;
import net.java.games.input.Controller;
import net.java.games.input.DirectInputEnvironmentPlugin;
import org.lwjgl.BufferUtils;
import org.lwjgl.input.Cursor;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.GL11;

/**
 * mcplus: gamepad support (Xbox and PlayStation layouts) through JInput's DirectInput plugin on Windows
 * (ships with 1.6.4), and the joystick device on Linux (McplusLinuxPad, Steam Deck).
 *
 * JInput lists devices only once per plugin, so while no pad is connected a background thread makes
 * a fresh plugin every few seconds (and frees the old one's devices and window): a pad plugged in
 * after launch is found within ~3 s, and a pad that is unplugged is dropped and looked for again.
 *
 * In game the pad drives the normal key bindings (so everything that reads them just works), with
 * the button for each action set in Controls > Controller > Button Mapping, plus analog movement and
 * camera. In menus the left stick moves a crosshair cursor and the D-pad jumps between buttons and
 * slots (Select makes the stick jump too), A clicks or grabs a slider, X right-clicks, Y quick-moves,
 * B goes back, the right stick scrolls.
 *
 * Buttons are named after the Xbox pad; on a PlayStation pad A = Cross, B = Circle, X = Square,
 * Y = Triangle.
 */
public final class McplusController {
    static final int A = 0, B = 1, X = 2, Y = 3, LB = 4, RB = 5, BACK = 6, START = 7, LS = 8, RS = 9,
        UP = 10, DOWN = 11, LEFT = 12, RIGHT = 13, LT = 14, RT = 15, COUNT = 16;
    /** Pictures only (not buttons): the sticks. */
    static final int STICK_L = 16, STICK_R = 17;
    static final String[] XBOX_NAMES = {"A", "B", "X", "Y", "LB", "RB", "Back", "Start", "Left Stick", "Right Stick",
        "D-pad Up", "D-pad Down", "D-pad Left", "D-pad Right", "LT", "RT"};
    static final String[] PS_NAMES = {"Cross", "Circle", "Square", "Triangle", "L1", "R1", "Select", "Start", "L3", "R3",
        "D-pad Up", "D-pad Down", "D-pad Left", "D-pad Right", "L2", "R2"};
    /** Actions that can be mapped: option field, shown name. */
    static final String[][] ACTIONS = {
        {"padJump", "Jump"}, {"padSneak", "Sneak"}, {"padSprint", "Sprint"},
        {"padAttack", "Attack / Mine"}, {"padUse", "Use / Place"}, {"padPickBlock", "Pick Block"},
        {"padDrop", "Drop Item"}, {"padInventory", "Inventory"}, {"padCrafting", "Crafting"},
        {"padHotbarLeft", "Hotbar Left"}, {"padHotbarRight", "Hotbar Right"},
        {"padPerspective", "Camera View"}, {"padPlayerList", "Player List"}, {"padPlayers", "Players Menu"}, {"padChat", "Chat / Commands"}, {"padCommandsMenu", "Commands Menu"}, {"padIsometric", "Isometric Screenshot"}, {"padPause", "Pause"}};
    private static final float DEAD = 0.2F;
    private static final ResourceLocation XBOX_ICONS = new ResourceLocation("textures/mcplus/pad_xbox.png");
    private static final ResourceLocation PS_ICONS = new ResourceLocation("textures/mcplus/pad_ps.png");
    private static final ResourceLocation CURSOR = new ResourceLocation("textures/mcplus/cursor.png");

    private static volatile Pad pad;
    private static volatile boolean started;

    /** Self-test: input comes from these instead of a real pad. */
    static boolean fake;
    static final float[] fakeAxes = new float[4]; // lx, ly, rx, ry
    static final boolean[] fakeDown = new boolean[COUNT];

    private static float lx, ly, rx, ry;
    private static final boolean[] down = new boolean[COUNT];
    private static final boolean[] was = new boolean[COUNT];
    /** Held when the screen changed: ignored until released (the press that opened a menu doesn't click in it). */
    private static final boolean[] consumed = new boolean[COUNT];
    private static final long[] repeatAt = new long[COUNT];
    private static final long[] pressedAt = new long[COUNT];
    /** gui(): this frame's presses and which of them the screen used (kept to avoid allocating every frame) */
    private static final boolean[] FIRE = new boolean[COUNT];
    private static final boolean[] TAKEN = new boolean[COUNT];
    private static final List<KeyBinding> heldKeys = new ArrayList<KeyBinding>();
    private static boolean sprintHeld;
    private static boolean sprintLatch;
    private static boolean sneakToggle;
    private static long sneakToggledAt;
    /** Per menu, the option last chosen with the pad that opened another menu: selected again when you come back. */
    private static final java.util.Map<String, String> lastPick = new java.util.HashMap<String, String>();
    private static boolean sneakHeld;
    private static GuiScreen lastScreen;
    private static boolean screenSeen;
    private static boolean titleSeen;
    /** Which of the screen's options has the outline, to find it again when the window changes size. */
    private static int navAt = -1;
    private static float cx = -1.0F;
    /** Inventory slot the cursor is gliding onto (snap), or null. */
    private static int[] snapTo;
    /** The stick moved the cursor last frame (a snap starts only when it is let go, so a trackpad isn't pulled). */
    private static boolean stickWasMoving;
    private static float cy;
    private static int setX = -1;
    private static int setY = -1;
    private static float wheelAcc;
    private static long lastNanos;
    /** The cursor is being driven by the pad (drawn as a crosshair, the system pointer hidden). */
    private static boolean padCursor;
    /** When the pointer was last moved by the pad (the OS reports the move a little later). */
    private static long setAt;
    /** Where the system pointer settled after the pad last moved it (the OS may scale positions, e.g. 150% display scaling). */
    private static int baseX = Integer.MIN_VALUE;
    private static int baseY;
    /** D-pad selection: an outline around the chosen button or slot instead of the crosshair. */
    private static boolean navMode;
    private static int[] navRect;
    /** The scrolling list drawn by the current screen (world list, servers...), for D-pad selection. */
    static GuiSlot slotList;
    static GuiScreen slotListScreen;
    /** A slider picked with A: the D-pad steps it (a quarter, or one of its own steps), the left stick moves it smoothly. */
    private static GuiButton grabbed;
    /** The grabbed slider's exact position: options round what they store, so reading it back each frame would undo small moves. */
    private static float grabValue;
    private static long sliderTickAt;
    /** Select (Back) in a menu: the left stick steps between options like the D-pad instead of moving the pointer. */
    static boolean stickNav = true; // locked by default: the stick steps through the options (Select frees it)
    /** When Select last switched the left stick between the pointer and stepping options (for the notice). */
    private static long cursorNoteAt;
    /** Select the first option once the new screen has been drawn (it was opened with the pad). */
    private static int selectFirstIn;
    private static Cursor blank;
    /** Last time the pad was used (ms). */
    private static long lastUse;
    /** GUI: list scrolling that GuiSlot takes in its drawScreen. */
    static int slotWheel;
    /** GUI: Y is a shift-click. */
    static boolean shift;
    /** Mapping screen: waiting for a button; set here when one is pressed. */
    static int captured = -1;
    static boolean capturing;
    private static float moveX, moveY;
    private static final Field[] ACTION_FIELDS = new Field[ACTIONS.length];

    static {
        for (int i = 0; i < ACTIONS.length; i++) {
            try {
                ACTION_FIELDS[i] = McplusOptions.class.getField(ACTIONS[i][0]);
            } catch (NoSuchFieldException e) {
                throw new RuntimeException(e);
            }
        }
    }

    private McplusController() {}

    /** A connected pad and the components we read. */
    private static final class Pad {
        final Controller c;
        final DirectInputEnvironmentPlugin env;
        final McplusLinuxPad linux;
        final String name;
        final boolean ps;
        final Component x, y, z, rx, ry, rz, pov;
        final Component[] buttons = new Component[14];

        /** A Linux pad: read by McplusLinuxPad, none of the JInput fields. */
        Pad(McplusLinuxPad l) {
            this.c = null;
            this.env = null;
            this.linux = l;
            this.name = l.name;
            this.ps = l.ps;
            this.x = this.y = this.z = this.rx = this.ry = this.rz = this.pov = null;
        }

        Pad(Controller c, DirectInputEnvironmentPlugin env) {
            this.c = c;
            this.env = env;
            this.linux = null;
            this.name = c.getName();
            String n = String.valueOf(c.getName()).toLowerCase();
            // Sony pads call themselves just "Wireless Controller" (other makers often add to that)
            this.ps = n.trim().equals("wireless controller") || n.contains("dualsense") || n.contains("dualshock") || n.contains("ps4")
                || n.contains("ps5") || n.contains("playstation") || n.contains("sony");
            this.x = c.getComponent(Component.Identifier.Axis.X);
            this.y = c.getComponent(Component.Identifier.Axis.Y);
            this.z = c.getComponent(Component.Identifier.Axis.Z);
            this.rx = c.getComponent(Component.Identifier.Axis.RX);
            this.ry = c.getComponent(Component.Identifier.Axis.RY);
            this.rz = c.getComponent(Component.Identifier.Axis.RZ);
            this.pov = c.getComponent(Component.Identifier.Axis.POV);
            Component.Identifier.Button[] ids = {Component.Identifier.Button._0, Component.Identifier.Button._1, Component.Identifier.Button._2,
                Component.Identifier.Button._3, Component.Identifier.Button._4, Component.Identifier.Button._5, Component.Identifier.Button._6,
                Component.Identifier.Button._7, Component.Identifier.Button._8, Component.Identifier.Button._9, Component.Identifier.Button._10,
                Component.Identifier.Button._11, Component.Identifier.Button._12, Component.Identifier.Button._13};
            for (int i = 0; i < ids.length; i++) {
                this.buttons[i] = c.getComponent(ids[i]);
            }
        }
    }

    /** Starts the background thread that looks for pads (and for new ones after one is unplugged). */
    static void start() {
        if (started) {
            return;
        }
        started = true;
        Thread t = new Thread(() -> {
            while (true) {
                try {
                    if (McplusOptions.controller && pad == null && !fake && shouldScan()) {
                        scan();
                    }
                    rest(pad == null ? 3000L : 1000L);
                } catch (InterruptedException e) {
                    return;
                } catch (Throwable e) {
                    System.out.println("[mcplus] controller scan failed: " + e);
                    try {
                        rest(30000L);
                    } catch (InterruptedException e2) {
                        return;
                    }
                }
            }
        }, "Controller scan");
        t.setDaemon(true);
        t.start();
    }

    private static Method pump;

    /**
     * Sleeps, answering Windows' messages meanwhile. JInput makes a hidden window on this thread, kept while a pad is
     * connected; left unanswered, any program that sends a message to every window froze until Windows gave up on ours.
     */
    private static void rest(long ms) throws InterruptedException {
        long end = System.nanoTime() + ms * 1000000L;
        do {
            if (Util.getOSType() == EnumOS.WINDOWS) {
                try {
                    if (pump == null) {
                        pump = Class.forName("org.lwjgl.opengl.WindowsDisplay").getDeclaredMethod("nUpdate"); // handles the calling thread's messages
                        pump.setAccessible(true);
                    }
                    pump.invoke(null);
                } catch (Exception e) {
                    Thread.sleep(ms);
                    return;
                }
            }
            Thread.sleep(50L);
        } while (System.nanoTime() < end);
    }

    /** Raw input's list of game controllers when last looked (null: not looked yet). */
    private static String lastHid;
    /** Full scans still to try after that list changed (a pad can show there a moment before DirectInput has it). */
    private static int scansLeft;

    /**
     * Whether to do a full DirectInput scan now. A scan sets DirectInput up from scratch, which also takes and lets
     * go of the keyboard and mouse; doing that every 3 s raced DirectInput's own keyboard hook and crashed the game
     * inside DINPUT8.dll while typing. So scan at startup and when Windows' list of HID devices changes (a pad
     * switched on or plugged in, also through a wireless adapter), checked through raw input, which touches no device.
     */
    private static boolean shouldScan() {
        if (McplusLinuxPad.LINUX) {
            return true; // reading /dev/input is harmless
        }
        String hid = hidDevices();
        if (hid == null) {
            return true; // raw input unavailable: the old way
        }
        if (lastHid == null || !hid.equals(lastHid)) {
            scansLeft = lastHid == null ? 1 : 3;
            lastHid = hid;
        }
        if (scansLeft > 0) {
            scansLeft--;
            return true;
        }
        return false;
    }

    /** Handles of every HID device Windows lists (not keyboards or mice), or null if that fails. */
    static String hidDevices() {
        try {
            Class<?> plugin = Class.forName("net.java.games.input.RawInputEnvironmentPlugin");
            Class<?> queueClass = Class.forName("net.java.games.input.RawInputEventQueue");
            Class<?> deviceClass = Class.forName("net.java.games.input.RawDevice");
            java.lang.reflect.Constructor<?> qc = queueClass.getDeclaredConstructor();
            qc.setAccessible(true);
            Method enumerate = plugin.getDeclaredMethod("enumerateDevices", queueClass, List.class);
            enumerate.setAccessible(true);
            Method getType = deviceClass.getDeclaredMethod("getType");
            Method getHandle = deviceClass.getDeclaredMethod("getHandle");
            getType.setAccessible(true);
            getHandle.setAccessible(true);
            List<Object> devices = new ArrayList<Object>();
            enumerate.invoke(null, qc.newInstance(), devices);
            List<Long> found = new ArrayList<Long>();
            for (Object d : devices) {
                if ((Integer) getType.invoke(d) == 2) { // RIM_TYPEHID
                    found.add((Long) getHandle.invoke(d));
                }
            }
            java.util.Collections.sort(found);
            return found.toString();
        } catch (Throwable e) {
            return null;
        }
    }

    private static void scan() {
        if (McplusLinuxPad.LINUX) {
            McplusLinuxPad l = McplusLinuxPad.find();
            if (l != null) {
                pad = new Pad(l);
                System.out.println("[mcplus] controller connected: " + l.name);
            }
            return;
        }
        DirectInputEnvironmentPlugin env = new DirectInputEnvironmentPlugin();
        if (!env.isSupported()) {
            return;
        }
        for (Controller c : env.getControllers()) {
            Controller.Type type = c.getType();
            if ((type == Controller.Type.GAMEPAD || type == Controller.Type.STICK) && c.getComponents().length >= 10) {
                pad = new Pad(c, env);
                System.out.println("[mcplus] controller connected: " + c.getName());
                return;
            }
        }
        free(env);
    }

    /** Frees a plugin's DirectInput devices and its hidden window (JInput only does that at exit). */
    private static void free(DirectInputEnvironmentPlugin env) {
        try {
            Field f = DirectInputEnvironmentPlugin.class.getDeclaredField("active_devices");
            f.setAccessible(true);
            List devices = (List) f.get(env);
            for (Object d : new ArrayList<Object>(devices)) {
                Method m = d.getClass().getDeclaredMethod("release");
                m.setAccessible(true);
                m.invoke(d); // safe twice: it checks its own released flag
            }
            devices.clear(); // so the exit hook has nothing left to release
            Field w = DirectInputEnvironmentPlugin.class.getDeclaredField("window");
            w.setAccessible(true);
            Object window = w.get(env);
            Method destroy = window.getClass().getDeclaredMethod("destroy");
            destroy.setAccessible(true);
            destroy.invoke(window);
        } catch (Throwable e) {
            // leave it: worst case a little memory until exit
        }
    }

    static String padName() {
        Pad p = pad;
        return p == null ? null : p.name;
    }

    static boolean isPs() {
        Pad p = pad;
        return McplusOptions.controllerLayout == 2 || McplusOptions.controllerLayout == 0 && p != null && p.ps;
    }

    static String buttonName(int b) {
        return b < 0 || b >= COUNT ? "None" : (isPs() ? PS_NAMES : XBOX_NAMES)[b];
    }

    /** The pad was used in the last 30 s (prompts and the console crafting menu follow this). */
    /** Whether the pad is what's being used now (for pad-only hints such as tooltips beside the selection). */
    static boolean padInUse() {
        return inUse() && padCursor;
    }

    /** The first button of a binding (for its prompt picture), or -1 when unbound. */
    private static int firstButton(String field) {
        int m = bound(field);
        return m == 0 ? -1 : Integer.numberOfTrailingZeros(m);
    }

    /**
     * In game with the pad (option In-Game Button Prompts): what the main buttons do, like the console editions.
     * Bottom left X Crafting, Y Inventory (and sneak to dismount); bottom right the triggers, always shown, their
     * words following what is held and aimed at (LT Place/Eat/Drink/Draw Bow/Block/Use, RT Mine/Attack).
     */
    static void drawGameHints(Minecraft mc, int w, int h) {
        if (!McplusOptions.padGamePrompts || !inUse() || mc.currentScreen != null || mc.gameSettings.hideGUI || mc.thePlayer == null) {
            return;
        }
        List<Object> items = new ArrayList<Object>();
        EntityPlayer p = mc.thePlayer;
        ItemStack held = p.getCurrentEquippedItem();
        MovingObjectPosition hit = mc.objectMouseOver;
        boolean block = hit != null && hit.typeOfHit == EnumMovingObjectType.TILE;
        hint(items, "padCrafting", "Crafting");
        hint(items, "padInventory", "Inventory");
        String use = "Use";
        if (held != null && held.getItem() instanceof ItemFood && p.canEat(held.itemID == Item.appleGold.itemID)) {
            use = "Eat";
        } else if (held != null && held.getItemUseAction() == EnumAction.drink) {
            use = "Drink";
        } else if (held != null && held.getItemUseAction() == EnumAction.bow) {
            use = "Draw Bow";
        } else if (held != null && held.getItemUseAction() == EnumAction.block) {
            use = "Block";
        } else if (block && held != null && held.getItem() instanceof ItemBlock) {
            use = "Place";
        }
        if (p.ridingEntity != null) {
            hint(items, "padSneak", "Dismount");
        }
        List<Object> right = new ArrayList<Object>();
        hint(right, "padUse", use);
        hint(right, "padAttack", block ? "Mine" : "Attack");
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        drawPrompts(mc, 10, h - PROMPT_UP, items.toArray());
        int w2 = 0;
        for (int i = 0; i < right.size(); i += 2) {
            w2 += 16 + mc.fontRenderer.getStringWidth((String) right.get(i + 1)) + 10;
        }
        drawPrompts(mc, w - w2, h - PROMPT_UP, right.toArray());
        GL11.glEnable(GL11.GL_DEPTH_TEST);
    }

    private static void hint(List<Object> items, String field, String label) {
        int b = firstButton(field);
        if (b >= 0) {
            items.add(b);
            items.add(label);
        }
    }

    /** The pad was what was used just now (a screen it opened: chat, a sign it placed). */
    static boolean padJustUsed() {
        return inUse() && (padCursor || System.currentTimeMillis() - lastUse < 3000L);
    }

    /** Self-test: counts as the pad being used just now. */
    static void markUsed() {
        lastUse = System.currentTimeMillis();
    }

    /** Include Mouse in Controller Inputs is on and a controller is in use: the mouse moves the pad's cross. */
    static boolean trackpad() {
        return McplusOptions.padMouse && inUse();
    }

    static boolean inUse() {
        return (pad != null || fake) && McplusOptions.controller && System.currentTimeMillis() - lastUse < 30000L;
    }

    static int binding(int action) {
        try {
            return ACTION_FIELDS[action].getInt(null);
        } catch (IllegalAccessException e) {
            return -1;
        }
    }

    static void setBinding(int action, int button) {
        try {
            ACTION_FIELDS[action].setInt(null, button);
        } catch (IllegalAccessException e) {
            // public field
        }
    }

    /** Saved value -> button mask. Old saves hold one button index; several buttons are 0x40000000 | mask. */
    static int decode(int v) {
        if (v < 0) {
            return 0;
        }
        if ((v & 0x40000000) != 0) {
            return v & 0xFFFF;
        }
        return v < COUNT ? 1 << v : 0;
    }

    /** The buttons bound to an action, as a bit mask. */
    static int mask(int action) {
        return decode(binding(action));
    }

    static void setMask(int action, int m) {
        int single = Integer.numberOfTrailingZeros(m);
        setBinding(action, m == 0 ? -1 : m == 1 << single ? single : 0x40000000 | m);
    }

    private static int bound(String field) {
        for (int i = 0; i < ACTIONS.length; i++) {
            if (ACTIONS[i][0].equals(field)) {
                return mask(i);
            }
        }
        return 0;
    }

    /** The drop button is held (Minecraft keeps dropping, faster and faster). */
    static boolean dropHeld;

    private static boolean pressedM(int mask) {
        for (int b = 0; b < COUNT; b++) {
            if ((mask >> b & 1) != 0 && pressed(b)) {
                return true;
            }
        }
        return false;
    }

    private static boolean holdingM(int mask) {
        for (int b = 0; b < COUNT; b++) {
            if ((mask >> b & 1) != 0 && holding(b)) {
                return true;
            }
        }
        return false;
    }

    private static final float[] linuxSticks = new float[4];

    private static float axis(Component c) {
        return c == null ? 0.0F : c.getPollData();
    }

    private static boolean button(Pad p, int i) {
        return i < p.buttons.length && p.buttons[i] != null && p.buttons[i].getPollData() > 0.5F;
    }

    private static float dead(float v) {
        float a = Math.abs(v);
        return a < DEAD ? 0.0F : Math.signum(v) * Math.min(1.0F, (a - DEAD) / (1.0F - DEAD));
    }

    /** False when the pad was unplugged. */
    private static boolean read() {
        if (fake) {
            lx = fakeAxes[0];
            ly = fakeAxes[1];
            rx = fakeAxes[2];
            ry = fakeAxes[3];
            System.arraycopy(fakeDown, 0, down, 0, COUNT);
            return true;
        }
        Pad p = pad;
        if (p.linux != null) {
            if (!p.linux.read(down, linuxSticks)) {
                return false;
            }
            lx = dead(linuxSticks[0]);
            ly = dead(linuxSticks[1]);
            rx = dead(linuxSticks[2]);
            ry = dead(linuxSticks[3]);
            return true;
        }
        if (!p.c.poll()) {
            return false;
        }
        lx = dead(axis(p.x));
        ly = dead(axis(p.y));
        if (p.ps) { // how the pad reports its buttons depends on the pad, never on the icon choice
            rx = dead(axis(p.z));
            ry = dead(axis(p.rz));
            down[A] = button(p, 1);
            down[B] = button(p, 2);
            down[X] = button(p, 0);
            down[Y] = button(p, 3);
            down[LB] = button(p, 4);
            down[RB] = button(p, 5);
            down[LT] = button(p, 6);
            down[RT] = button(p, 7);
            down[BACK] = button(p, 8);
            down[START] = button(p, 9);
            down[LS] = button(p, 10);
            down[RS] = button(p, 11);
        } else {
            rx = dead(axis(p.rx));
            ry = dead(axis(p.ry));
            for (int i = 0; i < 10; i++) {
                down[i] = button(p, i); // A B X Y LB RB Back Start LS RS
            }
            float z = axis(p.z); // both triggers share one axis under DirectInput
            down[LT] = z > 0.3F;
            down[RT] = z < -0.3F;
        }
        float pv = axis(p.pov);
        down[UP] = pv == Component.POV.UP || pv == Component.POV.UP_LEFT || pv == Component.POV.UP_RIGHT;
        down[DOWN] = pv == Component.POV.DOWN || pv == Component.POV.DOWN_LEFT || pv == Component.POV.DOWN_RIGHT;
        down[LEFT] = pv == Component.POV.LEFT || pv == Component.POV.UP_LEFT || pv == Component.POV.DOWN_LEFT;
        down[RIGHT] = pv == Component.POV.RIGHT || pv == Component.POV.UP_RIGHT || pv == Component.POV.DOWN_RIGHT;
        return true;
    }

    private static boolean pressed(int b) {
        return b >= 0 && b < COUNT && down[b] && !was[b] && !consumed[b];
    }

    /** How long until a direction held for this long steps again (0: just pressed). */
    private static long repeatIn(long held, long first, long then) {
        GuiScreen s = Minecraft.getMinecraft().currentScreen;
        if (s != null && s.mcplusSlowRepeat()) {
            return held == 0L ? 600L : held < 3000L ? 300L : 130L;
        }
        return held == 0L ? first : then;
    }

    /** Pressed, or held long enough to repeat (D-pad in menus). */
    private static boolean pressedRepeat(int b) {
        long now = System.currentTimeMillis();
        if (pressed(b)) {
            pressedAt[b] = now;
            repeatAt[b] = now + repeatIn(0L, 400L, 0L);
            return true;
        }
        if (down[b] && !consumed[b] && now >= repeatAt[b]) {
            repeatAt[b] = now + repeatIn(now - pressedAt[b], 400L, 110L);
            return true;
        }
        return false;
    }

    private static boolean holding(int b) {
        return b >= 0 && b < COUNT && down[b] && !consumed[b];
    }

    /** Every frame, before the ticks run (main thread). */
    static void frame(Minecraft mc) {
        if (!started && McplusOptions.controller) {
            start();
        }
        if (!fake && (pad == null || !McplusOptions.controller)) {
            if (padCursor) {
                cursorToMouse();
            }
            return;
        }
        if (!read()) {
            Pad lost = pad;
            pad = null;
            if (lost.linux != null) {
                lost.linux.close();
            } else {
                free(lost.env);
            }
            releaseAll();
            moveX = moveY = 0.0F;
            if (mc.ingameGUI != null && mc.theWorld != null) {
                mc.ingameGUI.getChatGUI().printChatMessage("§7Controller disconnected");
            }
            return;
        }
        if (!fake && padAnnounced != pad && mc.ingameGUI != null && mc.theWorld != null) {
            padAnnounced = pad;
            mc.ingameGUI.getChatGUI().printChatMessage("§7Controller connected: " + pad.name);
        }
        long now = System.nanoTime();
        float dt = lastNanos == 0L ? 0.016F : Math.min(0.1F, (now - lastNanos) / 1.0E9F);
        lastNanos = now;
        for (int i = 0; i < COUNT; i++) {
            if (!down[i]) {
                consumed[i] = false;
            }
        }
        boolean any = lx != 0.0F || ly != 0.0F || rx != 0.0F || ry != 0.0F;
        for (int i = 0; i < COUNT; i++) {
            any |= down[i];
        }
        if (any) {
            lastUse = System.currentTimeMillis();
        }
        if (capturing) {
            for (int i = 0; i < COUNT; i++) {
                if (pressed(i)) {
                    captured = i;
                    consumed[i] = true;
                    break;
                }
            }
            System.arraycopy(down, 0, was, 0, COUNT);
            return;
        }
        GuiScreen screen = mc.currentScreen;
        if (!screenSeen || screen != lastScreen) {
            // moving the cursor freely from one menu to the next: it stays where it is, nothing gets chosen
            boolean free = !stickNav && !navMode && cx >= 0.0F && padCursor && screenSeen && lastScreen != null && screen != null;
            screenSeen = true;
            lastScreen = screen;
            for (int i = 0; i < COUNT; i++) {
                consumed[i] = down[i];
            }
            releaseAll();
            cx = free ? cx : -1.0F;
            slotWheel = 0;
            wheelAcc = 0.0F;
            navMode = false;
            navRect = null;
            grabbed = null;
            selectFirstIn = 0;
            // the title screen: always when the game starts with a pad there, and after a world however long saving took
            boolean title = screen instanceof GuiMainMenu && (!titleSeen || inUse());
            titleSeen |= screen instanceof GuiMainMenu;
            if (screen != null && (title || System.currentTimeMillis() - lastUse < 3000L || trackpad())) {
                hidePointer(); // opened with the pad: no mouse pointer popping up in the middle
                if (!free && !(screen instanceof GuiContainer) && screen.mcplusPadCursor()) {
                    selectFirstIn = 2; // menus start with their first option selected, no cursor
                }
            }
        }
        if (screen == null) {
            lastPick.clear(); // back in the game: menus start at the top again
        }
        if (screen == null && mc.thePlayer != null) {
            if (padCursor) {
                cursorToMouse();
            }
            if (any && !mc.inGameHasFocus && Display.isActive()) {
                mc.setIngameFocus();
            }
            game(mc, dt);
        } else {
            moveX = moveY = 0.0F;
            if (screen != null) {
                boolean settled = padCursor && Display.isActive() && setX >= 0 && System.currentTimeMillis() - setAt > 250L;
                if (settled && baseX == Integer.MIN_VALUE) {
                    baseX = McplusMouse.x();
                    baseY = McplusMouse.y();
                } else if (settled && trackpad() && (McplusMouse.x() != baseX || McplusMouse.y() != baseY)) {
                    // the mouse (a trackpad) is part of the controller: it moves the pad's cross, prompts stay
                    baseX = setX = McplusMouse.x();
                    baseY = setY = McplusMouse.y();
                    cx = baseX * screen.width / (float) Math.max(1, mc.displayWidth);
                    cy = screen.height - baseY * screen.height / (float) Math.max(1, mc.displayHeight) - 1;
                    navMode = false;
                    lastUse = System.currentTimeMillis();
                } else if (settled && !any && !trackpad() && System.currentTimeMillis() - lastUse > 500L
                    && (Math.abs(McplusMouse.x() - baseX) > 6 || Math.abs(McplusMouse.y() - baseY) > 6)) {
                    cursorToMouse(); // the real mouse moved: give it back its pointer
                    cx = -1.0F;
                    navMode = false;
                }
                gui(mc, screen, dt);
            }
        }
        System.arraycopy(down, 0, was, 0, COUNT);
    }

    private static Pad padAnnounced;

    private static void hold(KeyBinding kb, int mask) {
        boolean want = holdingM(mask);
        if (want && !heldKeys.contains(kb)) {
            kb.pressed = true;
            kb.pressTime++;
            heldKeys.add(kb);
        } else if (!want && heldKeys.remove(kb)) {
            kb.pressed = false;
        }
    }

    private static void releaseAll() {
        dropHeld = false;
        for (KeyBinding kb : heldKeys) {
            kb.pressed = false;
        }
        heldKeys.clear();
        GameSettings gs = Minecraft.getMinecraft().gameSettings;
        if (sprintHeld) {
            gs.keyBindSprint.pressed = false;
            sprintHeld = false;
        }
        if (sneakHeld) {
            gs.keyBindSneak.pressed = false;
            sneakHeld = false;
        }
        sprintLatch = false;
        sneakToggle = false;
    }

    private static void game(Minecraft mc, float dt) {
        GameSettings gs = mc.gameSettings;
        EntityPlayerSP p = mc.thePlayer;
        hold(gs.keyBindJump, bound("padJump"));
        hold(gs.keyBindAttack, bound("padAttack"));
        hold(gs.keyBindUseItem, bound("padUse"));
        hold(gs.keyBindPlayerList, bound("padPlayerList") == bound("padPlayers") ? 0 : bound("padPlayerList")); // same button: the menu replaces the list
        int sneak = bound("padSneak");
        int stick = sneak & (1 << LS | 1 << RS);
        // a stick click is hard to hold while moving that stick: it toggles; other buttons are held
        if (pressedM(stick) && System.currentTimeMillis() - sneakToggledAt > 150L) {
            sneakToggle = !sneakToggle; // ignoring a second click within 150 ms: stick clicks can bounce
            sneakToggledAt = System.currentTimeMillis();
        }
        boolean sneakWant = sneakToggle || holdingM(sneak & ~stick);
        if (p.capabilities.isFlying) {
            // flying: sneak flies down, so it is held whatever the button (a toggle would keep sinking)
            sneakToggle = false;
            sneakWant = holdingM(sneak);
        }
        if (sneakWant != sneakHeld) {
            gs.keyBindSneak.pressed = sneakWant;
            sneakHeld = sneakWant;
        }
        if (pressedM(bound("padPickBlock"))) {
            gs.keyBindPickBlock.pressTime++;
        }
        if (pressedM(bound("padDrop"))) {
            gs.keyBindDrop.pressTime++;
        }
        dropHeld = holdingM(bound("padDrop"));
        if (pressedM(bound("padPlayers"))) {
            releaseAll();
            mc.displayGuiScreen(new GuiMcplusPlayers());
            return;
        }
        if (pressedM(bound("padChat"))) {
            releaseAll();
            GuiChat chat = new GuiChat();
            mc.displayGuiScreen(chat);
            GuiMcplusKeyboard.open(chat); // typing straight away with the on-screen keyboard
            return;
        }
        if (pressedM(bound("padIsometric"))) {
            releaseAll();
            mc.displayGuiScreen(new GuiMcplusIso(null));
            return;
        }
        if (pressedM(bound("padCommandsMenu")) && GuiMcplusCommands.available(mc)) {
            releaseAll();
            mc.displayGuiScreen(GuiMcplusCommands.open(null));
            return;
        }
        boolean creative = mc.playerController.isInCreativeMode();
        if (pressedM(bound("padInventory"))) {
            if (creative) { // creative: the inventory button shows your own inventory, the crafting button the item list
                releaseAll();
                mc.displayGuiScreen(new GuiInventory(p, true));
                return;
            }
            gs.keyBindInventory.pressTime++;
        }
        if (pressedM(bound("padCrafting"))) {
            releaseAll();
            GuiMcplusCrafting.openFor(mc, false);
            return;
        }
        if (pressedM(bound("padHotbarLeft"))) {
            p.inventory.changeCurrentItem(p.mcplusSpectator() ? -1 : 1); // (spectating: right is faster)
        }
        if (pressedM(bound("padHotbarRight"))) {
            p.inventory.changeCurrentItem(p.mcplusSpectator() ? 1 : -1);
        }
        if (pressedM(bound("padPerspective"))) {
            gs.thirdPersonView = (gs.thirdPersonView + 1) % 3;
        }
        if (pressedM(bound("padSprint"))) {
            sprintLatch = true;
        }
        if (ly > -0.5F) {
            sprintLatch = false; // sprinting ends when the stick is let go
        }
        if (sprintLatch != sprintHeld) {
            gs.keyBindSprint.pressed = sprintLatch;
            sprintHeld = sprintLatch;
        }
        moveX = lx;
        moveY = ly;
        if (rx != 0.0F || ry != 0.0F) {
            float speed = 40.0F * McplusOptions.controllerLook; // degrees per second at full tilt
            float yaw = rx * Math.abs(rx) * speed * dt;
            float pitch = ry * Math.abs(ry) * speed * 0.75F * dt * (McplusOptions.controllerInvert ? -1.0F : 1.0F);
            p.setAngles(yaw / 0.15F, -pitch / 0.15F);
        }
        if (pressedM(bound("padPause"))) {
            releaseAll();
            mc.displayInGameMenu();
        }
    }

    private static void gui(Minecraft mc, GuiScreen s, float dt) {
        if (cx >= 0.0F && lastW > 0 && (s.width != lastW || s.height != lastH)) {
            // GUI scale or window size changed: the old outline no longer fits, so drop it and keep the pointer in place
            cx = cx * s.width / lastW;
            cy = cy * s.height / lastH;
            boolean chosen = navMode && navAt >= 0 && !(s instanceof GuiContainer);
            navMode = false;
            navRect = null;
            List<int[]> now = chosen ? targets(s) : null;
            if (chosen && navAt < now.size()) {
                choose(s, now.get(navAt));
                showPadCursor(mc, s);
            }
        }
        lastW = s.width;
        lastH = s.height;
        if (cx < 0.0F) {
            cx = McplusMouse.x() * s.width / (float) Math.max(1, mc.displayWidth);
            cy = s.height - McplusMouse.y() * s.height / (float) Math.max(1, mc.displayHeight) - 1;
            cx = Math.max(0.0F, Math.min(s.width - 1, cx));
            cy = Math.max(0.0F, Math.min(s.height - 1, cy));
        }
        if (selectFirstIn > 0 && --selectFirstIn == 0) {
            selectFirst(s);
        }
        if (s.mcplusOverlay()) {
            for (int b : new int[] {A, B, X, Y, UP, DOWN, LEFT, RIGHT, START}) {
                if (b >= UP && b <= RIGHT ? pressedRepeat(b) : pressed(b)) {
                    hidePointer(); // the pad is in charge again: its prompts show
                    s.mcplusPadButton(b);
                    consumed[b] = true;
                }
            }
            if (rx != 0.0F || ry != 0.0F || Math.abs(lx) > 0.5F || Math.abs(ly) > 0.5F) {
                hidePointer();
            }
            return;
        }
        if (grabbed != null && (!s.buttonList.contains(grabbed) || !grabbed.drawButton)) {
            grabbed = null;
        }
        if (grabbed != null) {
            slider(mc, s, dt);
            return;
        }
        if (pressed(A) && s.mcplusPadCursor()) {
            GuiButton b = buttonAt(s, (int) cx, (int) cy);
            if (b != null && b.enabled && b.mcplusSliderValue(mc) >= 0.0F) {
                consumed[A] = true;
                grabbed = b;
                grabValue = b.mcplusSliderValue(mc);
                grabFew = b.mcplusSliderSteps() <= 0 && fewValues(mc, b);
                McplusUiSound.press(mc);
                return;
            }
        }
        // Y in a menu with a text box: type in it with the on-screen keyboard
        if (pressed(Y) && GuiMcplusKeyboard.openFor(s)) {
            return;
        }
        // buttons the screen handles itself (console crafting, creative tabs)
        int[] own = {A, B, X, Y, LB, RB, UP, DOWN, LEFT, RIGHT, START};
        boolean[] fire = FIRE;
        boolean[] taken = TAKEN;
        for (int b = 0; b < COUNT; b++) {
            fire[b] = b >= UP && b <= RIGHT ? pressedRepeat(b) : pressed(b);
            taken[b] = false;
        }
        for (int b : own) {
            if (fire[b] && s.mcplusPadButton(b)) {
                taken[b] = true;
            }
            if (mc.currentScreen != s) {
                return;
            }
        }
        boolean moved = false;
        if (pressed(BACK) && s.mcplusOwnSticks()) {
            s.mcplusPadButton(BACK); // the screen's own use of Select (isometric screenshots: precise camera)
        } else if (pressed(BACK) && s.mcplusPadCursor() && !s.mcplusOwnSticks()) {
            stickNav = !stickNav;
            cursorNoteAt = System.currentTimeMillis();
            McplusUiSound.focus(mc);
            if (stickNav && !navMode) {
                selectNearest(s);
            }
            showPadCursor(mc, s);
        }
        if (!s.mcplusPadCursor()) {
            if (any() && !padCursor) {
                hidePointer();
            }
            if (!s.mcplusOwnSticks()) {
                stickAsDpad(s);
            }
        } else if (s.mcplusOwnSticks()) {
            // the screen reads the sticks (isometric screenshots): only the D-pad picks options
        } else if (stickNav) {
            int d = stickFire();
            if (d >= 0 && !s.mcplusPadButton(d) && mc.currentScreen == s) {
                if (navigate(s, d)) {
                    moved = true;
                } else if (d == UP || d == DOWN) {
                    s.mcplusScroll(d == UP ? 1 : -1);
                }
            }
            if (mc.currentScreen != s) {
                return;
            }
        } else if (lx != 0.0F || ly != 0.0F) {
            // screen heights per second at full tilt, so it feels the same at any GUI scale
            float speed = s.height * (0.25F + 0.25F * McplusOptions.controllerCursor);
            cx = Math.max(0.0F, Math.min(s.width - 1, cx + lx * Math.abs(lx) * speed * dt));
            cy = Math.max(0.0F, Math.min(s.height - 1, cy + ly * Math.abs(ly) * speed * dt));
            moved = true;
            navMode = false;
        }
        if (!stickNav && snapToSlot(s, lx, ly, dt)) {
            moved = true;
        }
        if (!taken[UP] && !taken[DOWN] && !taken[LEFT] && !taken[RIGHT]) {
            for (int b = UP; b <= RIGHT; b++) {
                if (fire[b] && !navigate(s, b)) {
                    if (b == UP) {
                        s.mcplusScroll(1);
                    } else if (b == DOWN) {
                        s.mcplusScroll(-1);
                    }
                } else if (down[b]) {
                    moved = true;
                }
            }
        }
        if (moved) {
            showPadCursor(mc, s);
        }
        int x = (int) cx;
        int y = (int) cy;
        if (!taken[A]) {
            if (pressed(A)) {
                GuiButton picked = buttonAt(s, x, y);
                s.mcplusPadClick(x, y, 0, true);
                if (picked != null && mc.currentScreen != s) {
                    lastPick.put(pickKey(s), picked.displayString);
                }
            } else if (was[A] && !down[A] && !consumed[A]) {
                s.mcplusPadClick(x, y, 0, false);
            }
        }
        if (mc.currentScreen != s) {
            return;
        }
        if (!taken[X]) {
            if (pressed(X)) {
                s.mcplusPadClick(x, y, 1, true);
            } else if (was[X] && !down[X] && !consumed[X]) {
                s.mcplusPadClick(x, y, 1, false);
            }
        }
        if (mc.currentScreen != s) {
            return;
        }
        if (moved && holding(A)) {
            s.mouseClickMove(x, y, 0, 100L); // dragging items only while A is held
        }
        if (!taken[Y] && pressed(Y)) {
            shift = true;
            try {
                s.mcplusPadClick(x, y, 0, true);
                if (mc.currentScreen == s) {
                    s.mcplusPadClick(x, y, 0, false);
                }
            } finally {
                shift = false;
            }
        }
        if (mc.currentScreen != s) {
            return;
        }
        if (ry != 0.0F && !s.mcplusOwnSticks()) {
            wheelAcc -= ry * Math.abs(ry) * 10.0F * dt; // stick up scrolls up
            int notches = (int) wheelAcc;
            wheelAcc -= notches;
            if (notches != 0) {
                s.mcplusScroll(notches);
            }
        }
        if (!taken[B] && pressed(B)) {
            back(mc, s);
        } else if (!taken[START] && pressed(START)) {
            s.keyTyped('\0', 1); // Esc: close
        }
    }

    private static GuiButton buttonAt(GuiScreen s, int x, int y) {
        for (Object o : s.buttonList) {
            GuiButton b = (GuiButton) o;
            if (b.drawButton && b.mcplusHas(x, y)) {
                return b;
            }
        }
        return null;
    }

    /** A grabbed slider: D-pad left/right by a step, left stick precisely (ticking as the value changes), A or B lets go. */
    private static void slider(Minecraft mc, GuiScreen s, float dt) {
        if (pressed(A) || pressed(B)) {
            consumed[A] |= down[A];
            consumed[B] |= down[B];
            grabbed.mcplusSliderDone(mc);
            if (!grabbed.mcplusSliderSound()) { // (a sound slider plays its sound instead)
                McplusUiSound.press(mc);
            }
            grabbed = null;
            return;
        }
        float v = grabValue;
        float nv = v;
        int steps = grabbed.mcplusSliderSteps() > 0 ? grabbed.mcplusSliderSteps() : 4;
        int pad = pressedRepeat(LEFT) ? -1 : pressedRepeat(RIGHT) ? 1 : 0;
        if (pad != 0 && grabFew) {
            nv = nextShown(mc, v, pad); // few values: the D-pad moves one
        } else if (pad < 0) {
            nv = (float) (Math.ceil(v * steps - 0.01F) - 1.0) / steps;
        } else if (pad > 0) {
            nv = (float) (Math.floor(v * steps + 0.01F) + 1.0) / steps;
        }
        nv = Math.max(0.0F, Math.min(1.0F, nv));
        String before = grabbed.displayString;
        long now = System.currentTimeMillis();
        int dir = lx > 0.3F ? 1 : lx < -0.3F ? -1 : 0;
        if (dir == 0) {
            stickSlideDir = 0;
        } else if (nv == v && (dir != stickSlideDir || now >= stickSlideAt)) {
            // the stick steps to the next value the slider shows, like the D-pad held down: a nudge moves it
            // once, holding repeats faster the further it's pushed and the longer it's held
            boolean first = dir != stickSlideDir;
            if (first) {
                stickSlideDir = dir;
                stickSlideSince = now;
            }
            nv = nextShown(mc, v, dir);
            float tilt = Math.min(1.0F, (Math.abs(lx) - 0.3F) / 0.6F);
            long held = now - stickSlideSince;
            long every = (long) (220.0F - 170.0F * tilt) / (held > 2000L ? 4 : held > 1000L ? 2 : 1);
            stickSlideAt = now + (first ? Math.max(300L, every) : Math.max(12L, every));
        }
        if (nv != v) {
            grabValue = nv;
            grabbed.mcplusSetSlider(mc, nv);
            if (!grabbed.displayString.equals(before) && now - sliderTickAt >= 40L) {
                sliderTickAt = now; // a tick when the shown value changes, at most ~14 a second
                McplusUiSound.scroll(mc);
            }
        }
    }

    private static int stickSlideDir;
    private static boolean grabFew;
    private static int lastW, lastH;

    /** Whether a slider shows at most ~30 different values (then the D-pad moves it one at a time). */
    private static boolean fewValues(Minecraft mc, GuiButton b) {
        float keep = b.mcplusSliderValue(mc);
        String keepText = b.displayString;
        java.util.Set<String> seen = new java.util.HashSet<String>();
        for (int i = 0; i <= 120 && seen.size() <= 30; i++) {
            b.mcplusSetSlider(mc, i / 120.0F);
            seen.add(b.displayString);
        }
        b.mcplusSetSlider(mc, keep);
        b.displayString = keepText;
        return seen.size() <= 30;
    }
    private static long stickSlideAt;
    private static long stickSlideSince;

    /** The nearest position that way where the grabbed slider shows a different value (or the end). */
    private static float nextShown(Minecraft mc, float v, int dir) {
        String shown = grabbed.displayString;
        for (int k = 1; k <= 1000; k++) {
            float t = Math.max(0.0F, Math.min(1.0F, v + dir * k * 0.001F));
            grabbed.mcplusSetSlider(mc, t);
            if (!grabbed.displayString.equals(shown) || t == 0.0F || t == 1.0F) {
                return t;
            }
        }
        return v;
    }

    /** B in a menu: back one screen (its Done button, or the screen it came from), never straight out of the pause menu's pages. */
    private static void back(Minecraft mc, GuiScreen s) {
        McplusUiSound.back(mc);
        if (s instanceof GuiIngameMenu) {
            for (Object o : s.buttonList) {
                GuiButton b = (GuiButton) o;
                if (b.id == 4) {
                    s.actionPerformed(b); // Back to Game, exactly as A on it (resumes the sounds too)
                    return;
                }
            }
        }
        for (Object o : s.buttonList) {
            GuiButton b = (GuiButton) o;
            if (b.id == 200 && b.drawButton && b.enabled) {
                s.actionPerformed(b); // vanilla's Done/Back (saves the settings like a click would)
                return;
            }
        }
        for (Class<?> c = s.getClass(); c != null && c != GuiScreen.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (GuiScreen.class.isAssignableFrom(f.getType()) && !java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
                    try {
                        f.setAccessible(true);
                        Object parent = f.get(s);
                        if (parent != null && parent != s) {
                            mc.displayGuiScreen((GuiScreen) parent);
                            return;
                        }
                    } catch (Exception e) {
                        // try the next
                    }
                }
            }
        }
        s.keyTyped('\0', 1); // Esc
    }

    private static String pickKey(GuiScreen s) {
        return s.getClass().getName() + (s instanceof GuiMcplusOptions ? ((GuiMcplusOptions) s).title : "");
    }

    /** A menu that swaps its buttons in place (Create World's pages): the outline starts again as if it just opened. */
    static void relayout() {
        if (navMode) { // (a free cursor stays where it is)
            navRect = null;
            selectFirstIn = 2;
        }
    }

    /** The menu's first option (top, then left) gets the outline, or the one you last chose here. */
    private static void selectFirst(GuiScreen s) {
        String want = lastPick.get(pickKey(s));
        int[] own = s.mcplusFirstTarget(want);
        if (own != null) {
            choose(s, own);
            showPadCursor(Minecraft.getMinecraft(), s);
            return;
        }
        if (want != null) {
            for (int[] t : targets(s)) {
                int[] r = rect(t);
                GuiButton b = buttonAt(s, r[0] + r[2] / 2, r[1] + r[3] / 2);
                if (b != null && want.equals(b.displayString)) {
                    choose(s, t);
                    showPadCursor(Minecraft.getMinecraft(), s);
                    return;
                }
            }
        }
        int[] best = null;
        java.util.List<int[]> all = targets(s);
        boolean below = false; // small corner buttons (update notice, language) are never the first choice
        for (int[] t : all) {
            below |= rect(t)[1] >= 26;
        }
        for (int[] t : all) {
            int[] r = rect(t);
            if (below && r[1] < 26) {
                continue;
            }
            if (best == null || r[1] < rect(best)[1] - 2 || Math.abs(r[1] - rect(best)[1]) <= 2 && r[0] < rect(best)[0]) {
                best = t;
            }
        }
        if (best != null) {
            choose(s, best);
            showPadCursor(Minecraft.getMinecraft(), s);
        }
    }

    private static int[] rect(int[] t) {
        return t.length >= 6 ? new int[] {t[2], t[3], t[4], t[5]} : new int[] {t[0] - 9, t[1] - 9, 18, 18};
    }

    private static void choose(GuiScreen s, int[] best) {
        if (best.length > 6 && best[6] != 0) {
            int moved = s.mcplusReveal(best[3], best[5]); // a list entry: scroll it into view
            best[1] -= moved;
            best[3] -= moved;
        }
        navAt = -1;
        List<int[]> all = targets(s);
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i)[0] == best[0] && all.get(i)[1] == best[1]) {
                navAt = i;
            }
        }
        cx = best[0];
        cy = best[1];
        navMode = true;
        navRect = rect(best);
    }

    private static boolean any() {
        boolean a = lx != 0.0F || ly != 0.0F || rx != 0.0F || ry != 0.0F;
        for (int i = 0; i < COUNT; i++) {
            a |= down[i];
        }
        return a;
    }

    private static long stickRepeatAt;
    private static long stickSince;
    private static int stickDir = -1;

    /** Screens without a pointer (console crafting): the left stick works like the D-pad. */
    private static void stickAsDpad(GuiScreen s) {
        int dir = stickFire();
        if (dir >= 0) {
            s.mcplusPadButton(dir);
        }
    }

    /** For a screen that reads the left stick itself (screenshot gallery): UP/DOWN/LEFT/RIGHT when it's pushed or repeats, else -1. */
    static int stickStep() {
        return stickFire();
    }

    /** The left stick as a D-pad: the direction when it is pushed or repeats, else -1. */
    private static int stickFire() {
        int dir = -1;
        if (Math.abs(lx) > 0.5F || Math.abs(ly) > 0.5F) {
            dir = Math.abs(lx) > Math.abs(ly) ? (lx < 0 ? LEFT : RIGHT) : (ly < 0 ? UP : DOWN);
        }
        long now = System.currentTimeMillis();
        if (dir < 0) {
            stickDir = -1;
            return -1;
        }
        if (dir != stickDir) {
            stickDir = dir;
            stickSince = now;
            stickRepeatAt = now + repeatIn(0L, 450L, 0L);
            return dir;
        } else if (now >= stickRepeatAt) {
            stickRepeatAt = now + repeatIn(now - stickSince, 450L, 130L);
            return dir;
        }
        return -1;
    }

    /** Outlines the option under (or nearest to) the pointer. */
    private static void selectNearest(GuiScreen s) {
        int[] best = null;
        float bd = Float.MAX_VALUE;
        for (int[] t : targets(s)) {
            int[] r = rect(t);
            float ex = Math.max(Math.max(r[0] - cx, cx - (r[0] + r[2])), 0.0F);
            float ey = Math.max(Math.max(r[1] - cy, cy - (r[1] + r[3])), 0.0F);
            float d = ex * ex + ey * ey;
            if (d < bd) {
                bd = d;
                best = t;
            }
        }
        if (best != null) {
            choose(s, best);
        }
    }

    private static List<int[]> targets(GuiScreen s) {
        List<int[]> targets = new ArrayList<int[]>();
        for (Object o : s.buttonList) {
            GuiButton b = (GuiButton) o;
            if (b.drawButton && b.enabled && b.mcplusHas(b.xPosition + b.width / 2, b.yPosition + b.height / 2)) { // greyed-out buttons can't be chosen (Play Selected World with none picked)
                targets.add(new int[] {b.xPosition + b.width / 2, b.yPosition + b.height / 2, b.xPosition, b.yPosition, b.width, b.height});
            }
        }
        if (s instanceof GuiContainer) {
            GuiContainer g = (GuiContainer) s;
            for (Object o : g.inventorySlots.inventorySlots) {
                Slot sl = (Slot) o;
                if (sl.func_111238_b()) {
                    int sx = g.guiLeft + sl.xDisplayPosition;
                    int sy = g.guiTop + sl.yDisplayPosition;
                    targets.add(new int[] {sx + 8, sy + 8, sx - 1, sy - 1, 18, 18});
                }
            }
        }
        s.mcplusNavTargets(targets);
        if (slotList != null && slotListScreen == s) {
            slotList.mcplusNavTargets(targets);
        }
        return targets;
    }

    /** The last D-pad move: from, to, and the direction that goes straight back (so up then down returns). */
    private static int[] memFrom, memTo;
    private static int memDir = -1;

    /** Self-test: as if leaving the world had taken this long since the last press. */
    static void testIdle(long ms) {
        lastUse = System.currentTimeMillis() - ms;
        lastPick.clear();
    }

    /** Self-test: the outlined option {x, y, w, h}, or null. */
    static int[] selected() {
        return navMode ? navRect : null;
    }

    private static int opposite(int dir) {
        return dir == UP ? DOWN : dir == DOWN ? UP : dir == LEFT ? RIGHT : LEFT;
    }

    /**
     * Nothing further that way: come round to the other end. Left/right: the far end of the same row; up/down: the
     * far row, the option there nearest the current one's middle.
     */
    private static int[] wrapTarget(List<int[]> targets, int[] cur, int dx, int dy) {
        int[] best = null;
        float bestEdge = 0.0F;
        float bestAcross = Float.MAX_VALUE;
        float mx = cur[0] + cur[2] * 0.5F;
        for (int[] t : targets) {
            int[] r = rect(t);
            if (dx != 0 && (r[1] >= cur[1] + cur[3] || r[1] + r[3] <= cur[1])) {
                continue; // same row only
            }
            // how far toward the far end: smallest x for right, largest for left (rows likewise)
            float edge = dx > 0 ? -r[0] : dx < 0 ? r[0] + r[2] : dy > 0 ? -r[1] : r[1] + r[3];
            float across = dy != 0 ? Math.abs(r[0] + r[2] * 0.5F - mx) : 0.0F;
            if (best == null || edge > bestEdge + 2.0F || edge > bestEdge - 2.0F && across < bestAcross) {
                best = t;
                bestEdge = Math.max(edge, bestEdge);
                bestAcross = across;
            }
        }
        return best == null || java.util.Arrays.equals(rect(best), cur) ? null : best;
    }

    /**
     * Inventories: when the stick is let go and the cursor stopped near a slot but on none (easy to do round a
     * furnace's or brewing stand's lone slots), it glides onto that slot's middle over a few frames. Not while dragging
     * items (A held) or over a button. True while it moves the cursor.
     */
    private static boolean snapToSlot(GuiScreen s, float lx, float ly, float dt) {
        boolean letGo = stickWasMoving;
        stickWasMoving = lx != 0.0F || ly != 0.0F;
        if (!(s instanceof GuiContainer) || !s.mcplusPadCursor() || holding(A) || stickWasMoving) {
            snapTo = null;
            return false;
        }
        if (snapTo == null) {
            if (!letGo) {
                return false;
            }
            int x = (int) cx, y = (int) cy;
            if (buttonAt(s, x, y) != null || McplusInvTools.overButton((GuiContainer) s, x, y)) {
                return false;
            }
            float bestD = 8.0F;
            for (int[] t : targets(s)) {
                if (t[4] != 18 || t[5] != 18) {
                    continue; // slots only
                }
                float ox = Math.max(0.0F, Math.max(t[2] - cx, cx - (t[2] + 18)));
                float oy = Math.max(0.0F, Math.max(t[3] - cy, cy - (t[3] + 18)));
                if (ox == 0.0F && oy == 0.0F) {
                    return false; // already on a slot
                }
                float d = (float) Math.sqrt(ox * ox + oy * oy);
                if (d < bestD) {
                    bestD = d;
                    snapTo = t;
                }
            }
            if (snapTo == null) {
                return false;
            }
        }
        float k = Math.min(1.0F, dt * 18.0F);
        cx += (snapTo[0] - cx) * k;
        cy += (snapTo[1] - cy) * k;
        if (Math.abs(snapTo[0] - cx) < 0.5F && Math.abs(snapTo[1] - cy) < 0.5F) {
            cx = snapTo[0];
            cy = snapTo[1];
            snapTo = null;
        }
        return true;
    }

    /** D-pad in a menu: move to the nearest button or slot that way. False if there is none. */
    private static boolean navigate(GuiScreen s, int dir) {
        List<int[]> targets = targets(s);
        int dx = dir == LEFT ? -1 : dir == RIGHT ? 1 : 0;
        int dy = dir == UP ? -1 : dir == DOWN ? 1 : 0;
        int[] best = null;
        int[] from = navMode ? navRect : null;
        if (from != null && dir == memDir && java.util.Arrays.equals(from, memTo)) {
            for (int[] t : targets) {
                if (java.util.Arrays.equals(rect(t), memFrom)) {
                    best = t; // straight back to where the last move came from
                }
            }
        }
        if (best == null && navMode && navRect != null) {
            // rows and columns like a console menu: the next row that way, starting from the left edge
            int[] cur = navRect;
            float nearest = Float.MAX_VALUE;
            for (int[] t : targets) {
                int[] r = rect(t);
                float along = dy != 0 ? (dy > 0 ? r[1] - (cur[1] + cur[3]) : cur[1] - (r[1] + r[3]))
                    : (dx > 0 ? r[0] - (cur[0] + cur[2]) : cur[0] - (r[0] + r[2]));
                if (along < -2.0F) {
                    continue;
                }
                if (dx != 0 && (r[1] >= cur[1] + cur[3] || r[1] + r[3] <= cur[1])) {
                    continue; // left/right stays in the same row
                }
                nearest = Math.min(nearest, along);
            }
            float bestScore = Float.MAX_VALUE;
            for (int[] t : targets) {
                int[] r = rect(t);
                float along = dy != 0 ? (dy > 0 ? r[1] - (cur[1] + cur[3]) : cur[1] - (r[1] + r[3]))
                    : (dx > 0 ? r[0] - (cur[0] + cur[2]) : cur[0] - (r[0] + r[2]));
                if (along < -2.0F || along > nearest + 6.0F) {
                    continue;
                }
                if (dx != 0 && (r[1] >= cur[1] + cur[3] || r[1] + r[3] <= cur[1])) {
                    continue;
                }
                float score = dy != 0 ? Math.abs(r[0] - cur[0]) : along;
                if (score < bestScore) {
                    bestScore = score;
                    best = t;
                }
            }
        }
        boolean wrap = navMode && navRect != null && s.mcplusWrapNav();
        // wrapping screens: left/right never leave the row (the loose search below found keys on the next row)
        if (best == null && !(wrap && dx != 0)) {
            float bestScore = Float.MAX_VALUE;
            for (int pass = 0; pass < 2 && best == null; pass++) {
                for (int[] t : targets) {
                    float ox = t[0] - cx;
                    float oy = t[1] - cy;
                    float along = ox * dx + oy * dy;
                    float across = Math.abs(ox * dy) + Math.abs(oy * dx);
                    // first pass: roughly in that direction; second: anything that way at all
                    if (along < 4.0F || pass == 0 && across > along * 2.5F + 8.0F) {
                        continue;
                    }
                    float score = along + across * 2.0F;
                    if (score < bestScore) {
                        bestScore = score;
                        best = t;
                    }
                }
            }
        }
        if (best == null && wrap) {
            best = wrapTarget(targets, navRect, dx, dy);
        }
        if (best == null) {
            return false;
        }
        choose(s, best);
        if (from != null) {
            memFrom = from;
            memTo = navRect;
            memDir = opposite(dir);
        } else {
            memDir = -1;
        }
        McplusUiSound.focus(Minecraft.getMinecraft());
        return true;
    }

    private static void showPadCursor(Minecraft mc, GuiScreen s) {
        if (!Display.isActive()) {
            padCursor = true;
            return;
        }
        setX = (int) (cx * mc.displayWidth / s.width);
        setY = (int) (mc.displayHeight - (cy + 1) * mc.displayHeight / s.height);
        McplusMouse.setPosition(setX, setY);
        setAt = System.currentTimeMillis();
        baseX = Integer.MIN_VALUE;
        hidePointer();
    }

    /** Hides the system pointer (the pad is in charge); the real mouse moving brings it back. */
    private static void hidePointer() {
        if (!padCursor) {
            padCursor = true;
            if (setX < 0) {
                setX = McplusMouse.x();
                setY = McplusMouse.y();
                setAt = System.currentTimeMillis();
                baseX = Integer.MIN_VALUE;
            }
            try {
                if (blank == null) {
                    IntBuffer img = BufferUtils.createIntBuffer(1);
                    img.put(0, 0);
                    blank = new Cursor(1, 1, 0, 0, 1, img, null);
                }
                Mouse.setNativeCursor(blank);
            } catch (Throwable e) {
                // pointer stays visible
            }
        }
    }

    private static void cursorToMouse() {
        padCursor = false;
        setX = setY = -1;
        try {
            Mouse.setNativeCursor(null);
            if (Mouse.isGrabbed()) {
                // back in game: the mouse was already captured, and putting the pointer back showed it in
                // the middle of the screen; capturing again hides it as it should be
                McplusMouse.setGrabbed(false);
                McplusMouse.setGrabbed(true);
            }
        } catch (Throwable e) {
            // ignore
        }
    }

    /** Prompts sit this far above the screen bottom (clear of the title screen's version line). */
    static final int PROMPT_UP = 15;

    /** After the screen is drawn: the crosshair cursor while the pad moves it (like the console editions). */
    static void drawCursor(Minecraft mc, GuiScreen s) {
        if (s != null && padInUse()) {
            Object[] p = s.mcplusPrompts();
            boolean keys = !(s instanceof GuiChat) && GuiMcplusKeyboard.typeable(s);
            if (p == null && keys) {
                p = new Object[0];
            }
            if (p != null) {
                // like the console editions: bottom left, except X Info, bottom right (clear of the buttons)
                // A and B always first, in the same place on every screen
                java.util.List<Object> left = new java.util.ArrayList<Object>();
                java.util.List<Object> right = new java.util.ArrayList<Object>();
                for (int pass = 0; pass < 3; pass++) {
                    for (int i = 0; i + 1 < p.length; i += 2) {
                        int b = (Integer) p[i];
                        if (pass == 0 ? b != A : pass == 1 ? b != B : b == A || b == B) {
                            continue;
                        }
                        java.util.List<Object> to = b == X || b == Y ? right : left; // X and Y always on the right
                        to.add(p[i]);
                        to.add(p[i + 1]);
                    }
                }
                if (keys && !right.contains("Keyboard")) { // (unless the screen lists it itself)
                    right.add(Y); // Y opens the on-screen keyboard (to the right of Info)
                    right.add("Keyboard");
                }
                if (s.mcplusPadCursor()) {
                    right.add(BACK); // Select: free pointer <-> stick steps through the options
                    right.add(stickNav ? "Free Cursor" : "Lock Cursor");
                }
                GL11.glDisable(GL11.GL_DEPTH_TEST);
                int leftEnd = drawPrompts(mc, 10, s.height - s.mcplusPromptUp(), left.toArray()); // just above the version line
                if (!right.isEmpty()) {
                    int w = 0;
                    for (int i = 0; i < right.size(); i += 2) {
                        w += 16 + mc.fontRenderer.getStringWidth((String) right.get(i + 1)) + 10;
                    }
                    // a narrow screen (Steam Deck): the right-hand prompts go a row higher rather than over the left ones
                    int ry = s.height - s.mcplusPromptUp() - (s.width - w < leftEnd + 6 ? 16 : 0);
                    drawPrompts(mc, Math.max(10, s.width - w), ry, right.toArray());
                }
                long since = System.currentTimeMillis() - cursorNoteAt;
                if (since < 1500L && s.mcplusPadCursor()) {
                    // what Select just did, in the middle above the prompts, fading out
                    int a = (int) (255 * Math.min(1.0, (1500L - since) / 400.0));
                    if (a > 8) {
                        String note = stickNav ? "Cursor locked: the stick moves between options" : "Cursor free: the stick moves the pointer";
                        int nw = mc.fontRenderer.getStringWidth(note);
                        int ny = s.height - s.mcplusPromptUp() - 22;
                        GL11.glEnable(GL11.GL_BLEND);
                        Gui.drawRect(s.width / 2 - nw / 2 - 6, ny - 5, s.width / 2 + nw / 2 + 6, ny + 13, (a * 2 / 3) << 24);
                        mc.fontRenderer.drawStringWithShadow(note, s.width / 2 - nw / 2, ny, 0xFFFFFF | a << 24);
                    }
                }
                GL11.glEnable(GL11.GL_DEPTH_TEST);
            }
        }
        if (!padCursor || s == null || cx < 0.0F || !s.mcplusPadCursor() || s.mcplusOverlay()) {
            return;
        }
        // inventories: no outline, the pointer stays and the slot under it lights up, like the console editions
        // buttons: no outline either, their own highlight (blue, yellow text) shows the choice, like the console editions
        boolean button = grabbed == null && navMode && navRect != null && buttonAt(s, navRect[0] + navRect[2] / 2, navRect[1] + navRect[3] / 2) != null;
        if (button) {
            return;
        }
        // LCE list rows light up themselves when chosen: no outline round them either
        if (grabbed == null && navMode && navRect != null && s.mcplusLightsItself(navRect[0] + navRect[2] / 2, navRect[1] + navRect[3] / 2)) {
            return;
        }
        // a menu just opened (its first option is picked a frame later), or the cursor is locked to options:
        // no crosshair popping up in between
        if (grabbed == null && !(s instanceof GuiContainer) && (selectFirstIn > 0 || stickNav && !(navMode && navRect != null))) {
            return;
        }
        if (grabbed != null || navMode && navRect != null && !(s instanceof GuiContainer)) {
            // D-pad selection: an outline around the chosen thing, no crosshair (yellow: a slider being moved)
            int[] nr = grabbed != null ? new int[] {grabbed.xPosition, grabbed.yPosition, grabbed.width, grabbed.height} : navRect;
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glPushMatrix();
            GL11.glTranslatef(0.0F, 0.0F, 400.0F);
            int x0 = nr[0] - 1;
            int y0 = nr[1] - 1;
            int x1 = nr[0] + nr[2] + 1;
            int y1 = nr[1] + nr[3] + 1;
            outline(x0 - 1, y0 - 1, x1 + 1, y1 + 1, 0xC0000000);
            outline(x0, y0, x1, y1, grabbed != null ? 0xFFFFE040 : 0xFFFFFFFF);
            GL11.glPopMatrix();
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            return;
        }
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glEnable(GL11.GL_ALPHA_TEST);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        mc.getTextureManager().bindTexture(CURSOR); // the console editions' pointer (32 px, drawn 16 GUI units wide)
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        Tessellator t = Tessellator.instance;
        float x = (int) cx - 8;
        float y = (int) cy - 8;
        t.startDrawingQuads();
        t.addVertexWithUV(x, y + 16, 400.0, 0.0, 1.0);
        t.addVertexWithUV(x + 16, y + 16, 400.0, 1.0, 1.0);
        t.addVertexWithUV(x + 16, y, 400.0, 1.0, 0.0);
        t.addVertexWithUV(x, y, 400.0, 0.0, 0.0);
        t.draw();
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glEnable(GL11.GL_DEPTH_TEST);
    }

    private static void outline(int x0, int y0, int x1, int y1, int color) {
        Gui.drawRect(x0, y0, x1, y0 + 1, color);
        Gui.drawRect(x0, y1 - 1, x1, y1, color);
        Gui.drawRect(x0, y0 + 1, x0 + 1, y1 - 1, color);
        Gui.drawRect(x1 - 1, y0 + 1, x1, y1 - 1, color);
    }

    /** The pad is pointing in this screen: drawing uses its cursor as the mouse position. */
    static boolean pointing(GuiScreen s) {
        return padCursor && cx >= 0.0F && s != null && s.mcplusPadCursor() && (pad != null || fake) && McplusOptions.controller;
    }

    /** A is held as a click (lists read the mouse button directly). */
    static boolean clickHeld(GuiScreen s) {
        return pointing(s) && holding(A) && was[A];
    }

    /** Draws a button's picture (size x size at x, y in GUI coordinates). */
    static void drawButton(Minecraft mc, int button, int x, int y, int size) {
        if (button < 0) {
            return;
        }
        mc.getTextureManager().bindTexture(isPs() ? PS_ICONS : XBOX_ICONS);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        float u0 = (button % 8) * 128 / 1024.0F;
        float v0 = (button / 8) * 128 / 512.0F;
        float du = 128 / 1024.0F;
        float dv = 128 / 512.0F;
        Tessellator t = Tessellator.instance;
        t.startDrawingQuads();
        t.addVertexWithUV(x, y + size, 300.0, u0, v0 + dv);
        t.addVertexWithUV(x + size, y + size, 300.0, u0 + du, v0 + dv);
        t.addVertexWithUV(x + size, y, 300.0, u0 + du, v0);
        t.addVertexWithUV(x, y, 300.0, u0, v0);
        t.draw();
    }

    /** "[button] label" prompts left to right; returns the x after the last one. */
    static int drawPrompts(Minecraft mc, int x, int y, Object... buttonsAndLabels) {
        for (int i = 0; i + 1 < buttonsAndLabels.length; i += 2) {
            int b = (Integer) buttonsAndLabels[i];
            String label = (String) buttonsAndLabels[i + 1];
            if (b >= 0) {
                drawButton(mc, b, x, y - 3, 14);
                x += 16;
            }
            mc.fontRenderer.drawStringWithShadow(label, x, y, 0xFFFFFF);
            x += label.isEmpty() ? 2 : mc.fontRenderer.getStringWidth(label) + 10;
        }
        return x;
    }

    /**
     * Prompts under a panel: centred on it, wrapped into rows that fit the screen, and moved up to the
     * bottom of the screen when there's no room below the panel. A button of -1 is just text.
     */
    static void drawPromptsFit(Minecraft mc, int centerX, int y, int screenW, int screenH, Object... items) {
        int maxW = screenW - 8;
        java.util.List<int[]> rows = new java.util.ArrayList<int[]>(); // {first item, item end, width}
        int start = 0;
        int w = 0;
        for (int i = 0; i + 1 < items.length; i += 2) {
            String label = (String) items[i + 1];
            int iw = ((Integer) items[i] >= 0 ? 16 : 0) + (label.isEmpty() ? 2 : mc.fontRenderer.getStringWidth(label) + 10);
            if (w > 0 && w + iw - 8 > maxW) {
                rows.add(new int[] {start, i, w - 8});
                start = i;
                w = 0;
            }
            w += iw;
        }
        rows.add(new int[] {start, items.length, w - 8});
        y = Math.min(y, screenH - rows.size() * 16 - 1);
        for (int[] r : rows) {
            int x = Math.max(4, Math.min(screenW - 4 - r[2], centerX - r[2] / 2));
            drawPrompts(mc, x, y, java.util.Arrays.copyOfRange(items, r[0], r[1]));
            y += 16;
        }
    }

    /** Analog movement for MovementInputFromOptions (0 when the pad isn't moving). */
    static float forward() {
        return -moveY;
    }

    static float strafe() {
        return -moveX;
    }

    /** Left stick, after the dead zone (screens that read the sticks themselves: isometric screenshots). */
    static float leftX() {
        return lx;
    }

    static float leftY() {
        return ly;
    }

    /** A button (or trigger) held down. */
    static boolean held(int b) {
        return holding(b);
    }

    /** Right stick, after the dead zone (for screens that pan, like the achievements map). */
    static float rightX() {
        return rx;
    }

    static float rightY() {
        return ry;
    }

    /** A screen moves the pad's choice itself (target {x, y, rect x, y, w, h}). */
    static void pointAt(GuiScreen s, int[] t) {
        choose(s, t);
        showPadCursor(Minecraft.getMinecraft(), s);
    }

    /** Buttons this far down or lower moved up by so much: the chosen one stays chosen. */
    static void moved(GuiScreen s, int below, int up) {
        if (navMode && navRect != null && navRect[1] >= below) {
            navRect[1] -= up;
            cy -= up;
            showPadCursor(Minecraft.getMinecraft(), s);
        }
    }

    /** Self-test helpers. */
    static float cursorX() {
        return cx;
    }

    static boolean navSelected() {
        return navMode && navRect != null;
    }

    static float cursorY() {
        return cy;
    }

    static boolean heldNow(int b) {
        return down[b];
    }

    static void touch() {
        lastUse = System.currentTimeMillis();
    }
}
