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
layout(location=1) in vec2 Sprite;
layout(location=2) in vec4 Tint;
layout(location=3) in vec4 Light;
layout(location=0) out vec2 uv;
layout(location=1) out vec4 tint;
layout(location=2) out vec4 light;     // of lamps, of the sky, shade of the corner, kind of the face
layout(location=3) out vec3 direction; // from the camera
layout(location=4) out vec2 place;     // on the map

void main() {
    // The sky goes along with the camera.
    vec3 at=Light.w>0.9?Position:Position+ModelOffset;
    uv=Sprite;
    tint=Tint;
    light=Light;
    direction=at;
    place=Position.xz;
    gl_Position=ProjMat*vec4(mat3(ModelViewMat)*at,1.0);
}
