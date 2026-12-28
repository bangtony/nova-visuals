#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:hollow.glsl>
#include <nova_visuals:hollow_drop.glsl>
layout(location=0) in vec2 spot;
layout(location=0) out vec4 fragColor;
// Both balls against the sky, seen as in the film: they fall towards each other, touch, and the camera goes around the drop into the red sky on its other side.
vec3 sky(vec2 p,float red) {
    // Torn clouds, drawn out along one way, with small rags between the great ones.
    vec2 r=vec2(p.x*0.83+p.y*0.56,p.y*0.83-p.x*0.56)*vec2(1.25,2.0),w=r+vec2(noise(r*1.9+3.1),noise(r*1.9+27.7))*0.85+vec2(noise(r*5.3+7.0),noise(r*5.3+51.0))*0.28;
    float f=noise(w*0.95+61.0)*0.46+noise(w*2.3+5.0)*0.27+noise(w*5.2)*0.17+noise(w*11.0)*0.10,g=noise(p*0.7+40.0);
    vec3 deep=mix(mix(vec3(0.05,0.34,0.80),vec3(0.24,0.60,0.98),g),mix(vec3(0.80,0.10,0.08),vec3(0.90,0.27,0.24),g),red);
    vec3 thin=mix(vec3(0.42,0.78,0.92),vec3(0.95,0.58,0.36),red),full=mix(vec3(0.92,1.0,1.0),vec3(1.0,0.94,0.80),red);
    vec3 c=mix(deep,thin,smoothstep(0.508,0.530,f)*0.85);
    return mix(c,full,smoothstep(0.565,0.588,f));
}
void main() {
    float c=Drop.x,px=length(dFdy(spot)),wide=Up.w;
    vec2 q=spot*vec2(wide,1.0);
    q+=Bite.w*0.030*vec2(sin(Right.w*43.0)+0.5*sin(Right.w*71.0),sin(Right.w*47.0+1.9)+0.5*sin(Right.w*79.0));
    vec2 push;
    vec4 thing=drop(q,px,push);
    // The sky turns while they come together, and passes by while the camera goes around them.
    float back=clamp((2.05-c)/1.75,0.0,1.0);
    back=back*back*(3.0-2.0*back);
    float turn=0.66*back,co=cos(turn),si=sin(turn),orbit=atan(Drop.y,Drop.z),border=Drop.w*wide;
    float red=smoothstep(px*3.0,-px*3.0,q.x-border);
    vec2 p=q-push;
    // Both skies are pictures in a mirror, and seen along the skin they are drawn out.
    p.x=border<-wide*1.2?p.x:border>wide*1.2?2.0*border-p.x:border+abs(p.x-border);
    p.y*=1.0-0.45*smoothstep(0.75,1.0,Drop.y)*smoothstep(1.3,0.2,abs(q.x-border));
    p=vec2(p.x*co-p.y*si,p.x*si+p.y*co)*(1.0+0.30*back)*0.92;
    p+=vec2(orbit*0.55-min(border,wide*1.2)*0.5,0.35*back);
    vec3 result=sky(p,red);
    // Light and shade of the great picture.
    result*=1.0-0.10*dot(spot,spot);
    result+=vec3(0.10,0.16,0.12)*(1.0-smoothstep(-1.2,0.6,spot.x))*(1.0-red);
    float near=abs(q.x-border);
    result+=vec3(0.50,0.36,0.95)*exp(-near*16.0)*0.42+vec3(0.80,0.30,0.95)*exp(-near*5.0)*0.30*exp(-pow((c-5.15)/0.16,2.0));
    // The touch bleaches the sky, and once more it turns violet for a moment.
    result=mix(result,vec3(0.86,0.95,1.0),0.55*exp(-max(c-2.05,0.0)*3.2)*smoothstep(2.0,2.12,c));
    float violet=exp(-pow((c-3.98)/0.13,2.0))*smoothstep(-0.3,0.9,spot.x);
    result=mix(result,result*vec3(0.55,0.42,1.0)+vec3(0.10,0.02,0.14),violet);
    if (c<2.06) {
        // Out of the depth to the same place. See HollowScene.sky.
        float u=clamp((c-0.45)/1.58,0.0,1.0),e=u*u*(3.0-2.0*u);
        vec2 a=vec2(mix(0.10,0.035,e)+0.16*sin(3.14159*u),mix(0.66,0.0,sin(1.5708*pow(u,0.86)))),b=vec2(mix(0.02,-0.035,e)-0.20*sin(3.14159*u),mix(-0.70,0.0,sin(1.5708*pow(u,1.05))));
        float ra=mix(0.215,0.042,pow(u,0.80)),rb=0.088-0.046*pow(u,3.0),fade=1.0-smoothstep(2.03,2.06,c);
        thing=over(thing,orb((q-b)/rb,false,px/rb)*fade);
        thing=over(thing,orb((q-a)/ra,true,px/ra)*fade);
    }
    result=mix(result,thing.rgb/max(thing.a,1e-4),thing.a);
    // Hot glare where the skin catches the light.
    float glare=exp(-pow((c-4.02)/0.12,2.0))*exp(-dot(q-vec2(0.75,-0.38),q-vec2(0.75,-0.38))*vec2(9.0,9.0).x)+exp(-pow((c-5.5)/0.18,2.0))*exp(-dot(q+vec2(0.75,-0.05),q+vec2(0.75,-0.05))*4.0)*0.8;
    result+=vec3(1.0,0.72,1.0)*glare*0.9;
    // At the end everything is pink, then white.
    float l=dot(result,vec3(0.4,0.4,0.2)),pink=smoothstep(5.86,6.18,c);
    result=mix(result,mix(vec3(0.93,0.28,0.62),vec3(1.0,0.90,1.0),smoothstep(0.25,0.85,l)),pink*0.82);
    result+=vec3(1.0,0.80,1.0)*exp(-dot(q,q)*3.0)*smoothstep(5.95,6.28,c)*0.9;
    result=mix(result,vec3(1.0,0.86,1.0),smoothstep(6.10,6.30,c)*0.85);
    // The cut into the sky is a short flash.
    result=mix(result,vec3(0.90,0.98,1.0),0.75*exp(-max(c-0.45,0.0)*9.0)*step(0.5,Film.w));
    fragColor=vec4(result,1.0)*Shown.w;
}
