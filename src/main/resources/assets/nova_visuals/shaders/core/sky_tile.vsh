#version 330
#extension GL_ARB_separate_shader_objects : require
#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>
layout(location=0) in vec3 Position;
layout(location=1) in vec4 Color;
layout(location=2) in vec2 UV0;
layout(location=3) in ivec2 UV2;

layout(location=0) out vec2 place;
layout(location=1) flat out vec4 ink;
layout(location=2) flat out int scene;
layout(location=3) flat out float ticks;
layout(location=4) flat out float seconds;
layout(location=5) flat out float focus;

// See SkyTile.Quad for the way the numbers are packed.
void main() {
    gl_Position=ProjMat*ModelViewMat*vec4(Position,1.);
    vec2 group=floor(UV0/vec2(512.,256.));
    // The room around the picture, see SkyTile.
    place=UV0-group*vec2(512.,256.)-4.;
    scene=int(group.x);
    focus=group.y/63.;
    ink=Color*ColorModulator;
    ticks=float(UV2.x);
    seconds=float(UV2.y&0xffff)/1024.;
}
