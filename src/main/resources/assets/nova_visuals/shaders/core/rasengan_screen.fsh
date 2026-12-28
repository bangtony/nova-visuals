#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:rasengan.glsl>
layout(location=0) out vec4 fragColor;
uniform sampler2D WorldDepth;
// Over the finished picture of the film: the strokes of speed at its edge while the player runs, and the flash of the blow.
void main() {
    vec2 size=vec2(textureSize(WorldDepth,0)),q=(gl_FragCoord.xy/size*2.0-1.0)*vec2(Up.w,1.0);
    vec4 heart=ToClip*vec4(Ball.w>0.0?Ball.xyz:Contact.xyz,1.0);
    vec2 mid=heart.w>0.05?clamp(heart.xy/heart.w,-0.8,0.8)*vec2(Up.w,1.0):vec2(0.0);
    vec2 d=q-mid;
    float r=length(d),turn=atan(d.y,d.x),beat=floor(Right.w*24.0);
    float a=noise(vec2(turn*26.0+beat*7.7,beat*1.3)),b=noise(vec2(turn*61.0-beat*3.1,beat*2.1)),seam=smoothstep(3.1415,3.05,abs(turn));
    float line=pow(max(a*0.75+b*0.45-0.52,0.0)*2.4,1.5)*smoothstep(0.75+0.55*b,1.75,r)*seam*Sun.w*0.55;
    float flash=Feet.y*exp(-r*r*0.55);
    fragColor=vec4(vec3(0.86,0.96,1.0)*line,line*0.75)+vec4(0.78,0.93,1.05,0.70)*flash;
    fragColor*=Shown.w;
}
