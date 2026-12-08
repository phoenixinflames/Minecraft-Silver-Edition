package net.minecraft.src;

import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;

/**
 * mcplus: gamepads on Linux (Steam Deck), read from the kernel's joystick device /dev/input/jsN in
 * plain Java (JInput's DirectInput plugin is Windows only).
 *
 * The joystick device numbers its axes and buttons in order of their Linux input codes (axes 0 up,
 * then buttons from BTN_MISC up, then the codes below BTN_MISC), and /sys lists which codes a device
 * has, so each number is turned back into its code. Buttons are then read by code (BTN_SOUTH = A ...),
 * which works for Steam's virtual Xbox pad, the Deck's own driver and PlayStation pads alike.
 */
final class McplusLinuxPad {
    static final boolean LINUX = System.getProperty("os.name", "").toLowerCase().contains("linux");
    private static final int ABS_X = 0x00, ABS_Y = 0x01, ABS_Z = 0x02, ABS_RX = 0x03, ABS_RY = 0x04, ABS_RZ = 0x05,
        ABS_GAS = 0x09, ABS_BRAKE = 0x0a, ABS_HAT0X = 0x10, ABS_HAT0Y = 0x11, ABS_HAT2X = 0x14, ABS_HAT2Y = 0x15,
        ABS_CNT = 0x40, BTN_MISC = 0x100, KEY_CNT = 0x300,
        BTN_SOUTH = 0x130, BTN_EAST = 0x131, BTN_NORTH = 0x133, BTN_WEST = 0x134, BTN_TL = 0x136, BTN_TR = 0x137,
        BTN_TL2 = 0x138, BTN_TR2 = 0x139, BTN_SELECT = 0x13a, BTN_START = 0x13b, BTN_THUMBL = 0x13d, BTN_THUMBR = 0x13e,
        BTN_DPAD_UP = 0x220, BTN_DPAD_DOWN = 0x221, BTN_DPAD_LEFT = 0x222, BTN_DPAD_RIGHT = 0x223;

    final String name;
    final boolean ps;
    private final InputStream in;
    private final int[] axisCode, buttonCode;
    private final boolean[] hasAbs = new boolean[ABS_CNT];
    private final short[] abs = new short[ABS_CNT];
    private final boolean[] key = new boolean[KEY_CNT];
    private volatile boolean lost;

    McplusLinuxPad(String name, InputStream in, String absCaps, String keyCaps, int wordBits) {
        this.name = name;
        String n = name.toLowerCase();
        this.ps = n.contains("sony") || n.contains("playstation") || n.contains("dualsense") || n.contains("dualshock")
            || n.trim().equals("wireless controller");
        this.in = in;
        boolean[] a = bits(absCaps, wordBits, ABS_CNT);
        boolean[] k = bits(keyCaps, wordBits, KEY_CNT);
        int[] axes = new int[ABS_CNT];
        int na = 0;
        for (int i = 0; i < ABS_CNT; i++) {
            if (a[i]) {
                axes[na++] = i;
                hasAbs[i] = true;
            }
        }
        int[] buttons = new int[KEY_CNT];
        int nb = 0;
        for (int i = BTN_MISC; i < KEY_CNT; i++) {
            if (k[i]) {
                buttons[nb++] = i;
            }
        }
        for (int i = 0; i < BTN_MISC; i++) {
            if (k[i]) {
                buttons[nb++] = i;
            }
        }
        this.axisCode = Arrays.copyOf(axes, na);
        this.buttonCode = Arrays.copyOf(buttons, nb);
        // triggers rest at the bottom of their range
        for (int c : new int[] {ABS_Z, ABS_RZ, ABS_GAS, ABS_BRAKE, ABS_HAT2X, ABS_HAT2Y}) {
            abs[c] = -32767;
        }
    }

    /** /sys capability masks: hex words, most significant first. */
    static boolean[] bits(String caps, int wordBits, int count) {
        boolean[] out = new boolean[count];
        String[] w = caps.trim().split("\\s+");
        for (int i = 0; i < w.length; i++) {
            if (w[i].isEmpty()) {
                continue;
            }
            long v = Long.parseUnsignedLong(w[i], 16);
            int base = (w.length - 1 - i) * wordBits;
            for (int b = 0; b < wordBits && b < 64; b++) {
                if ((v >>> b & 1L) != 0L && base + b < count) {
                    out[base + b] = true;
                }
            }
        }
        return out;
    }

    /** Finds and opens the first gamepad, or null. */
    static McplusLinuxPad find() {
        File[] devs = new File("/dev/input").listFiles();
        if (devs == null) {
            return null;
        }
        Arrays.sort(devs);
        int wordBits = System.getProperty("os.arch", "").contains("64") ? 64 : 32;
        for (File d : devs) {
            String js = d.getName();
            if (!js.startsWith("js")) {
                continue;
            }
            File sys = new File("/sys/class/input/" + js + "/device");
            try {
                String absCaps = read(new File(sys, "capabilities/abs"));
                String keyCaps = read(new File(sys, "capabilities/key"));
                boolean[] k = bits(keyCaps, wordBits, KEY_CNT);
                boolean[] a = bits(absCaps, wordBits, ABS_CNT);
                if (!k[BTN_SOUTH] || !a[ABS_X] || !a[ABS_Y]) {
                    continue; // not a gamepad (motion sensors, touchpads, wheels ...)
                }
                McplusLinuxPad p = new McplusLinuxPad(read(new File(sys, "name")), new FileInputStream(d), absCaps, keyCaps, wordBits);
                p.start(js);
                return p;
            } catch (IOException | RuntimeException e) {
                System.out.println("[mcplus] can't open " + d + ": " + e);
            }
        }
        return null;
    }

    private static String read(File f) throws IOException {
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).trim();
    }

    /** Reads events on a background thread until the device goes away. */
    void start(String what) {
        Thread t = new Thread(() -> {
            try {
                pump();
            } catch (IOException e) {
                // unplugged
            }
            lost = true;
        }, "Controller " + what);
        t.setDaemon(true);
        t.start();
    }

    /** struct js_event: u32 time, s16 value, u8 type (1 button, 2 axis, 0x80 initial state), u8 number. */
    void pump() throws IOException {
        byte[] e = new byte[8];
        while (true) {
            int got = 0;
            while (got < 8) {
                int r = in.read(e, got, 8 - got);
                if (r < 0) {
                    throw new EOFException();
                }
                got += r;
            }
            short value = (short) (e[4] & 0xFF | e[5] << 8);
            int type = e[6] & 0x7F, number = e[7] & 0xFF;
            if (type == 1 && number < buttonCode.length) {
                key[buttonCode[number]] = value != 0;
            } else if (type == 2 && number < axisCode.length) {
                abs[axisCode[number]] = value;
            }
        }
    }

    void close() {
        lost = true;
        try {
            in.close();
        } catch (IOException e) {
            // already gone
        }
    }

    private float axis(int code) {
        return Math.max(-1.0F, abs[code] / 32767.0F);
    }

    private boolean trigger(int... codes) {
        for (int c : codes) {
            if (c < ABS_CNT ? hasAbs[c] && abs[c] > -16384 : key[c]) {
                return true;
            }
        }
        return false;
    }

    /** Fills the buttons (McplusController order) and sticks (lx, ly, rx, ry); false once unplugged. */
    boolean read(boolean[] down, float[] sticks) {
        if (lost) {
            return false;
        }
        sticks[0] = axis(ABS_X);
        sticks[1] = axis(ABS_Y);
        sticks[2] = axis(ABS_RX);
        sticks[3] = axis(ABS_RY);
        down[McplusController.A] = key[BTN_SOUTH];
        down[McplusController.B] = key[BTN_EAST];
        // Xbox-style drivers report the left face button as BTN_X (= BTN_NORTH), PlayStation drivers by position
        down[McplusController.X] = key[ps ? BTN_WEST : BTN_NORTH];
        down[McplusController.Y] = key[ps ? BTN_NORTH : BTN_WEST];
        down[McplusController.LB] = key[BTN_TL];
        down[McplusController.RB] = key[BTN_TR];
        down[McplusController.BACK] = key[BTN_SELECT];
        down[McplusController.START] = key[BTN_START];
        down[McplusController.LS] = key[BTN_THUMBL];
        down[McplusController.RS] = key[BTN_THUMBR];
        down[McplusController.LT] = trigger(ABS_Z, ABS_HAT2Y, ABS_BRAKE, BTN_TL2);
        down[McplusController.RT] = trigger(ABS_RZ, ABS_HAT2X, ABS_GAS, BTN_TR2);
        down[McplusController.UP] = abs[ABS_HAT0Y] < -16384 || key[BTN_DPAD_UP];
        down[McplusController.DOWN] = abs[ABS_HAT0Y] > 16384 || key[BTN_DPAD_DOWN];
        down[McplusController.LEFT] = abs[ABS_HAT0X] < -16384 || key[BTN_DPAD_LEFT];
        down[McplusController.RIGHT] = abs[ABS_HAT0X] > 16384 || key[BTN_DPAD_RIGHT];
        return true;
    }
}
