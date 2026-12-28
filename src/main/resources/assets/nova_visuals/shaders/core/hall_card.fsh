#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:voxel.glsl>
layout(location=0) in vec4 clip;
layout(location=1) in vec2 at;
layout(location=2) in float high;
layout(location=0) out vec4 fragColor;
#ifdef FROSTED
uniform sampler2D Frost; // what is behind the glass, see scene_frost.fsh
#endif
const float RADIUS=46.;
/** Laid over what is there already, both already multiplied. */
vec4 laid(vec4 below,vec3 rgb,float a) { return vec4(rgb*a+below.rgb*(1.-a),a+below.a*(1.-a)); }
/** Where the nearest point of the edge is, once around from the middle of the upper side, 0 to 1. */
float around(vec2 p,vec2 size) {
    vec2 a=abs(p),b=size-RADIUS;
    float bend=RADIUS*1.5708,part=b.x+b.y+bend;
    float s=a.x>b.x && a.y>b.y?b.x+RADIUS*atan(a.x-b.x,a.y-b.y):a.y-size.y>a.x-size.x?min(a.x,b.x):part-min(a.y,b.y);
    return (p.x>=0.?p.y>=0.?s:2.*part-s:p.y<0.?2.*part+s:4.*part-s)/(4.*part);
}
/** A light that runs along the edge and draws a tail behind it. */
float runner(float u,float head) { return max(exp(-fract(head-u)*9.),exp(-fract(u-head)*110.)); }
void main() {
#ifdef MIRRORED
    if (high<WATER) discard;
#endif
#ifdef CAST
    // Its shadow has the same round corners, and grows with it.
    vec2 q=abs(at)-item_.state.xy+RADIUS;
    if (length(max(q,0.))+min(max(q.x,q.y),0.)-RADIUS>-(1.-item_.rest[0].z)*180.) discard;
    fragColor=vec4(1.);
    return;
#endif
    vec2 size=item_.state.xy,k=abs(at)-size+RADIUS;
    float far=length(max(k,0.))+min(max(k.x,k.y),0.)-RADIUS,soft=max(fwidth(far),.5);
    float in_=smoothstep(soft*.5,-soft*.5,far),hot=item_.shape.w,here=item_.rest[0].z,t=stage_.tone.w;
    vec3 tone=item_.shape.rgb;
    float light=lit(clip),low=.5-.5*at.y/size.y;
    vec2 spot=item_.rest[0].xy*size,tail=item_.rest[1].xy*size,to=at-spot;
    // The edge lives while the pointer is there: it breathes, waves go along it, two lights run around it, and it leans towards the pointer.
    float breath=.5+.5*sin(t*1.9),flow=0.,runs=0.,leans=0.;
    vec3 live=tone;
    if (hot>.004) {
        float u=around(at,size),head=t*.115+.018*sin(t*.8);
        flow=.5+.27*sin(12.5664*u-t*1.15)+.23*sin(31.4159*u+t*1.6+1.3);
        runs=runner(u,head)+.75*runner(u,head+.5);
        leans=exp(-dot(to,to)/26000.);
        // Its color drifts a little to both sides.
        live=clamp(tone*(1.+.24*sin(vec3(0.,2.1,4.2)+6.2832*u+t*.7)),0.,1.2);
        live=mix(live,vec3(1.),.30*min(runs,1.));
    }
    float glows=.24+.10*breath+.20*flow+.40*runs+.34*leans;
    // The glow around it, wider where more is going on.
    float halo=exp(-max(far,0.)*mix(.085,.034,hot*clamp(.25*breath+.45*flow+.5*runs+.4*leans,0.,1.)))*smoothstep(86.,40.,far)*(1.-in_)*(.10+hot*glows);
    vec4 c=vec4(live*halo,halo*.35);
    // The lake shines softly through the dark glass, a little more above than behind the words.
    vec3 glass=mix(mix(vec3(.052,.047,.068),vec3(.030,.028,.042),low),mix(vec3(.915,.918,.950),vec3(.965,.968,.985),low),light);
#ifdef FROSTED
    if (item_.rest[2].z>.5) {
        vec4 behind=textureLod(Frost,clip.xy/clip.w*.5+.5,0.);
        c=laid(c,behind.rgb/max(behind.a,.001),in_*smoothstep(.0,.05,behind.a));
    }
#endif
    c=laid(c,glass,in_*mix(.60,.79,smoothstep(.0,.70,low)));
    // A light in its color behind the thing, with two rings on the floor of the card.
    vec2 mid=(at-vec2(0.,size.y*.26))/vec2(size.x*.95,size.x*1.05);
    float shine=exp(-dot(mid,mid)*(2.6-.5*breath*hot));
    c.rgb+=tone*shine*in_*mix(.34+(.24+.12*breath)*hot,.16+.14*hot,light);
    vec2 floor_=(at-vec2(0.,-size.y*.235))/vec2(1.,.30);
    float r=length(floor_),w=max(fwidth(r),.6),turned=atan(floor_.y,floor_.x);
    float ring=smoothstep(w+1.6,1.2,abs(r-size.x*.70))*.55+smoothstep(w+1.2,.8,abs(r-size.x*.56))*.38*smoothstep(-.1,.1,sin(turned*9.+t*.5));
    c.rgb+=tone*(ring*(.42+.58*hot)+exp(-pow(r/(size.x*.60),2.)*2.)*(.10+.16*hot))*in_*mix(1.,.55,light);
    // Waves go out over the floor.
    float beat=fract(t*.36);
    c.rgb+=tone*smoothstep(w+3.,.6,abs(r-size.x*(.30+.62*beat)))*beat*(1.-beat)*1.5*hot*in_*mix(1.,.55,light);
    // The light of the edge falls into the glass.
    c.rgb+=live*exp(min(far,0.)*.052)*in_*hot*(.03+.07*flow+.17*runs+.05*breath)*mix(1.,.5,light);
    // One wave runs through the card from where the pointer came in.
    float came=item_.rest[1].z,front=distance(at,item_.rest[2].xy*size)-came*820.;
    c.rgb+=mix(tone,vec3(1.),.3)*exp(-front*front/(front>0.?500.:9000.))*exp(-came*2.6)*hot*in_*.34;
    // A stripe of light runs over it while the pointer is there.
    float run=fract(t*.16)*3.4-1.2,stripe=exp(-pow((at.x/size.x+at.y/size.y*.45-run)*5.,2.));
    c.rgb+=(tone*.4+.6)*stripe*in_*.075*hot;
    float near=exp(-dot(to,to)/52000.)*hot;
    c.rgb+=tone*(near*.13+exp(-dot(to,to)/6000.)*hot*.07)*in_;
    // Under the pointer the glass shows its pixels. They light up around it, glimmer, and go out behind it one after the other.
    const float CELL=20.;
    vec2 cell=(floor(at/CELL)+.5)*CELL,in_cell=abs(at-cell),way=tail-spot;
    float along=clamp(dot(cell-spot,way)/max(dot(way,way),1.),0.,1.),reach=mix(112.,54.,along),own=hash(cell*.137+3.);
    float bright=smoothstep(1.,.0,distance(cell,spot+way*along)/reach)*(1.-.62*along);
    bright*=bright*(.30+.70*(.5+.5*sin(t*(1.6+1.8*own)+own*43.)));
    float tile=smoothstep(CELL*.5-1.2+soft*.5,CELL*.5-1.2-soft*.5,max(in_cell.x,in_cell.y));
    c.rgb+=mix(tone,vec3(1.),light>.5?0.:.18*bright)*bright*tile*hot*in_*mix(mix(.62,.26,smoothstep(.55,.72,low)),.30,light);
    // The edge. It is brighter close to the pointer, and above.
    float line=smoothstep(3.6,1.9,abs(far+2.2));
    vec3 rim=mix(mix(vec3(1.),vec3(.45,.46,.55),light),live*mix(1.25,.95,light),clamp(.25+hot*.75,0.,1.));
    c=laid(c,rim,line*clamp(mix(.16,.05,low)+(.22+.10*breath+.14*flow+.75*runs)*hot+.65*near,0.,1.));
    // Another one is in front now.
    c.rgb*=1.-.30*item_.rest[0].w*(1.-light);
    c*=here;
    if (c.a<.002) discard;
    fragColor=vec4(c.rgb*item_.state.z,c.a);
}
