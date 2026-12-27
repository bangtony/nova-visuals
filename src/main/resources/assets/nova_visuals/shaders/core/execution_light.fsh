#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:execution.glsl>
uniform sampler2D WorldDepth;
layout(location=0) in vec4 farPoint;
layout(location=1) flat in vec4 depthStep;
layout(location=0) out vec4 fragColor;
// The flash on the blocks around. The picture is multiplied by it, so that every block keeps its color.
void main() {
    vec4 q=farPoint+texelFetch(WorldDepth,ivec2(gl_FragCoord.xy),0).r*depthStep;
    vec3 p=q.xyz/max(q.w,1e-7),to=Muzzle.xyz-p;
    float far=dot(to,to);
    if (far>64.0) discard;
    vec3 n=normalize(cross(dFdx(p),dFdy(p))+1e-9);
    float rim=1.0-far/64.0,s=Right.w*rim*rim*(0.35+0.65*abs(dot(n,to))*inversesqrt(far+1e-4))/(0.30+0.55*far);
    fragColor=vec4(vec3(1.0,0.70,0.38)*s*3.0/max(Light.g,0.25),0.0);
}
