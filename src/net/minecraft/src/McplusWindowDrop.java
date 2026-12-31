package net.minecraft.src;

import com.sun.jna.Function;
import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import java.io.File;
import java.lang.reflect.Method;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * mcplus: files dropped onto the game's own window (Windows only; elsewhere there is the Import World window). LWJGL
 * throws Windows' "files were dropped" message away, so while a screen wants files it is taken out of the queue just
 * before LWJGL reads the rest. Game thread only.
 */
final class McplusWindowDrop {
    private static final int WM_DROPFILES = 0x233;
    static final Queue<File> FILES = new ConcurrentLinkedQueue<File>();
    private static boolean wanted, broken;
    private static Pointer window;
    private static Memory msg;

    private McplusWindowDrop() {}

    static boolean works() {
        return !broken && Util.getOSType() == EnumOS.WINDOWS;
    }

    static void want(boolean on) {
        wanted = on && works();
        FILES.clear();
        if (!wanted && window != null) {
            call("shell32", "DragAcceptFiles", window, 0);
            window = null;
        }
    }

    static boolean wanted() {
        return wanted;
    }

    static void poll() {
        if (!wanted) {
            return;
        }
        try {
            Pointer w = handle();
            if (!w.equals(window)) { // (fullscreen makes a new one)
                window = w;
                msg = new Memory(64);
                call("shell32", "DragAcceptFiles", w, 1);
            }
            while (call("user32", "PeekMessageW", msg, w, WM_DROPFILES, WM_DROPFILES, 1) != 0) {
                Pointer drop = msg.getPointer(2L * Native.POINTER_SIZE);
                int n = call("shell32", "DragQueryFileW", drop, -1, null, 0);
                for (int i = 0; i < n; i++) {
                    int chars = call("shell32", "DragQueryFileW", drop, i, null, 0) + 1;
                    Memory name = new Memory(chars * 2L);
                    call("shell32", "DragQueryFileW", drop, i, name, chars);
                    FILES.add(new File(name.getWideString(0L)));
                }
                call("shell32", "DragFinish", drop);
            }
        } catch (Throwable e) { // no JNA, or a Windows that won't: the Import World window still works
            System.out.println("Dropping files onto the window doesn't work here: " + e);
            broken = true;
            wanted = false;
        }
    }

    static Pointer handle() throws Exception {
        Method impl = org.lwjgl.opengl.Display.class.getDeclaredMethod("getImplementation");
        impl.setAccessible(true);
        Object display = impl.invoke(null);
        Method hwnd = display.getClass().getDeclaredMethod("getHwnd");
        hwnd.setAccessible(true);
        return new Pointer((Long) hwnd.invoke(display));
    }

    /** Self-test: drops a file on the window as Explorer would. */
    static void testDrop(File f) throws Exception {
        byte[] name = (f.getAbsolutePath() + "\0\0").getBytes("UTF-16LE");
        Pointer p = Function.getFunction("kernel32", "GlobalAlloc", Function.ALT_CONVENTION).invokePointer(new Object[] {0x40, Pointer.createConstant(20L + name.length)});
        p.setInt(0L, 20);
        p.setInt(16L, 1);
        p.write(20L, name, 0, name.length);
        call("user32", "PostMessageW", handle(), WM_DROPFILES, p, Pointer.NULL);
    }

    static int call(String library, String function, Object... args) {
        return Function.getFunction(library, function, Function.ALT_CONVENTION).invokeInt(args);
    }
}
