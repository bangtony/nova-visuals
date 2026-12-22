#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;  // alpha: how much of the picture stays
    vec3 ModelOffset;
};
layout(location=0) in vec2 texCoord;
layout(location=0) out vec4 fragColor;
void main() { fragColor=vec4(0.,0.,0.,ColorModulator.a); }
