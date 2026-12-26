#version 330
#extension GL_ARB_separate_shader_objects : require

layout(location=0) in vec2 st;
layout(location=1) flat in vec4 paint;
layout(location=2) flat in float soft;
layout(location=0) out vec4 fragColor;
void main() {
    float a;
    if (soft>2.5) {
        // A leaf of small squares with a pale rib.
        vec2 s=(floor(st*vec2(8.,4.))+.5)/vec2(8.,4.);
        if (abs(s.y)>.98-.92*s.x*s.x-.10*s.x) discard;
        float rib=step(abs(s.y),.13+.0*s.x),dark=fract(sin(dot(s,vec2(41.3,17.7)))*913.7);
        fragColor=vec4(paint.rgb*(rib>.5?1.28:.80+.30*dark),paint.a);
        return;
    }
    if (soft>1.5) {
        // A cross of light.
        vec2 s=abs(st);
        a=max(0.,1.-length(st))*(exp(-s.x*s.y*90.)*exp(-dot(st,st)*2.2)+.6*exp(-dot(st,st)*26.));
    } else {
        // Square like everything else here, soft when it is close.
        float edge=max(abs(st.x),abs(st.y)),away=length(st);
        a=mix(1.-smoothstep(.74,1.,edge),pow(max(1.-away,0.),1.7),soft);
    }
    if (a<.004) discard;
    fragColor=paint*a;
}