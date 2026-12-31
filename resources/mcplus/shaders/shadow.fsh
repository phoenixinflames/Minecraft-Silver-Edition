#version 120
uniform sampler2D texture;
varying vec2 uv;
varying float alpha;
varying float plant; // grass, crops, flowers: every second pixel lets the sun through, a fainter shadow

void main() {
    if (plant > 0.5 && mod(floor(gl_FragCoord.x) + floor(gl_FragCoord.y), 2.0) < 0.5) {
        discard;
    }
    gl_FragData[0] = vec4(1.0, 1.0, 1.0, texture2D(texture, uv).a * alpha);
}
