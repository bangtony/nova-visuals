#version 330
#extension GL_ARB_separate_shader_objects : require

// The terrain shader of the game. New sections move into their place, see ChunkAnimator.

#include <minecraft:fog.glsl>
#include <minecraft:globals.glsl>
#include <minecraft:projection.glsl>
#include <minecraft:sample_lightmap.glsl>
#include <minecraft:terrainglobals.glsl>
#ifndef MULTIDRAW_TERRAIN
    #include <minecraft:chunksection.glsl>
#endif

layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;
layout(location = 2) in vec2 UV0;
layout(location = 3) in ivec2 UV2;
#ifdef MULTIDRAW_TERRAIN
layout(location = 4) in ivec3 ChunkPosition;
layout(location = 5) in float ChunkVisibility;
#endif

#ifndef OIT_ALPHA_ONLY
uniform sampler2D Sampler2;
#endif

layout(location = 0) out float sphericalVertexDistance;
layout(location = 1) out float cylindricalVertexDistance;
layout(location = 2) out vec4 vertexColor;
layout(location = 3) out vec2 texCoord0;
layout(location = 4) out float chunkVisibility;

void main() {
    vec3 corner = vec3(ChunkPosition - CameraBlockPos) + CameraOffset;
    vec3 own = Position;
    chunkVisibility = 1.0;
    int bits = int(ChunkVisibility + 0.5);
    if (bits > 1) {
        int style = bits & 3;
        float way = float(bits >> 7) / 1024.0;
        chunkVisibility = float(bits >> 2 & 31) / 31.0;
        if (style == 0) own.y -= way;
        else if (style == 1) own.y += way;
        else if (style == 2) {
            // From the horizon towards the player.
            vec2 away = corner.xz + 8.0;
            own.xz += away / max(length(away), 1.0) * way;
        } else {
            vec3 middle = vec3(8.0, 0.0, 8.0);
            own = middle + (own - middle) * (1.0 - way / 127.0);
        }
    }
    vec3 pos = own + corner;
    gl_Position = ProjMat * ModelViewMat * vec4(pos, 1.0);

    sphericalVertexDistance = fog_spherical_distance(pos);
    cylindricalVertexDistance = fog_cylindrical_distance(pos);
    #ifndef OIT_ALPHA_ONLY
    vertexColor = Color * sample_lightmap(Sampler2, UV2);
    #else
    vertexColor = Color;
    #endif
    texCoord0 = UV0;
}
