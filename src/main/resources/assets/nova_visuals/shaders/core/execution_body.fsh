#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:execution.glsl>
uniform sampler2D Skin;
layout(location=0) in vec2 uv;
layout(location=1) in vec3 at;
layout(location=2) in vec3 place;
layout(location=3) flat in vec3 normal;
layout(location=4) flat in ivec2 part; // the part of the body, the kind: 0 killer, 1 victim, 2 and 3 their armor, 5 leather
layout(location=0) out vec4 fragColor;

void main() {
    int bone=part.x,kind=part.y;
    vec3 n=normalize(normal);
    if (!gl_FrontFacing && kind>=4) n=normal;
    vec4 color;
    float shown=(kind==0 || kind==2 || kind==5)?Shown.x:Shown.y;
    vec3 cell=floor(at*2.0+0.01*n+64.0);
#ifdef PACK
    // The same squares that ExecutionStage.emit leaves out.
    if (shown<0.999 && hash(vec3(floor(uv*vec2(32.0,kind>=2?16.0:32.0)),float(bone)*17.0))*0.7+0.3*clamp(Rows[3*bone+1].w*0.5,0.0,1.0)>=shown) discard;
#else
    if (shown<0.999) {
        // It comes and goes in pixels, from the ground up.
        float gate=hash(cell+float(bone)*17.0)*0.7+0.3*clamp(place.y*0.5,0.0,1.0);
        if (gate>=shown) discard;
    }
#endif
    if (kind==5) color=vec4(vec3(0.17,0.105,0.062)*(0.82+0.3*hash(cell)),1.0);
    else color=texture(Skin,uv);
    vec3 sides=cross(dFdx(at),dFdy(at));
    if (color.a<0.1) discard;
    vec3 clean=color.rgb;
    if (Look.y>0.5 && Shown.z>0.0 && (kind==1 || kind==3 || kind==0)) {
        // The place on this side of the part, in sixteenths.
        vec3 l=abs(sides);
        bool flat1=l.y>max(l.x,l.z),across=!flat1 && l.x>l.z;
        vec2 q=across?at.zy:flat1?at.xz:at.xy;
        float own=float(bone)*13.7+floor((across?at.x:flat1?at.y:at.z)*4.0+0.5)*3.1+(across?5.0:flat1?9.0:0.0),down=bone==7?-at.y:2.0-at.y+2.0;
        float cloud=noise(q*0.55+own)*0.5+noise(q*1.6+own*1.3)*0.32+noise(q*4.7+own)*0.18,amount=Shown.z,d=-1.0;
        if (kind==0) {
            // Some of it hits the arm with the gun.
            if (bone==2) d=cloud-0.60-0.05*max(0.0,at.y+6.0)+0.06*(amount-1.0);
        } else {
            bool arm=bone==8 || bone==9;
            // From the neck it soaks in with a ragged edge, and runs on in threads.
            if (bone<10) {
                d=((arm?0.3:1.3)+(arm?2.0:3.4)*amount*cloud*1.6-down)*0.22;
                float bent=q.x*0.52+own+0.75*(noise(vec2(q.y*0.42,own))-0.5)+0.30*(noise(vec2(q.y*1.3,own+7.0))-0.5),lane=floor(bent),luck=hash(vec3(lane,own,4.0)),x=fract(bent)-0.5;
                float end=(arm?4.0:11.0)*luck*luck*amount+1.0;
                if (luck>0.30 && !flat1) d=max(d,0.05+0.19*noise(vec2(q.y*0.9,lane+own))+0.12*(1.0-smoothstep(0.0,1.6,end-down))-length(vec2(x,max(0.0,down-end)*0.5)));
            }
            // Specks of every size, fewer further down.
            float many=smoothstep(0.30,0.68,noise(q*0.24+own*0.7));
            for (int k=0;k<2;k++) {
                vec2 g=q*(k==0?0.42:1.25)+own+0.5*(vec2(noise(q*1.1+own),noise(q*1.1+own+21.0))-0.5),i=floor(g),f=fract(g)-0.5;
                float h=hash(vec3(i,own+float(k)));
                if (h<many*(0.85*(1.0-exp(-max(0.0,Muzzle.w)*6.0)))*(1.0-smoothstep(2.0,30.0,down+(bone>9?10.0:0.0)))) {
                    vec2 o=f-0.45*(vec2(hash(vec3(i,own+5.0)),hash(vec3(i,own+8.0)))-0.5);
                    float big=fract(h*37.0);
                    d=max(d,0.04+0.30*big*big*big+0.24*(cloud-0.5)-length(o*vec2(1.0,0.75)));
                }
            }
        }
        float cover=smoothstep(0.0,max(fwidth(d),1e-4)*1.4,d),thick=clamp(smoothstep(0.0,0.35,d)*0.6+(cloud-0.42)*1.3,0.0,1.0);
        color.rgb=mix(color.rgb,mix(vec3(0.47,0.018,0.014),vec3(0.125,0.004,0.006),thick),cover*mix(0.74,0.97,thick));
        if (kind!=0 && bone==7 && flat1 && at.y>-0.02 && abs(at.x)<4.0) {
            // The neck.
            float r=length(at.xz*vec2(0.55,1.0)+0.5*(vec2(noise(at.xz*1.3),noise(at.xz*1.3+9.0))-0.5));
            color.rgb=r<0.62?mix(vec3(0.80,0.68,0.58),vec3(0.52,0.10,0.08),smoothstep(0.35,0.62,r)):mix(vec3(0.50,0.030,0.022),vec3(0.15,0.005,0.008),cloud*1.1);
        }
    }
#ifdef PACK
    // The picture is multiplied by twice this, so the light and the shadows of the pack stay.
    vec3 change=color.rgb/max(clean,vec3(0.045));
    if (all(lessThan(abs(change-1.0),vec3(0.01)))) discard;
    fragColor=vec4(min(change*0.5,1.0),1.0);
#else
    fragColor=vec4(color.rgb*lightAt(n,place),1.0);
#endif
}
