package net.minecraft.src;

import java.util.Random;

/**
 * mcplus: Beta 1.7.3's noise, so a Beta world from a seed looks like it did in Beta. Perlin (terrain, beaches,
 * trees) and simplex (temperature and rainfall) octaves, written after Moderner Beta's faithful versions
 * (MIT licence, Copyright (c) 2024-2025 BlueStaggo, 2021 B3spectacled; see licenses/moderner-beta.txt).
 * Unlike 1.6.4's noise these don't wrap far coordinates, as in Beta.
 */
final class McplusBetaNoise {
    private McplusBetaNoise() {}

    private static int floor(double v) {
        int i = (int) v;
        return v < i ? i - 1 : i;
    }

    private static double fade(double t) {
        return t * t * t * (t * (t * 6.0 - 15.0) + 10.0);
    }

    private static double lerp(double t, double a, double b) {
        return a + t * (b - a);
    }

    private static double grad(int hash, double x, double y, double z) {
        int h = hash & 15;
        double u = h < 8 ? x : y;
        double v = h < 4 ? y : (h == 12 || h == 14 ? x : z);
        return ((h & 1) == 0 ? u : -u) + ((h & 2) == 0 ? v : -v);
    }

    /** One improved-Perlin layer with a random offset, like Beta's NoiseGeneratorPerlin. */
    static final class Perlin {
        private final int[] p = new int[512];
        final double ox;
        final double oy;
        final double oz;

        Perlin(Random r) {
            this.ox = r.nextDouble() * 256.0;
            this.oy = r.nextDouble() * 256.0;
            this.oz = r.nextDouble() * 256.0;
            for (int i = 0; i < 256; i++) {
                this.p[i] = i;
            }
            for (int i = 0; i < 256; i++) {
                int j = r.nextInt(256 - i) + i;
                int k = this.p[i];
                this.p[i] = this.p[j];
                this.p[j] = k;
                this.p[i + 256] = this.p[i];
            }
        }

        /** A single 3D sample (offsets added). */
        double sample(double x, double y, double z) {
            x += this.ox;
            y += this.oy;
            z += this.oz;
            int fx = floor(x);
            int fy = floor(y);
            int fz = floor(z);
            int X = fx & 255;
            int Y = fy & 255;
            int Z = fz & 255;
            x -= fx;
            y -= fy;
            z -= fz;
            double u = fade(x);
            double v = fade(y);
            double w = fade(z);
            int A = this.p[X] + Y;
            int AA = this.p[A] + Z;
            int AB = this.p[A + 1] + Z;
            int B = this.p[X + 1] + Y;
            int BA = this.p[B] + Z;
            int BB = this.p[B + 1] + Z;
            return lerp(w,
                lerp(v, lerp(u, grad(this.p[AA], x, y, z), grad(this.p[BA], x - 1, y, z)),
                    lerp(u, grad(this.p[AB], x, y - 1, z), grad(this.p[BB], x - 1, y - 1, z))),
                lerp(v, lerp(u, grad(this.p[AA + 1], x, y, z - 1), grad(this.p[BA + 1], x - 1, y, z - 1)),
                    lerp(u, grad(this.p[AB + 1], x, y - 1, z - 1), grad(this.p[BB + 1], x - 1, y - 1, z - 1))));
        }

        /** Adds a block of samples to arr (x outermost, then z, then y), each times 1/freq. */
        void add(double[] arr, double x, double y, double z, int sx, int sy, int sz, double scx, double scy, double scz, double freq) {
            double amp = 1.0 / freq;
            int n = 0;
            if (sy == 1) {
                // Beta's flat case: y is ignored
                for (int i = 0; i < sx; i++) {
                    double cx = (x + i) * scx + this.ox;
                    int fx = floor(cx);
                    int X = fx & 255;
                    cx -= fx;
                    double u = fade(cx);
                    for (int k = 0; k < sz; k++) {
                        double cz = (z + k) * scz + this.oz;
                        int fz = floor(cz);
                        int Z = fz & 255;
                        cz -= fz;
                        double w = fade(cz);
                        int A = this.p[X];
                        int AA = this.p[A] + Z;
                        int B = this.p[X + 1];
                        int BA = this.p[B] + Z;
                        double l0 = lerp(u, grad(this.p[AA], cx, 0, cz), grad(this.p[BA], cx - 1, 0, cz));
                        double l1 = lerp(u, grad(this.p[AA + 1], cx, 0, cz - 1), grad(this.p[BA + 1], cx - 1, 0, cz - 1));
                        arr[n++] += lerp(w, l0, l1) * amp;
                    }
                }
                return;
            }
            int lastY = -1;
            double l0 = 0;
            double l1 = 0;
            double l2 = 0;
            double l3 = 0;
            for (int i = 0; i < sx; i++) {
                double cx = (x + i) * scx + this.ox;
                int fx = floor(cx);
                int X = fx & 255;
                cx -= fx;
                double u = fade(cx);
                for (int k = 0; k < sz; k++) {
                    double cz = (z + k) * scz + this.oz;
                    int fz = floor(cz);
                    int Z = fz & 255;
                    cz -= fz;
                    double w = fade(cz);
                    for (int j = 0; j < sy; j++) {
                        double cy = (y + j) * scy + this.oy;
                        int fy = floor(cy);
                        int Y = fy & 255;
                        cy -= fy;
                        double v = fade(cy);
                        if (j == 0 || Y != lastY) {
                            lastY = Y;
                            int A = this.p[X] + Y;
                            int AA = this.p[A] + Z;
                            int AB = this.p[A + 1] + Z;
                            int B = this.p[X + 1] + Y;
                            int BA = this.p[B] + Z;
                            int BB = this.p[B + 1] + Z;
                            l0 = lerp(u, grad(this.p[AA], cx, cy, cz), grad(this.p[BA], cx - 1, cy, cz));
                            l1 = lerp(u, grad(this.p[AB], cx, cy - 1, cz), grad(this.p[BB], cx - 1, cy - 1, cz));
                            l2 = lerp(u, grad(this.p[AA + 1], cx, cy, cz - 1), grad(this.p[BA + 1], cx - 1, cy, cz - 1));
                            l3 = lerp(u, grad(this.p[AB + 1], cx, cy - 1, cz - 1), grad(this.p[BB + 1], cx - 1, cy - 1, cz - 1));
                        }
                        arr[n++] += lerp(w, lerp(v, l0, l1), lerp(v, l2, l3)) * amp;
                    }
                }
            }
        }
    }

    /** Beta's NoiseGeneratorOctaves. */
    static final class Octaves {
        private final Perlin[] layers;

        Octaves(Random r, int n) {
            this.layers = new Perlin[n];
            for (int i = 0; i < n; i++) {
                this.layers[i] = new Perlin(r);
            }
        }

        double[] generate(double[] arr, double x, double y, double z, int sx, int sy, int sz, double scx, double scy, double scz) {
            int len = sx * sy * sz;
            if (arr == null || arr.length < len) {
                arr = new double[len];
            } else {
                java.util.Arrays.fill(arr, 0, len, 0.0);
            }
            double f = 1.0;
            for (Perlin p : this.layers) {
                p.add(arr, x, y, z, sx, sy, sz, scx * f, scy * f, scz * f, f);
                f /= 2.0;
            }
            return arr;
        }

        /** The flat version (Beta's func_4109_a): one layer at y = 10. */
        double[] generate2D(double[] arr, int x, int z, int sx, int sz, double scx, double scz) {
            return this.generate(arr, x, 10.0, z, sx, 1, sz, scx, 1.0, scz);
        }

        /** One 2D point (Beta's func_806_a), used for the tree count. */
        double sample(double x, double z) {
            double total = 0.0;
            double f = 1.0;
            for (Perlin p : this.layers) {
                total += p.sample(x * f, z * f, 0.0) / f;
                f /= 2.0;
            }
            return total;
        }
    }

    /** One simplex layer, like Beta's NoiseGenerator2 (temperature and rainfall). */
    static final class Simplex {
        private static final int[][] GRAD = {{1, 1, 0}, {-1, 1, 0}, {1, -1, 0}, {-1, -1, 0}, {1, 0, 1}, {-1, 0, 1}, {1, 0, -1}, {-1, 0, -1},
            {0, 1, 1}, {0, -1, 1}, {0, 1, -1}, {0, -1, -1}};
        private static final double F2 = 0.5 * (Math.sqrt(3.0) - 1.0);
        private static final double G2 = (3.0 - Math.sqrt(3.0)) / 6.0;
        private final int[] p = new int[512];
        private final double ox;
        private final double oy;

        Simplex(Random r) {
            this.ox = r.nextDouble() * 256.0;
            this.oy = r.nextDouble() * 256.0;
            r.nextDouble(); // z offset, unused in 2D
            for (int i = 0; i < 256; i++) {
                this.p[i] = i;
            }
            for (int i = 0; i < 256; i++) {
                int j = r.nextInt(256 - i) + i;
                int k = this.p[i];
                this.p[i] = this.p[j];
                this.p[j] = k;
                this.p[i + 256] = this.p[i];
            }
        }

        private static int fastFloor(double v) {
            return v > 0.0 ? (int) v : (int) v - 1; // Beta's version (off by one at whole negatives)
        }

        double sample(double x, double y, double scx, double scy) {
            x = x * scx + this.ox;
            y = y * scy + this.oy;
            double s = (x + y) * F2;
            int i = fastFloor(x + s);
            int j = fastFloor(y + s);
            double t = (i + j) * G2;
            double x0 = x - (i - t);
            double y0 = y - (j - t);
            int i1 = x0 > y0 ? 1 : 0;
            int j1 = x0 > y0 ? 0 : 1;
            double x1 = x0 - i1 + G2;
            double y1 = y0 - j1 + G2;
            double x2 = x0 - 1.0 + 2.0 * G2;
            double y2 = y0 - 1.0 + 2.0 * G2;
            int ii = i & 255;
            int jj = j & 255;
            int g0 = this.p[ii + this.p[jj]] % 12;
            int g1 = this.p[ii + i1 + this.p[jj + j1]] % 12;
            int g2 = this.p[ii + 1 + this.p[jj + 1]] % 12;
            double n = 0.0;
            double t0 = 0.5 - x0 * x0 - y0 * y0;
            if (t0 >= 0.0) {
                t0 *= t0;
                n += t0 * t0 * (GRAD[g0][0] * x0 + GRAD[g0][1] * y0);
            }
            double t1 = 0.5 - x1 * x1 - y1 * y1;
            if (t1 >= 0.0) {
                t1 *= t1;
                n += t1 * t1 * (GRAD[g1][0] * x1 + GRAD[g1][1] * y1);
            }
            double t2 = 0.5 - x2 * x2 - y2 * y2;
            if (t2 >= 0.0) {
                t2 *= t2;
                n += t2 * t2 * (GRAD[g2][0] * x2 + GRAD[g2][1] * y2);
            }
            return 70.0 * n;
        }
    }

    /** Beta's NoiseGeneratorOctaves2 (2D simplex octaves). */
    static final class SimplexOctaves {
        private final Simplex[] layers;

        SimplexOctaves(Random r, int n) {
            this.layers = new Simplex[n];
            for (int i = 0; i < n; i++) {
                this.layers[i] = new Simplex(r);
            }
        }

        /** Fills arr (x outermost, then z) like Beta's func_4112_a. */
        double[] generate(double[] arr, int x, int z, int sx, int sz, double scx, double scz, double lacunarity) {
            int len = sx * sz;
            if (arr == null || arr.length < len) {
                arr = new double[len];
            } else {
                java.util.Arrays.fill(arr, 0, len, 0.0);
            }
            scx /= 1.5;
            scz /= 1.5;
            double amp = 1.0;
            double f = 1.0;
            for (Simplex s : this.layers) {
                double a = 0.55 / amp;
                int n = 0;
                for (int i = 0; i < sx; i++) {
                    for (int k = 0; k < sz; k++) {
                        arr[n++] += s.sample(x + i, z + k, scx * f, scz * f) * a;
                    }
                }
                f *= lacunarity;
                amp *= 0.5;
            }
            return arr;
        }
    }
}
