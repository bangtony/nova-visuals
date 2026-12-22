#version 330
#extension GL_ARB_separate_shader_objects : require
#include <minecraft:dynamictransforms.glsl>

uniform sampler2D Sampler0;
layout(location = 0) in vec2 texCoord0;
layout(location = 1) in vec4 vertexColor;
layout(location = 0) out vec4 fragColor;

// Smooth the transition across a sprite texel boundary over one screen pixel.
// Never borrow samples from other GUI icons when reducing a sprite.
void main() {
    vec2 dimensions = vec2(textureSize(Sampler0,0));
    vec2 pixel = texCoord0 * dimensions;
    vec2 size = max(fwidth(pixel),vec2(0.001));
    int n = int(clamp(ceil(max(size.x,size.y)*2.0),2.0,5.0));
    vec4 sum = vec4(0.0);
    for (int y=0;y<n;++y) {
        for (int x=0;x<n;++x) {
            vec2 offset = (vec2(x,y)+0.5)/float(n)-0.5;
            vec4 s = texelFetch(Sampler0,ivec2(pixel+offset*size),0);
            sum += vec4(s.rgb*s.a,s.a);
        }
    }
    fragColor = vec4(sum.rgb/max(sum.a,0.001),sum.a/float(n*n))*vertexColor*ColorModulator;
}
