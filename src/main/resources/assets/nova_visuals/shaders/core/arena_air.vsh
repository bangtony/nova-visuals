#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform Projection { mat4 ProjMat; };
#include <nova_visuals:arena.glsl>
layout(location=0) out vec2 st;
layout(location=1) flat out vec4 paint; // the color, and how much of what is behind it is hidden
layout(location=2) flat out float soft;
// Embers that rise from the lava, ash that sinks, sparks of the four fires, and what flies away when somebody dies. All of them are in KillStage as one number.
const int EMBERS=230,ASH=EMBERS+130,SPARKS=ASH+72,LAST=SPARKS+170;
void main() {
    int q=gl_VertexIndex/6,c=gl_VertexIndex%6;
    vec2 corner=vec2(c==1||c==2||c==4?1.:-1.,c==2||c==4||c==5?1.:-1.);
    float n=float(q),t=seconds(),a=hash(vec2(n,1.7)),b=hash(vec2(n,9.1)),d=hash(vec2(n,23.9)),e=hash(vec2(n,57.3)),size=0.,spin=0.,tall=1.;
    st=corner;
    soft=1.;
    paint=vec4(0.);
    vec3 p=vec3(0.);
#ifdef STAGE
    // Dust. It only shines where the light of the lamp falls through it.
    if (q<EMBERS) {
        float k=t*(.018+.016*a)+b,life=fract(k),own=n+floor(k)*61.;
        p=vec3(hash(own)*9.-5.5,mix(6.,.05,life),hash(own+5.)*9.-4.);
        p.xz+=vec2(sin(t*.37+n),cos(t*.29+n*2.))*.35;
        vec2 off=abs(p.xz-p.y*vec2(-.375,.65));
        float inside=smoothstep(1.75,1.5,max(off.x,off.y));
        size=.010+.010*e;
        soft=.2;
        size*=smoothstep(.8,2.4,length(turned(p)+arena_.ModelOffset));
        paint=vec4(vec3(1.,.90,.72)*(.07+.62*inside)*smoothstep(0.,.1,life)*smoothstep(1.,.9,life)*(.6+.4*sin(t*(.9+d)+n)),0.);
    }
    p=turned(p);
    gl_Position=size<=0.?vec4(0.,0.,-2.,1.):ProjMat*vec4(p+arena_.ModelOffset+vec3(corner*size,0.),1.);
    return;
#endif
#ifdef HALL
#ifdef SHRINE
    if (q<70) {
        // Leaves of the bamboo sink outside.
        float k=t*(.045+.030*a)+b,life=fract(k),own=n+floor(k)*61.;
        p=vec3(hash(own)*22.-11.,mix(6.5,-2.6,life),-8.2-hash(own+5.)*13.);
        p.xz+=vec2(life*2.5+.5*sin(t*.8+n),.4*cos(t*.6+n*2.));
        size=.050+.030*e;
        spin=t*(a-.5)*3.+n;
        tall=.18+.22*abs(sin(t*(1.+1.2*d)+n));
        soft=.1;
        float show=smoothstep(0.,.06,life)*smoothstep(1.,.95,life);
        paint=vec4(mix(vec3(.13,.24,.12),vec3(.30,.44,.20),d)*show,show*.95);
    } else if (q<130) {
        // Fireflies between the stems.
        float w=(a-.5)*2.2,r=9.+15.*b;
        p=vec3(sin(w)*r+sin(t*.31+n)*1.2,-2.1+2.6*d+.35*sin(t*.57+n*2.),-cos(w)*r+cos(t*.27+n*3.)*.9);
        size=.034;
        paint=vec4(vec3(.72,1.,.34)*pow(max(0.,sin(t*(.6+.5*e)+n*7.)),3.)*1.2,0.);
    } else if (q<220) {
        // Dust under the roof. It shines where the moon comes in.
        float k=t*(.014+.014*a)+b,life=fract(k),own=n+floor(k)*61.;
        p=vec3(hash(own)*11.-5.5,mix(-1.9,3.2,life),hash(own+5.)*8.-6.);
        p.xz+=vec2(sin(t*.37+n),cos(t*.29+n*2.))*.35;
        size=.010+.010*e;
        soft=.2;
        size*=smoothstep(.8,2.6,length(turned(p)+arena_.ModelOffset));
        paint=vec4(mix(vec3(1.,.80,.55),vec3(.70,.95,1.),d)*(.16+.30*e)*smoothstep(0.,.1,life)*smoothstep(1.,.9,life)*(.6+.4*sin(t*(.9+d)+n)),0.);
    }
#else
    if (q<150) {
        // Leaves of the maples. The wind takes them over the lake.
        float k=t*(.040+.030*a)+b,life=fract(k),own=n+floor(k)*61.;
        p=vec3(hash(own)*24.-14.,mix(6.8,WATER+.03,life),3.5-hash(own+5.)*22.);
        p.xz+=vec2(life*4.5+.6*sin(t*.9+n),.6*cos(t*.7+n*2.)+.3*sin(t*1.7+n*3.));
        size=.034+.028*e;
        spin=t*(a-.5)*4.+n;
        tall=.30+.65*abs(sin(t*(1.1+1.3*d)+n));
        soft=.12;
        size*=smoothstep(1.8,4.6,length(turned(p)+arena_.ModelOffset));
        float show=smoothstep(0.,.06,life)*smoothstep(1.,.96,life);
        paint=vec4(mix(vec3(.62,.13,.07),vec3(1.,.46,.13),d)*(.55+.55*tall)*show,show*.96);
    } else if (q<220) {
        // Sparks of light over the water.
        float k=t*(.030+.030*a)+b,life=fract(k),own=n+floor(k)*61.;
        p=vec3(hash(own)*30.-15.,WATER+.1+2.6*life,-2.-hash(own+5.)*20.);
        p.xz+=vec2(sin(t*.53+n),cos(t*.47+n*2.))*.5;
        size=.018+.014*e;
        paint=vec4(vec3(1.,.66,.30)*smoothstep(0.,.1,life)*smoothstep(1.,.5,life)*(.5+.5*sin(t*(1.+2.*d)+n*9.))*.9,0.);
    }
#endif
    paint*=vec4(vec3(seen_()),1.);
    p=turned(p);
    vec2 r_=turn(spin)*(corner*size*vec2(1.,tall));
    gl_Position=size<=0.?vec4(0.,0.,-2.,1.):ProjMat*vec4(p+arena_.ModelOffset+vec3(r_,0.),1.);
    return;
#endif
#ifdef TEST
    if (q<SPARKS) {
        gl_Position=vec4(0.,0.,-2.,1.);
        return;
    }
#endif
#ifdef DOJO
    if (q<EMBERS) {
        // Petals of the cherry trees. The wind takes them across the yard, and they turn while they fall.
        float k=t*(.050+.035*a)+b,life=fract(k),own=n+floor(k)*61.;
        p=vec3(hash(own)*26.-15.,mix(6.4,-.25,life),hash(own+5.)*24.-15.);
        p.xz+=vec2(life*5.5+.55*sin(t*.9+n),.6*cos(t*.7+n*2.)+.3*sin(t*1.7+n*3.));
        size=.030+.022*e;
        spin=t*(a-.5)*4.+n;
        tall=.25+.65*abs(sin(t*(1.1+1.3*d)+n));
        soft=.15;
        // None of them flies right into the camera.
        size*=smoothstep(1.6,4.2,length(turned(p)+arena_.ModelOffset));
        float show=smoothstep(0.,.06,life)*smoothstep(1.,.95,life);
        paint=vec4(mix(vec3(.62,.34,.50),vec3(.95,.66,.80),d)*(.55+.55*tall)*show,show*.96);
    } else if (q<ASH) {
        // Fireflies around the edge.
        if (q<EMBERS+46) {
            float w=a*TAU,r=6.5+5.*b;
            p=vec3(sin(w)*r+sin(t*.31+n)*.9,.35+1.6*d+.35*sin(t*.57+n*2.),cos(w)*r+cos(t*.27+n*3.)*.9);
            size=.026;
            paint=vec4(vec3(.80,1.,.36)*pow(max(0.,sin(t*(.7+.5*e)+n*7.)),3.)*1.1,0.);
        }
    } else
#endif
    if (q<EMBERS) {
        // They rise around the arena, and only some of them fly over it.
        float k=t*(.040+.060*a)+b,life=fract(k),own=n+floor(k)*61.,w=hash(own)*TAU,r=mix(2.,24.,pow(hash(own+5.),.62));
        float low=r<10.?.0:-6.5;
        p=vec3(sin(w)*r,low+(7.+8.*d)*life,cos(w)*r);
        p.xz+=vec2(sin(t*.53+n)+.6*sin(t*1.31+n*3.),cos(t*.47+n*2.)+.6*cos(t*1.17+n))*(.25+.95*life);
        size=.012+.020*e*e;
        float glow=smoothstep(0.,.08,life)*smoothstep(1.,.55,life)*(.65+.35*sin(t*(5.+6.*d)+n*9.));
        paint=vec4(mix(vec3(1.,.30,.05),vec3(1.,.72,.30),d*d)*glow*1.15,0.);
    } else if (q<ASH) {
        float k=t*(.030+.030*a)+b,life=fract(k),own=n+floor(k)*61.;
        p=vec3(hash(own)*22.-11.,mix(7.5,-.1,life),hash(own+5.)*22.-11.);
        p.xz+=vec2(sin(t*.37+n)*.6+life*1.8,cos(t*.31+n*2.)*.6);
        size=.013+.013*e;
        spin=t*(a-.5)*3.+n;
        tall=.45+.5*abs(sin(t*(.7+d)+n));
        soft=.25;
        float hide=smoothstep(0.,.1,life)*smoothstep(1.,.92,life)*.55;
        paint=vec4(vec3(.16,.115,.115)*hide,hide);
    } else if (q<SPARKS) {
        int from=(q-ASH)%4;
        float k=t*(.55+.45*a)+b,life=fract(k),own=n+floor(k)*61.;
        p=bowl(from)+vec3((hash(own)-.5)*.5+.16*sin(life*9.+n),.10+1.55*life*(.5+.7*e),(hash(own+5.)-.5)*.5+.16*cos(life*8.+n*2.));
        size=.012+.012*d;
        paint=vec4(mix(vec3(.16,.62,1.),vec3(.62,.95,1.),d)*sin(life*3.14159)*.95,0.);
    } else {
        // The body becomes light: every bit starts at its own height and is drawn upwards in a spiral.
        float age=arena_.TextureMat[0].w-.55*b,life=age/(1.05+.9*a);
        if (life>0. && life<1. && arena_.TextureMat[0].z>0.) {
            float w=d*TAU+life*(2.2+2.5*e),r=.26+1.15*(1.-pow(1.-life,2.))*(.25+.75*a);
            p=arena_.TextureMat[3].xyz+vec3(sin(w)*r,1.75*b+2.3*life*life*(.35+.9*e),cos(w)*r);
            size=(.016+.028*e)*(1.-life*.7);
            soft=e>.55?0.:1.;
            spin=life*7.*(a-.5);
            vec3 tone=mix(arena_.ColorModulator.rgb,arena_.TextureMat[2].rgb,step(.5,d));
            paint=vec4(mix(tone,vec3(1.),.35*(1.-life))*(1.-life*life)*1.1,0.);
        }
    }
    p=turned(p);
    vec2 r=turn(spin)*(corner*size*vec2(1.,tall));
    gl_Position=size<=0.?vec4(0.,0.,-2.,1.):ProjMat*vec4(p+arena_.ModelOffset+vec3(r,0.),1.);
}
