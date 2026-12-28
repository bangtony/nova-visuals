#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:hollow.glsl>
uniform sampler2D WorldDepth;
layout(location=0) in vec4 farPoint;
layout(location=1) flat in vec4 depthStep;
layout(location=0) out vec4 fragColor;
// What the ball has gone through: a burnt furrow in everything that was there, with an edge that still glows. It is drawn in the pixels of the blocks.
void main() {
    vec4 q=farPoint+texelFetch(WorldDepth,ivec2(gl_FragCoord.xy),0).r*depthStep;
    vec3 p=q.xyz/max(q.w,1e-7);
    float along,near=furrow(p,along);
    if (near>1.7) discard;
    vec3 cell=(floor(p*16.0+0.02)+0.5)/16.0;
    near=mix(furrow(cell,along),near,0.15);
    float rough=noise(cell*3.1+7.0)*0.7+hash(cell*9.0)*0.3,edge=0.90+0.20*(rough-0.5),age=max(Light.w-0.40,0.0),behind=Fly.y-along;
    float in1=smoothstep(edge+0.02,edge-0.06,near),line=exp(-pow((near-edge)*11.0,2.0)),hot=exp(-age*0.75)+0.16;
    // The cracks in the burnt ground glow the longest.
    float crack=pow(max(1.0-abs(noise(cell*2.3+3.0)*2.0-1.0)*1.15,0.0),7.0);
    vec3 fire=mix(vec3(0.42,0.05,1.10),vec3(1.40,0.55,1.60),line*hot)*line*hot*1.5+vec3(1.05,0.18,1.35)*crack*in1*hot*1.1+vec3(0.30,0.04,0.55)*in1*exp(-age*1.7)*0.8;
    fire+=vec3(0.55,0.12,1.00)*exp(-max(near-edge,0.0)*6.0)*step(edge,near)*0.20*hot;
    float there=Fly.z*Shown.w*smoothstep(0.0,0.3,behind)*smoothstep(0.7,2.0,along);
    fragColor=vec4(fire,in1*(0.80-0.15*rough))*there;
    if (fragColor.a+fragColor.b<0.004) discard;
}
