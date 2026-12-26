#version 330
#extension GL_ARB_separate_shader_objects : require
layout(location=0) flat in vec3 paint;
layout(location=1) in vec2 st;
layout(location=2) flat in float halo;
layout(location=0) out vec4 fragColor;
void main() {
    if (halo<0.) {
        float q=dot(st,st)/(halo*halo);
        if (q>=1.) discard;
        // Less than one step of brightness, so that the soft light has no rings.
        float grain=fract(sin(dot(gl_FragCoord.xy,vec2(12.9898,78.233))+st.x)*43758.5453)-.5;
        fragColor=vec4(max(paint*exp(-q*3.4)*(1.-q)+grain/255.,0.),1.);
        return;
    }
    if (halo<=1.) {
        fragColor=vec4(paint,1.);
        return;
    }
    // The block in the middle, and its light around it, which is gone at the edge.
    float r=length(st),fade=1.-r/halo,edge=max(abs(st.x),abs(st.y));
    if (fade<=0.) discard;
    fragColor=vec4(edge<1.?mix(paint,vec3(1.),.55):paint*(.74*fade*fade/(1.+.36*r*r)+.15*fade*fade*fade),1.);
}