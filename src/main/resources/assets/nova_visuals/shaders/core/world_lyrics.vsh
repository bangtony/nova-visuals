#version 330
#extension GL_ARB_separate_shader_objects : require
#include <minecraft:dynamictransforms.glsl>

layout(std140) uniform Projection { mat4 ProjMat; };

struct Slot {
    vec4 pos;   // xyz = camera-relative world center, w = atlas row index
    vec4 right; // xyz = unit world right basis (negated when viewed from behind), w = half width in blocks
    vec4 up;    // xyz = unit world up basis, w = half height in blocks
    vec4 info;  // x = opacity, y = half UV width, z = focus softness (0 = crisp, 1 = soft), w = unused
};

layout(std140) uniform Lyrics { Slot slots[6]; };

layout(location = 0) out vec2 uv;
layout(location = 1) flat out vec4 vInfo;

void main() {
    Slot s = slots[gl_VertexIndex / 4];
    int i = gl_VertexIndex % 4;
    vec2 corner = vec2(i == 1 || i == 2 ? 1.0 : -1.0, i >= 2 ? -1.0 : 1.0);
    uv = vec2(0.5 + corner.x * s.info.y, i >= 2 ? 1.0 : 0.0);
    vec3 worldPos = s.pos.xyz + s.right.xyz * (corner.x * s.right.w) + s.up.xyz * (corner.y * s.up.w);
    gl_Position = ProjMat * vec4(mat3(ModelViewMat) * worldPos, 1.0);
    vInfo = vec4(s.pos.w, s.info.x, s.info.z, 0.0);
}
