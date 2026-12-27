#version 330
#extension GL_ARB_separate_shader_objects : require
#ifdef WORLD
#define WORLD_FALL
#endif
#include <nova_visuals:weather.glsl>
#ifdef WORLD
uniform sampler2D Scene;
#endif
layout(location=0) out vec2 uv;
layout(location=1) flat out vec4 tint;
layout(location=2) flat out vec4 vein;   // the color toward the tip, how soft it is
layout(location=3) flat out vec4 look;   // the shape, a number of its own, light of its face, pixels across

// Most leaves belong to a spot of the ground. Such a leaf comes down from the tree above it, lies there for its time and
// is blown away, then the spot waits for the next one. The others only sail by.
const int SIDE=110,SPOTS=SIDE*SIDE,SAIL=SPOTS+2600;
const float APART=0.5;

vec3 chance(ivec2 at,int round) {
    uvec3 v=uvec3(at,round)*1664525u+1013904223u;
    v.x+=v.y*v.z; v.y+=v.z*v.x; v.z+=v.x*v.y;
    v^=v>>16u;
    v.x+=v.y*v.z; v.y+=v.z*v.x; v.z+=v.x*v.y;
    return vec3(v>>8u)/16777216.0;
}
float crown(vec2 at) { return column(ivec2(floor(at))).kind==2?1.0:0.0; }

void main() {
    int quad=gl_VertexIndex/4,i=gl_VertexIndex%4;
    vec2 corner=vec2(i==1||i==2?1.0:-1.0,i>=2?1.0:-1.0);
    uv=corner;
    gl_Position=vec4(2.0,2.0,2.0,1.0);
    tint=vein=look=vec4(0.0);
    vec3 a,b,c,at;
    float air,size,seen=1.0,soft=0.0,r,hue;
    if (quad<SPOTS) {
        ivec2 cell=ivec2(floor(Eye.xz/APART))-SIDE/2+ivec2(quad%SIDE,quad/SIDE),id=cell&2047;
        a=chance(id,1);
        // The periods end together with the clock, which begins again after 4096 seconds.
        float times=max(1.0,floor(4096.0/((Autumn.w+7.0)*(0.75+0.5*a.x)))),period=4096.0/times;
        float clock=Eye.w+a.y*period,round=floor(clock/period),t=clock-round*period;
        // Nothing lies there that began to fall before the autumn did.
        if (t>Leaf.w) return;
        int turn=int(mod(round,times));
        b=chance(id,turn*2+2);
        vec2 spot=(vec2(cell)+b.xy)*APART;
        vec2 out1=abs(spot-Eye.xz);
        float edge=max(out1.x,out1.y)/(float(SIDE)*APART);
        seen=1.0-smoothstep(0.40,0.49,edge);
        if (seen<=0.0) return;
        // Far behind the camera, also with all of its flight.
        vec4 look1=ToClip*vec4(spot.x-Eye.x,0.0,spot.y-Eye.z,1.0);
        if (look1.w<-16.0) return;
        ivec2 block=ivec2(floor(spot));
        Column under=column(block);
        if (under.kind==0 || under.kind==4) return;
        float near=under.kind==2?1.0:0.72*max(max(crown(spot+vec2(3.0,1.0)),crown(spot-vec2(3.0,1.0))),max(crown(spot+vec2(-1.0,3.0)),crown(spot+vec2(1.0,-3.0))));
        float patch1=noise0(spot/32.0).r;
        if (b.z>Flakes.x*mix(0.42,1.45,near)*clamp(patch1*2.6-0.35,0.45,1.5)) return;
        c=chance(id,turn*2+3);
        float ground=under.ground,start=under.kind==2?max(under.top-float(under.run)*c.x,ground+1.6):ground+mix(9.0,5.0,near)+6.0*c.x;
        float speed=Wind.z*(0.72+0.60*c.y),way=min((start-ground)/speed,period*0.6);
        // How long it still falls. Everything of its flight ends with this number, so that it lands softly at its place.
        r=max(way-t,0.0);
        air=smoothstep(0.0,1.1,r);
        size=mix(0.085,0.160,c.z)*Flakes.y;
        if (r<=0.0 && (under.bits&4)!=0) return;
        // It lies on its block, not over the edge of it.
        vec2 inside=clamp(spot-vec2(block),vec2(min(size,0.45)),vec2(1.0-min(size,0.45)));
        at=vec3(vec2(block)+inside,0.0).xzy;
        at.y=ground+(under.kind==3?-0.10+0.012*sin(Eye.w*1.3+a.z*6.28):0.0)+0.022+0.10*size*c.y;
        at.y+=(start-ground)*r/max(way,0.01)*(under.kind==3 && r<=0.0?0.0:1.0)+0.20*sin(r*2.4+a.z*6.28)*min(r,1.0);
        at.xz-=Leaf.xy*r*(0.45+0.5*b.z);
        at.xz+=vec2(sin(r*1.7+a.z*6.28)-sin(a.z*6.28),cos(r*1.35+a.x*6.28)-cos(a.x*6.28))*0.42*min(r*0.5,1.0);
        float grow=smoothstep(0.0,0.7,t);
        seen*=grow;
        size*=0.4+0.6*grow;
        // The wind takes it away again.
        float gone=1.0-clamp((period-t)/1.7,0.0,1.0);
        if (r<=0.0) {
            at.xz+=(Leaf.xy+vec2(0.2,0.1))*gone*gone*1.1;
            at.y+=0.45*gone*gone;
            seen*=(1.0-smoothstep(0.35,1.0,gone))*mix(1.0-smoothstep(0.0,0.9,t-way),1.0,Trace.w);
            air=max(air,smoothstep(0.0,0.6,gone)*0.7);
            r=gone*0.5;
        }
        hue=seasonOf(spot,0.0).x;
        at-=Eye.xyz;
    } else {
        bool lens=quad>=SAIL;
        a=chance(ivec2(quad,5),1);
        b=chance(ivec2(quad,9),2);
        c=chance(ivec2(quad,17),3);
        if (a.z*0.999>Flakes.x) return;
        float box=lens?16.0:quad<SPOTS+1500?32.0:64.0,own=(2.0+floor(b.x*4.0))*0.25;
        vec3 base=chance(ivec2(quad,29),4)*box+Fall.xyz*own;
        r=Eye.w*(0.7+0.6*c.y)+a.x*40.0;
        base+=vec3(sin(r*1.1),0.4*sin(r*1.9),cos(r*0.9))*(0.3+0.4*c.x);
        at=mod(base-Eye.xyz+0.5*box,box)-0.5*box;
        float away=length(at);
        seen=1.0-smoothstep(box*0.36,box*0.49,away);
        seen*=lens?smoothstep(0.7,1.6,away):smoothstep(3.0,6.0,away);
        soft=lens?1.0-smoothstep(1.2,3.2,away):0.0;
        size=mix(0.085,0.170,c.z)*Flakes.y;
        air=1.0;
        vec3 where=Eye.xyz+at;
        Column over=column(ivec2(floor(where.xz)));
        if (where.y<over.ground+0.05) return;
        hue=seasonOf(where.xz-vec2(9.0)*b.xy,0.0).x;
    }
    seen*=Autumn.z;
    float far=length(at);
    vec4 clip=ToClip*vec4(at,1.0);
    if (seen<=0.004 || clip.w<0.02) return;

    // It tumbles and rocks. On the ground it lies almost flat.
    float yaw=a.z*6.2831853+(c.x-0.5)*7.0*r,pitch=(a.x-0.5)*0.22+(b.y-0.5)*5.0*r+0.85*air*sin(r*2.2+b.x*6.28);
    float roll=(a.y-0.5)*0.22+(b.x-0.5)*6.0*r+0.75*air*sin(r*2.9+c.z*6.28);
    vec3 flat1=vec3(cos(yaw),0.0,sin(yaw)),beside=vec3(-sin(yaw),0.0,cos(yaw)),up=vec3(0.0,1.0,0.0);
    vec3 along=flat1*cos(pitch)+up*sin(pitch),n=up*cos(pitch)-flat1*sin(pitch);
    vec3 across=beside*cos(roll)+n*sin(roll),face=n*cos(roll)-beside*sin(roll);
    vec4 probe=ToWorld*vec4(0.0,2.0/Screen.y,0.5,1.0),middle=ToWorld*vec4(0.0,0.0,0.5,1.0);
    float pixel=length(normalize(probe.xyz/probe.w)-normalize(middle.xyz/middle.w))*far;
    // What is smaller than a pixel gets paler instead.
    if (size<pixel) {
        seen*=size*size/(pixel*pixel);
        size=pixel;
    }
    vec3 center=at;
    at+=(across*corner.x+along*corner.y)*size;
    gl_Position=ToClip*vec4(at,1.0);

    vec3 where=Eye.xyz+at;
    Column k=column(ivec2(floor(where.xz)));
    float lamp=where.y<k.top-0.5?k.below:max(0.0,k.lamp-max(where.y-k.top,0.0));
    vec3 lit;
#ifdef WORLD
    lit=lightOf(lamp,where.y<k.top-0.5);
    if (Lamp.w>0.5 && air<0.99) {
        // One that lies there is as bright as the ground around it, also in the shadow of a tree.
        vec4 middle1=ToClip*vec4(center,1.0);
        vec2 spot1=(middle1.xy/middle1.w*0.5+0.5)*Screen.xy;
        float ground1=0.0,reach1=clamp(size/pixel*0.9,2.0,40.0);
        for (int s=0;s<4;s++) ground1+=dot(texelFetch(Scene,ivec2(clamp(spot1+vec2(s<2?-1.0:1.0,(s&1)==0?-1.0:1.0)*reach1,vec2(0.0),Screen.xy-1.0)),0).rgb,vec3(0.30,0.59,0.11))*0.25;
        lit=mix(lit/max(dot(lit,vec3(0.30,0.59,0.11)),0.01)*clamp(ground1/0.42,0.02,1.10),lit,air);
    }
#else
    lit=Lamp.rgb;
#endif
    hue=mix(hue,b.z*1.7-0.2,0.45)+(c.z-0.5)*0.30;
    vec3 own=leafColor(hue)*(0.84+0.26*c.y),tip=mix(own,leafColor(hue+(a.x-0.4)*0.55),0.75);
    float bright=mix(0.92,0.70+0.36*abs(face.y),air),haze=1.0-exp(-pow(far*Air.a,1.25));
    tint=vec4(mix(own*lit*bright,Air.rgb,haze*0.6),seen*(1.0-0.55*haze)*mix(1.0,0.72,soft));
    vein=vec4(mix(tip*lit*bright,Air.rgb,haze*0.6),soft);
    look=vec4(floor(b.x*3.999),c.x,bright,size/pixel);
}
