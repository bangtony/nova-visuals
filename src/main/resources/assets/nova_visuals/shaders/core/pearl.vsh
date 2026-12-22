#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:pearl.glsl>
layout(std140) uniform Projection { mat4 ProjMat; };
layout(location=0) out vec2 uv;
layout(location=1) flat out int kind;
layout(location=2) out vec4 info; // strength, then what the kind needs

// Quads of one pearl. The numbers are repeated in PearlRenderer.
const int LINES=96, STRANDS=96, AHEAD=48, SPARKS=64, WALLS=24, BURST=48;
const float SPREAD=5.;

vec3 eyeSpace(vec3 p) { return mat3(ModelViewMat)*p; }
// The menu preview has no perspective and no distance.
bool flatView() { return ProjMat[3][3]>.5; }
float away(vec3 p) { return flatView()?0.:length(p); }
float thickness(vec3 p) { return Look.x+Look.y*away(p); }
void hide() { gl_Position=vec4(0.,0.,-2.,1.); }
// Moves a point toward the eye, in blocks. It stays at the same place on the screen,
// but the edge of the next block no longer cuts holes into it.
float pull=0.,most=.3;
void show(vec3 view) {
    if(!flatView()) {
        float l=max(length(view),1e-4);
        view*=1.-min(pull,most*l)/l;
    }
    gl_Position=ProjMat*vec4(view,1.);
}

// The aim in the first person. The real path lies in one plane with the eye, so on the screen it would run to the
// crosshair and drop from there at a right angle.
bool arched() { return State.x==AIM && !flatView() && dot(Place[0].xyz,Place[0].xyz)<1.; }
// How far the line is beside the real path. It leaves that side slowly and ends exactly where the pearl falls,
// which makes one round arc on the screen.
vec3 arc(float n,vec3 p,float near) {
    vec3 right=vec3(ModelViewMat[0][0],ModelViewMat[1][0],ModelViewMat[2][0]);
    vec3 up=vec3(ModelViewMat[0][1],ModelViewMat[1][1],ModelViewMat[2][1]);
    float q=1.-sqrt(clamp(n/END,0.,1.)),q2=q*q,k=length(Hand.xyz);
    return (length(p)+k*near)/(length(Place[0].xyz)+k)*(right*dot(Hand.xyz,right)*q+up*dot(Hand.xyz,up)*q2*q2*q);
}
vec3 track(float n) {
    int leg=0;
    for(int i=1;i<4;i++) if(n>Speed[i].w) leg=i;
    float d=Place[leg].w,m=n-Speed[leg].w,s=d*(1.-pow(d,m))/(1.-d);
    vec3 p=Place[leg].xyz+Speed[leg].xyz*s;
    p.y-=.03*d/(1.-d)*(m-s);
    return p;
}
vec3 path(float n) {
    vec3 p=track(n);
    // The line leaves the hand and joins the path that starts at the eyes.
    float b=1.-clamp(n/Hand.w,0.,1.);
    if(State.x>.5) b*=1.-clamp(n/max(NOW,.001),0.,1.);
    b*=b*b;
    if(arched()) {
        vec3 ahead=vec3(ModelViewMat[0][2],ModelViewMat[1][2],ModelViewMat[2][2]);
        return p+ahead*dot(Hand.xyz,ahead)*b+arc(n,p,b);
    }
    return p+Hand.xyz*b;
}
// The arc is beside the real path, where a wall may stand. The same picture closer to the eye does not run into it.
void clear(float n) {
    if(!arched()) return;
    vec3 p=track(n);
    float beside=length(arc(n,p,0.));
    most=.95;
    pull=max(pull,length(path(n))*(1.-min(1.,.7/max(beside,1e-4))));
}
// The aim starts almost along the view, where a very short step is mostly rounding error.
float nextStep() { return arched()?.2:.05; }
vec3 heading(float n) { float d=arched()?.2:.06; return normalize(path(n+d)-path(max(n-d,0.))); }
// Two strands wind around the path.
vec3 strand(float n,float turn,float radius) {
    if(arched()) {
        // Only across the line as the eye sees it. A strand that comes straight at the eye would show sharp corners.
        vec3 p=path(n),across=cross(heading(n),p);
        return p+across*radius*sin(turn)/max(length(across),1e-5);
    }
    vec3 up=normalize(cross(Side.xyz,heading(n)));
    return path(n)+radius*(cos(turn)*Side.xyz+sin(turn)*up);
}
// How far the strands of the aim have turned. Along the arc all turns look equally long.
float wound(float n) { return arched()?min(END,40.)*sqrt(max(n,0.)/END):n*min(1.,55./END); }
void strip(vec3 a,vec3 b,float side,float wide) {
    vec3 p=eyeSpace(a),across=cross(eyeSpace(b)-p,flatView()?vec3(0.,0.,-1.):normalize(p));
    float l=length(across);
    across=l>1e-7?across/l:vec3(1.,0.,0.);
    show(p+across*side*SPREAD*thickness(a)*wide);
}
void sprite(vec3 p,vec2 corner,float radius) {
    vec3 view=eyeSpace(p);
    view.xy+=corner*radius;
    show(view);
}
void lying(vec3 p,vec3 n,vec3 u,vec2 corner,float radius) {
    vec3 v=cross(n,u);
    p+=n*.015+(u*corner.x+v*corner.y)*radius;
    // A touch closer to the eye, so that the ground does not flicker through it.
    if(!flatView()) p*=.996;
    show(eyeSpace(p));
}
float easeOut(float t) { t=1.-clamp(t,0.,1.); return 1.-t*t*t; }

void main() {
    int id=gl_VertexIndex/4,n=gl_VertexIndex%4;
    vec2 corner=vec2(n==1||n==2?1.:-1.,n>=2?1.:-1.);
    bool aim=State.x==AIM,fell=State.x==FELL;
    int style=int(Normal.w+.5);
    float fade=Beam.y,now=min(NOW,END),reach=END*State.z;
    // The tail runs into the place of the landing.
    float tail=fell?1.-clamp(AGE/.42,0.,1.):1.;
    uv=corner;
    info=vec4(0.);
    kind=LINE;

    if(id<LINES) {
        float t=(float(id)+(corner.x>0.?1.:0.))/float(LINES),tick,wide,strength;
        if(aim) {
            // The arc bends the most near the hand.
            tick=reach*(arched()?t*t:t);
            wide=style==1?.5:style==2?.4:1.;
            // Thin at the hand, which is closer to the eyes than anything else.
            wide*=mix(.3,1.,smoothstep(0.,3.,tick));
            strength=(style==1?.6:style==2?.4:1.)*Look.w*fade*smoothstep(-.1,.7,tick);
        } else {
            if(tail<=0.) { hide(); return; }
            tick=mix(max(0.,now-26.*tail),now,t);
            wide=.25+1.9*t*t;
            strength=t*sqrt(t)*tail;
        }
        // Three rays need more room than one.
        if(Color.r<0.) wide*=1.55;
        info=vec4(strength,aim?0.:1.,smoothstep(0.,1.5,reach-tick),0.);
        if(aim) {
            pull=.8*smoothstep(4.,1.,reach-tick);
            clear(tick);
        }
        // Where the path runs straight away from the eye, many of its pieces lie on one spot and would glitter.
        if(!flatView()) {
            vec3 at=path(tick);
            float open=smoothstep(.02,.14,length(cross(normalize(at+1e-5),heading(tick))));
            info.x*=mix(.12,1.,open);
            wide*=mix(.45,1.,open);
        }
        strip(path(tick),path(tick+nextStep()),corner.y,wide);
        uv=vec2(tick,corner.y*SPREAD);
        return;
    }
    id-=LINES;
    if(id<2*STRANDS) {
        int which=id/STRANDS;
        id%=STRANDS;
        if(aim && style==2) {
            // Dots run along the path.
            if(which==1) { hide(); return; }
            float gap=max(.9,END/90.),tick=(float(id)+fract(CLOCK*2.2))*gap;
            if(tick>reach) { hide(); return; }
            vec3 p=path(tick);
            float bright=pow(fract(tick/11.-CLOCK*1.5),5.);
            kind=DOT;
            info=vec4(Look.w*fade*(.75+.35*bright)*smoothstep(.3,2.,tick)*smoothstep(0.,1.2,reach-tick),tick/45.,0.,0.);
            clear(tick);
            sprite(p,corner,thickness(p)*(4.2+2.4*bright)*mix(.45,1.,smoothstep(0.,5.,tick)));
            return;
        }
        if(aim && style!=1 || tail<=0.) { hide(); return; }
        float t=(float(id)+(corner.x>0.?1.:0.))/float(STRANDS),tick,radius,strength,wide,turn=float(which)*TAU*.5;
        if(aim) {
            tick=reach*(arched()?t*t:t);
            vec3 p=path(tick);
            clear(tick);
            radius=(flatView()?.42:.055+.0042*away(p))*smoothstep(0.,5.,tick)*smoothstep(0.,3.,reach-tick);
            wide=.75;
            strength=Look.w*fade*smoothstep(.2,1.4,tick);
            turn+=wound(tick)-CLOCK*4.;
        } else {
            // They open up behind the pearl like a wake.
            tick=mix(max(0.,now-20.*tail),now,t);
            radius=(flatView()?.75:.34)*(1.-t)*smoothstep(0.,3.,tick)+.02;
            wide=.55;
            strength=.8*t*tail;
            turn+=tick*.85-CLOCK*3.;
        }
        info=vec4(strength,aim?0.:1.,1.,0.);
        float next=tick+nextStep();
        strip(strand(tick,turn,radius),strand(next,turn+wound(next)-wound(tick),radius),corner.y,wide);
        // Not a braid of its own, only one of its colors.
        info.w=1.+float(which);
        uv=vec2(tick,corner.y*SPREAD);
        return;
    }
    id-=2*STRANDS;
    if(id==0) {
        if(Beam.z<.5) { hide(); return; }
        float open=Mark.w*(aim?smoothstep(.82,1.,State.z):1.),size=Side.w*Mark.x*(1.+.024*away(Land.xyz));
        kind=MARK;
        pull=1.1;
        info=vec4((aim?Look.w*fade:fell?fade*mix(.8,1.,smoothstep(0.,.2,AGE)):.8)*open,fell?1.:0.,0.,0.);
        lying(Land.xyz,Normal.xyz,Turn.xyz,corner,size*(2.-open)*(fell?1.+.5*easeOut(AGE*4.):1.));
        return;
    }
    if(id==1) {
        // A small light over the marker. From far away the marker itself is seen edge-on.
        if(Beam.z<.5 || fell) { hide(); return; }
        kind=GLOW;
        vec3 p=Land.xyz+Normal.xyz*Side.w*.35;
        info=vec4(Mark.w*(aim?Look.w*fade*smoothstep(.82,1.,State.z):.8)*(.62+.14*sin(CLOCK*4.7)),0.,0.,0.);
        sprite(p,corner,Side.w*(.8+.034*away(p)));
        return;
    }
    if(aim) { hide(); return; }
    id-=2;
    if(id<AHEAD) {
        float t=(float(id)+(corner.x>0.?1.:0.))/float(AHEAD),tick=mix(now,END,t);
        if(fell) { hide(); return; }
        kind=DASH;
        info=vec4(.5*smoothstep(0.,2.5,tick-now),0.,0.,0.);
        strip(path(tick),path(tick+.05),corner.y,.5);
        uv=vec2(tick,corner.y*SPREAD);
        return;
    }
#ifdef HIDDEN
    hide();
#else
    id-=AHEAD;
    if(id==0) {
        // A ring jumps off the hand and grows across the path.
        float t=NOW/10.;
        if(t>=1. || fell) { hide(); return; }
        kind=RING;
        info=vec4((1.-t)*(1.-t),0.,0.,0.);
        vec3 way=heading(2.);
        lying(path(1.7+t*1.5),way,normalize(cross(way,abs(way.y)>.9?vec3(1.,0.,0.):vec3(0.,1.,0.))),corner,(flatView()?1.6:.95)*(.12+.88*easeOut(t)));
        return;
    }
    if(id==1) {
        kind=GLOW;
        vec3 p=fell?Land.xyz+Normal.xyz*.15:path(now);
        float size=Side.w*(fell?.6+3.6*easeOut(AGE/.38):.62+.03*away(p));
        info=vec4(fell?(1.-smoothstep(0.,.4,AGE))*(flatView()?.8:mix(.25,1.,smoothstep(1.5,6.,away(p)))):1.,0.,0.,0.);
        sprite(p,corner,size);
        return;
    }
    id-=2;
    if(id<SPARKS) {
        vec3 r=random3(float(id)+3.);
        const float LIFE=17.;
        float age=mod(NOW-float(id)*LIFE/float(SPARKS),LIFE),born=NOW-age;
        kind=DOT;
        if(born>0. && born<=END) {
            // Dust of the trail, left behind and slowly falling.
            float t=age/LIFE;
            vec3 p=path(born)+(r-.5)*(.12+.055*age)*(flatView()?2.2:1.)-vec3(0.,.0011*age*age,0.);
            info=vec4((1.-t)*(1.-t),r.x,0.,0.);
            sprite(p,corner,(thickness(p)*2.2+.012)*(1.2-t)*(.5+r.y));
            return;
        }
        if(!fell || Beam.w<.5 || Beam.z<.5) { hide(); return; }
        // Light keeps rising where the pearl fell.
        float t=fract(AGE*(.45+.35*r.z)+r.x),around=r.y*TAU+AGE*.7;
        vec3 p=Land.xyz+vec3(cos(around),0.,sin(around))*(.18+.5*r.z)*Side.w*1.7+vec3(0.,t*(2.2+2.*r.x)*(flatView()?1.6:1.),0.);
        info=vec4(fade*smoothstep(0.,.12,t)*(1.-t)*smoothstep(.1,.5,AGE)*(flatView()?1.:smoothstep(.35,1.4,away(p))),r.x,0.,0.);
        sprite(p,corner,(thickness(p)*1.8+.01)*(.6+r.y));
        return;
    }
    id-=SPARKS;
    float grown=easeOut(LIT/.4),height=Beam.x*grown;
    if(id==0) {
        if(Beam.w<.5) { hide(); return; }
        float v=corner.x*.5+.5;
        vec3 p=Land.xyz+vec3(0.,v*height,0.);
        kind=CORE;
        info=vec4(fade*(flatView()?1.:smoothstep(.5,2.6,length(Land.xz))),v*height,v,0.);
        vec3 view=eyeSpace(p),across=normalize(cross(eyeSpace(vec3(0.,1.,0.)),flatView()?vec3(0.,0.,-1.):normalize(view)));
        float spread=7.;
        show(view+across*corner.y*spread*(flatView()?.11:.045+.0021*away(p)));
        uv=vec2(v,corner.y*spread);
        return;
    }
    id-=1;
    if(id<WALLS) {
        if(Beam.w<.5) { hide(); return; }
        float at=(float(id)+(corner.x>0.?1.:0.))/float(WALLS),v=corner.y*.5+.5,tall=min(height,13.*grown);
        vec3 out_=vec3(cos(at*TAU),0.,sin(at*TAU));
        float radius=Side.w*(.72+.2*easeOut(LIT/.6))*(flatView()?.6:1.);
        vec3 p=Land.xyz+out_*radius+vec3(0.,v*tall,0.);
        float facing=abs(dot(normalize(vec3(p.x,0.,p.z)+1e-5),out_));
        if(flatView()) facing=abs(eyeSpace(out_).z);
        // The pearl brings the player right here. The light must not get in the way of a fight.
        float side=length(Land.xz),inside=flatView()?0.:1.-smoothstep(radius*.8,radius*2.2,side);
        kind=TUBE;
        info=vec4(fade*(flatView()?1.:mix(.24,1.,smoothstep(1.5,6.,side))),v,v*tall,mix(1.-facing,.5,inside));
        uv=vec2(at,v);
        show(eyeSpace(p));
        return;
    }
    id-=WALLS;
    if(id==0) {
        float t=AGE/.75;
        if(!fell || t>=1. || Beam.z<.5) { hide(); return; }
        kind=WAVE;
        pull=1.1;
        info=vec4((1.-t)*(1.-t),easeOut(t),0.,0.);
        lying(Land.xyz,Normal.xyz,Turn.xyz,corner,Side.w*5.2);
        return;
    }
    if(!fell) { hide(); return; }
    id-=1;
    vec3 r=random3(float(id)+97.),s=random3(float(id)+211.);
    float life=.55+.65*r.z,t=AGE/life;
    if(t>=1.) { hide(); return; }
    vec3 way=normalize(r*2.-1.+1e-3);
    if(dot(way,Normal.xyz)<0.) way=reflect(way,Normal.xyz);
    way=normalize(way+Normal.xyz*.55);
    float slow=(1.-exp(-3.2*AGE))/3.2;
    vec3 p=Land.xyz+Normal.xyz*.08+way*(2.5+5.5*s.x)*slow*(flatView()?1.6:1.)-vec3(0.,3.4*AGE*AGE,0.);
    kind=DOT;
    info=vec4((1.-t)*sqrt(1.-t)*1.2,s.y,0.,0.);
    sprite(p,corner,(thickness(p)*2.6+.014)*(1.25-t)*(.6+s.z));
#endif
}
