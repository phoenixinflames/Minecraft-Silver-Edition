package net.minecraft.src;

import org.lwjgl.opengl.GL11;

/**
 * mcplus: "Modern Horse Model", the newer (1.15+) horse shape: one-piece legs, a longer flat head, a straight tail
 * hanging from the rump, the saddle as a skirt over the back. Written from how the newer game's horse looks; its
 * texture is laid out 64x64 the newer way and is made from 1.6.4's own horse textures by McplusHorseTexture.
 * Used for every kind of horse (donkeys and mules get long ears; chests on the sides).
 */
public class McplusModelHorse extends ModelBase {
    private static final float RAD = (float) (Math.PI / 180.0);
    private static final float PI = (float) Math.PI;

    private final ModelRenderer body, neck, head, mane, mouth, ear1, ear2, longEar1, longEar2, tail;
    private final ModelRenderer hindLeft, hindRight, frontLeft, frontRight;
    private final ModelRenderer saddle, bit1, bit2, rein1, rein2, headgear, noseband, chest1, chest2;

    public McplusModelHorse() {
        this.textureWidth = 64;
        this.textureHeight = 64;
        body = part(0, 32, 0.0F, 11.0F, 5.0F);
        body.addBox(-5.0F, -8.0F, -17.0F, 10, 10, 22, 0.05F);
        neck = part(0, 35, 0.0F, 4.0F, -12.0F);
        neck.addBox(-2.05F, -6.0F, -2.0F, 4, 12, 7);
        head = child(neck, 0, 13, 0.0F, 0.0F, 0.0F);
        head.addBox(-3.0F, -11.0F, -2.0F, 6, 5, 7);
        mane = child(neck, 56, 36, 0.0F, 0.0F, 0.0F);
        mane.addBox(-1.0F, -11.0F, 5.01F, 2, 16, 2);
        mouth = child(neck, 0, 25, 0.0F, -11.0F, -2.0F); // turns about the top back edge to open
        mouth.addBox(-2.0F, 0.0F, -5.0F, 4, 5, 5);
        ear1 = child(head, 19, 16, 0.0F, 0.0F, 0.0F);
        ear1.addBox(0.55F, -13.0F, 4.0F, 2, 3, 1, -0.001F);
        ear2 = child(head, 19, 16, 0.0F, 0.0F, 0.0F);
        ear2.addBox(-2.55F, -13.0F, 4.0F, 2, 3, 1, -0.001F);
        longEar1 = child(head, 0, 12, 1.25F, -10.0F, 4.0F);
        longEar1.addBox(-1.0F, -7.0F, 0.0F, 2, 7, 1);
        turn(longEar1, PI / 12.0F, 0.0F, PI / 12.0F);
        longEar2 = child(head, 0, 12, -1.25F, -10.0F, 4.0F);
        longEar2.addBox(-1.0F, -7.0F, 0.0F, 2, 7, 1);
        turn(longEar2, PI / 12.0F, 0.0F, -PI / 12.0F);
        hindLeft = part(48, 21, 4.0F, 14.0F, 7.0F);
        hindLeft.mirror = true;
        hindLeft.addBox(-3.0F, -1.01F, -1.0F, 4, 11, 4);
        hindRight = part(48, 21, -4.0F, 14.0F, 7.0F);
        hindRight.addBox(-1.0F, -1.01F, -1.0F, 4, 11, 4);
        frontLeft = part(48, 21, 4.0F, 14.0F, -10.0F);
        frontLeft.mirror = true;
        frontLeft.addBox(-3.0F, -1.01F, -1.9F, 4, 11, 4);
        frontRight = part(48, 21, -4.0F, 14.0F, -10.0F);
        frontRight.addBox(-1.0F, -1.01F, -1.9F, 4, 11, 4);
        tail = child(body, 42, 36, 0.0F, -5.0F, 2.0F);
        tail.addBox(-1.5F, 0.0F, 0.0F, 3, 14, 4);
        turn(tail, PI / 6.0F, 0.0F, 0.0F);
        saddle = child(body, 26, 0, 0.0F, 0.0F, 0.0F);
        saddle.addBox(-5.0F, -8.0F, -9.0F, 10, 9, 9, 0.5F);
        bit1 = child(head, 29, 5, 0.0F, 0.0F, 0.0F);
        bit1.addBox(2.0F, -9.0F, -6.0F, 1, 2, 2);
        bit2 = child(head, 29, 5, 0.0F, 0.0F, 0.0F);
        bit2.addBox(-3.0F, -9.0F, -6.0F, 1, 2, 2);
        rein1 = child(neck, 32, 2, 0.0F, 0.0F, 0.0F);
        rein1.addBox(3.1F, -6.0F, -8.0F, 0, 3, 16);
        turn(rein1, -PI / 6.0F, 0.0F, 0.0F);
        rein2 = child(neck, 32, 2, 0.0F, 0.0F, 0.0F);
        rein2.addBox(-3.1F, -6.0F, -8.0F, 0, 3, 16);
        turn(rein2, -PI / 6.0F, 0.0F, 0.0F);
        headgear = child(head, 1, 1, 0.0F, 0.0F, 0.0F);
        headgear.addBox(-3.0F, -11.0F, -1.9F, 6, 5, 6, 0.2F);
        noseband = child(head, 19, 0, 0.0F, 0.0F, 0.0F);
        noseband.addBox(-2.0F, -11.0F, -4.0F, 4, 5, 2, 0.2F);
        chest1 = child(body, 26, 21, 6.0F, -8.0F, 0.0F);
        chest1.addBox(-4.0F, 0.0F, -2.0F, 8, 8, 3);
        turn(chest1, 0.0F, -PI / 2.0F, 0.0F);
        chest2 = child(body, 26, 21, -6.0F, -8.0F, 0.0F);
        chest2.addBox(-4.0F, 0.0F, -2.0F, 8, 8, 3);
        turn(chest2, 0.0F, PI / 2.0F, 0.0F);
    }

    private ModelRenderer part(int u, int v, float x, float y, float z) {
        ModelRenderer r = new ModelRenderer(this, u, v);
        r.setRotationPoint(x, y, z);
        return r;
    }

    private ModelRenderer child(ModelRenderer parent, int u, int v, float x, float y, float z) {
        ModelRenderer r = part(u, v, x, y, z);
        parent.addChild(r);
        return r;
    }

    private static void turn(ModelRenderer r, float x, float y, float z) {
        r.rotateAngleX = x;
        r.rotateAngleY = y;
        r.rotateAngleZ = z;
    }

    @Override
    public void render(Entity e, float swing, float amount, float age, float yaw, float pitch, float scale) {
        EntityHorse h = (EntityHorse) e;
        int type = h.getHorseType();
        boolean adult = h.isAdultHorse();
        boolean saddled = adult && h.isHorseSaddled();
        boolean longEars = type == 1 || type == 2;
        ear1.showModel = ear2.showModel = !longEars;
        longEar1.showModel = longEar2.showModel = longEars;
        saddle.showModel = bit1.showModel = bit2.showModel = headgear.showModel = noseband.showModel = saddled;
        rein1.showModel = rein2.showModel = saddled && h.riddenByEntity != null;
        chest1.showModel = chest2.showModel = adult && h.isChested();
        if (adult) {
            legs(scale);
            body.render(scale);
            neck.render(scale);
            return;
        }
        // a foal: long legs, a small body and a big head, all meeting where they join on a grown horse
        float s = h.getHorseSize();
        float legY = 0.5F + s * 0.5F;
        float legT = 1.5F * (1.0F - legY);
        float bodyT = legT + 0.8125F * (legY - s);
        float headS = 0.5F + s * s * 0.5F;
        GL11.glPushMatrix();
        GL11.glTranslatef(0.0F, legT, 0.0F);
        GL11.glScalef(s, legY, s);
        legs(scale);
        GL11.glPopMatrix();
        GL11.glPushMatrix();
        GL11.glTranslatef(0.0F, bodyT, 0.0F);
        GL11.glScalef(s, s, s);
        body.render(scale);
        GL11.glPopMatrix();
        GL11.glPushMatrix();
        GL11.glTranslatef(0.0F, bodyT + 0.25F * (s - headS), -0.75F * (s - headS));
        GL11.glScalef(headS, headS, headS);
        neck.render(scale);
        GL11.glPopMatrix();
    }

    private void legs(float scale) {
        hindLeft.render(scale);
        hindRight.render(scale);
        frontLeft.render(scale);
        frontRight.render(scale);
    }

    private static float lerpAngle(float from, float to, float t) {
        return from + t * MathHelper.wrapAngleTo180_float(to - from);
    }

    @Override
    public void setLivingAnimations(EntityLivingBase e, float swing, float amount, float pt) {
        super.setLivingAnimations(e, swing, amount, pt);
        EntityHorse h = (EntityHorse) e;
        float turnYaw = lerpAngle(e.prevRotationYawHead, e.rotationYawHead, pt) - lerpAngle(e.prevRenderYawOffset, e.renderYawOffset, pt);
        turnYaw = Math.max(-20.0F, Math.min(20.0F, turnYaw)) * RAD;
        float nod = (e.prevRotationPitch + (e.rotationPitch - e.prevRotationPitch) * pt) * RAD;
        if (amount > 0.2F) {
            nod += MathHelper.cos(swing * 0.4F) * 0.15F * amount;
        }
        float eat = h.getGrassEatingAmount(pt);
        float stand = h.getRearingAmount(pt);
        float notStand = 1.0F - stand;
        float rest = 1.0F - Math.max(stand, eat);
        float open = h.func_110201_q(pt);
        float age = e.ticksExisted + pt;
        // head and neck: down to the grass while eating, up and back while rearing
        neck.rotateAngleX = stand * (PI / 12.0F + nod) + eat * (2.1816616F + MathHelper.sin(age) * 0.05F) + rest * (PI / 6.0F + nod);
        neck.rotateAngleY = (stand + rest) * turnYaw;
        neck.rotationPointY = stand * -4.0F + eat * 11.0F + rest * 4.0F;
        neck.rotationPointZ = stand * -4.0F + eat * -12.0F + rest * -12.0F;
        mouth.rotateAngleX = -0.2F * open;
        body.rotateAngleX = stand * -PI / 4.0F;
        // legs: walking, or kicking the air while rearing
        float water = e.isInWater() ? 0.2F : 1.0F;
        float walk = MathHelper.cos(water * swing * 0.6662F + PI);
        float kick = MathHelper.cos(age * 0.6F + PI);
        float standLeg = PI / 12.0F * stand;
        frontLeft.rotationPointY = frontRight.rotationPointY = 2.0F * stand + 14.0F * notStand;
        frontLeft.rotationPointZ = frontRight.rotationPointZ = -6.0F * stand - 10.0F * notStand;
        hindLeft.rotateAngleX = standLeg - walk * 0.5F * amount * notStand;
        hindRight.rotateAngleX = standLeg + walk * 0.5F * amount * notStand;
        frontLeft.rotateAngleX = (-PI / 3.0F + kick) * stand + walk * 0.8F * amount * notStand;
        frontRight.rotateAngleX = (-PI / 3.0F - kick) * stand - walk * 0.8F * amount * notStand;
        // tail: lifts as it moves, swishes now and then
        tail.rotateAngleX = PI / 6.0F + amount * 0.75F;
        tail.rotationPointY = -5.0F + amount;
        tail.rotationPointZ = 2.0F + amount * 2.0F;
        tail.rotateAngleY = h.field_110278_bp != 0 ? MathHelper.cos(age * 0.7F) : 0.0F;
    }
}
