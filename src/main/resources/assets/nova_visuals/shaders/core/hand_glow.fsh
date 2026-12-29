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
uniform sampler2D Previous;
layout(location=0) out vec4 fragColor;

void main() {
    vec2 uv=gl_FragCoord.xy*Pixel.xy;
    float wide=TextureMat[0].x;
    if (wide==0.0) {
        float sum=0.0;
        for (int y=0;y<4;y++) for (int x=0;x<4;x++) sum+=textureLod(Mask,uv+(vec2(x,y)-1.5)*0.25*Pixel.xy,0.0).a;
        fragColor=vec4(sum/16.0,0.,0.,0.);
        return;
    }
    // Linear filtering combines each adjacent pair exactly. Increasing
    // the radius adds taps instead of leaving gaps across a straight edge.
    float sum=textureLod(Mask,uv,0.).r,all=1.;
    float inv=-.5/(wide*wide);
    int radius=int(ceil(3.*wide));
    for (int i=1;i<=radius;i+=2) {
        vec2 x=vec2(i,i+1);
        vec2 w=exp(inv*x*x);
        float pair=w.x+w.y;
        vec2 shift=Pixel.zw*(x.x+w.y/pair);
        sum+=pair*(textureLod(Mask,uv+shift,0.).r+textureLod(Mask,uv-shift,0.).r);
        all+=2.*pair;
    }
    // Keep the live silhouette intact even on a fast sword swing. Only
    // the second channel carries an afterimage, with a faster attack.
    float live=sum/all,history=live,keep=TextureMat[0].y;
    float swept=0.,edge=0.;
    if (keep>0.) {
        vec4 old=textureLod(Previous,uv,0.);
        history=mix(live,old.g,live>old.g?keep*keep:keep);
        // Accumulate the swept area only during a swing. Two decay rates
        // give it a bright moving front and a longer translucent tail.
        if (TextureMat[0].z>.5) {
            float ink=TextureMat[0].z>1.5?smoothstep(.04,.62,live):0.;
            swept=max(ink,old.b*pow(keep,.72));
            edge=max(ink,old.a*keep*keep);
        }
    }
    fragColor=vec4(live,history,swept,edge);
}
