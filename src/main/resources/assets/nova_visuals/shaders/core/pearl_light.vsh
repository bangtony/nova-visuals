#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform Projection { mat4 ProjMat; };
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat; // rotation, the fourth row carries brightness, depth range and spin
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};
layout(location=0) out vec4 farPoint;
layout(location=1) flat out vec4 depthStep;
void main() {
    vec2 corner=vec2((gl_VertexIndex<<1)&2,gl_VertexIndex&2)*2.-1.;
    gl_Position=vec4(corner,0.,1.);
    // Reversed Z, like in constellation_light.vsh.
    mat4 inv=inverse(ProjMat*mat4(mat3(ModelViewMat)));
    farPoint=inv*vec4(corner,1.-ModelViewMat[1].w,1.);
    depthStep=inv[2]*ModelViewMat[1].w;
}
