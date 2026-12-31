// Following a ray through the blocks (McplusCastLight fills the pictures). Used by cast.glsl and the light shafts of lamps (McplusShaderFx).
uniform sampler3D silverBlocks; // 128 blocks each way, wrapping round: 0 nothing, 1 a whole block, 65280 nothing in all of its 4x4x4, else the number of its shape
uniform sampler3D silverShapes; // 16x16x4 shapes of 16 pixels each way: 255 solid, else how many pixels round it are free too

// Does the block picture let a ray from a (0-16 in this block) through before it leaves the block or gets to the pixel goal? first: the lamp is in here; what it is inside of doesn't count.
bool through(vec3 a, vec3 d, vec3 inv, float id, vec3 goal, bool first) {
    vec3 base = vec3(mod(id, 16.0), mod(floor(id / 16.0), 16.0), floor(id / 256.0)) * 16.0;
    a = clamp(a, vec3(0.001), vec3(15.999));
    vec3 cell = floor(a), way = sign(d), up = step(0.0, d);
    for (int i = 0; i < 46; i++) {
        if (cell == goal) {
            return true;
        }
        float r = floor(texture3D(silverShapes, (base + cell + 0.5) / vec3(256.0, 256.0, 64.0)).r * 255.0 + 0.5); // so many pixels round this one are free too
        if (r > 254.0) {
            if (!first || i > 0) {
                return false;
            }
            r = 0.0;
        }
        if (all(lessThanEqual(abs(goal - cell), vec3(r)))) {
            return true;
        }
        vec3 n = (cell - r + up * (r * 2.0 + 1.0) - a) * inv;
        float t = min(n.x, min(n.y, n.z));
        vec3 m = n.x == t ? vec3(1.0, 0.0, 0.0) : n.y == t ? vec3(0.0, 1.0, 0.0) : vec3(0.0, 0.0, 1.0);
        cell = mix(clamp(floor(a + d * t), cell - r, cell + r), cell + way * (r + 1.0), m);
        if (any(lessThan(cell, vec3(0.0))) || any(greaterThan(cell, vec3(15.0)))) {
            break;
        }
    }
    return true;
}

// 1 when nothing is between a and the lamp at a + d, 0 when a block is. A whole block the lamp is in doesn't count, nor the one a is in for plants.
// The ray starts at the lamp: what hides one (a trapdoor or bars round it, the wall it is set in) is mostly close to it, and the ray ends there.
float reach(vec3 a, vec3 d, bool plant) {
    vec3 end = a;
    a += d;
    d = -d - vec3(equal(d, vec3(0.0))) * 0.00001;
    vec3 inv = 1.0 / d, cell = floor(a), goal = floor(end), way = sign(d), by = abs(inv), up = step(0.0, d);
    vec3 next = (cell + up - a) * inv;
    float t = 0.0, light = 1.0;
    for (int i = 0; i < 48; i++) {
        if (t >= 1.0) {
            break;
        }
        vec2 v = texture3D(silverBlocks, (cell + 0.5) / 128.0).rg;
        float id = floor(v.r * 255.0 + 0.5) + floor(v.g * 255.0 + 0.5) * 256.0;
        if (id > 65000.0) { // 4 blocks each way of nothing: over it in one step
            vec3 group = floor(cell / 4.0) * 4.0, n = (group + up * 4.0 - a) * inv;
            t = min(n.x, min(n.y, n.z));
            vec3 m = n.x == t ? vec3(1.0, 0.0, 0.0) : n.y == t ? vec3(0.0, 1.0, 0.0) : vec3(0.0, 0.0, 1.0);
            cell = mix(clamp(floor(a + d * t), group, group + 3.0), group + up * 5.0 - 1.0, m);
            next = (cell + up - a) * inv;
            continue;
        }
        bool last = cell == goal;
        if (id > 0.0 && !(last && plant)) {
            if (id == 1.0 ? i > 0 : !through((a + d * t - cell) * 16.0, d, inv, id, last ? floor((end - cell) * 16.0) : vec3(-99.0), i == 0)) {
                if (id < 768.0) {
                    return 0.0;
                }
                light = id > 1019.0 ? light * 0.25 : max(light * 0.6, min(light, 0.35)); // paintings let a little of it through, grass and flowers more (McplusCastLight.PLANTS)
            }
        }
        if (last) {
            break;
        }
        vec3 m = next.x < next.y && next.x < next.z ? vec3(1.0, 0.0, 0.0) : next.y < next.z ? vec3(0.0, 1.0, 0.0) : vec3(0.0, 0.0, 1.0);
        t = dot(next, m);
        cell += m * way;
        next += m * by;
    }
    return light;
}
