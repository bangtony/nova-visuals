#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform Projection { mat4 ProjMat; };
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};
layout(location=0) in vec3 Position;
layout(location=1) in vec4 Color;
layout(location=2) in vec4 Face;
layout(location=3) in vec4 Look;
layout(location=0) out vec4 color;     // how much of it is shown is in alpha
layout(location=1) out vec4 face;      // the place on the face and its size in blocks
layout(location=2) flat out vec4 look; // fill, outline, width of the outline, light at the outline

void main() {
    color=Color*ColorModulator;
    face=Face;
    look=Look;
    gl_Position=ProjMat*(ModelViewMat*vec4(Position+ModelOffset,1.0));
}
