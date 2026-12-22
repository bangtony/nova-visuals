#version 330
#extension GL_ARB_separate_shader_objects : require
#include <minecraft:dynamictransforms.glsl>
uniform sampler2D Sampler0;
layout(location=0) in vec2 texCoord0;
layout(location=1) in vec4 vertexColor;
layout(location=0) out vec4 fragColor;

void main() {
    // Preserve subpixel lines as the atlas shrinks to a small card. All
    // samples stay inside this cell and use premultiplied alpha.
    vec2 grid=vec2(3.,5.);
    vec2 uv=texCoord0*grid;
    vec2 margin=.5*grid/vec2(textureSize(Sampler0,0));
    vec2 stepUV=fwidth(uv)*.31;
    vec2 local=fract(uv);
    vec4 color=vec4(0.);
    for(int i=0;i<4;i++) {
        vec2 delta=vec2(i<2?-1.:1.,(i%2)==0?-1.:1.)*stepUV;
        vec2 p=clamp(local+delta,margin,1.-margin);
        color+=textureLod(Sampler0,(floor(uv)+p)/grid,0.)*.25;
    }
    float light=vertexColor.r;
    float boost=mix(1.25,1.68,light);
    color*=1.+boost*(1.-color.a);
    color.a=min(color.a,1.);
    color.rgb=min(color.rgb,vec3(color.a));
    color.rgb*=1.-.27*light;
    vec2 edge=min(local,1.-local);
    float fade=smoothstep(0.,.055,edge.x)*smoothstep(0.,.11,edge.y);
    fragColor=color*(fade*vertexColor.a*ColorModulator.a);
}
