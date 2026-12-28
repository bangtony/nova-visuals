#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:hollow.glsl>
layout(location=0) out vec4 fragColor;
// The world gets dark and violet, and only the light of the balls stays.
void main() { fragColor=vec4(vec3(0.030,0.010,0.075)*Film.x,Film.x)*Shown.w; }
