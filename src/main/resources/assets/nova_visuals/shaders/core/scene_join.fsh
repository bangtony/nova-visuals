#version 330
#extension GL_ARB_separate_shader_objects : require
// Takes the pattern out of the dark corners, and gives every place its bounced light: from the nearest points of the smaller
// picture, as far as they lie in the same plane. So the light ends where a thing ends.
#include <nova_visuals:scene_light.glsl>
uniform sampler2D Far;
uniform sampler2D Scene;  // the corners
uniform sampler2D Coarse; // the distances of the smaller picture
uniform sampler2D Light;
layout(location=0) out vec4 fragColor;
vec3 spot(ivec2 k) {
    k=clamp(k,ivec2(0),ivec2(light_.TextureMat[0].xy)-1);
    float d=texelFetch(Far,k,0).r;
    return vec3(((vec2(k)+.5)/light_.TextureMat[0].xy*2.-1.+light_.ColorModulator.zw)*d*light_.ColorModulator.xy,-d);
}
void main() {
    ivec2 at=ivec2(gl_FragCoord.xy),last=ivec2(light_.TextureMat[0].xy)-1;
    vec3 p=spot(at);
    if (-p.z>75. || -p.z>light_.TextureMat[0].w) {
        fragColor=vec4(0.,0.,0.,1.);
        return;
    }
    vec3 l=p-spot(at-ivec2(1,0)),r=spot(at+ivec2(1,0))-p,u=p-spot(at-ivec2(0,1)),t=spot(at+ivec2(0,1))-p;
    // At the edge of the picture there is a neighbor on one side only. One that does not exist would make a number out of nothing.
    bvec2 less=bvec2(at.x>0 && (at.x==last.x || abs(l.z)<abs(r.z)),at.y>0 && (at.y==last.y || abs(u.z)<abs(t.z)));
    vec3 n=normalize(cross(less.x?l:r,less.y?u:t));
    float tight=1./(.012-.004*p.z),all=0.,sum=0.;
    // How far a place is from the plane: its distance times a number that grows evenly over the picture, minus this.
    vec2 step_=2./light_.TextureMat[0].xy*light_.ColorModulator.xy*n.xy;
    float level=dot(p,n),zero=dot((light_.ColorModulator.zw-1.)*light_.ColorModulator.xy,n.xy)-n.z;
    // 1 2 3 4 3 2 1 in both directions: the numbers of spread() cancel out exactly.
    for (int j=-3;j<=3;j++) for (int i=-3;i<=3;i++) {
        ivec2 q=clamp(at+ivec2(i,j),ivec2(0),last);
        float w=float((4-abs(i))*(4-abs(j)))*exp(-abs(texelFetch(Far,q,0).r*(dot(vec2(q)+.5,step_)+zero)-level)*tight)+1e-5;
        sum+=texelFetch(Scene,q,0).r*w;
        all+=w;
    }
    vec2 size=vec2(textureSize(Light,0)),cell=(vec2(at)+.5)/light_.TextureMat[0].xy*size-.5,part=fract(cell);
    ivec2 from=ivec2(floor(cell)),end=ivec2(size)-1;
    vec3 light=vec3(0.);
    float full=0.;
    for (int i=0;i<16;i++) {
        ivec2 k=ivec2(i&3,i>>2)-1,q=clamp(from+k,ivec2(0),end);
        float d=texelFetch(Coarse,q,0).r;
        vec3 there=vec3(((vec2(q)+.5)/size*2.-1.+light_.ColorModulator.zw)*d*light_.ColorModulator.xy,-d);
        vec2 near_=max(1.-abs(vec2(k)-part)*.5,0.);
        near_*=near_;
        // The closest ones count most, and where none lies in the plane, the one that is as far away.
        float w=near_.x*near_.y*(exp(-abs(dot(there-p,n))*tight)+1e-3/(1.+20.*abs(d+p.z)))+1e-9;
        light+=texelFetch(Light,q,0).rgb*w;
        full+=w;
    }
    fragColor=vec4(light/full,sum/all);
}
