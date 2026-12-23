#version 330
#extension GL_ARB_separate_shader_objects : require
#include <minecraft:dynamictransforms.glsl>
uniform sampler2D Sampler0;
// How clear the outline is.
uniform sampler2D Sampler1;
layout(location=0) in vec2 texCoord0;
layout(location=1) in vec4 vertexColor;
layout(location=0) out vec4 fragColor;

float roundedBox(vec2 p,vec2 halfSize,float radius) {
    vec2 q=abs(p)-halfSize+radius;
    return length(max(q,0.0))+min(max(q.x,q.y),0.0)-radius;
}

void main() {
    vec2 p=texCoord0;
    float packedStyle=round(vertexColor.g*255.0);
    float shape=floor(mod(packedStyle,16.0)/4.0);
    bool potions=mod(packedStyle,128.0)>=64.0;
    float blue=round(vertexColor.b*255.0);
    float panelHeight=112.0;
    float tabHeight=34.0*vertexColor.r;
    float body=roundedBox(p-vec2(180.0,56.0),vec2(180.0,56.0),19.0);
    float tag=roundedBox(p-vec2(67.0,14.0-tabHeight*0.5),vec2(55.0,14.0+tabHeight*0.5),10.0);
    // Join the two silhouettes before computing coverage and the outer rim.
    float k=clamp(1.0-abs(body-tag)/7.0,0.0,1.0);
    float joined=min(body,tag)-1.75*k*k;
    float edge=mix(body,joined,smoothstep(0.0,0.28,vertexColor.r));
    if (shape>2.5 && mod(packedStyle,64.0)>=16.0) {
        panelHeight=268.0;
        edge=roundedBox(p-vec2(134.0),vec2(134.0),15.0);
    } else if (shape>2.5) {
        panelHeight=151.0;
        edge=roundedBox(p-vec2(158.0,75.5),vec2(158.0,75.5),14.0);
    } else if (potions && shape<0.5) {
        // Free cards, see TrackerGlass.Card: name tag, notification, watermark. The last kind is the music with any height.
        float kind=floor(mod(packedStyle,64.0)/16.0);
        if (kind>2.5) {
            vec2 size=vec2(round(vertexColor.r*255.0)*2.0,40.0+mod(blue,128.0));
            panelHeight=size.y;
            blue=floor(blue/128.0);
            edge=roundedBox(p-size*0.5,size*0.5,mix(15.0,21.0,clamp((size.y-44.0)/72.0,0.0,1.0)));
        } else {
        vec2 size=vec2(round(vertexColor.r*255.0)*(kind>1.5?4.0:2.0),kind<0.5?40.0:kind<1.5?64.0:44.0);
        panelHeight=size.y;
        edge=roundedBox(p-size*0.5,size*0.5,kind<0.5?14.0:kind<1.5?17.0:15.0);
        }
    } else if (shape>0.0) {
        // The free end is rounded. The docked end flares out into the screen edge.
        panelHeight=potions?20.0+54.0*floor(blue*0.5):74.0+54.0*floor(mod(packedStyle,64.0)/16.0);
        float halfHeight=panelHeight*0.5;
        float distanceToDock=shape>1.5?p.y:panelHeight-p.y;
        float x=abs(p.x-33.0);
        float cap=roundedBox(vec2(x,distanceToDock-halfHeight),vec2(33.0,halfHeight),16.0);
        float foot=16.0-length(max(vec2(49.0-x,16.0-distanceToDock),vec2(0.0)));
        edge=mix(cap,distanceToDock<halfHeight?foot:cap,vertexColor.r);
        edge=max(edge,-distanceToDock-0.6);
    }
    float aa=max(fwidth(edge),0.001);
    float coverage=clamp(0.5-edge/aa,0.0,1.0);
    if (coverage<=0.0) discard;

    float light=step(128.0,packedStyle);
    float strength=(potions && shape>0.5)?mod(blue,2.0):blue;
    vec3 tint=mix(vec3(0.052,0.054,0.075),vec3(0.981,0.982,1.0),light);
    float opacity=mix(0.63,0.73,light);
    vec3 frosted=tint;
    if (strength>0.0) {
        vec2 viewport=2.0*vec2(textureSize(Sampler0,0))-vec2(mod(packedStyle,2.0),mod(floor(packedStyle/2.0),2.0));
        vec3 scene=texture(Sampler0,gl_FragCoord.xy/viewport).rgb;
        frosted=mix(scene,tint,opacity);
        // Stable sub-LSB dithering breaks up quantization bands on dark gradients.
        float noise=fract(52.982*fract(dot(gl_FragCoord.xy,vec2(0.06711056,0.00583715))));
        frosted+=(noise-0.5)/255.0;
        opacity=1.0;
    }
    float rim=clamp(0.5+(edge+1.1)/aa,0.0,1.0);
    frosted+=vec3(0.028)*(1.0-clamp(p.y/panelHeight,0.0,1.0));
    float outline=texelFetch(Sampler1,ivec2(0),0).r;
    frosted+=vec3(rim*mix(outline,-outline,light));
    fragColor=vec4(frosted,coverage*vertexColor.a*opacity)*ColorModulator;
}
