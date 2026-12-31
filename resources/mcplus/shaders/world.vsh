// KIND: 0 plain picture, 1 particles and weather, 2 mobs, chests, the hand, 3 land, 4 water and glass, 5 clouds, 6 glowing eyes, 7 the shine of enchantments
// centroid: at the edge of a face, with MSAA, light and picture are read from inside it, not beside it
#include "/common.glsl"
attribute vec4 mc_Entity;
attribute vec4 mc_midTexCoord;
attribute vec4 silverTint; // coloured light on mobs, chests and the hand
uniform mat4 gbufferModelViewInverse;
uniform vec3 cameraPosition;
uniform vec3 sunPosition;
uniform vec3 shadowLightPosition;
uniform float shadowAngle;
uniform float sunAngle;
uniform float rainStrength;
uniform float silverSky;
uniform float frameTimeCounter;
uniform float silverIntensity;
uniform int silverLightCount;
uniform vec4 silverLights[16]; // from the camera; w: level
uniform vec3 silverLightColours[16];
uniform float silverMark; // 1: only nether portals, to mark them for bloom
invariant gl_Position; // glowing eyes are drawn over the same faces by another program
centroid varying vec2 uv;
centroid varying vec2 light;
centroid varying vec4 tint;
centroid varying vec3 world;
centroid varying vec3 sun;
centroid varying vec3 normal;
centroid varying float sunlit; // how strongly the sun or moon lights this corner
centroid varying float kind;
centroid varying vec3 hue; // the colour of the block light here
centroid varying float glow; // 1: a light itself
#if KIND == 1
centroid varying float particle;
#endif
#ifdef CAST_LIGHT
centroid varying vec3 unmoved; // from the camera, without the wind
#endif
#ifdef MOVES
uniform mat4 gbufferProjection;
uniform mat4 gbufferPreviousProjection;
uniform mat4 gbufferPreviousModelView;
uniform vec3 silverStep; // how far the camera went since the last frame
uniform vec3 silverMoved; // and this mob
varying vec4 nowAt;
varying vec4 thenAt;
#endif
centroid varying vec3 ground; // from the camera, without the wind
#include "/wave.glsl"

void main() {
    uv = (gl_TextureMatrix[0] * gl_MultiTexCoord0).st;
    light = clamp((gl_TextureMatrix[1] * gl_MultiTexCoord1).st, 0.03125, 0.96875);
    tint = gl_Color;
    kind = 0.0;
    glow = 0.0;
    hue = vec3(1.0);
    vec4 view = gl_ModelViewMatrix * gl_Vertex;
    gl_ClipVertex = view; // isometric screenshots cut the world off
    world = (gbufferModelViewInverse * view).xyz;
    sun = normalize(mat3(gbufferModelViewInverse) * sunPosition);
    normal = vec3(0.0, 1.0, 0.0);
#if KIND >= 2 && KIND <= 4
    normal = normalize(mat3(gbufferModelViewInverse) * (gl_NormalMatrix * gl_Normal));
#endif
#if KIND == 3 || KIND == 4
    kind = mc_Entity.x;
    uv = mix(uv, mc_midTexCoord.st, 0.005); // a hair inside the picture, or edges can show a row of the next one
    // the light's colour (red 5, green 6, blue 5 bits; 0: not from a chunk), then dynamic lights, as the game does without shaders
    float c = mod(mc_Entity.w + 65536.0, 65536.0);
    if (c == 1.0) { // (McplusChunkVbo.GLOWS)
        glow = 1.0;
    } else if (c > 0.0 && c < 65535.0) {
        hue = vec3(floor(c / 2048.0) / 31.0, mod(floor(c / 32.0), 64.0) / 63.0, mod(c, 32.0) / 31.0);
        hue = pow(max(hue, vec3(0.001)), vec3(2.0 * silverIntensity));
        hue = mix(vec3(1.0), hue, clamp((light.s * 256.0 - 8.0) / 80.0, 0.0, 1.0)); // the colour fades out with the last of the light
    }
    if (silverLightCount > 0) {
        vec3 power = vec3(2.0 * silverIntensity);
        float block = light.s * 256.0 - 8.0;
        vec3 sum = hue * block;
        float weight = block;
        for (int i = 0; i < 16; i++) {
            if (i >= silverLightCount) {
                break;
            }
            float l = min(heldLight(silverLights[i].w, distance(world, silverLights[i].xyz)), 15.0) * 16.0;
            if (l > 0.0) {
                sum += mix(vec3(1.0), pow(max(silverLightColours[i], vec3(0.001)), power), min(l / 80.0, 1.0)) * l;
                weight += l;
                block = pow(pow(block / 240.0, 6.0) + pow(l / 240.0, 6.0), 1.0 / 6.0) * 240.0; // the larger, without an edge where the lamp takes over
            }
        }
        hue = weight > 0.0 ? sum / weight : vec3(1.0);
        light.s = (min(block, 240.0) + 8.0) / 256.0;
    }
    if (kind == 10001.0) {
        normal = vec3(0.0, 1.0, 0.0);
        tint.rgb *= gl_MultiTexCoord0.t > mc_midTexCoord.t ? 1.0 - 0.12 * ambientOcclusion / 100.0 : 1.0; // darker towards the root
    }
#endif
#if KIND == 2
    hue = silverTint.rgb;
    glow = silverTint.a - 1.0;
#endif
    ground = world;
#if KIND == 1
    particle = silverTint.a - 1.0;
#endif
#ifdef CAST_LIGHT
    unmoved = world;
#endif
#if KIND == 3
    vec3 w = wave(world + cameraPosition, kind, gl_MultiTexCoord0.t < mc_midTexCoord.t);
    world += w;
    view.xyz += mat3(gl_ModelViewMatrix) * w;
#endif
    gl_Position = gl_ProjectionMatrix * view;
#ifdef MOVES
    nowAt = gbufferProjection * view;
    thenAt = gbufferPreviousProjection * (gbufferPreviousModelView * vec4(world + silverStep - silverMoved, 1.0));
#endif
#if KIND == 4
    if (silverMark > 0.5 && kind != 90.0) {
        gl_Position = vec4(0.0, 0.0, 2.0, 1.0); // nowhere
    }
#endif

    sunlit = 0.0;
#if KIND >= 2 && KIND <= 4
    vec3 l = normalize(mat3(gbufferModelViewInverse) * shadowLightPosition);
    float high = smoothstep(0.005, 0.045, shadowAngle) * smoothstep(0.495, 0.455, shadowAngle); // gone at dawn and dusk
    sunlit = clamp(dot(normal, l) * 1.6, 0.0, 1.0) * mix(smoothstep(0.75, 0.93, light.t), smoothstep(0.15, 0.35, light.t), 1.0 - smoothstep(0.55, 0.75, length(world) / shadowDistance)) * high * (1.0 - rainStrength * 0.8) * silverSky;
#endif
}
