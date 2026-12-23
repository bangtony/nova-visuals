#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:target_data.glsl>
// The first quad covers the whole effect, target_esp.fsh draws the light in it. Then comes the cloth of the ribbons, and one quad for each spark.
layout(location=0) out vec3 screen; // the place on the screen, still to be divided by the last number
layout(location=1) out vec4 cloth;  // along and across the ribbon, the sheen, how much it faces the camera
layout(location=2) out vec3 place;
layout(location=3) flat out int kind;
const int PIECES=96;

vec3 silk(int ribbon,float f,float r,float h,float time) {
    float a=f*TAU*1.45+time*1.70+float(ribbon)*TAU*0.5;
    float radius=r*(1.04+0.10*sin(f*7.0+time*2.40));
    return vec3(cos(a)*radius,h*(0.02+f),sin(a)*radius);
}

void main() {
    int quad=gl_VertexIndex/6,k=gl_VertexIndex%6;
    vec2 c=vec2(k==0 || k==3 || k==5?-1.0:1.0,k<2 || k==3?-1.0:1.0);
    float r=ViewRight.w,h=Center.w,time=ViewUp.w,size=Params.y;
    cloth=vec4(0.0);
    place=vec3(0.0);
    if (quad==0) {
        kind=0;
        vec2 at_=mix(Area.xy,Area.zw,c*0.5+0.5);
        screen=vec3(at_,1.0);
        gl_Position=vec4(at_,0.5,1.0);
        return;
    }
    int n=quad-1,ribbon=n/PIECES,spark=int(Params.x+0.5)==5?n-2*PIECES:n;
    if (spark>=0) {
        spark+=int(More.w+0.5);
        kind=2+spark;
        float power=Points[spark].w*size,reach=power>0.0?0.17+0.05*power:0.0;
        gl_Position=Clip*vec4(Center.xyz+Points[spark].xyz+(ViewRight.xyz*c.x+ViewUp.xyz*c.y)*reach,1.0);
        screen=gl_Position.xyw;
        return;
    }
    kind=1;
    float f=(float(n%PIECES)+c.x*0.5+0.5)/float(PIECES);
    vec3 p=silk(ribbon,f,r,h,time),along=normalize(silk(ribbon,f+0.004,r,h,time)-silk(ribbon,f-0.004,r,h,time));
    vec3 out_=normalize(vec3(p.x,0.0,p.z)),across=normalize(cross(along,out_));
    // It flutters around its middle and gets narrow at both ends.
    float flutter=0.60*sin(f*9.0-time*3.10+float(ribbon)*1.7);
    vec3 side=across*cos(flutter)+out_*sin(flutter);
    float taper=pow(sin(clamp(f,0.0,1.0)*TAU*0.5),0.70);
    place=Center.xyz+p+side*c.y*1.7*0.135*taper*size;
    float shine=pow(0.5+0.5*sin(f*8.0-time*3.40+float(ribbon)*TAU*0.5),3.0);
    cloth=vec4(f+float(ribbon)*2.0,c.y*1.7,shine,dot(cross(along,side),normalize(place)));
    gl_Position=Clip*vec4(place,1.0);
    screen=gl_Position.xyw;
}
