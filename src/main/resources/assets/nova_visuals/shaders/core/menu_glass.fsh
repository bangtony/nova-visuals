#version 330
#extension GL_ARB_separate_shader_objects : require
#include <minecraft:dynamictransforms.glsl>
#include <minecraft:globals.glsl>
#include <nova_visuals:window_frame.glsl>
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
layout(location=0) in vec2 texCoord0;
layout(location=1) in vec4 vertexColor;
layout(location=0) out vec4 fragColor;

void main() {
    // Menu.shell uses a 2150 x 1400 canvas. The pane is at 530, 15 and its header ends at 115.
    vec2 p=texCoord0*vec2(2150.0,1400.0);
    vec2 slope=vec2(dFdx(p.x),dFdy(p.y));
    float unit=1.0/abs(slope.x);
    bool still=vertexColor.a>0.998;
    float edge=frameEdge(p,vec2(2150.0,1400.0)-p,slope,36.0*unit,still);
    float coverage=clamp(0.5-edge,0.0,1.0);
    if (coverage<=0.0) discard;
    float pane=frameEdge(p-vec2(530.0,15.0),vec2(2135.0,1384.0)-p,slope,26.0*unit,still);
    float header=frameSide(gl_FragCoord.y,p.y-115.0,slope.y,still);
    float line=frameLine();

    // The painted corners are already smooth. Take the color from just inside, so they are not cut twice.
    vec2 corner=clamp(p,vec2(36.0),vec2(2114.0,1364.0)),away=p-corner;
    float far=length(away);
    if (far>32.0) p=corner+away*32.0/far;
    vec4 shell=texture(Sampler0,p/vec2(2150.0,1400.0));

    float inside=clamp(0.5-pane-line,0.0,1.0);
    float panelOpacity=round(vertexColor.r*255.0)*0.01;
    float glass=(1.0-panelOpacity)*inside*clamp(0.5+header-line,0.0,1.0);
    if (glass>0.0) {
        // At zero widget blur the capture is a placeholder. Let the actual
        // background show through instead of sampling it.
        if (textureSize(Sampler1,0).x==1) shell.a*=1.0-glass;
        else shell.rgb=mix(shell.rgb,texture(Sampler1,gl_FragCoord.xy/ScreenSize).rgb,glass);
    }
    bool light=texture(Sampler0,vec2(0.01,0.5)).r>0.5;
    float inner=clamp(0.5-pane,0.0,1.0)*clamp(0.5+pane+line,0.0,1.0);
    inner=max(inner,inside*clamp(0.5+header,0.0,1.0)*clamp(0.5+line-header,0.0,1.0));
    shell=mix(shell,vec4(light?vec3(0.765,0.79,0.845):vec3(0.106),1.0),inner);
    shell=mix(shell,vec4(light?vec3(0.835,0.839,0.871):vec3(0.137),1.0),clamp(0.5+edge+line,0.0,1.0));
    fragColor=vec4(shell.rgb,shell.a*coverage*vertexColor.a)*ColorModulator;
}
