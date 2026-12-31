// The sky's colour in a direction (world space), for what water mirrors.
uniform vec3 skyColor;
uniform vec3 fogColor;
uniform float rainStrength;
uniform float silverSky;

vec3 sky(vec3 dir, vec3 sun) {
    float up = max(dir.y, 0.0);
    vec3 c = mix(fogColor, skyColor, silverSky * (1.0 - exp(-up * 6.0)));
    float low = clamp(1.0 - abs(sun.y) * 3.0, 0.0, 1.0) * silverSky * (1.0 - rainStrength);
    float near = max(dot(dir, sun), 0.0);
    float glow = low * near * near * near * exp(-abs(dir.y) * 4.0);
    return mix(c, vec3(1.0, 0.55, 0.25), glow * 0.6);
}
