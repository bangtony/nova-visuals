#version 330
#extension GL_ARB_separate_shader_objects : require
// Takes the noise out of the bounced light and of the rays. Nothing runs over the edges of things.
#include <nova_visuals:scene_light.glsl>
uniform sampler2D Far;
uniform sampler2D Scene;
layout(location=0) out vec4 fragColor;
void main() {
    vec2 one=1./light_.TextureMat[0].xy,at=gl_FragCoord.xy*one;
    float d=textureLod(Far,at,0.).r,all=0.;
    vec4 sum=vec4(0.);
    // 1 2 3 4 3 2 1 in both directions: the numbers of spread() cancel out exactly.
    for (int j=-3;j<=3;j++) for (int i=-3;i<=3;i++) {
        vec2 q=at+vec2(i,j)*one;
        float own=textureLod(Far,q,0.).r,w=float((4-abs(i))*(4-abs(j)))*(exp(-abs(own-d)*20./(1.+d*.35))+1e-5);
        sum+=textureLod(Scene,q,0.)*w;
        all+=w;
    }
    fragColor=sum/all;
}