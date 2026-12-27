#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:execution.glsl>
layout(location=0) out vec4 farPoint;
layout(location=1) flat out vec4 depthStep;
void main() {
    vec2 corner=vec2((gl_VertexIndex<<1)&2,gl_VertexIndex&2)*2.0-1.0;
    gl_Position=vec4(corner,0.0,1.0);
    // Reversed depth.
    mat4 inv=inverse(ToClip);
    float range=Eye.w;
    farPoint=inv*vec4(corner,1.0-range,1.0);
    depthStep=inv[2]*range;
}
