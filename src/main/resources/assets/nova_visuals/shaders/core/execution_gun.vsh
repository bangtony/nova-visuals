#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:execution.glsl>
layout(location=0) in vec3 Position; // sixteenths of a block, from the joint of the part
layout(location=1) in vec2 Uv;
layout(location=2) in vec4 Turned;   // the normal, the part and 32 when it keeps its own color
layout(location=0) out vec2 uv;
layout(location=1) out vec3 at;
layout(location=2) out vec3 place;
layout(location=3) out vec3 normal;
layout(location=4) flat out ivec2 part;
void main() {
    int code=int(Turned.w+0.5),bone=code%32;
    part=ivec2(bone,code/32);
    vec4 a=Rows[3*bone],b=Rows[3*bone+1],c=Rows[3*bone+2],p=vec4(Position,1.0);
    place=vec3(dot(a,p),dot(b,p),dot(c,p));
    normal=vec3(dot(a.xyz,Turned.xyz),dot(b.xyz,Turned.xyz),dot(c.xyz,Turned.xyz))*16.0;
    at=Position;
    uv=Uv;
    gl_Position=ToClip*vec4(place,1.0);
}
