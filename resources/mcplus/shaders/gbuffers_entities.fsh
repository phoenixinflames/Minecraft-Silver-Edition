#version 120
#define KIND 2
#ifdef SILVER_MOTION
#define MOVES 1 // also draws how far each pixel moved since the last frame, for the upscaler (the 1 keeps it off the settings page)
/* DRAWBUFFERS:01 */
/*
const int colortex1Format = RG16;
const vec4 colortex1ClearColor = vec4(0.0, 0.0, 0.0, 0.0);
*/
#endif
#include "/world.fsh"
