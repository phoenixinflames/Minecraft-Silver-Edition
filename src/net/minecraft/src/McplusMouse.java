package net.minecraft.src;

import org.lwjgl.input.Mouse;

/**
 * mcplus: the game's view of the mouse pointer. During self-tests the pointer is pretend, so tests never
 * move or capture the real one (the person at the PC keeps their mouse).
 */
final class McplusMouse {
    private McplusMouse() {}

    private static final boolean FAKE = McplusAutoTest.ENABLED;
    /** Pretend position in window pixels (0,0 bottom left), -1 until a test sets it. */
    private static int fx = -1;
    private static int fy = -1;

    static int x() {
        return FAKE && fx >= 0 ? fx : Mouse.getX();
    }

    static int y() {
        return FAKE && fx >= 0 ? fy : Mouse.getY();
    }

    static int eventX() {
        return FAKE && fx >= 0 ? fx : Mouse.getEventX();
    }

    static int eventY() {
        return FAKE && fx >= 0 ? fy : Mouse.getEventY();
    }

    static void setPosition(int x, int y) {
        if (FAKE) {
            fx = x;
            fy = y;
        } else {
            Mouse.setCursorPosition(x, y);
        }
    }

    static void setGrabbed(boolean grab) {
        if (!FAKE) {
            Mouse.setGrabbed(grab);
        }
    }
}
