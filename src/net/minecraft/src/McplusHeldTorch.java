package net.minecraft.src;

import java.nio.FloatBuffer;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

/** mcplus: 3D Held Torch: a torch in the hand is the torch that stands on the ground, with its flame and smoke, not a flat picture. */
final class McplusHeldTorch {
    private static final ResourceLocation PARTICLES = new ResourceLocation("textures/particle/particles.png");
    private static final FloatBuffer M = BufferUtils.createFloatBuffer(16);
    /** Where the torch's tip is in the space held pictures are drawn in (0-1 across, 1/16 thick). */
    private static final float TIP_X = 0.5F, TIP_Y = 0.7F, TIP_Z = -0.03125F;

    private McplusHeldTorch() {}

    static boolean is(ItemStack s) {
        return McplusOptions.heldTorch3d && (s.itemID == Block.torchWood.blockID || s.itemID == Block.torchRedstoneActive.blockID || s.itemID == Block.torchRedstoneIdle.blockID);
    }

    /** Draws it where the flat picture would go; the block pictures are bound. */
    static void draw(Minecraft mc, RenderBlocks blocks, EntityLivingBase holder, ItemStack s) {
        boolean fire = s.itemID == Block.torchWood.blockID, lit = s.itemID != Block.torchRedstoneIdle.blockID;
        GL11.glPushAttrib(GL11.GL_CURRENT_BIT | GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT); // (the light it is drawn with too)
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        if (fire) {
            OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, 240.0F, 0.0F);
        }
        if (lit) {
            McplusShaderWorld.glow(true);
        }
        Tessellator t = Tessellator.instance;
        t.startDrawingQuads();
        t.setNormal(0.0F, 1.0F, 0.0F);
        blocks.renderTorchAtAngle(Block.blocksList[s.itemID], TIP_X - 0.5, 0.0, TIP_Z - 0.5, 0.0, 0.0, 0);
        t.draw();
        if (lit && !McplusShaderWorld.inShadow) {
            flame(mc, holder, fire);
        }
        if (lit) {
            McplusShaderWorld.glow(false);
        }
        GL11.glPopAttrib();
        mc.getTextureManager().bindTexture(TextureMap.locationBlocksTexture);
    }

    /** The particles a standing torch gives off, worked out from the time instead of kept, so they stay on a moving hand. */
    private static void flame(Minecraft mc, EntityLivingBase holder, boolean fire) {
        M.clear();
        GL11.glGetFloat(GL11.GL_PROJECTION_MATRIX, M);
        float up = M.get(5) < 0.0F ? -1.0F : 1.0F; // (upside down in menus)
        M.clear();
        GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX, M);
        float size = (float) Math.sqrt(M.get(4) * M.get(4) + M.get(5) * M.get(5) + M.get(6) * M.get(6));
        float x = M.get(0) * TIP_X + M.get(4) * TIP_Y + M.get(8) * TIP_Z + M.get(12);
        float y = M.get(1) * TIP_X + M.get(5) * TIP_Y + M.get(9) * TIP_Z + M.get(13);
        float z = M.get(2) * TIP_X + M.get(6) * TIP_Y + M.get(10) * TIP_Z + M.get(14);
        GL11.glPushMatrix();
        GL11.glLoadIdentity();
        GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glEnable(GL11.GL_ALPHA_TEST);
        mc.getTextureManager().bindTexture(PARTICLES);
        Tessellator t = Tessellator.instance;
        t.startDrawingQuads();
        t.setNormal(0.0F, 0.0F, 1.0F);
        double ticks = Minecraft.getSystemTime() / 50.0 + holder.entityId * 7;
        for (int i = 0; i < 3; i++) { // two puffs of smoke (or red dust), then the flame
            double life = i == 2 ? 26.0 : 22.0, at = ticks / life + i * 0.5;
            float age = (float) (at - Math.floor(at));
            int r = ((int) (Math.floor(at) % 100000.0) * 31 + i) * 0x5DEECE6D >>> 8; // different every time round
            float a = (r & 255) / 255.0F, b = (r >> 8 & 255) / 255.0F;
            if (i == 2 && !fire) {
                break;
            }
            float half, dx = 0.0F, dy = 0.0F, red, other;
            int picture;
            if (i == 2) {
                half = (0.13F + a * 0.05F) * (1.0F - age * age * 0.5F);
                red = other = 1.0F;
                picture = 48;
            } else {
                half = (fire ? 0.06F + a * 0.03F : 0.05F) * Math.min(1.0F, age * 8.0F);
                dx = (b - 0.5F) * (fire ? 0.08F : 0.2F);
                dy = fire ? age * 0.45F : (a - 0.5F) * 0.2F;
                red = fire ? 0.1F + a * 0.2F : 0.8F + a * 0.2F;
                other = fire ? red : 0.05F;
                picture = 7 - (int) (age * 8.0F);
            }
            t.setColorOpaque_F(red, other, other);
            double u = (picture % 16) / 16.0, v = (picture / 16) / 16.0, w = 0.0624;
            double cx = x + dx * size, cy = y + dy * size * up, h = half * size, front = z + 0.002 * size * (i + 1);
            t.addVertexWithUV(cx - h, cy - h * up, front, u, v + w);
            t.addVertexWithUV(cx + h, cy - h * up, front, u + w, v + w);
            t.addVertexWithUV(cx + h, cy + h * up, front, u + w, v);
            t.addVertexWithUV(cx - h, cy + h * up, front, u, v);
        }
        t.draw();
        GL11.glPopMatrix();
    }
}
