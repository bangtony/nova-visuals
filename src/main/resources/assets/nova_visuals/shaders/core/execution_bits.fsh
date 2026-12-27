#version 330
#extension GL_ARB_separate_shader_objects : require
uniform sampler2D Skin;
layout(location=0) flat in ivec2 texel;
layout(location=1) in vec4 smoothed;
layout(location=2) flat in float seed;
layout(location=3) in vec3 local;
layout(location=4) in vec3 place;
layout(location=0) out vec4 fragColor;
#include <nova_visuals:execution.glsl>
void main() {
    vec3 color;
    // Wet and torn: fibres, darker clots, a little fat.
    vec2 q=vec2(local.x+local.z*0.73,local.y+local.z*0.41);
    float torn=noise(q*2.3+seed*9.0)*0.6+noise(q*vec2(5.4,4.1)+seed*31.0)*0.4;
    if (texel.x<0) {
        color=seed>0.90?mix(vec3(0.80,0.70,0.60),vec3(0.46,0.09,0.07),smoothstep(0.52,0.66,noise(q*1.7+seed*9.0)*0.7+noise(q*5.0+seed)*0.3)):mix(vec3(0.52,0.040,0.032),vec3(0.13,0.004,0.007),smoothstep(0.24,0.70,torn+0.30*(fract(seed*7.0)-0.5)));
        if (seed<=0.90) color=mix(color,vec3(0.66,0.36,0.27),0.55*smoothstep(0.74,0.80,noise(q*vec2(3.3,9.0)+seed*5.0)));
    }
    else {
        int fine=max(1,textureSize(Skin,0).x/64);
        vec4 over=texelFetch(Skin,(texel+ivec2(32,0))*fine,0);
        color=over.a>0.1?over.rgb:texelFetch(Skin,texel*fine,0).rgb;
        if (Look.y>0.5) color=mix(color,mix(vec3(0.44,0.018,0.014),vec3(0.17,0.005,0.007),torn),smoothstep(0.0,0.05,Muzzle.w)*smoothstep(0.56-0.22*fract(seed*5.0),0.62-0.22*fract(seed*5.0),torn));
    }
    // Torn faces between the round ones, and all of it is wet.
    vec3 to=normalize(Eye.xyz-place),n=normalize(smoothed.xyz),facet=cross(dFdx(place),dFdy(place));
    facet*=inversesqrt(max(dot(facet,facet),1e-20));
    if (dot(facet,n)<0.0) facet=-facet;
    n=normalize(mix(n,facet,0.45*smoothed.w)+0.30*smoothed.w*(torn-0.5)*facet.yzx);
    color*=lightAt(n,place)*mix(1.0,0.72+0.55*torn,smoothed.w);
    if (Look.y>0.5) color+=vec3(1.0,0.92,0.88)*Light.rgb*smoothed.w*0.30*pow(max(dot(reflect(-to,n),normalize(vec3(0.35,0.8,0.45))),0.0),24.0);
    fragColor=vec4(color,1.0);
}
