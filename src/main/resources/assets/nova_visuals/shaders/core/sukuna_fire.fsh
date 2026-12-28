#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:sukuna.glsl>
uniform sampler2D WorldDepth;
uniform sampler2D Turbulence;
uniform sampler2D Fuel;
layout(location=0) in vec4 farPoint;
layout(location=1) flat in vec4 depthStep;
layout(location=0) out vec4 fragColor;
// The fire that burns what is left. It is a real body of hot gas in the scene: every ray walks through it, in front of the pieces, between them and
// behind them, and ends at whatever is solid. It is painted in half the size, see sukuna_flame.fsh.
const int MOST=110;
// Steps through the empty room and through the gas, in blocks.
const float FAR=0.105,CLOSE=0.034;
vec2 gas(vec3 p) {
    p=fract(p*0.125)*64.0;
    float slice=min(floor(p.z),63.0);
    vec4 two=textureLod(Turbulence,(vec2(mod(slice,8.0),floor(slice*0.125))*66.0+1.0+p.xy)/528.0,0.0);
    return mix(two.xz,two.yw,p.z-slice);
}
// How much burns at this place, how hot it is, how blue, and how much smoke there is. The height is counted from the ground.
vec4 fire(vec3 p,float t,float tall) {
    float h=p.y;
    // Most of the room is empty.
    vec3 under=textureLod(Fuel,p.xz/Fire.w*0.5+0.5,2.0).xyz;
    if (under.x<-0.75) return vec4(0.0);
    // Big rolls bend the whole flame, the more the higher it is.
    vec2 roll=gas(vec3(p.x*0.80,h*0.62-t*1.35,p.z*0.80)+Mode.z*7.0)-0.5;
    vec3 q=p;
    q.xz+=roll*(0.35+0.50*h)*1.25;
    vec2 a=gas(vec3(q.x*2.1,h*0.95-t*3.1,q.z*2.1)),b=gas(vec3(q.x*4.6+a.y*1.6,h*2.2-t*5.6,q.z*4.6-a.x*1.6)),c=gas(vec3(q.x*9.7+b.y*1.5,h*4.6-t*9.0,q.z*9.7));
    float rough=(a.x-0.5)*1.45+(b.x-0.5)*0.85+(c.x-0.5)*0.42;
    vec3 fuel=textureLod(Fuel,q.xz/Fire.w*0.5+0.5,0.0).xyz;
    // Single tongues shoot up much higher than the rest.
    float top=(0.42+0.35*tall*0.4+tall*fuel.y)*(0.42+1.15*smoothstep(0.30,0.72,gas(vec3(p.x*0.85+3.0,t*0.85,p.z*0.85)).y))*min(t*5.0,1.0)+fuel.z;
    float shape=min(1.0-h/max(top,1e-3),fuel.x*1.7);
    float burns=shape*0.80+rough*(0.95+0.55*min(h,1.6))-0.24-1.7*Fire.y*(0.6+0.5/(0.4+h));
    // Smoke rolls over the ground around it and stands above it.
    float ground=(1.0-smoothstep(0.10,0.75+0.5*a.y,h))*smoothstep(-0.7,0.1,under.x),above=smoothstep(0.55,1.25,h/max(top,0.1))*(1.0-smoothstep(1.2,2.0,h/max(top,0.1)))*smoothstep(-0.2,0.4,under.x);
    float smoke=smoothstep(0.35,1.1,t)*max(max(ground*0.95,above*0.60)+rough*0.9-0.46,0.0)*(1.0-smoothstep(0.45,1.0,Fire.y));
    float blue=smoothstep(0.075,0.0,abs(b.y-0.5+0.35*(a.y-0.5)))*smoothstep(0.0,0.05,burns)*smoothstep(0.36,0.10,burns);
    return vec4(max(burns,0.0),burns*1.45+1.05*(a.y-0.5)+0.55*(b.y-0.5)+0.45*(c.y-0.5)+0.10*exp(-h*2.0),blue,smoke);
}
vec3 heat(float k) {
    // From the thin blue rim over violet and magenta to the white heart.
    vec3 c=mix(vec3(0.060,0.012,0.42),vec3(0.36,0.035,1.15),smoothstep(0.02,0.20,k));
    c=mix(c,vec3(1.25,0.12,1.45),smoothstep(0.16,0.42,k));
    c=mix(c,vec3(1.90,0.42,1.75),smoothstep(0.40,0.80,k));
    return mix(c,vec3(2.5,1.45,2.4),smoothstep(0.85,1.45,k));
}
void main() {
    vec2 size=vec2(textureSize(WorldDepth,0));
    vec4 q=farPoint+texelFetch(WorldDepth,ivec2(min(gl_FragCoord.xy*2.0,size-1.0)),0).r*depthStep,close=farPoint+depthStep;
    vec3 eye=Eye.xyz-Pyre.xyz,d=normalize(close.xyz-Eye.xyz*close.w);
    float solid=min(length(q.xyz-Eye.xyz*q.w)/max(q.w,1e-7),1e6),t=Fire.x;
    bool keep=Mode.x>0.5;
    // It catches, holds its breath, and then shoots up.
    float grown=0.20*smoothstep(0.0,0.16,t)+0.80*pow(smoothstep(0.12,0.66,t),1.4),tall=Pyre.w*grown*(1.0+0.25*exp(-max(t-0.5,0.0)*3.0));
    float round1=Fire.w,high=tall*1.75+0.3;
    // The part of the ray inside of the cylinder around it. Below the water is its picture in the water.
    float a=dot(d.xz,d.xz),b=dot(eye.xz,d.xz),c=dot(eye.xz,eye.xz)-round1*round1,h=b*b-a*c;
    fragColor=vec4(0.0);
    if (h<=0.0) return;
    h=sqrt(h);
    float from=max((-b-h)/a,0.12),to=min((-b+h)/a,solid);
    float low=keep?-0.05:-high,s0=(low-eye.y)/d.y,s1=(high-eye.y)/d.y;
    from=max(from,min(s0,s1));
    to=min(to,max(s0,s1));
    if (to<=from) return;
    float left=1.0,wide=(to-from)>FAR*85.0?(to-from)/85.0:FAR;
    // Each pixel of a small group starts a little further. The group is put together again when it is drawn.
    vec2 cell=mod(floor(gl_FragCoord.xy),2.0);
    float begin=(mod(2.0*cell.x+3.0*cell.y,4.0)+0.5)*0.25;
    vec3 sum=vec3(0.0);
    float x=from+begin*CLOSE;
    bool inside=false;
    for (int i=0;i<MOST && x<to;i++) {
        // Right behind its skin nearly all of the light comes out, so the steps are short there.
        float ds=inside?CLOSE*(1.0+0.12*x+0.9*(1.0-left)):wide,at=x;
        vec3 p=eye+d*x;
        float part=1.0;
        if (p.y<0.0 && !keep) {
            p.y=-p.y;
            p.xz+=0.045*vec2(sin(p.z*9.0+Right.w*4.0+p.y*7.0),cos(p.x*8.0-Right.w*3.3+p.y*6.0));
            part=0.40*exp(-p.y*0.45);
        }
        vec4 f=fire(p,t,tall);
        // Nothing burns right before the eyes.
        f.xw*=smoothstep(0.35,1.15,at);
        if (f.x<=0.0 && f.w<=0.001) {
            inside=false;
            x+=wide;
            continue;
        }
        if (!inside && f.x>0.0) {
            // It has stepped over the skin: once more from before it.
            inside=true;
            x=max(x-wide+CLOSE,from);
            continue;
        }
        x+=ds;
        float thick=1.0-exp(-min(f.x*30.0,13.0)*ds);
        vec3 color=heat(f.y)+vec3(0.02,0.95,1.75)*f.z*1.8;
        sum+=left*thick*part*color;
        left*=1.0-thick*part;
        if (f.w>0.0) {
            // The fire lights the smoke from its middle.
            float veil=1.0-exp(-f.w*ds*5.5),near=1.0/(1.0+0.75*dot(p*vec3(1.0,0.7,1.0),p*vec3(1.0,0.7,1.0)));
            vec3 grey=vec3(0.085,0.055,0.125)+vec3(0.98,0.60,1.15)*(0.22+0.95*near)*(0.65+0.35*smoothstep(0.0,0.6,p.y))*(1.0-0.55*min(f.w,1.0))*Fire.z;
            sum+=left*veil*part*grey;
            left*=1.0-veil*part;
        }
        if (left<0.015) break;
    }
    fragColor=vec4(sum,1.0-left);
}
