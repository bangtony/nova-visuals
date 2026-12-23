#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:target_data.glsl>
layout(location=0) out vec4 ray;
void main() {
    vec2 screen=vec2((gl_VertexIndex<<1)&2,gl_VertexIndex&2)*2.0-1.0;
    ray=sight(screen);
    gl_Position=vec4(screen,0.0,1.0);
}
