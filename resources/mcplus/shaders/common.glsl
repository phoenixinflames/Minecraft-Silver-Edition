// Settings (shown on the pack's settings page, in this order) and what several programs share.
#define SHADOWS // sun and moon shadows
#define SOFT_SHADOWS // four samples instead of one
#define PIXEL_SHADOWS // shadows on blocks follow the pixels of their pictures
//#define CLOUD_SHADOWS // the clouds overhead dim the sun
#define HIGH_CLOUDS // a thin layer of large clouds far above the others
const float cloudClear = 50.0; // [0.0 5.0 10.0 15.0 20.0 25.0 30.0 35.0 40.0 45.0 50.0 55.0 60.0 65.0 70.0 75.0 80.0 85.0 90.0 95.0 100.0]
const float highClear = 75.0; // [0.0 5.0 10.0 15.0 20.0 25.0 30.0 35.0 40.0 45.0 50.0 55.0 60.0 65.0 70.0 75.0 80.0 85.0 90.0 95.0 100.0]
#define WAVING // grass, crops and leaves move in the wind
#define WATER // the sky and the sun mirrored in water
const float waterClear = 40.0; // [0.0 5.0 10.0 15.0 20.0 25.0 30.0 35.0 40.0 45.0 50.0 55.0 60.0 65.0 70.0 75.0 80.0 85.0 90.0 95.0 100.0]
const float ambientOcclusion = 50.0; // [0.0 5.0 10.0 15.0 20.0 25.0 30.0 35.0 40.0 45.0 50.0 55.0 60.0 65.0 70.0 75.0 80.0 85.0 90.0 95.0 100.0]
const float bloom = 50.0; // [0.0 5.0 10.0 15.0 20.0 25.0 30.0 35.0 40.0 45.0 50.0 55.0 60.0 65.0 70.0 75.0 80.0 85.0 90.0 95.0 100.0]
const float godRays = 50.0; // [0.0 5.0 10.0 15.0 20.0 25.0 30.0 35.0 40.0 45.0 50.0 55.0 60.0 65.0 70.0 75.0 80.0 85.0 90.0 95.0 100.0]
const float lightFog = 50.0; // [0.0 5.0 10.0 15.0 20.0 25.0 30.0 35.0 40.0 45.0 50.0 55.0 60.0 65.0 70.0 75.0 80.0 85.0 90.0 95.0 100.0]
const float lightDust = 100.0; // [0.0 5.0 10.0 15.0 20.0 25.0 30.0 35.0 40.0 45.0 50.0 55.0 60.0 65.0 70.0 75.0 80.0 85.0 90.0 95.0 100.0]
const float mist = 50.0; // [0.0 5.0 10.0 15.0 20.0 25.0 30.0 35.0 40.0 45.0 50.0 55.0 60.0 65.0 70.0 75.0 80.0 85.0 90.0 95.0 100.0]
const float netherHaze = 75.0; // [0.0 5.0 10.0 15.0 20.0 25.0 30.0 35.0 40.0 45.0 50.0 55.0 60.0 65.0 70.0 75.0 80.0 85.0 90.0 95.0 100.0]
const float motionBlur = 0.0; // [0.0 5.0 10.0 15.0 20.0 25.0 30.0 35.0 40.0 45.0 50.0 55.0 60.0 65.0 70.0 75.0 80.0 85.0 90.0 95.0 100.0]
const float eyeAdapt = 100.0; // [0.0 5.0 10.0 15.0 20.0 25.0 30.0 35.0 40.0 45.0 50.0 55.0 60.0 65.0 70.0 75.0 80.0 85.0 90.0 95.0 100.0]
#define CAUSTICS // the sun through the waves, on the ground under water
const float colouredLight = 120.0; // [0.0 5.0 10.0 15.0 20.0 25.0 30.0 35.0 40.0 45.0 50.0 55.0 60.0 65.0 70.0 75.0 80.0 85.0 90.0 95.0 100.0 105.0 110.0 115.0 120.0 125.0 130.0 135.0 140.0 145.0 150.0 155.0 160.0 165.0 170.0 175.0 180.0 185.0 190.0 195.0 200.0]
#define WARMTH 50 // [1 2 3 4 5 6 7 8 9 10 11 12 13 14 15 16 17 18 19 20 21 22 23 24 25 26 27 28 29 30 31 32 33 34 35 36 37 38 39 40 41 42 43 44 45 46 47 48 49 50 51 52 53 54 55 56 57 58 59 60 61 62 63 64 65 66 67 68 69 70 71 72 73 74 75 76 77 78 79 80 81 82 83 84 85 86 87 88 89 90 91 92 93 94 95 96 97 98 99 100]
#define VIBRANCE 50 // [1 2 3 4 5 6 7 8 9 10 11 12 13 14 15 16 17 18 19 20 21 22 23 24 25 26 27 28 29 30 31 32 33 34 35 36 37 38 39 40 41 42 43 44 45 46 47 48 49 50 51 52 53 54 55 56 57 58 59 60 61 62 63 64 65 66 67 68 69 70 71 72 73 74 75 76 77 78 79 80 81 82 83 84 85 86 87 88 89 90 91 92 93 94 95 96 97 98 99 100]
const float naturalWater = 50.0; // [0.0 5.0 10.0 15.0 20.0 25.0 30.0 35.0 40.0 45.0 50.0 55.0 60.0 65.0 70.0 75.0 80.0 85.0 90.0 95.0 100.0]
const float swampWater = 20.0; // [0.0 5.0 10.0 15.0 20.0 25.0 30.0 35.0 40.0 45.0 50.0 55.0 60.0 65.0 70.0 75.0 80.0 85.0 90.0 95.0 100.0]
const float dayLight = 100.0; // [50.0 55.0 60.0 65.0 70.0 75.0 80.0 85.0 90.0 95.0 100.0 105.0 110.0 115.0 120.0 125.0 130.0 135.0 140.0 145.0 150.0 155.0 160.0 165.0 170.0 175.0 180.0 185.0 190.0 195.0 200.0]
const float nightLight = 100.0; // [50.0 55.0 60.0 65.0 70.0 75.0 80.0 85.0 90.0 95.0 100.0 105.0 110.0 115.0 120.0 125.0 130.0 135.0 140.0 145.0 150.0 155.0 160.0 165.0 170.0 175.0 180.0 185.0 190.0 195.0 200.0]
const float dayGamma = 100.0; // [50.0 55.0 60.0 65.0 70.0 75.0 80.0 85.0 90.0 95.0 100.0 105.0 110.0 115.0 120.0 125.0 130.0 135.0 140.0 145.0 150.0 155.0 160.0 165.0 170.0 175.0 180.0 185.0 190.0 195.0 200.0]
const float nightGamma = 100.0; // [50.0 55.0 60.0 65.0 70.0 75.0 80.0 85.0 90.0 95.0 100.0 105.0 110.0 115.0 120.0 125.0 130.0 135.0 140.0 145.0 150.0 155.0 160.0 165.0 170.0 175.0 180.0 185.0 190.0 195.0 200.0]
const int shadowMapResolution = 2048; // [1024 2048 3072 4096]
const float shadowDistance = 96.0; // [48.0 64.0 80.0 96.0 112.0 128.0 160.0 192.0]
const float sunPathRotation = -20.0; // [-40.0 -35.0 -30.0 -25.0 -20.0 -15.0 -10.0 -5.0 0.0 5.0 10.0 15.0 20.0 25.0 30.0 35.0 40.0]
//#define CAST_LIGHT // rays from each pixel to the lamps round it
#define HELD_RAYS // rays to dynamic lights too
#define MOB_RAYS // mobs and players are in the way of those
const float windowLight = 0.0; // [0.0 10.0 20.0 30.0 40.0 50.0 60.0 70.0 80.0 90.0 100.0 110.0 120.0 130.0 140.0 150.0 160.0 170.0 180.0 190.0 200.0] at night light from rooms hangs in the air outside their windows (McplusBounce.windows)
#define RAY_QUALITY 2 // [1 2 3]
const float lampSoft = 5.0; // [0.0 5.0 10.0 15.0 20.0 25.0 30.0 35.0 40.0 45.0 50.0 55.0 60.0 65.0 70.0 75.0 80.0 85.0 90.0 95.0 100.0]
const float rayDistance = 48.0; // [16.0 24.0 32.0 40.0 48.0]
const float rayLight = 110.0; // [50.0 60.0 70.0 80.0 90.0 100.0 110.0 120.0 130.0 140.0 150.0 160.0 170.0 180.0 190.0 200.0 210.0 220.0 230.0 240.0 250.0 260.0 270.0 280.0 290.0 300.0]
const float plainLight = 0.0; // [0.0 5.0 10.0 15.0 20.0 25.0 30.0 35.0 40.0 45.0 50.0 55.0 60.0 65.0 70.0 75.0 80.0 85.0 90.0 95.0 100.0]
const float globalLight = 25.0; // [0.0 5.0 10.0 15.0 20.0 25.0 30.0 35.0 40.0 45.0 50.0 55.0 60.0 65.0 70.0 75.0 80.0 85.0 90.0 95.0 100.0 105.0 110.0 115.0 120.0 125.0 130.0 135.0 140.0 145.0 150.0 155.0 160.0 165.0 170.0 175.0 180.0 185.0 190.0 195.0 200.0]
const float lightClump = 2.0; // [0.0 1.0 2.0 3.0]

// The level of a held torch or another dynamic light so many blocks away: no glaring spot in the middle and a gentle way down
// (McplusDynamicLight.level is the same for mobs).
float heldLight(float level, float away) {
    float q = clamp(away / max(level, 0.001), 0.0, 1.0);
    return level * 0.85 * (1.0 - q * sqrt(q));
}

// The net of light that waves throw: 0 to 1, mostly dark with thin bright lines.
float ripples(vec2 at, float t) {
    vec2 p = at * 0.9;
    float a = 0.0;
    for (int i = 0; i < 3; i++) {
        p = mat2(0.8, -0.6, 0.6, 0.8) * p * 1.25 + vec2(0.31, 0.17) * t;
        a += abs(sin(p.x + sin(p.y * 1.1 + t * 0.7) * 1.2));
    }
    a = 1.0 - a / 3.0;
    return a * a * 2.2;
}

// How bright a colour is: what glows in a glowing block's picture (the flame, not the stick).
float bright(vec3 c) {
    return max(c.r, max(c.g, c.b));
}

// The colour far land fades into: that of the sky behind it, which differs all round while the sun is low.
vec3 horizon(vec3 fog, vec3 sky, vec3 dir, vec3 sun, vec4 dusk, float much) {
    // (not a compass direction: straight down, seen in the void, all of them would meet in one point)
    float to = dot(normalize(dir).xz, normalize(sun.xz + 0.0001)) * 0.5 + 0.5;
    return mix(mix(fog, sky, much * (1.0 - to)), dusk.rgb, dusk.a * to * to * to * 0.8);
}

// Less than one step of the screen's colours, different from pixel to pixel: hides the edges between steps.
float grain(vec2 pixel) {
    return fract(52.9829189 * fract(dot(pixel, vec2(0.06711056, 0.00583715)))) - 0.5;
}
