#version 330
#extension GL_ARB_separate_shader_objects : require
// From every place rays fly into the picture. Where one of them meets something, its light comes back: sand lights the rocks from
// below, lamps paint the snow. Alpha is how much of the air in front of a place the sun shines through: rays between leaves and branches.
// Both are soft everywhere, so a point here is as large as four of the picture, see scene_join.fsh. With LIGHT or AIR it is only the one of them.
#include <nova_visuals:scene_light.glsl>
uniform sampler2D Shadow;
uniform sampler2D Fine; // the distances once more, twice as fine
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
void main() {
    vec2 at=gl_FragCoord.xy/light_.TextureMat[0].xy,one=1./light_.TextureMat[0].xy;
    large=vec2(textureSize(Scene,0));
    vec3 p=spot(at);
    float d=-p.z,a=spread(gl_FragCoord.xy).x,b=spread(gl_FragCoord.xy).y,sun=0.;
#ifndef LIGHT
    const int LOOKS=36;
    vec3 look=vec3((at*2.-1.+light_.ColorModulator.zw)*light_.ColorModulator.xy,-1.)*min(d,22.)/float(LOOKS);
    // The way through the air is also a straight line in the shadows.
    vec4 start=vec4(look*a-light_.ModelOffset,1.),on=vec4(look,0.);
    vec3 k0=vec3(dot(light_.ModelViewMat[1],start),dot(light_.ModelViewMat[2],start),dot(light_.ModelViewMat[3],start)),
            k1=vec3(dot(light_.ModelViewMat[1],on),dot(light_.ModelViewMat[2],on),dot(light_.ModelViewMat[3],on));
    for (int i=0;i<LOOKS;i++) {
        vec3 k=k0+k1*float(i);
        sun+=k.x<0. || k.y<0. || k.x>1. || k.y>1.?1.:step(textureLod(Shadow,k.xy,0.).r,k.z+.0003);
    }
    sun/=float(LOOKS);
#endif
#ifdef AIR
    fragColor=vec4(sun);
#else
    if (d>75. || d>light_.TextureMat[0].w) {
        fragColor=vec4(0.,0.,0.,sun);
        return;
    }
    vec3 l=p-spot(at-vec2(one.x,0.)),r=spot(at+vec2(one.x,0.))-p,u=p-spot(at-vec2(0.,one.y)),t=spot(at+vec2(0.,one.y))-p;
    // At the edge of the picture there is a neighbor on one side only, see scene_calm.fsh.
    bvec2 less=bvec2(at.x>one.x && (at.x>1.-one.x || abs(l.z)<abs(r.z)),at.y>one.y && (at.y>1.-one.y || abs(u.z)<abs(t.z)));
    vec3 n=normalize(cross(less.x?l:r,less.y?u:t));
    if (dot(n,p)>0.) n=-n;
    // As large is one point of the distances.
    float point=2.*light_.ColorModulator.y*d/float(textureSize(Fine,0).y);
    // The rays. More of them fly along the surface normal than beside it.
    vec3 side=normalize(abs(n.y)<.9?cross(n,vec3(0.,1.,0.)):cross(n,vec3(1.,0.,0.))),over=cross(n,side),light=vec3(0.);
    const int RAYS=8,STEPS=12;
    float longest=min(5.,1.6+d*.22);
    // From a place to the picture: divided by how far away it is, and then this is added.
    vec2 zoom=.5/light_.ColorModulator.xy,shift=.5-.5*light_.ColorModulator.zw;
    vec3 start_=p+n*.02;
    start_=vec3(start_.xy*zoom,-start_.z);
    for (int i=0;i<RAYS;i++) {
        float k=(float(i)+b)/float(RAYS),w=(a+float(i)*.618034)*6.2831853,out_=sqrt(k);
        vec3 way=side*cos(w)*out_+over*sin(w)*out_+n*sqrt(max(1.-k,.02));
        way=vec3(way.xy*zoom,-way.z);
        for (int s=0;s<STEPS;s++) {
            float f=(float(s)+.35+.65*a)*(1./float(STEPS)),go=longest*f*f+.03;
            vec3 q=start_+way*go;
            if (q.z<.1) break;
            vec2 c=q.xy/q.z+shift;
            if (any(notEqual(c,clamp(c,0.,1.)))) break;
            float there=textureLod(Fine,c,0.).r,behind=q.z-there;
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
    fragColor=vec4(light/float(RAYS)*smoothstep(75.,40.,d),sun);
#endif
}