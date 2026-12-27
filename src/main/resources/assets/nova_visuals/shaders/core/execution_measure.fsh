#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:execution.glsl>
uniform sampler2D Skin;
uniform sampler2D Scene;
uniform sampler2D WorldDepth;
layout(location=0) in vec2 uv;
layout(location=1) in vec3 at;
layout(location=2) in vec3 place;
layout(location=3) flat in vec3 normal;
layout(location=4) flat in ivec2 part;
layout(location=0) out vec4 fragColor;   // light times its weight, the weight
// A shader pack has drawn the players. What it made of the colors of their skins is its light at this place.
void main() {
    vec4 skin=texture(Skin,uv);
    if (skin.a<0.1) discard;
    vec2 all=vec2(textureSize(Scene,0));
    ivec2 pixel=ivec2(gl_FragCoord.xy/vec2(64.0,36.0)*all);
    float there=texelFetch(WorldDepth,pixel,0).r;
    if (abs(there-gl_FragCoord.z)>0.03*max(there,gl_FragCoord.z)) discard;
    float w=dot(skin.rgb,vec3(0.30,0.59,0.11));
    w*=w;
    if (w<0.012) discard;
    fragColor=vec4(min(texelFetch(Scene,pixel,0).rgb/max(skin.rgb,vec3(0.10)),vec3(1.6))*w,w);
}
