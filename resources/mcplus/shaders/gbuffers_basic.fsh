#version 120
varying vec4 tint;

void main() {
    gl_FragData[0] = tint;
}
