#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform Projection { mat4 ProjMat; };
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};
layout(location=0) out vec4 farPoint;
layout(location=1) flat out vec4 depthStep;
layout(location=2) flat out vec4 haze;
layout(location=3) flat out vec4 horizon;
layout(location=4) flat out vec4 sun;
layout(location=5) flat out vec4 light;
layout(location=6) flat out vec3 eye;
layout(location=7) flat out vec3 air;
layout(location=8) flat out vec3 observer;
void main() {
    vec2 corner=vec2((gl_VertexIndex<<1)&2, gl_VertexIndex&2)*2.0-1.0;
    gl_Position=vec4(corner,0,1);
    // Reversed Z. Unproject on the three vertices, including view bob and FOV.
    observer=ModelViewMat[3].xyz;
    mat4 inv=inverse(ProjMat*mat4(mat3(ModelViewMat)));
    farPoint=inv*vec4(corner,1.0-ColorModulator.w,1.0);
    depthStep=inv[2]*ColorModulator.w;
    haze=TextureMat[0];
    horizon=TextureMat[1];
    sun=TextureMat[2];
    light=TextureMat[3];
    eye=ModelOffset;
    air=ColorModulator.xyz;
}
