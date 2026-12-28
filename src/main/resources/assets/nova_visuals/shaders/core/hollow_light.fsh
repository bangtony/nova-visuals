#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:hollow.glsl>
uniform sampler2D WorldDepth;
layout(location=0) in vec4 farPoint;
layout(location=1) flat in vec4 depthStep;
layout(location=0) out vec4 fragColor;
// The light of the balls on everything around. The picture is multiplied by it, so that every block keeps its color.
void main() {
    float depth=texelFetch(WorldDepth,ivec2(gl_FragCoord.xy),0).r;
    // Nobody sees what the smoke hides.
    if (smoked(depth)>=1.0) discard;
    vec4 q=farPoint+depth*depthStep;
    vec3 p=q.xyz/max(q.w,1e-7);
    if (distance(p,Eye.xyz)>220.0) discard;
    vec3 n=normalize(cross(dFdx(p),dFdy(p))+1e-9);
    if (dot(n,Eye.xyz-p)<0.0) n=-n;
    vec3 c=ballLight(p,n);
    // The night comes over it afterwards, so it has to be brighter by that.
    c*=(1.0+3.6*Film.x)*Shown.w*1.25/max(Light.g,0.30);
    if (max(c.r,c.b)<0.006) discard;
    fragColor=vec4(c,0.0);
}
