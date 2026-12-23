#version 330
#extension GL_ARB_separate_shader_objects : require
#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>
layout(location=0) in vec3 Position;
layout(location=1) in vec4 Color;
layout(location=2) in vec2 UV0;
layout(location=3) in ivec2 UV1;
layout(location=4) in ivec2 UV2;
layout(location=5) in vec2 UV3;

layout(location=0) out vec2 place;
layout(location=1) flat out vec4 ink;
layout(location=2) flat out ivec2 pieces;
layout(location=3) flat out vec2 shown;
layout(location=4) flat out vec2 grow;

// See IconLayer.Pen: a place on the grid of the icon, the first piece and their number, the ends of the line, the size.
void main() {
    gl_Position=ProjMat*ModelViewMat*vec4(Position,1.);
    place=UV0;
    ink=Color*ColorModulator;
    pieces=UV1;
    shown=vec2(UV2)/32767.;
    grow=UV3;
}
