#include "/common.glsl"
uniform sampler2D texture;
uniform sampler2D lightmap;
uniform vec4 entityColor;
uniform vec3 cameraPosition;
uniform float frameTimeCounter;
uniform float sunAngle;
uniform float screenBrightness;
uniform int isEyeInWater;
uniform float silverSurface; // how far up the water the camera is in ends
uniform mat4 gbufferModelViewInverse;
uniform vec3 silverCamera;
uniform float silverMark;
uniform float silverHeat; // in the Nether: how much of the lava sea's light comes from below
uniform float silverSharp;
#if KIND == 3 && defined CAST_LIGHT
uniform sampler2D silverSoft; // the lamps' light at each pixel, worked out beforehand (McplusShaderWorld.near); all 0: not there
uniform float viewWidth;
uniform float viewHeight;
#endif
#if KIND == 4
uniform float silverFade; // new land fades in, land left behind fades out
#ifdef CAUSTICS
uniform sampler2D silverBehind; // how far away what is behind the water is
uniform float viewWidth;
uniform float viewHeight;
uniform mat4 gbufferProjectionInverse;
#endif
#endif
#if KIND == 1
centroid varying float particle; // 1: a flame
#endif
uniform vec4 silverCloud; // where the camera is on the cloud picture, how far up the clouds are, blocks to a pixel (0: no clouds)
uniform sampler2D silverClouds;
uniform vec4 silverDusk;
centroid varying vec2 uv;
centroid varying vec2 light;
centroid varying vec4 tint;
centroid varying vec3 world;
centroid varying vec3 sun;
centroid varying vec3 normal;
centroid varying float sunlit;
centroid varying float kind;
centroid varying vec3 hue;
centroid varying float glow;
centroid varying vec3 ground;
#ifdef MOVES
varying vec4 nowAt;
varying vec4 thenAt;
#endif
#include "/sky.glsl"
vec3 lampHue = vec3(1.0); // the block light's colour at this pixel
#if (KIND == 2 || KIND == 3) && defined CAST_LIGHT
#include "/cast.glsl"

uniform sampler3D silverBounce; // the light that bounces round in every open block, as a screen colour; alpha 0: not open (McplusBounce)

// Global Illumination: the light the blocks round here throw back.
vec3 bounced(vec3 n) {
    float k = (1.0 - smoothstep(38.0, 52.0, length(world.xz))) * (1.0 - smoothstep(20.0, 26.0, abs(world.y)));
    if (k <= 0.0) {
        return vec3(0.0);
    }
    vec4 b = texture3D(silverBounce, (world + silverCamera + n * 0.5) / vec3(128.0, 64.0, 128.0));
    return b.rgb / max(b.a, 0.05) * smoothstep(0.0, 0.1, b.a) * k * silverCast * 1.8 * sqrt(globalLight / 100.0);
}
#endif

#if KIND >= 2 && KIND <= 4 && defined SHADOWS
#include "/sunshadow.glsl"

float lit() {
    vec3 at = world;
    bool plant = kind == 10001.0;
#if (KIND == 3 || KIND == 4) && defined PIXEL_SHADOWS
    if (!plant) { // the middle of the block picture's pixel (16 to a block); across the face only, so it stays on it
        at = mix((floor((ground + silverCamera) * 16.0) + 0.5) / 16.0 - silverCamera, ground, step(0.5, abs(normal)));
    }
#endif
    return sunlight(at, normal, plant ? 1.5 : 0.02); // (plants: a block and a half, so blades don't stripe themselves and each other)
}
#endif

#if KIND >= 2 && KIND <= 4 && defined CLOUD_SHADOWS
float cloud(vec2 at) {
    return texture2D(silverClouds, (at + 0.5) / 256.0).a;
}

// How much of a cloud is between here and the sun or moon.
float clouded() {
    vec3 l = sunAngle < 0.5 ? sun : -sun;
    float up = silverCloud.z - world.y;
    if (silverCloud.w == 0.0 || up <= 0.0 || l.y < 0.05) {
        return 0.0;
    }
    vec2 at = silverCloud.xy + (world.xz + l.xz * up / l.y) / silverCloud.w - 0.5;
    vec2 i = floor(at), f = smoothstep(0.25, 0.75, at - i);
    return mix(mix(cloud(i), cloud(i + vec2(1.0, 0.0)), f.x), mix(cloud(i + vec2(0.0, 1.0)), cloud(i + 1.0), f.x), f.y);
}
#endif

#if KIND == 4 && defined CAUSTICS
// The net of light on the ground seen through water: thin lines half way between points that drift about, one to a cell.
float net(vec2 at, float t) {
    at += 0.16 * sin(at.yx * 2.3 + vec2(t * 0.7, t * 0.9));
    vec2 cell = floor(at);
    float first = 9.0, second = 9.0;
    for (int i = 0; i < 9; i++) {
        vec2 c = cell + vec2(mod(float(i), 3.0), floor(float(i) / 3.0)) - 1.0;
        vec2 r = fract(sin(mod(vec2(dot(c, vec2(127.1, 311.7)), dot(c, vec2(269.5, 183.3))), 6283.1853)) * 4375.85);
        vec2 d = c + 0.5 + 0.38 * sin(t * 0.8 + 6.2832 * r) - at;
        float l = length(d);
        second = min(second, max(first, l));
        first = min(first, l);
    }
    float line = 1.0 - smoothstep(0.0, 0.4, second - first);
    return line * line * (0.5 + 0.5 * sin(dot(at, vec2(0.45, 0.35)) + t * 0.4)); // soft, and here and there only
}
#endif

// The light map's colour, with what block light adds over the sky's light in the light's own colour.
vec3 lamp(vec2 lm) {
    vec3 l = texture2D(lightmap, lm).rgb;
#if KIND >= 2 && KIND <= 4
    if (lm.s > 0.035) { // most land has no block light on it
        vec3 dark = texture2D(lightmap, vec2(0.03125, lm.t)).rgb, more = max(vec3(0.0), l - dark);
        l -= more * (1.0 - lampHue);
        more *= lampHue;
#ifdef CAST_LIGHT
        l += more * (rayLight / 100.0 - 1.0) / (1.0 + more * max(rayLight / 100.0 - 1.0, 0.0)); // (what is bright already never gets glaring)
#endif
    }
#endif
    // shade was made to look right at full Brightness: lower settings get part of that back, most of it by day outside
    float lift = (0.05 + 0.5 * smoothstep(-0.05, 0.25, sun.y) * light.t * silverSky) * (1.0 - screenBrightness);
    vec3 o = 1.0 - clamp(l, 0.0, 1.0);
    o *= o;
    return mix(l, 1.0 - o * o, lift);
}

void main() {
#ifdef SILVER_MOTION
    vec4 picture = texture2D(texture, uv, silverSharp);
#else
    vec4 picture = texture2D(texture, uv);
#endif
#if KIND == 4
    vec3 lines = vec3(0.0); // what the water's picture is lighter and darker than its middle
    if (kind == 10003.0 && abs(normalize(normal).y) > 0.5) { // the same picture on every block shows as tiles: its middle colour, the waves do the rest
        vec4 middle = texture2DLod(texture, uv, 4.0);
        picture.rgb = middle.rgb + (picture.rgb - middle.rgb) * mix(1.0, 0.35, smoothstep(6.0, 40.0, length(world)));
        picture.a = middle.a;
        lines = picture.rgb - middle.rgb;
    }
    if (kind == 20.0 || kind == 102.0) { // glass seen at a slant: its thin lines were evened out until nothing was left
        float one = length(dFdx(uv)), two = length(dFdy(uv));
        picture = texture2D(texture, uv, clamp(0.65 * log2(max(min(one, two), 0.0000001) / max(max(one, two), 0.0000001)), -3.0, 0.0));
    }
#endif
    vec4 c = picture * tint;
#if KIND == 4
    if (kind == 10003.0) { // between blue and green, and murky where the game's tint for swamps is
        float light0 = bright(picture.rgb) * bright(tint.rgb);
        c.rgb = mix(mix(c.rgb, light0 * vec3(0.3, 0.62, 0.72), naturalWater / 100.0), light0 * vec3(0.36, 0.46, 0.2), swampWater / 100.0 - swampWater / 100.0 * smoothstep(0.83, 0.97, tint.b / max(tint.g, 0.01)));
    }
#endif
    float shines = glow;
#if KIND == 3
    if (kind == 62.0) { // a burning furnace: only its fire
        shines *= smoothstep(0.25, 0.45, picture.r - picture.b);
    }
#endif
#ifdef MOVES
    gl_FragData[1] = vec4((nowAt.xy / nowAt.w - thenAt.xy / thenAt.w) * 0.2495 + 0.5, 0.0, 1.0);
#endif
#if KIND == 3
    if (silverMark > 1.5 && silverMark < 2.5) { // only how far away it is, so that nothing hidden is traced (McplusShaderWorld.near)
        gl_FragData[0] = vec4(0.0, 0.0, 0.0, c.a > 0.1 ? 1.0 : 0.0);
        return;
    }
#endif
    float far = length(world);
    vec3 dir = gl_ProjectionMatrix[3][3] == 1.0 ? -normalize(gbufferModelViewInverse[2].xyz) : world / max(far, 0.001); // (isometric: the same everywhere)

    // through the water or lava the camera is in: only up to where it ends. What is above it (land, clouds, the sun) shows as
    // faintly as the sky there, or it would stand out dark against it.
    float wet = far, above = 0.0;
#if KIND != 7
    if (isEyeInWater == 1 && dir.y > 0.0) {
        wet = min(far, silverSurface / dir.y);
        above = smoothstep(0.3, 1.5, far - wet);
    }
#endif
    float seen = isEyeInWater != 0 ? exp(-gl_Fog.density * wet) * (1.0 - 0.55 * above) : 1.0;

#if KIND >= 1 && KIND <= 4
    vec2 lm = light;
    if (isEyeInWater == 1) { // eyes get used to it: the game's light goes down three steps a block
        lm.t = mix(lm.t, pow(lm.t, 0.25), smoothstep(0.05, 0.4, lm.t));
    }
#if KIND >= 2 && defined CAST_LIGHT
    lm.t *= mix(0.6, 1.0, smoothstep(0.35, 0.9, lm.t)); // in a room the sky's light stays near where it comes in, or lamps and shadows hardly show there by day
#endif
    lampHue = hue;
#endif
#if (KIND == 2 || KIND == 3) && defined CAST_LIGHT
    if (shines < 0.5 && c.a > 0.1) {
#if KIND == 3
        vec4 soft = silverMark > 2.5 ? vec4(0.0) : texture2D(silverSoft, gl_FragCoord.xy / vec2(viewWidth, viewHeight));
        if (soft.a > 0.0 && abs(soft.a * 64.0 - far) < 0.03 + 0.01 * far) { // (else another face's: at an edge with MSAA, or land that fades in)
            float rg = floor(soft.g * 65535.0 + 0.5);
            lm.s = soft.r;
            lampHue = vec3(floor(rg / 256.0), mod(rg, 256.0), soft.b * 255.0) / 255.0;
        } else if (soft.a == 0.0 || far < soft.a * 64.0) // (behind what is seen: it only costs)
#endif
        if (far < rayDistance) {
            lm.s = castLight(lm, far);
        }
    }
#endif
#if KIND == 3 && defined CAST_LIGHT
    if (silverMark > 2.5) {
        if (c.a <= 0.1) {
            discard;
        }
        vec3 to = normalize(normal), at0 = unmoved + silverCamera;
        gl_FragData[0] = vec4(lm.s, lampHue);
        gl_FragData[1] = kind == 10001.0 ? vec4(9.0, 0.0, 0.0, far) : vec4(to.xz + (to.y < 0.0 ? 4.0 : 0.0), mod(dot(to, at0), 8.0), far); // (plants: only how far)
        return;
    }
#endif

#if KIND == 1
    c.rgb *= lamp(lm);
    if (particle > 0.5) { // marked for bloom; McplusShaderWorld.flames blends it in whole
        c.a = c.a > 0.1 ? 0.01 + 0.69 * (1.0 - smoothstep(48.0, 160.0, far)) * seen : 0.0;
    }
#endif
#if KIND == 7
    c.rgb *= seen; // the shine on enchanted things: as bright in the dark, marked for a little bloom
    c.a = 0.4 * smoothstep(0.05, 0.4, bright(c.rgb)) * (1.0 - smoothstep(32.0, 96.0, far)) * seen;
#endif

#if KIND >= 2 && KIND <= 4
    c.rgb = mix(c.rgb, entityColor.rgb, entityColor.a);
    vec3 n = normalize(normal);
    float side = mix(dot(n * n, vec3(0.7, n.y > 0.0 ? 1.0 : 0.55, 0.85)), 1.0, isEyeInWater == 1 ? max(shines, 0.5) : shines); // (light comes from all sides in water)
    float direct = sunlit;
#ifdef SHADOWS
    if (direct > 0.003) {
        direct *= lit();
    }
#endif
#ifdef CLOUD_SHADOWS
    if (direct > 0.003) {
        direct *= 1.0 - 0.65 * min((1.0 - cloudClear / 100.0) / 0.55, 1.0) * clouded();
    }
#endif
    // shade: the sky's light a few steps down, a little blue; lit: all of it with the colour of the sun or the moon
    // (by day and at dusk the whole sky shines into it: lighter, bluer, and less dark on the sides turned away)
    float open = smoothstep(-0.25, 0.1, sun.y) * silverSky * light.t;
    lm.s = mix(0.03125, lm.s, 1.0 - 0.35 * open * (1.0 - shines)); // (lamps are faint in daylight)
    vec3 shade = lamp(vec2(max(lm.s, shines * 0.96875), max(0.03125, lm.t * (1.0 - mix(0.48, 0.36, open) * silverSky)))) * mix(side, 1.0, 0.25 * open) * mix(vec3(1.0), mix(vec3(0.93, 0.98, 1.1), vec3(0.88, 0.97, 1.14), open), light.t * (1.0 - lm.s));
    if (direct > 0.003) {
        vec3 full = lamp(vec2(lm.s, max(lm.t, 0.9))) * mix(side, 1.0, 0.5) * (sunAngle < 0.5 ? mix(vec3(1.08), mix(vec3(1.5, 1.05, 0.68), vec3(1.14, 1.08, 0.98), smoothstep(0.05, 0.5, sun.y)), float(WARMTH) / 50.0) : vec3(1.1, 1.15, 1.3)); // (golden while the sun is low)
        shade = mix(shade, full, direct);
    }
#ifdef CAUSTICS
    if (isEyeInWater == 1 && silverMark < 0.5) {
        vec3 to = sunAngle < 0.5 ? sun : -sun, at = world + cameraPosition;
        float ripple = ripples((at.xz - to.xz / max(to.y, 0.2) * (at.y - 63.0)) * 0.45, frameTimeCounter * 0.45); // (from the surface: measured from 0 the turning sun made it race)
        shade *= 1.0 + (KIND == 4 ? 0.3 : 1.0) * (ripple - 0.3) * smoothstep(0.1, 0.7, light.t) * smoothstep(-0.3, 0.6, n.y) * smoothstep(0.05, 0.3, to.y) * (sunAngle < 0.5 ? 1.1 : 0.5) * (1.0 - rainStrength * 0.8);
    }
#endif
    // the sky goes on glowing round sunset: land isn't black against it
    shade += vec3(0.2, 0.15, 0.165) * mix(side, 1.0, 0.3) * light.t * light.t * silverSky * smoothstep(-0.4, -0.05, sun.y) * (1.0 - smoothstep(0.05, 0.35, sun.y)) * (1.0 - 0.5 * rainStrength);
    shade += vec3(0.08, 0.09, 0.105) * mix(side, 1.0, 0.3) * light.t * light.t * light.t * silverSky * smoothstep(0.05, 0.4, sun.y) * (1.0 - 0.7 * direct) * (1.0 - 0.4 * rainStrength); // and by day it reaches in under trees
#if KIND == 3 || KIND == 4
    shade += lampHue * lm.s * lm.s * lm.s * 0.15 * bright(shade) * light.t * silverSky; // close to a lamp its light shows by day too
#endif
#if KIND == 2
    shade *= mix(1.0, mix(0.72, 0.88, side), light.t * silverSky * (1.0 - shines)); // (mobs have no dark corners and pale pictures: they stood out against the land)
#endif
    if (silverHeat > 0.0) {
        float up = max(world.y + cameraPosition.y - 31.0, 0.0);
        vec3 b = mix(vec3(0.3, 0.09, 0.05), vec3(0.5, 0.17, 0.05), exp(-up / 12.0)) * exp(-up / 40.0) * (0.75 - 0.45 * n.y) * sqrt(silverHeat);
        shade = sqrt(shade * shade + b * b);
    }
#if (KIND == 2 || KIND == 3) && defined CAST_LIGHT
    if (globalLight > 0.0) { // (light adds up as light, screen colours are its square root: hardly anything where it is bright already)
        vec3 b = bounced(n) * mix(side, 1.0, 0.5) * (KIND == 2 ? 0.6 : 1.0); // (paintings, chests and mobs have no dark corners: they lit up more than the walls)
        shade = sqrt(shade * shade + b * b);
    }
#endif
    c.rgb *= shade;
#if KIND == 4
    if (kind == 90.0) { // a nether portal gives light, as bright in the dark: the picture's swirls over slow ones deep behind it
        float swirl = bright(picture.rgb), deep = 0.0;
        bool x = abs(n.x) > 0.5;
        vec3 at = floor(mod(world + cameraPosition, 1024.0) * 16.0) / 16.0;
        vec2 p = x ? at.zy : at.xy, slant = clamp((x ? dir.zy : dir.xy) / max(abs(x ? dir.x : dir.z), 0.3), -1.5, 1.5);
        for (int i = 0; i < 3; i++) {
            vec2 q = (p + slant * (0.4 + 0.7 * float(i))) * 1.3;
            q += vec2(0.12 * sin(frameTimeCounter * 0.4 + float(i)), -0.35 + 0.1 * float(i)) + vec2(0.0, -0.3 + 0.08 * float(i)) * frameTimeCounter; // (each layer drifts up at its own speed)
            q += 0.9 * sin(q.yx * 1.1 + vec2(0.9, -0.7) * frameTimeCounter + float(i) * 2.0);
            q += 0.5 * sin(q.yx * 2.3 - vec2(0.8, 1.1) * frameTimeCounter);
            deep += pow(0.5 + 0.5 * sin(q.x * 1.7 + q.y * 1.3 + 0.9 * frameTimeCounter), 4.0) / (1.0 + float(i));
        }
        c.rgb = vec3(0.05, 0.005, 0.12) + vec3(0.3, 0.07, 0.68) * swirl * swirl * swirl + vec3(0.42, 0.14, 0.85) * deep * (0.25 + 0.4 * swirl);
        c.a = 0.88;
    }
#endif
    // Things that glow are marked in the picture's alpha for bloom (McplusShaderFx): 0.45 and up nothing, 0.15 all of it.
    // (Only for what is drawn without blending; McplusShaderWorld.use keeps the rest from writing alpha.)
    // further off it is fog that would glow; isometric: the same everywhere, not a bright patch round the player
    float near = gl_ProjectionMatrix[3][3] == 1.0 ? 0.3 : (1.0 - smoothstep(48.0, 160.0, far)) * seen;
    float light0 = shines * (1.0 - 0.6 * open) * near * smoothstep(0.5, 0.9, bright(picture.rgb * tint.rgb));
#if KIND == 3
    if (tint.a > 0.994 && tint.a < 0.998) { // an ore that glows: its ore pixels are marked in the picture (McplusOreGlow)
        c.rgb = mix(c.rgb, max(c.rgb, picture.rgb), clamp((1.0 - picture.a) * 31.875, 0.0, 1.0));
        light0 = 0.5 * near * clamp((1.0 - picture.a) * 31.875, 0.0, 1.0);
        c.a = 1.0;
    }
    c.a = c.a > 0.1 ? 1.0 : 0.0;
#endif
#if KIND == 2 || KIND == 3
    if (light0 > 0.0 && c.a > 0.1) {
        c.a = 0.45 - 0.3 * light0;
    } else if (shines > 0.5 && c.a > 0.1) {
        c.a = 0.5; // no bloom, but no dark corners either (McplusShaderFx.occlusion)
    }
#endif
#endif
#if KIND == 6
    c.a = 0.97 * smoothstep(0.1, 0.5, bright(c.rgb)) * (1.0 - smoothstep(48.0, 160.0, far)) * seen; // (takes this much away from the alpha there; near 0 glows most)
#endif

#if KIND == 4
    float clear = kind == 10003.0 && isEyeInWater == 0 ? waterClear / 100.0 : 0.0, thick = 6.0; // (how much water is behind the surface)
#endif
#if KIND == 4 && defined CAUSTICS
    vec3 floor0 = vec3(0.0);
    if (kind == 10003.0 && isEyeInWater == 0 && silverMark < 0.5) {
        vec2 at0 = gl_FragCoord.xy / vec2(viewWidth, viewHeight);
        vec4 v = gbufferProjectionInverse * vec4(vec3(at0, texture2D(silverBehind, at0).r) * 2.0 - 1.0, 1.0);
        floor0 = (gbufferModelViewInverse * vec4(v.xyz / v.w, 1.0)).xyz;
        thick = max(length(floor0) - far, 0.0);
    }
#endif
#if KIND == 4
    float less = mix(1.0, mix(0.12, 0.72, 1.0 - exp(-0.16 * thick)), clear); // shallow water is clear, deep water keeps its blue
    float line = (1.0 - less) * clamp(bright(max(lines, 0.0)) * 5.0, 0.0, 1.0); // its picture's light parts stay however clear it is
    c.a = mix(c.a * less, c.a, line * 0.6);
    c.rgb = mix(c.rgb, min(c.rgb * 1.5 + 0.08, 1.0), line);
#endif
#if KIND == 4 && defined CAUSTICS
    if (kind == 10003.0 && isEyeInWater == 0 && silverMark < 0.5 && direct > 0.003 && far < 48.0 && n.y > 0.5) { // light the waves throw on the ground, seen through the water
        float deep = world.y - floor0.y;
        vec3 to = sunAngle < 0.5 ? sun : -sun, at = floor0 + cameraPosition;
        float flat0 = abs(normalize(cross(dFdx(floor0), dFdy(floor0))).y);
        float strength = direct * smoothstep(0.0, 0.8, deep) * exp(-0.11 * max(deep, 0.0)) * (1.0 - smoothstep(20.0, 48.0, far)) * smoothstep(0.3, 0.8, flat0);
        float ripple = net((at.xz + to.xz / max(to.y, 0.2) * deep) * 0.5, frameTimeCounter * 0.35);
        c.rgb += (sunAngle < 0.5 ? vec3(0.09, 0.14, 0.13) : vec3(0.02, 0.03, 0.04)) * ripple * strength * smoothstep(0.05, 0.3, to.y) * (1.0 - rainStrength * 0.8);
    }
#endif
#if KIND == 4 && defined WATER
    if (kind == 10003.0 && isEyeInWater == 0) {
        vec3 at = world + cameraPosition;
        float t = frameTimeCounter;
        // waves in seven directions, each bent by a slow swell, so that no pattern repeats; those smaller than a pixel are left out and make the glitter wider
        vec2 bump = vec2(0.0), way = vec2(0.8, 0.6), q = at.xz + 1.3 * vec2(sin(at.z * 0.31 + t * 0.23) + sin(at.z * 0.117 - at.x * 0.071), sin(at.x * 0.27 - t * 0.19) + sin(at.x * 0.093 + at.z * 0.137));
        float often = 0.7, much = 0.6, lost = 0.0, pixel = max(length(dFdx(at.xz)), length(dFdy(at.xz)));
        for (int i = 0; i < 7; i++) {
            float shows = much * (1.0 - smoothstep(0.6, 1.8, often * pixel));
            bump += way * cos(dot(q, way) * often + t * (0.7 + 0.8 * sqrt(often)) + float(i) * 1.7) * shows;
            lost += much - shows;
            way = mat2(-0.737, 0.676, -0.676, -0.737) * way; // (137.5 degrees)
            often *= 1.43;
            much *= 0.9;
        }
        vec3 w = normalize(n + vec3(bump.x, 0.0, bump.y) * 0.035 / (1.0 + far * 0.03));
        float facing = clamp(-dot(dir, w), 0.0, 1.0);
        float mirror = 0.04 + 0.75 * pow(1.0 - facing, 4.0);
        mirror *= smoothstep(0.4, 0.9, light.t); // none in caves
        mirror *= 1.0 - 0.5 * smoothstep(0.0, 0.3, sun.y); // the day sky is so bright that it hid the water
        vec3 r = reflect(dir, w);
        r.y = abs(r.y);
        c.rgb = mix(c.rgb, sky(r, sun), mirror);
        c.a = mix(c.a, 1.0, mirror);
        vec3 glint = (sunAngle < 0.5 ? vec3(1.0, 0.85, 0.6) : vec3(0.25, 0.3, 0.4)) * pow(max(dot(r, sunAngle < 0.5 ? sun : -sun), 0.0), 300.0 / (1.0 + lost)) * direct / (1.0 + 0.3 * lost);
        c.rgb += glint;
        c.a = min(1.0, c.a + glint.r);
    }
#endif

#if KIND == 5
    // clouds in the sun's or the moon's light: bright towards it, blue in the shade, shining through round the sun
    vec3 cn = normalize(cross(dFdx(world), dFdy(world))), cl = sunAngle < 0.5 ? sun : -sun;
    cn *= dot(cn, dir) > 0.0 ? -1.0 : 1.0;
    float cday = smoothstep(-0.1, 0.25, sun.y) * (1.0 - rainStrength), clow = 1.0 - smoothstep(0.05, 0.45, abs(sun.y));
    vec3 cwarm = mix(vec3(1.08, 1.05, 1.0), vec3(1.35, 0.95, 0.66), clow * step(sunAngle, 0.5)), ccool = mix(vec3(0.88, 0.92, 1.0), vec3(0.8, 0.74, 0.88), clow);
    vec3 cshine = mix(ccool, cwarm, smoothstep(-0.5, 0.8, dot(cn, cl))) + cwarm * 0.35 * pow(max(dot(dir, cl), 0.0), 10.0);
    c.rgb *= mix(vec3(1.0), cshine, max(cday, 0.6 * clow * (1.0 - rainStrength)));
    vec3 cwhite = mix(gl_Fog.color.rgb, vec3(bright(gl_Fog.color.rgb)), 0.6); // by day no darker than the sky: from below they were grey and brown patches on it
    c.rgb = mix(c.rgb, max(c.rgb, cwhite), cday * (1.0 - 0.6 * clow));
    c.a *= (1.0 - cloudClear / 100.0) / 0.8;
    c.rgb = mix(c.rgb, horizon(gl_Fog.color.rgb, skyColor, world, sun, silverDusk, 0.3), 0.4 * smoothstep(160.0, 500.0, far)); // far ones melt into the sky behind them
    c.rgb += cwarm * (0.3 * pow(max(dot(dir, cl), 0.0), 40.0) + 0.4 * pow(max(dot(dir, cl), 0.0), 300.0)) * cday; // (the glow of the sun is on them too)
#endif
#if KIND >= 1
    if (isEyeInWater != 0) {
#if KIND == 4
        if (isEyeInWater == 1) { // the surface from below: the water's own blue, and it thins out into the haze behind it, light shafts and all (painted over them it stood out dark)
            c.rgb = mix(c.rgb, gl_Fog.color.rgb * bright(c.rgb) / max(bright(gl_Fog.color.rgb), 0.01), 0.65);
            c.a *= 0.9 * seen;
        } else {
            c = vec4(mix(gl_Fog.color.rgb, c.rgb, seen), mix(1.0, c.a, seen));
        }
#elif KIND != 7
        c.rgb = mix(gl_Fog.color.rgb, c.rgb, seen);
#endif
    } else {
        float f = clamp((far - gl_Fog.start) * gl_Fog.scale, 0.0, 1.0);
#if KIND == 6 || KIND == 7
        c.rgb *= 1.0 - f;
#elif KIND == 5
        c.a *= 1.0 - f;
#else
#if KIND >= 2 && KIND <= 4
        c.rgb = mix(c.rgb, horizon(gl_Fog.color.rgb, skyColor, world, sun, silverDusk, 0.15), f);
#else
        c.rgb = mix(c.rgb, gl_Fog.color.rgb, f);
#endif
#endif
    }
#endif
#if KIND == 4
    c.a *= silverFade;
    if (silverMark > 0.5) { // only the alpha is written
        c.a = 0.45 - 0.42 * near * smoothstep(0.15, 0.6, bright(picture.rgb));
    }
#endif
#if KIND == 0
    c.rgb *= dot(dir, sun) > 0.0 ? mix(vec3(1.5, 0.95, 0.45), vec3(1.6), smoothstep(0.05, 0.4, sun.y)) : vec3(1.0); // the sun, golden when it is low
    c.a *= isEyeInWater == 2 ? 0.0 : isEyeInWater == 1 ? exp(-gl_Fog.density * silverSurface / max(dir.y, 0.01)) * 0.6 : 1.0; // the sun and moon don't shine through lava, and faintly through water
#endif
    gl_FragData[0] = c;
}
