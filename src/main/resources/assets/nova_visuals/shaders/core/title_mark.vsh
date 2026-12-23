#version 330
#extension GL_ARB_separate_shader_objects : require
#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>
layout(location=0) in vec3 Position;
layout(location=1) in vec4 Color;
layout(location=2) in vec2 UV0;
layout(location=3) in ivec2 UV2;

layout(location=0) out vec2 place;
layout(location=1) flat out vec4 accent;
layout(location=2) flat out float seconds;
layout(location=3) flat out float light;
layout(location=4) flat out float version;
layout(location=5) flat out float dyed;

void main() {
    gl_Position=ProjMat*ModelViewMat*vec4(Position,1.);
    place=UV0;
    accent=Color*ColorModulator;
    // See TitleMark: 64 seconds in 65536 steps.
    seconds=float(UV2.x&0xffff)/1024.;
    light=float(UV2.y&1);
    dyed=float(UV2.y>>1&15)/15.;
    version=float(UV2.y>>5);
}
