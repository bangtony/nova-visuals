#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};
uniform sampler2D Scene;
uniform sampler2D WorldDepth;
const int LAMPS=6;
layout(location=0) in vec4 farPoint;
layout(location=1) flat in vec4 depthStep;
layout(location=2) flat in vec4 lamp[LAMPS];
layout(location=8) flat in vec3 hueA;
layout(location=9) flat in vec3 hueB;
layout(location=0) out vec4 fragColor;
#define AMBIENT ModelViewMat[0].w
#define SCALE TextureMat[1].x
#define STRENGTH TextureMat[1].y
#define LIFT TextureMat[1].w
const float REACH=5.6;

vec3 at(vec4 ray,float z) {
    vec4 p=ray+z*depthStep;
    return p.xyz/max(p.w,1e-7);
}
void main() {
    vec4 ax=dFdx(farPoint),ay=dFdy(farPoint);
    ivec2 px=ivec2(gl_FragCoord.xy);
    vec3 p=at(farPoint,texelFetch(WorldDepth,px,0).r),own=p-ModelOffset;
    vec3 c=(own-vec3(0.,LIFT,0.))/SCALE,mid=c-vec3(0.,.7,0.);
    float edge=1.-dot(mid,mid)/(REACH*REACH);
    if(edge<=0.) discard;
    // Wing lamps illuminate the surroundings, never the wearer. Keep the
    // floor below the feet and the normal tint of the other aura styles.
    if(TextureMat[0].w==7. && own.y>.015 && own.y<2.15) {
        edge*=smoothstep(.62,.78,length(own.xz));
        if(edge<=0.) discard;
    }
    edge*=edge;
    // All lamps together are never brighter than this. The sky and far walls leave here.
    float near=max(length(mid)-1.5,0.);
    if(STRENGTH*edge*3.9/(1.+.6*near*near)<.004) discard;

    // The face of the block, from the neighbour that lies on the same surface.
    vec3 r=at(farPoint+ax,texelFetch(WorldDepth,px+ivec2(1,0),0).r)-p,l=p-at(farPoint-ax,texelFetch(WorldDepth,px-ivec2(1,0),0).r);
    vec3 u=at(farPoint+ay,texelFetch(WorldDepth,px+ivec2(0,1),0).r)-p,d=p-at(farPoint-ay,texelFetch(WorldDepth,px-ivec2(0,1),0).r);
    vec3 n=cross(dot(l,l)<dot(r,r)?l:r,dot(d,d)<dot(u,u)?d:u);
    n*=inversesqrt(max(dot(n,n),1e-20));
    if(dot(n,p)>0.) n=-n;

    float hue[LAMPS]=float[LAMPS](hueA.x,hueA.y,hueA.z,hueB.x,hueB.y,hueB.z);
    vec2 sum=vec2(0.);
    for(int k=0;k<LAMPS;k++) {
        vec3 to=lamp[k].xyz-c;
        float q=dot(to,to);
        float w=lamp[k].w*max(dot(n,to)*inversesqrt(max(q,1e-6))*.85+.15,0.)/(1.+.6*q);
        sum+=w*vec2(1.-hue[k],hue[k]);
    }
    // Lit surfaces wash colors out, so the light is a little deeper than the aura.
    vec3 light=ColorModulator.rgb*ColorModulator.rgb*sum.x+TextureMat[0].rgb*TextureMat[0].rgb*sum.y;
    // The player stands in the middle of it and only gets a soft tint.
    float body=(1.-smoothstep(.42,.7,length(own.xz)))*step(.04,own.y)*step(own.y,2.1);
    light*=STRENGTH*edge*(1.-.7*body);
    if(max(light.r,max(light.g,light.b))<.004) discard;

    // The surface keeps its own color. Night light is blue, and that is taken out too.
    vec3 scene=texelFetch(Scene,px,0).rgb;
    vec3 surface=scene/mix(vec3(.80,.88,1.16),vec3(1.),smoothstep(.3,.8,AMBIENT));
    surface/=max(AMBIENT,max(surface.r,max(surface.g,surface.b)));
    fragColor=vec4(surface*(1.-exp(-light))*(1.-.7*scene),0.);
}
