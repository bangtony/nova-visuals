#version 330
#extension GL_ARB_separate_shader_objects : require
#include <minecraft:dynamictransforms.glsl>
#include <minecraft:globals.glsl>
#include <nova_visuals:window_frame.glsl>
uniform sampler2D Sampler0;
layout(location=0) in vec2 texCoord0;
// Red and green run from 0 to 1 across the stage, blue is the radius, see WindowFrame.
layout(location=1) in vec4 vertexColor;
layout(location=0) out vec4 fragColor;

// The scene is drawn larger than it is shown. Every pixel takes the mean of what it covers.
void main() {
    vec2 p=vertexColor.rg;
    vec2 slope=vec2(dFdx(p.x),dFdy(p.y));
    float edge=frameEdge(p,1.0-p,slope,vertexColor.b*0.25/abs(slope.x),vertexColor.a>0.998);
    float coverage=clamp(0.5-edge,0.0,1.0);
    if (coverage<=0.0) discard;
    vec2 extent=fwidth(texCoord0);
    vec3 color=vec3(0.0);
    for (int y=0;y<2;y++) for (int x=0;x<2;x++)
        color+=textureLod(Sampler0,texCoord0+(vec2(x,y)-0.5)*0.5*extent,0.0).rgb;
    color*=0.25;
    float line=clamp(0.5+edge+frameLine(),0.0,1.0);
    color+=line*(dot(color,vec3(0.3333))>0.5?-0.09:0.075);
    fragColor=vec4(color,coverage*vertexColor.a)*ColorModulator;
}
