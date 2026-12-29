#version 330
#extension GL_ARB_separate_shader_objects : require
// Red is the shape of the logo and the name, blue the light around them. Alpha is the outline of the logo, and green how far
// along it a point is. Below the logo green is the place of the letter in the name.
uniform sampler2D Sampler0;
// From the middle of the window, which is 1080 high.
layout(location=0) in vec2 place;
layout(location=1) flat in vec4 accent;
layout(location=2) flat in float seconds;
// The seconds of the opening and how much of the screen is gone. For the bar: its progress and, from 2 on, its opening.
layout(location=3) flat in vec2 phase;
layout(location=4) flat in float alpha;
layout(location=0) out vec4 fragColor;
const float light=0.,dyed=1.;
#include <nova_visuals:title_logo.glsl>

// See Loading: the picture, its corner, the middle of the logo and its size, where the name begins, and the bar.
const vec2 ART=vec2(900.,520.),CORNER=vec2(-450.,-290.),LOGO=vec2(0.,-84.),BAR=vec2(150.,2.5);
const float UNIT=280./88.,SPLIT=34.,NAME=230.;

vec4 art(vec2 at) {
    vec2 uv=(at-CORNER)/ART;
    return uv.x<0. || uv.y<0. || uv.x>1. || uv.y>1.?vec4(0.):textureLod(Sampler0,uv,0.);
}
void lay(inout vec3 color,vec4 what) { color=mix(color,what.rgb,clamp(what.a,0.,1.)); }

// Few small stars that light up and go out.
float sky(vec2 p,float least) {
    vec2 cell=floor(p/72.);
    if(dice(vec3(cell,7.))>.4) return 0.;
    float rounds=floor(5.+7.*dice(vec3(cell,1.))),glow=.5+.5*sin(TURN*(seconds*rounds/64.+dice(vec3(cell,2.))));
    vec2 d=p-(cell+.15+.7*vec2(dice(vec3(cell,3.)),dice(vec3(cell,4.))))*72.;
    float size=max(mix(.8,1.5,dice(vec3(cell,5.))),least);
    return glow*glow*exp(-dot(d,d)/(size*size));
}
vec4 mark(float open,float gone) {
    vec2 q=(place-LOGO)/UNIT/(1.+.09*gone);
    if(abs(q.x)>86. || abs(q.y)>76.) return vec4(0.);
    vec2 p=sway(q),at=LOGO+p*UNIT,extent=fwidth(place)/UNIT;
    vec4 tex=at.y>SPLIT-4.?vec4(0.):art(at);
    // Two lights run from the tip of the ring around both sides of the logo.
    float u=clamp(open/.95,0.,1.),head=1.12*u*u*(3.-2.*u);
    float drawn=smoothstep(head,head-.05,tex.g)*step(.001,open),d=(tex.g-head+.03)/.03,tip=exp(-d*d)*(1.-smoothstep(.85,1.,u));
    // The color rises in it like in a glass, and the outline sinks into it.
    float f=smoothstep(.62,1.42,open),level=mix(32.,-32.,f)+(1.-f)*(1.7*sin(p.x*.13+open*7.)+.9*sin(p.x*.27-open*9.));
    float filled=smoothstep(-1.6,1.6,p.y-level),edge=(p.y-level-1.)/2.2;
    vec4 body=living(q,p,vec2(tex.r*filled,tex.b*smoothstep(-14.,22.,p.y-level)),extent,smoothstep(1.35,2.,open));
    body.rgb=mix(body.rgb,vec3(1.),.7*exp(-edge*edge)*tex.r*(1.-smoothstep(.9,1.,f)));
    vec3 line=mix(mix(accent.rgb,vec3(1.),.35),vec3(1.),tip);
    float outline=tex.a*drawn*mix(1.,1.-filled,step(.001,f));
    float cover=outline+body.a*(1.-outline);
    return vec4(mix(body.rgb,line,outline/max(cover,1e-4)),cover);
}
vec4 name(float open) {
    if(place.y<SPLIT || place.y>170. || abs(place.x)>440.) return vec4(0.);
    // One letter after the other comes up from below.
    float k=clamp((open-1.-.42*art(vec2(place.x,100.)).g)/.55,0.,1.);
    k=1.-(1.-k)*(1.-k)*(1.-k);
    vec2 at=place-vec2(0.,20.*(1.-k));
    if(k<=0. || at.y<SPLIT) return vec4(0.);
    vec4 tex=art(at);
    // As in the title of the menu: the color and white run through the name, one round in 4 seconds.
    float run=1.-abs(2.*fract((place.x+NAME)/(4.*NAME)+seconds/4.)-1.);
    vec3 color=mix(mix(accent.rgb,vec3(1.),.12),vec3(1.),smoothstep(.1,.8,run));
    float halo=tex.b*mix(.10,.2,wave(16.,.3)),cover=tex.r+halo*(1.-tex.r);
    return vec4(mix(accent.rgb,color,tex.r/max(cover,1e-4)),cover*k);
}
vec4 bar() {
    // It opens from the middle.
    float open=clamp(phase.y-2.,0.,1.),wide=mix(BAR.y,BAR.x,1.-(1.-open)*(1.-open)*(1.-open)),px=fwidth(place.x);
    vec2 d=vec2(max(abs(place.x)-wide+BAR.y,0.),place.y);
    float track=1.-smoothstep(-.5*px,.5*px,length(d)-BAR.y);
    float head=mix(-wide+BAR.y,wide-BAR.y,phase.x);
    vec2 e=vec2(max(max(place.x-head,-wide+BAR.y-place.x),0.),place.y);
    float gap=length(e),fill=(1.-smoothstep(-.5*px,.5*px,gap-BAR.y))*open;
    // Brighter towards its end. A quiet light goes along it and lies around it.
    float along=clamp((place.x+wide)/max(head+wide,1.),0.,1.),glint=place.x-mix(-wide-60.,wide+60.,fract(seconds*24./64.));
    vec3 color=mix(accent.rgb*.8,mix(accent.rgb,vec3(1.),.42),along*along);
    color=mix(color,vec3(1.),.45*exp(-glint*glint/900.));
    float near=length(place-vec2(head,0.)),halo=open*(.20*exp(-gap*gap/70.)*along+.30*exp(-near*near/120.)*mix(.7,1.,wave(48.,0.)));
    float back=track*.10,cover=back+halo*(1.-back);
    vec4 all=vec4(mix(accent.rgb,vec3(1.),back/max(cover,1e-4)),cover);
    return vec4(mix(all.rgb,color,fill),mix(all.a,1.,fill));
}

void main() {
    if(phase.y>=2.) {
        fragColor=bar();
        fragColor.a*=alpha;
        return;
    }
    float open=phase.x,gone=phase.y,least=.6*fwidth(place.x);
    vec2 far=(place-LOGO)*vec2(.82,1.);
    float r2=dot(far,far);
    vec3 color=mix(vec3(.050,.041,.076),vec3(.021,.018,.033),smoothstep(0.,900.,sqrt(r2)));
    color+=accent.rgb*exp(-r2/105000.)*mix(.075,.125,wave(16.,0.))*smoothstep(0.,1.3,open);
    color+=mix(accent.rgb,vec3(1.),.55)*.42*sky(place,least)*smoothstep(.2,1.6,open);
    float stays=1.-smoothstep(0.,.42,gone);
    vec4 logo=mark(open,gone),words=name(open);
    lay(color,vec4(logo.rgb,logo.a*stays));
    lay(color,vec4(words.rgb,words.a*stays));
    // It opens softly from the middle and shows the game behind it.
    float g=gone*gone*(3.-2.*gone),edge=1.42*g,cover=smoothstep(edge-.4,edge+1e-4,min(length(place-vec2(0.,-40.))/1130.,1.));
    if(gone<=0.) cover=1.;
    color+=accent.rgb*.5*cover*(1.-cover)*smoothstep(0.,.2,gone);
    // Dark colors that change slowly would show steps.
    color+=(dice(vec3(gl_FragCoord.xy,1.))-.5)/255.;
    fragColor=vec4(color,cover*alpha);
}
