#version 120
#include "/common.glsl"
attribute vec4 mc_Entity;
attribute vec4 mc_midTexCoord;
uniform mat4 shadowModelViewInverse;
uniform vec3 cameraPosition;
uniform float frameTimeCounter;
varying vec2 uv;
varying float alpha;
varying float plant;
#include "/wave.glsl"

void main() {
    uv = (gl_TextureMatrix[0] * gl_MultiTexCoord0).st;
    alpha = gl_Color.a;
    plant = mc_Entity.x == 10001.0 || mc_Entity.x == 10004.0 ? 1.0 : 0.0;
    vec4 view = gl_ModelViewMatrix * gl_Vertex;
    vec3 world = (shadowModelViewInverse * view).xyz;
    view.xyz += mat3(gl_ModelViewMatrix) * wave(world + cameraPosition, mc_Entity.x, gl_MultiTexCoord0.t < mc_midTexCoord.t);
    gl_Position = gl_ProjectionMatrix * view;
    if (mc_Entity.x == 10003.0) {
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0); // light goes through water
    }
}
