#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform Projection { mat4 ProjMat; };
#include <nova_visuals:beach.glsl>
layout(location=0) in vec3 Position;
layout(location=1) in vec2 Sprite;
layout(location=2) in vec4 Tint;
layout(location=3) in vec4 Light;  // how free, how much sun, how much of the lamps, and what it is
layout(location=4) in vec4 Motion; // its numbers, and how it moves
layout(location=0) out vec2 uv;
layout(location=1) out vec4 tint;
layout(location=2) out vec3 light;
layout(location=3) out vec3 world;
layout(location=4) flat out int kind;
layout(location=5) out float far;

// The kinds and motions of BeachScene.
const int SKY=4,SHORE=5,HALO=7;
const int PALM=1,BUSH=2,GULL=3,PARROT=4,DOLPHIN=5,BOAT=6,FLOAT=7,CRAB=8,TURTLE=9,HANG=10,BALLOON=11,BALL=12,CLOTH=13;

/** The nose looks along x. Turns it to where it goes. */
vec3 along(vec3 p,vec3 on) {
    vec3 side=normalize(vec3(-on.z,0.,on.x)),up=cross(side,on);
    return on*p.x+up*p.y+side*p.z;
}
vec3 flight(float t,float n,bool parrot) {
    if (parrot) {
        // Out of the forest, in a wide curve over the beach and back.
        float a=t*.30-n*.17;
        return vec3(-2.+15.*cos(a)+.6*sin(a*3.+n),4.4+1.5*sin(a*2.+.6)+.25*sin(t*1.1+n*2.)+n*.30,-19.+8.*sin(a)-n*.5);
    }
    float a=t*(.115+.013*n)*(n<2.5?1.:-1.)+n*2.1;
    return vec3(4.+(10.+2.6*n)*cos(a)+1.4*sin(a*2.3+n),6.3+1.0*sin(a*1.7+n*1.3)+.6*n,-31.+(8.+1.5*n)*sin(a));
}
void main() {
    float t=seconds();
    kind=int(Light.w*255.+.5);
    vec3 m=floor(Motion.xyz*255.+.5),p=Position;
    int how=int(Motion.w*255.+.5);
    float show=ModelViewMat[0].x,hide=0.;
    if (kind==SHORE) {
        float s=shore(p.xz),q=along(p.xz);
        p.y=surface(p.xz,s,q,edge(q));
    } else if (how==PALM) {
        // A leaf swings around its foot, and its blades tremble at their tips.
        // No two leaves do the same: each has its own swing and its own small gusts.
        float a=m.x*.0246,u=Motion.y,g=gust(p.xz),own=noise(vec2(t*.62+a*5.,a*3.))*2.-1.,shiver=g*g*Motion.z;
        vec2 stem=lean(p);
        p.y+=u*u*(g*(.12*sin(t*1.45+a*4.)+.05*sin(t*3.1+a*2.3))+(.10+.20*g)*own)+shiver*.050*sin(t*7.3+a*3.+u*13.);
        p.x+=u*u*g*(.17+.09*sin(t*1.2+a*1.7)+.08*own)+shiver*.034*sin(t*6.1+a*2.+u*19.);
        p.z+=u*u*g*(.09*sin(t*1.33+a*2.9)+.06*own)+shiver*.020*sin(t*5.7+a+u*9.);
        p.xz+=stem;
    } else if (how==BUSH) {
        float g=gust(p.xz*.3);
        p.xz+=.045*g*vec2(sin(t*1.1+p.x*.9+p.z*.7),sin(t*.9+p.x*.6))*clamp(p.y,0.,1.5);
        p.y+=.030*g*sin(t*1.4+p.x*1.3+p.z*.8);
    } else if (how==GULL || how==PARROT) {
        bool parrot=how==PARROT;
        vec3 at=flight(t,m.x,parrot),on=normalize(flight(t+.12,m.x,parrot)-at);
        // They beat a few times and glide in between.
        float beats=parrot?1.:smoothstep(-.25,.35,sin(t*.62+m.x*2.4)),wing=(parrot?.70:.50)*sin(t*(parrot?13.:7.5)+m.x*1.9)*beats+.10;
        if (m.y>.5) {
            float side=sign(p.z),w=abs(p.z),bend=m.y>1.5?wing*1.45-.30:wing;
            if (m.y>1.5) { p.y+=.24*sin(wing); w-=.24; p.z=side*(.24*cos(wing)+w*cos(bend)); p.y+=w*sin(bend); }
            else { p.z=side*w*cos(wing); p.y+=w*sin(wing); }
        } else p.y-=.05*wing;
        float bank=clamp((flight(t+.6,m.x,parrot).z-at.z)*.05,-.4,.4);
        p.yz=turn(bank)*p.yz;
        p=at+along(p*(parrot?1.15:1.25),on);
        hide=1.-show;
    } else if (how==DOLPHIN) {
        // A family of three. They come by in leaps, and nobody knows when.
        float every=21.,k=t/every+.35,n=floor(k),own=(k-n)*every-m.x*.62-.4,way=hash(n+4.)<.5?-1.:1.,leap=1.55;
        float x=own*4.3-19.+p.x*.0,high=1.45+.35*hash(n+m.x),h=own/leap,arc=sin(fract(h)*3.14159),go=cos(fract(h)*3.14159);
        bool out_=mod(floor(h),2.)<.5;
        vec3 at=vec3(way*x+3.,out_?high*arc-.42:-.6-.5*arc,-19.5-m.x*1.5-3.*hash(n+9.));
        float slope=(out_?high*go:-.5*go)*3.14159/leap/4.3;
        // The body bends with the leap.
        p.y+=-.16*p.x*p.x*(out_?1.:-.4)+.05*sin(t*7.+m.x)*min(p.x,0.);
        p=at+along(p*1.25,normalize(vec3(way,slope,0.)));
        hide=hash(n*3.1+2.)<.80 && own>0. && own<9.5?0.:1.;
#ifdef BAY
        // There is land at the side.
        if (at.x<-9.) hide=1.;
#endif
    } else if (how==BOAT) {
        // A sailing boat crosses the whole sea and comes back later.
        float x=mod(t*.42+95.,150.)-75.,roll=.035*sin(t*.9)+.05;
        p.xy=turn(roll)*p.xy;
        p.yz=turn(.05*sin(t*.7+1.))*p.yz;
        p=vec3(-x,.05*sin(t*.8)-.1,-66.)+vec3(-p.x,p.y,-p.z)*1.7;
    } else if (how==FLOAT) {
        // What swims on its place: m.x is the number of the place.
#ifdef BAY
        vec3 at=m.x<.5?vec3(2.15,0.,-10.2):m.x<1.5?vec3(10.5,0.,-21.):vec3(-5.5,0.,-27.);
#else
        vec3 at=m.x<.5?vec3(6.5,0.,-15.):m.x<1.5?vec3(13.5,0.,-26.):vec3(-3.5,0.,-25.);
#endif
        float a=t*.9+m.x*2.;
        p.xy=turn(.055*sin(a))*p.xy;
        p.yz=turn(.045*sin(a*.83+1.))*p.yz;
        p.xz=turn(.10*sin(t*.23+m.x)+(m.x<.5?.5:0.))*p.xz;
        p+=at+vec3(.12*sin(t*.31+m.x),SEA+.045*sin(a*.9+.6),.1*sin(t*.27));
    } else if (how==CRAB) {
        // It runs sideways, stops, looks and runs on.
        float k=t*.16+m.x*.37,n=floor(k),f=k-n,x0=hash(n+m.x*31.),x1=hash(n+1.+m.x*31.),go=smoothstep(.45,.72,f),runs=step(.45,f)*step(f,.72);
#ifdef BAY
        vec2 at=m.x<.5?vec2(-1.75,1.55):m.x<1.5?vec2(5.6,-1.4):vec2(1.70,2.30);
#else
        vec2 at=m.x<.5?vec2(-2.55,.75):m.x<1.5?vec2(-4.6,-3.9):vec2(-1.75,2.35);
#endif
        p.x+=mix(x0,x1,go)*1.1-.55;
        if (m.y>.5) p.y+=max(0.,.035*sin(t*31.+m.y*2.1))*runs+(m.y>8.5?.03*max(0.,sin(t*2.1+m.y))*(1.-runs):0.);
        else p.y+=.008*sin(t*23.)*runs;
        p.xz+=at;
        p.y+=sand(p.xz,shore(p.xz));
    } else if (how==TURTLE) {
        float a=t*.055+.6,s=sin(a);
        if (m.y>.5) p.y+=(abs(p.z)-.2)*.55*sin(t*1.5+(m.y>1.5?1.2:0.));
        vec2 on=normalize(vec2(-sin(a)*2.6,cos(a)*1.5));
#ifdef BAY
        vec2 at=vec2(-1.6,-9.6)+vec2(cos(a)*2.6,s*1.5);
#else
        vec2 at=vec2(4.9,-4.6)+vec2(cos(a)*2.6,s*1.5);
#endif
        p.xz=at+on*p.x+vec2(-on.y,on.x)*p.z;
        p.y+=SEA-.045+.035*sin(t*.8)+swell(shore(p.xz),along(p.xz))*.9;
    } else if (how==HANG) {
        // It hangs from a place that does not move, m.y is how far below it is.
        float w=Motion.y;
        p.x+=w*w*.42*sin(t*1.15+m.x);
        p.z+=w*w*.22*sin(t*.93+m.x*1.7);
    } else if (how==BALLOON) {
        float x=mod(t*.20+42.,110.)-55.;
        p=p*2.1+vec3(x,15.5+.8*sin(t*.21),-62.);
        hide=1.-show;
    } else if (how==BALL) {
        // The wind plays with it.
        float x=.34*sin(t*.37)+.10*sin(t*.83+1.);
        p.xy=turn(-x/.21)*p.xy;
#ifdef BAY
        const vec2 BALL_AT=vec2(1.35,-3.55);
#else
        const vec2 BALL_AT=vec2(-3.55,-1.05);
#endif
        p+=vec3(BALL_AT.x+x,.21+sand(BALL_AT,shore(BALL_AT)),BALL_AT.y);
    } else if (how==CLOTH) {
        float w=Motion.y;
        p.z+=w*(.10*sin(t*3.1-w*5.+m.x)+.05*sin(t*5.3-w*8.));
        p.y+=w*.05*sin(t*2.7-w*4.);
    }
    if (hide>.5) p.y=-50.;
    tint=Tint;
    light=Light.rgb;
    uv=Sprite;
    if (kind==HALO) {
        p+=vec3(Sprite,.02);
        uv=sign(Sprite);
    }
    world=p;
    vec3 at=p+ModelOffset;
    far=-at.z;
    gl_Position=ProjMat*vec4(at,1.);
}