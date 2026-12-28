#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:rasengan.glsl>
#include <nova_visuals:room.glsl>
layout(location=0) in vec3 place;
layout(location=1) flat in vec4 look;
layout(location=0) out vec4 fragColor;
void main() {
    fragColor=vec4(Ground.rgb*look.w*(roomLight(look.xyz,Light.rgb,Eye.xyz,Place)+ballLight(place,look.xyz)),1.0);
}
