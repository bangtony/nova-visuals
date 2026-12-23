#version 330
#extension GL_ARB_separate_shader_objects : require
#include <minecraft:dynamictransforms.glsl>
// The blurred scene, and the shapes of all groups. See HudMerge.
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
layout(location=0) in vec2 texCoord0;
layout(location=1) in vec4 vertexColor;
layout(location=0) out vec4 fragColor;

// The corners: top left, top right, bottom right, bottom left.
float card(vec2 p,vec4 sides,vec4 corners) {
    vec2 q=p-.5*(sides.xy+sides.zw);
    float r=q.x<0.?(q.y<0.?corners.x:corners.w):(q.y<0.?corners.y:corners.z);
    vec2 d=abs(q)-.5*(sides.zw-sides.xy)+r;
    return length(max(d,0.))+min(max(d.x,d.y),0.)-r;
}
// The room between two edges, outside of the circle that touches both. It reaches a little into the two cards, but never
// so far that its own corner would come out behind them.
float inner(vec2 p,vec4 place,vec3 reach) {
    float r=abs(place.z);
    vec2 q=(p-place.xy)*sign(place.zw);
    return max(r-length(max(r-q,0.)),max(max(max(q.x,q.y)-r,-.7071*(q.x+q.y)-reach.z),max(-q.x-reach.x,-q.y-reach.y)));
}

void main() {
    vec2 p=texCoord0;
    ivec3 code=ivec3(round(vertexColor.rgb*255.));
    vec4 all=texelFetch(Sampler1,ivec2(0,code.r),0);
    float px=all.z,edge=1e3,solid=1e3,seen=1.;
    for(int i=1;i<=code.g;i++) {
        vec4 place=texelFetch(Sampler1,ivec2(i*3,code.r),0),more=texelFetch(Sampler1,ivec2(i*3+2,code.r),0);
        vec4 form=texelFetch(Sampler1,ivec2(i*3+1,code.r),0);
        float d=more.x<.5?card(p,place,form):inner(p,place,form.xyz);
        // A widget that fades in or out takes only its own part of the outline with it.
        if(more.y>.999) solid=min(solid,d);
        if(d<edge) {
            edge=d;
            seen=more.y;
        }
    }
    float cover=clamp(.5-edge/px,0.,1.);
    if(cover<=0.) discard;
    float rim=clamp(.5+(edge+1.1)/px,0.,1.);
    if(seen<.999) {
        float still=clamp(.5-solid/px,0.,1.);
        rim=mix(still*clamp(.5+(solid+1.1)/px,0.,1.),rim,seen);
        cover=mix(still,cover,seen);
    }

    // The same glass as in tracker_glass.fsh.
    float light=float(code.b>>2&1);
    vec3 tint=mix(vec3(.052,.054,.075),vec3(.981,.982,1.),light),frosted=tint;
    float opacity=mix(.63,.73,light);
    if((code.b&8)!=0) {
        vec2 viewport=2.*vec2(textureSize(Sampler0,0))-vec2(code.b&1,code.b>>1&1);
        frosted=mix(texture(Sampler0,gl_FragCoord.xy/viewport).rgb,tint,opacity);
        frosted+=(fract(52.982*fract(dot(gl_FragCoord.xy,vec2(.06711056,.00583715))))-.5)/255.;
        opacity=1.;
    }
    frosted+=vec3(.028)*(1.-clamp((p.y-all.x)/all.y,0.,1.));
    frosted+=vec3(rim*mix(all.w,-all.w,light));
    fragColor=vec4(frosted,cover*vertexColor.a*opacity)*ColorModulator;
}
