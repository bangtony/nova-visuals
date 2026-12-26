#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform Projection { mat4 ProjMat; };
#include <nova_visuals:space.glsl>
layout(location=0) out vec2 st;
layout(location=1) flat out vec4 paint; // the color, and how much of what is behind it is hidden
layout(location=2) flat out float soft;
// Small lights above the moss, blossoms that come down and falling stars. All of
// them are in SpaceScene as one number.
const int LIGHTS=90,PETALS=LIGHTS+26,FALLING=PETALS+2;
void main() {
    int q=gl_VertexIndex/6,c=gl_VertexIndex%6;
    vec2 corner=vec2(c==1||c==2||c==4?1.:-1.,c==2||c==4||c==5?1.:-1.);
    float n=float(q),t=seconds(),a=hash(vec2(n,1.7)),b=hash(vec2(n,9.1)),d=hash(vec2(n,23.9)),e=hash(vec2(n,57.3)),size=0.,turned=0.,tall=1.;
    st=corner;
    soft=1.;
    paint=vec4(0.);
    vec3 p=vec3(0.),eye=-ModelOffset;
    if (q<LIGHTS) {
        // Small lights rise from the moss and go out.
        float k=t*(.045+.05*a)+b,life=fract(k),own=n+floor(k)*61.;
#ifdef MIRAGE
        // They leave the glass anywhere and rise higher.
        vec2 on=vec2(hash(own)*22.-11.,-hash(own+5.)*17.+4.);
        p=vec3(on.x+.25*sin(t*.3+n),.04+3.4*life*(.4+.6*e),on.y+.2*cos(t*.27+n*2.));
        size=.017+.013*d;
        paint=vec4(mix(vec3(.72,.42,1.),vec3(1.,.62,.86),d)*sin(life*3.14159)*(.42+.34*sin(t*1.3+n*5.)),0.);
#else
        int place=int(hash(own+2.)*3.);
#ifdef CAMP
        vec2 at=(place==0?vec2(-4.9,-1.9):place==1?vec2(2.3,-4.4):vec2(-6.8,-4.2))+vec2(hash(own),hash(own+5.))*2.2-1.1;
        p=vec3(at.x+.16*sin(t*.5+n),.06+1.6*life,at.y+.13*cos(t*.43+n*2.));
#else
        vec2 at=(place==0?vec2(-3.7,.5):place==1?vec2(2.5,-1.4):vec2(-.8,2.9))+vec2(hash(own),hash(own+5.))*2.4-1.2;
        p=vec3(at.x+.16*sin(t*.5+n),sqrt(ROUND*ROUND-dot(at,at))-ROUND+.05+1.7*life,at.y+.13*cos(t*.43+n*2.));
#endif
        size=.020+.012*d;
        paint=vec4(mix(vec3(.36,1.,.90),vec3(.68,.62,1.),d)*sin(life*3.14159)*(.45+.35*sin(t*1.7+n*5.)),0.);
#endif
    } else if (q<PETALS) {
        // A blossom leaves the tree and takes its time.
        float k=t*.040*(.7+.6*a)+b,life=fract(k),own=n+floor(k)*61.;
        p=vec3(-4.9+2.4*hash(own)+life*1.3+.20*sin(life*9.+n),mix(2.4,-.75,life),-1.9+2.3*hash(own+5.)+life*.7+.16*cos(life*7.+n));
        size=.030+.014*e;
        tall=.55+.35*sin(life*23.+n);
        turned=life*11.*(a-.5)+n;
        soft=0.;
        float hide=smoothstep(0.,.05,life)*smoothstep(1.,.93,life)*.9;
        paint=vec4(mix(vec3(.62,.92,1.),vec3(.88,.70,1.),d)*.82*hide,hide);
#if defined(CAMP) || defined(MIRAGE)
        // No tree is there.
        size=0.;
#endif
    } else {
        // A star falls, and nobody knows when.
        float every=7.3+4.1*float(q-PETALS),k=t/every,trip=floor(k),own=(k-trip)*every-3.*hash(trip+n),life=own/(.55+.35*hash(trip*3.+n));
        if (life>0. && life<1. && hash(trip*1.7+n)<.72 && ModelViewMat[0].x>.5) {
            float w=-.35-.55*hash(trip*5.+n);
            vec2 on=vec2(hash(trip+n*2.)<.5?-cos(w):cos(w),sin(w)),at=vec2(hash(trip*2.+n)*1.3-.65,.10+.20*hash(trip*7.+n))+on*life*.26;
            p=vec3(eye.xy+at*430.,eye.z-430.);
            size=430.*.050*sin(life*3.14159);
            tall=.024;
            turned=atan(on.y,on.x);
            paint=vec4(vec3(.82,.92,1.)*sin(life*3.14159)*1.1,0.);
        }
    }
    vec2 r=turn(turned)*(corner*size*vec2(1.,tall));
    gl_Position=size<=0.?vec4(0.,0.,-2.,1.):ProjMat*vec4(p+ModelOffset+vec3(r,0.),1.);
}