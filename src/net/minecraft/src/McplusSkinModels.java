package net.minecraft.src;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * mcplus: player models made to fit each player's own skin. Modern (64x64) skins get their separate left arm and
 * leg and their outer layers (jacket, sleeves, trousers); old 64x32 skins keep 1.6.4's shape. With 3D Skin Layers
 * on, the outer layers are built out of small blocks, one per coloured pixel, so hats and jackets stand out from
 * the body (close up only; past 12 blocks the flat layer is drawn).
 */
final class McplusSkinModels {
    private McplusSkinModels() {}

    /** A skin's pixels (ARGB), as downloaded. */
    static final class Pixels {
        final int[] argb;
        final int w;
        final int h;

        Pixels(int[] argb, int w, int h) {
            this.argb = argb;
            this.w = w;
            this.h = h;
        }

        int alpha(int x, int y) {
            return x < 0 || y < 0 || x >= this.w || y >= this.h ? 0 : this.argb[x + y * this.w] >>> 24;
        }
    }

    private static final Map<String, Pixels> PIXELS = new java.util.concurrent.ConcurrentHashMap<String, Pixels>();
    /** LCE skins with boxes or movements of their own, by the same name. */
    private static final Map<String, McplusSkinShape> SHAPES = new java.util.concurrent.ConcurrentHashMap<String, McplusSkinShape>();
    private static final Map<String, Object[]> MODELS = new HashMap<String, Object[]>();

    /** Download thread: a player's skin arrived. */
    static void skinLoaded(String name, int[] argb, int w, int h) {
        if (name != null) {
            PIXELS.put(name, new Pixels(argb.clone(), w, h));
        }
    }

    /** Before the skin is first drawn. */
    static void shape(String name, McplusSkinShape s) {
        if (s != null) {
            SHAPES.put(name, s);
        }
    }

    /** A skin no longer used: its pixels and models go. */
    static void forget(String name) {
        PIXELS.remove(name);
        SHAPES.remove(name);
        Object[] e = MODELS.remove(name);
        if (e != null) {
            free(e[2]);
            free(e[3]);
        }
    }

    /** The model for this player, or null when their skin isn't known (1.6.4's own model then). */
    static ModelBiped get(String name, boolean slim, boolean voxels) {
        Pixels p = name == null ? null : PIXELS.get(name);
        if (p == null) {
            return null;
        }
        Object[] e = MODELS.get(name);
        if (e == null || e[0] != p || e[1] != (Boolean) slim) {
            if (e != null) {
                free(e[2]);
                free(e[3]);
            }
            e = new Object[] {p, slim, null, null, null};
            MODELS.put(name, e);
        }
        Integer depth = McplusOptions.skin3dDepth;
        if (voxels && e[3] != null && !depth.equals(e[4])) {
            free(e[3]); // 3D Skin Depth changed
            e[3] = null;
        }
        int i = voxels ? 3 : 2;
        if (e[i] == null) {
            e[i] = build(p, SHAPES.get(name), slim, voxels, depth / 8.0F);
            if (voxels) {
                e[4] = depth;
            }
        }
        return (ModelBiped) e[i];
    }

    /** Whether the bound texture is a square (64x64, modern) skin rather than an old 64x32 one. */
    static boolean boundSkinSquare() {
        int w = org.lwjgl.opengl.GL11.glGetTexLevelParameteri(org.lwjgl.opengl.GL11.GL_TEXTURE_2D, 0, org.lwjgl.opengl.GL11.GL_TEXTURE_WIDTH);
        int h = org.lwjgl.opengl.GL11.glGetTexLevelParameteri(org.lwjgl.opengl.GL11.GL_TEXTURE_2D, 0, org.lwjgl.opengl.GL11.GL_TEXTURE_HEIGHT);
        return w > 0 && w == h;
    }

    /** Frees a model's display lists (it is being replaced). */
    private static void free(Object model) {
        if (model != null) {
            for (Object r : ((ModelBiped) model).boxList) {
                ((ModelRenderer) r).mcplusFree();
            }
        }
    }

    /** depth: how far the 3D layers stand out, in pixels (3D Skin Depth). */
    private static ModelBiped build(Pixels p, McplusSkinShape shape, boolean slim, boolean voxels, float depth) {
        if (shape == null) {
            return fill(new ModelBiped(0.0F, 0.0F, 64, p.h >= 64 ? 64 : 32), p, slim, voxels, depth);
        }
        McplusSkinShape.Body b = new McplusSkinShape.Body(shape, p.h >= 64 ? 64 : 32);
        fill(b, p, slim, voxels && (shape.anim & McplusSkinShape.NO_HAT) == 0, depth);
        b.finish();
        return b;
    }

    private static ModelBiped fill(ModelBiped m, Pixels p, boolean slim, boolean voxels, float depth) {
        boolean modern = p.h >= 64;
        int arm = slim ? 3 : 4;
        float armY = slim ? 2.5F : 2.0F;
        m.bipedRightArm = new ModelRenderer(m, 40, 16);
        m.bipedRightArm.addBox(-(arm - 1), -2.0F, -2.0F, arm, 12, 4, 0.0F);
        m.bipedRightArm.setRotationPoint(-5.0F, armY, 0.0F);
        m.bipedLeftArm = new ModelRenderer(m, modern ? 32 : 40, modern ? 48 : 16);
        m.bipedLeftArm.mirror = !modern;
        m.bipedLeftArm.addBox(-1.0F, -2.0F, -2.0F, arm, 12, 4, 0.0F);
        m.bipedLeftArm.setRotationPoint(5.0F, armY, 0.0F);
        if (modern) {
            m.bipedLeftLeg = new ModelRenderer(m, 16, 48);
            m.bipedLeftLeg.addBox(-2.0F, 0.0F, -2.0F, 4, 12, 4, 0.0F);
            m.bipedLeftLeg.setRotationPoint(1.9F, 12.0F, 0.0F);
        }
        if (voxels) {
            m.bipedHeadwear.showModel = false;
            layer(m, m.bipedHead, p, 32, 0, -4, -8, -4, 8, 8, 8, false, depth);
        }
        if (!modern) {
            return m;
        }
        layer(m, m.bipedBody, p, 16, 32, -4, 0, -2, 8, 12, 4, voxels, depth);
        layer(m, m.bipedRightArm, p, 40, 32, -(arm - 1), -2, -2, arm, 12, 4, voxels, depth);
        layer(m, m.bipedLeftArm, p, 48, 48, -1, -2, -2, arm, 12, 4, voxels, depth);
        layer(m, m.bipedRightLeg, p, 0, 32, -2, 0, -2, 4, 12, 4, voxels, depth);
        layer(m, m.bipedLeftLeg, p, 0, 48, -2, 0, -2, 4, 12, 4, voxels, depth);
        return m;
    }

    /** An outer layer over one part: flat (like newer versions) or built from blocks. */
    private static void layer(ModelBiped m, ModelRenderer parent, Pixels p, int u, int v, int x, int y, int z, int w, int h, int d,
        boolean voxels, float depth) {
        ModelRenderer r = new ModelRenderer(m, u, v);
        if (voxels) {
            r.cubeList.add(new Voxels(r, p, u, v, x, y, z, w, h, d, depth));
        } else {
            r.addBox(x, y, z, w, h, d, 0.25F);
        }
        parent.addChild(r);
    }

    /**
     * The blocks of one outer layer. They sit in a shell one block thick around the part's box: a cell over a face
     * takes that face's pixel; a cell over an edge or corner is filled only where every face it touches has a pixel
     * there, so closed edges join up and holes stay open. Sides touching another block or the part itself are left out.
     */
    private static final class Voxels extends ModelBox {
        private final float[] quads; // per face: 4 x (x y z), then u v, then normal x y z
        private final int faces;

        Voxels(ModelRenderer r, Pixels p, int u, int v, int x0, int y0, int z0, int w, int h, int d, float depth) {
            super(r, u, v, x0, y0, z0, w, h, d, 0.0F);
            TexturedQuad[] q = this.mcplusQuads();
            int[] size = {w, h, d};
            int[] origin = {x0, y0, z0};
            int nx = w + 2;
            int ny = h + 2;
            int nz = d + 2;
            int[] colour = new int[nx * ny * nz]; // texture pixel index + 1, 0 = empty
            for (int i = 0; i < nx; i++) {
                for (int j = 0; j < ny; j++) {
                    for (int k = 0; k < nz; k++) {
                        int[] c = {i - 1, j - 1, k - 1};
                        int pixel = -1;
                        boolean full = false;
                        for (int a = 0; a < 3; a++) {
                            int side = c[a] < 0 ? 0 : c[a] >= size[a] ? 1 : -1;
                            if (side < 0) {
                                continue;
                            }
                            // the point on that face under this cell (edge cells: the nearest pixel)
                            double[] pt = new double[3];
                            for (int b = 0; b < 3; b++) {
                                pt[b] = origin[b] + Math.max(0, Math.min(size[b] - 1, c[b])) + 0.5;
                            }
                            pt[a] = origin[a] + side * size[a];
                            int px = sample(q, a, pt, p);
                            if (px < 0) {
                                full = false;
                                pixel = -1;
                                break;
                            }
                            if (pixel < 0) {
                                pixel = px;
                            }
                            full = true;
                        }
                        if (full) {
                            colour[i + nx * (j + ny * k)] = pixel + 1;
                        }
                    }
                }
            }
            List<float[]> out = new ArrayList<float[]>();
            int[][] dirs = {{-1, 0, 0}, {1, 0, 0}, {0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}};
            for (int i = 0; i < nx; i++) {
                for (int j = 0; j < ny; j++) {
                    for (int k = 0; k < nz; k++) {
                        int col = colour[i + nx * (j + ny * k)];
                        if (col == 0) {
                            continue;
                        }
                        int[] c = {i, j, k};
                        float[] lo = new float[3];
                        float[] hi = new float[3];
                        int[] n = {nx, ny, nz};
                        for (int a = 0; a < 3; a++) {
                            lo[a] = c[a] == 0 ? origin[a] - depth : origin[a] + c[a] - 1;
                            hi[a] = c[a] == 0 ? origin[a] : c[a] == n[a] - 1 ? origin[a] + size[a] + depth : origin[a] + c[a];
                        }
                        float pu = ((col - 1) % p.w + 0.5F) / p.w;
                        float pv = ((col - 1) / p.w + 0.5F) / p.h;
                        for (int[] dir : dirs) {
                            int ni = i + dir[0];
                            int nj = j + dir[1];
                            int nk = k + dir[2];
                            boolean inside = ni >= 0 && nj >= 0 && nk >= 0 && ni < nx && nj < ny && nk < nz;
                            if (inside && colour[ni + nx * (nj + ny * nk)] != 0) {
                                continue;
                            }
                            if (inside && ni > 0 && nj > 0 && nk > 0 && ni < nx - 1 && nj < ny - 1 && nk < nz - 1) {
                                continue; // against the part itself
                            }
                            out.add(face(lo, hi, dir, pu, pv));
                        }
                    }
                }
            }
            this.faces = out.size();
            this.quads = new float[this.faces * 17];
            for (int f = 0; f < this.faces; f++) {
                System.arraycopy(out.get(f), 0, this.quads, f * 17, 17);
            }
        }

        private static float[] face(float[] lo, float[] hi, int[] dir, float u, float v) {
            float[] f = new float[17];
            int a = dir[0] != 0 ? 0 : dir[1] != 0 ? 1 : 2;
            int b = (a + 1) % 3;
            int c = (a + 2) % 3;
            float at = dir[a] > 0 ? hi[a] : lo[a];
            float[][] corners = {{lo[b], lo[c]}, {hi[b], lo[c]}, {hi[b], hi[c]}, {lo[b], hi[c]}};
            boolean flip = dir[a] < 0; // keep the winding facing outwards
            for (int i = 0; i < 4; i++) {
                float[] cc = corners[flip ? 3 - i : i];
                float[] pt = new float[3];
                pt[a] = at;
                pt[b] = cc[0];
                pt[c] = cc[1];
                System.arraycopy(pt, 0, f, i * 3, 3);
            }
            f[12] = u;
            f[13] = v;
            f[14] = dir[0];
            f[15] = dir[1];
            f[16] = dir[2];
            return f;
        }

        /** The texture pixel (index) on the face across axis a at point pt, or -1 if it is see-through. */
        private static int sample(TexturedQuad[] q, int a, double[] pt, Pixels p) {
            for (TexturedQuad quad : q) {
                PositionTextureVertex[] vs = quad.vertexPositions;
                double plane = coord(vs[0], a);
                if (Math.abs(coord(vs[1], a) - plane) > 1e-4 || Math.abs(coord(vs[2], a) - plane) > 1e-4
                    || Math.abs(pt[a] - plane) > 1e-4) {
                    continue;
                }
                double s = param(vs[0], vs[1], pt);
                double t = param(vs[0], vs[3], pt);
                double tu = vs[0].texturePositionX + s * (vs[1].texturePositionX - vs[0].texturePositionX)
                    + t * (vs[3].texturePositionX - vs[0].texturePositionX);
                double tv = vs[0].texturePositionY + s * (vs[1].texturePositionY - vs[0].texturePositionY)
                    + t * (vs[3].texturePositionY - vs[0].texturePositionY);
                int x = (int) Math.floor(tu * p.w);
                int y = (int) Math.floor(tv * p.h);
                return p.alpha(x, y) >= 26 ? x + y * p.w : -1;
            }
            return -1;
        }

        private static double coord(PositionTextureVertex v, int a) {
            return a == 0 ? v.vector3D.xCoord : a == 1 ? v.vector3D.yCoord : v.vector3D.zCoord;
        }

        private static double param(PositionTextureVertex o, PositionTextureVertex e, double[] pt) {
            double ex = e.vector3D.xCoord - o.vector3D.xCoord;
            double ey = e.vector3D.yCoord - o.vector3D.yCoord;
            double ez = e.vector3D.zCoord - o.vector3D.zCoord;
            double len = ex * ex + ey * ey + ez * ez;
            if (len < 1e-9) {
                return 0.0;
            }
            return ((pt[0] - o.vector3D.xCoord) * ex + (pt[1] - o.vector3D.yCoord) * ey + (pt[2] - o.vector3D.zCoord) * ez) / len;
        }

        @Override
        public void render(Tessellator t, float scale) {
            t.startDrawingQuads();
            for (int f = 0; f < this.faces; f++) {
                int o = f * 17;
                t.setNormal(this.quads[o + 14], this.quads[o + 15], this.quads[o + 16]);
                for (int i = 0; i < 4; i++) {
                    t.addVertexWithUV(this.quads[o + i * 3] * scale, this.quads[o + i * 3 + 1] * scale, this.quads[o + i * 3 + 2] * scale,
                        this.quads[o + 12], this.quads[o + 13]);
                }
            }
            t.draw();
        }
    }
}
