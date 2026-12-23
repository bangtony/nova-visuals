#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator; // x: how far the light reaches, in parts of the picture
    vec3 ModelOffset;
};
uniform sampler2D InSampler;
layout(location=0) in vec2 texCoord;
layout(location=0) out vec4 fragColor;
const int TAPS=72;
void main() {
    // A spiral that is denser in the middle: a narrow bright light and a wide faint one.
    vec4 sum=vec4(0.);
    float all=0.;
    for(int i=0;i<TAPS;i++) {
        float t=(float(i)+.5)/float(TAPS),r=pow(t,.8),a=2.39996323*float(i);
        float w=pow(t,.6)*(exp(-r*r*22.)*2.4+exp(-r*r*4.2)*(1.-r));
        vec4 c=texture(InSampler,texCoord+ColorModulator.x*r*vec2(cos(a),sin(a)));
        sum+=w*vec4(c.rgb*c.a,c.a);
        all+=w;
    }
    fragColor=sum/all;
}
