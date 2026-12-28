#version 330
#extension GL_ARB_separate_shader_objects : require
// Brings the bounced light, the dark corners and a breath of haze into the picture. Its alpha is what stays of the picture below.
#include <nova_visuals:scene_light.glsl>
uniform sampler2D Depth;
uniform sampler2D Far;
uniform sampler2D Bounce;
uniform sampler2D Rays;   // in its alpha, as small as the next one
uniform sampler2D Coarse;
layout(location=0) out vec4 fragColor;
float hash(vec2 p) {
    vec3 q=fract(p.xyx*.1031);
    q+=dot(q,q.yzx+33.33);
    return fract((q.x+q.y)*q.z);
}
float noise(vec2 p) {
    vec2 i=floor(p),f=p-i;
    f=f*f*(3.-2.*f);
    return mix(mix(hash(i),hash(i+vec2(1.,0.)),f.x),mix(hash(i+vec2(0.,1.)),hash(i+1.),f.x),f.y);
}
void main() {
    vec2 size=vec2(textureSize(Depth,0)),at=gl_FragCoord.xy/size,one=1./light_.TextureMat[0].xy;
    float d=.05/max(textureLod(Depth,at,0.).r,1e-6),all=0.,sky=light_.TextureMat[0].w,t=light_.ModelViewMat[0].x,rays=0.;
    vec4 bounce=vec4(0.);
    // Between the four nearest points of the small pictures, without running over the edges of things.
    vec2 cell=at/one-.5,part=fract(cell),from=(floor(cell)+.5)*one;
    for (int i=0;i<4;i++) {
        vec2 k=vec2(i&1,i>>1),q=from+k*one,near_=mix(1.-part,part,k);
        float own=textureLod(Far,q,0.).r,w=near_.x*near_.y*exp(-abs(own-d)*20./(1.+d*.35))+1e-5;
        bounce+=textureLod(Bounce,q,0.)*w;
        all+=w;
    }
    bounce/=all;
    all=0.;
    vec2 wide=1./vec2(textureSize(Rays,0));
    cell=at/wide-.5;
    part=fract(cell);
    from=(floor(cell)+.5)*wide;
    for (int i=0;i<4;i++) {
        vec2 k=vec2(i&1,i>>1),q=from+k*wide,near_=mix(1.-part,part,k);
        float w=near_.x*near_.y*exp(-abs(textureLod(Coarse,q,0.).r-d)*20./(1.+d*.35))+1e-5;
        rays+=textureLod(Rays,q,0.).a*w;
        all+=w;
    }
    rays/=all;
    vec2 way=(at*2.-1.+light_.ColorModulator.zw)*light_.ColorModulator.xy;
    float high=d>sky?9.:way.y*d-light_.ModelOffset.y,ao=pow(bounce.a,1.2);
    // A very light haze, thicker near the ground and further away. It drifts with the wind.
    float drift=.72+.56*noise(vec2(way.x*min(d,60.)*.11-t*.16,min(d,60.)*.13+t*.05));
    float mist=light_.ModelViewMat[0].y*(d>sky?.87*exp(-max(way.y,0.)*13.):(1.-exp(-max(d-3.5,0.)*.055))*(.40+.60*exp(-max(high,0.)*.42))*drift);
    vec2 off=(way-light_.TextureMat[3].xy)*vec2(1.,1.25);
    float near=exp(-dot(off,off)*4.),packed_=light_.TextureMat[3].z;
    vec3 sun=vec3(floor(packed_/65536.),mod(floor(packed_/256.),256.),mod(packed_,256.))/255.;
    vec3 shafts=sun*light_.ModelViewMat[0].z*(.18+.82*near)*pow(rays,1.6)*(1.-exp(-min(d,22.)*.075));
    // What no light reaches is not grey but has the color of the sky.
    fragColor=vec4(light_.TextureMat[1].rgb*(.62+.50*rays)*mist+shafts+(light_.TextureMat[2].rgb*(1.-ao)+bounce.rgb*light_.TextureMat[0].z*mix(.55,1.,ao))*(1.-mist),ao*(1.-mist));
}