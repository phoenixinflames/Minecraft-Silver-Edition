package net.minecraft.src;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

/**
 * mcplus: speech bubbles. The host's game tells the players near someone who spoke ("MCPLUS|Say"), and they draw the
 * words over that player's head, with the sound the speaker picked (sent ahead of the message as "MCPLUS|Voice").
 * Vanilla ignores both, so vanilla players only see the chat line.
 */
final class McplusBubbles {
    static final String SAY = "MCPLUS|Say", VOICE = "MCPLUS|Voice";
    static final String[] SOUND_NAMES = {"None", "Oof", "Pop", "Ding", "Click", "Meow", "Villager", "Oink"};
    static final String[] SOUNDS = {null, "random.classic_hurt", "random.pop", "random.orb", "random.click",
        "mob.cat.meow", "mob.villager.haggle", "mob.pig.say"};
    /** How far the message is sent, and how near a speaker must be for their chat line to be left out. */
    private static final double RANGE = 64.0, HIDE_RANGE = 32.0;
    private static final int WRAP = 140;
    private static final double FADE_FROM = 16.0, SHOWN = 48.0;

    private static final class Bubble {
        final int entity;
        final String text;
        final long until;

        Bubble(int entity, String text) {
            this.entity = entity;
            this.text = text;
            this.until = Minecraft.getSystemTime() + Math.min(10000L, 4000L + 50L * text.length());
        }
    }

    private static final List<Bubble> bubbles = new ArrayList<Bubble>();
    private static World world;
    /** The chat line about to arrive that the bubble replaces. */
    private static String hideName, hideText;

    private McplusBubbles() {}

    // ---- server side

    static void said(EntityPlayerMP from, String text, int sound) {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (DataOutputStream o = new DataOutputStream(b)) {
            o.writeInt(from.entityId);
            o.writeByte(sound);
            o.writeUTF(from.getCommandSenderName());
            o.writeUTF(text);
        } catch (IOException e) {
            return;
        }
        for (Object other : from.mcServer.getConfigurationManager().playerEntityList) {
            EntityPlayerMP p = (EntityPlayerMP) other;
            if (p.dimension == from.dimension && p.getDistanceSqToEntity(from) <= RANGE * RANGE) {
                p.playerNetServerHandler.sendPacketToPlayer(new Packet250CustomPayload(SAY, b.toByteArray()));
            }
        }
    }

    // ---- client side

    /** Before a chat message goes out: which sound goes with it (only our hosts listen). */
    static void sending(NetClientHandler h) {
        if (McplusRoles.known()) {
            h.addToSendQueue(new Packet250CustomPayload(VOICE, new byte[] {(byte) McplusOptions.chatSound}));
        }
    }

    static void receive(Minecraft mc, byte[] data) {
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(data))) {
            int id = in.readInt();
            int sound = in.readByte();
            String name = in.readUTF(), text = in.readUTF();
            Entity e = mc.theWorld == null ? null : mc.theWorld.getEntityByID(id);
            if (mc.thePlayer != null && id == mc.thePlayer.entityId) {
                e = mc.thePlayer;
            }
            if (e == null) {
                return;
            }
            if (McplusOptions.hearChatSounds && McplusOptions.chatSoundVolume > 0.0F && sound > 0 && sound < SOUNDS.length) {
                mc.theWorld.playSound(e.posX, e.posY, e.posZ, SOUNDS[sound], McplusOptions.chatSoundVolume * 0.85F, 1.0F, false); // a little over other sounds (1.0 was too loud)
            }
            if (!McplusOptions.speechBubbles) {
                return;
            }
            if (world != mc.theWorld) {
                bubbles.clear();
                world = mc.theWorld;
            }
            bubbles.add(new Bubble(id, text));
            // two at most for one speaker
            int of = 0;
            for (int i = bubbles.size() - 1; i >= 0; i--) {
                if (bubbles.get(i).entity == id && ++of > 2) {
                    bubbles.remove(i);
                }
            }
            if (McplusOptions.hideBubbleChat && fullySeen(mc, id, text)) {
                hideName = name;
                hideText = text;
            }
        } catch (IOException ex) {
            // ignore a broken packet
        }
    }

    /** Whether this chat line is one a bubble shows instead (asked once for the line that follows the bubble). */
    static boolean hides(String line) {
        if (hideText == null) {
            return false;
        }
        String s = StringUtils.stripControlCodes(line);
        if (!s.endsWith(hideText) || !s.contains(hideName)) {
            return false;
        }
        hideText = null;
        return true;
    }

    /** A speaker's place on screen this frame: in the window (-1 to 1) and how many window halves a block is there. */
    private static final class Anchor {
        final int entity;
        /** x and y are where the tail's tip goes. */
        final double x, y, perBlock;
        final float alpha;

        Anchor(int entity, double x, double y, double perBlock, float alpha) {
            this.alpha = alpha;
            this.entity = entity;
            this.x = x;
            this.y = y;
            this.perBlock = perBlock;
        }
    }

    /** A point (camera-relative) in the window: {x, y (-1 to 1), depth factor}, or null behind the camera. */
    private static double[] project(double x, double y, double z) {
        double ex = VIEW.get(0) * x + VIEW.get(4) * y + VIEW.get(8) * z + VIEW.get(12);
        double ey = VIEW.get(1) * x + VIEW.get(5) * y + VIEW.get(9) * z + VIEW.get(13);
        double ez = VIEW.get(2) * x + VIEW.get(6) * y + VIEW.get(10) * z + VIEW.get(14);
        double w = PROJECTION.get(3) * ex + PROJECTION.get(7) * ey + PROJECTION.get(11) * ez + PROJECTION.get(15);
        if (w < 0.05) {
            return null;
        }
        return new double[] {(PROJECTION.get(0) * ex + PROJECTION.get(4) * ey + PROJECTION.get(8) * ez + PROJECTION.get(12)) / w,
            (PROJECTION.get(1) * ex + PROJECTION.get(5) * ey + PROJECTION.get(9) * ez + PROJECTION.get(13)) / w, w};
    }

    /** Whether the matrices were read this frame. */
    private static boolean seen;
    private static final List<Anchor> anchors = new ArrayList<Anchor>();
    private static final FloatBuffer VIEW = BufferUtils.createFloatBuffer(16), PROJECTION = BufferUtils.createFloatBuffer(16);
    /**
     * Notes where the speakers are on screen (while the world's camera is set up). The bubbles are drawn later with
     * the HUD: flat and upright from any angle, and over every block, like name tags.
     */
    static void locate(float partial) {
        Minecraft m0 = Minecraft.getMinecraft();
        seen = McplusOptions.speechBubbles && m0.theWorld != null;
        if (seen) {
            VIEW.clear();
            PROJECTION.clear();
            GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX, VIEW);
            GL11.glGetFloat(GL11.GL_PROJECTION_MATRIX, PROJECTION);
        }
        anchors.clear();
        Minecraft mc = Minecraft.getMinecraft();
        if (bubbles.isEmpty() || mc.theWorld != world || !McplusOptions.speechBubbles) {
            return;
        }
        long now = Minecraft.getSystemTime();
        for (Iterator<Bubble> it = bubbles.iterator(); it.hasNext();) {
            if (it.next().until < now) {
                it.remove();
            }
        }
        for (Bubble b : bubbles) {
            Anchor at = anchor(mc, b.entity, partial);
            if (at != null) {
                anchors.add(at);
            }
        }
    }

    /** Where a speaker's bubble goes on screen (with the matrices last read), or null when it isn't shown. */
    private static Anchor anchor(Minecraft mc, int id, float partial) {
        Entity e = id == mc.thePlayer.entityId ? mc.thePlayer : mc.theWorld.getEntityByID(id);
        if (e == null || e.isDead || e.isInvisible() || e == mc.renderViewEntity && mc.gameSettings.thirdPersonView == 0
            // sneaking hides a name tag behind walls, so the bubble too
            || e.isSneaking() && !mc.thePlayer.canEntityBeSeen(e)) {
            return null;
        }
        double x = e.lastTickPosX + (e.posX - e.lastTickPosX) * partial - RenderManager.renderPosX;
        double top = e.lastTickPosY + (e.posY - e.lastTickPosY) * partial - RenderManager.renderPosY - e.yOffset + e.height;
        double z = e.lastTickPosZ + (e.posZ - e.lastTickPosZ) * partial - RenderManager.renderPosZ;
        if (x * x + top * top + z * z > SHOWN * SHOWN) {
            return null;
        }
        double[] head = project(x, top + 0.1, z);
        if (head == null) {
            return null;
        }
        double perBlock = Math.abs(PROJECTION.get(5)) / head[2];
        // the highest the head reaches on screen, so from below or close up the bubble stays off the face
        double tip = head[1];
        for (int c = 0; c < 4; c++) {
            double[] corner = project(x + ((c & 1) == 0 ? -0.28 : 0.28), top + 0.1, z + ((c & 2) == 0 ? -0.28 : 0.28));
            if (corner != null) {
                tip = Math.max(tip, corner[1]);
            }
        }
        // others carry a name tag (its middle half a block over the head) to sit above; you don't
        double[] tag = e == mc.renderViewEntity ? null : project(x, top + 0.5, z);
        if (tag != null) {
            tip = Math.max(tip, tag[1] + 0.17 * Math.abs(PROJECTION.get(5)) / tag[2]);
        }
        // solid up to FADE_FROM blocks from the camera, then ever more see-through
        double away = Math.sqrt(x * x + top * top + z * z);
        float alpha = (float) Math.max(0.2, 1.0 - 0.8 * Math.max(0.0, away - FADE_FROM) / (SHOWN - FADE_FROM));
        return new Anchor(id, head[0], tip + 0.12 * perBlock, perBlock, alpha);
    }

    /** Screen pixels for each of the font's: whole ones, so the bubble stays crisp. */
    private static int pixel(Minecraft mc, double perBlock) {
        int least = Math.max(1, Math.round(mc.displayHeight / 480.0F)), most = Math.max(2, Math.round(mc.displayHeight / 240.0F));
        return Math.max(least, Math.min(most, (int) Math.round(0.022 * perBlock * mc.displayHeight / 2.0)));
    }

    /** Whether a new bubble with this text is wholly on screen and solid (then its chat line isn't needed). */
    private static boolean fullySeen(Minecraft mc, int id, String text) {
        if (!seen) {
            return false;
        }
        Anchor at = anchor(mc, id, 1.0F);
        if (at == null || at.alpha < 1.0F) {
            return false;
        }
        int px = pixel(mc, at.perBlock);
        List<?> lines = mc.fontRenderer.listFormattedStringToWidth(text, WRAP);
        int w = 0;
        for (Object l : lines) {
            w = Math.max(w, mc.fontRenderer.getStringWidth((String) l));
        }
        double sx = (at.x + 1.0) / 2.0 * mc.displayWidth, sy = (1.0 - at.y) / 2.0 * mc.displayHeight;
        double half = (w / 2 + 6) * px, top = sy - (lines.size() * 9 + 12) * px;
        return sx - half >= 0.0 && sx + half <= mc.displayWidth && top >= 0.0 && sy <= mc.displayHeight;
    }

    /** Draws the bubbles located this frame, in the HUD's units. */
    static void draw(Minecraft mc, double guiW, double guiH) {
        if (anchors.isEmpty()) {
            return;
        }
        double gui = guiH / mc.displayHeight; // HUD units in a screen pixel
        // whole screen pixels for each of the font's, so the bubble stays crisp
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        List<Integer> speakers = new ArrayList<Integer>();
        List<Integer> heights = new ArrayList<Integer>(); // how far up each speaker's bubbles reach
        int i = bubbles.size() - 1;
        for (int a = anchors.size() - 1; a >= 0; a--) { // newest first: it is the lowest, with the tail
            Anchor at = anchors.get(a);
            while (i >= 0 && bubbles.get(i).entity != at.entity) {
                i--;
            }
            if (i < 0) {
                i = bubbles.size() - 1;
                continue;
            }
            String text = bubbles.get(i).text;
            int known = speakers.indexOf(at.entity);
            if (known >= 0) {
                text = older(at.entity);
                if (text == null) {
                    continue;
                }
            }
            double perBlockPx = at.perBlock * mc.displayHeight / 2.0;
            int px = pixel(mc, at.perBlock);
            double sx = Math.round((at.x + 1.0) / 2.0 * mc.displayWidth);
            double sy = Math.round((1.0 - at.y) / 2.0 * mc.displayHeight);
            int up = known < 0 ? 0 : heights.get(known);
            GL11.glPushMatrix();
            GL11.glTranslated(sx * guiW / mc.displayWidth, sy * gui, 0.0);
            GL11.glScaled(px * gui, px * gui, 1.0);
            int height = box(mc.fontRenderer, text, -up, known < 0, (int) (at.alpha * 255.0F) << 24);
            GL11.glPopMatrix();
            if (known < 0) {
                speakers.add(at.entity);
                heights.add(height);
            } else {
                heights.set(known, up + height);
            }
        }
        anchors.clear();
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }

    /** The speaker's message before the newest one, or null. */
    private static String older(int entity) {
        int of = 0;
        for (int i = bubbles.size() - 1; i >= 0; i--) {
            if (bubbles.get(i).entity == entity && ++of == 2) {
                return bubbles.get(i).text;
            }
        }
        return null;
    }

    /** A white pixel-art bubble whose bottom is at `bottom`; returns how much room it took. */
    private static int box(FontRenderer font, String text, int bottom, boolean tail, int alpha) {
        int FILL = alpha | 0xFFFFFF, EDGE = alpha;
        List<?> lines = font.listFormattedStringToWidth(text, WRAP);
        int w = 0;
        for (Object l : lines) {
            w = Math.max(w, font.getStringWidth((String) l));
        }
        int half = w / 2 + 5, h = lines.size() * 9 + 6;
        int y1 = bottom - (tail ? 5 : 1), y0 = y1 - h;
        // row by row, so no pixel is painted twice (it would be less see-through there)
        for (int y = y0 - 1; y < (tail ? y1 + 5 : y1 + 1); y++) {
            int edge = 0, fill = 0; // half widths of the outline's outside and of the white inside
            if (y >= y0 - 1 && y <= y1) {
                int in = Math.min(y - y0, y1 - 1 - y); // rows in from the top or bottom
                edge = in < 0 ? half - 2 : in < 2 ? half : half + 1;
                fill = in < 0 ? 0 : in < 2 ? half - 2 + in : half;
            }
            int t = y - y1;
            if (tail && t >= -1) {
                edge = Math.max(edge, t < 0 ? 0 : t < 2 ? 4 : t < 4 ? 3 : 2);
                fill = Math.max(fill, t < 0 ? 0 : t == 0 ? 3 : t < 3 ? 2 : t == 3 ? 1 : 0);
            }
            if (fill > 0) {
                Gui.drawRect(-edge, y, -fill, y + 1, EDGE);
                Gui.drawRect(-fill, y, fill, y + 1, FILL);
                Gui.drawRect(fill, y, edge, y + 1, EDGE);
            } else {
                Gui.drawRect(-edge, y, edge, y + 1, EDGE);
            }
        }
        int ty = y0 + 4;
        GL11.glEnable(GL11.GL_BLEND); // (drawRect turns it off again)
        for (Object l : lines) {
            font.drawString((String) l, -font.getStringWidth((String) l) / 2, ty, alpha | 0x101010);
            ty += 9;
        }
        return h + (tail ? 7 : 3);
    }
}
