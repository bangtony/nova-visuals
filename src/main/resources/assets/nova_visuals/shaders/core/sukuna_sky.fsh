#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:sukuna.glsl>
layout(location=0) out vec4 fragColor;
// The sky of the domain, painted once for each scene: around from left to right, from the horizon at the bottom up to the zenith.
// The heart of it lies at the first column. sukuna_world.fsh turns it to its place and lets it drift.
float fbm(vec2 p) {
    float s=0.0,a=0.5;
    for (int i=0;i<5;i++) {
        s+=a*noise(p);
        p=mat2(1.62,1.18,-1.18,1.62)*p+17.3;
        a*=0.5;
    }
    return s;
}
float clouds(vec2 p,out float veins) {
    vec2 q=vec2(fbm(p),fbm(p+vec2(5.2,1.3))),r=vec2(fbm(p+3.4*q+vec2(1.7,9.2)),fbm(p+3.4*q+vec2(8.3,2.8)));
    float d=fbm(p+3.0*r);
    veins=pow(1.0-abs(2.0*r.x-1.0),9.0)*q.y;
    return d*0.75+0.35*r.y;
}
void main() {
    vec2 size=vec2(1536.0,512.0),uv=gl_FragCoord.xy/size;
    float around=uv.x*6.2831853,up=uv.y*uv.y*1.5707963;
    vec3 d=vec3(cos(around)*cos(up),sin(up),sin(around)*cos(up));
    float seed=Mode.z*40.0;
    // A ceiling of clouds that turns slowly around the zenith.
    vec2 p=d.xz/(d.y+0.16);
    float r=length(p),turn=0.85*log(r+0.35);
    p=mat2(cos(turn),-sin(turn),sin(turn),cos(turn))*p;
    float veins,other;
    float thick=clouds(p*0.62+seed,veins);
    // The side of a cloud that looks to the heart is lit.
    float ahead=clouds((p+0.28*vec2(cos(turn),sin(turn)))*0.62+seed,other);
    // Two places burn: the heart, and a weaker one opposite to it.
    float to=acos(clamp(dot(d,normalize(vec3(1.0,0.20,0.0))),-1.0,1.0)),back=acos(clamp(dot(d,normalize(vec3(-1.0,0.30,0.12))),-1.0,1.0));
    float heart=exp(-to*2.3),burn=exp(-to*to*26.0),far=0.62*exp(-back*2.7),light=heart+far;
    float dense=smoothstep(0.36,0.80,thick),lit=clamp((thick-ahead)*5.0+0.45,0.0,1.6);
    vec3 color=mix(vec3(0.115,0.004,0.010),vec3(0.012,0.0,0.003),dense);
    color+=vec3(0.62,0.030,0.028)*lit*(0.16+1.25*light)*(0.35+0.65*dense);
    color+=vec3(1.45,0.115,0.060)*(1.0-dense)*light*1.35;
    // The heart itself, torn by the clouds before it, with rays between them.
    vec2 c=vec2(d.z,d.y-0.20)/max(d.x,0.05);
    float angle=atan(c.y,c.x),ray=noise(vec2(angle*4.1+seed,3.0))*0.6+noise(vec2(angle*11.0,seed+9.0))*0.4;
    float before=smoothstep(0.30,0.74,thick);
    if (d.x>0.0) color+=vec3(2.3,0.36,0.17)*burn*(1.0-0.80*before)+vec3(1.3,0.10,0.055)*pow(ray,2.6)*exp(-to*3.1)*1.5*(1.0-0.45*before);
    color+=vec3(1.25,0.075,0.055)*veins*(0.30+1.5*light)*smoothstep(0.02,0.35,d.y);
    // Black smoke stands on the horizon.
    vec2 ring=vec2(cos(around),sin(around));
    float smoke=noise(ring*3.1+seed+vec2(0.0,uv.y*7.0))*0.6+noise(ring*8.7-seed+vec2(uv.y*15.0,0.0))*0.4;
    color*=smoothstep(-0.02,0.17+0.10*smoke,uv.y-0.16*smoke+0.13*burn);
    fragColor=vec4(color,1.0);
}
