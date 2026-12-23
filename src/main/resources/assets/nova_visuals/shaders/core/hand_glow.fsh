#version 330
#extension GL_ARB_separate_shader_objects : require

// The soft shape of the hands, see HandHighlight. First it is made small, then blurred along both axes.
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat; // [0] how wide the blur is
    vec4 Pixel;      // one pixel of this picture, the way of the blur
    vec3 ModelOffset;
};
uniform sampler2D Mask;
layout(location=0) out float fragColor;

void main() {
    vec2 uv=gl_FragCoord.xy*Pixel.xy;
    float wide=TextureMat[0].x;
    if (wide==0.0) {
        float sum=0.0;
        for (int y=0;y<4;y++) for (int x=0;x<4;x++) sum+=textureLod(Mask,uv+(vec2(x,y)-1.5)*0.25*Pixel.xy,0.0).a;
        fragColor=sum/16.0;
        return;
    }
    // Two pixels with one look.
    float sum=0.0,all=0.0;
    for (int i=-6;i<=6;i++) {
        float at=float(i)*0.5,w=exp(-0.5*at*at);
        sum+=w*textureLod(Mask,uv+Pixel.zw*at*wide,0.0).r;
        all+=w;
    }
    fragColor=sum/all;
}
