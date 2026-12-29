#version 330
#extension GL_ARB_separate_shader_objects : require
#include <minecraft:dynamictransforms.glsl>

uniform sampler2D Sampler0;
layout(location = 0) in vec2 texCoord0;
layout(location = 1) in vec4 vertexColor;
layout(location = 0) out vec4 fragColor;

// Minecraft packs premultiplied item renders next to each other in an atlas.
vec4 sampleItem(vec2 at, vec2 lo, vec2 hi) {
    return textureLod(Sampler0, clamp(at, lo, hi), 0.0);
}

// Average a projected pixel, never the whole icon. For small items this
// integrates the atlas texels instead of dropping thin parts between samples.
vec4 area(vec2 footprint, vec2 texel, vec2 lo, vec2 hi) {
    vec2 span = footprint / texel;
    int n = int(clamp(ceil(max(span.x, span.y) * 0.5), 2.0, 6.0));
    vec4 sum = vec4(0.0);
    for (int y = 0; y < n; ++y) {
        for (int x = 0; x < n; ++x) {
            vec2 offset = (vec2(x,y) + 0.5) / float(n) - 0.5;
            sum += sampleItem(texCoord0 + offset * footprint, lo, hi);
        }
    }
    return sum / float(n*n);
}

// Every pixel of the picture is a plain square, like in the game. Only the
// screen pixel right on the line between two of them holds a part of both,
// and with "hard" it takes one side. What is even stays even: both halves of
// the picture decide a tie the opposite way.
vec4 sprite(vec2 uv, vec2 stepUV, vec2 pixel, vec2 lo, vec2 hi, float grid, float hard) {
    vec2 vertex = floor(uv + 0.5);
    vec2 p = uv - vertex;
    vec2 center = texCoord0 - p * stepUV;
    vec2 h = stepUV * 0.5;
    vec4 a = sampleItem(center - h,lo,hi);
    vec4 b = sampleItem(center + vec2(h.x,-h.y),lo,hi);
    vec4 c = sampleItem(center + vec2(-h.x,h.y),lo,hi);
    vec4 d = sampleItem(center + h,lo,hi);
    vec2 at = p * stepUV / max(pixel,vec2(1e-6));
    vec2 t = clamp(at + 0.5,0.0,1.0);
    vec2 outward = mix(vec2(0.03),vec2(-0.03),lessThan(uv,vec2(grid * 0.5)));
    t = mix(t,step(vec2(0.0),at + outward),hard);
    return mix(mix(a,b,t.x),mix(c,d,t.x),t.y);
}

void main() {
    vec2 texel = 1.0 / vec2(textureSize(Sampler0,0));
    vec2 slot = round(vertexColor.r * 255.0) * texel;
    vec2 start = floor(texCoord0 / slot) * slot;
    vec2 lo = start + texel * 0.5;
    vec2 hi = start + slot - texel * 0.5;
    vec2 pixel = fwidth(texCoord0);
    float grid = round(vertexColor.g * 255.0);
    vec2 stepUV = slot / max(grid,1.0);
    float zoom = grid > 0.0 ? stepUV.x / pixel.x : 0.0;
    vec4 color;
    if (zoom >= 0.999) {
        color = sprite((texCoord0-start)/stepUV,stepUV,pixel,lo,hi,grid,vertexColor.b);
    } else {
        // For a block a little less than the whole pixel: its texture stays as
        // crisp as in the game, and its edges are still smooth.
        color = area(grid > 0.0 ? pixel : pixel * 0.6,texel,lo,hi);
    }
    fragColor = color * vertexColor.a * ColorModulator;
}
