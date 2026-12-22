#version 330
#extension GL_ARB_separate_shader_objects : require
#include <minecraft:dynamictransforms.glsl>

uniform sampler2D Sampler0;
layout(location = 0) in vec2 texCoord0;
layout(location = 1) in vec4 vertexColor;
layout(location = 0) out vec4 fragColor;

// Integrate the projected area of a screen pixel on the premultiplied atlas.
// Linear interpolation covers two adjacent texels per sample.
void main() {
    vec2 extent = fwidth(texCoord0);
    vec2 footprint = extent * vec2(textureSize(Sampler0, 0));
    int n = int(clamp(ceil(max(footprint.x, footprint.y) * 0.5 - 0.001), 1.0, 4.0));
    vec4 color = vec4(0.0);
    for (int y = 0; y < n; ++y) {
        for (int x = 0; x < n; ++x) {
            vec2 offset = (vec2(x, y) + 0.5) / float(n) - 0.5;
            color += textureLod(Sampler0, texCoord0 + offset * extent, 0.0);
        }
    }
    vec4 tint = vertexColor * ColorModulator;
    fragColor = color * vec4(tint.rgb, 1.0) * (tint.a / float(n*n));
}
