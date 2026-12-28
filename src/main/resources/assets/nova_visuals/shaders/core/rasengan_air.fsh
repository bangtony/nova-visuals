#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:rasengan.glsl>
layout(location=0) in vec2 uv;
layout(location=1) flat in vec4 look;
layout(location=2) in float along;
layout(location=0) out vec4 fragColor;
void main() {
    float kind=look.x,r=length(uv);
    vec4 result;
    if (kind<0.5) result=vec4(0.0,0.0,0.0,smoothstep(1.0,0.15,r));
    else if (kind<1.5) {
        // A wave in the air: sharp in front, soft behind it, torn by the wind.
        float turn=atan(uv.y,uv.x),torn=0.55+0.75*noise(vec2(turn*5.0+look.y*9.0,look.z*3.0))*noise(vec2(turn*13.0-look.z*6.0,look.y));
        float at=0.94-0.03*torn,wide=0.20*(1.0-look.z)+0.05,band=r<at?exp(-(at-r)/wide*1.6):smoothstep(at+0.035,at,r);
        float s=band*torn*(1.0-look.z)*(1.0-look.z)*1.25;
        result=vec4(mix(vec3(0.40,0.74,1.10),vec3(0.95,1.05,1.10),band*(1.0-look.z))*s,0.42*s);
        if (look.y>2.5) result=vec4(Ground.rgb*0.9+0.18,1.0)*s*0.55;
    } else if (kind<2.5) {
        float s=(1.0-abs(uv.y))*sin(3.14159*min(along*1.15,1.0));
        s*=s*(3.0-2.0*s);
        result=vec4(vec3(0.62,0.90,1.18)*s,0.50*s);
    } else if (kind<3.5) {
        float s=pow(1.0-along,1.6),core=exp(-uv.y*uv.y*7.0),wide=1.0-uv.y*uv.y,fine=0.70+0.45*noise(vec2(uv.y*7.0,along*16.0+Right.w*30.0));
        result=vec4((vec3(0.20,0.52,1.05)*wide*0.55+vec3(0.70,0.95,1.12)*core*0.60)*s*fine,0.28*s*wide);
    } else if (kind<4.5) {
        float s=(1.0-abs(uv.y))*smoothstep(0.0,0.10,along)*(1.0-along);
        s*=s*1.5*(0.35+0.95*noise(vec2(uv.y*3.5+look.y*20.0,along*9.0-look.z*6.0)));
        result=vec4(vec3(0.40,0.76,1.12)*s+vec3(0.40)*s*s,0.30*s);
    } else {
        float s=max(0.0,1.0-r);
        float hot=s*s;
        result=vec4(vec3(0.34,0.74,1.20)*s*0.9+vec3(0.75,0.85,0.80)*hot,0.25*hot);
    }
    result*=look.w*Shown.w;
    if (result.a+result.b<0.003) discard;
    fragColor=result;
}
