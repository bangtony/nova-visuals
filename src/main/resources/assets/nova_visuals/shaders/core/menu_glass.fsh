#version 330
#extension GL_ARB_separate_shader_objects : require
#include <minecraft:dynamictransforms.glsl>
#include <minecraft:globals.glsl>
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
layout(location=0) in vec2 texCoord0;
layout(location=1) in vec4 vertexColor;
layout(location=0) out vec4 fragColor;

void main() {
    vec4 shell=texture(Sampler0,texCoord0);
    // Menu.shell uses a 2150 x 1400 canvas. Inset the mask by the pane's
    // stroke and keep its lower corners rounded throughout the opening zoom.
    vec2 p=texCoord0*vec2(2150.0,1400.0);
    vec2 q=vec2(abs(p.x-1332.5)-776.5,p.y-1358.0);
    float edge=max(116.0-p.y,length(max(q,0.0))-25.0);
    float panelOpacity=round(vertexColor.r*255.0)*0.01;
    float glass=(1.0-panelOpacity)*clamp(0.5-edge/max(fwidth(edge),0.001),0.0,1.0);
    if (glass>0.0) {
        // At zero widget blur the capture is a placeholder. Let the actual
        // background show through instead of sampling it.
        if (textureSize(Sampler1,0).x==1) shell.a*=1.0-glass;
        else shell.rgb=mix(shell.rgb,texture(Sampler1,gl_FragCoord.xy/ScreenSize).rgb,glass);
    }
    fragColor=vec4(shell.rgb,shell.a*vertexColor.a)*ColorModulator;
}
