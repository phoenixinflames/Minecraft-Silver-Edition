// Light from lamps with the shadows of what is in its way (McplusCastLight fills the pictures). Places are the world's, modulo 256.
#include "/trace.glsl"
uniform sampler3D silverCells; // for every 4 blocks: up to 8 lamps, strongest first
uniform sampler3D silverKnown; // two bits a block for each of those lamps: 0 follow a ray, 1 all of the block sees it, 2 none of it
uniform sampler2D silverLamps; // each lamp: place and level, then colour and size
uniform float silverCast; // 0 until the blocks round the camera are in
uniform float silverIntensity;
uniform int silverLightCount;
uniform vec4 silverLights[16];
uniform vec3 silverLightColours[16];
uniform vec4 silverMobs[12]; // from the camera; w: how far it reaches from its middle, 0: no more
uniform vec4 silverMobBoxes[144]; // each: six boxes (two corners; w: the height of the joint, how far it is turned forward there)
uniform vec4 silverMobTurns[12]; // which way it faces; z: 1 for a cart or boat, which hides a light all the way; w: how dark a mob's shadow is
centroid varying vec3 unmoved;

#if defined MOB_RAYS && KIND == 3
// How much light mobs, players and carts let through between a and a + d (both from the camera). Fainter the further the
// shadow is from its owner, and close to the light, where it would cover everything.
float pastMobs(vec3 a, vec3 d, bool block, bool own) {
    float dark = 0.0;
    for (int i = 0; i < 12; i++) {
        vec4 m = silverMobs[i];
        if (m.w <= 0.0) {
            break;
        }
        vec3 c = m.xyz - a, q = c - d * clamp(dot(c, d) / dot(d, d), 0.0, 1.0);
        if (dot(q, q) > m.w * m.w) {
            continue;
        }
        bool cart = silverMobTurns[i].z > 0.5;
        float most = cart ? 0.95 * (1.0 - smoothstep(8.0, 18.0, length(c))) : silverMobTurns[i].w * (1.0 - smoothstep(3.0, 13.0, length(c)));
        if (!cart || !block) { // (a cart right in front of glowstone hides it; who holds a torch or stands in one doesn't)
            most *= own ? smoothstep(m.w * 0.8, m.w + 0.6, length(c - d)) : smoothstep(0.3, 0.7, length(c - d)); // (own: a held light, which its holder doesn't hide; a lamp beside someone in a narrow doorway does count)
        }
        if (most <= dark) {
            continue; // (its own light: held, or it burns)
        }
        float turnC = silverMobTurns[i].x, turnS = silverMobTurns[i].y;
        vec3 p = -vec3(c.x * turnC + c.z * turnS, c.y, c.z * turnC - c.x * turnS);
        vec3 r = vec3(d.x * turnC + d.z * turnS, d.y, d.z * turnC - d.x * turnS);
        float through = 0.0;
        for (int k = 0; k < 6; k++) {
            vec4 b0 = silverMobBoxes[i * 12 + k * 2], b1 = silverMobBoxes[i * 12 + k * 2 + 1];
            if (b0.x >= b1.x) {
                break;
            }
            vec3 joint = vec3(0.0, b0.w, (b0.z + b1.z) * 0.5), o = p - joint, w = r;
            if (b1.w != 0.0) { // the ray turned back instead of the box
                float c0 = cos(b1.w), s0 = sin(b1.w);
                o.yz = vec2(o.y * c0 - o.z * s0, o.z * c0 + o.y * s0);
                w.yz = vec2(w.y * c0 - w.z * s0, w.z * c0 + w.y * s0);
            }
            w = 1.0 / (w + vec3(equal(w, vec3(0.0))) * 0.00001);
            vec3 t0 = (b0.xyz - joint - o) * w, t1 = (b1.xyz - joint - o) * w;
            vec3 lo = min(t0, t1), hi = max(t0, t1);
            through += max(min(min(hi.x, min(hi.y, hi.z)), 1.0) - max(max(lo.x, max(lo.y, lo.z)), 0.0), 0.0);
        }
        dark = max(dark, silverMark > 2.5 ? most * step(0.0001, through) : most * clamp(through * length(d) / (0.05 + 0.03 * length(c)), 0.0, 1.0)); // (as dark behind an arm as behind the body, with a slightly soft edge)
    }
    return 1.0 - dark;
}
#endif

// How much of a lamp (half as big as size) can be seen past the blocks. The same points of the lamp for every pixel and frame:
// clean steps, no dots, and nothing for the upscaler to smear. Close together, so that holes and bars throw clear patches of light.
float pastBlocks(vec3 a, vec3 d, vec3 size, bool plant) {
#if defined SOFT_SHADOWS && RAY_QUALITY > 1 && KIND == 3
    float wide = max(size.x, max(size.y, size.z));
    if (!plant && wide > (RAY_QUALITY > 2 ? 0.1 : 0.2)) {
        size = min(size * 0.5, vec3(0.3));
#if RAY_QUALITY == 4
        float sum = 0.0;
        for (int i = 0; i < 16; i++) {
            sum += reach(a, d + size * (fract((float(i) + 0.5) * vec3(0.8191725, 0.6710436, 0.5497005)) * 2.0 - 1.0), plant);
        }
        return sum / 16.0;
#else
        vec3 o = size * vec3(-0.75, 0.25, 0.75);
        float v = reach(a, d + o, plant) + reach(a, d - o, plant);
        if (v != 1.0 && (wide < 0.3 || RAY_QUALITY == 2)) {
            return v * 0.5; // both ends agree
        }
        o = size * vec3(0.25, 0.75, 0.25);
        return (v + reach(a, d + o, plant) + reach(a, d - o, plant)) * 0.25;
#endif
    }
#endif
    return reach(a, d, plant);
}

#if KIND == 3
// Lamp Shadow Softness: each pixel of an 8x8 square (4x4 at half the size, silverMark 4) looks at another point of the lamp, McplusShaderFx.even evens that out.
// (McplusCastLight.known has the same sizes; size 0: a lamp close behind bars, or a held one.)
vec3 somewhere(vec3 lamp, vec3 size) {
    vec2 p = floor(mod(gl_FragCoord.xy, 8.0)), low = mod(p, 4.0), tile = floor(p / 4.0);
    float n = low.x + low.y * 4.0 + (silverMark > 3.5 ? 0.0 : (tile.x + tile.y * 2.0) * 16.0) + 0.5, s = lampSoft / 100.0;
    float least = (size.x + size.y + size.z > 0.0 ? 0.45 : 0.18) * s;
    vec3 o = clamp(size, vec3(least), vec3(0.3 + 1.2 * s)) * (fract(n * vec3(0.8191725, 0.6710436, 0.5497005)) * 2.0 - 1.0);
    vec3 from = floor(lamp) + 0.02 - lamp; // a small one stays in its block, or it would shine out of the back of the wall it hangs on
    return mix(clamp(o, from, from + 0.96), o, step(0.5, size));
}
#endif

float hiddenBy = 0.0; // how much of what seenFrom returns the mobs in the way take
// The same, and hiddenBy; known: no block is in the way; own: held by someone.
float seenFrom(vec3 a, vec3 d, vec3 size, bool plant, bool known, bool own) {
    hiddenBy = 0.0;
#if KIND == 3
    if (silverMark > 2.5) {
        if (!plant) {
            d += somewhere(a + d, size);
        }
        float s = known ? 1.0 : reach(a, d, plant);
#ifdef MOB_RAYS
        if (s > 0.0 && !plant) {
            hiddenBy = 1.0 - pastMobs(a - silverCamera, d, max(size.x, max(size.y, size.z)) > 0.2, own);
        }
#endif
        return s;
    }
#endif
#if KIND == 3
    if (!plant && dot(d, normal) < -0.5) {
        return 0.0; // the face looks away from the lamp
    }
#endif
    float v = known ? 1.0 : pastBlocks(a, d, size, plant);
#if defined MOB_RAYS && KIND == 3
    if (v > 0.0 && !plant) {
        float wide = max(size.x, max(size.y, size.z));
        float past = pastMobs(a - silverCamera, d, wide > 0.2, own);
#if RAY_QUALITY > 1
        if (wide > 0.6) { // a row of lamps: a cart hides only those behind it
            past = (past + pastMobs(a - silverCamera, d + size * 0.5, true, own) + pastMobs(a - silverCamera, d - size * 0.5, true, own)) / 3.0;
            past *= past;
        }
#endif
        hiddenBy = 1.0 - past;
    }
#endif
    return v;
}

// A light's colour where l of its level is left (each of red, green and blue runs out as in the light the game spreads).
vec3 castColour(vec3 c, float level, float l) {
    c = clamp((c * level - level + l) / l, 0.0, 1.0);
    return mix(vec3(1.0), pow(max(c, vec3(0.001)), vec3(2.0 * silverIntensity)), clamp(l / 5.0, 0.0, 1.0));
}

// The level a lamp gives what sees it: a third as far again as the game's light goes, in a straight line (McplusCastLight.REACH);
// 0 when the game's own light shows it must be behind a wall.
float left(vec4 lamp, vec3 d, float level) {
    vec3 far = abs(d);
    return max(lamp.w - length(d) * 0.75, 0.0) * (1.0 - smoothstep(4.0, 7.0, lamp.w - far.x - far.y - far.z - level));
}

vec2 lampAt(vec3 at, int i) {
    float id = floor(texture3D(silverCells, vec3((at.x * 8.0 + float(i) + 0.5) / 256.0, (at.yz + 0.5) / 32.0)).r * 65535.0 + 0.5);
    return id == 0.0 ? vec2(-1.0) : vec2((mod(id, 512.0) * 2.0 + 0.5) / 1024.0, (floor(id / 512.0) + 0.5) / 16.0);
}

// What McplusCastLight knows of the lamp i of a place: 0 follow a ray, 1 all of the block sees it, 2 none of it.
float knownOf(vec2 known, int i) {
    return mod(floor((i < 4 ? known.r : known.g) / exp2(2.0 * mod(float(i), 4.0)) + 0.001), 4.0);
}

// The light map's block light coordinate with only the lamps that can be seen from here (and their colour in lampHue).
float castLight(vec2 lm, float far) {
    float block = lm.s;
    float k = silverCast * (1.0 - smoothstep(rayDistance * 0.55, rayDistance, far));
    if (k <= 0.0) {
        return block;
    }
    bool plant = kind == 10001.0;
    vec3 a = unmoved + silverCamera;
#if KIND == 3 && defined PIXEL_SHADOWS
    if (!plant) {
        a = mix((floor(a * 16.0) + 0.5) / 16.0, a, step(0.5, abs(normal)));
    }
#endif
    a += normal * (plant ? 0.0 : 0.04);
    float level = (block - 0.03125) * 16.0;
    vec3 at = floor(mod(a, 128.0) / 4.0);
    vec2 known = floor(texture3D(silverKnown, (floor(a) + 0.5) / 128.0).rg * 255.0 + 0.5);

    // How bright a place is the game's own light says; rays take away from it where the lamps are hidden, and add to it where
    // one shines in through a gap. Lamps count by the fourth power of their level: the strongest decides, much weaker
    // ones fade out of it, so their patches don't cross its own, and need no rays.
    float most = 0.0, strong = 0.0; // (strong: of those that may be seen, or a lamp behind the wall hid the torches in the room)
    for (int i = 0; i < 8; i++) {
        vec2 uv = lampAt(at, i);
        if (uv.x < 0.0) {
            break;
        }
        vec4 lamp = texture2D(silverLamps, uv);
        float l = left(lamp, mod(lamp.xyz - a + 128.0, 256.0) - 128.0, level);
        most = max(most, l);
        strong = max(strong, knownOf(known, i) == 2.0 ? 0.0 : l);
    }
    for (int i = 0; i < 16; i++) {
        if (silverLights[i].w <= 0.0) {
            break;
        }
        strong = max(strong, heldLight(silverLights[i].w, distance(silverLights[i].xyz + silverCamera, a)));
    }
    most = max(most, strong);
    if (most <= 0.0) {
        return block;
    }
    // where the sky is so bright that lamps hardly show nothing is traced
    float dim = max(0.03125, lm.t * 0.52);
    k *= smoothstep(0.015, 0.06, bright(texture2D(lightmap, vec2(0.03125 + min(max(most, level), 15.0) / 16.0, dim)).rgb - texture2D(lightmap, vec2(0.03125, dim)).rgb));
    if (k <= 0.0) {
        return block;
    }
    float weak = strong * strong * strong * strong * (KIND == 2 || plant ? 0.4 : 0.15); // (on mobs and plants it hardly shows which of several lights is hidden)

    float all = 0.0001, some = 0.0, best = 0.0, gone = 0.0, aside = 0.0; // (gone: where the shadows someone throws from several lamps cross they are no darker, or each arm and leg shows)
    vec3 colour = vec3(0.0);
    for (int i = 0; i < 8; i++) {
        vec2 uv = lampAt(at, i);
        if (uv.x < 0.0) {
            break;
        }
        vec4 lamp = texture2D(silverLamps, uv);
        vec3 d = mod(lamp.xyz - a + 128.0, 256.0) - 128.0;
        float l = left(lamp, d, level), s = l * l * l * l - weak;
        if (s <= 0.0) {
            continue;
        }
        all += s;
        float is = knownOf(known, i);
        if (is == 2.0) {
            continue;
        }
        vec4 c = texture2D(silverLamps, uv + vec2(1.0 / 1024.0, 0.0));
        vec3 size = vec3(mod(c.a, 16.0), mod(floor(c.a / 16.0), 16.0), mod(floor(c.a / 256.0), 16.0)) / 8.0;
        float v = seenFrom(a, d, size, plant, is == 1.0, false);
#if KIND == 2
        v *= mix(0.3, 1.0, smoothstep(-0.7, 0.3, dot(d, normal) / max(length(d), 0.01))); // (a cart or mob is darker on the side turned away)
#endif
        float way = floor(c.a / 4096.0); // a furnace's fire: it shines forwards only
        if (way > 0.5) {
            float axis = floor((way - 1.0) / 2.0), out0 = -(axis < 0.5 ? d.x : axis < 1.5 ? d.y : d.z) * (mod(way, 2.0) > 0.5 ? 1.0 : -1.0);
            v *= smoothstep(0.05, 0.6, out0 / length(d));
            aside += s;
        }
        best = max(best, l * sqrt(v)); // (half of a lamp is half as bright, which is a few levels less, not half of them)
        some += s * v;
        gone = max(gone, s * v * hiddenBy);
        colour += s * v * castColour(c.rgb, lamp.w, l);
    }
    for (int i = 0; i < 16; i++) {
        if (silverLights[i].w <= 0.0) {
            break;
        }
        vec3 d = silverLights[i].xyz + silverCamera - a; // (from the same place the ray starts, or it ends beside the light: stripes)
        float l = heldLight(silverLights[i].w, length(d)), s = l * l * l * l - weak;
        if (s <= 0.0) {
            continue;
        }
        all += s;
#ifdef HELD_RAYS
        float v = seenFrom(a, d, vec3(0.0), plant, silverLights[i].w < 8.0, true); // (what glows faintly goes through)
#else
        float v = 1.0;
        hiddenBy = 0.0;
#endif
        best = max(best, l * v);
        some += s * v;
        gone = max(gone, s * v * hiddenBy);
        colour += s * v * castColour(silverLightColours[i], silverLights[i].w, l);
    }
    // the colours mix by how much of each light gets here, with a little of all of them (what bounces off the walls)
    lampHue = mix(lampHue, (colour + lampHue * all * 0.3) / (some + all * 0.3), k);
    float lit = max(level * mix(mix(mix(0.6 - 0.1 * min(globalLight / 100.0, 1.0), 1.0, plainLight / 100.0), 0.45, aside / all), 1.0, (some - gone) / all), best * sqrt(1.0 - gone / max(some, 0.0001)));
    return 0.03125 + mix(level, min(lit, 15.0), k) / 16.0;
}
