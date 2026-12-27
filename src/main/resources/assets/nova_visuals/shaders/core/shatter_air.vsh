#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform Projection { mat4 ProjMat; };
#include <nova_visuals:shatter.glsl>
layout(location=0) out vec2 at;          // blocks for the big shapes, -1..1 for the small ones
layout(location=1) flat out int kind;    // 0 seal, 1 sword, 2 flash, 3 wave, 4 ember, 5 streak
layout(location=2) flat out vec4 tint;

// The light around a body that is taken whole: three large shapes, then small ones. All of them follow from the age alone.
vec3 toView(vec3 p) { return mat3(ModelViewMat)*(Offset.xyz+p); }
void hide() { gl_Position=vec4(0.,0.,0.,1.); }

/** Singularity: a tilted orbit that falls inwards, in view space. */
vec3 orbit(vec3 r,float e) {
    float k=pow(1.-e,1.5),radius=.16+(.75+.75*r.y)*k,a=TAU*r.z+7.5*(1.-k)+2.*e;
    vec2 flat2=vec2(cos(a),sin(a)*(.12+.10*(r.x-.5)))*radius;
    return toView(Middle.xyz)+vec3(mat2(.958,-.286,.286,.958)*flat2,sin(a)*radius);
}
/** Rift: everything loose around the opening is drawn into it. */
vec3 draught(vec3 r,float e) {
    vec3 n=riftNormal(),side=riftRight();
    float k=1.-e*e,a=TAU*r.z+1.9*e*e,radius=(.9+1.1*r.y)*k;
    vec3 p=riftOffset()+side*cos(a)*radius+vec3(0.,sin(a)*radius*.86,0.)+n*(.15+1.1*r.x)*k;
    return toView(Middle.xyz+p);
}
vec3 spray(vec3 r,float e,vec3 from) {
    vec3 d=normalize(r-.4999);
    return toView(from+d*(.15+1.15*(1.-(1.-e)*(1.-e))*(.4+.6*r.y))-vec3(0.,.35*e*e,0.));
}

void main() {
    int q=gl_VertexIndex/6,i=gl_VertexIndex%6;
    vec2 s=vec2(i==1 || i==4 || i==5?1.:-1.,i==2 || i==3 || i==5?1.:-1.);
    float age=Offset.w/Burst.w;
    bool verdict=Core.w>6.5,rift=Core.w>5.5 && !verdict;
    at=s;
    tint=vec4(1.);
    kind=q;
    vec3 v;
    if(q==0) {
        if(!verdict || age>.99) { hide(); return; }
        at=s*1.75;
        v=toView(vec3(Middle.x+at.x,Middle.w+.03,Middle.z+at.y));
    } else if(q==1) {
        if(!verdict || age<.10 || age>.98) { hide(); return; }
        // It stands upright and turns to the eye. It hangs above the head and then falls faster and faster.
        vec3 eye=View.w>.5?View.xyz:-(Offset.xyz+Middle.xyz);
        vec2 level=normalize(eye.xz+vec2(.0001,0.));
        float down=clamp((age-.455)/.055,0.,1.);
        float tip=mix(1.54+.03*sin(State.w*2.6),-.10,down*down);
        at=vec2(.62*s.x,s.y<0.?-.40:3.4);
        v=toView(vec3(Middle.x+level.y*at.x,Middle.w+tip+at.y,Middle.z-level.x*at.x));
    } else if(q==2) {
        float strike=verdict?.512:rift?.945:.90,since=(age-strike)*Burst.w;
        float power=since<0.?exp(since*26.):exp(-since*(verdict?6.5:9.));
        if(power<.01) { hide(); return; }
        vec3 from=verdict?vec3(Middle.x,Middle.w+.45,Middle.z):Middle.xyz+(rift?riftOffset():vec3(0.));
        v=toView(from)+vec3(s*vec2(2.1,1.5),0.);
        tint.a=power;
    } else if(q==3) {
        float since=(age-(verdict?.512:rift?.945:.90))*Burst.w;
        if(since<0. || since>.42 || verdict) { hide(); return; }
        // The last wave runs in the plane of the disc, or in the plane of the tear.
        if(rift) v=toView(Middle.xyz+riftOffset()+riftRight()*s.x*2.+vec3(0.,s.y*2.,0.));
        else v=toView(Middle.xyz)+vec3(mat2(.958,-.286,.286,.958)*(s*vec2(2.,.34)),s.y*1.9);
        tint.a=since/.42;
    } else {
        float id=float(q-4);
        vec3 r=random3(id*3.7+11.),z=random3(id*5.3+71.);
        if(verdict) {
            kind=4;
            // Some rise from the seal, the others are what is left of the body.
            bool ash=q>=40;
            float born=ash?.545+.27*r.x:.04+.40*r.x,e=(age-born)/(ash?.24:.26);
            if(e<=0. || e>=1.) { hide(); return; }
            vec3 p;
            if(ash) p=vec3((r.z-.5)*.62,.10+1.18*(1.-r.x)*(.55+.45*z.y),(z.x-.5)*.44);
            else p=vec3(cos(TAU*r.z),0.,sin(TAU*r.z))*(.55+1.0*r.y);
            float turn=TAU*z.z+e*3.2;
            p+=vec3(cos(turn)*.16*e,e*(ash?.55+.85*z.y:.45+.6*z.y),sin(turn)*.16*e);
            float size=(ash?.034:.020)*(.6+.8*z.x)*(1.-e*e);
            v=toView(vec3(Middle.x,Middle.w,Middle.z)+p)+vec3(size*s,0.);
            tint=vec4(mix(Core.rgb,Edge.rgb,smoothstep(.1,.75,e)),smoothstep(0.,.12,e)*(1.-smoothstep(.6,1.,e))*(ash?1.:.8));
        } else {
            kind=5;
            float close=rift?.945:.90,since=(age-close)*Burst.w,e,seen;
            vec3 a,b;
            if(since>0.) {
                e=since/(.22+.26*r.x);
                if(e>=1. || q%2==0) { hide(); return; }
                vec3 from=Middle.xyz+(rift?riftOffset():vec3(0.));
                a=spray(z,e,from);
                b=spray(z,max(0.,e-.10),from);
                seen=(1.-e)*(1.-e);
            } else {
                e=fract(age*(rift?1.9:2.6)+r.x);
                a=rift?draught(z,e):orbit(z,e);
                b=rift?draught(z,max(0.,e-.045)):orbit(z,max(0.,e-.040));
                seen=smoothstep(0.,.25,e)*(1.-smoothstep(.86,1.,e))*smoothstep(.05,.22,age)*(1.-smoothstep(.80,.92,age));
            }
            vec2 along=a.xy-b.xy;
            float l=length(along),wide=.0075*(.6+.8*r.y);
            along=l>1e-5?along/l:vec2(1.,0.);
            v=mix(b,a,.5+.5*s.x)+vec3(along*s.x*wide+vec2(-along.y,along.x)*s.y*wide,0.);
            tint=vec4(mix(Edge.rgb,Core.rgb,.35+.65*e),seen*.9);
        }
    }
    gl_Position=ProjMat*vec4(v,1.);
}
