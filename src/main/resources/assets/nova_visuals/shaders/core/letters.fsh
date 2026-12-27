#version 330
#extension GL_ARB_separate_shader_objects : require
uniform sampler2D Sheet;
layout(location=0) in vec2 uv;
layout(location=1) flat in int kind;
layout(location=2) flat in float opacity;
layout(location=3) flat in float heat;
layout(location=4) flat in float light;
layout(location=5) flat in float clock;
layout(location=6) flat in vec3 accent;
layout(location=7) flat in vec4 fronts;
layout(location=8) flat in vec2 center;
layout(location=0) out vec4 fragColor;

#include <nova_visuals:flags.glsl>

// The colors are premultiplied: what glows is added without covering anything.
const int COMES=1,SPARK=2,CLOTH=3;
const float COME=.50;
const vec2 MENU=vec2(2150.,1400.);

float hash(vec2 p) {
    vec3 q=fract(p.xyx*.1031);
    q+=dot(q,q.yzx+33.33);
    return fract((q.x+q.y)*q.z);
}
vec4 glow(vec3 c,float a) { return vec4(c*a,a*light); }

// The flag of the language spreads over the menu in the circle of the theme change. A second circle clears it for the new texts.
vec4 cloth() {
    vec2 h=abs(uv-MENU*.5)-MENU*.5+46.;
    float pixel=max(length(fwidth(uv))*.7071,1e-3),window=clamp(.5-(length(max(h,0.))-46.)/pixel,0.,1.);
    if (window<=0.) discard;
    vec2 r=uv-center;
    float d=length(r),time=clock;
    vec2 p=uv/MENU*vec2(1.5,1.);
    float a=p.x*7.5-time*7.+1.4*sin(p.y*3.1+time*2.),b=p.x*13.+p.y*5.-time*10.;
    float slope=.62*cos(a)+.38*cos(b),height=.62*sin(a)+.38*sin(b);
    p+=vec2(.010*slope,.030*height);
    float shade=1.+.30*slope;
    vec3 c=flagColor(int(fronts.z+.5),p,pixel/MENU.y*1.2)*shade;
    c+=vec3(1.)*pow(max(slope,0.),6.)*.16;
    float inside=clamp(.5-(d-fronts.x)/pixel,0.,1.);
    // Nothing of the page shines through. Only the hem of the second circle is a little transparent, like silk.
    float hem=(d-fronts.y)/(30.+150.*clamp((time-COME)/.5,0.,1.));
    float alpha=inside*(time<COME?1.:clamp(.5+(d-fronts.y)/pixel,0.,1.)*mix(.35,1.,smoothstep(0.,1.,hem)));
    c*=mix(1.,.72,smoothstep(.55,1.,length(p-vec2(.75,.5))));
    vec4 result=vec4(clamp(c,0.,1.)*alpha,alpha);

    // The edges of both circles shine.
    float left=1.-smoothstep(.30,.55,time),k=time-COME,right=smoothstep(0.,.04,k)*(1.-smoothstep(.30,.55,k));
    vec3 bright=mix(accent,vec3(1.),.45*(1.-light));
    float e1=(d-fronts.x),e2=(d-fronts.y);
    float edge=left*(exp(-e1*e1/40.)*.85+exp(-abs(e1)/46.)*.34)+right*(exp(-e2*e2/90.)*.60+exp(-abs(e2)/60.)*.26);
    // It gathers in the flag and bursts out of it.
    float core=smoothstep(.12,.48,time)*(1.-smoothstep(COME,COME+.42,time));
    edge+=core*(.60*exp(-d*d/2600.)+.20*exp(-d*d/26000.));
    result+=glow(bright,min(edge,1.)*mix(1.,.6,light));
    result*=window;
    if (result.a<.002 && max(max(result.r,result.g),result.b)<.003) discard;
    return result+(hash(gl_FragCoord.xy)-.5)/255.*vec4(1.,1.,1.,0.);
}

void main() {
    if (kind==CLOTH) {
        fragColor=cloth();
        return;
    }
    if (kind==SPARK) {
        float a=exp(-dot(uv,uv)*5.)*smoothstep(1.,.7,length(uv))*opacity;
        if (a<.003) discard;
        fragColor=glow(mix(accent,vec3(1.),.45*(1.-light)),a);
        return;
    }
    vec2 texel=1./vec2(textureSize(Sheet,0)),extent=fwidth(uv),footprint=extent/texel;
    int n=int(clamp(ceil(max(footprint.x,footprint.y)*.5-.001),1.,3.));
    vec4 c=vec4(0.);
    for (int y=0;y<n;y++) for (int x=0;x<n;x++) c+=textureLod(Sheet,uv+((vec2(x,y)+.5)/float(n)-.5)*extent,0.);
    c/=float(n*n);
    vec4 result=c;
    if (heat>.01) {
        float around=0.;
        for (int i=0;i<8;i++) {
            float angle=float(i)*.785398;
            vec2 d=vec2(cos(angle),sin(angle))*texel;
            around+=textureLod(Sheet,uv+d*2.4,0.).a*.085+textureLod(Sheet,uv+d*5.2,0.).a*.045;
        }
        float halo=around*heat*(1.-c.a);
        if (kind==COMES) {
            vec3 hot=mix(mix(accent,vec3(1.),.42),accent*.92,light);
            result.rgb=mix(c.rgb,hot*c.a,heat*.9);
            result+=vec4(accent*halo*mix(1.,.55,light),halo*mix(.12,.55,light));
        } else {
            // On the flag they are white with a shadow.
            result.rgb=mix(c.rgb,vec3(c.a),heat);
            result.a+=halo*.62;
        }
    }
    result*=opacity;
    if (result.a<.002 && max(max(result.r,result.g),result.b)<.002) discard;
    fragColor=result;
}
