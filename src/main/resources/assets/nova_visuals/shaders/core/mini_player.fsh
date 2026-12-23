#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};
uniform sampler2D Skin;
layout(location=0) in vec2 uv;
layout(location=1) flat in vec3 normal;
layout(location=2) in float height;
layout(location=0) out vec4 fragColor;
void main() {
    vec4 pixel=texture(Skin,uv);
    if(pixel.a<0.1) discard;
    // The two lights of the game.
    vec3 n=normalize(normal);
    float lit=min(1.0,0.46+0.56*(max(dot(n,normalize(vec3(0.2,1.0,-0.7))),0.0)+max(dot(n,normalize(vec3(-0.2,1.0,0.7))),0.0)));
    fragColor=vec4(pixel.rgb*lit*mix(0.86,1.0,smoothstep(0.0,0.8,height))*ColorModulator.rgb,1.0);
}
