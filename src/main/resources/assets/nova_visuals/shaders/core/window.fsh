#version 330
#extension GL_ARB_separate_shader_objects : require
#include <minecraft:dynamictransforms.glsl>
#include <minecraft:globals.glsl>
#include <nova_visuals:window_frame.glsl>
uniform sampler2D Sampler0;
layout(location=0) in vec2 texCoord0;
// Red and green run from 0 to 1 across the window, blue is the radius, see WindowFrame.
layout(location=1) in vec4 vertexColor;
layout(location=0) out vec4 fragColor;

void main() {
    vec2 p=vertexColor.rg;
    vec2 slope=vec2(dFdx(p.x),dFdy(p.y));
    float edge=frameEdge(p,1.0-p,slope,vertexColor.b*0.25/abs(slope.x),vertexColor.a>0.998);
    float coverage=clamp(0.5-edge,0.0,1.0);
    if (coverage<=0.0) discard;
    vec4 color=texture(Sampler0,texCoord0);
    float line=clamp(0.5+edge+frameLine(),0.0,1.0);
    color.rgb+=line*(dot(color.rgb,vec3(0.3333))>0.5?-0.09:0.075);
    fragColor=vec4(color.rgb,color.a*coverage*vertexColor.a)*ColorModulator;
}
