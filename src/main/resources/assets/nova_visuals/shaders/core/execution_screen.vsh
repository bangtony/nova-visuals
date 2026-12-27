#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:execution.glsl>
layout(location=0) out vec2 uv;
layout(location=1) flat out vec4 look; // seed, how far it has run down, seconds, how much of it is left
// A few drops hit the eye itself. They stay at the sides, run down a little and fade.
void main() {
    int id=gl_VertexIndex/4,c=gl_VertexIndex%4;
    vec2 st=vec2(c==1||c==2?1.0:-1.0,c>=2?1.0:-1.0);
    float k=float(id)*3.7+Tilt.y*211.0,a=hash(k+0.5),b=hash(k+31.5),e=hash(k+67.5),f=hash(k+93.5);
    float s=Muzzle.w-0.012-0.17*b*b,stays=1.25+1.1*f;
    float left=Tilt.z*(1.0-smoothstep(stays,stays+1.1,s));
    uv=st;
    look=vec4(0.0);
    gl_Position=vec4(0.0,0.0,-1.0,1.0);
    if (Muzzle.w<=0.0 || s<=0.0 || left<=0.0) return;
    // Many small ones and hardly any large one.
    float size=0.026+0.045*a+0.22*a*a*a*a*a;
    vec2 at;
    if (e<0.76) at=vec2((id%2==0?-1.0:1.0)*mix(0.66,0.99,sqrt(b)),mix(-0.80,0.97,f));
    else at=vec2(mix(-0.80,0.80,b),(e<0.90?1.0:-1.0)*mix(0.80,1.0,f));
    at+=sign(at)*vec2(abs(at.x)>0.6?0.35*size:0.0,abs(at.y)>0.75?0.35*size:0.0);
    // It arrives with a blow and is flat at once.
    float grown=size*(0.45+0.55*(1.0-exp(-s*34.0)));
    float run=fract(a*17.0)<0.5?(0.8+3.2*f)*(1.0-exp(-max(0.0,s-0.12)*0.75)):0.0;
    if (st.y<0.0) uv.y=-1.0-run;
    look=vec4(a*53.0+b*17.0,run,s,left);
    gl_Position=vec4(at.x+st.x*grown/abs(Tilt.w),(at.y+uv.y*grown)*sign(Tilt.w),0.5,1.0);
}
