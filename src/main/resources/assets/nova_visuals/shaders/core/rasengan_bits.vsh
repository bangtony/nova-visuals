#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:rasengan.glsl>
layout(location=0) out vec3 place;
layout(location=1) flat out vec4 look; // the normal, how bright this stone is
// Small stones of the ground. The wind of the ball tears them out, and most fly when the victim does. See RasenganStage.
const float FALL=13.0;
void main() {
    int id=gl_VertexIndex/24,face=gl_VertexIndex/4%6,c=gl_VertexIndex%4;
    float s=float(id)*2.3+Contact.w*31.0,h1=hash(s),h2=hash(s+1.1),h3=hash(s+2.7),h4=hash(s+4.9),h5=hash(s+7.3);
    gl_Position=vec4(0.0,0.0,-1.0,1.0);
    place=vec3(0.0);
    look=vec4(0.0,1.0,0.0,0.0);
    bool early=id<26;
    float t=early?Light.w-0.10-0.80*h5:Power.z-0.02*h5;
    if (Light.w<=0.0 || t<=0.0 || t>1.9) return;
    vec3 side=normalize(cross(vec3(0.0,1.0,0.0),Way.xyz));
    float turn=h1*6.2831853,strong=early?0.55:1.0;
    vec3 out1=vec3(cos(turn),0.0,sin(turn));
    vec3 from=vec3(Contact.x,Way.w,Contact.z)+out1*(0.25+0.55*h2);
    vec3 v=out1*(0.8+2.6*h3)*strong+Way.xyz*(early?0.0:3.4*h4)+vec3(0.0,(1.8+3.2*h2)*strong,0.0);
    float land=2.0*v.y/FALL,air=min(t,land);
    vec3 p=from+v*air+vec3(0.0,-0.5*FALL*air*air,0.0);
    // One short leap, then it lies.
    float left=t-land;
    if (left>0.0) {
        float up=v.y*0.28,leap=min(left,2.0*up/FALL);
        p+=v*vec3(0.30,0.0,0.30)*leap+vec3(0.0,up*leap-0.5*FALL*leap*leap,0.0);
        air+=leap*0.6;
    }
    float size=(0.018+0.050*h4*h4)*(1.0-smoothstep(1.35,1.9,t));
    vec3 axis=normalize(vec3(h2,h3,h4)*2.0-1.0+0.01);
    float a=air*(7.0+11.0*h5)+h1*9.0,co=cos(a),si=sin(a);
    vec2 st=vec2(c==1||c==2?1.0:-1.0,c>=2?1.0:-1.0);
    float way=(face&1)==0?1.0:-1.0;
    vec3 n=face<2?vec3(way,0.0,0.0):face<4?vec3(0.0,way,0.0):vec3(0.0,0.0,way),q=n+(face<2?vec3(0.0,st):face<4?vec3(st.x,0.0,st.y):vec3(st,0.0));
    q=q*co+cross(axis,q)*si+axis*dot(axis,q)*(1.0-co);
    n=n*co+cross(axis,n)*si+axis*dot(axis,n)*(1.0-co);
    place=p+vec3(0.0,size,0.0)+q*size;
    look=vec4(n,0.70+0.55*h5);
    gl_Position=ToClip*vec4(place,1.0);
}
