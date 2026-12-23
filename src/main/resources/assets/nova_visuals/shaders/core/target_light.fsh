#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:target_data.glsl>
// What the light around a target does to the blocks, and to the target itself. It is added to the finished surfaces.
uniform sampler2D Scene;
uniform sampler2D WorldDepth;
layout(location=0) in vec4 ray;
layout(location=0) out vec4 fragColor;
const float REACH=5.2;

void main() {
    vec4 ax=dFdx(ray),ay=dFdy(ray);
    ivec2 px=ivec2(gl_FragCoord.xy);
    vec3 p=at(ray,texelFetch(WorldDepth,px,0).r),own=p-Center.xyz,middle=own-vec3(0.0,Center.w*0.45,0.0);
    float edge=1.0-dot(middle,middle)/(REACH*REACH);
    if (edge<=0.0) discard;
    edge*=edge;
    // All lamps together are never brighter than this.
    float near=max(length(middle)-1.4,0.0);
    if (More.y*edge*Waves.z/(1.0+0.9*near*near)<0.004) discard;
    // The face of the block, from the neighbour that lies on the same surface.
    vec3 r=at(ray+ax,texelFetch(WorldDepth,px+ivec2(1,0),0).r)-p,l=p-at(ray-ax,texelFetch(WorldDepth,px-ivec2(1,0),0).r);
    vec3 u=at(ray+ay,texelFetch(WorldDepth,px+ivec2(0,1),0).r)-p,d=p-at(ray-ay,texelFetch(WorldDepth,px-ivec2(0,1),0).r);
    vec3 n=cross(dot(l,l)<dot(r,r)?l:r,dot(d,d)<dot(u,u)?d:u);
    n*=inversesqrt(max(dot(n,n),1e-20));
    if (dot(n,p)>0.0) n=-n;
    vec3 light=vec3(0.0);
    for (int i=0;i<6;i++) {
        vec3 to=Lamps[i].xyz-own;
        float q=dot(to,to);
        // The square of the color keeps it rich where it is strong.
        vec3 color=tint(Hues[i/4][i%4]);
        light+=color*color*Lamps[i].w*max(dot(n,to)*inversesqrt(max(q,1e-6))*0.85+0.15,0.0)/(1.0+0.9*q);
    }
    // The target itself gets less of it. Otherwise it looks hurt all the time.
    float body=smoothstep(ViewRight.w*1.05,ViewRight.w*0.75,length(own.xz))*smoothstep(0.02,0.08,own.y)*smoothstep(Center.w+0.35,Center.w+0.10,own.y);
    light*=More.y*edge*(1.0-0.62*body);
    if (max(light.r,max(light.g,light.b))<0.004) discard;
    // The surface keeps its own color. Night light is blue, and that is taken out too.
    vec3 scene=texelFetch(Scene,px,0).rgb;
    vec3 face=scene/mix(vec3(0.80,0.88,1.16),vec3(1.0),smoothstep(0.3,0.8,More.z));
    face/=max(More.z,max(face.r,max(face.g,face.b)));
    vec3 add=face*(1.0-exp(-light))*(1.0-0.7*scene);
    if (max(add.r,max(add.g,add.b))<0.002) discard;
    fragColor=vec4(add,0.0);
}
