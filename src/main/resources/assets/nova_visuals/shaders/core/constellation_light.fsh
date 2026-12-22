#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat; // rotation, the fourth row and column carry the values below
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};
uniform sampler2D Scene;
uniform sampler2D WorldDepth;
const int LAMPS=7;
layout(location=0) in vec4 farPoint;
layout(location=1) flat in vec4 depthStep;
layout(location=2) flat in vec4 heart;
layout(location=3) flat in vec4 lamp[LAMPS];
layout(location=0) out vec4 fragColor;

#define BODY ModelViewMat[3].xyz
#define AMBIENT ModelViewMat[0].w
#define BUILD ModelViewMat[2].w
#define STRENGTH TextureMat[1].y
#define REACH TextureMat[3].w

vec3 at(vec4 ray,float z) {
    vec4 p=ray+z*depthStep;
    return p.xyz/max(p.w,1e-7);
}

void main() {
    vec4 ax=dFdx(farPoint),ay=dFdy(farPoint);
    ivec2 px=ivec2(gl_FragCoord.xy);
    vec3 p=at(farPoint,texelFetch(WorldDepth,px,0).r),mid=p-ModelOffset;
    float edge=1.-dot(mid,mid)/(REACH*REACH);
    if(edge<=0.) discard;
    // The face of the block, from the neighbour that lies on the same surface.
    vec3 r=at(farPoint+ax,texelFetch(WorldDepth,px+ivec2(1,0),0).r)-p,l=p-at(farPoint-ax,texelFetch(WorldDepth,px-ivec2(1,0),0).r);
    vec3 u=at(farPoint+ay,texelFetch(WorldDepth,px+ivec2(0,1),0).r)-p,d=p-at(farPoint-ay,texelFetch(WorldDepth,px-ivec2(0,1),0).r);
    vec3 n=cross(dot(l,l)<dot(r,r)?l:r,dot(d,d)<dot(u,u)?d:u);
    n*=inversesqrt(max(dot(n,n),1e-20));
    if(dot(n,p)>0.) n=-n;

    // From here on the body is a post of unit size at the origin. It stands between
    // some of the stars and the ground, but never shades itself.
    vec3 c=(p-BODY)/BUILD;
    float solid=.75*max(clamp(4.*dot(c.xz,c.xz)-.9,0.,1.),step(.86,abs(c.y)));
    vec2 sum=vec2(0.);
    for(int k=0;k<LAMPS;k++) {
        vec3 to=lamp[k].xyz-c;
        float q=dot(to,to),facing=max(dot(n,to)*inversesqrt(q)*.85+.15,0.);
        float t=clamp(-dot(c.xz,to.xz)/(dot(to.xz,to.xz)+1e-4),0.,1.);
        vec3 near=c+to*t;
        float cover=clamp(1.2-5.*dot(near.xz,near.xz),0.,1.)*clamp(3.1-3.*abs(near.y),0.,1.);
        sum+=lamp[k].w*facing*(1.-solid*cover)/(1.+.55*q)*vec2(1.,fract(float(k)*.618034));
    }
    // Lit surfaces wash colors out, so the light is a little deeper than the stars.
    vec3 core=ColorModulator.rgb*ColorModulator.rgb,rim=mix(core,TextureMat[0].rgb,.75);
    vec3 light=core*(sum.x-sum.y)+rim*sum.y;
    if(heart.w>.01) {
        vec3 to=heart.xyz-c;
        float q=dot(to,to);
        light+=heart.w*mix(core,rim,.4)*max(dot(n,to)*inversesqrt(q)*.7+.3,0.)/(1.+.19*q);
    }
    light*=STRENGTH*edge*edge;
    if(max(light.r,max(light.g,light.b))<.004) discard;

    // The surface keeps its own color. The scene has it already darkened by the night.
    vec3 scene=texelFetch(Scene,px,0).rgb;
    // Night light is blue. Take that out too, or golden stars would shine white.
    vec3 surface=scene/mix(vec3(.80,.88,1.16),vec3(1.),smoothstep(.3,.8,AMBIENT));
    surface/=max(AMBIENT,max(surface.r,max(surface.g,surface.b)));
    fragColor=vec4(surface*(1.-exp(-light))*(1.-.7*scene),0.);
}
