#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:shatter.glsl>
uniform sampler2D Scene;
uniform sampler2D Smoke;
layout(location=0) in vec2 local;
layout(location=1) flat in vec2 pivot;
layout(location=0) out vec4 fragColor;
const float TURN=TAU,SHADOW=2.598,NEAR=2.,FAR=10.2,EYE=20.;
float hash(vec2 p) {
    vec3 q=fract(p.xyx*.1031);
    q+=dot(q,q.yzx+33.33);
    return fract((q.x+q.y)*q.z);
}
vec3 glow(float r,float a,vec2 d) {
    float hot=1.-smoothstep(2.4,6.8,r);
    return mix(Edge.rgb,Core.rgb,.12+.54*hot+.09*sin(a+.55*r-.3*Offset.w));
}
#define DISC_LOADING
#define DISC_TEXTURE Smoke
#include <nova_visuals:accretion.glsl>
float jag(float y) {
    float i=floor(y);
    return mix(hash(vec2(i,3.)),hash(vec2(i+1.,3.)),fract(y))-.5;
}
vec4 riftColor() {
    float t=Offset.w/Burst.w;
    vec2 p=local*vec2(1.52,1.63);
    float gate=smoothstep(0.,.115,t)*(1.-smoothstep(.82,.96,t));
    float open=smoothstep(.055,.245,t)*(1.-smoothstep(.67,.85,t));
    float y=p.y/max(.01,gate);
    float aa=max(.002,fwidth(p.y));
    float taper=max(0.,1.-abs(y)/1.30);
    float x=p.x-gate*mix(.18,1.,open)*(.115*jag(y*4.)+.043*jag(y*13.));
    float border=(.015+.74*open)*pow(taper,.63);
    float rough=.16*jag(y*6.+sign(x)*21.+.7*t)+.06*jag(y*18.+sign(x)*12.)+.021*jag(y*48.);
    float sd=max(abs(x)-border-rough*open*sqrt(taper),abs(p.y)-1.30*gate);
    float rim=abs(sd);
    vec2 uv=gl_FragCoord.xy*Screen.xy;
    vec2 sampleAt=mix(uv,pivot,.21*open*exp(-rim*7.));
    if(View.w>.5) sampleAt=clamp(sampleAt,vec2(Core.w*Burst.x+.001,.002),vec2((Core.w+1.)*Burst.x-.001,.498));
    vec4 sky=texture(Scene,sampleAt);
    float inside=(1.-smoothstep(-aa,aa,sd))*gate;
    vec2 space=p*vec2(1.5,1.);
    float r=length(space),phi=atan(space.y,space.x+.00001);
    float surge=smoothstep(.27,.53,t)*(1.-smoothstep(.55,.71,t));
    float flow=t*18.+smoothstep(.26,.66,t)*10.;
    vec2 grid=vec2(phi*6.3662,log(.04+r)*13.+flow);
    vec2 star=fract(grid)-.5;
    float dust=pow(hash(floor(grid)),8.)*exp(-dot(star*vec2(13.,4.),star*vec2(13.,4.)));
    float veil=.5+.5*sin(phi*4.+log(.06+r)*7.+t*12.);
    vec3 voidColor=vec3(.006,.004,.024)+Edge.rgb*(.035+.16*veil)*smoothstep(.08,.72,r)+Core.rgb*dust;
    // A pressure wave races inward as the torso passes through the opening.
    float wave=exp(-abs(r-(1.-smoothstep(.33,.63,t))*1.13)*16.);
    float rays=pow(.5+.5*cos(phi*57.+4.*sin(13.*phi)),13.);
    voidColor+=surge*(Edge.rgb*(.18+.31*wave+.24*rays)+Core.rgb*.18*wave)*smoothstep(.01,.21,r);
    float stream=.5+.5*sin(y*13.+t*22.+sign(x)*4.);
    float edge=exp(-rim*10.)*(.46+.33*stream)+.27*exp(-rim*36.);
    float line=1.-smoothstep(.002,.012+aa,rim);
    vec3 light=(Edge.rgb*edge+Core.rgb*line*1.35)*gate*(1.+.52*surge);
    // A final seam of light contracts along the same diagonal as the tear.
    float seal=smoothstep(.72,.855,t)*(1.-smoothstep(.88,.96,t));
    light+=Core.rgb*seal*exp(-abs(x)*62.)*smoothstep(0.,.16,taper);
    float flash=exp(-pow(abs(t-.94)*49.,2.));
    light+=Core.rgb*flash*(exp(-length(p)*16.)+exp(-abs(p.x)*115.-abs(p.y)*4.));
    light*=Edge.w;
    return vec4(mix(sky.rgb,voidColor,inside)+light,max(sky.a,min(1.,inside+length(light))));
}
void main() {
    if(Core.w==6.) {
        fragColor=riftColor();
        return;
    }
    vec2 d=vec2(local.x,-local.y)*5.*SHADOW;
    float b=length(d),aa=max(.012,fwidth(b));
    float roll=-.29,tilt=.12;
    vec2 e=vec2(cos(roll),sin(roll)),q=vec2(dot(d,e),dot(d,vec2(-e.y,e.x)));
    vec4 g,lower;
    accretion(q/max(b,.001),b,sin(tilt),cos(tilt),d,Offset.w*2.7,g,lower);
    if(b>5.*SHADOW) discard;
    vec2 uv=gl_FragCoord.xy*Screen.xy;
    float fade=1.-smoothstep(9.,5.*SHADOW,b);
    vec2 sampleAt=uv-(uv-pivot)*fade*9./max(3.,b*b);
    if(View.w>.5) sampleAt=clamp(sampleAt,vec2(Core.w*Burst.x+.001,.002),vec2((Core.w+1.)*Burst.x-.001,.498));
    vec4 sky=texture(Scene,sampleAt);
    float open=(1.-g.a)*(1.-lower.a);
    vec3 fire=g.rgb+(1.-g.a)*lower.rgb;
    float strip=length(vec2(max(abs(q.x)-3.6,0.)*.8,q.y-.35));
    vec3 around=glow(4.,atan(q.y,q.x+.00001),d);
    fire+=around*(b>SHADOW?.75*exp(-max(b-3.5,0.)/.55)+.16*exp(-max(b-3.5,0.)/2.2)
                          :.75*exp((b-SHADOW)/.16)+.10*exp((b-SHADOW)/.7));
    fire+=around*(.30*exp(-strip/.45)+.10*exp(-strip/1.6));
    float outside=smoothstep(SHADOW-aa,SHADOW+aa,b);
    float ring=1.-smoothstep(.015,.04+aa,abs(b-SHADOW-.065));
    vec3 light=fire*fade*Edge.w*.44;
    vec3 color=1.-(1.-sky.rgb*outside*open)*exp(-light);
    color=mix(color,Core.rgb,ring*(1.-g.a)*.84);
    fragColor=vec4(color,max(sky.a,clamp(1.-outside*open+length(light)+ring,0.,1.)));
}
