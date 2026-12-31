#version 120
#extension GL_ARB_shader_texture_lod : enable
#include "/common.glsl"
uniform sampler2D colortex0;
uniform sampler2D silverGlow; // what glows, at half size, with ever smaller copies (McplusShaderFx)
uniform float viewWidth;
uniform float viewHeight;
uniform float sunAngle;
uniform float silverSky;
uniform float silverEye; // how much brighter eyes used to the dark see, in steps of twice as bright
varying vec2 uv;

void main() {
    vec3 c = clamp(texture2D(colortex0, uv).rgb, 0.0, 1.0);
    if (bloom > 0.0) {
        vec3 b = vec3(0.0);
        vec2 px = 2.0 / vec2(viewWidth, viewHeight);
        for (int i = 1; i < 6; i++) { // four samples each, or the small copies' pixels show
            px *= 2.0;
            vec2 o = px * 0.5;
            float l = float(i);
            b += texture2DLod(silverGlow, uv + o, l).rgb + texture2DLod(silverGlow, uv - o, l).rgb
                + texture2DLod(silverGlow, uv + vec2(o.x, -o.y), l).rgb + texture2DLod(silverGlow, uv + vec2(-o.x, o.y), l).rgb;
        }
        b = min(b * bloom / 100.0 * 0.12, 1.0);
        c += b * (1.0 - c);
    }
    float day = max(1.0 - silverSky, smoothstep(-0.12, 0.12, sin(sunAngle * 6.2831853))), light = mix(nightLight, dayLight, day) / 100.0 * exp2(max(silverEye, 0.0)), gamma = mix(nightGamma, dayGamma, day);
    c = light > 1.0 ? 1.0 - pow(1.0 - c, vec3(light)) : c * light; // (brighter without cutting off what is bright already)
    c *= exp2(min(silverEye, 0.0)) / (1.0 - (1.0 - exp2(min(silverEye, 0.0))) * bright(c)); // (used to brightness: all but the brightest a little darker, white stays white)
    c = gamma == 100.0 ? c : pow(c, vec3(100.0 / gamma));
    float sunny = silverSky * smoothstep(-0.12, 0.2, sin(sunAngle * 6.2831853));
    c = mix(vec3(dot(c, vec3(0.299, 0.587, 0.114))), c, 0.8 + 0.006 * float(VIBRANCE) - sunny * (0.03 + 0.16 * (bright(c) - min(c.r, min(c.g, c.b))) / max(bright(c), 0.01))); // stronger colours, softer in daylight
    c = clamp(c, 0.0, 1.0);
    c = mix(c, c * c * (3.0 - 2.0 * c), mix(0.25, 0.2, sunny)); // and a little contrast
    gl_FragColor = vec4(c + grain(gl_FragCoord.xy) / 255.0, 1.0);
}
