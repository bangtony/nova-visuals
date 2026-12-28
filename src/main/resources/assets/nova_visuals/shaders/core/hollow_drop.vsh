#version 330
#extension GL_ARB_separate_shader_objects : require
layout(location=0) out vec2 spot;
void main() {
    spot=vec2((gl_VertexIndex<<1)&2,gl_VertexIndex&2)*2.0-1.0;
    gl_Position=vec4(spot,0.0,1.0);
}
