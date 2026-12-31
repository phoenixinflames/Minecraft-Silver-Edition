package net.minecraft.src;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.Arrays;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;

/**
 * mcplus: Silver Shaders' Global Illumination (bounced() in world.fsh, with Ray Traced Lights): what lamps and the sun
 * light throws some of that light back in its own colour. One colour is kept for every open block of the 128 by 64 by 128
 * round the camera. Those next to something look out from there in some directions a round, each round in others, and
 * keep the mean of what the faces they meet throw back: of the lamps and the sun straight on them (which lamps
 * they see McplusCastLight knows already, the sun gets one ray a block), and of what they themselves got the round before,
 * so light goes on from wall to wall. On a thread of its own, until enough rounds have passed or something changes.
 * All numbers are of light itself, not of screen colours (those are its square root).
 */
final class McplusBounce {
    /** The unit of silverBounce (Silver Shaders has no pictures of what shines). */
    static final int UNIT = 3;
    /** Blocks each way (east and south, up), and that with the border. */
    private static final int N = 128, H = 64, P = N + 2, Q = H + 2;
    /** Rays a block and round, and so many rounds are averaged at most. */
    private static final int RAYS = 24, ROUNDS = 43; // (then each has looked in all of WAYS)
    /** For every block of McplusCastLight's 128: 0 open, 1 open and thins sunlight (leaves), 2 more: the sky's light gets there; else what colour it throws back (5, 6 and 5 bits). */
    private static final short[] colour = new short[128 * 128 * 128];
    static volatile boolean on;
    /** Night Window Rays: is it dark enough for them. */
    static volatile boolean windows;
    private static int tex;
    private static boolean fresh;

    private McplusBounce() {}

    // ---- the blocks

    /** The mean colour of a block's picture, by id and data (0: not known yet). */
    private static final int[] means = new int[65536];
    private static byte[] red;
    private static int atlasW, atlasH;

    /** The block pictures changed. */
    static void forget() {
        red = null;
        Arrays.fill(means, 0);
    }

    private static int mean(int id, int meta) {
        int k = (id << 4 | meta) & 65535;
        if (means[k] == 0) {
            Block b = Block.blocksList[id];
            float[] top = mean(b, 1, meta), side = mean(b, 2, meta);
            float share = id == Block.grass.blockID || id == Block.snow.blockID || id == Block.mycelium.blockID ? 1.0F : 0.4F;
            int tint = b.getRenderColor(meta);
            int out = 0;
            for (int i = 0; i < 3; i++) {
                float v = (top[i] * share + side[i] * (1.0F - share)) * ((id == Block.grass.blockID || b.blockMaterial == Material.leaves ? tint >> 16 - i * 8 & 255 : 255) / 255.0F);
                out = out << (i == 1 ? 6 : 5) | Math.round(Math.min(0.85F, v * v) * (i == 1 ? 63 : 31));
            }
            means[k] = Math.max(out, 4) | 1 << 16;
        }
        return means[k];
    }

    private static float[] mean(Block b, int side, int meta) {
        float[] out = {0.5F, 0.5F, 0.5F};
        Icon c;
        try {
            c = b.getIcon(side, meta);
        } catch (RuntimeException e) {
            return out; // (data that block can't have)
        }
        if (c == null) {
            return out;
        }
        float n = 0.0F;
        float[] sum = new float[3];
        for (int i = 0; i < 64; i++) {
            int x = (int) (c.getInterpolatedU((i & 7) * 2 + 1) * atlasW), y = (int) (c.getInterpolatedV((i >> 3) * 2 + 1) * atlasH), o = (y * atlasW + x) * 4;
            if (o < 0 || o + 3 >= red.length || (red[o + 3] & 255) < 26) {
                continue;
            }
            for (int k = 0; k < 3; k++) {
                sum[k] += (red[o + k] & 255) / 255.0F;
            }
            n++;
        }
        for (int k = 0; k < 3 && n > 0.0F; k++) {
            out[k] = sum[k] / n;
        }
        return out;
    }

    private static void pictures() {
        TextureMap map = (TextureMap) Minecraft.getMinecraft().getTextureManager().getTexture(TextureMap.locationBlocksTexture);
        int unit = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        int was = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, map.getGlTextureId());
        atlasW = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
        atlasH = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
        ByteBuffer b = BufferUtils.createByteBuffer(atlasW * atlasH * 4);
        GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, b);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, was);
        GL13.glActiveTexture(unit);
        red = new byte[atlasW * atlasH * 4];
        b.get(red);
    }

    /** The sky's light of every block of those 128. */
    private static final byte[] outside = new byte[128 * 128 * 128];

    /** A shut door or trapdoor: some light gets past. */
    private static boolean shut(ExtendedBlockStorage e, int id, int x, int y, int z) {
        if (id == 0 || !(Block.blocksList[id] instanceof BlockDoor || Block.blocksList[id] instanceof BlockTrapDoor)) {
            return false;
        }
        int m = e.getExtBlockMetadata(x, y, z);
        if (Block.blocksList[id] instanceof BlockDoor && (m & 8) != 0) {
            m = y > 0 ? e.getExtBlockMetadata(x, y - 1, z) : 0; // (the lower half knows)
        }
        return (m & 4) == 0;
    }

    /** A section was read by McplusCastLight (null: nothing in it). */
    static void section(ExtendedBlockStorage e, int sx, int sy, int sz) {
        if (red == null) {
            pictures();
        }
        boolean differs = false;
        NibbleArray sky = e == null ? null : e.getSkylightArray();
        for (int i = 0; i < 4096; i++) {
            int x = i & 15, y = i >> 8, z = i >> 4 & 15, id = e == null ? 0 : e.getExtBlockID(x, y, z), v;
            int stops = id == 0 || Block.blocksList[id] == null ? 0 : Block.lightOpacity[id];
            if (stops >= 15) {
                v = mean(id, e.getExtBlockMetadata(x, y, z));
            } else {
                v = (stops > 0 && !Block.blocksList[id].blockMaterial.isLiquid() || shut(e, id, x, y, z) ? 1 : 0) | (e == null || sky == null || sky.get(x, y, z) > 0 ? 2 : 0);
            }
            int at = ((sz & 7) << 4 | z) << 14 | ((sy & 7) << 4 | y) << 7 | (sx & 7) << 4 | x;
            differs |= colour[at] != (short) v;
            colour[at] = (short) v;
            outside[at] = (byte) (e == null ? 15 : sky == null ? 0 : sky.get(x, y, z));
        }
        changed |= differs;
    }

    // ---- once a frame

    /** Something it is worked out from is new. */
    static volatile boolean changed;
    private static volatile boolean working, ready;
    private static final int PARTS = 16;
    private static int part; // of the picture, still to send, one a frame
    private static IntBuffer out, sending;
    private static boolean windowsStale = true;
    private static int cx = Integer.MIN_VALUE, cy, cz;
    private static final float[] sunNow = new float[6];
    private static float lampsNow;
    private static World world;
    static double windowMs;
    static double ms; // of the last round, for the self-test
    static int rounds;

    /** bounces: Global Illumination is on, not only Night Window Rays. sun: the way to it, then how strong its light is. False: nothing is there yet. */
    static void update(World w, double x, double y, double z, float[] sun, float lamps, boolean bounces) {
        if (tex == 0) {
            GL13.glActiveTexture(GL13.GL_TEXTURE0 + UNIT);
            tex = volume();
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            out = BufferUtils.createIntBuffer(N * H * N);
            sending = BufferUtils.createIntBuffer(N * H * N);
            windowsStale = true;
            fresh = true;
        }
        if (w != world) {
            world = w;
            fresh = changed = true;
        }
        if (ready && part == 0) {
            ready = false;
            IntBuffer b = out;
            out = sending;
            sending = b;
            part = PARTS;
        }
        if (part > 0) {
            part--;
            GL13.glActiveTexture(GL13.GL_TEXTURE0 + UNIT);
            GL11.glPushClientAttrib(GL11.GL_CLIENT_PIXEL_STORE_BIT);
            GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 4);
            GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
            send(tex, sending);
            GL11.glPopClientAttrib();
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
        }
        int nx = MathHelper.floor_double(x / 8.0 + 0.5) * 8, ny = MathHelper.floor_double(y / 8.0 + 0.5) * 8, nz = MathHelper.floor_double(z / 8.0 + 0.5) * 8;
        boolean moved = Math.abs(x - cx) > 6.0 || Math.abs(y - cy) > 6.0 || Math.abs(z - cz) > 6.0; // (not back and forth at an edge)
        float turned = 0.0F;
        for (int i = 0; i < 6; i++) {
            turned = Math.max(turned, Math.abs(sun[i] - sunNow[i]) * (i < 3 && sun[3] + sun[4] + sun[5] == 0.0F ? 0.0F : 1.0F));
        }
        if (working || ready || since > 3 && System.nanoTime() < next || !(moved || changed || turned > 0.03F || lamps != lampsNow || !settled || windows && windowsStale)) {
            return;
        }
        final boolean blocks = changed || lamps != lampsNow || fresh, walked = moved;
        final boolean all = moved || changed || turned > 0.03F || lamps != lampsNow, empty = fresh;
        fresh = changed = false;
        if (all) {
            System.arraycopy(sun, 0, sunNow, 0, 6);
            lampsNow = lamps;
        }
        windowsStale |= moved || blocks;
        final boolean rays = windows && windowsStale;
        windowsStale &= !rays;
        final int ox = cx, oy = cy, oz = cz;
        if (moved) {
            cx = nx;
            cy = ny;
            cz = nz;
        }
        final int tx = cx, ty = cy, tz = cz;
        final float[] s = sunNow.clone();
        working = true;
        Thread t = new Thread("Bounced light") {
            @Override
            public void run() {
                try {
                    long t0 = System.nanoTime();
                    if (empty) {
                        Arrays.fill(light, 0.0F);
                        Arrays.fill(count, (byte) 0);
                    } else if (tx != ox || ty != oy || tz != oz) {
                        shift(tx - ox, ty - oy, tz - oz);
                    }
                    if (all && bounces) {
                        gather(tx - N / 2, ty - H / 2, tz - N / 2, s, lamps, blocks ? 5 : 30);
                    }
                    since = !all ? since + 1 : blocks ? 0 : Math.min(since, walked ? ROUNDS / 2 : ROUNDS - 8); // (the sun turns all day)
                    if (bounces) {
                        look(tx - N / 2, ty - H / 2, tz - N / 2);
                        write(tx - N / 2, ty - H / 2, tz - N / 2);
                    }
                    settled = since >= ROUNDS || !bounces;
                    if (rays) {
                        long t1 = System.nanoTime();
                        windows(tx - N / 2, ty - H / 2, tz - N / 2);
                        windowMs = (System.nanoTime() - t1) / 1.0E6;
                    }
                    ms = (System.nanoTime() - t0) / 1.0E6;
                    rounds++;
                    next = System.nanoTime() + (long) (ms * 3.0E6); // (the first rounds after a change follow at once, the rest leave the processor to the game)
                    ready = true;
                } finally {
                    working = false;
                }
            }
        };
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    // ---- on its thread

    private static volatile boolean settled = true;
    private static volatile long next;
    private static int since, round;
    /** The light that comes to each open block, a border of nothing round them, and how many rounds it is the mean of. */
    private static float[] light = new float[P * Q * P * 3];
    private static byte[] count = new byte[P * Q * P];
    /** Blocks next to something: which of ours each is (0: none), what lamps and the sun shine straight on the faces round it. */
    private static final int[] number = new int[P * Q * P];
    private static int[] places = new int[8192];
    private static byte[] faces = new byte[8192];
    private static float[] direct = new float[8192 * 18];
    static int placesN;
    private static final int WAYS = 1024;
    /** For each of the six ways out, ways to look: most straight ahead (each: the way, then how far to the next block along each axis). */
    private static final float[] LOOK = new float[6 * WAYS * 3];

    static {
        for (int f = 0; f < 6; f++) {
            for (int i = 0; i < WAYS; i++) {
                double u = (i + 0.5) * 0.7548776662466927 % 1.0, v = (i + 0.5) * 0.5698402909980532 % 1.0, r = Math.sqrt(u), up = Math.sqrt(1.0 - u);
                double[] d = new double[3];
                d[f / 2] = f % 2 == 0 ? up : -up;
                d[(f / 2 + 1) % 3] = r * Math.cos(v * Math.PI * 2.0);
                d[(f / 2 + 2) % 3] = r * Math.sin(v * Math.PI * 2.0);
                for (int k = 0; k < 3; k++) {
                    LOOK[(f * WAYS + i) * 3 + k] = (float) (Math.abs(d[k]) < 1.0E-5 ? 1.0E-5 : d[k]);
                }
            }
        }
    }

    private static int at(int x, int y, int z) {
        return colour[(z & 127) << 14 | (y & 127) << 7 | x & 127] & 0xFFFF;
    }

    private static void shift(int dx, int dy, int dz) {
        float[] to = new float[light.length];
        byte[] n = new byte[count.length];
        for (int z = 1; z <= N; z++) {
            for (int y = 1; y <= H; y++) {
                for (int x = 1; x <= N; x++) {
                    int fx = x + dx, fy = y + dy, fz = z + dz;
                    if (Math.min(fx, Math.min(fy, fz)) >= 1 && Math.max(fx, fz) <= N && fy <= H) {
                        int a = (fz * Q + fy) * P + fx, b = (z * Q + y) * P + x;
                        System.arraycopy(light, a * 3, to, b * 3, 3);
                        n[b] = count[a];
                    }
                }
            }
        }
        light = to;
        count = n;
    }

    /** Which blocks are next to something, and what shines straight on the faces round them. */
    private static void gather(int x0, int y0, int z0, float[] sun, float lamps, int trust) {
        float[] sees = new float[McplusCastLight.PER_CELL * 7];
        boolean shines = sun[3] + sun[4] + sun[5] > 0.0F;
        placesN = 0;
        for (int z = 1; z <= N; z++) {
            for (int y = 1; y <= H; y++) {
                for (int x = 1; x <= N; x++) {
                    int i = (z * Q + y) * P + x, bx = x0 + x - 1, by = y0 + y - 1, bz = z0 + z - 1, here = at(bx, by, bz), round = 0;
                    number[i] = 0;
                    for (int f = 0; here < 4 && f < 6; f++) {
                        int d = f % 2 == 0 ? 1 : -1;
                        round |= at(bx + (f < 2 ? d : 0), by + (f / 2 == 1 ? d : 0), bz + (f > 3 ? d : 0)) < 4 ? 0 : 1 << f;
                    }
                    if (round == 0) {
                        count[i] = 0;
                        continue;
                    }
                    if (++placesN == places.length) {
                        places = Arrays.copyOf(places, placesN * 2);
                        faces = Arrays.copyOf(faces, placesN * 2);
                        direct = Arrays.copyOf(direct, placesN * 36);
                    }
                    int p = placesN, n = McplusCastLight.seen(bx, by, bz, sees);
                    number[i] = p;
                    places[p] = i;
                    faces[p] = (byte) round;
                    count[i] = (byte) Math.min(count[i], trust); // (what it knew counts for less now)
                    float lit = -1.0F;
                    for (int f = 0; f < 6; f++) {
                        int o = p * 18 + f * 3, d = f % 2 == 0 ? 1 : -1, dx = f < 2 ? d : 0, dy = f / 2 == 1 ? d : 0, dz = f > 3 ? d : 0;
                        float r = 0.0F, g = 0.0F, b = 0.0F;
                        if ((round >> f & 1) != 0) {
                            float facing = -(dx * sun[0] + dy * sun[1] + dz * sun[2]);
                            if (shines && facing > 0.0F && (here & 2) != 0) {
                                lit = lit < 0.0F ? sunny(bx, by, bz, sun) : lit;
                                r = sun[3] * lit * facing;
                                g = sun[4] * lit * facing;
                                b = sun[5] * lit * facing;
                            }
                            for (int k = 0; k < n; k++) {
                                float toward = -(dx * sees[k * 7] + dy * sees[k * 7 + 1] + dz * sees[k * 7 + 2]) * lamps;
                                if (toward > 0.0F) {
                                    r += sees[k * 7 + 3] * toward;
                                    g += sees[k * 7 + 4] * toward;
                                    b += sees[k * 7 + 5] * toward;
                                }
                            }
                        }
                        direct[o] = r;
                        direct[o + 1] = g;
                        direct[o + 2] = b;
                    }
                }
            }
        }
    }

    /** One round: each block next to something looks out from its faces in turn. */
    private static void look(int x0, int y0, int z0) {
        round++;
        float[] now = light; // (what others got this round counts already: it goes on faster)
        for (int p = 1; p <= placesN; p++) {
            int i = places[p], x = i % P, y = i / P % Q, z = i / (P * Q), round0 = faces[p], hash = i * 0x9E3779B1 >>> 8;
            float r = 0.0F, g = 0.0F, b = 0.0F;
            int f = hash % 6;
            for (int k = 0; k < RAYS; k++) {
                do {
                    f = f == 5 ? 0 : f + 1;
                } while ((round0 >> f & 1) == 0);
                // away from that face
                int l = ((f ^ 1) * WAYS + (hash + (round * RAYS + k) * 401 & WAYS - 1)) * 3;
                float dx = LOOK[l], dy = LOOK[l + 1], dz = LOOK[l + 2];
                int wx = dx < 0.0F ? -1 : 1, wy = dy < 0.0F ? -1 : 1, wz = dz < 0.0F ? -1 : 1, cx = x, cy = y, cz = z, c = 0, side = 0;
                float ix = wx / dx, iy = wy / dy, iz = wz / dz, nx = ix * 0.5F, ny = iy * 0.5F, nz = iz * 0.5F;
                while (true) {
                    int px = cx, py = cy, pz = cz;
                    if (nx < ny && nx < nz) {
                        cx += wx;
                        nx += ix;
                        side = wx > 0 ? 0 : 1;
                    } else if (ny < nz) {
                        cy += wy;
                        ny += iy;
                        side = wy > 0 ? 2 : 3;
                    } else {
                        cz += wz;
                        nz += iz;
                        side = wz > 0 ? 4 : 5;
                    }
                    if (cx < 1 || cy < 1 || cz < 1 || cx > N || cy > H || cz > N) {
                        break; // out into the open: the sky's own light is the game's
                    }
                    c = at(x0 + cx - 1, y0 + cy - 1, z0 + cz - 1);
                    if (c >= 4) {
                        int from = (pz * Q + py) * P + px, q = number[from] * 18 + side * 3;
                        if (number[from] != 0) {
                            from *= 3;
                            r += (c >> 11) / 31.0F * (direct[q] + now[from]);
                            g += (c >> 5 & 63) / 63.0F * (direct[q + 1] + now[from + 1]);
                            b += (c & 31) / 31.0F * (direct[q + 2] + now[from + 2]);
                        }
                        break;
                    }
                }
            }
            int n = Math.min(count[i] + 1, ROUNDS), o = i * 3;
            count[i] = (byte) n;
            now[o] += (r / RAYS - now[o]) / n;
            now[o + 1] += (g / RAYS - now[o + 1]) / n;
            now[o + 2] += (b / RAYS - now[o + 2]) / n;
        }
    }

    /** How much of the sun a block sees: one ray, as far as the blocks here are known. */
    private static float sunny(int x, int y, int z, float[] sun) {
        float dx = sun[0], dy = sun[1], dz = sun[2], left = 1.0F;
        int wx = dx < 0.0F ? -1 : 1, wy = dy < 0.0F ? -1 : 1, wz = dz < 0.0F ? -1 : 1, sx = x, sy = y, sz = z;
        float ix = 1.0F / Math.max(1.0E-6F, Math.abs(dx)), iy = 1.0F / Math.max(1.0E-6F, Math.abs(dy)), iz = 1.0F / Math.max(1.0E-6F, Math.abs(dz)), nx = ix * 0.5F, ny = iy * 0.5F, nz = iz * 0.5F;
        for (int i = 0; i < 96; i++) {
            if (nx < ny && nx < nz) {
                x += wx;
                nx += ix;
            } else if (ny < nz) {
                y += wy;
                ny += iy;
            } else {
                z += wz;
                nz += iz;
            }
            if (y > 255 || Math.abs(x - cx) > 56 || Math.abs(y - cy) > 56 || Math.abs(z - cz) > 56) {
                return left;
            }
            int c = at(x, y, z);
            if (c >= 4) {
                return 0.0F;
            }
            left *= (c & 1) != 0 ? 0.5F : 1.0F;
        }
        return left;
    }

    /** The picture: each block evened out with those beside it; open ones further from any wall get what is next to them (mobs stand there). */
    private static void write(int x0, int y0, int z0) {
        IntBuffer to = out;
        int[] beside = {0, 1, -1, P, -P, P * Q, -P * Q};
        for (int z = 1; z <= N; z++) {
            for (int y = 1; y <= H; y++) {
                int row = ((z0 + z - 1 & N - 1) * H + (y0 + y - 1 & H - 1)) * N;
                for (int x = 1; x <= N; x++) {
                    int i = (z * Q + y) * P + x;
                    float r = 0.0F, g = 0.0F, b = 0.0F, n = 0.0F;
                    if (at(x0 + x - 1, y0 + y - 1, z0 + z - 1) < 4) {
                        for (int k = 0; k < 7; k++) {
                            int j = i + beside[k], o = j * 3;
                            if (number[j] != 0) {
                                float w = k == 0 ? 2.0F : 1.0F;
                                r += light[o] * w;
                                g += light[o + 1] * w;
                                b += light[o + 2] * w;
                                n += w;
                            }
                        }
                    }
                    to.put(row + (x0 + x - 1 & N - 1), n == 0.0F ? 0 : 3 << 30 | bits(b / n) << 20 | bits(g / n) << 10 | bits(r / n));
                }
            }
        }
    }

    /** How many of UP ways up from a lamp must meet something for it to be in a room. */
    private static final int UP = 24;

    /** A lamp's room: 1 with a roof over it, 0 under the open sky, by a street or on the outside of a wall. */
    private static float roofed(float lx, float ly, float lz) {
        int hit = 0, sky = 0, bx = MathHelper.floor_float(lx), by = MathHelper.floor_float(ly), bz = MathHelper.floor_float(lz);
        for (int i = 0; i < 7; i++) { // (the lamp itself may be a whole block)
            int d = i % 2 == 0 ? 1 : -1;
            sky = Math.max(sky, outside[(bz + (i > 3 && i < 6 ? d : 0) & 127) << 14 | (by + (i > 1 && i < 4 ? d : 0) & 127) << 7 | bx + (i < 2 ? d : 0) & 127]);
        }
        if (sky >= 14) {
            return 0.0F; // on the outside of a wall, under the eaves
        }
        for (int i = 0; i < UP; i++) {
            int l = (2 * WAYS + i * (WAYS / UP)) * 3;
            hit += through(lx, ly, lz, LOOK[l], LOOK[l + 1], LOOK[l + 2], 24.0F, 0.6F) == 0.0F ? 1 : 0;
        }
        float t = Math.max(0.0F, Math.min(1.0F, (hit / (float) UP - 0.7F) / 0.25F));
        return t * t * (3.0F - 2.0F * t) * Math.min(1.0F, (14 - sky) / 3.0F);
    }

    /** How much light goes so far this way (blocks closer than free to where it starts don't count). */
    private static float through(float x, float y, float z, float dx, float dy, float dz, float far, float free) {
        dx = Math.abs(dx) < 1.0E-5F ? 1.0E-5F : dx;
        dy = Math.abs(dy) < 1.0E-5F ? 1.0E-5F : dy;
        dz = Math.abs(dz) < 1.0E-5F ? 1.0E-5F : dz;
        int bx = MathHelper.floor_float(x), by = MathHelper.floor_float(y), bz = MathHelper.floor_float(z), wx = dx < 0.0F ? -1 : 1, wy = dy < 0.0F ? -1 : 1, wz = dz < 0.0F ? -1 : 1;
        float ix = wx / dx, iy = wy / dy, iz = wz / dz, nx = (wx > 0 ? bx + 1 - x : x - bx) * ix, ny = (wy > 0 ? by + 1 - y : y - by) * iy, nz = (wz > 0 ? bz + 1 - z : z - bz) * iz, left = 1.0F;
        while (true) {
            float t = Math.min(nx, Math.min(ny, nz));
            if (t >= far) {
                return left;
            }
            if (t == nx) {
                bx += wx;
                nx += ix;
            } else if (t == ny) {
                by += wy;
                ny += iy;
            } else {
                bz += wz;
                nz += iz;
            }
            int c = t < free ? 0 : at(bx, by, bz);
            if (c >= 4) {
                return 0.0F;
            }
            left *= (c & 1) != 0 ? 0.25F : 1.0F;
        }
    }

    /** Night Window Rays: an opening out of a lit room: its middle, which way out, half its width and height, colour, how far. */
    static final class Opening {
        double x, y, z;
        int side;
        float wide, high, r, g, b, far;
    }

    /** The largest window each way, in blocks. */
    private static final int WINDOW = 5;
    static volatile java.util.List<Opening> openings = new java.util.ArrayList<Opening>();
    /** The four sides, then up; and for each what is width and height there. */
    private static final int[][] OUT = {{1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, 1, 0}}, WIDE = {{0, 0, 1}, {0, 0, 1}, {1, 0, 0}, {1, 0, 0}, {1, 0, 0}}, HIGH = {{0, 1, 0}, {0, 1, 0}, {0, 1, 0}, {0, 1, 0}, {0, 0, 1}};

    private static int sky(int x, int y, int z) {
        return outside[(z & 127) << 14 | (y & 127) << 7 | x & 127];
    }

    /** How many open blocks there are this way before a solid one; WINDOW: too many. */
    private static int run(int x, int y, int z, int[] way, int sign) {
        int n = 0;
        while (n < WINDOW && at(x + way[0] * sign * (n + 1), y + way[1] * sign * (n + 1), z + way[2] * sign * (n + 1)) < 4) {
            n++;
        }
        return n;
    }

    private static boolean framed(int x, int y, int z, int side) {
        return at(x, y, z) < 4 && run(x, y, z, WIDE[side], 1) + run(x, y, z, WIDE[side], -1) < WINDOW && run(x, y, z, HIGH[side], 1) + run(x, y, z, HIGH[side], -1) < WINDOW;
    }

    private static void windows(int x0, int y0, int z0) {
        float[] rooms = new float[McplusCastLight.MOST_LAMPS];
        Arrays.fill(rooms, -1.0F);
        int[] which = new int[McplusCastLight.PER_CELL];
        java.util.Set<Integer> had = new java.util.HashSet<Integer>();
        java.util.List<Opening> found = new java.util.ArrayList<Opening>();
        for (int z = z0; z < z0 + N; z++) {
            for (int y = y0; y < y0 + H; y++) {
                for (int x = x0; x < x0 + N; x++) {
                    if (at(x, y, z) >= 4) {
                        continue;
                    }
                    for (int side = 0; side < 5; side++) {
                        int[] o = OUT[side];
                        int ox = x + o[0], oy = y + o[1], oz = z + o[2];
                        if (at(ox, oy, oz) >= 4 || sky(ox, oy, oz) < 9 || side < 4 && sky(ox, oy, oz) <= sky(x - o[0], y, z - o[2]) || at(x - o[0], y - o[1], z - o[2]) >= 4) {
                            continue;
                        }
                        java.nio.FloatBuffer list = McplusCastLight.lampsAt(x, y, z, which);
                        if (list == null || had.contains(((x - x0) * N + y - y0) * N * 5 + (z - z0) * 5 + side) || !framed(x, y, z, side) || framed(ox, oy, oz, side)) {
                            continue; // (of a thick wall only its outside)
                        }
                        int[] u = WIDE[side], v = HIGH[side];
                        int u0 = -run(x, y, z, u, -1), u1 = run(x, y, z, u, 1), v0 = -run(x, y, z, v, -1), v1 = run(x, y, z, v, 1);
                        for (int i = u0; i <= u1; i++) {
                            for (int j = v0; j <= v1; j++) {
                                had.add(((x + u[0] * i + v[0] * j - x0) * N + y + u[1] * i + v[1] * j - y0) * N * 5 + (z + u[2] * i + v[2] * j - z0) * 5 + side);
                            }
                        }
                        Opening w = new Opening();
                        w.side = side;
                        w.wide = (u1 - u0 + 1) * 0.5F;
                        w.high = (v1 - v0 + 1) * 0.5F;
                        float mu = (u0 + u1) * 0.5F, mv = (v0 + v1) * 0.5F;
                        w.x = x + 0.5 + u[0] * mu + v[0] * mv + o[0] * 0.5;
                        w.y = y + 0.5 + u[1] * mu + v[1] * mv + o[1] * 0.5;
                        w.z = z + 0.5 + u[2] * mu + v[2] * mv + o[2] * 0.5;
                        light(w, list, which, rooms);
                        if (w.r + w.g + w.b > 0.01F) {
                            found.add(w);
                        }
                    }
                }
            }
        }
        openings = found;
    }

    /** What the lamps of the room behind an opening send through it. */
    private static void light(Opening w, java.nio.FloatBuffer list, int[] which, float[] rooms) {
        int[] o = OUT[w.side];
        float cx = (float) (w.x - o[0] * 0.5), cy = (float) (w.y - o[1] * 0.5), cz = (float) (w.z - o[2] * 0.5);
        for (int k = 0; k < which.length && which[k] != 0; k++) {
            int n = which[k] * 8;
            float dx = McplusCastLight.near128(list.get(n) - cx), dy = McplusCastLight.near128(list.get(n + 1) - cy), dz = McplusCastLight.near128(list.get(n + 2) - cz);
            float d = (float) Math.sqrt(dx * dx + dy * dy + dz * dz), l = Math.min(15.0F, list.get(n + 3) - d * 0.75F) / 15.0F;
            if (l <= 0.0F || dx * o[0] + dy * o[1] + dz * o[2] > -0.4F) {
                continue; // (outside, or in the opening itself)
            }
            if (rooms[which[k]] < 0.0F) {
                rooms[which[k]] = roofed(cx + dx, cy + dy, cz + dz);
            }
            float p = rooms[which[k]] == 0.0F ? 0.0F : l * l * rooms[which[k]] * through(cx + dx, cy + dy, cz + dz, -dx / d, -dy / d, -dz / d, d, 0.6F);
            w.r += list.get(n + 4) * list.get(n + 4) * p;
            w.g += list.get(n + 5) * list.get(n + 5) * p;
            w.b += list.get(n + 6) * list.get(n + 6) * p;
        }
        for (w.far = 1.0F; w.far < 10.0F && at(MathHelper.floor_double(w.x + o[0] * (w.far - 0.5F)), MathHelper.floor_double(w.y + o[1] * (w.far - 0.5F)), MathHelper.floor_double(w.z + o[2] * (w.far - 0.5F))) < 4; w.far++) {}
    }

    /** How much the camera is in a room: 0 outside. */
    static float indoors(double x, double y, double z) {
        int hit = 0;
        for (int i = 0; i < UP; i++) {
            int l = (2 * WAYS + i * (WAYS / UP)) * 3;
            hit += through((float) mod128(x), (float) mod128(y), (float) mod128(z), LOOK[l], LOOK[l + 1], LOOK[l + 2], 24.0F, 0.0F) == 0.0F ? 1 : 0;
        }
        return Math.max(0.0F, Math.min(1.0F, (hit / (float) UP - 0.6F) / 0.2F));
    }

    private static double mod128(double v) {
        return v - Math.floor(v / 128.0) * 128.0;
    }

    private static int volume() {
        int t = GL11.glGenTextures();
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, t);
        GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL12.glTexImage3D(GL12.GL_TEXTURE_3D, 0, GL11.GL_RGB10_A2, N, H, N, 0, GL11.GL_RGBA, GL12.GL_UNSIGNED_INT_2_10_10_10_REV, (ByteBuffer) null);
        return t;
    }

    private static void send(int to, IntBuffer from) {
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, to);
        from.limit((part + 1) * N * H * (N / PARTS)).position(part * N * H * (N / PARTS));
        GL12.glTexSubImage3D(GL12.GL_TEXTURE_3D, 0, 0, 0, part * (N / PARTS), N, H, N / PARTS, GL11.GL_RGBA, GL12.GL_UNSIGNED_INT_2_10_10_10_REV, from);
        from.clear();
    }

    private static int bits(float v) {
        return v <= 0.0F ? 0 : (int) (Math.sqrt(Math.min(v, 1.0F)) * 1023.0F + 0.5F);
    }

    static void bind() {
        GL13.glActiveTexture(GL13.GL_TEXTURE0 + UNIT);
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, tex);
    }

    static void free() {
        if (tex != 0) {
            GL11.glDeleteTextures(tex);
        }
        tex = part = 0;
        ready = false;
        openings = new java.util.ArrayList<Opening>();
        world = null;
    }
}
