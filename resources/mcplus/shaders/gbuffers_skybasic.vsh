#version 120
varying vec4 tint;
varying vec3 at;

void main() {
    tint = gl_Color;
    at = (gl_ModelViewMatrix * gl_Vertex).xyz;
    gl_Position = ftransform();
}
