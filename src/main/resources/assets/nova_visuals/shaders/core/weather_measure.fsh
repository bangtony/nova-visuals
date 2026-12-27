#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:weather.glsl>
uniform sampler2D Scene;
uniform sampler2D WorldDepth;
layout(location=0) out vec4 fragColor;
// Three pixels: the light on something white nearby, the picture of a shader pack at the horizon, and its sky overhead.
float luma(vec3 c) { return dot(c,vec3(0.30,0.59,0.11)); }
void main() {
    int which=int(gl_FragCoord.x);
    vec3 sum=vec3(0.0);
    float all=0.0;
    for (int i=0;i<160;i++) {
        // Spread evenly, and never the same places in two pictures.
        vec2 at=fract(vec2(0.7548777,0.5698403)*float(i)+fract(Eye.w*vec2(7.13,11.7)))*Screen.xy;
        float depth=texelFetch(WorldDepth,ivec2(at),0).r;
        vec3 rel=unproject(at,max(depth,1e-7));
        float far=depth<=0.0?1e4:length(rel),up=rel.y/max(length(rel),1e-6),w;
        if (which==0) w=far>1.6 && far<56.0?1.0:0.0;
        else if (which==1) w=far>150.0?smoothstep(0.30,0.04,abs(up-0.03)):0.0;
        else w=depth<=0.0?smoothstep(0.20,0.55,up):0.0;
        sum+=texelFetch(Scene,ivec2(at),0).rgb*w;
        all+=w;
    }
    if (all<4.0) discard;
    vec3 c=sum/all;
    // How much of the light the blocks around throw back: grass and stone less than half, snow nearly all.
    if (which==0) c=min(mix(vec3(luma(c)),c,0.35*Amount.x)/mix(0.40,0.80,Amount.x),vec3(1.10));
    fragColor=vec4(c,Measure.x);
}
