#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:rasengan.glsl>
uniform sampler2D WorldDepth;
uniform sampler2D Turbulence;
layout(location=0) in vec4 farPoint;
layout(location=1) flat in vec4 depthStep;
layout(location=0) out vec4 fragColor;
// The white smoke of the clones and the dust of the ground. Both are real bodies in the scene: every ray walks through them and ends at whatever
// is solid. It is painted in half the size, see rasengan_veil.fsh.
const int MOST=72;
vec2 cells(vec3 p) {
    p=fract(p*0.125)*64.0;
    float slice=min(floor(p.z),63.0);
    vec4 two=textureLod(Turbulence,(vec2(mod(slice,8.0),floor(slice*0.125))*66.0+1.0+p.xy)/528.0,0.0);
    return mix(two.xz,two.yw,p.z-slice);
}
// Round heads as of a cauliflower: the creases of the noise are its valleys.
float heads(vec3 p,float seed) {
    vec2 a=cells(p*1.5+seed),b=cells(p*3.3+seed*1.7+a.x);
    return (1.0-2.4*abs(a.x-0.5))*0.62+(1.0-2.4*abs(b.y-0.5))*0.38;
}
float cloud(int i,vec3 p,bool fine) {
    vec4 c=Clouds[i],a=Ages[i];
    vec3 q=(p-c.xyz)/c.w;
    float shape;
    if (a.z<0.5) {
        q.y*=0.80;
        shape=1.0-dot(q,q);
    } else {
        // Dust runs over the ground as a ring and rolls up at its edge.
        float r=length(q.xz);
        if (q.y<-0.05) return 0.0;
        shape=(1.0-smoothstep(0.55,1.0,r))*(0.45+0.55*smoothstep(0.0,0.6,r))-q.y*3.0/(0.35+r);
    }
    if (shape<=0.0) return 0.0;
    // The heads swell outwards and rise.
    float h=fine?heads((p-c.xyz)*(1.45/(0.45+0.55*c.w))-vec3(0.0,a.x*0.55,0.0),a.w*9.0):0.55;
    return min(max(shape*1.25+h*1.75-1.42-1.55*pow(a.x,1.25),0.0)*2.2,1.0)*a.y;
}
float smoke(vec3 p,bool fine,out float dust) {
    float all=0.0;
    dust=0.0;
    for (int i=0;i<6;i++) {
        if (Ages[i].y<=0.0) continue;
        float one=cloud(i,p,fine);
        all+=one;
        dust+=one*Ages[i].z;
    }
    dust/=max(all,1e-4);
    return all;
}
void main() {
    vec2 size=vec2(textureSize(WorldDepth,0));
    vec4 q=farPoint+texelFetch(WorldDepth,ivec2(min(gl_FragCoord.xy*2.0,size-1.0)),0).r*depthStep,close=farPoint+depthStep;
    vec3 d=normalize(close.xyz-Eye.xyz*close.w);
    float solid=min(length(q.xyz-Eye.xyz*q.w)/max(q.w,1e-7),1e6),from=1e6,to=0.0;
    for (int i=0;i<6;i++) {
        if (Ages[i].y<=0.0) continue;
        vec3 o=Eye.xyz-Clouds[i].xyz;
        float r=Clouds[i].w*(Ages[i].z<0.5?1.26:1.05),b=dot(o,d),h=b*b-dot(o,o)+r*r;
        if (h<=0.0) continue;
        h=sqrt(h);
        if (h-b<=0.0) continue;
        from=min(from,max(-b-h,0.10));
        to=max(to,h-b);
    }
    to=min(to,solid);
    fragColor=vec4(0.0);
    if (to<=from) return;
    float ds=max(0.055,(to-from)/float(MOST));
    vec2 cell=mod(floor(gl_FragCoord.xy),2.0);
    float x=from+(mod(2.0*cell.x+3.0*cell.y,4.0)+0.5)*0.25*ds,left=1.0;
    vec3 sum=vec3(0.0);
    for (int i=0;i<MOST && x<to;i++,x+=ds) {
        vec3 p=Eye.xyz+d*x;
        float dust,here=smoke(p,true,dust)*smoothstep(0.25,0.9,x);
        if (here<=0.004) continue;
        // How much smoke lies between here and the light.
        float unused,shade=smoke(p+Sun.xyz*0.14,true,unused)*0.7+smoke(p+Sun.xyz*0.36,false,unused)*0.65;
        float lit=exp(-shade*2.5),thick=1.0-exp(-here*ds*21.0);
        vec3 white=mix(vec3(0.44,0.49,0.61),vec3(1.16,1.14,1.11),lit),earth=(Ground.rgb*0.75+0.16)*mix(0.55,1.25,lit);
        vec3 color=mix(white,earth,dust)*(0.17+0.80*Light.rgb);
        color+=ballLight(p,-d)*mix(0.26,0.22,dust);
        sum+=left*thick*color;
        left*=1.0-thick;
        if (left<0.015) break;
    }
    fragColor=vec4(sum,1.0-left);
}
