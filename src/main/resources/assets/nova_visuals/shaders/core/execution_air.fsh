#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:execution.glsl>
layout(location=0) in vec2 uv;
layout(location=1) flat in vec4 tint;
layout(location=2) flat in vec3 look;
layout(location=0) out vec4 fragColor;
// Premultiplied. What only shines has an opacity of 0.
void main() {
    float r=dot(uv,uv);
    if (r>=1.0 && look.x!=3.0 && look.x!=6.0) discard;
    if (look.x<0.5) {
        float a=tint.a*(1.0-r)*(1.0-r);
        fragColor=vec4(0.0,0.0,0.0,a);
    } else if (look.x<1.5) {
        float o=cos(look.y*6.3+look.z),s=sin(look.y*6.3+look.z);
        vec2 p=vec2(o*uv.x-s*uv.y,s*uv.x+o*uv.y);
        float n=noise(p*2.1+look.y*70.0)*0.62+noise(p*4.6+look.y*130.0+look.z)*0.38;
        float a=tint.a*smoothstep(0.10+0.55*look.z,0.95,n*0.75+0.62*(1.0-r))*(1.0-r);
        if (a<0.003) discard;
        // Its upper side is lighter.
        vec3 color=tint.rgb*(0.80+0.26*uv.y+0.22*(n-0.5));
        fragColor=vec4(color*a,a);
    } else if (look.x<2.5) {
        float a=(1.0-abs(uv.x))*(1.0-uv.y*uv.y);
        fragColor=vec4(tint.rgb*a,0.0);
    } else if (look.x<3.5) {
        // It boils while it burns: torn at its end, white in the middle.
        float y=uv.y*0.5+0.5,run=Muzzle.w*26.0,rough=noise(vec2(y*4.5-run,look.y*40.0+uv.x*2.2))*0.62+noise(vec2(y*11.0-run*1.7,look.y*90.0+uv.x*4.5))*0.38;
        float wide=(0.15+0.95*sin(3.1416*pow(y,0.62)))*(0.58+0.80*rough);
        float x=abs(uv.x)/max(wide,0.02),a=max(0.0,1.0-x*x)*(1.0-smoothstep(0.30+0.55*rough,0.62+0.38*rough,y));
        if (a<0.004) discard;
        float heat=a*(1.15-y);
        fragColor=vec4(tint.rgb*a*mix(vec3(1.0,0.34,0.08),mix(vec3(1.0,0.72,0.34),vec3(1.0,0.97,0.88),smoothstep(0.45,0.95,heat)),smoothstep(0.05,0.45,heat)),0.0);
    } else if (look.x<4.5) {
        float a=1.0-r;
        fragColor=vec4(tint.rgb*a*a*a,0.0);
    } else if (look.x<5.5) {
        float d=(sqrt(r)-0.86)/mix(0.05,0.12,look.z),torn=0.45+0.9*noise(vec2(atan(uv.y,uv.x)*3.0,look.y*30.0));
        fragColor=vec4(tint.rgb*exp(-d*d)*torn,0.0);
    } else {
        float a=1.0-abs(uv.x),b=1.0-abs(uv.y);
        fragColor=vec4(tint.rgb*a*a*a*b*b,0.0);
    }
}
