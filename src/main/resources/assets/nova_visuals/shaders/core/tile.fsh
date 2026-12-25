#version 330
#extension GL_ARB_separate_shader_objects : require
#include <minecraft:dynamictransforms.glsl>

uniform sampler2D Sampler0;
layout(location = 0) in vec2 texCoord0;
layout(location = 1) in vec4 vertexColor;
layout(location = 0) out vec4 fragColor;

// A small rounded tile on the glass of a widget. The quad spans 0..1, from v = 2 on the tile is a chosen one with an outline.
void main() {
    vec2 size = 1.0 / max(fwidth(texCoord0), vec2(0.000001));
    bool chosen = texCoord0.y > 1.5;
    vec2 p = (vec2(texCoord0.x, chosen ? texCoord0.y - 2.0 : texCoord0.y) - 0.5) * size;
    float least = min(size.x, size.y), radius = least * 0.25;
    vec2 q = abs(p) - size * 0.5 + radius;
    float edge = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - radius;
    float alpha = clamp(0.5 - edge, 0.0, 1.0);
    if (chosen) {
        float line = clamp(0.5 + edge + max(1.5, least * 0.055), 0.0, 1.0);
        alpha *= mix(0.14, 0.92, line);
    }
    alpha *= vertexColor.a;
    if (alpha <= 0.0) discard;
    fragColor = vec4(vertexColor.rgb, alpha) * ColorModulator;
}