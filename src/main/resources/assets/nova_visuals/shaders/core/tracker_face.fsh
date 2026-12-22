#version 330
#extension GL_ARB_separate_shader_objects : require
#include <minecraft:dynamictransforms.glsl>

uniform sampler2D Sampler0;
layout(location = 0) in vec2 texCoord0;
layout(location = 1) in vec4 vertexColor;
layout(location = 0) out vec4 fragColor;

// Filter just the screen pixel crossing a skin texel boundary. Preserve
// solid pixel-art interiors and clamp both layers to the head UV region.
vec4 skin(vec2 uv, vec2 origin, vec2 extent) {
    vec2 size = vec2(textureSize(Sampler0, 0));
    vec2 lo = round(origin * size);
    vec2 hi = round((origin + 0.125) * size) - 1.0;
    vec2 at = uv * size;
    vec2 edge = round(at);
    vec2 t = clamp((at - edge) / max(extent * size, vec2(0.001)) + 0.5, 0.0, 1.0);
    ivec2 a = ivec2(clamp(edge - 1.0, lo, hi));
    ivec2 b = ivec2(clamp(edge, lo, hi));
    vec4 c0 = texelFetch(Sampler0, a, 0);
    vec4 c1 = texelFetch(Sampler0, ivec2(b.x, a.y), 0);
    vec4 c2 = texelFetch(Sampler0, ivec2(a.x, b.y), 0);
    vec4 c3 = texelFetch(Sampler0, b, 0);
    c0.rgb *= c0.a; c1.rgb *= c1.a; c2.rgb *= c2.a; c3.rgb *= c3.a;
    return mix(mix(c0, c1, t.x), mix(c2, c3, t.x), t.y);
}

void main() {
    bool hat = texCoord0.x > 0.5;
    vec2 base = texCoord0 - vec2(hat ? 0.5 : 0.0, 0.0);
    vec2 p = base * 8.0 - vec2(1.5);
    vec2 q = abs(p) - vec2(0.345);
    float distanceToEdge = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - 0.135;
    float coverage = clamp(0.5 - distanceToEdge / max(fwidth(distanceToEdge), 0.0001), 0.0, 1.0);
    vec2 extent = fwidth(texCoord0);
    vec4 face = skin(base, vec2(0.125), extent);
    if (hat) {
        vec4 overlay = skin(texCoord0, vec2(0.625,0.125), extent);
        face = overlay + face * (1.0 - overlay.a);
    }
    face.rgb /= max(face.a, 0.001);
    fragColor = vec4(face.rgb, coverage * face.a * vertexColor.a) * ColorModulator;
}
