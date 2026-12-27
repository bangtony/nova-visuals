#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:weather.glsl>
uniform sampler2D WorldDepth;
uniform sampler2D Mist;
uniform sampler2D Soft;
layout(location=0) out vec4 fragColor;   // multiplied by its opacity

void main() {
    float depth=texelFetch(WorldDepth,ivec2(gl_FragCoord.xy),0).r;
    vec3 rel=unproject(gl_FragCoord.xy,max(depth,1e-7));
    float far=depth<=0.0?1e4:length(rel);
    vec3 ray=normalize(rel);
    // From under a roof one sees the fog only outside.
    float out1=1.0;
    if (Flakes.w>0.0 && depth>0.0) {
        vec3 p=Eye.xyz+rel+ray*0.01;
        out1=mix(1.0,step(floor0(ivec2(floor(p.xz)))-0.6,p.y),Flakes.w);
    }
    vec3 color=Air.rgb;
    float veil;
    if (depth<=0.0) {
        // A closed sky. Its clouds have no edges, only darker and lighter places.
        float up=max(ray.y,0.0);
        vec2 at=ray.xz/(up+0.32);
        float a=noise0(at*0.10+Drift.xy*0.35).r,b=noise0(at.yx*0.23+Drift.zw*0.30+a*0.12).g;
        color=mix(Air.rgb,Above.rgb*(0.86+0.28*(a*0.65+b*0.35)),smoothstep(0.02,0.55,up));
        // In autumn the golden air reaches far up.
        float low=1.0-smoothstep(0.0,mix(0.35,0.62,Leaf.z),ray.y);
        color=mix(color,Air.rgb,Leaf.z);
        veil=max(Above.a,low*(1.0-exp(-Air.a*mix(260.0,620.0,Leaf.z))));
    } else {
        veil=(1.0-exp(-pow(far*Air.a,1.25)))*out1;
        if (Leaf.z>0.0 && far>40.0) {
            // Whatever is above the highest block of its column is a cloud. In autumn also its lower side is light.
            vec3 p=Eye.xyz+rel;
            float cloud=smoothstep(8.0,16.0,p.y-roof(ivec2(floor(p.xz))))*step(0.0,rel.y)*Leaf.z*Autumn.z;
            color=mix(color,min(Air.rgb*vec3(1.05,1.06,1.10),1.0),cloud);
            veil=mix(veil,1.0,0.62*cloud);
        }
    }
    if (Flakes.z>0.0) {
        // The small picture of the clumps, but never over an edge: only neighbours at the same distance count.
        float here=log2(1.0+min(far,1000.0));
        vec4 soft=textureLod(Soft,gl_FragCoord.xy/(4.0*vec2(textureSize(Soft,0))),0.0);
        vec2 sum=soft.rg;
        if (soft.a<0.999 || abs(soft.b*10.0-here)>0.12) {
        vec2 at=(gl_FragCoord.xy-2.0)/4.0,base=floor(at+0.5),f=at-base;
        vec2 low=0.5*(0.5-f)*(0.5-f),mid=0.75-f*f,high=0.5*(0.5+f)*(0.5+f);
        ivec2 last=textureSize(Mist,0)-1;
        sum=vec2(0.0);
        float all=0.0;
        for (int i=0;i<9;i++) {
            ivec2 o=ivec2(i%3,i/3)-1;
            vec4 v=texelFetch(Mist,clamp(ivec2(base)+o,ivec2(0),last),0);
            float there=(v.b*255.0+v.a)/25.5;
            float w=(o.x<0?low.x:o.x>0?high.x:mid.x)*(o.y<0?low.y:o.y>0?high.y:mid.y);
            w=(w+0.02)/(0.02+abs(there-here)*abs(there-here)*8.0);
            sum+=v.rg*vec2(v.g,1.0)*w;
            all+=w;
        }
        sum/=all;
        }
        sum*=out1;
        float lit=sum.g>0.001?sum.r/sum.g/0.8:1.0;
        color=(color*veil*(1.0-sum.g)+Air.rgb*lit*1.03*sum.g)/max(veil*(1.0-sum.g)+sum.g,0.0001);
        veil=1.0-(1.0-veil)*(1.0-sum.g);
    }
    if (veil<0.002) discard;
    color+=(hash(gl_FragCoord.xy)-0.5)/255.0;
    fragColor=vec4(color*veil,veil);
}
