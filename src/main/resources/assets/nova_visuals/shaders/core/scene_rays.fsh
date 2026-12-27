#version 330
#extension GL_ARB_separate_shader_objects : require
#extension GL_ARB_gpu_shader5 : require
// How much of the air in front of a place the sun shines through: rays between leaves and branches.
#include <nova_visuals:scene_light.glsl>
#include <nova_visuals:sunlight.glsl>
uniform sampler2D Far;
layout(location=0) out vec4 fragColor;
void main() {
    vec2 at=gl_FragCoord.xy/light_.TextureMat[0].xy;
    float d=textureLod(Far,at,0.).r,a=spread(gl_FragCoord.xy).x,sun=0.;
    vec3 way=vec3((at*2.-1.+light_.ColorModulator.zw)*light_.ColorModulator.xy,-1.);
    const int STEPS=36;
    for (int i=0;i<STEPS;i++) {
        vec4 q=vec4(way*min(d,22.)*((float(i)+a)/float(STEPS))-light_.ModelOffset,1.);
        vec3 k=vec3(dot(light_.ModelViewMat[1],q),dot(light_.ModelViewMat[2],q),dot(light_.ModelViewMat[3],q));
        sun+=k.x<0. || k.y<0. || k.x>1. || k.y>1.?1.:step(textureLod(Shadow,k.xy,0.).r,k.z+.0003);
    }
    fragColor=vec4(sun/float(STEPS),0.,0.,1.);
}