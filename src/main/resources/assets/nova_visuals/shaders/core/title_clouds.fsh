#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};
layout(location=0) in vec2 texCoord;
layout(location=0) out vec4 fragColor;

// A picture that is drawn only once, with all the detail that would cost too much in every frame. It has no color yet, each channel is
// one kind of matter. title_sky.fsh lets it flow along the Milky Way.

float hash(vec2 p) {
    vec3 q=fract(p.xyx*.1031);
    q+=dot(q,q.yzx+33.33);
    return fract((q.x+q.y)*q.z);
}
float noise(vec2 p) {
    vec2 i=floor(p),f=p-i;
    f=f*f*f*(f*(f*6.-15.)+10.);
    return mix(mix(hash(i),hash(i+vec2(1.,0.)),f.x),mix(hash(i+vec2(0.,1.)),hash(i+1.),f.x),f.y);
}
const mat2 NEXT=mat2(1.6,1.2,-1.2,1.6);
float fbm(vec2 p,int octaves) {
    float v=0.,a=.5;
    for (int i=0;i<octaves;i++) {
        v+=a*noise(p);
        p=NEXT*p+3.1;
        a*=.5;
    }
    return v;
}
/** Thin bright threads instead of round spots. */
float threads(vec2 p,int octaves) {
    float v=0.,a=.5,last=1.;
    for (int i=0;i<octaves;i++) {
        float n=1.-abs(2.*noise(p)-1.);
        n*=n;
        v+=a*n*last;
        last=clamp(n*1.6,0.,1.);
        p=NEXT*p+5.7;
        a*=.5;
    }
    return v;
}
/** R clouds, G young stars in them, B dark dust, A broad soft veils. */
void main() {
    vec2 p=texCoord*vec2(3.,2.)*1.5+5.;
    vec2 a=vec2(fbm(p*1.1+1.7,5),fbm(p*1.1+9.2,5)),b=vec2(fbm(p*1.9+2.6*a+4.1,5),fbm(p*1.9+2.6*a+8.3,5));
    float cloud=fbm(p*2.1+2.1*b,7),grain=fbm(p*19.+3.,4);
    float young=pow(smoothstep(.50,.80,fbm(p*6.5+1.4*b+5.,6)),1.7);
    float dust=smoothstep(.30,.66,threads(p*1.7+1.5*a+2.,7)*.75+.35*b.y);
    fragColor=vec4(smoothstep(.30,.80,cloud)*(.74+.52*grain),young,dust,smoothstep(.25,.75,fbm(p*.9+1.2*a+20.,5)));
}