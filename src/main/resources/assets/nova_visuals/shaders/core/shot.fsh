#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:shot.glsl>
layout(location=0) in vec2 uv;
layout(location=1) flat in int kind;
layout(location=2) in vec2 info;
layout(location=0) out vec4 fragColor;

const float TAU=6.28318530718;
float cover(float d,float px) { return clamp(.5-d/max(px,1e-5),0.,1.); }

void main() {
    float core=0.,glow=0.;
    if(kind==MARK) {
        float r=length(uv),px=fwidth(r);
        // A ring of three parts that turns slowly, and a dot in its middle.
        float turn=atan(uv.y,uv.x)/TAU*3.+Look.w*.22,gap=abs(fract(turn)-.5)*TAU*r/3.;
        float wide=max(.075,.9*px),ring=abs(r-1.)-wide,open=cover(.16-gap,px);
        core=max(cover(ring,px)*open,cover(r-max(.17,1.4*px),px));
        float away=max(ring,0.);
        glow=.34*exp(-away*away*38.)*mix(.35,1.,open)+.20*exp(-r*r*2.4);
        glow*=smoothstep(1.5,1.15,r);
    } else {
        float side=abs(uv.y),px=fwidth(uv.y);
        if(kind==LINE && Look.z>.5) {
            // Along the line everything is measured in half of its width, so that round things stay round.
            float at=uv.x-Look.w*1.6,step=length(vec2(dFdx(uv.x),dFdy(uv.x))),unit=px/max(step,1e-6);
            float along=abs(fract(at)-.5)*unit;
            bool dots=Look.z>1.5;
            float half_=dots?0.:max(.30*unit-1.,0.),radius=dots?min(1.9,.34*unit):1.;
            side=length(vec2(max(along-half_,0.),side))-radius+1.;
        }
        core=cover(side-1.,px);
        float away=max(side-1.,0.);
        glow=.36*exp(-away*away*.42);
        if(kind==EDGE) {
            // Only the corners of the box.
            float reach=min(.26,.34*info.y),part=1.-smoothstep(reach-.02,reach+.02,min(uv.x,info.y-uv.x));
            core*=part;
            glow*=part;
        }
    }
    float alpha=info.x*Color.a;
#ifdef HIDDEN
    core*=.30;
    glow*=.12;
#endif
    core*=alpha;
    glow*=alpha*(1.-core);
    float all=core+glow;
    if(all<.004) discard;
    vec3 bright=mix(Color.rgb,vec3(1.),.30);
    fragColor=vec4(bright*core+Color.rgb*glow,all);
}
