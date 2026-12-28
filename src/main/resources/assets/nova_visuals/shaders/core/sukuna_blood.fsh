#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:sukuna.glsl>
layout(location=0) in vec2 uv;
layout(location=1) flat in vec4 look;
layout(location=0) out vec4 fragColor;
void main() {
    float kind=look.x,seed=look.y*91.0,r=length(uv);
    vec4 result;
    if (kind<0.5) {
        // Every third one is ash.
        bool ash=fract(look.y*37.0)<0.34;
        float turn=atan(uv.y,uv.x),edge=0.62+0.5*(noise(vec2(cos(turn),sin(turn))*1.4+seed)-0.5);
        if (ash) result=vec4(vec3(0.030,0.004,0.006),1.0)*smoothstep(edge,edge-0.12,r)*0.9;
        else {
            float hot=exp(-r*r*7.0);
            result=vec4(vec3(1.0,0.16+0.45*hot,0.09+0.32*hot)*(hot+0.22*max(0.0,1.0-r)),0.10*hot);
        }
    } else if (kind>4.5) {
        float hot=exp(-r*r*5.0)*max(0.0,1.0-r);
        vec3 tint=fract(look.y*53.0)<0.25?vec3(0.25,0.85,1.0):vec3(1.0,0.32,1.0);
        result=vec4((tint*1.5+0.9*hot)*hot*(1.0-0.5*look.z),0.25*hot);
        fragColor=result*look.w*State.w;
        return;
    } else if (kind>3.5) {
        float d=max(0.0,1.0-r)*(noise(uv*1.9+seed+look.z)*0.7+noise(uv*4.7-seed)*0.5);
        result=vec4(vec3(0.27,0.008,0.014)*mix(1.0,1.5,State.y),1.0)*smoothstep(0.08,0.75,d);
    } else {
        float d;
        if (kind<1.5) {
            float turn=atan(uv.y,uv.x);
            d=0.88-r*(1.0+0.75*noise(vec2(cos(turn),sin(turn))*1.6+seed));
        } else if (kind<2.5) {
            float y=uv.y,bead=noise(vec2(y*3.4+seed*3.1,look.z*2.5));
            d=(0.12+0.95*bead*bead)*sqrt(max(0.0,1.0-y*y))*(0.45+0.55*smoothstep(-1.0,0.5,y))-abs(uv.x-0.6*(noise(vec2(y*1.7+seed,look.z*5.0))-0.5));
        } else d=0.62-r+0.55*(noise(uv*2.3+seed)-0.5)+0.20*(noise(uv*6.1+seed)-0.5);
        float alpha=smoothstep(0.0,fwidth(d)*1.4+1e-4,d),thick=smoothstep(0.0,0.5,d);
        vec3 color=mix(vec3(0.50,0.014,0.020),vec3(0.105,0.0,0.012),thick);
        float shine=pow(max(1.0-length(uv-vec2(-0.25,0.35)),0.0),6.0)*(kind<2.5?0.55:0.25);
        color=color*mix(max(Light.rgb,vec3(0.25)),vec3(1.15,0.85,0.85),State.y)+vec3(1.0,0.55,0.50)*shine;
        result=vec4(color,1.0)*alpha*0.96;
    }
    result*=look.w*State.w;
    if (result.a+result.r<0.003) discard;
    fragColor=result;
}
