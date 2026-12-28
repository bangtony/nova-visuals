#version 330
#extension GL_ARB_separate_shader_objects : require
// From every place rays fly into the picture. Where one of them meets something, its light comes back: sand lights the rocks from
// below, lamps paint the snow. Alpha is how little light reaches corners and gaps.
#include <nova_visuals:scene_light.glsl>
uniform sampler2D Far;
uniform sampler2D Scene;
layout(location=0) out vec4 fragColor;

vec2 large; // the size of the picture itself, see scene_far.fsh
vec3 spot(vec2 at) {
    ivec2 k=clamp(ivec2(at*light_.TextureMat[0].xy),ivec2(0),ivec2(light_.TextureMat[0].xy)-1);
    float d=texelFetch(Far,k,0).r;
    at=middle((vec2(k)+.5)/light_.TextureMat[0].xy,large);
    return vec3((at*2.-1.+light_.ColorModulator.zw)*d*light_.ColorModulator.xy,-d);
}
vec2 screen(vec3 p) { return (p.xy/(-p.z)/light_.ColorModulator.xy-light_.ColorModulator.zw)*.5+.5; }
void main() {
    vec2 at=gl_FragCoord.xy/light_.TextureMat[0].xy,one=1./light_.TextureMat[0].xy;
    large=vec2(textureSize(Scene,0));
    vec3 p=spot(at);
    float d=-p.z,a=spread(gl_FragCoord.xy).x,b=spread(gl_FragCoord.xy).y,ao=1.;
    if (d>75. || d>light_.TextureMat[0].w) {
        fragColor=vec4(0.,0.,0.,1.);
        return;
    }
    vec3 l=p-spot(at-vec2(one.x,0.)),r=spot(at+vec2(one.x,0.))-p,u=p-spot(at-vec2(0.,one.y)),t=spot(at+vec2(0.,one.y))-p;
    // At the edge of the picture there is a neighbor on one side only, see scene_calm.fsh.
    bvec2 less=bvec2(at.x>one.x && (at.x>1.-one.x || abs(l.z)<abs(r.z)),at.y>one.y && (at.y>1.-one.y || abs(u.z)<abs(t.z)));
    vec3 n=normalize(cross(less.x?l:r,less.y?u:t));
    if (dot(n,p)>0.) n=-n;
    // As large is one point here. Gaps between boards that are finer than that would come and go in dashes.
    float point=2.*light_.ColorModulator.y*d*one.y,sum=0.,asked=0.;
    const int MANY=32;
    for (int i=0;i<MANY;i++) {
        // Every second one looks close around, for the edges of blocks, the others look further.
        float reach=i%2==0?.24:1.15,go=(float(i/2)+a)/float(MANY/2),w=a*6.2831853+float(i)*2.39996;
        vec2 off=vec2(cos(w),sin(w))*max(go*go,.02)*reach/(d*2.*light_.ColorModulator.xy);
        // Close to the camera it looks less far, as a whole. Outside of the picture nothing is known, so nothing is asked there.
        vec2 q=at+off*min(1.,.16/max(length(off),1e-5));
        if (q.x<one.x || q.y<one.y || q.x>1.-one.x || q.y>1.-one.y) continue;
        asked+=1.;
        vec3 v=spot(q)-p;
        float len=length(v)+1e-4;
        sum+=max((dot(v,n)-1.5*point)/len-.10-.0005*d/reach,0.)*clamp(1.35-len/reach,0.,1.)*(i%2==0?1.:1.25);
    }
    ao=mix(clamp(1.-sum/max(asked,8.)*2.6,0.,1.),1.,smoothstep(28.,60.,d));
    // The rays. More of them fly along the surface normal than beside it.
    vec3 side=normalize(abs(n.y)<.9?cross(n,vec3(0.,1.,0.)):cross(n,vec3(1.,0.,0.))),over=cross(n,side),light=vec3(0.);
    const int RAYS=8,STEPS=12;
    float longest=min(5.,1.6+d*.22);
    for (int i=0;i<RAYS;i++) {
        float k=(float(i)+b)/float(RAYS),w=(a+float(i)*.618034)*6.2831853,out_=sqrt(k);
        vec3 way=side*cos(w)*out_+over*sin(w)*out_+n*sqrt(max(1.-k,.02));
        for (int s=0;s<STEPS;s++) {
            float f=(float(s)+.35+.65*a)/float(STEPS),go=longest*f*f+.03;
            vec3 q=p+n*.02+way*go;
            if (q.z>-.1) break;
            vec2 c=screen(q);
            if (c.x<0. || c.y<0. || c.x>1. || c.y>1.) break;
            float there=textureLod(Far,c,0.).r,behind=-q.z-there;
            if (behind>.012+point && behind<.25+go*.45) {
                vec3 seen=textureLod(Scene,c,0.).rgb;
                // What is bright gives much more than what is dull.
                light+=seen*seen*(1.2+1.6*max(seen.r,max(seen.g,seen.b)))/(1.+.16*go*go);
                break;
            }
        }
    }
    // One wrong point would be spread over the whole corner of the picture.
    if (!(dot(light,light)<1e6)) light=vec3(0.);
    fragColor=vec4(light/float(RAYS)*smoothstep(75.,40.,d),ao);
}