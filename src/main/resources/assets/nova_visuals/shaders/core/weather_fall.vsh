#version 330
#extension GL_ARB_separate_shader_objects : require
#ifdef WORLD
#define WORLD_FALL
#endif
#include <nova_visuals:weather.glsl>
layout(location=0) out vec2 uv;
layout(location=1) flat out vec4 tint;
layout(location=2) flat out vec4 look;   // the kind, a number of its own, softness, how long it is

// Three crowds: close to the camera, around it, and a few large ones right before the lens. In the rain the last ones are the splashes.
const float NEAR=5000.0,WIDE=12400.0;

void main() {
    float id=float(gl_VertexIndex/4);
    int i=gl_VertexIndex%4;
    vec2 corner=vec2(i==1||i==2?1.0:-1.0,i>=2?1.0:-1.0);
    uv=corner;
    gl_Position=vec4(2.0,2.0,2.0,1.0);
    tint=vec4(0.0);
    look=vec4(0.0);
    bool lens=id>=WIDE,wide=id>=NEAR && !lens,rain=Fall.w>0.5;
    vec3 a=hash3(id+3.0),b=hash3(id*1.37+911.0);
    if (!(rain && lens) && a.z*0.999>Flakes.x) return;
    vec3 rel,speed;
    float size,seen=1.0,stretch=0.0,kind=rain?1.0:0.0;
    if (rain && lens) {
        // Where a drop has met the ground.
        float round=Eye.w*(2.2+b.x)+b.y*20.0,n=floor(round),t=round-n;
        vec3 s=hash3(id+n*7.7);
        if (s.z>Flakes.x) return;
        vec2 at=floor(Eye.xz*8.0)/8.0+(s.xy-0.5)*26.0;
        float top=floor0(ivec2(floor(at)));
        if (roof(ivec2(floor(at)))>top+0.1 && b.x>0.4) return;
        rel=vec3(at.x-Eye.x,top+0.02+0.05*sin(t*3.14)-Eye.y,at.y-Eye.z);
        size=0.018+0.045*t;
        seen=0.55*(1.0-t);
        speed=vec3(0.0);
        kind=2.0;
    } else {
        float box=lens?8.0:wide?64.0:16.0;
        // Some fall faster than others. All of these repeat together with the way of the air.
        float own=(2.0+floor(b.x*4.0))*0.25+(lens?0.25:0.0);
        vec3 base=hash3(id*2.11+57.0)*box+Fall.xyz*own;
        float t=Eye.w;
        speed=vec3(Wind.x,-Wind.z,Wind.y)*own;
        if (!rain) {
            // Air is never still: a slow swing of every flake, and eddies that several of them share.
            float w=1.1+1.7*b.y,ph=b.z*6.2831853;
            float wild=0.10+0.22*b.x+0.30*Wind.w;
            base+=wild*vec3(sin(t*w+ph),0.35*sin(t*w*1.7+ph*2.0),cos(t*w*0.83+ph));
            speed+=wild*w*vec3(cos(t*w+ph),0.0,-0.83*sin(t*w*0.83+ph));
        }
        rel=mod(base-Eye.xyz+0.5*box,box)-0.5*box;
        if (!rain) {
            vec3 at=Eye.xyz+rel;
            vec3 eddy=vec3(sin(at.y*0.55+at.z*0.31+t*0.7),0.5*sin(at.x*0.47-t*0.9),sin(at.x*0.39+at.y*0.43-t*0.6));
            rel+=eddy*(0.22+0.35*Wind.w)*(lens?0.3:1.0);
        }
        float away=length(rel);
        seen=1.0-smoothstep(box*0.36,box*0.49,away);
        if (wide) seen*=smoothstep(5.0,8.0,away);
        else if (!lens) seen*=smoothstep(0.6,1.4,away);
        else seen*=smoothstep(0.45,1.0,away)*0.36;
        if (rain) {
            size=0.0065+0.004*b.y;
            stretch=0.17+0.16*b.z;
            if (lens) return;
        } else {
            // Many small ones and a few large ones.
            size=mix(0.013,0.050,b.y*b.y*b.y+0.25*a.y)*(lens?1.5:1.0)*Flakes.y;
            // As in a photo: the picture is open for a moment, and the flake moves in it.
            stretch=length(speed)*(0.0085+0.0110*Wind.w)*(lens?0.45:1.0);
        }
        vec3 at=Eye.xyz+rel;
        // Trees catch a part of it.
        Column over=column(ivec2(floor(at.xz)));
        if (at.y<over.ground+0.02 || at.y<over.top && (b.y*7.0-floor(b.y*7.0)>0.55 || at.y>over.top-float(over.run))) return;
    }
    float far=length(rel);
    vec4 clip=ToClip*vec4(rel,1.0);
    if (seen<=0.003 || clip.w<0.05) return;
    // One pixel in blocks at this distance. What is thinner gets paler instead.
    vec4 probe=ToWorld*vec4(0.0,2.0/Screen.y,0.5,1.0),middle=ToWorld*vec4(0.0,0.0,0.5,1.0);
    float pixel=length(normalize(probe.xyz/probe.w)-normalize(middle.xyz/middle.w))*far;
    float least=(rain?0.62:0.85)*pixel;
    if (size<least) {
        seen*=rain?size/least:min(1.0,size*size/(least*least)*1.6);
        size=least;
    }
    vec3 eye=rel/far;
    vec3 along=speed-eye*dot(speed,eye);
    float l=length(along);
    along=l>0.01?along/l:normalize(cross(eye,vec3(1.0,0.0,0.3)));
    if (kind>1.5) along=vec3(0.0,1.0,0.0);
    vec3 across=normalize(cross(along,eye));
    float tall=kind>1.5?size*0.8:max(size,(rain?stretch:size+0.5*stretch*min(l/max(length(speed),0.01),1.0)));
    rel+=across*corner.x*size+along*corner.y*tall;
    gl_Position=ToClip*vec4(rel,1.0);
    // Light of the sky and of lamps nearby.
    vec3 lit;
    vec3 where=Eye.xyz+rel;
    Column c=column(ivec2(floor(where.xz)));
    float lamp=max(0.0,c.lamp-max(where.y-c.top,0.0));
#ifdef WORLD
    lit=lightOf(lamp,false);
#else
    lit=Lamp.rgb;
#endif
    vec3 own=rain?vec3(0.70,0.78,0.88):vec3(0.96,0.975,1.0)*(0.86+0.14*a.x);
    // Far away it goes into the haze.
    float haze=1.0-exp(-pow(far*Air.a,1.25));
    tint=vec4(mix(own*lit,Air.rgb,haze*0.6),seen*(rain?0.44:0.92)*(1.0-0.55*haze));
    look=vec4(kind,b.z,lens?1.0:clamp(1.0-size/(2.4*pixel),0.0,1.0),tall/size);
}
