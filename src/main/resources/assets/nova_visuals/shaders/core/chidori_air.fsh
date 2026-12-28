#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:chidori.glsl>
layout(location=0) in vec2 uv;
layout(location=1) flat in vec4 look;
layout(location=2) in float along;
layout(location=0) out vec4 fragColor;
void main() {
    float kind=look.x,r=length(uv);
    vec4 result;
    if (kind<0.5) result=vec4(0.0,0.0,0.0,smoothstep(1.0,0.15,r));
    else if (kind<1.5) {
        // White with a hard edge, and blue light around it.
        float d=length(vec2(max(abs(uv.x)-along,0.0),uv.y));
        if (d>=1.0) discard;
        float soft=max(fwidth(d),0.02),core=1.0-smoothstep(0.24-soft,0.24+soft,d),g=(1.0-d)*(1.0-d);
        // Two pieces share the light around their joint.
        g*=abs(uv.x)>along?0.5:1.0;
        result=vec4(vec3(0.10,0.34,1.10)*g*0.95+vec3(0.88,0.97,1.10)*core,0.85*core+0.12*g);
    } else if (kind<2.5) {
        // The heart: a white star with pointed rays that is drawn anew all the time.
        float q=r*6.5,beat=floor(Right.w*17.0);
        vec2 dir=uv/max(r,1e-4);
        float a=noise(dir*3.1+vec2(beat*3.7,beat*1.9)+40.0),b=noise(dir*6.7-vec2(beat*2.3,beat*4.1)+90.0);
        float edge=0.78+3.1*pow(a,3.2)+1.3*b*b*b;
        // Right before the own eyes round rays would look like petals. There they are many and thin.
        if (look.y>0.5) edge=0.80+3.4*pow(noise(dir*9.5+vec2(beat*3.7,beat*1.9)+40.0),4.5)+1.6*pow(noise(dir*19.0-vec2(beat*2.3,beat*4.1)+90.0),3.0);
        float soft=max(fwidth(q),0.03)*1.5;
        float white=1.0-smoothstep(edge-soft,edge+soft,q);
        float halo=exp(-max(q-edge*0.8,0.0)*1.05)*0.95+0.42*exp(-q*q*0.085);
        halo*=smoothstep(1.0,0.72,r);
        result=vec4(mix(vec3(0.12,0.40,1.20)*halo,vec3(0.95,1.02,1.12),white),max(white,0.20*halo));
    } else if (kind<3.5) {
        float s=pow(1.0-along,1.5),core=exp(-uv.y*uv.y*9.0),wide=1.0-uv.y*uv.y,fine=0.55+0.75*noise(vec2(uv.y*6.0,along*20.0+Right.w*36.0));
        result=vec4((vec3(0.12,0.40,1.10)*wide*0.55+vec3(0.62,0.88,1.12)*core*0.50)*s*fine,0.22*s*wide);
    } else if (kind<4.5) {
        // A wave in the air: sharp in front, soft behind it. The one of the eyes is red.
        float turn=atan(uv.y,uv.x),torn=0.55+0.75*noise(vec2(turn*5.0+look.y*9.0,look.z*3.0))*noise(vec2(turn*13.0-look.z*6.0,look.y));
        float at=0.94-0.05*torn,wide=0.20*(1.0-look.z)+0.05,band=r<at?exp(-(at-r)/wide*1.6):smoothstep(at+0.035,at,r);
        float s=band*torn*(1.0-look.z)*(1.0-look.z)*1.25;
        result=look.y>8.5?vec4(mix(vec3(0.75,0.03,0.03),vec3(1.10,0.42,0.34),band*(1.0-look.z))*s,0.45*s)
            :vec4(mix(vec3(0.16,0.50,1.15),vec3(0.95,1.05,1.12),band*(1.0-look.z))*s,0.42*s);
    } else if (kind<5.5) {
        float s=max(0.0,1.0-r),hot=s*s;
        result=vec4(vec3(0.24,0.62,1.30)*s*0.9+vec3(0.85,0.90,0.80)*hot,0.25*hot);
    } else if (kind<6.5) {
        float s=max(0.0,1.0-r);
        result=vec4(vec3(1.00,0.06,0.04)*s*s+vec3(1.0,0.45,0.35)*pow(s,9.0),0.10*s*s);
    } else if (kind<7.5) {
        float s=max(0.0,1.0-abs(uv.x)),t=max(0.0,1.0-abs(uv.y));
        result=vec4((vec3(1.00,0.08,0.05)+vec3(0.2,0.55,0.50)*s*s*t*t)*s*s*t*t,0.15*s*s*t);
    } else {
        // Dust, lit by the lightning.
        float s=max(0.0,1.0-r*r),n=noise(uv*2.3+look.y)*0.65+noise(uv*5.1-look.y+look.z*2.0)*0.45;
        s=s*s*smoothstep(0.22+0.4*look.z,0.75+0.25*look.z,n+0.25*s);
        vec3 lit=Light.rgb*0.75+vec3(0.10,0.24,0.55)*min(Power.x,2.0);
        result=vec4(Ground.rgb*lit+0.05*lit,1.0)*s;
    }
    result*=look.w*Shown.w;
    if (result.a+result.b+result.r<0.004) discard;
    fragColor=result;
}
