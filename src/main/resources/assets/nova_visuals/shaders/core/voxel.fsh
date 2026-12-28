#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:voxel.glsl>
layout(location=0) in vec4 clip;
layout(location=1) in vec4 at;
layout(location=2) flat in vec4 ink;
layout(location=3) flat in vec4 side;
layout(location=4) in vec2 more_;
layout(location=0) out vec4 fragColor;
// The light of the place: from behind, and from below.
#ifdef LAKE
const vec3 BEHIND=vec3(1.30,.66,.36),BELOW=vec3(.30,.17,.20),WAY=vec3(-.24,.42,-.88);
#else
const vec3 BEHIND=vec3(.46,.78,.92),BELOW=vec3(.24,.17,.11),WAY=vec3(.38,.50,-.78);
#endif

void main() {
#ifdef VOXELS
#ifdef MIRRORED
    if (at.y<WATER) discard;
#endif
    vec3 n=side.xyz;
    // A soft light from the front above, one from the back, and what comes back from below.
    float front=max(dot(n,normalize(vec3(-.35,.55,.85))),0.),back=max(dot(n,normalize(WAY)),0.),above=max(n.y,0.);
    vec3 c=ink.rgb*(.50+.60*front+.20*above)+(ink.rgb*.75+.06)*BEHIND*back*.85+ink.rgb*BELOW*max(-n.y,0.);
    c+=(ink.rgb*.5+.05)*stage_.tone.rgb*max(-n.y,0.)*.5;
    vec2 e=abs(more_);
    float edge=max(e.x,e.y);
    // Every pixel has a fine edge: light above, dark below.
    float line=smoothstep(.80,.97,edge)*(.35+.65*item_.shape.w);
    c*=1.+line*(more_.y>abs(more_.x)?.13:-.10);
    c=mix(c,ink.rgb*(1.05+.35*item_.rest[0].x),min(item_.rest[0].x,1.));
    c+=vec3(.16)*side.w*(.5+.5*sin(stage_.tone.w*5.));
    c=mix(c,vec3(1.),item_.state.y*.75);
    c*=1.-item_.state.z;
    fragColor=vec4(c,1.);
#endif

#ifdef PLATE
    float light=lit(clip);
    vec3 a=mix(vec3(.066,.066,.074),vec3(.915,.922,.945),light),b=mix(vec3(.088,.088,.099),vec3(.875,.885,.915),light);
    vec3 c=mix(a,b,ink.x);
    vec2 e=abs(at.xy);
    c=mix(c,mix(vec3(.125,.125,.140),vec3(.80,.815,.855),light),smoothstep(.90,.98,max(e.x,e.y)));
    c+=ink.z*mix(vec3(.018),vec3(-.022),light);
    c=mix(c,stage_.more[3].rgb,ink.y*.55);
    fragColor=vec4(c,1.);
#endif

#ifdef MOTES
    float a=1.-smoothstep(.80,1.,max(abs(at.x),abs(at.y)));
    a*=ink.a*.85;
    if (a<.004) discard;
    fragColor=vec4(ink.rgb*a,a*.6);
#endif
}
