#version 400 compatibility
// Snapdragon Game Super Resolution 2 (sgsr2_convert.fs), changed for desktop OpenGL and this game: see "ours".
// https://github.com/SnapdragonGameStudios/snapdragon-gsr
// Copyright (c) 2023-2024, Qualcomm Innovation Center, Inc. All rights reserved.
//
// Redistribution and use in source and binary forms, with or without
// modification, are permitted provided that the following conditions are met:
//
// 1. Redistributions of source code must retain the above copyright notice,
//    this list of conditions and the following disclaimer.
//
// 2. Redistributions in binary form must reproduce the above copyright notice,
//    this list of conditions and the following disclaimer in the documentation
//    and/or other materials provided with the distribution.
//
// 3. Neither the name of the copyright holder nor the names of its contributors
//    may be used to endorse or promote products derived from this software
//    without specific prior written permission.
//
// THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
// AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
// IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
// ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE
// LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
// CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
// SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
// INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
// CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
// ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
// POSSIBILITY OF SUCH DAMAGE.

uniform sampler2D InputDepth;
uniform sampler2D InputVelocity;
uniform mat4 clipToPrevClip;
uniform vec2 renderSize;
uniform vec2 renderSizeRcp;
uniform float cameraFovAngleHor;
#define texCoord gl_TexCoord[0].st

vec2 decodeVelocityFromTexture(vec2 ev) {
    const float inv_div = 1.0f / (0.499f * 0.5f);
    return ev * inv_div - 0.5 * inv_div; // ours: our 0.5 is 0.5
}

void main()
{
    uvec2 InputPos = uvec2(texCoord * renderSize);
    vec2 gatherCoord = texCoord - vec2(0.5) * renderSizeRcp;

    
    // texture gather to find nearest depth
    //      a  b  c  d
    //      e  f  g  h
    //      i  j  k  l
    //      m  n  o  p
    //btmLeft mnji
    //btmRight oplk
    //topLeft  efba
    //topRight ghdc

    vec4 btmLeft = textureGather(InputDepth, gatherCoord, 0);
    vec2 v10 = vec2(renderSizeRcp.x * 2.0f, 0.0);
    vec4 btmRight = textureGather(InputDepth,(gatherCoord+v10), 0);
    vec2 v12 = vec2(0.0, renderSizeRcp.y * 2.0f);
	vec4 topLeft = textureGather(InputDepth,(gatherCoord+v12), 0);
	vec2 v14 = vec2(renderSizeRcp.x * 2.0f, renderSizeRcp.y * 2.0f);
	vec4 topRight = textureGather(InputDepth,(gatherCoord+v14), 0);
	float maxC = min(min(min(btmLeft.z,btmRight.w),topLeft.y),topRight.x);
	float btmLeft4 = min(min(min(btmLeft.y,btmLeft.x),btmLeft.z),btmLeft.w);
	float btmLeftMax9 = min(topLeft.x,min(min(maxC,btmLeft4),btmRight.x));

    float depthclip = 0.0;
    if (maxC < 1.0 - 1.0e-05f)
    {
        float btmRight4 = min(min(min(btmRight.y,btmRight.x),btmRight.z),btmRight.w);
        float topLeft4 = min(min(min(topLeft.y,topLeft.x),topLeft.z),topLeft.w);
        float topRight4 = min(min(min(topRight.y,topRight.x),topRight.z),topRight.w);

        float Wdepth = 0.0;
        float Ksep = 1.37e-05f;
        float Kfov = cameraFovAngleHor;
        float diagonal_length = length(renderSize);
        float Ksep_Kfov_diagonal = Ksep * Kfov * diagonal_length;

		float Depthsep = Ksep_Kfov_diagonal * (1.0 - maxC);
		float EPSILON = 1.19e-07f;
		Wdepth += clamp((Depthsep / (abs(maxC - btmLeft4) + EPSILON)), 0.0, 1.0);
		Wdepth += clamp((Depthsep / (abs(maxC - btmRight4) + EPSILON)), 0.0, 1.0);
		Wdepth += clamp((Depthsep / (abs(maxC - topLeft4) + EPSILON)), 0.0, 1.0);
		Wdepth += clamp((Depthsep / (abs(maxC - topRight4) + EPSILON)), 0.0, 1.0);
        depthclip = clamp(1.0f - Wdepth * 0.25, 0.0, 1.0);
    }

    //refer to ue/fsr2 PostProcessFFX_FSR2ConvertVelocity.usf, and using nearest depth for dilated motion

    vec4 EncodedVelocity = texelFetch(InputVelocity, ivec2(InputPos), 0);

    vec2 motion;
    if (texelFetch(InputDepth, ivec2(InputPos), 0).x < 0.5626) // ours: the hand goes with the camera
    {
        motion = vec2(0.0);
    }
    else if (EncodedVelocity.x > 0.0)
    {
        motion = decodeVelocityFromTexture(EncodedVelocity.xy);
    }
    else
    {
#ifdef REQUEST_NDC_Y_UP
        vec2 ScreenPos = vec2(2.0f * texCoord.x - 1.0f, 1.0f - 2.0f * texCoord.y);
#else
        vec2 ScreenPos = vec2(2.0f * texCoord - 1.0f);
#endif
        vec3 Position = vec3(ScreenPos, btmLeftMax9 * 2.0 - 1.0); // ours: OpenGL's depth;    //this_clip
        vec4 PreClip = clipToPrevClip[3] + ((clipToPrevClip[2] * Position.z) + ((clipToPrevClip[1] * ScreenPos.y) + (clipToPrevClip[0] * ScreenPos.x)));
        vec2 PreScreen = PreClip.xy / PreClip.w;
        motion = Position.xy - PreScreen;
    }
    gl_FragColor = vec4(motion, depthclip, 0.0);

}
