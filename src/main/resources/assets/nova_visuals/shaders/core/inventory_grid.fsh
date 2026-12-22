#version 330
#extension GL_ARB_separate_shader_objects : require
#include <minecraft:dynamictransforms.glsl>

uniform sampler2D Sampler0;
layout(location = 0) in vec2 texCoord0;
layout(location = 1) in vec4 vertexColor;
layout(location = 0) out vec4 fragColor;

// All 36 cells share one continuous coordinate system and one draw.
void main() {
    vec2 size = max(fwidth(texCoord0), vec2(0.001));
    vec2 index = floor((texCoord0 - 9.5) / 33.0);
    // The glass has wider insets than the gap between two cells.
    // Do not let the repeated distance field leak into those insets.
    if (index.x < 0.0 || index.x > 8.0 || index.y < 0.0 || index.y > 3.0) discard;
    vec2 local = texCoord0 - (26.0 + index * 33.0);
    vec2 q = abs(local) - 9.0;
    float distanceToEdge = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - 5.0;
    float aa = max(size.x, size.y);
    float cell = clamp(0.5 - distanceToEdge / aa, 0.0, 1.0);
    float flags = round(vertexColor.a * 255.0);
    float activeSlot = mod(flags, 16.0) - 1.0;
    vec3 ink = flags >= 128.0 ? vec3(0.13, 0.13, 0.21) : vec3(1.0);
    float border = 0.0;
    if (index.y == 3.0 && index.x == activeSlot && activeSlot >= 0.0) {
        float thickness = max(1.6, aa);
        border = 0.78 * clamp(0.5 + (thickness * 0.5 - abs(distanceToEdge - 0.5)) / aa, 0.0, 1.0);
    }
    float fill = cell * 0.04 * (1.0 - border);
    float alpha = fill + border;
    if (alpha <= 0.0) discard;
    fragColor = vec4((ink * fill + vertexColor.rgb * border) / alpha, alpha) * ColorModulator;
}
