#version 330
#extension GL_ARB_separate_shader_objects : require
#include <minecraft:dynamictransforms.glsl>

uniform sampler2D Sampler0;
layout(location = 0) in vec2 texCoord0;
layout(location = 1) in vec4 vertexColor;
layout(location = 0) out vec4 fragColor;

// A single quad covers the track and the moving fill, including a 2-unit fringe.
float capsule(vec2 p, float width, float aa) {
    float radius = min(7.0, width * 0.5);
    vec2 q = abs(p - vec2(width * 0.5, 7.0)) - vec2(width * 0.5, 7.0) + radius;
    float d = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - radius;
    return clamp(0.5 - d / aa, 0.0, 1.0);
}

void main() {
    float band = floor((texCoord0.y + 4.0) / 32.0);
    vec2 p = texCoord0 - vec2(0.0, band * 32.0);
    float width = dot(round(vertexColor.rg * 255.0), vec2(256.0, 1.0)) / 65535.0 * 234.0;
    float aa = max(fwidth(p.y), 0.001);
    float track = capsule(p, 234.0, aa);
    float fill = min(capsule(p, width, aa), min(1.0, width / aa));
    vec3 accent = texelFetch(Sampler0, ivec2(16, 340), 0).rgb;
    float stripe = p.x - p.y * 0.55 - vertexColor.b * 76.0;
    float d = abs(mod(stripe, 76.0) - 38.0) - 18.0;
    float mask = clamp(0.5 - d / max(fwidth(stripe), 0.001), 0.0, 1.0);
    vec3 second = dot(accent, vec3(0.21,0.72,0.07)) > 0.82 ? accent * 0.67 : mix(accent, vec3(1.0), 0.57);
    vec3 color = mix(accent, second, mask) * (1.05 - 0.007 * p.y);
    vec4 rail = texelFetch(Sampler0, ivec2(48, 340), 0);
    vec3 ink = color * fill;
    if (band > 0.0) {
        float end = min(234.0, width + band * (234.0 / 4096.0));
        float total = min(capsule(p, end, aa), min(1.0, end / aa));
        vec3 gold = texelFetch(Sampler0, ivec2(272, 340), 0).rgb;
        vec3 highlight = mix(gold, vec3(1.0, 0.97, 0.68), 0.75);
        ink += mix(gold, highlight, mask) * (1.05 - 0.007 * p.y) * max(0.0, total - fill);
        fill = total;
    }
    float empty = max(0.0, track - fill);
    float alpha = fill + rail.a * empty;
    fragColor = vec4((ink + rail.rgb * empty) / max(alpha, 0.001), alpha * vertexColor.a) * ColorModulator;
}
