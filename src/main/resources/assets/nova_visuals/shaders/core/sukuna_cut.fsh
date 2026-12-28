#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:sukuna.glsl>
layout(location=0) in vec2 uv;
layout(location=1) in vec3 place;
layout(location=2) flat in vec4 look;
layout(location=3) flat in float slim;
layout(location=0) out vec4 fragColor;
// 0 a thin line, 1 a beam with a black heart, 2 a line with a bend and a diamond in it, 3 the stroke of a brush, 4 blood out of a cut, 5 a scar on the water
void main() {
    float kind=look.x,seed=look.y*97.0,p=look.z,x=uv.x,y=uv.y;
    // It runs from one end to the other, stands for a moment, and is gone from its beginning.
    float head=mix(-1.25,1.25,smoothstep(0.0,0.20,p)),gone=smoothstep(0.42,1.0,p),tail=mix(-1.4,0.9,gone*gone);
    float span=smoothstep(head+0.03,head-0.16,x)*smoothstep(tail-0.05,tail+0.30,x);
    float full=pow(max(1.0-x*x,0.0),0.85),wide=full*mix(1.0,0.30,gone)*(0.35+0.65*smoothstep(0.0,0.12,p));
    vec3 color=vec3(0.0);
    float alpha=0.0;
    if (kind<0.5) {
        wide*=0.60;
        float d=abs(y)-wide,e=fwidth(y)+1e-4,white=smoothstep(e,-e,d);
        float red=exp(-max(d,0.0)*1.25)*full;
        color=vec3(1.0,0.965,0.955)*white+vec3(1.0,0.085,0.065)*red*0.62*(1.0-white);
        alpha=white+0.22*red*(1.0-white);
    } else if (kind<1.5) {
        // One side is sharp, the other one runs out.
        float side=look.y>0.5?1.0:-1.0,v=y*side,e=fwidth(y)+1e-4;
        wide*=1.35;
        float body=smoothstep(wide+e,wide-e,v)*smoothstep(-wide-e,-wide+e,v),heart=smoothstep(0.62*wide+e,0.62*wide-e,v)*smoothstep(-0.50*wide-e,-0.50*wide+e,v);
        float soft=smoothstep(-wide,-0.45*wide,v),white=body*(1.0-heart)*mix(0.80,1.0,soft),fade=exp(-max(-v-wide,0.0)*0.95)*(1.0-body)*full*step(v,0.0),red=exp(-max(v-wide,0.0)*1.5)*(1.0-body)*full*step(0.0,v);
        float streak=0.80+0.35*noise(vec2(x*slim*0.05+seed,v*3.0));
        color=vec3(1.0,0.95,0.94)*white+vec3(0.030,0.0,0.004)*heart*body+vec3(1.0,0.14,0.11)*(fade*0.70*streak+red*0.45);
        alpha=body+0.45*fade+0.18*red;
    } else if (kind<2.5) {
        float at=(look.y-0.5)*0.8,bend=1.9*(1.0-abs(x-at)/(1.0+abs(at)))-0.7,v=y-bend*(look.y>0.4?1.0:-1.0),e=fwidth(v)+1e-4;
        // The bend swells to a diamond, black with a white rim.
        float near=abs(x-at)*slim*0.16,diamond=max(0.0,1.35-near)*(1.0-0.6*gone);
        float thick=max(wide*0.42,diamond),line=smoothstep(thick+e,thick-e,abs(v)),hole=smoothstep(diamond-0.34+e,diamond-0.34-e,abs(v))*step(0.34,diamond);
        float red=exp(-max(abs(v)-thick,0.0)*1.5)*full*(1.0-line);
        color=vec3(1.0,0.96,0.95)*line*(1.0-hole)+vec3(1.0,0.09,0.07)*red*0.60;
        alpha=line+0.22*red;
    } else if (kind<3.5) {
        // Many threads side by side, as from a dry brush.
        float curve=2.6*(1.0-x*x)-1.5,v=(y-curve)/max(1.9*wide,1e-3);
        float thread=noise(vec2(x*2.2+seed,y*3.4+seed))*0.55+noise(vec2(x*5.0-seed,y*8.5))*0.45;
        float in1=smoothstep(1.0,0.72,abs(v)),stroke=in1*smoothstep(0.34+0.30*abs(v)+0.25*gone,0.52+0.30*abs(v)+0.25*gone,thread);
        float red=in1*(1.0-stroke)*0.55+0.35*exp(-max(abs(v)-1.0,0.0)*2.5)*(1.0-in1)*full;
        color=vec3(1.0,0.95,0.94)*stroke+vec3(0.85,0.045,0.040)*red;
        alpha=stroke+0.35*red;
    } else if (kind<4.5) {
        // Torn, black in the middle, red where it gets thin.
        float grown=smoothstep(0.0,0.30,p),thin=1.0-smoothstep(0.35,1.0,p),torn=noise(vec2(x*slim*0.35+seed,y*0.9))*0.6+noise(vec2(x*slim*1.3-seed,y*2.6+seed))*0.4;
        float d=full*(0.7+2.6*grown)*torn*1.25-abs(y)*0.62-1.4*(1.0-thin)-0.10;
        float body=smoothstep(0.0,0.10,d);
        color=mix(vec3(0.30,0.007,0.014),vec3(0.040,0.0,0.010),smoothstep(0.02,0.30,d))*body;
        alpha=body*0.96;
        span=1.0;
    } else {
        // It glows and gets cold.
        float e=fwidth(y)+1e-4,d=abs(y)-wide*0.5,line=smoothstep(e,-e,d),hot=exp(-p*3.4),red=exp(-max(d,0.0)*0.95)*full;
        span=smoothstep(head+0.03,head-0.16,x)*(1.0-smoothstep(0.6,1.0,p));
        color=mix(vec3(0.75,0.03,0.025),vec3(1.0,0.86,0.82),hot)*line+vec3(1.0,0.075,0.05)*red*(0.16+0.55*hot);
        alpha=line*0.8+0.10*red;
    }
    // The water ends them.
    float part=span*look.w*State.w*(kind>4.5?1.0:smoothstep(0.0,0.06,place.y-Core.w+Mode.x*9.0));
    if (Mode.w>0.5) part*=kind>4.5?0.0:0.34*exp(-max(place.y-Core.w,0.0)*0.22);
    // On the one bright picture they are black.
    color=mix(color,color*vec3(0.12,0.0,0.0),State.z*step(kind,3.5));
    if (part*alpha<0.002) discard;
    fragColor=vec4(color,min(alpha,1.0))*part;
}
