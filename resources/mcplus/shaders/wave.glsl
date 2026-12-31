// The wind: p is where the corner is in the world, kind the number from block.properties.
vec3 wave(vec3 p, float kind, bool top) {
#ifdef WAVING
    float t = frameTimeCounter;
    if (kind == 10001.0 && top || kind == 10002.0) {
        float gust = 0.6 + 0.4 * sin(t * 0.7 + p.x * 0.11 + p.z * 0.07);
        vec3 w = vec3(sin(t * 1.9 + p.x * 0.9 + p.z * 0.5 + p.y * 0.4), 0.0, sin(t * 1.6 + p.z * 1.1 - p.x * 0.3 + p.y * 0.5));
        return w * gust * (kind == 10001.0 ? 0.07 : 0.025);
    }
#endif
    return vec3(0.0);
}
