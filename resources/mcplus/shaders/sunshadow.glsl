// The sun's and the moon's shadows: four maps in one picture, the nearest the finest (McplusShaderWorld.shadows).
uniform sampler2DShadow shadowtex0;
uniform mat4 silverShadow[4]; // from the camera to each map
uniform vec4 silverTexel; // how wide each map's pixels are, in blocks; 0: no map
uniform float silverWhole; // 1: the first map has all of the picture

// 1 where nothing is between a place (from the camera) and the light. n: the face's way out, by: how far off it doesn't count, in blocks.
float sunlight(vec3 at, vec3 n, float by) {
    for (int i = 0; i < 4; i++) {
        float t = i == 0 ? silverTexel.x : i == 1 ? silverTexel.y : i == 2 ? silverTexel.z : silverTexel.w;
        if (t <= 0.0) {
            break;
        }
        vec3 p = (silverShadow[i] * vec4(at + n * (0.03 + 1.5 * t), 1.0)).xyz; // a little off the face, or it would shade itself
        float m = max(abs(p.x), abs(p.y));
        if (m > 0.97) {
            continue; // the next one is wider
        }
        p = p * 0.5 + 0.5;
        p.z -= by / 640.0;
        if (silverWhole < 0.5) {
            p.xy = (p.xy + vec2(mod(float(i), 2.0), floor(float(i) / 2.0))) * 0.5;
        }
#ifdef SOFT_SHADOWS
        float r = 0.8 / shadowMapResolution, q = 0.5 / shadowMapResolution; // (half a pixel: the chequered shadows of plants come out even, see shadow.fsh)
        float s = (shadow2D(shadowtex0, p + vec3(-r, -q, 0.0)).x + shadow2D(shadowtex0, p + vec3(q, -r, 0.0)).x
            + shadow2D(shadowtex0, p + vec3(r, q, 0.0)).x + shadow2D(shadowtex0, p + vec3(-q, r, 0.0)).x) * 0.25;
#else
        float s = shadow2D(shadowtex0, p).x;
#endif
        return i == 3 || silverWhole > 0.5 ? mix(s, 1.0, smoothstep(0.85, 0.97, m)) : s; // beyond the last map: lit
    }
    return 1.0;
}
