#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};
layout(std140) uniform Projection { mat4 ProjMat; };

layout(location=0) in vec3 Position;
layout(location=1) in vec2 UV0;
layout(location=2) in vec4 Color;
layout(location=0) out vec2 uv;
layout(location=1) out vec4 tint;
layout(location=2) flat out float phase;
layout(location=3) flat out int mode;

void main() {
    gl_Position=ProjMat*ModelViewMat*vec4(Position,1.0);
    ivec2 code=ivec2(floor((UV0+1.0)*.25));
    uv=UV0-4.0*vec2(code);
    tint=Color;
    mode=code.y&15;
    phase=float(code.x*64+(code.y>>4))*(6.2831853/4096.0);
}
