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
layout(location=2) in vec4 Tangent;
layout(location=3) in vec2 UV0;
layout(location=4) in float Material;
layout(location=0) out vec3 viewPos;
layout(location=1) out vec3 normal;
layout(location=2) out vec4 tangent;
layout(location=3) out vec2 uv;
layout(location=4) out vec3 local;
layout(location=5) flat out vec4 settings;
layout(location=6) flat out vec2 lightUV;

void main() {
    vec4 p = ModelViewMat * vec4(Position, 1.);
    gl_Position = ProjMat * p;
    mat3 rot = mat3(ModelViewMat);
    viewPos = p.xyz;
    normal = normalize(rot * Normal);
    tangent = vec4(normalize(rot * Tangent.xyz), Tangent.w * sign(determinant(rot)));
    uv = UV0;
    local = Position;
    settings = vec4(ColorModulator.xy,0.,Material);
    lightUV = clamp((ColorModulator.zw + 8.) / 256.,vec2(.03125),vec2(.96875));
}
