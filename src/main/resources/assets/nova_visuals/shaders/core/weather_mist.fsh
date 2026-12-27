#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:weather.glsl>
uniform sampler2D WorldDepth;
layout(location=0) out vec4 fragColor;   // brightness, opacity, the distance in two numbers

// Four times smaller than the picture. Clumps of snow dust or damp air that the wind takes along.
float thick(vec3 at) {
    float ground=floor0(ivec2(floor(at.xz)));
    if (at.y<ground-0.6) return 0.0;
    float a=noise0((at.xz+vec2(0.62,-0.38)*at.y)/64.0+Drift.xy).r;
    float b=noise0((at.zx+vec2(-0.45,0.70)*at.y)/32.0+Drift.zw).g;
    // The height has a picture of its own. Without it a clump would be a slanted column up to the sky.
    float c=noise0(vec2(at.y/21.0+Drift.z,(at.x-at.z)/57.0+Drift.y)).g;
    float high=max(at.y-ground,0.0),low=exp(-high*0.13);
    float body=a*0.42+b*0.30+c*0.28+0.09*low;
    return smoothstep(0.50,0.67,body)*(0.13+0.87*low);
}
void main() {
    vec2 pixel=floor(gl_FragCoord.xy)*4.0+2.0;
    float depth=texelFetch(WorldDepth,ivec2(min(pixel,Screen.xy-1.0)),0).r;
    vec3 rel=unproject(pixel,max(depth,1e-7));
    float seen=depth<=0.0?1e4:length(rel),reach=mix(110.0,64.0,Wind.w),end=min(seen,reach);
    vec3 ray=normalize(rel);
    // Four neighbours begin at four places. The larger picture mixes them again, see weather_air.fsh.
    ivec2 odd=ivec2(gl_FragCoord.xy)&1;
    float jitter=(float(odd.x^odd.y)*2.0+float(odd.y)+0.5)*0.25;
    // Thin air needs fewer looks than a blizzard.
    int N=Wind.w>0.02?18:10;
    float clear=1.0,bright=0.0,last=0.0;
    for (int i=0;i<N;i++) {
        float t=(float(i)+jitter)/float(N),way=end*t*(0.35+0.65*t);
        float next=end*(float(i)+1.0)/float(N);
        next*=0.35+0.65*(float(i)+1.0)/float(N);
        vec3 at=Eye.xyz+ray*way;
        float d=thick(at)*smoothstep(1.0,6.0,way)*(1.0-smoothstep(reach*0.70,reach,way));
        float kept=exp(-d*Flakes.z*(next-last));
        last=next;
        if (clear<0.01) break;
        // The top of a clump takes the light, its lower side is darker.
        float lit=0.86+0.16*clamp((at.y-Eye.y)*0.10+0.5,0.0,1.0)+0.08*d;
        bright+=clear*(1.0-kept)*lit;
        clear*=kept;
    }
    float veil=1.0-clear,far=clamp(log2(1.0+min(seen,1000.0))/10.0,0.0,1.0)*255.0;
    fragColor=vec4(veil>0.001?clamp(bright/veil*0.8,0.0,1.0):0.75,veil,floor(far)/255.0,fract(far));
}
