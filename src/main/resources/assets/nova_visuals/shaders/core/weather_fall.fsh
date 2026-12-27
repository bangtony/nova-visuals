#version 330
#extension GL_ARB_separate_shader_objects : require
layout(location=0) in vec2 uv;
layout(location=1) flat in vec4 tint;
layout(location=2) flat in vec4 look;
layout(location=0) out vec4 fragColor;
void main() {
    float a;
    if (look.x>1.5) {
        // A small crown of water.
        float r=length(vec2(uv.x,uv.y*1.3+0.3));
        a=smoothstep(0.42,0.70,r)*(1.0-smoothstep(0.75,1.0,r))*smoothstep(-0.9,0.1,uv.y);
    } else if (look.x>0.5) {
        // A thread that is thin at both ends and brightest near its lower one.
        a=(1.0-uv.x*uv.x)*smoothstep(1.0,-0.4,uv.y)*smoothstep(-1.0,-0.75,uv.y);
    } else {
        // A capsule along its way, not quite round.
        float k=max(look.w,1.0);
        vec2 p=vec2(uv.x,max(abs(uv.y)*k-(k-1.0),0.0));
        float angle=atan(p.y+0.001,p.x)+look.y*6.2831853;
        float r=length(p)*(1.0+0.13*sin(angle*3.0+look.y*20.0)+0.08*sin(angle*5.0+look.y*9.0));
        a=1.0-smoothstep(mix(0.45,0.0,look.z),1.0,r);
        a*=mix(1.0,1.0/(0.55+0.45*k),0.75);
        // A long one fades toward its ends.
        a*=mix(1.0,1.0-smoothstep(0.25,1.0,abs(uv.y)),clamp((k-1.2)*0.7,0.0,1.0));
    }
    a*=tint.a;
    if (a<0.004) discard;
    fragColor=vec4(tint.rgb,a);
}
