#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:sukuna.glsl>
uniform sampler2D Flames;
layout(location=0) out vec4 fragColor;
// Lays the fire over the picture. Every pixel gets whole groups of 2x2, each of its four starts counts the same, so no pattern is left of them.
void main() {
    vec2 texel=1.0/vec2(textureSize(Flames,0)),at=gl_FragCoord.xy*0.5,b=floor(at),f=at-b,part=1.0-0.5*f;
    vec2 one=(b-0.5+0.5/part)*texel,two=(b+1.5)*texel;
    vec4 c=(textureLod(Flames,one,0.0)*part.x+textureLod(Flames,vec2(two.x,one.y),0.0)*(1.0-part.x))*part.y
        +(textureLod(Flames,vec2(one.x,two.y),0.0)*part.x+textureLod(Flames,two,0.0)*(1.0-part.x))*(1.0-part.y);
    // Brighter than a screen can show: it gets paler instead of flat.
    vec3 light=1.0-exp(-c.rgb*1.05);
    light=mix(light,vec3(max(light.r,light.b)),0.16*smoothstep(1.7,2.8,c.r));
    fragColor=vec4(light,min(c.a,1.0))*State.w;
}
