#version 120
#include "/common.glsl"
#ifdef HIGH_CLOUDS
uniform sampler2D silverClouds;
uniform vec3 cameraPosition;
uniform float frameTimeCounter;
uniform float rainStrength;

// The game's cloud picture, far larger.
float high(vec2 at) {
    return step(0.5, texture2D(silverClouds, (floor(at) + 0.5) / 256.0).a);
}
#endif
varying vec4 tint;
varying vec3 at;
uniform int isEyeInWater;
uniform float silverSurface;
uniform mat4 gbufferModelViewInverse;
uniform vec3 sunPosition;
uniform vec4 silverDusk;

// The game's own sky, so the game's fog fades the land into exactly this.
void main() {
    gl_FragData[0] = tint;
    if (isEyeInWater == 1) { // through the water up to its surface, as in world.fsh
        float up = normalize(mat3(gbufferModelViewInverse) * at).y;
        float seen = up > 0.0 ? 0.45 * exp(-gl_Fog.density * silverSurface / up) : 0.0;
        gl_FragData[0] = tint.a > 0.999 ? vec4(mix(gl_Fog.color.rgb, tint.rgb, seen), 1.0) : vec4(tint.rgb, tint.a * seen);
    } else if (tint.a > 0.999) { // the dome above and the plane below; not the stars and the sunset
        gl_FragData[0].rgb = mix(tint.rgb, gl_Fog.color.rgb, isEyeInWater == 2 ? 1.0 : clamp((length(at) - gl_Fog.start) * gl_Fog.scale, 0.0, 1.0));
        vec3 dir = normalize(mat3(gbufferModelViewInverse) * at);
        gl_FragData[0].rgb = mix(gl_FragData[0].rgb, horizon(gl_Fog.color.rgb, gl_Fog.color.rgb, dir, mat3(gbufferModelViewInverse) * sunPosition, silverDusk, 0.0), isEyeInWater == 0 ? 1.0 - smoothstep(-0.02, 0.03, dir.y) : 0.0); // below the glow of the sunset, as land there
#ifdef HIGH_CLOUDS
        if (dir.y > 0.05 && isEyeInWater == 0) {
            vec2 p = (cameraPosition.xz + dir.xz / dir.y * 420.0 + vec2(frameTimeCounter * 1.2, 0.0)) / vec2(64.0, 48.0);
            float a = high(p) * (0.55 + 0.45 * high(p * 2.0 + 31.0)); // thinner here and there
            vec3 white = mix(gl_Fog.color.rgb, vec3(bright(gl_Fog.color.rgb)), 0.5);
            gl_FragData[0].rgb = mix(gl_FragData[0].rgb, max(white, gl_FragData[0].rgb), a * 0.32 * (1.0 - highClear / 100.0) / 0.55 * smoothstep(0.05, 0.3, dir.y) * (1.0 - rainStrength));
        }
#endif
    } else if (isEyeInWater == 2) {
        gl_FragData[0].a = 0.0; // nothing shines through lava
    }
}
