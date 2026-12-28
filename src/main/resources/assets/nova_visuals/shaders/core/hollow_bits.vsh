#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:hollow.glsl>
layout(location=0) out vec3 place;
layout(location=1) flat out vec4 look; // the normal, how bright this stone is
// Small stones of the ground. Around the player they rise while the ball gathers, and along the way of the ball they are torn out. See HollowStage.
const float FALL=13.0;
void main() {
    int id=gl_VertexIndex/24,face=gl_VertexIndex/4%6,c=gl_VertexIndex%4;
    float s=float(id)*2.3+From.w*31.0,h1=hash(s),h2=hash(s+1.1),h3=hash(s+2.7),h4=hash(s+4.9),h5=hash(s+7.3);
    gl_Position=vec4(0.0,0.0,-1.0,1.0);
    place=vec3(0.0);
    look=vec4(0.0,1.0,0.0,0.0);
    vec3 side=normalize(cross(vec3(0.0,1.0,0.0),Way.xyz)),p;
    float t,size=0.022+0.055*h4*h4,air;
    if (id<34) {
        // They hang in the air around the feet, and the shot blows them away.
        t=Power.z-0.10-1.1*h5;
        if (Power.z<=0.0 || t<=0.0) return;
        float a=h1*6.2831853+0.35*t,r=0.55+1.9*h2,up=(0.25+1.35*h3)*(1.0-exp(-t*1.1))+0.05*sin(t*2.6+h1*20.0);
        p=vec3(From.x,Feet.x,From.z)-Way.xyz*1.05+vec3(cos(a),0.0,sin(a))*r+vec3(0.0,up,0.0);
        air=t*0.55;
        if (Light.w>0.0) {
            float k=Light.w;
            vec3 v=normalize(vec3(cos(a),0.15,sin(a))-Way.xyz*0.5)*(2.0+4.0*h4);
            p+=v*(1.0-exp(-k*2.6))/2.6*2.0-vec3(0.0,0.5*FALL*k*k*0.7,0.0);
            if (p.y<Feet.x) p.y=Feet.x;
            size*=1.0-smoothstep(0.8,1.4,k);
            air+=k*3.0*(1.0-smoothstep(0.3,0.9,k));
        }
        size*=smoothstep(0.0,0.2,t);
    } else {
        // They leave the ground when the ball is over them.
        float along=0.6+pow(h1,1.25)*13.0;
        t=Fly.y-along<0.0?-1.0:Shown.y+0.35-0.10*along*0.35;
        if (Light.w<=0.0 || t<=0.0 || t>2.2) return;
        vec3 v=side*(h2-0.5)*7.0+Way.xyz*(0.8+3.5*h3)+vec3(0.0,2.0+4.6*h5,0.0);
        float land=2.0*v.y/FALL;
        air=min(t,land);
        p=vec3(From.x,Way.w,From.z)+Way.xyz*along+side*(h4-0.5)*Power.w*1.5+v*air+vec3(0.0,-0.5*FALL*air*air,0.0);
        size*=1.0-smoothstep(1.4,2.1,t);
        air*=2.0;
    }
    if (size<=0.001 || Core.w>0.3 && distance(p,Core.xyz)<Core.w*1.12) return;
    vec3 axis=normalize(vec3(h2,h3,h4)*2.0-1.0+0.01);
    float a=air*(3.0+5.0*h5)+h1*9.0,co=cos(a),si=sin(a);
    vec2 st=vec2(c==1||c==2?1.0:-1.0,c>=2?1.0:-1.0);
    float way=(face&1)==0?1.0:-1.0;
    vec3 n=face<2?vec3(way,0.0,0.0):face<4?vec3(0.0,way,0.0):vec3(0.0,0.0,way),q=n+(face<2?vec3(0.0,st):face<4?vec3(st.x,0.0,st.y):vec3(st,0.0));
    q=q*co+cross(axis,q)*si+axis*dot(axis,q)*(1.0-co);
    n=n*co+cross(axis,n)*si+axis*dot(axis,n)*(1.0-co);
    place=p+vec3(0.0,size,0.0)+q*size;
    look=vec4(n,0.70+0.55*h5);
    gl_Position=ToClip*vec4(place,1.0);
}
