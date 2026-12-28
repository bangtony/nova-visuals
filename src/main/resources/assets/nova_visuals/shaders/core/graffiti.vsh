#version 330
#extension GL_ARB_separate_shader_objects : require
#include <minecraft:dynamictransforms.glsl>
layout(std140) uniform Projection { mat4 ProjMat; };
struct Decal { vec4 center; vec4 side; };
layout(std140) uniform Sprays { Decal decals[33]; };
layout(location=0) out vec2 uv;
layout(location=1) flat out vec2 info;

void main() {
    Decal d=decals[gl_VertexIndex/4];
    int i=gl_VertexIndex%4;
    uv=vec2(i==1||i==2?1.:0.,i>=2?1.:0.);
    vec3 n=d.side.xyz;
    vec3 up=n.y==0.?vec3(0.,1.,0.):vec3(0.,0.,-n.y);
    vec3 right=cross(up,n);
    vec3 pos=d.center.xyz+n*.501+(right*(uv.x-.5)+up*(.5-uv.y))*.98;
    gl_Position=ProjMat*vec4(mat3(ModelViewMat)*pos,1.);
    info=vec2(d.center.w,d.side.w);
}
