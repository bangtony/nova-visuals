#version 330
#extension GL_ARB_separate_shader_objects : require
uniform sampler2D Sampler0;
layout(location=0) in vec2 place;
layout(location=1) flat in vec4 ink;
layout(location=2) flat in int kind;
layout(location=3) flat in float light;
layout(location=4) flat in float seconds;
layout(location=5) in vec2 pair;
layout(location=6) in vec2 circle;
layout(location=7) flat in float extra;
layout(location=0) out vec4 fragColor;

// The kinds and the sizes are the ones of LanguageCard. Everything repeats after 64 seconds, so each motion has a whole number of
// rounds in that time.
const int GLYPH=0,TROUGH=1,DROP=2;
const float TURN=6.28318530718,STEP=974./6.;
const vec2 CARD=vec2(1024.,196.),ROW=vec2(974.,90.);
float px;

float wave(float rounds,float shift) { return sin(TURN*(seconds*rounds/64.+shift)); }
float hash(vec2 p) {
    vec3 q=fract(p.xyx*.1031);
    q+=dot(q,q.yzx+33.33);
    return fract((q.x+q.y)*q.z);
}
float cut(float d) { return clamp(.5-d/px,0.,1.); }
float box(vec2 p,vec2 center,vec2 half_,float r) {
    vec2 q=abs(p-center)-half_+r;
    return length(max(q,0.))+min(max(q.x,q.y),0.)-r;
}
float join(float a,float b,float k) {
    float h=max(k-abs(a-b),0.)/k;
    return min(a,b)-h*h*k*.25;
}

vec4 glyph() {
    vec2 extent=fwidth(place),footprint=extent*vec2(textureSize(Sampler0,0));
    int n=int(clamp(ceil(max(footprint.x,footprint.y)*.5-.001),1.,3.));
    float a=0.;
    for (int y=0;y<n;y++) for (int x=0;x<n;x++) a+=textureLod(Sampler0,place+((vec2(x,y)+.5)/float(n)-.5)*extent,0.).a;
    // The loose letters fade out before the edge of the card.
    float d=box(pair,CARD*.5,CARD*.5,23.);
    return vec4(ink.rgb,a/float(n*n)*ink.a*smoothstep(-1.,-15.,d));
}
vec4 trough() {
    float d=box(place,ROW*.5,ROW*.5,22.);
    vec3 c=mix(vec3(.133),vec3(.894,.910,.945),light);
    vec2 r=place-pair;
    float close=exp(-dot(r,r)/9000.)*extra;
    c=mix(c,ink.rgb,close*mix(.10,.09,light));
    c=mix(c,mix(ink.rgb,vec3(1.),.25*(1.-light)),clamp((d+1.8)/px+.5,0.,1.)*exp(-dot(r,r)/16000.)*extra*.75);
    // Thin lines part the languages.
    float at=mod(place.x+STEP*.5,STEP)-STEP*.5;
    if (place.x>STEP*.5 && place.x<ROW.x-STEP*.5) c=mix(c,mix(vec3(.21),vec3(.80,.825,.88),light),cut(abs(at)-.6)*smoothstep(30.,18.,abs(place.y-45.))*.7);
    return vec4(c,cut(d)*ink.a);
}
vec4 drop_() {
    float lead=pair.x,trail=pair.y,charge=mod(extra,64.)/63.,flash=floor(extra/64.)/63.;
    float gap=abs(lead-trail),s=clamp(gap/260.,0.,1.);
    vec2 size=vec2(STEP*.5-6.,39.);
    float breath=charge*(1.6+1.4*sin(seconds*22.))+flash*3.;
    float d=box(place,vec2(lead,45.),size*vec2(1.-.10*s,1.-.05*s)+breath,17.+4.*s);
    if (gap>.3) {
        // While it flows, a neck joins the front with the rest that follows.
        float rest=box(place,vec2(trail,45.),size*vec2(1.-.50*s,1.-.42*s),17.+4.*s);
        float neck=box(place,vec2((lead+trail)*.5,45.),vec2(gap*.5+4.,39.*(1.-.74*s)),39.*(1.-.74*s));
        d=join(join(d,rest,26.*s+.01),neck,34.*s+.01);
    }
    vec3 A=ink.rgb,bright=mix(A,vec3(1.),.45);
    float inside=cut(d);
    float glow=exp(-max(d,0.)/8.)*(.10+.30*charge+.55*flash+.22*s)*(1.-inside);
    vec2 p=place;
    // Liquid light: slow bands bend through each other.
    float flow=sin(p.x*.045+1.7*wave(5.,0.)+p.y*.03)+sin(p.x*.021-p.y*.055+2.*wave(3.,.3)+1.3);
    float band=smoothstep(.75,1.9,flow);
    float fill=mix(.34,.30,light)+.10*(1.-p.y/90.)+.13*band+.30*charge+.35*flash;
    float rim=clamp((d+2.4)/px+.5,0.,1.);
    float top=smoothstep(60.,0.,p.y);
    vec3 c=mix(A,bright,.35*band+.5*flash);
    float a=mix(fill,.62+.38*top,rim*.85);
    c=mix(c,bright,rim*top*mix(.8,.2,light));
    a=clamp(a,0.,1.)*inside+glow;
    // Outside of the row its light stays faint.
    float edge=box(place,ROW*.5,ROW*.5,22.);
    a*=mix(1.,.45,smoothstep(0.,2.,edge));
    a+=(hash(gl_FragCoord.xy)-.5)/255.*step(.004,a);
    return vec4(c,a*ink.a);
}

#include <nova_visuals:flags.glsl>
// A small flag of cloth. It hangs on its left side, and the wind is stronger when the language is chosen.
vec4 flag() {
    float warm=clamp(pair.x,0.,1.),storm=pair.y,shift=extra*.17,way=clamp(place.x/1.5,0.,1.);
    float a=TURN*(place.x*.62-seconds*44./64.+shift),b=TURN*(place.x*.95+place.y*.22-seconds*71./64.+shift*2.);
    float power=(.030+.030*warm+.050*storm)*smoothstep(0.,.7,way);
    float slope=.7*cos(a)+.3*cos(b);
    vec2 p=place+vec2(0.,power*(.7*sin(a)+.3*sin(b)));
    float d=box(p,vec2(.75,.5),vec2(.75,.5),.13);
    vec3 c=flagColor(int(extra+.5),p,px);
    // The others rest until the cursor comes.
    float gray=dot(c,vec3(.299,.587,.114));
    c=mix(mix(vec3(gray),c,.80)*mix(.90,.98,light),c,warm);
    c*=1.+(.13+.12*warm)*slope*smoothstep(0.,.5,way);
    c+=.10*pow(max(slope,0.),4.)*(.4+.6*warm);
    c+=.14*storm*(1.-light);
    float rim=clamp((d+px*1.3)/px+.5,0.,1.);
    c=mix(c,mix(c*1.12+.10,c*.80,light),rim*.55);
    // A soft shadow below it.
    float shadow=exp(-max(box(p-vec2(0.,.07),vec2(.75,.5),vec2(.75,.5),.13),0.)*13.)*mix(.42,.20,light);
    float inside=cut(d);
    return vec4(c*inside/max(inside+(1.-inside)*shadow,1e-4),(inside+(1.-inside)*shadow)*ink.a);
}

void main() {
    float reveal=1.;
    if (circle.x!=0. || circle.y!=0.) {
        float d=length(circle);
        reveal=clamp(.5-(d-1.)/max(fwidth(d),1e-6),0.,1.);
        if (reveal<=0.) discard;
    }
    px=max(max(fwidth(place.x),fwidth(place.y)),1e-4);
    vec4 c=kind==GLYPH?glyph():kind==TROUGH?trough():kind==DROP?drop_():flag();
    c.a*=reveal;
    if (c.a<.002) discard;
    fragColor=c;
}
