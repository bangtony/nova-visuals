#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:sukuna.glsl>
#include <nova_visuals:bend.glsl>
layout(location=0) in vec3 Position; // sixteenths of a block, from the joint of the part, or from the feet of the victim
layout(location=1) in vec2 Uv;
layout(location=2) in vec4 Turned;   // the normal, the part and 64 times the kind, and 8 more kinds for an arm that bends
layout(location=0) out vec2 uv;
layout(location=1) out vec3 at;
layout(location=2) out vec3 place;
layout(location=3) out vec3 normal;
layout(location=4) flat out ivec2 part;
void main() {
    int code=int(Turned.w+0.5),bone=code%64;
    part=ivec2(bone,code/64%8);
    vec4 a=Rows[3*bone],b=Rows[3*bone+1],c=Rows[3*bone+2],p=vec4(Position,1.0);
    place=vec3(dot(a,p),dot(b,p),dot(c,p));
    vec3 n=vec3(dot(a.xyz,Turned.xyz),dot(b.xyz,Turned.xyz),dot(c.xyz,Turned.xyz));
    if (code>=512) {
        // Both halves of an arm have the same x.
        vec4 e=Rows[3*bone+6],f=Rows[3*bone+7],g=Rows[3*bone+8];
        vec3 x=vec3(a.x,b.x,c.x),y=vec3(a.y,b.y,c.y),z=vec3(a.z,b.z,c.z),y2=vec3(e.y,f.y,g.y);
        // Out of the own eyes it begins at the elbow.
        float size=length(x),h=Lines.w>0.5?min(Position.y,-4.6):Position.y;
        n=x*Turned.x+y*Turned.y+z*Turned.z;
        bend(place,n,vec3(e.w,f.w,g.w),-normalize(y),-normalize(y2),-(h+6.0)*length(h>-6.0?y:y2),1.6*size,x*Position.x+z*Position.z);
    }
    normal=n*inversesqrt(max(dot(n,n),1e-12));
    at=Position;
    uv=Uv;
    vec3 seen=place;
    // Its picture in the water lies below it.
    if (Mode.w>0.5) seen.y=2.0*Core.w-seen.y;
    gl_Position=ToClip*vec4(seen,1.0);
}
