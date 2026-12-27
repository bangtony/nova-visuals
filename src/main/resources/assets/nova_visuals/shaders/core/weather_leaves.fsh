#version 330
#extension GL_ARB_separate_shader_objects : require
layout(location=0) in vec2 uv;
layout(location=1) flat in vec4 tint;
layout(location=2) flat in vec4 vein;
layout(location=3) flat in vec4 look;
layout(location=0) out vec4 fragColor;
// Four leaves: a willow, an oak, a maple and a birch. The stalk is below.
void main() {
    float x=abs(uv.x),y=uv.y,d;
    if (look.x<0.5) d=0.40*pow(max(1.0-y*y,0.0),0.85)*(1.0-0.22*y)-x;
    else if (look.x<1.5) d=0.50*pow(max(1.0-y*y,0.0),0.55)*(1.0+0.22*y)*(0.80+0.22*sin(y*12.5+look.y*3.0))-x;
    else if (look.x<2.5) {
        vec2 p=vec2(uv.x,y+0.18);
        float turn=atan(p.x,p.y),lobe=pow(abs(cos(turn*2.5)),1.3);
        d=(0.34+0.62*lobe+0.05*cos(turn*17.5))*(1.0-0.13*abs(turn))-length(p);
        d*=0.6;
    } else d=0.60*pow(max(1.0-y*y,0.0),0.75)*(1.0-0.38*y)+0.022*sin(y*38.0)-x;
    // The stalk.
    float stalk=min(0.045-x,min(y+1.0,-0.45-y));
    d=max(d,stalk);
    float edge=mix(clamp(1.3/max(look.w,0.6),0.02,0.6),0.42,vein.w);
    float a=smoothstep(-edge*0.4,edge*0.6,d)*tint.a;
    if (a<0.01) discard;
    vec3 color=mix(tint.rgb,vein.rgb,smoothstep(-0.5,0.9,y+0.35*(x-0.3)));
    // Veins and a darker rim, when one is close enough to see them.
    float near=smoothstep(5.0,14.0,look.w)*(1.0-vein.w);
    float line=1.0-smoothstep(0.015,0.055,x),side=smoothstep(0.80,1.0,sin((y-x*0.85)*17.0))*(1.0-smoothstep(0.0,0.5,x));
    color*=1.0-near*(0.26*line+0.13*side+0.22*(1.0-smoothstep(0.0,0.10,d)));
    fragColor=vec4(color,a);
}
