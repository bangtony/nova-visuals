#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:rasengan.glsl>
#include <nova_visuals:room.glsl>
uniform sampler2D Skin;
layout(location=0) in vec2 uv;
layout(location=1) in vec3 at;
layout(location=2) in vec3 place;
layout(location=3) in vec3 normal;
layout(location=4) flat in int part; // twelve parts of each: the one who does it, the clone, the victim
layout(location=0) out vec4 fragColor;

void main() {
    int who=part/12;
    float shown=who==0?Shown.x:who==1?Shown.y:Shown.z;
    vec3 n=normalize(normal),to=normalize(Eye.xyz-place);
    if (dot(n,to)<0.0) n=-n;
    if (shown<0.999) {
        float gate=hash(floor(at*2.0+0.01*normal+64.0)+float(part)*17.0);
        if (gate>=shown) discard;
    }
    vec4 color=texture(Skin,uv);
    if (color.a<0.1) discard;
    vec3 glow=vec3(0.0);
    float gone=who==2?Ground.w:0.0;
    if (gone>0.0) {
        // The power of the ball is still in the victim and carries it away, bit by bit.
        float left=hash(floor(at*2.0+0.01*normal+40.0)+float(part)*5.0)*0.75+0.25*noise(at.xy*0.6+at.z*0.5+float(part)*3.0)-gone*1.12;
        if (left<0.0) discard;
        color.rgb=mix(color.rgb,vec3(0.30,0.52,0.80),0.55*smoothstep(0.0,0.35,gone));
        glow+=vec3(0.35,0.80,1.40)*smoothstep(0.14,0.0,left)*1.2+vec3(0.05,0.16,0.30)*smoothstep(0.0,0.3,gone);
    }
    // The own arm is so near to the eyes that the full light would leave nothing of its colors.
    float take=who==0 && Flight[0].w>0.5?0.42:1.0;
    vec3 light=roomLight(n,Light.rgb,Eye.xyz,Place)+ballLight(place,n)*take;
    float drill=Light.w>0.0?exp(-max(Power.z,0.0)*3.4)*smoothstep(0.0,0.08,Light.w):0.0;
    if (who==2 && drill>0.0) {
        // The turning ball winds up everything around the place where it goes in.
        vec3 d=place-Contact.xyz,side=normalize(cross(vec3(0.0,1.0,0.0),Way.xyz)),up=cross(Way.xyz,side);
        vec2 q=vec2(dot(d,side),dot(d,up));
        float r=length(q),turn=atan(q.y,q.x),deep=max(Power.y,step(0.0,Power.z));
        float arms=0.5+0.5*sin(turn*5.0+10.0*log(r+0.05)-Right.w*34.0),fine=0.5+0.5*sin(turn*13.0+16.0*log(r+0.03)-Right.w*51.0+3.0*noise(q*9.0));
        float near=exp(-r*r*(6.5-3.5*deep))*drill;
        color.rgb*=1.0-0.45*near*(1.0-arms);
        glow+=vec3(0.34,0.78,1.35)*near*(0.55*pow(arms,3.0)+0.50*pow(fine,7.0))+vec3(0.60,0.86,1.10)*drill*exp(-r*r*26.0)*0.9;
    }
    // The ball draws a bright line around whoever stands before it.
    float edge=pow(1.0-abs(dot(n,to)),3.0);
    light+=ballLight(place,n)*edge*0.8*take;
    vec3 result=color.rgb*light+glow;
    fragColor=vec4(result/(1.0+0.22*max(result-0.75,0.0)),1.0);
}
