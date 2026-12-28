#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:chidori.glsl>
layout(location=0) out vec4 fragColor;
// The world gets dark, and only the two of them and the lightning stay.
void main() { fragColor=vec4(vec3(0.010,0.018,0.050)*Film.x,Film.x)*Shown.w; }
