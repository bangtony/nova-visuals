#version 330
#extension GL_ARB_separate_shader_objects : require

layout(location=0) in vec3 Position;
layout(location=1) in vec4 Color;

layout(std140) uniform Projection {
    mat4 ProjMat;
};
layout(std140) uniform ZoneData {
    mat4 ViewMat;
    vec4 Offset;
};

layout(location=0) out vec4 vColor;

void main() {
    vColor=Color;
    vec3 rel=Position+Offset.xyz;
    gl_Position=ProjMat*(ViewMat*vec4(rel,1.0));
}
