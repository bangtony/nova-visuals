#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:execution.glsl>
layout(location=0) out vec2 uv;
layout(location=1) flat out vec4 tint;
layout(location=2) flat out vec3 look; // 0 shadow, 1 puff, 2 spark, 3 flame, 4 glow, 5 ring, 6 streak; seed, how much is torn away
void main() {
    int id=gl_VertexIndex/4,c=gl_VertexIndex%4;
    vec2 st=vec2(c==1||c==2?1.0:-1.0,c>=2?1.0:-1.0);
    uv=st;
    float t=Muzzle.w,a=hash(float(id)+0.5),b=hash(float(id)+100.5),e=hash(float(id)+200.5),f=hash(float(id)+300.5);
    vec3 aim=Aim.xyz,side=normalize(cross(aim,vec3(0.0,1.0,0.0))),up=cross(side,aim),p=vec3(0.0);
    vec3 loose=normalize(vec3(a,b,e)-0.5+1e-3);
    gl_Position=vec4(0.0,0.0,-1.0,1.0);
    tint=vec4(0.0);
    look=vec3(1.0,a,0.0);
    vec2 size=vec2(0.0);
    vec3 right=Right.xyz,top=Up.xyz;
    if (id<2) {
        // Soft shadows below both.
        vec4 where=id==0?Feet:Lying;
        if (where.w<=0.0) return;
        p=where.xyz;
        right=vec3(1.0,0.0,0.0);
        top=vec3(0.0,0.0,1.0);
        size=vec2(id==0?0.62:0.70);
        tint=vec4(0.0,0.0,0.0,0.46*where.w);
        look.x=0.0;
    } else if (id<14) {
        // The dust of the sudden stop.
        float s=Look.w-0.03*a,life=0.55+0.5*b;
        if (s<=0.0 || s>=life) return;
        float w=s/life,turn=6.283*e;
        p=Feet.xyz+vec3(cos(turn),0.0,sin(turn))*(0.15+0.85*(1.0-exp(-s*4.0))*f)+vec3(0.0,0.08+0.30*w*a,0.0);
        size=vec2(0.10+0.26*w);
        tint=vec4(vec3(0.72,0.69,0.64)*Light.rgb,0.34*(1.0-w)*(1.0-w)*Up.w);
        look.z=w;
    } else if (id<62) {
        if (t<=0.0) return;
        bool wisp=id>=46;
        float s=wisp?t-0.10-0.055*float(id-46):t,life=wisp?1.5+a:0.8+1.1*b;
        if (s<=0.0 || s>=life) return;
        float w=s/life,fast=1.0-exp(-s*(wisp?1.0:6.5));
        if (wisp) p=Muzzle.xyz+vec3(0.05*sin(s*3.1+a*6.0)+0.03*(a-0.5),0.62*s-0.10*s*s,0.05*cos(s*2.6+b*6.0));
        else {
            // A cloud along the shot and two jets from the brake.
            float jet=id%3==0?0.0:1.0,way=id%3==1?1.0:-1.0;
            p=Muzzle.xyz+aim*fast*mix(0.15+1.0*a,0.10*a,jet)+up*fast*mix(0.35*(b-0.4),0.55*a+0.15,jet)+side*fast*mix(0.35*(e-0.5),way*(0.20+0.5*b),jet)+loose*0.10*s;
            p.y+=0.32*s*(0.4+a);
        }
        size=vec2(wisp?0.035+0.16*w:0.07+0.34*(1.0-exp(-s*2.6))*(0.6+0.6*b));
        float bright=0.80+0.16*e;
        tint=vec4(vec3(bright)*Light.rgb+vec3(1.0,0.55,0.22)*Right.w*0.55,(wisp?0.24:0.50)*pow(1.0-w,1.6)*smoothstep(0.0,0.03,s)*Up.w);
        look.z=w;
    } else if (id<84) {
        // A red mist behind the head.
        float life=0.45+0.65*b;
        if (t<=0.0 || t>=life || Look.y<0.5) return;
        float w=t/life,fast=1.0-exp(-t*5.0);
        p=Muzzle.xyz+aim*(0.30+fast*(0.2+1.5*a))+(side*(b-0.5)+up*(e-0.35))*fast*1.1-vec3(0.0,0.8*t*t,0.0);
        size=vec2(0.10+0.36*fast*(0.5+f));
        tint=vec4(vec3(0.42,0.020,0.018)*(Light.rgb+Right.w*0.6),0.52*(1.0-w)*(1.0-w));
        look.z=w;
    } else if (id<154) {
        // Sparks, long while they are fast.
        float life=0.12+0.42*a*a;
        if (t<=0.0 || t>=life) return;
        vec3 v=(aim*(2.0+9.0*b)+(side*(e-0.5)+up*(f-0.42))*7.5)*(id%5==0?-0.35:1.0);
        float drag=2.6,k=(1.0-exp(-drag*t))/drag;
        p=Muzzle.xyz+v*k-vec3(0.0,4.5*t*t,0.0);
        v=v*exp(-drag*t)-vec3(0.0,9.0*t,0.0);
        vec3 to=normalize(Eye.xyz-p);
        top=normalize(v+1e-4);
        right=cross(top,to);
        right*=inversesqrt(max(dot(right,right),1e-4));
        float w=t/life;
        size=vec2(0.006+0.006*e,0.018+0.012*length(v))*(1.0-0.5*w);
        tint=vec4(mix(vec3(1.0,0.86,0.52),vec3(1.0,0.36,0.08),w)*2.2*(1.0-w*w),0.0);
        look.x=2.0;
    } else if (id<160) {
        // The flame: three crossed tongues ahead and three to the sides.
        if (Right.w<=0.0) return;
        int k=id-154;
        float angle=float(k%3)*1.047+a;
        if (k<3) {
            top=aim;
            right=cos(angle)*side+sin(angle)*up;
            size=vec2(0.20,0.58)*(0.75+0.5*b)*(0.55+0.45*min(1.0,t*90.0));
            p=Muzzle.xyz+aim*size.y*0.80;
        } else {
            top=k==3?normalize(up+aim*0.5):normalize((k==4?1.0:-1.0)*side+aim*0.6+up*0.25);
            right=normalize(cross(top,normalize(Eye.xyz-Muzzle.xyz)));
            size=vec2(0.085,0.25)*(0.75+0.5*b);
            p=Muzzle.xyz+top*size.y*0.75;
        }
        tint=vec4(vec3(1.0,0.80,0.46)*2.1*min(1.0,Right.w*1.4),0.0);
        look.x=3.0;
    } else if (id<162) {
        if (Right.w<=0.0) return;
        p=Muzzle.xyz+aim*0.06;
        size=vec2(id==160?1.25:0.30)*(0.7+0.3*Right.w);
        tint=vec4((id==160?vec3(1.0,0.52,0.20)*0.42:vec3(1.0,0.92,0.75)*1.6)*Right.w,0.0);
        look.x=4.0;
    } else if (id<176) {
        // A star of thin tongues around the muzzle, and four jets out of the slots above the barrel.
        if (Right.w<=0.0) return;
        int k=id-162;
        if (k<10) {
            float turn=0.628*(float(k)+0.7*a);
            top=normalize((cos(turn)*side+sin(turn)*up)+aim*(0.15+0.9*b));
            size=vec2(0.030+0.030*e,0.16+0.34*f*f)*(0.4+0.6*Right.w);
            p=Muzzle.xyz+top*size.y*0.9;
        } else {
            float slot=float(k-10);
            top=normalize(up*1.2+side*((k%2==0?0.55:-0.55)+0.2*(a-0.5))-aim*0.10);
            size=vec2(0.050,0.20+0.10*b)*(0.5+0.5*Right.w);
            p=Muzzle.xyz-aim*(0.020+0.017*slot)+up*0.03+top*size.y*0.85;
        }
        right=normalize(cross(top,normalize(Eye.xyz-Muzzle.xyz)));
        tint=vec4(vec3(1.0,0.74,0.38)*1.9*min(1.0,Right.w*1.5),0.0);
        look.x=3.0;
    } else if (id<292) {
        // Burning powder: it flutters, sinks slowly and cools from white to red.
        float life=0.45+1.35*a*b;
        if (t<=0.0 || t>=life) return;
        float w=t/life,drag=3.4+2.0*e,k=(1.0-exp(-drag*t))/drag;
        vec3 v=aim*(0.6+7.5*b*b)+(side*(e-0.5)+up*(f-0.36))*(3.2+3.0*a);
        vec3 wave=vec3(sin(t*9.0+a*40.0),0.6*sin(t*7.0+b*40.0),cos(t*8.0+e*40.0));
        p=Muzzle.xyz+v*k+wave*0.045*w*(0.4+f)-vec3(0.0,0.42*t*t,0.0);
        vec3 fast=v*exp(-drag*t)+vec3(0.0,-0.84*t,0.0);
        top=normalize(fast+1e-4);
        right=cross(top,normalize(Eye.xyz-p));
        right*=inversesqrt(max(dot(right,right),1e-4));
        size=vec2(0.0045+0.0045*e,0.0055+0.0055*e+0.006*length(fast));
        float blink=0.65+0.35*sin(t*(30.0+40.0*f)+a*50.0);
        tint=vec4(mix(mix(vec3(1.0,0.90,0.62),vec3(1.0,0.45,0.10),smoothstep(0.0,0.35,w)),vec3(0.75,0.10,0.02),smoothstep(0.35,1.0,w))*2.3*blink*(1.0-w*w*w),0.0);
        look.x=2.0;
    } else if (id<294) {
        // The blow in the air: a ring across the shot and a faint one towards the eye.
        float s=t-0.035*float(id-292),life=0.16;
        if (s<=0.0 || s>=life) return;
        float w=s/life;
        p=Muzzle.xyz+aim*0.10;
        if (id==292) { right=side; top=up; }
        size=vec2(0.10+(id==292?0.85:0.60)*(1.0-(1.0-w)*(1.0-w)));
        tint=vec4(vec3(1.0,0.84,0.66)*(id==292?0.42:0.20)*(1.0-w)*(1.0-w)*(0.35+0.65*Light.g),0.0);
        look=vec3(5.0,a,w);
    } else if (id<306) {
        // The chamber smokes where the case came out.
        float s=t-0.03-0.030*float(id-294),life=0.7+0.9*a;
        if (s<=0.0 || s>=life) return;
        float w=s/life,fast=1.0-exp(-s*4.0);
        p=Muzzle.xyz-aim*0.37+up*0.03+side*fast*(0.05+0.16*b)+vec3(0.05*sin(s*3.0+a*9.0),0.05+0.42*s-0.08*s*s,0.05*cos(s*2.7+b*9.0));
        size=vec2(0.030+0.12*w);
        tint=vec4(vec3(0.78+0.14*e)*Light.rgb+vec3(1.0,0.55,0.22)*Right.w*0.4,0.26*pow(1.0-w,1.5)*smoothstep(0.0,0.05,s)*Up.w);
        look.z=w;
    } else if (id==306) {
        // What a lens makes of so much light.
        if (Right.w<=0.0) return;
        p=Muzzle.xyz+aim*0.05;
        size=vec2(1.9,0.035)*(0.4+0.6*Right.w);
        tint=vec4(vec3(1.0,0.72,0.46)*1.1*Right.w*Right.w,0.0);
        look.x=6.0;
    } else return;
    gl_Position=ToClip*vec4(p+right*st.x*size.x+top*st.y*size.y,1.0);
}
