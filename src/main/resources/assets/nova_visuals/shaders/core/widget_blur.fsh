#version 330
#extension GL_ARB_separate_shader_objects : require
uniform sampler2D InSampler;
layout(std140) uniform NovaBlur {
    vec4 Params;
    vec4 Taps[26];
};
layout(location=0) in vec2 texCoord;
layout(location=0) out vec4 fragColor;

void main() {
    vec2 axis=Params.xy/vec2(textureSize(InSampler,0));
    vec3 sum=texture(InSampler,texCoord).rgb*Params.z;
    for (int i=0;i<int(Params.w);++i) {
        vec2 d=axis*Taps[i].x;
        sum+=(texture(InSampler,texCoord-d).rgb+texture(InSampler,texCoord+d).rgb)*Taps[i].y;
    }
    fragColor=vec4(sum,1.0);
}
