#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:rasengan.glsl>
uniform sampler2D Smoke;
layout(location=0) out vec4 fragColor;
// Lays the smoke over the picture. Every pixel gets whole groups of 2x2, each of its four starts counts the same, so no pattern is left of them.
void main() {
    vec2 texel=1.0/vec2(textureSize(Smoke,0)),at=gl_FragCoord.xy*0.5,b=floor(at),f=at-b,part=1.0-0.5*f;
    vec2 one=(b-0.5+0.5/part)*texel,two=(b+1.5)*texel;
    vec4 c=(textureLod(Smoke,one,0.0)*part.x+textureLod(Smoke,vec2(two.x,one.y),0.0)*(1.0-part.x))*part.y
        +(textureLod(Smoke,vec2(one.x,two.y),0.0)*part.x+textureLod(Smoke,two,0.0)*(1.0-part.x))*(1.0-part.y);
    fragColor=min(c,1.0)*Shown.w;
}
