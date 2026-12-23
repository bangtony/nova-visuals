#version 330
#extension GL_ARB_separate_shader_objects : require
uniform sampler2D History;
uniform sampler2D Current;
layout(std140) uniform BlurParams {
    vec4 Amount; // x=blend (0..0.92), y=mode (0=Blend,1=Velocity,2=Hybrid,3=Radial), z=samples (4..20), w=radialAmt (0..1)
    vec4 Vel;    // xy=velocity uv offset, z=shutter, w=hasHistory(0/1)
};
layout(location=0) in vec2 uv;
layout(location=0) out vec4 fragColor;

vec3 velocityBlur(vec2 baseUv, vec2 dir, int taps) {
    float span=length(dir);
    if (span<0.00025) return texture(Current,baseUv).rgb;
    vec3 acc=vec3(0.0);
    float total=0.0;
    float denom=max(1.0,float(taps-1));
    for (int i=0;i<20;i++) {
        if (i>=taps) break;
        float t=float(i)/denom-0.5;
        float w=exp(-t*t*3.2);
        vec2 sampleUv=clamp(baseUv+dir*t,vec2(0.001),vec2(0.999));
        acc+=texture(Current,sampleUv).rgb*w;
        total+=w;
    }
    return acc/total;
}

vec3 radialBlur(vec2 baseUv, float amount, int taps) {
    if (amount<0.002) return texture(Current,baseUv).rgb;
    vec2 away=baseUv-vec2(0.5);
    float dist=length(away);
    // Keep the center sharp (crosshair area) and blur harder toward screen edges.
    float edgeMask=smoothstep(0.08,0.65,dist);
    vec2 dir=away*amount*0.11*edgeMask;
    vec3 acc=vec3(0.0);
    float total=0.0;
    float denom=max(1.0,float(taps-1));
    for (int i=0;i<20;i++) {
        if (i>=taps) break;
        float t=float(i)/denom;
        float w=1.0-t*0.55;
        vec2 sampleUv=clamp(baseUv-dir*t,vec2(0.001),vec2(0.999));
        acc+=texture(Current,sampleUv).rgb*w;
        total+=w;
    }
    return acc/total;
}

void main() {
    int mode=int(round(Amount.y));
    int taps=clamp(int(round(Amount.z)),4,20);
    float a=Amount.x;
    bool hasHist=Vel.w>0.5;
    vec3 cur=texture(Current,uv).rgb;
    vec3 outCol=cur;

    if (mode==0) {
        if (hasHist && a>0.01) {
            vec3 prev=texture(History,uv).rgb;
            outCol=mix(cur,prev,a);
        }
    } else if (mode==1) {
        outCol=velocityBlur(uv,Vel.xy,taps);
    } else if (mode==2) {
        vec3 vel=velocityBlur(uv,Vel.xy,taps);
        if (hasHist && a>0.01) {
            vec3 prev=texture(History,uv).rgb;
            outCol=mix(vel,prev,a*0.48);
        } else {
            outCol=vel;
        }
    } else {
        outCol=radialBlur(uv,Amount.w,taps);
    }

    fragColor=vec4(outCol,1.0);
}
