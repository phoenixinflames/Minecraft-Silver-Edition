package net.minecraft.src;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * mcplus: what an LCE skin has besides its picture: a second line for its name, extra boxes (beaks, hats, tails,
 * whole other bodies) and how it moves. Read from a pack's pack.txt, or from LCE's own .pck files:
 * <pre>
 * [Skin Name]
 * theme=Second line
 * anim=0x2            (the console editions' flags, below)
 * box=HEAD x y z width height depth u v      (HEAD, BODY, ARM0 right, ARM1 left, LEG0 right, LEG1 left)
 * </pre>
 */
final class McplusSkinShape {
    static final int STATIC_ARMS = 0x1, ZOMBIE_ARMS = 0x2, STATIC_LEGS = 0x4, SITS = 0x8, SYNCED_LEGS = 0x20, SYNCED_ARMS = 0x40,
        ARM_UP = 0x80, NO_ARMOUR = 0x100, NO_HEAD = 0x400, NO_RIGHT_ARM = 0x800, NO_LEFT_ARM = 0x1000, NO_BODY = 0x2000,
        NO_RIGHT_LEG = 0x4000, NO_LEFT_LEG = 0x8000, NO_HAT = 0x10000;
    private static final String[] PARTS = {"HEAD", "BODY", "ARM0", "ARM1", "LEG0", "LEG1"};
    private static final int MAX_BOXES = 200;

    /** The second line under the name ("Castle Crashers"), or "". */
    String theme = "";
    int anim;
    /** {part, x, y, z, w, h, d, u, v} each. */
    final List<float[]> boxes = new ArrayList<float[]>();

    private void box(String text) {
        String[] q = text.trim().split("\\s+");
        if (q.length < 9 || this.boxes.size() >= MAX_BOXES) {
            return;
        }
        for (int p = 0; p < PARTS.length; p++) {
            if (PARTS[p].equals(q[0])) {
                try {
                    float[] b = new float[9];
                    b[0] = p;
                    for (int i = 1; i < 9; i++) {
                        b[i] = Float.parseFloat(q[i]);
                    }
                    this.add(b);
                } catch (NumberFormatException e) {
                    // not a box: left out
                }
            }
        }
    }

    /** Only boxes of a sensible size and place (they may come from another player's game). */
    private void add(float[] b) {
        for (int i = 1; i < 9; i++) {
            if (!(Math.abs(b[i]) <= 128.0F)) {
                return;
            }
        }
        if (b[0] >= 0 && b[0] < PARTS.length && b[4] >= 0 && b[5] >= 0 && b[6] >= 0 && b[4] <= 64 && b[5] <= 64 && b[6] <= 64) {
            this.boxes.add(b);
        }
    }

    private static int number(String s) {
        try {
            s = s.trim().toLowerCase(Locale.ROOT);
            return (int) (s.startsWith("0x") ? Long.parseLong(s.substring(2), 16) : Long.parseLong(s));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** A pack.txt: skin name (lower case) -> its shape. */
    static Map<String, McplusSkinShape> read(byte[] text) {
        Map<String, McplusSkinShape> out = new HashMap<String, McplusSkinShape>();
        McplusSkinShape now = null;
        for (String l : new String(text, StandardCharsets.UTF_8).split("\r?\n")) {
            l = l.trim();
            int e = l.indexOf('=');
            if (l.startsWith("[") && l.endsWith("]")) {
                out.put(l.substring(1, l.length() - 1).toLowerCase(Locale.ROOT), now = new McplusSkinShape());
            } else if (now != null && e > 0) {
                String k = l.substring(0, e).trim().toLowerCase(Locale.ROOT);
                String v = l.substring(e + 1);
                if (k.equals("theme")) {
                    now.theme = v.trim();
                } else if (k.equals("anim")) {
                    now.anim = number(v);
                } else if (k.equals("box")) {
                    now.box(v);
                }
            }
        }
        return out;
    }

    // ---- LCE's own pack files ----

    /** A .pck skin pack: fills pics (name.png, name.cape.png) and shapes. Anything else inside is skipped. */
    static void readPck(byte[] d, Map<String, byte[]> pics, Map<String, McplusSkinShape> shapes) throws IOException {
        try {
            ByteBuffer b = ByteBuffer.wrap(d).order(ByteOrder.LITTLE_ENDIAN);
            if (b.getInt(0) < 0 || b.getInt(0) > 255) {
                b.order(ByteOrder.BIG_ENDIAN); // console files
            }
            b.getInt();
            Map<Integer, String> keys = new HashMap<Integer, String>();
            for (int n = count(b.getInt()); n > 0; n--) {
                int k = b.getInt();
                keys.put(k, text(b));
            }
            if (keys.containsValue("XMLVERSION")) {
                b.getInt();
            }
            int n = count(b.getInt());
            int[] size = new int[n];
            int[] kind = new int[n];
            String[] name = new String[n];
            for (int i = 0; i < n; i++) {
                size[i] = count(b.getInt());
                kind[i] = b.getInt();
                name[i] = file(text(b));
            }
            Map<String, byte[]> capes = new HashMap<String, byte[]>();
            Map<String, String> wears = new LinkedHashMap<String, String>();
            for (int i = 0; i < n; i++) {
                McplusSkinShape s = new McplusSkinShape();
                String title = name[i].replaceAll("\\.[^.]*$", "");
                String cape = null;
                for (int p = count(b.getInt()); p > 0; p--) {
                    String k = keys.get(b.getInt());
                    String v = text(b).trim();
                    if ("DISPLAYNAME".equals(k) && !v.isEmpty()) {
                        title = v.replace('/', '-');
                    } else if ("THEMENAME".equals(k)) {
                        s.theme = v;
                    } else if ("ANIM".equals(k)) {
                        s.anim = number(v.toLowerCase(Locale.ROOT).startsWith("0x") ? v : "0x" + v);
                    } else if ("BOX".equals(k)) {
                        s.box(v);
                    } else if ("CAPEPATH".equals(k)) {
                        cape = file(v);
                    }
                }
                byte[] data = new byte[size[i]];
                b.get(data);
                if (kind[i] == 1) {
                    capes.put(name[i], data);
                } else if (kind[i] == 0) {
                    String t = title;
                    for (int c = 2; pics.containsKey(t + ".png"); c++) {
                        t = title + " " + c;
                    }
                    pics.put(t + ".png", data);
                    shapes.put(t.toLowerCase(Locale.ROOT), s);
                    if (cape != null) {
                        wears.put(t, cape);
                    }
                }
            }
            for (Map.Entry<String, String> e : wears.entrySet()) {
                if (capes.containsKey(e.getValue())) {
                    pics.put(e.getKey() + ".cape.png", capes.get(e.getValue()));
                }
            }
        } catch (RuntimeException e) {
            throw new IOException("not an LCE skin pack");
        }
    }

    private static int count(int n) {
        if (n < 0 || n > 64 * 1024 * 1024) {
            throw new IllegalArgumentException();
        }
        return n;
    }

    private static String file(String path) {
        path = path.replace('\\', '/');
        return path.substring(path.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
    }

    private static String text(ByteBuffer b) {
        byte[] t = new byte[count(b.getInt()) * 2];
        b.get(t);
        b.getInt();
        return new String(t, b.order() == ByteOrder.LITTLE_ENDIAN ? StandardCharsets.UTF_16LE : StandardCharsets.UTF_16BE);
    }

    // ---- sent to other players ----

    byte[] write() throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        DataOutputStream d = new DataOutputStream(o);
        d.writeInt(this.anim);
        for (float[] b : this.boxes) {
            d.writeByte((int) b[0]);
            for (int i = 1; i < 9; i++) {
                d.writeFloat(b[i]);
            }
        }
        return o.toByteArray();
    }

    /** What write() wrote, or null. */
    static McplusSkinShape read(byte[] sent, int max) {
        if (sent == null || sent.length < 4 || (sent.length - 4) % 33 != 0 || sent.length > max) {
            return null;
        }
        ByteBuffer b = ByteBuffer.wrap(sent);
        McplusSkinShape s = new McplusSkinShape();
        s.anim = b.getInt();
        while (b.remaining() >= 33 && s.boxes.size() < MAX_BOXES) {
            float[] f = new float[9];
            f[0] = b.get();
            for (int i = 1; i < 9; i++) {
                f[i] = b.getFloat();
            }
            s.add(f);
        }
        return s;
    }

    // ---- the model ----

    /** A player model that stands and moves the way its skin asks for. */
    static final class Body extends ModelBiped {
        final McplusSkinShape shape;
        /** The Change Skin menu: no sitting down after a while. */
        private long still;

        Body(McplusSkinShape shape, int height) {
            super(0.0F, 0.0F, 64, height);
            this.shape = shape;
        }

        /** Set while your own arm is drawn in first person: the skin's arm poses are for the whole figure. */
        static boolean firstPerson;

        /** After the model's parts are made: LCE's parts left out and boxes added. */
        void finish() {
            ModelRenderer[] part = {this.bipedHead, this.bipedBody, this.bipedRightArm, this.bipedLeftArm, this.bipedRightLeg, this.bipedLeftLeg};
            int[] off = {NO_HEAD, NO_BODY, NO_RIGHT_ARM, NO_LEFT_ARM, NO_RIGHT_LEG, NO_LEFT_LEG};
            for (int i = 0; i < part.length; i++) {
                if ((this.shape.anim & off[i]) != 0) {
                    part[i].cubeList.clear();
                }
            }
            if ((this.shape.anim & NO_HAT) != 0) {
                this.bipedHeadwear.cubeList.clear();
            }
            for (float[] b : this.shape.boxes) {
                ModelRenderer r = part[(int) b[0]];
                boolean mirror = r.mirror;
                r.mirror = false;
                r.setTextureOffset((int) b[7], (int) b[8]);
                r.addBox(b[1], b[2], b[3], (int) b[4], (int) b[5], (int) b[6]);
                r.mirror = mirror;
            }
        }

        private boolean sits(Entity e) {
            if ((this.shape.anim & SITS) == 0 || this.isRiding || this.isSneak || !(e instanceof EntityPlayer)) {
                return false;
            }
            long now = System.currentTimeMillis();
            EntityPlayer p = (EntityPlayer) e;
            if (p.limbSwingAmount > 0.01F || p.isSwingInProgress || !p.onGround && p.motionY < -0.1 || this.still == 0L) {
                this.still = now;
            }
            return now - this.still > 3000L;
        }

        @Override
        public void render(Entity e, float walk, float amount, float age, float yaw, float pitch, float scale) {
            if (this.sits(e)) {
                this.isRiding = true;
                org.lwjgl.opengl.GL11.glPushMatrix();
                org.lwjgl.opengl.GL11.glTranslatef(0.0F, 0.6F, 0.0F);
                super.render(e, walk, amount, age, yaw, pitch, scale);
                org.lwjgl.opengl.GL11.glPopMatrix();
                this.isRiding = false;
            } else {
                super.render(e, walk, amount, age, yaw, pitch, scale);
            }
        }

        @Override
        public void setRotationAngles(float walk, float amount, float age, float yaw, float pitch, float scale, Entity e) {
            super.setRotationAngles(walk, amount, age, yaw, pitch, scale, e);
            int a = this.shape.anim;
            if (firstPerson || (a & (STATIC_ARMS | ZOMBIE_ARMS | STATIC_LEGS | SYNCED_LEGS | SYNCED_ARMS | ARM_UP)) == 0) {
                return;
            }
            // the walk's share of the arms' swing, as ModelBiped put it in
            float right = MathHelper.cos(walk * 0.6662F + (float) Math.PI) * amount * (this.heldItemRight != 0 ? 0.5F : 1.0F);
            float left = MathHelper.cos(walk * 0.6662F) * amount * (this.heldItemLeft != 0 ? 0.5F : 1.0F);
            if (!this.aimedBow) {
                if ((a & ZOMBIE_ARMS) != 0) {
                    this.bipedRightArm.rotateAngleX -= right + (float) Math.PI / 2.0F;
                    this.bipedLeftArm.rotateAngleX -= left + (float) Math.PI / 2.0F;
                } else if ((a & STATIC_ARMS) != 0) {
                    this.bipedRightArm.rotateAngleX -= right;
                    this.bipedLeftArm.rotateAngleX -= left;
                } else if ((a & SYNCED_ARMS) != 0) {
                    this.bipedLeftArm.rotateAngleX += right - left;
                }
                if ((a & ARM_UP) != 0) {
                    this.bipedRightArm.rotateAngleX -= right + (float) Math.PI;
                }
            }
            if (!this.isRiding) {
                if ((a & STATIC_LEGS) != 0) {
                    this.bipedRightLeg.rotateAngleX = this.bipedLeftLeg.rotateAngleX = 0.0F;
                } else if ((a & SYNCED_LEGS) != 0) {
                    this.bipedLeftLeg.rotateAngleX = this.bipedRightLeg.rotateAngleX;
                }
            }
        }
    }
}
