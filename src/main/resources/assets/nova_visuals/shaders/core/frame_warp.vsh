#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};
layout(location=0) out vec2 screen;
layout(location=1) out vec3 source;
void main() {
    screen=vec2((gl_VertexIndex<<1)&2,gl_VertexIndex&2)*2.-1.;
    gl_Position=vec4(screen,0.,1.);
    source=mat3(ModelViewMat)*vec3(screen,1.);
}
