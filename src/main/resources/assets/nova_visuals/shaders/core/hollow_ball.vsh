#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:hollow.glsl>
layout(location=0) out vec4 farPoint;
layout(location=1) flat out vec4 depthStep;
layout(location=2) flat out vec4 ball;
layout(location=3) flat out int kind; // 0 blue, 1 red, 2 purple, 3 the burst
// A part of the picture that is sure to hold the whole ball and its light. The rest happens for each pixel.
void main() {
    kind=gl_VertexIndex/4;
    int c=gl_VertexIndex%4;
    vec2 st=vec2(c==1||c==2?1.0:-1.0,c>=2?1.0:-1.0);
    ball=kind==0?Blue:kind==1?Red:kind==2?Core:vec4(Burst.xyz,Burst.w<=0.0?0.0:Fly.w*(0.30+0.70*(1.0-exp(-Burst.w*4.5))));
    gl_Position=vec4(0.0,0.0,-1.0,1.0);
    farPoint=depthStep=vec4(0.0);
    if (ball.w<=0.0 || kind==3 && Burst.w>1.9) return;
    float wide=ball.w*(kind<2?3.2:kind==2?1.7+1.9*exp(-ball.w*2.2):1.6);
    vec4 mid=ToClip*vec4(ball.xyz,1.0);
    vec2 a=vec2(-1.0),b=vec2(1.0);
    if (mid.w<-wide) return;
    if (mid.w>wide*1.15) {
        vec2 at=mid.xy/mid.w,axis=vec2(length(vec3(ToClip[0].x,ToClip[1].x,ToClip[2].x)),length(vec3(ToClip[0].y,ToClip[1].y,ToClip[2].y)));
        vec2 half1=(axis+abs(at))*wide/(mid.w-wide);
        a=clamp(at-half1,-1.0,1.0);
        b=clamp(at+half1,-1.0,1.0);
        if (a.x>=b.x || a.y>=b.y) return;
    }
    vec2 corner=mix(a,b,st*0.5+0.5);
    gl_Position=vec4(corner,0.0,1.0);
    mat4 inv=inverse(ToClip);
    float range=Eye.w;
    farPoint=inv*vec4(corner,1.0-range,1.0);
    depthStep=inv[2]*range;
}
