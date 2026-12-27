#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:cigar.glsl>
uniform sampler2D Skin;
layout(location=0) in vec4 paint;
layout(location=1) in vec2 uv;
layout(location=2) flat in int kind;
layout(location=3) in float heat;
layout(location=4) flat in vec2 sleeve;
layout(location=0) out vec4 fragColor;
void main() {
    vec4 color=paint;
    if(kind==1) {
        vec4 coat=texture(Skin,uv+sleeve);
        color.rgb*=mix(texture(Skin,uv).rgb,coat.rgb,coat.a);
    }
    fragColor=cigar(kind,color,uv,heat);
    if(fragColor.a<.004) discard;
}
