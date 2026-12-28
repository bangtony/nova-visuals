#version 330
#extension GL_ARB_separate_shader_objects : require
// Takes the pattern out of the bounced light and of the rays, and then everything that is finer than light can be. It runs along the
// surface of a thing and never over its edges: a point counts as much as it lies in the plane of the one in the middle.
#include <nova_visuals:scene_light.glsl>
uniform sampler2D Far;
uniform sampler2D Scene;
layout(location=0) out vec4 fragColor;
vec3 spot(ivec2 k) {
    k=clamp(k,ivec2(0),ivec2(light_.TextureMat[0].xy)-1);
    float d=texelFetch(Far,k,0).r;
    return vec3(((vec2(k)+.5)/light_.TextureMat[0].xy*2.-1.+light_.ColorModulator.zw)*d*light_.ColorModulator.xy,-d);
}
void main() {
    ivec2 at=ivec2(gl_FragCoord.xy),last=ivec2(light_.TextureMat[0].xy)-1;
    vec3 p=spot(at);
    vec4 mine=texelFetch(Scene,at,0);
    if (-p.z>75. || -p.z>light_.TextureMat[0].w) {
        fragColor=mine;
        return;
    }
    vec3 l=p-spot(at-ivec2(1,0)),r=spot(at+ivec2(1,0))-p,u=p-spot(at-ivec2(0,1)),t=spot(at+ivec2(0,1))-p;
    // At the edge of the picture there is a neighbor on one side only. One that does not exist would make a number out of nothing.
    bvec2 less=bvec2(at.x>0 && (at.x==last.x || abs(l.z)<abs(r.z)),at.y>0 && (at.y==last.y || abs(u.z)<abs(t.z)));
    vec3 n=normalize(cross(less.x?l:r,less.y?u:t));
    float tight=1./(.012-.004*p.z),all=0.;
    vec4 sum=vec4(0.);
#if WIDE==1
    // 1 2 3 4 3 2 1 in both directions: the numbers of spread() cancel out exactly.
    for (int j=-3;j<=3;j++) for (int i=-3;i<=3;i++) {
        ivec2 q=clamp(at+ivec2(i,j),ivec2(0),last);
        float w=float((4-abs(i))*(4-abs(j)))*exp(-abs(dot(spot(q)-p,n))*tight)+1e-5;
        sum+=texelFetch(Scene,q,0)*w;
        all+=w;
    }
    fragColor=sum/all;
#else
    // 1 2 1, with gaps between the points, each step twice as wide as the one before. The steps before have filled the gaps. The dark corners stay as sharp as they are.
    for (int j=-1;j<=1;j++) for (int i=-1;i<=1;i++) {
        // Nothing is known outside of the picture. A point beyond its edge does not count, instead of the one at the edge many times.
        ivec2 k=at+ivec2(i,j)*WIDE,q=clamp(k,ivec2(0),last);
        float w=float((2-abs(i))*(2-abs(j)))*exp(-abs(dot(spot(q)-p,n))*tight)*(q==k?1.:0.);
        sum+=texelFetch(Scene,q,0)*w;
        all+=w;
    }
    fragColor=vec4(sum.rgb/all,mine.a);
#endif
}
