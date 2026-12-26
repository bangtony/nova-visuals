#version 330
#extension GL_ARB_separate_shader_objects : require
#include <minecraft:dynamictransforms.glsl>
uniform sampler2D Scene;
layout(location=0) out vec4 fragColor;
void main() {
    ivec2 pixel=ivec2(gl_FragCoord.xy)+ivec2(ColorModulator.xy);
    vec4 sampleValue=texelFetch(Scene,pixel,0);
    // Reversed Z. Only the alpha channel is written in the world pass.
    fragColor=vec4(sampleValue.rgb*ColorModulator.w,step(ColorModulator.z,sampleValue.r));
}
