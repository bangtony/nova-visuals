#version 330
#extension GL_ARB_separate_shader_objects : require
#include <minecraft:dynamictransforms.glsl>
layout(location=0) in vec4 Position;
layout(location=1) in vec2 UV0;
layout(location=2) in vec4 Flight;

layout(location=0) out vec2 uv;
layout(location=1) flat out int kind;
layout(location=2) flat out float opacity;
layout(location=3) flat out float heat;
layout(location=4) flat out float light;
layout(location=5) flat out float clock;
layout(location=6) flat out vec3 accent;
layout(location=7) flat out vec4 fronts;
layout(location=8) flat out vec2 center;

// See LetterStorm: the place of a corner and of the middle of its letter, then the delay, a random number, the kind and
// how far behind its letter a part of the trail is.
const int LEAVES=0,COMES=1,SPARK=2,CLOTH=3;
// The time of one move, like the one of the theme. The new letters start after COME.
const float MOVE=.55,COME=.50;

struct Pose { vec2 at; float angle,size,opacity,heat; };

// The graph of ThemeTransition: cubic-bezier(0.25, 0.03, 0.11, 0.91).
float curve(float u,float a,float b) { return u*(3.*(1.-u)*((1.-u)*a+u*b)+u*u); }
float graph(float t) {
    if (t<=0. || t>=1.) return clamp(t,0.,1.);
    float low=0.,high=1.;
    for (int i=0;i<14;i++) {
        float u=(low+high)*.5;
        if (curve(u,.25,.11)<t) low=u; else high=u;
    }
    return curve((low+high)*.5,.03,.91);
}

vec2 around(vec2 home,float far,float turn) {
    vec2 r=home-ModelOffset.xy;
    float c=cos(turn),s=sin(turn);
    return ModelOffset.xy+far*vec2(c*r.x-s*r.y,s*r.x+c*r.y);
}
// Round the flag and into it.
Pose leaves(float t,vec2 home,float seed) {
    float u=clamp(t/MOVE,0.,1.),e=graph(u),up=smoothstep(0.,.18,u)*(1.-e),turn=(1.3+1.3*seed)*e;
    Pose p;
    p.at=around(home,1.-e,turn)-vec2(0.,14.*up);
    p.angle=turn*.8+(seed-.5)*.8*up;
    p.size=mix(1.+.24*up,.34,e);
    p.opacity=1.-smoothstep(.42,.86,u);
    p.heat=smoothstep(0.,.14,u);
    return p;
}
// Out of the flag to the place, where it cools down.
Pose comes(float t,vec2 home,float seed) {
    float u=clamp(t/MOVE,0.,1.),e=graph(u),turn=-(1.3+1.3*seed)*(1.-e);
    Pose p;
    p.at=around(home,e,turn);
    p.angle=turn*.8;
    p.size=mix(.34,1.,e)+.22*sin(3.14159265*smoothstep(.25,1.,u));
    p.opacity=t<=0.?0.:smoothstep(0.,.12,u);
    p.heat=1.-smoothstep(MOVE*.72,MOVE+.42,t);
    return p;
}
Pose spark(float t,float delay,vec2 home,float seed) {
    bool late=delay>=5.;
    float u=clamp((t-(late?COME+delay-10.:delay))/(late?.95:MOVE),0.,1.),e=graph(u);
    Pose p;
    p.at=around(home,late?e:1.-e,(late?-1.:1.)*(1.4+seed)*(late?1.-e:e));
    p.angle=0.;
    p.size=late?1.-.6*u:.5+.5*u;
    p.opacity=u<=0. || u>=1.?0.:smoothstep(0.,.1,u)*(1.-smoothstep(.35,1.,u));
    p.heat=1.;
    return p;
}
Pose fly(float t,vec2 home) {
    if (kind==LEAVES) return leaves(t-Flight.x,home,Flight.y);
    if (kind==COMES) return comes(t-COME-Flight.x,home,Flight.y);
    return spark(t,Flight.x,home,Flight.y);
}

void main() {
    uv=UV0;
    kind=int(Flight.z+.5);
    clock=ColorModulator.a;
    light=ModelOffset.z;
    center=ModelOffset.xy;
    heat=0.;
    opacity=1.;
    float far=TextureMat[0].w;
    // Both circles, the language and the time of the first circle on the graph.
    fronts=vec4(far*graph(clock/MOVE),far*graph((clock-COME)/MOVE),TextureMat[1].w,far);
    // Each letter takes one of the colors of the flag.
    int color=int(Flight.y*2.999);
    accent=TextureMat[color].rgb;
    if (kind==SPARK && Flight.x<5.) accent=vec3(1.);
    if (kind==CLOTH) {
        uv=Position.xy;
        accent=ColorModulator.rgb;
        gl_Position=ModelViewMat*vec4(Position.xy,0.,1.);
        return;
    }
    vec2 home=Position.zw,corner=Position.xy-home;
    float t=clock-Flight.w*.011;
    Pose p=fly(t,home);
    if (Flight.w>0.) {
        // A trail is only seen behind a letter that is fast.
        p.opacity*=.36*(1.-Flight.w/6.)*smoothstep(2.,16.,distance(p.at,fly(t+.011,home).at));
        p.heat=1.;
    }
    opacity=p.opacity;
    heat=p.heat;
    if (opacity<=.002) {
        gl_Position=vec4(2.,2.,0.,1.);
        return;
    }
    float c=cos(p.angle)*p.size,s=sin(p.angle)*p.size;
    gl_Position=ModelViewMat*vec4(p.at+vec2(c*corner.x-s*corner.y,s*corner.x+c*corner.y),0.,1.);
}
