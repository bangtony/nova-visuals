#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:cigar.glsl>
layout(location=0) in vec4 paint;
layout(location=1) in vec2 uv;
layout(location=2) flat in int kind;
layout(location=3) in float heat;
layout(location=0) out vec4 fragColor;
void main() {
    fragColor=cigar(kind,paint,uv,heat);
    if(fragColor.a<.004) discard;
}
