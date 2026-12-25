package net.minecraft.src;

import java.nio.IntBuffer;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GLContext;

/**
 * mcplus: mipmaps and anisotropic filtering for the block texture atlas. Mip levels are made on the
 * CPU per sprite, averaging colours weighted by alpha so cut-out textures (leaves, flowers) don't
 * get dark fringes in the distance, and uploaded next to each sprite and animation frame.
 */
public final class McplusMipmaps {
    private static final int GL_TEXTURE_MAX_LEVEL = 33085;
    private static final int GL_TEXTURE_MAX_ANISOTROPY = 34046;
    private static final int GL_MAX_TEXTURE_MAX_ANISOTROPY = 34047;
    private static final int GL_NEAREST_MIPMAP_NEAREST = 9984;
    private static final int GL_NEAREST_MIPMAP_LINEAR = 9986;

    /** True while the block atlas is updating its animations (sprites upload their mip levels too). */
    static boolean inBlocksAtlas;
    /** Border around each block sprite, in texels. A multiple of 16 so mip levels stay aligned. */
    static final int PAD = 16;
    /** Padding the stitcher gives sprites it is handed now (PAD while the block atlas is stitched). */
    static int stitchPad;
    private static final int[][] scratch = new int[8][];
    private static int allocatedLevels;
    private static int atlasId = -1;
    private static IntBuffer buf = GLAllocation.createDirectIntBuffer(64 * 64);

    private McplusMipmaps() {}

    /** Called right after the block atlas texture (level 0) is allocated. */
    static void allocate(int texId, int w, int h) {
        atlasId = texId;
        int levels = McplusOptions.mipmapLevel();
        while (levels > 0 && ((w >> levels) < 1 || (h >> levels) < 1)) {
            levels--;
        }
        allocatedLevels = levels;
        for (int l = 1; l <= levels; l++) {
            GL11.glTexImage2D(3553, l, 6408, Math.max(1, w >> l), Math.max(1, h >> l), 0, 32993, 33639, (IntBuffer) null);
        }
        GL11.glTexParameteri(3553, GL_TEXTURE_MAX_LEVEL, levels);
    }

    /**
     * Uploads one block sprite (the atlas must be bound): the sprite surrounded by a PAD-texel border
     * of itself wrapped around, then every mip level of that. The border is what the GPU reads when a
     * sample lands just outside a face's texture (antialiasing, mipmaps, anisotropic filtering);
     * without it those samples hit the neighbouring sprite and show as a grid along block edges.
     */
    static void uploadSprite(int[] data, int w, int h, int ox, int oy) {
        if (data == null) {
            return;
        }
        int cw = w + 2 * PAD;
        int ch = h + 2 * PAD;
        int[] cur = scratch(0, cw * ch);
        for (int y = 0; y < ch; y++) {
            int row = Math.floorMod(y - PAD, h) * w;
            int o = y * cw;
            for (int x = 0; x < cw; x++) {
                cur[o + x] = data[row + Math.floorMod(x - PAD, w)];
            }
        }
        int bx = ox - PAD;
        int by = oy - PAD;
        upload(0, bx, by, cw, ch, cur);
        for (int l = 1; l <= allocatedLevels; l++) {
            int nw = Math.max(1, cw >> 1);
            int nh = Math.max(1, ch >> 1);
            int[] next = scratch(l, nw * nh);
            for (int y = 0; y < nh; y++) {
                for (int x = 0; x < nw; x++) {
                    next[y * nw + x] = blend(cur, cw, ch, x * 2, y * 2);
                }
            }
            upload(l, bx >> l, by >> l, nw, nh, next);
            cur = next;
            cw = nw;
            ch = nh;
        }
    }

    private static int[] scratch(int level, int size) {
        if (scratch[level] == null || scratch[level].length < size) {
            scratch[level] = new int[size];
        }
        return scratch[level];
    }

    private static void upload(int level, int x, int y, int w, int h, int[] px) {
        int n = w * h;
        if (buf.capacity() < n) {
            buf = GLAllocation.createDirectIntBuffer(n);
        }
        buf.clear();
        buf.put(px, 0, n);
        buf.flip();
        GL11.glTexSubImage2D(3553, level, x, y, w, h, 32993, 33639, buf);
    }

    private static int blend(int[] p, int w, int h, int x, int y) {
        int a = 0;
        int r = 0;
        int g = 0;
        int b = 0;
        int ur = 0;
        int ug = 0;
        int ub = 0;
        int n = 0;
        for (int dy = 0; dy < 2; dy++) {
            for (int dx = 0; dx < 2; dx++) {
                int c = p[Math.min(h - 1, y + dy) * w + Math.min(w - 1, x + dx)];
                int ca = c >>> 24;
                a += ca;
                r += (c >> 16 & 255) * ca;
                g += (c >> 8 & 255) * ca;
                b += (c & 255) * ca;
                ur += c >> 16 & 255;
                ug += c >> 8 & 255;
                ub += c & 255;
                n++;
            }
        }
        if (a == 0) {
            return (ur / n) << 16 | (ug / n) << 8 | (ub / n);
        }
        return (a / n) << 24 | (r / a) << 16 | (g / a) << 8 | (b / a);
    }

    /** Sets the filters on the block atlas (vanilla uploads reset the min filter every time). */
    static void applyFilter() {
        if (atlasId < 0) {
            return;
        }
        GL11.glBindTexture(3553, atlasId);
        GL11.glTexParameteri(3553, 10240, 9728); // magnify: sharp pixels up close
        if (allocatedLevels > 0) {
            GL11.glTexParameteri(3553, 10241, McplusOptions.mipmapLinear() ? GL_NEAREST_MIPMAP_LINEAR : GL_NEAREST_MIPMAP_NEAREST);
            GL11.glTexParameteri(3553, GL_TEXTURE_MAX_LEVEL, allocatedLevels);
        } else {
            GL11.glTexParameteri(3553, 10241, 9728);
        }
        if (GLContext.getCapabilities().GL_EXT_texture_filter_anisotropic) {
            float max = GL11.glGetFloat(GL_MAX_TEXTURE_MAX_ANISOTROPY);
            float want = allocatedLevels > 0 ? Math.min(max, McplusOptions.anisotropic()) : 1.0F;
            GL11.glTexParameterf(3553, GL_TEXTURE_MAX_ANISOTROPY, Math.max(1.0F, want));
        }
    }

    /** Glass (the atlas must be bound): blends neighbouring texels where the texture is shrunk; close up it stays sharp. */
    static void smoothFar(boolean on) {
        if (allocatedLevels > 0) {
            GL11.glTexParameteri(3553, 10241, on ? GL11.GL_LINEAR_MIPMAP_LINEAR
                : McplusOptions.mipmapLinear() ? GL_NEAREST_MIPMAP_LINEAR : GL_NEAREST_MIPMAP_NEAREST);
        }
    }

    /**
     * Water and glass (the atlas must be bound): no anisotropic filtering. Seen flat from far away it reads far past the
     * border round a sprite, into empty parts of the atlas, and far water turned see-through and black.
     */
    static void flatFar(boolean on) {
        if (allocatedLevels > 0 && McplusOptions.anisotropic() > 1 && GLContext.getCapabilities().GL_EXT_texture_filter_anisotropic) {
            GL11.glTexParameterf(3553, GL_TEXTURE_MAX_ANISOTROPY,
                on ? 1.0F : Math.min(GL11.glGetFloat(GL_MAX_TEXTURE_MAX_ANISOTROPY), McplusOptions.anisotropic()));
        }
    }

    /** Options changed: a new level count needs the atlas rebuilt; filters apply at once. */
    public static void apply() {
        Minecraft mc = Minecraft.getMinecraft();
        if (atlasId >= 0 && McplusOptions.mipmapLevel() != allocatedLevels) {
            // only the textures: a full resource reload also restarts the sound system, which can stall for seconds
            mc.getTextureManager().onResourceManagerReload(mc.getResourceManager());
            if (mc.renderGlobal != null) {
                mc.renderGlobal.loadRenderers();
            }
        } else {
            applyFilter();
        }
    }

    /** Animated Textures setting. */
    static boolean animates(String name) {
        return McplusOptions.animatedTextures;
    }
}
