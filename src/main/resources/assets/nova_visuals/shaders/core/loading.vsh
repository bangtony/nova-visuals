#version 330
#extension GL_ARB_separate_shader_objects : require
#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>
layout(location=0) in vec3 Position;
layout(location=1) in vec4 Color;
layout(location=2) in vec2 UV0;
layout(location=3) in ivec2 UV2;

layout(location=0) out vec2 place;
layout(location=1) flat out vec4 accent;
layout(location=2) flat out float seconds;
layout(location=3) flat out vec2 phase;
layout(location=4) flat out float alpha;

void main() {
    gl_Position=ProjMat*ModelViewMat*vec4(Position,1.);
    vec4 color=Color*ColorModulator;
    accent=vec4(color.rgb,1.);
    alpha=color.a;
    // See Loading: 64 seconds in 65536 steps. The bar lies far to the right of everything else.
    seconds=float(UV2.x&0xffff)/1024.;
    int more=UV2.y&0xffff;
    bool bar=UV0.x>8192.;
    place=bar?UV0-vec2(16384.,0.):UV0;
    phase=bar?vec2(float(more>>6)/1023.,2.+float(more&63)/63.):more<32768?vec2(float(more)/32767.*2.,0.):vec2(2.,float(more-32768)/32767.);
}
