#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:shatter.glsl>
uniform sampler2D Scene;
uniform sampler2D WorldDepth;
layout(location=0) in vec4 farPoint;
layout(location=1) flat in vec4 depthStep;
layout(location=2) flat in vec4 limits;
layout(location=3) flat in vec3 tints[5];
layout(location=8) flat in vec4 across;
layout(location=9) flat in vec4 above;
layout(location=0) out vec4 fragColor;

vec3 at(vec4 ray,float z) {
    vec4 p=ray+z*depthStep;
    return p.xyz/max(p.w,1e-7);
}

// Two things at once: a soft glow in the air around the cracks, and their light on the blocks nearby.
void main() {
    ivec2 px=ivec2(gl_FragCoord.xy);
    vec3 p=at(farPoint,texelFetch(WorldDepth,px,0).r);
    float far=length(p);
    vec3 dir=p/far,middle=Middle.xyz+Offset.xyz;
    vec3 gap=middle-dir*clamp(dot(middle,dir),0.,far),away=p-middle;
    bool misty=dot(gap,gap)<limits.z;
    // The most that can reach this pixel. Less than one step of color is not worth the work below.
    float d=dot(away,away),rim=max(0.,1.-d/(Middle.w*Middle.w)),beside=max(0.,sqrt(d)-limits.y);
    float power=Burst.y*State.y*rim*rim*(1.-.80*State.z);
    bool lit=power*limits.x>.0035*(1.+1.5*beside*beside);
    if(!lit && !misty) discard;

    vec3 result=vec3(0.);
    if(misty) {
        for(int i=0;i<5;i++) {
            vec3 c=Lamps[i].xyz+Offset.xyz,q=c-dir*clamp(dot(c,dir),0.,far);
            float e=exp(-4.5*dot(q,q)),e2=e*e;
            result+=tints[i]*(.17*e+.13*e2*e2*e2);
        }
        result*=Edge.w*State.y*(1.-.45*State.z);
    }
    if(lit) {
        // The face of the block, from the neighbour that lies on the same surface.
        vec3 r=at(farPoint+across,texelFetch(WorldDepth,px+ivec2(1,0),0).r)-p,l=p-at(farPoint-across,texelFetch(WorldDepth,px-ivec2(1,0),0).r);
        vec3 u=at(farPoint+above,texelFetch(WorldDepth,px+ivec2(0,1),0).r)-p,b=p-at(farPoint-above,texelFetch(WorldDepth,px-ivec2(0,1),0).r);
        vec3 n=cross(dot(l,l)<dot(r,r)?l:r,dot(b,b)<dot(u,u)?b:u);
        n*=inversesqrt(max(dot(n,n),1e-20));
        if(dot(n,p)>0.) n=-n;
        vec3 light=vec3(0.),from=Offset.xyz-p;
        for(int i=0;i<5;i++) {
            vec3 to=Lamps[i].xyz+from;
            float s=dot(to,to);
            light+=tints[i]*(max(dot(n,to)*inversesqrt(s+1e-4)*.8+.2,0.)/(1.+1.5*s));
        }
        // The surface keeps its own color. The scene has it already darkened by the night.
        vec3 scene=texelFetch(Scene,px,0).rgb;
        float bright=.12+.88*State.z;
        vec3 surface=scene/mix(vec3(.80,.88,1.16),vec3(1.),smoothstep(.3,.8,bright));
        surface/=max(bright,max(surface.r,max(surface.g,surface.b)));
        result+=surface*(1.-exp(-light*power))*(1.-.7*scene);
    }
    if(max(result.r,max(result.g,result.b))<.003) discard;
    fragColor=vec4(result,0.);
}
