#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:voxel.glsl>
layout(location=0) out vec4 clip;
layout(location=1) out vec2 at;     // from the middle, in units of the page
layout(location=2) out float high;  // in the scene
const vec2 CORNER[4]=vec2[4](vec2(-1.,1.),vec2(-1.,-1.),vec2(1.,-1.),vec2(1.,1.));
// A card of the first page of the Studio, a pane of glass in the scene. A little larger than the pane, for its glow.
void main() {
    vec2 c=CORNER[gl_VertexIndex%4];
#ifndef CAST
    c*=1.+90./item_.state.xy;
#endif
    at=c*item_.state.xy;
    vec3 world=(item_.model*vec4(c,0.,1.)).xyz;
    high=world.y;
    clip=gl_Position=seen(world);
}
