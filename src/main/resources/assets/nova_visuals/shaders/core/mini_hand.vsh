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
layout(location=1) in vec3 Normal;
layout(location=2) in vec4 Color;
layout(location=0) out vec4 color;

void main() {
    gl_Position=ProjMat*(ModelViewMat*vec4(Position,1.0));
    // The two lights of the game.
    vec3 n=normalize(mat3(ModelViewMat)*Normal);
    float light=min(1.0,0.4+0.6*max(0.0,dot(n,normalize(vec3(0.2,1.0,0.7))))+0.6*max(0.0,dot(n,normalize(vec3(-0.2,1.0,-0.7)))));
    color=vec4(Color.rgb*light*ColorModulator.rgb,Color.a);
}
