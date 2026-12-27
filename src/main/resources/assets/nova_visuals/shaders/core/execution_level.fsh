#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:execution.glsl>
uniform sampler2D Skin;
layout(location=0) out vec4 fragColor;
// The middle of all that was measured, mixed with the light before it. When nobody is in the picture, that one stays.
void main() {
    vec4 sum=vec4(0.0);
    for (int y=0;y<36;y++) for (int x=0;x<64;x++) sum+=texelFetch(Skin,ivec2(x,y),0);
    if (sum.a<0.10) discard;
    vec3 light=sum.rgb/sum.a;
    light=mix(vec3(dot(light,vec3(0.30,0.59,0.11))),light,0.85);
    // The shading of lightAt is a part of what was measured.
    fragColor=vec4(clamp(light/0.82,0.015,1.30),Pack.x);
}
