#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform Projection { mat4 ProjMat; };
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator; // half of the width and height, strength, depth range
    vec3 ModelOffset;    // the middle of the wings, seen from the eye
};
layout(location=0) out vec2 uv;
#ifdef WORLD
layout(location=1) flat out mat4 back;
#endif
void main() {
    vec2 corner=vec2[](vec2(-1.,-1.),vec2(1.,-1.),vec2(1.,1.),vec2(-1.,-1.),vec2(1.,1.),vec2(-1.,1.))[gl_VertexIndex];
    uv=corner*.5+.5;
    gl_Position=ProjMat*vec4(ModelOffset+vec3(corner*ColorModulator.xy,0.),1.);
#ifdef WORLD
    back=inverse(ProjMat);
#endif
}
