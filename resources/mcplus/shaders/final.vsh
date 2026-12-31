#version 120
varying vec2 uv;

void main() {
    uv = gl_MultiTexCoord0.st;
    gl_Position = ftransform();
}
