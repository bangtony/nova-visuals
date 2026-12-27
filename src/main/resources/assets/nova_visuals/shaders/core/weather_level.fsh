#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:weather.glsl>
uniform sampler2D Scene;
layout(location=0) out vec4 fragColor;
// The colors of the weather in the light of a shader pack, as they go into the block Weather: Air, Above and Lamp.
float luma(vec3 c) { return max(dot(c,vec3(0.30,0.59,0.11)),0.004); }
vec3 under(vec3 own,vec3 seen,float bright) {
    vec3 tone=mix(own/luma(own),seen/luma(seen),0.38);
    return min(tone*bright,vec3(1.0));
}
void main() {
    int which=int(gl_FragCoord.x);
    vec3 near=texelFetch(Scene,ivec2(0,0),0).rgb,horizon=texelFetch(Scene,ivec2(1,0),0).rgb,sky=texelFetch(Scene,ivec2(2,0),0).rgb;
    if (which==0) fragColor=vec4(under(Air.rgb,horizon,mix(luma(horizon),luma(Air.rgb),0.12)),Air.a);
    else if (which==1) fragColor=vec4(under(Above.rgb,sky,mix(max(luma(sky),0.80*luma(horizon)),luma(Above.rgb),0.12)),Above.a);
    else {
        // The air is never as dark as the shadows below the trees.
        float bright=max(luma(near),min(1.25*luma(horizon),2.4*luma(near)));
        fragColor=vec4(min(mix(vec3(bright),bright*horizon/luma(horizon),0.30)+vec3(0.010,0.013,0.020),vec3(1.10)),1.0);
    }
}
