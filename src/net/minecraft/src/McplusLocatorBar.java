package net.minecraft.src;

import java.util.ArrayList;
import java.util.List;
import org.lwjgl.opengl.GL11;

/**
 * mcplus: the player locator bar (option Multiplayer Settings > Player Locator Bar, like 1.21.6+). It takes the
 * experience bar's place while other players are about: each one is their face with a black outline, placed by the
 * direction they are in (the middle is straight ahead, the ends 60 degrees to either side), with a small arrow
 * when they are well above or below the view. Gaining or losing experience shows the experience bar for 3 s.
 * Only players the game already knows about (within entity tracking range), so it works on any server.
 */
final class McplusLocatorBar {
    private static final float HALF_ANGLE = 60.0F;
    private static final long XP_SHOWN_MS = 3000L;

    private static long xpKey = Long.MIN_VALUE;
    private static long xpChanged;
    private static float mix;
    private static long lastFrame;
    /** Self-test: faces drawn in the last frame. */
    static int drawn;

    private McplusLocatorBar() {}

    /** Self-test: the current mix (see {@link #mix}). */
    static float current() {
        return mix;
    }

    /** Whether the bar has anyone to show (and the option is on). */
    static boolean wanted(Minecraft mc) {
        if (!McplusOptions.locatorBar || mc.theWorld == null || mc.thePlayer == null) {
            return false;
        }
        for (Object o : mc.theWorld.playerEntities) {
            if (shows(mc, (EntityPlayer) o)) {
                return true;
            }
        }
        return false;
    }

    private static boolean shows(Minecraft mc, EntityPlayer p) {
        return p != mc.thePlayer && p != mc.renderViewEntity && !p.isDead && !p.isInvisibleToPlayer(mc.thePlayer);
    }

    /** Once per frame: 0 shows the experience bar, 1 the locator bar, in between while switching. */
    static float mix(Minecraft mc) {
        long now = System.currentTimeMillis();
        long dt = lastFrame == 0L ? 0L : Math.min(200L, now - lastFrame);
        lastFrame = now;
        EntityPlayer p = mc.thePlayer;
        long key = p.experienceLevel * 100000L + (long) (p.experience * 10000.0F);
        if (key != xpKey) {
            if (xpKey != Long.MIN_VALUE) {
                xpChanged = now;
            }
            xpKey = key;
        }
        boolean locator = wanted(mc) && (now - xpChanged >= XP_SHOWN_MS || !mc.playerController.func_78763_f());
        mix = locator ? Math.min(1.0F, mix + dt / 150.0F) : Math.max(0.0F, mix - dt / 150.0F);
        return mix;
    }

    /** Draws the bar at the experience bar's place (x, y: its top left corner; 182 x 5). */
    /** The dark bar, drawn where the experience bar goes (under the level number). */
    static void drawBar(int x, int y, float alpha) {
        if (alpha > 0.01F) {
            Gui.drawRect(x, y, x + 182, y + 5, (int) (alpha * 255.0F) << 24);
            Gui.drawRect(x + 1, y + 1, x + 181, y + 4, (int) (alpha * 160.0F) << 24 | 0x2A2A2A);
        }
    }

    /** The players' faces on the bar, drawn after the level number so they are on top of it. */
    static void draw(Minecraft mc, int x, int y, float alpha, float partial) {
        drawn = 0;
        if (alpha <= 0.01F) {
            return;
        }
        int a = (int) (alpha * 255.0F) << 24;

        EntityLivingBase v = mc.renderViewEntity;
        double vx = v.prevPosX + (v.posX - v.prevPosX) * partial;
        double vy = v.prevPosY + (v.posY - v.prevPosY) * partial + v.getEyeHeight();
        double vz = v.prevPosZ + (v.posZ - v.prevPosZ) * partial;
        float vYaw = v.prevRotationYaw + (v.rotationYaw - v.prevRotationYaw) * partial;
        float vPitch = v.prevRotationPitch + (v.rotationPitch - v.prevRotationPitch) * partial;
        if (mc.gameSettings.thirdPersonView == 2) {
            vYaw += 180.0F; // front view: the bar follows the camera
            vPitch = -vPitch;
        }
        float halfFov = (70.0F + mc.gameSettings.fovSetting * 40.0F) / 2.0F;

        // nearest drawn last, so it is on top
        List<double[]> marks = new ArrayList<double[]>();
        List<String> names = new ArrayList<String>();
        for (Object o : mc.theWorld.playerEntities) {
            EntityPlayer p = (EntityPlayer) o;
            if (!shows(mc, p)) {
                continue;
            }
            double dx = p.prevPosX + (p.posX - p.prevPosX) * partial - vx;
            double dy = p.prevPosY + (p.posY - p.prevPosY) * partial + p.height * 0.5 - vy;
            double dz = p.prevPosZ + (p.posZ - p.prevPosZ) * partial - vz;
            double h = Math.sqrt(dx * dx + dz * dz);
            float yaw = (float) (Math.atan2(dz, dx) * 180.0 / Math.PI) - 90.0F;
            float rel = MathHelper.wrapAngleTo180_float(yaw - vYaw);
            if (Math.abs(rel) > HALF_ANGLE) {
                continue;
            }
            float pitch = (float) (-Math.atan2(dy, h) * 180.0 / Math.PI);
            float relPitch = pitch - vPitch;
            marks.add(new double[] {rel, relPitch < -halfFov ? 1 : relPitch > halfFov ? -1 : 0, h * h + dy * dy});
            names.add(p.getCommandSenderName());
        }
        Integer[] order = new Integer[marks.size()];
        for (int i = 0; i < order.length; i++) {
            order[i] = i;
        }
        java.util.Arrays.sort(order, (i, j) -> Double.compare(marks.get(j)[2], marks.get(i)[2]));
        int size = 6;
        for (int i : order) {
            double[] m = marks.get(i);
            int cx = x + 91 + (int) Math.round(m[0] / HALF_ANGLE * (91 - size / 2 - 1));
            int fx = cx - size / 2;
            int fy = y - 1;
            Gui.drawRect(fx - 1, fy - 1, fx + size + 1, fy + size + 1, a);
            GuiMcplusPlayers.face(mc, names.get(i), fx, fy, size, alpha);
            if (m[1] != 0) {
                // a little arrow above (up) or below (down) the face
                int ay = m[1] > 0 ? fy - 4 : fy + size + 3;
                int col = a | 0xFFFFFF;
                Gui.drawRect(cx - 1, ay, cx + 1, ay + 1, col);
                if (m[1] > 0) {
                    Gui.drawRect(cx - 2, ay + 1, cx + 2, ay + 2, col);
                } else {
                    Gui.drawRect(cx - 2, ay - 1, cx + 2, ay, col);
                }
            }
            drawn++;
        }
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }
}
