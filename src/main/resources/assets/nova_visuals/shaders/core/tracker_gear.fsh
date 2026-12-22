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

float difference(vec4 a, vec4 b) {
    vec4 delta = abs(a-b);
    return max(max(delta.r,delta.g),max(delta.b,delta.a));
}

// Reconstruct the local edge of a magnified sprite. Four original texels
// meet at each grid point. Connect the most similar diagonal through that
// point, then integrate only the screen pixel straddling the contour.
vec4 sprite(vec2 uv, vec2 stepUV, vec2 pixel, vec2 lo, vec2 hi) {
    vec2 vertex = floor(uv + 0.5);
    vec2 p = uv - vertex;
    vec2 center = texCoord0 - p * stepUV;
    vec2 h = stepUV * 0.5;
    vec4 a = sampleItem(center - h,lo,hi);
    vec4 b = sampleItem(center + vec2(h.x,-h.y),lo,hi);
    vec4 c = sampleItem(center + vec2(-h.x,h.y),lo,hi);
    vec4 d = sampleItem(center + h,lo,hi);
    vec2 aa = max(pixel / stepUV,vec2(0.001));
    vec2 t = clamp(p / aa + 0.5,0.0,1.0);
    vec4 axis = mix(mix(a,b,t.x),mix(c,d,t.x),t.y);
    float ad = difference(a,d), bc = difference(b,c);
    float confidence = smoothstep(0.02,0.24,abs(ad-bc)) * (1.0-smoothstep(0.12,0.44,min(ad,bc)));
    if (confidence == 0.0) return axis;
    if (ad < bc) {
        vec4 swap = a; a = b; b = swap;
        swap = c; c = d; d = swap;
        p.x = -p.x;
    }
    float edge = p.x + p.y;
    float radius = 0.59 * length(aa);
    vec4 bridge = mix(b,c,smoothstep(-0.45,0.45,p.y-p.x));
    vec4 angled = mix(a,bridge,smoothstep(-0.5-radius,-0.5+radius,edge));
    angled = mix(angled,d,smoothstep(0.5-radius,0.5+radius,edge));
    return mix(axis,angled,confidence);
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
    if (zoom >= 1.55) {
        color = sprite((texCoord0-start)/stepUV,stepUV,pixel,lo,hi);
    } else {
        color = area(pixel,texel,lo,hi);
        if (zoom > 1.0) {
            vec4 edge = sprite((texCoord0-start)/stepUV,stepUV,pixel,lo,hi);
            color = mix(color,edge,smoothstep(1.0,1.55,zoom));
        }
    }
    fragColor = color * vertexColor.a * ColorModulator;
}
