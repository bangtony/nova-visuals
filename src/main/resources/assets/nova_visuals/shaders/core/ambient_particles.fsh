#version 330
#extension GL_ARB_separate_shader_objects : require
layout(location=0) in vec2 uv;
layout(location=1) flat in vec4 tint;
layout(location=2) flat in float shape;
layout(location=0) out vec4 fragColor;

void main() {
    float d=length(uv);
    float aa=max(.02,fwidth(d)*.62);
    float glow=exp2(-6.5*d*d);
    float core=1.0-smoothstep(.13-aa,.13+aa,d);
    if (shape>.87) {
        core=(1.0-smoothstep(.53-aa,.53+aa,d))
           *smoothstep(.55-aa,.55+aa,length(uv-vec2(.18,.09)));
        glow=.3*exp2(-abs(d-.5)*7.0);
    } else if (shape>.49) {
        float crossDistance=abs(uv.x*uv.y)*9.0+d*.24;
        core=max(core,1.0-smoothstep(.15-aa,.15+aa,crossDistance));
    } else if (shape>.19) {
        float x=clamp(uv.x,-.9,0.0);
        core=max(core,(1.0+x)*(1.0-smoothstep(.05-aa,.05+aa,length(uv-vec2(x,0)))));
    }
    fragColor=vec4(tint.rgb*(1.0+.28*core),tint.a*min(1.0,core+.55*glow)*(1.0-smoothstep(.78,1.0,d)));
}
