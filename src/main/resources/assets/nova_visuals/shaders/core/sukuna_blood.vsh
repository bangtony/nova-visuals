#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:sukuna.glsl>
layout(location=0) out vec2 uv;
layout(location=1) flat out vec4 look; // 0 an ember, 1 a drop, 2 a thread, 3 a stain, 4 mist; a number of its own, its age, how much of it is there
const int EMBERS=150,MIST=26;
const float FALL=11.0;
// The place in the body where the drop comes from: somewhere on one of the long cuts.
vec3 source(float a,float b,float c) {
    vec4 cut=Planes[int(a*6.0)];
    float y=3.0+27.0*b,z=(c-0.5)*4.0;
    return vec3((cut.w-cut.y*y-cut.z*z)/max(abs(cut.x),0.2)*sign(cut.x),y,z);
}
vec3 world(vec3 p) {
    // The feet of the victim, before it has fallen apart.
    vec4 q=vec4(p,1.0);
    return vec3(dot(Rows[108],q),dot(Rows[109],q),dot(Rows[110],q));
}
void main() {
    int id=gl_VertexIndex/4,c=gl_VertexIndex%4;
    vec2 st=vec2(c==1||c==2?1.0:-1.0,c>=2?1.0:-1.0);
    float n=float(id)+Mode.z*13.0,h1=hash(n+0.25),h2=hash(n*1.7+3.0),h3=hash(n*2.3+7.0),h4=hash(n*3.1+11.0),h5=hash(n*4.7+1.0);
    uv=st;
    look=vec4(0.0);
    gl_Position=vec4(0.0,0.0,-1.0,1.0);
    vec3 place;
    if (id<EMBERS) {
        // Ash and sparks rise everywhere in the domain.
        if (State.y<=0.0) return;
        float t=Right.w*(0.25+0.5*h4)+h5*9.0,round1=fract(t*0.16);
        vec3 box=vec3(13.0,5.5,13.0),p=vec3(h1,h2,h3)*box-vec3(0.5,0.0,0.5)*box;
        p.y=round1*box.y;
        p.xz+=vec2(sin(t*1.9+h1*30.0),cos(t*1.5+h2*30.0))*0.35+vec2(Core.z*1.2*sin(t*7.0+h3*20.0),0.0);
        place=Heart.xyz*vec3(1.0,0.0,1.0)+vec3(0.0,Core.w,0.0)+p;
        float size=(0.007+0.022*h4*h4*h4)*(1.0+0.6*Core.z);
        place+=(Right.xyz*st.x+Up.xyz*st.y)*size*1.6;
        look=vec4(0.0,h5,t,State.y*min(1.0,round1*6.0)*min(1.0,(1.0-round1)*3.0)*smoothstep(0.5,1.4,distance(p+Heart.xyz,Eye.xyz)));
    } else {
        float t=Light.w;
        if (t<0.0 || Marks.w<0.5) return;
        id-=EMBERS;
        if (Fire.x>0.0 && id>=MIST && id<MIST+300) {
            // Sparks shoot out of the fire and whirl upwards. The blood of these has long run away.
            float life=0.55+0.9*h4,begin=0.12+1.9*h5,age=Fire.x-begin;
            if (age<0.0 || age>life || Fire.y>0.6) return;
            float turn=h1*6.2831853,out1=(0.15+1.25*h2)*(Mode.x>0.5?0.7:1.0),fast=1.3+3.6*h3*h3,part=age/life;
            vec3 v=vec3(cos(turn)*(0.3+1.5*h4),fast,sin(turn)*(0.3+1.5*h4));
            vec3 p=Pyre.xyz+vec3(cos(turn)*out1,0.10+0.8*h4,sin(turn)*out1)+v*(1.0-exp(-age*1.5))/1.5;
            p.xz+=0.14*part*vec2(sin(age*9.0+h1*40.0),cos(age*8.0+h2*40.0));
            vec3 way=normalize(v*exp(-age*1.5)+vec3(sin(age*9.0+h1*40.0),0.0,cos(age*8.0+h2*40.0))*0.5),side=cross(way,normalize(Eye.xyz-p));
            side*=inversesqrt(max(dot(side,side),1e-4));
            float size=0.006+0.016*h3*h3*h3;
            place=p+way*st.y*size*(2.0+3.0*exp(-age*3.0))+side*st.x*size;
            look=vec4(5.0,h5,part,(1.0-part*part)*(1.0-Fire.y));
            gl_Position=ToClip*vec4(place,1.0);
            return;
        }
        vec3 at=world(source(h1,h2,h3)),front=normalize(vec3(Rows[108].z,0.0,Rows[110].z)),beside=vec3(front.z,0.0,-front.x);
        if (id<MIST) {
            float age=t-0.05*h4;
            if (age<0.0 || age>1.5) return;
            vec3 v=(front*(h3>0.5?1.0:-1.0)*(0.5+1.3*h5)+beside*(h4-0.5)*1.8+vec3(0.0,0.5*h2,0.0));
            place=at+v*(1.0-exp(-age*2.6))/2.6*2.0;
            float size=(0.16+0.42*h4)*(0.35+1.5*(1.0-exp(-age*3.0)));
            place+=(Right.xyz*st.x+Up.xyz*st.y)*size;
            look=vec4(4.0,h5,age,0.42*smoothstep(0.0,0.05,age)*(1.0-smoothstep(0.15,1.5,age)));
        } else {
            // The most with the burst, the rest when the pieces slide apart.
            bool late=h5>0.72;
            float begin=late?0.50+0.75*fract(h5*31.0):0.10*h5*h5,age=t-begin;
            if (age<0.0) return;
            float strong=late?0.45:1.0,luck=fract(h4*57.0);
            vec3 v=front*(h3>0.5?1.0:-1.0)*(0.4+4.6*h4*h4)*strong+beside*(fract(h1*91.0)-0.5)*3.4*strong+vec3(0.0,(-0.4+4.0*fract(h2*47.0))*strong,0.0);
            float size=0.0045+0.036*pow(fract(h4*13.0),5.0);
            float drop=at.y-Core.w,land=(v.y+sqrt(max(v.y*v.y+2.0*FALL*drop,0.0)))/FALL;
            if (age<land) {
                vec3 p=at+v*age-vec3(0.0,0.5*FALL*age*age,0.0),now=v-vec3(0.0,FALL*age,0.0),way=normalize(now),side=cross(way,normalize(Eye.xyz-p));
                side*=inversesqrt(max(dot(side,side),1e-4));
                bool thread=luck>0.55;
                size=min(size,distance(p,Eye.xyz)*0.022);
                place=p+way*st.y*size*(1.2+(thread?0.75:0.22)*length(now))+side*st.x*size;
                look=vec4(thread?2.0:1.0,h5,age,1.0);
            } else {
                float lies=age-land;
                if (lies>1.8) return;
                vec3 p=at+v*land;
                size*=(2.2+3.0*h3)*(0.4+0.6*smoothstep(0.0,0.12,lies));
                place=vec3(p.x,Core.w+0.004+0.004*h1,p.z)+vec3(st.x,0.0,st.y)*size;
                look=vec4(3.0,h5,lies,1.0-smoothstep(0.7,1.8,lies));
            }
        }
    }
    gl_Position=ToClip*vec4(place,1.0);
}
