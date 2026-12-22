#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform Projection { mat4 ProjMat; };
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};
layout(location=0) in vec4 Position;
layout(location=1) in vec2 UV0;
layout(location=0) out vec2 local;
layout(location=1) flat out vec4 core;
layout(location=2) flat out vec4 edge;
layout(location=3) flat out vec4 wave;
layout(location=4) flat out vec4 surface;
layout(location=5) out vec4 model;
layout(location=6) flat out float face;

void main() {
    core=ColorModulator;
    edge=TextureMat[0];
    wave=TextureMat[1];
    surface=TextureMat[2];
    // The gallery and the studio have a unit ground plane. In the level vertices are already
    // in block units, relative to the exact (unrounded) point of contact.
    local=Position.xz*(surface.w!=0. ? abs(surface.w) : 1.);
    model=vec4(UV0,Position.y,Position.y+TextureMat[3].x);
    face=Position.w;
    gl_Position=ProjMat*ModelViewMat*vec4(Position.xyz+ModelOffset,1.);
    // Reversed depth. Keep both faces on exactly the same edge in screen space.
    if(surface.w==0.) gl_Position.z+=.000003*gl_Position.w;
}
