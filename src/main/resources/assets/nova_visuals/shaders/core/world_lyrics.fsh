#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D Text;

layout(location = 0) in vec2 uv;
layout(location = 1) flat in vec4 vInfo;
layout(location = 0) out vec4 fragColor;

const float ROWS = 6.0;

vec4 sampleRow(vec2 baseUv, float vMin, float vMax) {
    return textureLod(Text, vec2(clamp(baseUv.x, 0.001, 0.999), clamp(baseUv.y, vMin, vMax)), 0.0);
}

// Crisp rotated-grid supersampling when settled; smooth 9-tap circular Gaussian defocus on fade-in.
void main() {
    float alpha = vInfo.y;
    if (alpha <= 0.002) discard;

    float cell = vInfo.x;
    float soft = vInfo.z;
    vec2 texSize = vec2(textureSize(Text, 0));
    vec2 invTex = 1.0 / texSize;

    float vMin = (cell + 0.015) / ROWS;
    float vMax = (cell + 0.985) / ROWS;
    vec2 baseUv = vec2(uv.x, (cell + uv.y) / ROWS);
    vec2 du = dFdx(baseUv);
    vec2 dv = dFdy(baseUv);
    float footprint = max(length(du * texSize), length(dv * texSize));

    vec4 color;
    if (soft > 0.01) {
        vec2 r = invTex * (soft * 4.5);
        vec2 d = r * 0.62;
        color  = sampleRow(baseUv, vMin, vMax) * 0.24;
        color += sampleRow(baseUv + vec2( d.x,  d.y), vMin, vMax) * 0.11;
        color += sampleRow(baseUv + vec2(-d.x,  d.y), vMin, vMax) * 0.11;
        color += sampleRow(baseUv + vec2( d.x, -d.y), vMin, vMax) * 0.11;
        color += sampleRow(baseUv + vec2(-d.x, -d.y), vMin, vMax) * 0.11;
        color += sampleRow(baseUv + vec2( r.x,  0.0), vMin, vMax) * 0.08;
        color += sampleRow(baseUv + vec2(-r.x,  0.0), vMin, vMax) * 0.08;
        color += sampleRow(baseUv + vec2( 0.0,  r.y), vMin, vMax) * 0.08;
        color += sampleRow(baseUv + vec2( 0.0, -r.y), vMin, vMax) * 0.08;
    } else if (footprint > 1.15) {
        // 4-tap RGSS prevents aliasing shimmer as text recedes in 3D space.
        vec2 o1 = du * 0.375 + dv * 0.125;
        vec2 o2 = du * -0.125 + dv * 0.375;
        color = (
            sampleRow(baseUv + o1, vMin, vMax) +
            sampleRow(baseUv - o1, vMin, vMax) +
            sampleRow(baseUv + o2, vMin, vMax) +
            sampleRow(baseUv - o2, vMin, vMax)
        ) * 0.25;
    } else {
        color = sampleRow(baseUv, vMin, vMax);
    }

    if (color.a * alpha <= 0.002) discard;
    fragColor = color * alpha;
}
