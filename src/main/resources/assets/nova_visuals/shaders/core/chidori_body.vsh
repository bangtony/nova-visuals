#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:chidori.glsl>
#include <nova_visuals:bend.glsl>
layout(location=0) in vec3 Position; // sixteenths of a block from the joint of the part
layout(location=1) in vec2 Uv;
layout(location=2) in vec4 Turned;   // the normal, the part, 64 for armor, 128 for a whole arm and 256 for a whole leg
layout(location=0) out vec2 uv;
layout(location=1) out vec3 at;
layout(location=2) out vec3 place;
layout(location=3) out vec3 normal;
layout(location=4) flat out int part;
vec3 column(int bone,int i) { return vec3(Rows[3*bone][i],Rows[3*bone+1][i],Rows[3*bone+2][i]); }
void limb(int bone,bool arm) {
    vec3 x=column(bone,0),y=column(bone,1),z=column(bone,2),y2=column(bone+2,1),joint=column(bone+2,3);
    float size=length(x);
    place=vec3(0.0);
    normal=vec3(0.0,1.0,0.0);
    if (size<1e-6) return;
    float h=Position.y;
    // Out of the own eyes an arm begins at the elbow, and that lies below the picture.
    bool begins=arm && bone<12 && Feet.y>0.5 && h>-4.6;
    if (begins) h=-4.6;
    vec3 down=-normalize(y),down2=-normalize(y2);
    // The elbow and the knee are hinges: both halves have the same x.
    normal=x*Turned.x+y*Turned.y+z*Turned.z;
    bend(place,normal,joint,down,down2,-(h+6.0)*length(h>-6.0?y:y2),1.6*size,x*Position.x+z*Position.z);
    if (begins && Light.w>-0.06) place-=vec3(0.0,0.52,0.0)+0.42*Way.xyz;
}
void main() {
    int kind=int(Turned.w+0.5),bone=kind%64;
    part=bone;
    uv=Uv;
    at=Position;
    if (kind>=128) {
        limb(bone,kind<256);
        normal=normalize(normal);
        gl_Position=ToClip*vec4(place,1.0);
        return;
    }
    vec4 a=Rows[3*bone],b=Rows[3*bone+1],c=Rows[3*bone+2],p=vec4(Position,1.0);
    place=vec3(dot(a,p),dot(b,p),dot(c,p));
    vec3 n=vec3(dot(a.xyz,Turned.xyz),dot(b.xyz,Turned.xyz),dot(c.xyz,Turned.xyz));
    normal=n*inversesqrt(max(dot(n,n),1e-12));
    at=Position;
    uv=Uv;
    gl_Position=ToClip*vec4(place,1.0);
}
