#version 330
#extension GL_ARB_separate_shader_objects : require
#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>
layout(location=0) in vec3 Position;
layout(location=1) in vec4 Color;
layout(location=2) in vec2 UV0;
layout(location=3) in ivec2 UV2;

layout(location=0) out vec2 plane;
layout(location=2) flat out vec4 tint;
layout(location=3) flat out int kind;
layout(location=4) flat out mat3 model;
layout(location=7) flat out float phase;
layout(location=8) flat out int planar;
layout(location=9) flat out vec3 bloom;

void main() {
    gl_Position=ProjMat*ModelViewMat*vec4(Position,1.0);
    kind=UV2.x>>8;
    bloom=vec3(float(UV2.x&255)*0.01,float(UV2.y&511)*0.01,float(UV2.y>>9)/16.0);
    plane=sign(UV0)*bloom.z;
    tint=Color*ColorModulator;
    float angle=mod(abs(UV0.x),8.0)-4.0;
    float pitch=floor(abs(UV0.x)/8.0)/512.0-1.0;
    float pose=mod(abs(UV0.y),8.0);
    phase=floor(abs(UV0.y)/8.0)*(6.28318530718/2048.0);
    planar=pose>6.0?1:0;
    if (planar!=0) {
        model=mat3(1.0);
        return;
    }
    float bank=pose-1.3;
    vec2 heading=vec2(sin(angle),-cos(angle));
    vec3 right=vec3(-heading.y,heading.x,0.0);
    vec3 forward=vec3(heading*cos(pitch),sin(pitch));
    vec3 up=cross(right,forward);
    model=mat3(right*cos(bank)+up*sin(bank),forward,up*cos(bank)-right*sin(bank));
}
