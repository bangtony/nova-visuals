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
    vec2 p = texCoord0;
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
    float back = rail.a * max(0.0, track - fill);
    float alpha = fill + back;
    fragColor = vec4((color * fill + rail.rgb * max(0.0, track - fill)) / max(alpha, 0.001), alpha * vertexColor.a) * ColorModulator;
}
