#version 330
#extension GL_ARB_separate_shader_objects : require

layout(location=0) in vec2 st;
layout(location=1) flat in vec4 look;
layout(location=0) out vec4 fragColor;
void main() {
    if (look.w>.5) {
        fragColor=vec4(.60,.57,.74,look.x*(1.-smoothstep(.55,1.,max(abs(st.x),abs(st.y)))));
        return;
    }
    // Square like everything else here, soft when it is close.
    float edge=max(abs(st.x),abs(st.y)),round_=length(st);
    float a=mix(1.-smoothstep(.72,1.,edge),1.-smoothstep(.1,1.,round_),look.y);
    if (a<.004) discard;
    fragColor=vec4(.90,.93,1.,a*look.x);
}
