#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:sukuna.glsl>
layout(location=0) out vec2 uv;
layout(location=1) out vec3 place;
layout(location=2) flat out vec4 look; // the kind, a number of its own, how far it is, how bright
layout(location=3) flat out float slim; // its length in widths
// One cut in the air for every three rows: its middle, its kind with a number of its own, its half as a vector, its width, its time, its light, and 1 when it lies on the water.
const float WIDE=6.0;
void main() {
    int id=gl_VertexIndex/4,c=gl_VertexIndex%4;
    vec2 st=vec2(c==1||c==2?1.0:-1.0,c>=2?1.0:-1.0);
    vec4 a=Cuts[3*id],b=Cuts[3*id+1],m=Cuts[3*id+2];
    float reach=length(b.xyz);
    vec3 way=b.xyz/max(reach,1e-4),to=Eye.xyz-a.xyz,side=m.w>0.5?vec3(0.0,1.0,0.0):to;
    side=cross(way,side);
    side*=inversesqrt(max(dot(side,side),1e-6));
    place=a.xyz+b.xyz*st.x+side*b.w*WIDE*st.y;
    uv=vec2(st.x,st.y*WIDE);
    look=vec4(floor(a.w),fract(a.w),m.x,m.y);
    slim=reach/max(b.w,1e-4);
    vec3 seen=place;
    if (Mode.w>0.5) seen.y=2.0*Core.w-seen.y;
    gl_Position=ToClip*vec4(seen,1.0);
}
