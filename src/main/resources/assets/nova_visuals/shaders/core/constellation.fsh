#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};
layout(std140) uniform Figure {
    vec4 star[20];
    vec4 spark[20];
    vec4 link[28];
    vec4 leave[5];
};
layout(location=0) in vec2 uv;
layout(location=1) in vec3 local;
layout(location=2) flat in vec4 info;
layout(location=3) flat in vec4 extra;
layout(location=0) out vec4 fragColor;

const float TAU=6.2831853;
#define CORE ColorModulator.rgb
#define EDGE TextureMat[0].xyz
#define STYLE int(TextureMat[0].w+.5)
#define OPACITY TextureMat[1].y
#define GLOW TextureMat[1].z
#define NOW ColorModulator.w

float hash(vec2 p) {
    vec3 q=fract(p.xyx*.1031);
    q+=dot(q,q.yzx+33.33);
    return fract((q.x+q.y)*q.z);
}
float noise(vec2 p) {
    vec2 i=floor(p),f=fract(p);
    f=f*f*(3.-2.*f);
    return mix(mix(hash(i),hash(i+vec2(1.,0.)),f.x),mix(hash(i+vec2(0.,1.)),hash(i+1.),f.x),f.y);
}
float wave(vec3 p) {
    float t=TextureMat[3].z;
    if(t<0. || t>2.4) return 0.;
    float d=distance(p,star[int(TextureMat[2].w+.5)].xyz)-2.9*t;
    return exp(-d*d*13.)*exp(-1.3*t);
}
// A line of the given half width that never becomes thinner than a pixel.
float hair(float d,float width,float px) {
    float w=max(width,px*.75);
    return exp(-d*d/(w*w))*min(1.,.35+width/w);
}
float hair(float d,float width) { return hair(d,width,fwidth(d)); }
// Light adds up over a dark background and still covers a bright sky.
void emit(vec3 light,float cover) {
    light*=OPACITY;
    if(max(max(light.r,light.g),light.b)<.0025) discard;
    fragColor=vec4(light,.8*clamp(cover*OPACITY,0.,1.));
}

void drawStar() {
    vec2 p=uv;
    float r=length(p),px=fwidth(r);
    if(r>1.) discard;
    float edgeFade=(1.-r)*(1.-r);
    float core=exp(-r*r*330.),body=exp(-r*r*70.);
    float halo=(.050/(r*r*4.+.055)-.010)*edgeFade;
    vec2 a=abs(p),d=abs(vec2(p.x+p.y,p.x-p.y))*.7071;
    float major=exp(-a.x*5.2)*exp(-a.y*70.)+exp(-a.y*4.4)*exp(-a.x*70.);
    float minor=exp(-d.x*12.)*exp(-d.y*90.)+exp(-d.y*12.)*exp(-d.x*90.);
    float rays=(major+.45*minor)*edgeFade*(STYLE==1?.45:1.)*smoothstep(.5,1.25,extra.z+.35);
    vec3 light=vec3(core*1.5+major*.35*body);
    light+=mix(mix(CORE,EDGE,.35*info.y),vec3(1.),.35)*(body*.95+rays*.95);
    // Like real stars, some burn closer to the edge color than others.
    vec3 warm=mix(CORE,EDGE,.15+.7*info.y);
    light+=mix(EDGE,warm,exp(-r*6.))*halo*(STYLE==1?1.6:1.25)*GLOW;
    float cover=core+body*.8+halo*.55*GLOW+rays*.5;
    // A ripple marks the moment when the star takes its place.
    float t=extra.x;
    if(extra.y>.5 && t<1.1) {
        float left=1.-t/1.1;
        float ripple=hair(r-(.08+.88*(1.-exp(-2.7*t))),.016,px)*left*left*smoothstep(0.,.16,t);
        light+=mix(CORE,EDGE,.4)*ripple*.75;
        cover+=ripple*.4;
    }
    if(STYLE==2 && extra.y>.5) {
        float open=smoothstep(.1,1.1,t),angle=atan(p.y,p.x)/TAU+.5;
        float ring=hair(r-.43,.012,px)*step(angle,open);
        float ticks=hair((fract(angle*8.+NOW*.24)-.5)*r*.785,.011,px)*step(.47,r)*step(r,.54);
        light+=mix(CORE,EDGE,.35)*(ring*.55+ticks*.5)*open;
        cover+=(ring+ticks)*.35*open;
    }
    emit(light*info.z*mix(1.,info.w,.8),cover*info.z);
}

void drawLink() {
    float len=info.w,along=uv.x*len,y=uv.y*.13,px=fwidth(y),apart=extra.w;
    float energy=wave(local),charge=extra.z,b=extra.y;
    // No solid line: light streams from star to star, straight but never still. Close to the
    // stars it is dense. When they fly apart it breaks into separate streaks.
    float ahead=info.y>.5?along:len-along,s=ahead-NOW*.85;
    float flow=.62*noise(vec2(s*4.6,info.y*90.))+.38*noise(vec2(s*12.-NOW*.7,info.y*57.+NOW*.5));
    float root=exp(-9.*min(along,len-along));
    float body=mix(.40+1.15*flow*flow*1.6,2.3*smoothstep(.46,.68,flow),apart*(1.-.7*root))+.5*root;
    float width=.0036+.0062*flow+.004*root;
    float thread;
    if(STYLE==2) {
        // Golden beads and dashes run along the line.
        float cell=abs(fract((ahead-NOW*.16)*7.5)-.5),soft=fwidth(along)*7.5;
        float dash=1.-smoothstep(.30-soft,.30+soft,cell);
        float gap=(cell-.5)/.055,off=y/.0085;
        thread=hair(y,width,px)*mix(dash,.6,smoothstep(.3,1.2,soft))+.9*exp(-gap*gap-off*off);
    } else if(STYLE==1) {
        // Two silk threads of gas wound around each other.
        float twist=(.012+.016*flow)*sin(along*13.-NOW*2.6+info.y*TAU);
        thread=.62*(hair(y-twist,width*.9,px)+hair(y+twist,width*.9,px));
    } else thread=hair(y,width,px);
    thread*=body;
    float edgeFade=1.-uv.y*uv.y;
    edgeFade*=edgeFade;
    float glow=max(.0019/(y*y+.0016)-.03,0.)*edgeFade*GLOW*(STYLE==1?1.5:1.);
    glow*=.45+.75*body;
    // A slow glint runs through every line, a fast wave follows every hit.
    float run=along-fract(NOW*.23+info.y)*(len+1.)+.5,tip=(len-along)*13.;
    float glint=exp(-run*run*90.);
    float head=extra.x*exp(-tip*tip);
    float power=.60+.85*glint+1.7*energy+2.1*head+2.*charge;
    vec3 tone=mix(mix(EDGE,CORE,.62),vec3(1.),clamp(.25*glint+.55*energy+.6*head+.75*charge,0.,.95));
    float shown=info.z*smoothstep(0.,.05,along)*smoothstep(0.,.05,len-along+head);
    if(b>0.) shown*=smoothstep(b*2.4-.25,b*2.4+.1,noise(vec2(along*16.,info.y*90.)));
    vec3 light=tone*thread*power+mix(EDGE,tone,.15)*glow*power*.62;
    emit(light*shown,(thread*.75+glow*.32)*min(power,1.3)*shown);
}

void drawMote() {
    float r=length(uv);
    if(r>1.) discard;
    vec2 a=abs(uv);
    float s=exp(-r*r*14.)*1.1+.6*(exp(-a.x*3.2)*exp(-a.y*15.)+exp(-a.y*3.2)*exp(-a.x*15.));
    s*=(1.-r*r)*info.z;
    emit(mix(mix(EDGE,CORE,.35+.65*info.y),vec3(1.),exp(-r*r*20.)*.7)*s,s*.5);
}

void drawTail() {
    float x=uv.x,y=uv.y/(.10+.90*x);
    float t=exp(-y*y*7.)*x*x+exp(-y*y*60.)*x*.9;
    t*=(1.-smoothstep(.93,1.,x)*.4)*info.z;
    emit(mix(EDGE,mix(CORE,vec3(1.),.45),x*exp(-y*y*9.))*t*1.15,t*.5);
}

void drawCloud() {
    float r=dot(uv,uv);
    if(r>1.) discard;
    float fall=(1.-r)*(1.-r);
    vec2 p=uv*1.9+info.y*37.+vec2(NOW*.05,-NOW*.035);
    float n=noise(p+1.3*noise(p*1.6+NOW*.06))*.65+noise(p*3.1-NOW*.08)*.35;
    float d=fall*smoothstep(.26,.86,n)*info.z*GLOW;
    emit(mix(EDGE,CORE,smoothstep(.45,.95,n)*.75)*d*.52,d*.20);
}

// Small signs built from arcs, bars and dots.
float glyph(vec2 p,int kind,float px) {
    const float W=.011;
    if(kind%4==0) return hair(length(p)-.052,W,px)+hair(length(p),W*1.3,px);
    if(kind%4==1) return max(hair(length(p-vec2(0.,.02))-.045,W,px)*step(p.y,.02),hair(p.x,W,px)*step(abs(p.y),.065));
    if(kind%4==2) return max(hair(abs(p.x)-.026,W,px)*step(abs(p.y),.055),hair(abs(p.y)-.055,W,px)*step(abs(p.x),.05));
    return max(hair(length(p-vec2(-.028,0.))-.034,W,px),hair(length(p-vec2(.03,0.))-.034,W,px)*step(0.,p.x));
}

void drawDial() {
    float r=length(uv),px=fwidth(r);
    if(r>1. || r<.52) discard;
    float angle=atan(uv.y,uv.x)/TAU+.5,open=info.w,charge=extra.x;
    float drawn=smoothstep(0.,.12,open*1.12-angle);
    float outer=angle*72.+NOW*.5,inner=angle*12.-NOW*.12;
    float s=hair(r-.972,.0042,px)+.7*hair(r-.925,.003,px)+.55*hair(r-.745,.003,px)+.35*hair(r-.60,.0026,px);
    float major=step(mod(floor(outer),6.),.5);
    s+=hair((fract(outer)-.5)*TAU/72.*r,.0032,px)*step(.925,r)*step(r,mix(.948,.972,major))*(.55+.45*major);
    // Signs sit in twelve fields between two circles.
    s+=.9*glyph(vec2((fract(inner)-.5)*TAU/12.*r,r-.835),int(mod(floor(inner),12.)),px);
    s+=.45*hair((fract(inner+.5)-.5)*TAU/12.*r,.0028,px)*step(.745,r)*step(r,.925);
    // Beads travel along the inner circle.
    float bead=(fract(angle*5.+NOW*.06)-.5)*TAU/5.*r,off=r-.60;
    s+=1.4*exp(-(bead*bead+off*off)*3200.);
    off=r-.972;
    float haze=.0012/(off*off+.003)*GLOW*(1.-smoothstep(.97,1.,r));
    float sweep=.5+.5*cos((angle-NOW*.045)*TAU);
    sweep=.55+.45*sweep*sweep*sweep;
    vec3 tone=mix(mix(EDGE,CORE,.45+.3*sweep),vec3(1.),charge*.6);
    float power=info.z*drawn*sweep*(.62+1.3*charge);
    emit((tone*s+EDGE*haze*.5)*power,(s*.42+haze*.12)*power);
}

void drawFlash() {
    vec2 p=abs(uv);
    float r=length(p);
    if(r>1.) discard;
    float fade=(1.-r)*(1.-r);
    float core=.012/(r*r+.012),streak=exp(-p.y*95.)*exp(-p.x*2.6)+.6*exp(-p.x*110.)*exp(-p.y*4.);
    float s=(core*.85+streak*.9)*fade*info.z;
    float veil=exp(-r*3.4)*fade*info.z*.34*GLOW;
    emit(mix(CORE,vec3(1.),clamp(core+streak,0.,1.))*s+EDGE*veil,s*.6+veil*.3);
}

void drawRing() {
    float r=length(uv)*3.1,b=info.w,px=fwidth(r);
    float d=r-2.85*(1.-exp(-3.4*b));
    if(abs(d)>.6 || r>3.1) discard;
    float line=hair(d,.012,px)*1.1+hair(d+.13+.12*b,.007,px)*.45;
    float trail=(d<0.?exp(d*7.):exp(-d*30.))*.22*GLOW;
    float power=info.z*info.z;
    emit((mix(CORE,vec3(1.),.4)*line+EDGE*trail)*power,(line*.45+trail*.25)*power);
}

void main() {
    int kind=int(info.x+.5);
    if(kind==0) drawStar();
    else if(kind==1) drawLink();
    else if(kind==2) drawMote();
    else if(kind==3) drawTail();
    else if(kind==4) drawCloud();
    else if(kind==5) drawDial();
    else if(kind==6) drawFlash();
    else drawRing();
}
