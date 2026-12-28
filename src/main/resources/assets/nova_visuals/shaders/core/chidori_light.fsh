#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:chidori.glsl>
uniform sampler2D WorldDepth;
layout(location=0) in vec4 farPoint;
layout(location=1) flat in vec4 depthStep;
layout(location=0) out vec4 fragColor;
// The blue light on everything around. The picture is multiplied by it, so that every block keeps its color.
void main() {
    vec4 q=farPoint+texelFetch(WorldDepth,ivec2(gl_FragCoord.xy),0).r*depthStep;
    vec3 p=q.xyz/max(q.w,1e-7),to=Ball.xyz-p;
    float far=dot(to,to);
    if (far>100.0) discard;
    vec3 n=normalize(cross(dFdx(p),dFdy(p))+1e-9);
    float rim=1.0-far/100.0,s=Power.x*rim*rim*(0.25+0.75*abs(dot(n,to))*inversesqrt(far+1e-4))/(0.60+0.42*far);
    // The night comes over it afterwards, so it has to be brighter by that.
    s*=1.0+5.0*Film.x;
    fragColor=vec4(vec3(0.22,0.58,1.35)*s*1.30/max(Light.g,0.30),0.0);
}
