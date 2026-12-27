#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform Projection { mat4 ProjMat; };
#include <nova_visuals:shatter.glsl>
#ifdef SHARDS
layout(std140) uniform Flight { vec4 Path[1000]; };
#endif

layout(location=0) in vec3 Position;
layout(location=1) in vec4 Normal;  // the kind of surface: outside, inside, broken edge, splinter
layout(location=2) in vec3 Spread;
layout(location=3) in vec3 Rest;
layout(location=4) in vec3 Centre;
layout(location=5) in vec4 Piece;   // part, shard, distance to the cut in pixels, order of the cut

layout(location=0) out vec3 ray;
layout(location=1) out vec3 normal;
layout(location=2) out vec3 rest;
layout(location=3) out vec2 cut;
layout(location=4) flat out float shard;
#ifdef SHARDS
layout(location=5) out vec4 frozen;
layout(location=6) flat out vec3 phase; // age, kind, flash
#endif

vec3 place(int part,vec3 p) {
    vec4 q=vec4(p,1.);
    return vec3(dot(Parts[3*part],q),dot(Parts[3*part+1],q),dot(Parts[3*part+2],q));
}
vec3 turn(int part,vec3 n) {
    n=vec3(dot(Parts[3*part].xyz,n),dot(Parts[3*part+1].xyz,n),dot(Parts[3*part+2].xyz,n));
    float l=length(n);
    return l>0.?n/l:n;
}
vec3 spin(vec3 v,vec3 axis,float angle) {
    float c=cos(angle),s=sin(angle);
    return v*c+cross(axis,v)*s+axis*dot(axis,v)*(1.-c);
}

void main() {
    int part=int(Piece.x+.5);
    // A chestplate covers only the shoulder of an arm, and boots only the lower half of a leg.
    float grow=Grow[part/4][part%4];
    if(grow<0.) grow=mix(-grow,.40,smoothstep(-.25,.15,Spread.y));
    else if(grow>2.) grow=mix(.64,grow-2.,smoothstep(-.15,.15,Spread.y));
    vec3 at=place(part,Position+Spread*grow/16.);
    normal=turn(part,Normal.xyz);
    rest=Rest;
    cut=Piece.zw;
    shard=Piece.y;
#ifdef SHARDS
    // The numbers are repeated in ShatterFlight and ShatterRenderer.
    const float FREEZE=.13, GRAVITY=17.;
    int path=5*int(Piece.y+.5);
    float kind=Normal.w;
    vec3 middle=place(part,Centre);
    frozen=Memory*vec4(at,1.);
    vec4 tumble=Path[path+4];
    float t=max(0.,Offset.w-FREEZE-Burst.z-tumble.w);
    vec3 arm=at-middle;
    float left,age;
    if(Core.w>2.5) {
        // Two styles that do not fall. ShatterFlight.wander gives their numbers and repeats their way.
        vec4 goal=Path[path],hub=Path[path+1];
        vec3 r=random3(shard*3.+cut.y*917.),q=random3(shard*7.+cut.y*331.);
        bool splinter=kind>2.5;
        float angle=length(tumble.xyz);
        vec3 axis=angle>0.?tumble.xyz/angle:vec3(0.,1.,0.);
        if(Core.w>3.5) {
            // Quantum: apart, around on a shell, and back into one point.
            age=t/Burst.w;
            // Nothing moves before the way is known (t is 0 until then), and it starts from rest.
            float burst=1.-(1.+10.*t)*exp(-10.*t),home=smoothstep(.60,.97,age);
            home*=home;
            vec3 from=-hub.xyz,shell=goal.xyz;
            if(splinter) shell=shell*(.75+.65*r.x)+(q-.5)*.45;
            float a=goal.w*t+4.*home*sign(goal.w),c=cos(a),s=sin(a);
            shell.xz=mat2(c,s,-s,c)*shell.xz;
            middle=middle+hub.xyz+mix(from,shell,burst)*(1.-home);
            angle*=.10*burst+.55*min(age,1.);
            left=(1.-.10*burst)*(1.-.62*home)*(1.-smoothstep(.95,1.,age));
            if(splinter) left*=t>0.?1.:0.;
        } else {
            // Dispersion: the wind takes one piece after another.
            float e=t-hub.w*.52*Burst.w;
            age=max(0.,e)/(.48*Burst.w);
            float k=min(age,1.),way=k*(.30+.70*k);
            middle+=goal.xyz*way*(splinter?1.+.5*r.x:1.);
            float swirl=goal.w+5.*k;
            middle+=k*vec3(.16*cos(swirl),.10*sin(swirl*1.3),.16*sin(swirl));
            if(splinter) middle+=(q-.5)*vec3(.30,.36,.30)*sqrt(k);
            angle*=way;
            left=(1.-smoothstep(.30,1.,k))*(splinter?step(.0001,k):1.);
        }
        if(splinter) angle+=age*(9.+14.*r.z);
        arm=spin(arm,axis,angle);
        normal=spin(normal,axis,angle);
    } else if(kind<2.5) {
        vec3 r=random3(shard);
        float past=0.;
        for(int i=0;i<4;i++) {
            vec4 leg=Path[path+i];
            float e=min(t,leg.w)-past;
            if(e>0.) middle+=leg.xyz*e-vec3(0.,.5*GRAVITY*e*e,0.);
            if(t<=leg.w) break;
            past=leg.w;
        }
        float way=clamp(t/max(Path[path+3].w,.05),0.,1.);
        float angle=length(tumble.xyz);
        if(angle>0.) {
            vec3 axis=tumble.xyz/angle;
            angle*=1.-pow(1.-way,1.7);
            arm=spin(arm,axis,angle);
            normal=spin(normal,axis,angle);
        }
        age=t/(Burst.w*(.78+.44*r.x));
        left=1.-smoothstep(.66,1.,age);
    } else {
        // Splinters are too small to bounce. They only spray and vanish.
        vec3 r=random3(shard*3.+cut.y*917.),q=random3(shard*7.+cut.y*331.);
        vec3 v=Path[path].xyz*(.7+1.1*r.x)+(q-.5)*vec3(5.,4.,5.)+vec3(0.,.9,0.);
        float e=(1.-exp(-1.5*t))/1.5;
        middle+=(r-.5)*.16+v*e-vec3(0.,.5*GRAVITY*.55*t*t,0.);
        vec3 axis=normalize(q-.499);
        arm=spin(arm,axis,t*(9.+22.*r.z));
        normal=spin(normal,axis,t*(9.+22.*r.z));
        age=t/(.45+.75*r.y*min(1.,Burst.w));
        left=t>0.?1.-smoothstep(.45,1.,age):0.;
    }
    at=middle+arm*left;
    float flash=t>0.?exp(-t*7.):smoothstep(0.,FREEZE,Offset.w);
    if(Core.w>3.5) flash*=.09+.51*smoothstep(FREEZE+Burst.z-.08,FREEZE+Burst.z,Offset.w);
    else if(Core.w>2.5) flash=.30*exp(-9.*max(0.,Offset.w-.5*FREEZE))*smoothstep(0.,.5*FREEZE,Offset.w);
    phase=vec3(min(age,1.),kind,flash);
#endif
    ray=at+Offset.xyz;
    gl_Position=ProjMat*vec4(mat3(ModelViewMat)*ray,1.);
#ifndef SHARDS
    // Reversed Z: a little closer than the clothes it covers.
    gl_Position.z*=1.012;
#endif
}
