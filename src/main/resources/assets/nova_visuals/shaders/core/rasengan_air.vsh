#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:rasengan.glsl>
layout(location=0) out vec2 uv;
layout(location=1) flat out vec4 look; // 0 a shadow, 1 a ring, 2 a thread of wind, 3 the light behind the ball, 4 the trail of the victim, 5 a spark; a number of its own, its age, how much of it is there
layout(location=2) out float along;
// As in RasenganStage.
const int SHADOWS=3,RINGS=4,WINDS=34,BITS=12,TAIL=19,STRANDS=5,TURNS=38,SPARKS=560;
const float TAU=6.2831853;
vec3 beside(vec3 way,vec3 p) {
    vec3 s=cross(way,Eye.xyz-p);
    return s*inversesqrt(max(dot(s,s),1e-8));
}
vec3 flown(float s) {
    s=clamp(s,0.0,18.999);
    int i=int(s);
    return mix(Flight[i].xyz,Flight[i+1].xyz,s-float(i));
}
void main() {
    int id=gl_VertexIndex/4,c=gl_VertexIndex%4;
    vec2 st=vec2(c==1||c==2?1.0:-1.0,c>=2?1.0:-1.0);
    uv=st;
    along=0.0;
    look=vec4(0.0);
    gl_Position=vec4(0.0,0.0,-1.0,1.0);
    vec3 side=normalize(cross(vec3(0.0,1.0,0.0),Way.xyz)),up=cross(Way.xyz,side),place;
    if (id<SHADOWS) {
        // Below everybody, where nothing else throws a shadow.
        float there=(id==0?Shown.x:id==1?Shown.y:Shown.z*(1.0-Ground.w))*(1.0-Feet.w);
        if (there<=0.0) return;
        int b=3*(12*id+1),l=3*(12*id+8),m=3*(12*id+9);
        // Nobody sees the own body out of its eyes.
        if (dot(Rows[b].xyz,Rows[b].xyz)==0.0) return;
        vec3 body=vec3(Rows[b].w,Rows[b+1].w,Rows[b+2].w),r=vec3(Rows[l].w,Rows[l+1].w,Rows[l+2].w),e=vec3(Rows[m].w,Rows[m+1].w,Rows[m+2].w);
        vec3 mid=body*0.34+r*0.33+e*0.33;
        float ground=id==2?Way.w:id==0?Trail[0].w:Trail[1].w,high=max(min(r.y,e.y)-ground-0.36,0.0);
        vec2 long1=body.xz-0.5*(r.xz+e.xz);
        float len=length(long1);
        vec2 dir=len>0.01?long1/len:vec2(1.0,0.0);
        vec2 p=dir*st.x*(0.46+0.55*len)+vec2(-dir.y,dir.x)*st.y*0.44;
        place=vec3(mid.x+p.x,ground+0.015,mid.z+p.y);
        look=vec4(0.0,0.0,0.0,0.50*there*exp(-high*1.5));
    } else if (id<SHADOWS+RINGS) {
        id-=SHADOWS;
        float age,size,there;
        vec3 a=side,b=up,at=Contact.xyz;
        if (id==0) {
            // The ball is ready.
            age=Power.w/0.42;
            if (Ball.w<=0.0) return;
            at=Ball.xyz;
            a=Right.xyz;
            b=Up.xyz;
            size=0.25+1.25*(1.0-pow(1.0-clamp(age,0.0,1.0),3.0));
            there=0.8;
        } else {
            float late=id==1?0.0:id==2?0.07:0.02;
            age=(Power.z-late)/(id==3?0.62:0.44);
            float k=1.0-pow(1.0-clamp(age,0.0,1.0),3.0);
            size=id==1?0.3+2.3*k:id==2?0.2+1.35*k:0.4+3.6*k;
            at+=Way.xyz*(id==1?0.15+0.4*k:id==2?0.5+1.9*k:0.2);
            there=id==3?0.50:0.65;
            if (id==3) {
                at.y=Way.w+0.05;
                a=vec3(1.0,0.0,0.0);
                b=vec3(0.0,0.0,1.0);
            }
        }
        if (age<=0.0 || age>=1.0) return;
        place=at+(a*st.x+b*st.y)*size;
        look=vec4(1.0,float(id),age,there);
    } else if (id<SHADOWS+RINGS+WINDS*BITS) {
        id-=SHADOWS+RINGS;
        if (Ball.w<=0.0 || Power.z>0.05) return;
        int n=id/BITS,k=id%BITS;
        float s=float(n)*7.3+Contact.w,h1=hash(s),h2=hash(s+2.1),h3=hash(s+4.7),h4=hash(s+9.2),u=(float(k)+(st.x>0.0?1.0:0.0))/float(BITS);
        bool ready=Power.w>0.0;
        vec3 axis=normalize(vec3(h1,h2,h3)*2.0-1.0+vec3(0.001,0.002,0.003));
        if (Power.y>0.0) axis=normalize(mix(axis,-Way.xyz*(0.9+h4),min(1.0,Power.y*3.0)));
        vec3 a=normalize(cross(axis,abs(axis.y)<0.8?vec3(0.0,1.0,0.0):vec3(1.0,0.0,0.0))),b=cross(axis,a);
        float turn,round1,thin,there,push=0.0;
        if (!ready) {
            // The power comes from all sides and is wound up.
            float phase=fract(Right.w*(0.9+0.5*h2)+h4),far=1.0-phase;
            round1=0.10+0.75*pow(far,1.6)*(0.6+0.5*h3)+0.20*u*far;
            turn=h1*TAU+Feet.x*(0.8+0.5*h2)+3.4*phase-u*1.5;
            thin=0.006+0.010*h4;
            there=smoothstep(0.0,0.25,phase)*smoothstep(1.0,0.85,phase)*0.85*Feet.z;
        } else {
            float wild=Power.y;
            round1=Ball.w*(1.06+0.42*h3+wild*(0.3+2.0*h4*h4));
            turn=h1*TAU+Right.w*(15.0+9.0*h2)-u*(1.0+1.1*h3);
            push=wild*(h2-0.62)*0.55*(0.4+h4);
            thin=(0.005+0.011*h4)*(1.0+1.4*wild);
            there=(0.45+0.45*h3)*(0.55+0.45*sin(Right.w*(7.0+5.0*h1)+h2*9.0))+0.35*wild;
        }
        vec3 p=Ball.xyz+(a*cos(turn)+b*sin(turn))*round1-Way.xyz*push,way=b*cos(turn)-a*sin(turn);
        place=p+beside(way,p)*st.y*thin;
        along=u;
        look=vec4(2.0,h2,0.0,there*min(Power.x+0.3,1.0));
    } else if (id<SHADOWS+RINGS+WINDS*BITS+TAIL) {
        id-=SHADOWS+RINGS+WINDS*BITS;
        int i=id+(st.x>0.0?1:0);
        float there=Shown.w*Sun.w;
        if (there<=0.0 || Ball.w<=0.0) return;
        vec3 p=Trail[i].xyz,way=Trail[max(i-1,0)].xyz-Trail[min(i+1,19)].xyz;
        if (dot(way,way)<1e-6) return;
        float u=float(i)/19.0;
        place=p+beside(normalize(way),p)*st.y*Ball.w*(1.15-0.75*u);
        along=u;
        look=vec4(3.0,0.0,0.0,there);
    } else if (id<SHADOWS+RINGS+WINDS*BITS+TAIL+STRANDS*TURNS) {
        id-=SHADOWS+RINGS+WINDS*BITS+TAIL;
        if (Power.z<=0.0 || Power.z>1.1) return;
        // What is left of the ball winds itself around the way of the victim.
        int n=id/TURNS,k=id%TURNS;
        float u=(float(k)+(st.x>0.0?1.0:0.0))/float(TURNS),e=u+0.012,h=hash(float(n)*3.1+Contact.w);
        vec3 at[2];
        for (int i=0;i<2;i++) {
            float w=i==0?u:e,turn=float(n)*TAU/float(STRANDS)+w*7.0-Power.z*15.0,round1=(0.24+0.34*w+0.16*h)*(1.0+0.9*Power.z);
            at[i]=flown(w*19.0)+(side*cos(turn)+up*sin(turn))*round1;
        }
        vec3 way=at[1]-at[0];
        place=at[0]+beside(way*inversesqrt(max(dot(way,way),1e-8)),at[0])*st.y*(0.035+0.050*h);
        along=u;
        look=vec4(4.0,h,Power.z,(1.0-smoothstep(0.45,1.1,Power.z))*smoothstep(0.02,0.10,distance(Flight[0].xyz,Flight[19].xyz)));
    } else {
        id-=SHADOWS+RINGS+WINDS*BITS+TAIL+STRANDS*TURNS;
        float s=float(id)*1.37+Contact.w*50.0,h1=hash(s),h2=hash(s+1.3),h3=hash(s+3.9),h4=hash(s+6.1),h5=hash(s+8.7);
        vec3 p,v;
        float size=0.006+0.014*h4*h4,there,stretch=0.03;
        if (id<130) {
            // Drops of power on their way into the hand.
            if (Power.w>0.0 || Feet.z<=0.0) return;
            float phase=fract(Right.w*(0.8+0.7*h5)+h4),far=1.0-phase,turn=h1*TAU+Feet.x*0.6+4.0*phase;
            float r=0.06+1.15*pow(far,1.5)*(0.5+0.6*h2),y=(h3-0.42)*1.5*far;
            p=Ball.xyz+vec3(cos(turn)*r,y,sin(turn)*r);
            v=vec3(-sin(turn)*(1.2+2.0*phase),-1.2*(h3-0.42),cos(turn)*(1.2+2.0*phase))-vec3(cos(turn),0.0,sin(turn))*1.6;
            there=smoothstep(0.0,0.2,phase)*smoothstep(1.0,0.9,phase)*Feet.z;
        } else if (id<290) {
            // They are thrown off while the ball drills.
            if (Light.w<=0.0 || Power.z>0.25) return;
            float life=0.20+0.26*h5,t=Light.w+h4*life,age=mod(t,life),born=Light.w-age,turn=h1*TAU+floor(t/life)*2.4;
            if (born<0.0 || Power.z>0.0 && age<Power.z) return;
            vec3 out1=side*cos(turn)+up*sin(turn),round1=up*cos(turn)-side*sin(turn);
            v=(out1*(0.8+2.2*h2)+round1*(2.0+3.2*h3)-Way.xyz*(0.5+1.6*h2))*(0.6+0.6*Power.y);
            p=Contact.xyz+out1*0.15+v*age-vec3(0.0,2.5*age*age,0.0);
            there=1.0-age/life;
        } else if (id<440) {
            if (Power.z<=0.0) return;
            float age=Power.z,life=0.45+0.75*h5,turn=h1*TAU;
            if (age>life) return;
            vec3 out1=side*cos(turn)+up*sin(turn),round1=up*cos(turn)-side*sin(turn);
            v=out1*(1.0+5.0*h2*h2)+round1*(1.5+2.0*h3)+Way.xyz*(9.0*h4*h4-0.5);
            float slow=(1.0-exp(-age*3.2))/3.2;
            p=Contact.xyz+v*slow-vec3(0.0,1.6*age*age,0.0);
            p.y=max(p.y,Way.w+0.02);
            v*=exp(-age*3.2);
            size*=1.4;
            there=1.0-age/life;
        } else {
            // Out of the body that dissolves.
            float begin=0.04+0.80*h5,age=(Ground.w-begin)*0.95;
            if (Ground.w<=0.0 || age<0.0 || age>0.55) return;
            int bone=3*(24+int(h1*9.99));
            vec4 at=vec4((h2-0.5)*7.0,-h3*(int(h1*9.99)<2?-2.0:6.0),(h4-0.5)*4.0,1.0);
            p=vec3(dot(Rows[bone],at),dot(Rows[bone+1],at),dot(Rows[bone+2],at));
            v=vec3((h2-0.5)*0.5,0.7+1.1*h4,(h3-0.5)*0.5);
            p+=v*age+vec3(sin(age*9.0+h1*30.0),0.0,cos(age*8.0+h2*30.0))*0.06*age*4.0;
            size*=0.9;
            stretch=0.012;
            there=smoothstep(0.0,0.06,age)*(1.0-age/0.55);
        }
        float fast=length(v);
        vec3 way=v/max(fast,1e-3);
        place=p+way*st.y*(size+fast*stretch*0.55)+beside(way,p)*st.x*size;
        look=vec4(5.0,h5,0.0,there);
    }
    if (look.w<=0.003) return;
    gl_Position=ToClip*vec4(place,1.0);
}
