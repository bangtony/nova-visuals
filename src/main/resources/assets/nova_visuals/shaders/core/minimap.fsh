#version 330
#extension GL_ARB_separate_shader_objects : require
#include <minecraft:dynamictransforms.glsl>

uniform sampler2D Sampler0;
layout(location=0) in vec2 texCoord0;
layout(location=1) in vec4 vertexColor;
layout(location=0) out vec4 fragColor;

void main() {
    // Gold markers use the same textured quad batch as the map.
    if(vertexColor.b<.5) {
        vec2 p=texCoord0*2.-1.;
        float r=length(p);
        float aa=max(fwidth(r),.01);
        vec3 gold=mix(vertexColor.rgb,vec3(1.,1.,.82),.62*smoothstep(-.55,.65,p.y-.4*p.x));
        vec3 ink=mix(gold,vec3(.14,.09,.02),smoothstep(.55-aa*.5,.55+aa*.5,r));
        fragColor=vec4(ink,(1.-smoothstep(.77-aa*.5,.77+aa*.5,r))*vertexColor.a)*ColorModulator;
        return;
    }
    // Resolve four subpixels without blurring the glass border or type.
    vec2 stepUV=.25*fwidth(texCoord0);
    vec3 scene=(textureLod(Sampler0,texCoord0+stepUV,0.).rgb
               +textureLod(Sampler0,texCoord0-stepUV,0.).rgb
               +textureLod(Sampler0,texCoord0+vec2(stepUV.x,-stepUV.y),0.).rgb
               +textureLod(Sampler0,texCoord0+vec2(-stepUV.x,stepUV.y),0.).rgb)*.25;
    vec2 q=abs(texCoord0-.5)*256.-119.;
    float edge=length(max(q,0.))+min(max(q.x,q.y),0.)-9.;
    float aa=max(fwidth(edge),.001);
    float mask=clamp(.5-edge/aa,0.,1.);
    scene*=1.-.19*smoothstep(-17.,.0,edge);
    scene+=vec3(.06)*clamp(.5+(edge+.95)/aa,0.,1.);
    fragColor=vec4(scene,mask)*vertexColor*ColorModulator;
}
