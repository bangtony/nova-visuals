#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform Projection { mat4 ProjMat; };
#include <nova_visuals:space.glsl>
layout(location=0) flat out vec3 paint;
layout(location=1) out vec2 st;
layout(location=2) flat out float halo; // how much larger the glow is than the block, 1 for none, below 0 for a wide glow without a block
// The galaxy, so far away that each of its blocks is only a small square of light. Most of them are dim and colored: rust, rose, slate
// and blue, in patches with dark places between them. In the arms are heaps of pale ones, and only a few single blocks are really
// bright, each with a small soft glow. Three other galaxies are much further away. All counts are in SpaceScene as one number.
const int OWN=92000,SMALL=3200;
float dice(float n,float k) { return hash(vec2(n*.731+k*13.7,k*7.93+floor(n/257.)*.619)); }
float bell(float a,float b) { return sqrt(-2.*log(max(a,1e-4)))*cos(TAU*b); }
float cloud(vec2 p) { return noise(p)*.55+noise(p*2.1+9.)*.29+noise(p*4.3+21.)*.16; }
/** Where an arm is at this distance from the middle, the same as in title_deep.fsh. */
float arm(float r) { return -3.4*log(max(r,.02)); }
void main() {
    int n=gl_VertexIndex/6,c=gl_VertexIndex%6;
    float i=float(n),t=seconds(),size=0.,own=dice(i,42.),b=dice(i,1.),d=dice(i,2.),e=dice(i,3.),f=dice(i,4.),shine=0.;
    vec3 at,color;
    halo=1.;
    if (n<OWN) {
        float part=dice(i,41.),r,w,high=.007*bell(dice(i,43.),dice(i,44.));
        vec2 p;
        if (part<.54) {
            // The dim blocks: everywhere, more of them near the arms.
            r=.97*pow(b,.62);
            w=d*TAU;
            if (e<.55) w=arm(r)+floor(e*36.)*3.14159+bell(f,fract(d*37.))*.42;
            p=vec2(cos(w),sin(w))*r;
            float patch_=cloud(p*5.5+3.),hue=cloud(p*4.1+31.)+.30*(fract(e*71.)-.5),deep=cloud(p*8.7+47.);
            vec3 warm=mix(vec3(.66,.25,.17),vec3(.62,.38,.26),smoothstep(.40,.60,deep)),cold=mix(vec3(.20,.27,.62),vec3(.40,.50,.72),smoothstep(.40,.60,deep));
            color=mix(warm,mix(vec3(.82,.42,.50),cold,smoothstep(.50,.58,hue)),smoothstep(.38,.46,hue));
            shine=(.17+.70*own*own)*smoothstep(.30,.60,patch_)*(1.12-.50*r);
            high*=1.7;
        } else if (part<.80) {
            // The arms: pale heaps in a row, no closed bands.
            r=.09+.89*pow(b,.80);
            float thin=step(.70,d);
            w=arm(r)+(floor(e*2.)+.5*thin)*3.14159+bell(f,fract(d*37.))*(.19+.10*r);
            p=vec2(cos(w),sin(w))*r;
            float full=smoothstep(.44,.66,cloud(p*9.+13.)),hue=cloud(p*6.+61.);
            color=mix(vec3(1.,.70,.72),vec3(.72,.80,1.),smoothstep(.42,.60,hue));
            color=mix(color,vec3(1.,.93,.90),own*own);
            shine=(.10+.62*own*own)*full*(1.-.45*thin)*(1.05-.35*r);
        } else if (part<.885) {
            // Heaps: everyone of a group stands around one place in an arm.
            float g=floor(i/170.),k=dice(g,61.);
            r=.14+.84*k;
            w=arm(r)+floor(dice(g,62.)*2.)*3.14159+(dice(g,63.)-.5)*.70;
            float wide=(.007+.018*dice(g,64.))*sqrt(-log(max(b,1e-3)));
            r+=wide*cos(d*TAU);
            w+=wide*sin(d*TAU)/max(r,.1);
            p=vec2(cos(w),sin(w))*r;
            float tone=dice(g,65.);
            color=mix(tone<.35?vec3(1.,.46,.52):tone<.60?vec3(.50,.62,1.):vec3(1.,.84,.88),vec3(1.,.95,.95),own*own*.8);
            shine=.10+.66*own*own;
        } else if (part<.985) {
            // The middle: a heap of cream and gold with gaps in it.
            r=.082*sqrt(-log(max(b,1e-3)))*(.40+.60*e);
            w=d*TAU;
            p=vec2(cos(w),sin(w))*r;
            color=mix(vec3(1.,.90,.70),vec3(1.,.62,.30),smoothstep(.45,.62,cloud(p*30.+5.)));
            shine=(.10+.62*own*own)*smoothstep(.24,.60,cloud(p*22.+77.));
            high=.030*bell(dice(i,43.),dice(i,44.))*exp(-r*r*60.);
        } else {
            // The bright ones, each for itself.
            r=.06+.98*pow(b,.60);
            w=e<.62?arm(r)+floor(e*31.)*3.14159+bell(f,fract(d*37.))*.24:d*TAU;
            p=vec2(cos(w),sin(w))*r;
            color=mix(d<.5?vec3(1.,.78,.84):vec3(.80,.86,1.),vec3(1.),.35);
            shine=(.55+.45*own)*(.82+.18*sin(t*(.5+2.2*e)+i));
            halo=6.+5.*own*own;
        }
        at=from(p,high);
        size=halo>1.?.95+.75*own:.66+.34*own;
        if (part<.64 && own<.0045) {
            // All of them together give a wide soft light, weak and in the color of their place.
            halo=-(34.+26.*fract(own*913.7));
            shine=.085*(1.2-.6*r);
        }
        // What is nearer is not larger, else one would see that these are blocks next to each other.
        size*=-at.z/AWAY;
        if (halo==1.) shine*=.86+.14*sin(t*(.4+1.6*e)+i);
    } else {        int g=(n-OWN)/SMALL;
#ifdef CAMP
        vec3 heart=g==0?vec3(.205,.090,-1.):g==1?vec3(-.560,.215,-1.):vec3(.440,.205,-1.);
#elif defined(MIRAGE)
        vec3 heart=g==0?vec3(-.385,.215,-1.):g==1?vec3(.430,.085,-1.):vec3(.345,.245,-1.);
#else
        vec3 heart=g==0?vec3(-.095,.215,-1.):g==1?vec3(.600,-.035,-1.):vec3(-.205,.060,-1.);
#endif
        float wide=(g==0?.036:g==1?.046:.026)*AWAY,r=.05+.95*pow(b,.9),spin=t*.012;
        vec3 p=vec3(0.);
        vec3 tone=g==0?vec3(1.,.28,.50):g==1?vec3(.36,.56,1.):vec3(1.,.50,.24),warm=vec3(1.,.92,.84);
        if (g==0) {
            // One with a bar: its two arms begin at the ends of it.
            if (dice(i,7.)<.34) p=vec3(bell(b,d)*.15,bell(e,f)*.040,0.);
            else {
                r=.32+.68*pow(b,.8);
                float w=floor(d*2.)*3.14159-2.3*log(r/.32)+bell(e,f)*(.10+.10*r);
                p=vec3(cos(w),sin(w),0.)*r;
            }
            if (fract(own*77.)<.30) p.xy=vec2(cos(d*TAU),sin(d*TAU))*sqrt(b)*.80;
            p.xy=turn(spin)*p.xy;
            p.y*=.68;
        } else if (g==1) {
            // One that is seen nearly from its side: a thin line with a ball in the middle and a dark band through it.
            float w=d*TAU+spin;
            if (dice(i,7.)<.30) p=vec3(bell(e,f)*.13,bell(b,d)*.085,0.);
            else p=vec3(cos(w)*r,sin(w)*r*.085+bell(e,f)*.018,0.);
            if (p.y<0. && p.y>-.030 && abs(p.x)<.72) p.y-=.032;
        } else {
            // One without any order: some heaps next to each other.
            float h=floor(dice(i,7.)*5.);
            vec2 o=h<1.?vec2(0.):vec2(cos(h*1.9+.4),sin(h*1.9+.4)*.62)*(.30+.11*h);
            p=vec3(o+vec2(bell(b,d),bell(e,f)*.8)*(h<1.?.24:.10+.02*h),0.);
            tone=h==2.?vec3(1.,.30,.42):h==4.?vec3(.62,.56,1.):tone;
        }
        r=length(p.xy);
        at=heart*AWAY+vec3(turn(g==0?.5:g==1?-.42:1.1)*p.xy*wide,0.);
        color=mix(tone,warm,exp(-r*r*(g==2?9.:22.))*.85);        shine=(.09+.50*own*own)*(1.15-.55*min(r,1.));
        size=.55+.30*own;
        if (own>.985) {
            color=mix(tone,vec3(1.),.6);
            shine=.8;
            halo=5.;
        } else if (own<.010) {
            halo=-(17.+13.*fract(own*913.7));
            color=tone;
            shine=.10;
        }
    }    // Every square is turned in its own way.
    vec2 q=turn(dice(i,51.)*TAU)*vec2(c==1||c==2||c==4?1.:-1.,c==2||c==4||c==5?1.:-1.)*size*abs(halo);
    st=vec2(c==1||c==2||c==4?1.:-1.,c==2||c==4||c==5?1.:-1.)*abs(halo);
#ifdef CAMP
    color*=vec3(.86,1.,1.08);
#elif defined(MIRAGE)
    // Violet and rose, and its heart stays warm.
    color=mix(color,vec3(dot(color,vec3(.42,.34,.24)))*vec3(1.02,.66,1.52),.42);
#endif
    paint=color*shine;
    gl_Position=ProjMat*vec4(at+vec3(q,0.),1.);
}