#version 330
#extension GL_ARB_separate_shader_objects : require
void main() { gl_Position=vec4(vec2((gl_VertexIndex<<1)&2,gl_VertexIndex&2)*2.0-1.0,0.0,1.0); }
