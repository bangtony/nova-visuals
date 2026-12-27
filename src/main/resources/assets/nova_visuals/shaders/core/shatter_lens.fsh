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
float soft(vec2 p) {
    vec2 i=floor(p),f=fract(p);
    f=f*f*(3.-2.*f);
    return mix(mix(hash(i),hash(i+vec2(1.,0.)),f.x),mix(hash(i+vec2(0.,1.)),hash(i+1.),f.x),f.y);
}
/** Stars that stay as far away as the sky while the opening moves over them. */
float stars(vec2 p,float much) {
    vec2 cell=floor(p),f=fract(p)-.5;
    float h=hash(cell),k=hash(cell+17.);
    f+=(vec2(h,k)-.5)*.6;
    float d=length(f),aa=length(fwidth(p));
    return step(1.-much,k)*(1.-smoothstep(.03+.05*h*h,.03+.05*h*h+max(aa,.02),d))*(.45+.55*sin(Offset.w*(2.+5.*h)+h*40.));
}
vec4 riftColor() {
    float t=Offset.w/Burst.w;
    vec2 p=local*vec2(1.52,1.63);
    p.y-=.10;
    // First a line of light cuts the air, then it opens, and in the end it heals to the same line.
    float gate=smoothstep(0.,.10,t)*(1.-smoothstep(.88,.97,t));
    float open=smoothstep(.07,.27,t)*(1.-smoothstep(.70,.88,t));
    open*=1.+.05*sin(t*34.)*open;
    float tall=1.06*gate,y=p.y/max(.01,tall),taper=max(0.,1.-y*y);
    // Both lips breathe on their own, but they always meet in the points.
    float lip=sign(p.x)*7.3,flow=t*3.2;
    float wave=(soft(vec2(p.y*2.1+lip,flow))-.5)*.055+(soft(vec2(p.y*7.3-lip,flow*2.3))-.5)*.028+(soft(vec2(p.y*21.+lip,flow*5.))-.5)*.016;
    float bend=.075*sin(p.y*2.4+.6)*taper;
    float x=p.x-bend,border=open*taper*(.44+wave)+.010*sqrt(taper);
    float aside=abs(x)-border,above=(abs(y)-1.)*tall;
    // The lips are steep near the points, the slope keeps the lines equally thin there.
    float slope=inversesqrt(1.+pow(open*.95*y/max(tall,.2),2.));
    float sd=above>0.?length(vec2(max(aside,0.),above)):aside*slope;
    float aa=max(.0015,length(vec2(dFdx(p.x),dFdy(p.y))));
    float hole=clamp(.5-sd/aa,0.,1.)*step(.001,open);
    float surge=smoothstep(.27,.53,t)*(1.-smoothstep(.55,.74,t));

    // The world bends towards the opening.
    vec2 uv=gl_FragCoord.xy*Screen.xy;
    vec2 sampleAt=mix(uv,pivot,.17*open*exp(-max(sd,0.)*6.5));
    if(View.w>.5) sampleAt=clamp(sampleAt,vec2(Core.w*Burst.x+.001,.002),vec2((Core.w+1.)*Burst.x-.001,.498));
    vec4 sky=texture(Scene,sampleAt);
    vec3 color=sky.rgb;
    if(hole>0.) {
        float r=length(p*vec2(1.25,.8)),turn=1.5/(r+.35)+t*4.2;
        vec2 q=mat2(cos(turn),sin(turn),-sin(turn),cos(turn))*p;
        float fog=soft(q*2.6+3.)*.55+soft(q*5.7-t*3.)*.30+soft(q*12.)*.15;
        float arm=smoothstep(.40,.80,fog),deep=smoothstep(.55,.95,soft(q*1.7+9.));
        vec3 far=vec3(.006,.004,.016)+Edge.rgb*(.020+.26*arm*arm)+Core.rgb*.10*arm*arm*arm;
        far+=Edge.gbr*.09*deep*(1.-arm);
        vec2 screen=(gl_FragCoord.xy-pivot/Screen.xy)*Screen.y;
        float s=stars(screen*46.,.30)+.7*stars(screen*88.+31.,.24);
        far+=mix(Core.rgb,vec3(1.),.6)*s*(1.-.5*arm);
        // A bright well in the depth, where the body goes.
        float well=exp(-r*(8.-2.*surge));
        far+=(Core.rgb*.50*well+Edge.rgb*.22*exp(-r*3.6))*(.25+1.0*surge);
        far+=Edge.rgb*.45*exp(sd*20.);
        color=mix(color,far,hole);
    }
    float rim=abs(sd);
    vec3 light=Core.rgb*(1.10*exp(-rim*150.)+.22*exp(-rim*50.))+Edge.rgb*(.46*exp(-rim*20.)+.11*exp(-rim*5.));
    // A second, thinner lip floats around the first one and is torn here and there.
    float thread=abs(sd-.045-.075*soft(vec2(p.y*3.4+lip,flow*1.6)));
    light+=mix(Edge.rgb,Core.rgb,.4)*exp(-thread*120.)*.75*smoothstep(.38,.62,soft(vec2(p.y*5.+lip,flow*2.)))*open*step(0.,sd);
    light*=gate*(1.+.45*surge);
    float seal=smoothstep(.80,.90,t)*(1.-smoothstep(.93,.985,t));
    light+=Core.rgb*seal*exp(-abs(x)*80.)*smoothstep(0.,.3,taper);
    vec2 fade=smoothstep(vec2(1.52,1.63),vec2(1.05,1.25),abs(p));
    light*=Edge.w*fade.x*fade.y;
    // Bright places keep the color of the lips.
    color*=1.-min(.85,.75*max(light.r,max(light.g,light.b)))*(1.-hole);
    return vec4(color+light,max(sky.a,min(1.,hole+length(light))));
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
