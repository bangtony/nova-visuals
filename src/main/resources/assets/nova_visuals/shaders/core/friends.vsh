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
layout(location=6) in float LineWidth;

layout(location=0) out vec2 place;
layout(location=1) flat out vec4 ink;
layout(location=2) flat out int kind;
layout(location=3) flat out float hover;
layout(location=4) flat out float light;
layout(location=5) flat out float seconds;
layout(location=6) flat out vec2 pair;
layout(location=7) out vec2 circle;
layout(location=8) flat out float extra;
layout(location=9) out vec2 inside;

// See FriendsPage.Layer for the way the numbers are packed.
void main() {
    gl_Position=ProjMat*ModelViewMat*vec4(Position,1.);
    place=UV0;
    ink=Color*ColorModulator;
    kind=UV1.x&31;
    hover=float(UV1.x>>5&63)/63.;
    light=float(UV1.x>>11&1);
    seconds=float(UV1.y&0xffff)/1024.;
    // In a list the pair is the way to its two ends, in all others it belongs to the whole piece.
    pair=vec2(UV2)/8.;
    inside=(UV1.x>>12&1)==1?vec2(UV2)/8.:vec2(1000.);
    circle=UV3;
    extra=LineWidth;
}
