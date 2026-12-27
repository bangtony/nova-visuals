#version 330
#extension GL_ARB_separate_shader_objects : require
// Light of an aura on the blocks. The lamps move with the parts that player_auras.vsh draws.
layout(std140) uniform Projection { mat4 ProjMat; };
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat; // rotation, the fourth row carries brightness and depth range
    mat4 TextureMat;   // 0: edge color, style. 1: scale, strength, unused, lift
    vec4 ColorModulator; // core color, time
    vec3 ModelOffset;  // the feet of the player
};
const int LAMPS=6;
layout(location=0) out vec4 farPoint;
layout(location=1) flat out vec4 depthStep;
layout(location=2) flat out vec4 lamp[LAMPS]; // place in the unit space of the aura, power
layout(location=8) flat out vec3 hueA;        // from the core color to the edge color
layout(location=9) flat out vec3 hueB;
const float TAU=6.28318530718;
#include <nova_visuals:flight.glsl>
vec2 unit(float a) { return vec2(cos(a),sin(a)); }
vec3 polar(float a,float r,float y) { vec2 p=unit(a)*r; return vec3(p.x,y,p.y); }
vec3 orbit(float i,float a,float t) {
    float tilt=.76+.17*sin(t*.64+i*2.);
    vec3 p=vec3(cos(a),sin(a)*tilt,.72*sin(a));
    vec2 u=unit(i*TAU/3.+t*.31);
    p.xz=mat2(u.x,u.y,-u.y,u.x)*p.xz;
    return p+vec3(0.,.99,0.);
}
void main() {
    vec2 corner=vec2((gl_VertexIndex<<1)&2,gl_VertexIndex&2)*2.-1.;
    gl_Position=vec4(corner,0.,1.);
    // Reversed Z, like in constellation_light.vsh.
    mat4 inv=inverse(ProjMat*mat4(mat3(ModelViewMat)));
    farPoint=inv*vec4(corner,1.-ModelViewMat[1].w,1.);
    depthStep=inv[2]*ModelViewMat[1].w;

    int mode=int(TextureMat[0].w+.5);
    float t=ColorModulator.w,hue[LAMPS];
    for(int k=0;k<LAMPS;k++) {
        float i=float(k),h=0.;
        vec4 l=vec4(0.);
        if(mode==0) {
            // A lamp in every comet and a weaker one in its tail.
            float n=mod(i,3.),tail=k<3?0.:1.;
            l=vec4(orbit(n,(1.92+.21*n)*t+2.09*n-1.1*tail,t),k<3?.95:.42);
            h=.5+.5*sin(n*2.1-tail*.5+t*.73);
        } else if(mode==1) {
            // Fire never burns evenly: every tongue flickers on its own.
            float flare=.5+.28*sin(4.9*t+i*2.4)+.22*sin(7.4*t+i*4.1);
            if(k<5) {
                l=vec4(polar(i*TAU/5.+.17*t,.72,.24+.26*flare),.42+.38*flare);
                h=.75-.45*flare;
            } else {
                l=vec4(0.,1.15+.2*flare,0.,.55+.25*flare);
                h=.25;
            }
        } else if(mode==2) {
            // Every second crystal, and the sigil on the ground.
            if(k<4) {
                float n=2.*i,wave=.5+.5*sin(n*2.3562+1.87*t);
                l=vec4(polar(n*TAU/8.+t*.62,.89,.48+.51*wave),.62);
                h=wave;
            } else {
                l=vec4(polar(t*.21+(i-4.)*TAU*.5,.42,.34),.42);
                h=.35;
            }
        } else if(mode==3) {
            // The lower end of each bolt, brighter with every discharge.
            float pulse=.5+.5*sin(12.*t+1.81*i+sin(4.*t+i));
            l=vec4(polar(TAU*i/6.+.68*t+1.33+.24*sin(i*7.+4.5*t+t*3.),.92,.26),.16+.74*pulse*pulse);
            h=.5+.48*sin(i*1.7+t*2.8);
        } else if(mode==4) {
            // Petals drift around and slowly rise.
            float cycle=fract(i/6.+t*.12);
            l=vec4(polar(i*2.399-t*1.24,.88,.15+1.7*cycle),.72*smoothstep(0.,.18,cycle)*(1.-smoothstep(.7,1.,cycle)));
            h=.5+.5*sin(i*2.+t*.6);
        } else if(mode==8) {
            l=vec4(polar(i*2.399+t*.8,.58,.20+i*.265),.37+.10*sin(i*3.+t*2.));
            h=.72+.22*sin(t+i);
        } else if(mode==7) {
            // Glowing wings: next to the body, the middle and the tip of each one, which beat up and down.
            float n=float(k%3),side=k<3?1.:-1.,beat=.16*n*sin(TAU*t-.7*n);
            l=vec4(TextureMat[2].xyz+TextureMat[3].xyz*side*(.25+.5*n)+vec3(0.,.12*n+beat,0.),n==1.?.85:.6);
            h=.5*n;
        } else if(mode==6) {
            // Every third bat carries a lamp.
            Flight f=flight(3.*i,t);
            l=vec4(place(f,f.time),.62*f.size);
        } else {
            // A calm light comes from the whole shield. It only breathes a little.
            float up=k<3?-.72:.35;
            l=vec4(vec3(0.,1.,0.)+polar(i*TAU/3.+t*.19*(k<3?2.:-2.),1.13*sqrt(1.-up*up),1.13*up),.5+.10*sin(t*1.6+i*1.7));
            h=k<3?.65:.2;
        }
        lamp[k]=l;
        hue[k]=h;
    }
    hueA=vec3(hue[0],hue[1],hue[2]);
    hueB=vec3(hue[3],hue[4],hue[5]);
}
