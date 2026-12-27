#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:execution.glsl>
layout(location=0) in vec2 uv;
layout(location=1) flat in vec4 look;
layout(location=0) out vec4 fragColor;
void main() {
    float d=splat(uv,look.x,look.y,0.25),soft=max(fwidth(d)*1.5,0.030);
    // It dries from the rim to the middle.
    d-=(1.0-look.w)*0.30;
    float alpha=smoothstep(0.0,soft,d);
    if (alpha<0.004) discard;
    float cloud=noise(uv*1.9+look.x)*0.6+noise(uv*5.1+look.x*1.7)*0.4;
    float thick=clamp(smoothstep(0.0,0.45,d)*0.65+(cloud-0.45)*0.9,0.0,1.0);
    thick=max(thick,0.55*smoothstep(0.0,0.03,d)*smoothstep(0.12,0.04,d));
    vec3 color=mix(vec3(0.50,0.010,0.008),vec3(0.12,0.003,0.005),thick)*(0.35+0.65*Light.rgb);
    // Wet: a small light on its upper side.
    vec2 slope=vec2(dFdx(d+0.12*cloud),dFdy(d+0.12*cloud))/max(fwidth(d),1e-4);
    color+=vec3(1.0,0.90,0.86)*0.20*Light.rgb*pow(max(dot(normalize(vec3(-slope*0.8,1.0)),normalize(vec3(-0.45,0.65,0.62))),0.0),26.0)*thick;
    alpha*=mix(0.64,0.94,thick)*smoothstep(0.0,0.55,look.w);
    fragColor=vec4(color*alpha,alpha);
}
