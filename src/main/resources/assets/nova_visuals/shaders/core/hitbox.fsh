#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:hitbox.glsl>
layout(location=0) in vec2 uv;
layout(location=1) flat in int kind;
layout(location=2) flat in vec4 info;
layout(location=0) out vec4 fragColor;

void main() {
    float core=0.,glow=0.,aimed=info.y;
    if(kind==SIDE) {
        vec2 near=min(uv,info.zw-uv);
        float inside=max(min(near.x,near.y),0.);
        if(Look.z==SOFT) {
            // Light that comes in from the edges.
            glow=(.55+.35*aimed)*exp(-inside*9.)+.10*exp(-inside*2.)+Look.w*(.45+.4*aimed);
        } else glow=Look.w*(.55+.30*aimed)*(.75+.6*exp(-inside*7.));
    } else {
        float side=abs(uv.y),px=fwidth(uv.y);
        core=clamp(.5-(side-1.)/max(px,1e-5),0.,1.);
        float away=max(side-1.,0.);
        glow=(.22+.26*aimed)*exp(-away*away*.42);
        float part=1.;
        if(info.z==1.) {
            float reach=min(.24,.34*info.w);
            part=1.-smoothstep(reach-.015,reach+.015,min(uv.x,info.w-uv.x));
        } else if(info.z==2.) part=1.-smoothstep(.55,1.,uv.x/info.w);
        core*=part;
        glow*=part;
    }
    float alpha=info.x*Color.a;
    core*=.92*alpha;
    glow=min(glow,.9)*alpha*(1.-core);
    float all=core+glow;
    if(all<.004) discard;
    vec3 bright=mix(Color.rgb,vec3(1.),.22+.34*aimed);
    fragColor=vec4(bright*core+Color.rgb*glow,all);
}
