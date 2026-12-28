#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform Projection { mat4 ProjMat; };
#include <nova_visuals:arena.glsl>
layout(location=0) out vec3 own; // the place in the world
layout(location=1) out vec4 clip;
// The lake of the first page of the Studio, one large quad.
void main() {
    int c=gl_VertexIndex%4;
    own=vec3(c==0||c==1?-260.:260.,WATER,c==0||c==3?-260.:12.);
    clip=gl_Position=ProjMat*vec4(turned(own)+arena_.ModelOffset,1.);
}
