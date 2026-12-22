#version 330
#extension GL_ARB_separate_shader_objects : require
uniform sampler2D Skin;
layout(location=0) in vec2 uv;
layout(location=1) in float light;
layout(location=0) out vec4 fragColor;
void main() {
    vec4 pixel=texture(Skin,uv);
    if(pixel.a<.05) discard;
    fragColor=vec4(pixel.rgb*light,pixel.a);
}
