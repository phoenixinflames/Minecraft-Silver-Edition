#version 120
varying vec4 tint;

void main() {
    tint = gl_Color;
    gl_Position = ftransform();
    gl_ClipVertex = gl_ModelViewMatrix * gl_Vertex; // isometric screenshots cut the world off
}
