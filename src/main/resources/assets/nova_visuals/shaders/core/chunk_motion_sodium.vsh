#version 330
#extension GL_ARB_separate_shader_objects : require

// The terrain shader of Sodium. New sections move into their place, see ChunkAnimator.

#include <sodium:globals.glsl>
#include <sodium:fog.glsl>
#include <sodium:chunk_vertex.glsl>

layout(location = 0) out vec4 v_Color;
layout(location = 1) out vec2 v_TexCoord;

// Sodium 0.9.4 reads both outputs even without USE_FOG. Older shaders can leave them unused.
layout(location = 2) out vec2 v_FragDistance;
layout(location = 3) out float v_fadeFactor;

uniform isamplerBuffer u_SectionTimeInfo;

#ifdef VULKAN
layout(push_constant) uniform PC {
    vec3 u_RegionOffset;
    int u_CurrentTime;
    uint u_RegionID;
};
#else
uniform vec3 u_RegionOffset;
uniform int u_CurrentTime;
uniform uint u_RegionID;
#endif

#ifndef OIT_ALPHA_ONLY
uniform sampler2D u_LightTex;
#endif

void main() {
    _vert_init();
    vec3 corner = u_RegionOffset + vec3(uvec3(_draw_id) >> uvec3(5u, 0u, 2u) & uvec3(7u, 3u, 7u)) * 16.0 - u_CameraOffset;
    vec3 own = _vert_position;

    // Style, distance and duration, see ChunkAnimator.code.
    int code = int(u_FadePeriodInv + 0.5);
    int style = code & 3;
    int came = texelFetch(u_SectionTimeInfo, int(u_RegionID * 256u + _draw_id)).r;
    float part = came < 0 ? 1.0 : clamp(float(u_CurrentTime - came) / (float(code >> 7) * 100.0), 0.0, 1.0);
    float rest = 1.0 - part;
    float left = rest * rest * rest * (1.0 + 0.6 * part);
    float way = left * float(code >> 2 & 31) * 4.0;
    if (style == 0) own.y -= way;
    else if (style == 1) own.y += way;
    else if (style == 2) {
        // From the horizon towards the player.
        vec2 away = corner.xz + 8.0;
        own.xz += away / max(length(away), 1.0) * way;
    } else {
        vec3 middle = vec3(8.0, 0.0, 8.0);
        own = middle + (own - middle) * (1.0 - left);
    }
    vec3 position = own + corner;
    gl_Position = u_ProjectionMatrix * u_ModelViewMatrix * vec4(position, 1.0);

    v_FragDistance = getFragDistance(position);
    v_fadeFactor = smoothstep(0.0, 0.55, part);
#ifndef OIT_ALPHA_ONLY
    v_Color = _vert_color * texture(u_LightTex, _vert_tex_light_coord);
#else
    v_Color = _vert_color;
#endif
    v_TexCoord = (_vert_tex_diffuse_coord_bias * u_TexCoordShrink) + _vert_tex_diffuse_coord;
}
