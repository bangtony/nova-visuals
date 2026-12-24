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

// A concave shoulder tangent to the bezel and the straight side. At depth r
// the capped distance matches the rounded box, including its interior (fwidth).
float shoulder(float side,float depth,float r) {
    return max(-r,r-length(max(vec2(r-side,r-depth),vec2(0.0))));
}

void main() {
    const vec2 page=vec2(4096.0,16384.0);
    vec2 pin=round(texCoord0/page);
    vec2 p=texCoord0-pin*page;
    vec2 extent=vec2(360.0,112.0);
    float radius=19.0,top=0.0;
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
    bool sidebar=shape>2.5 && mod(packedStyle,64.0)>=32.0;
    if (sidebar) {
        // The scoreboard quad spans 0..1 and matches Minecraft's exact background bounds.
        extent=1.0/max(fwidth(texCoord0),vec2(0.000001));
        p=texCoord0*extent;
        panelHeight=extent.y;
        radius=min(round(vertexColor.r*255.0),0.5*min(extent.x,extent.y));
        edge=roundedBox(p-extent*.5,extent*.5,radius);
    } else if (shape>2.5 && mod(packedStyle,64.0)>=16.0) {
        panelHeight=268.0;
        extent=vec2(268.0,pin.y>0.0?304.0:268.0);
        radius=15.0;
        edge=roundedBox(p-extent*.5,extent*.5,radius);
    } else if (shape>2.5) {
        panelHeight=151.0;
        extent=vec2(316.0,151.0);
        radius=14.0;
        edge=roundedBox(p-extent*.5,extent*.5,radius);
    } else if (potions && shape<0.5) {
        // Free cards, see TrackerGlass.Card: name tag, notification, watermark. The last kind is the music with any height.
        float kind=floor(mod(packedStyle,64.0)/16.0);
        if (kind>2.5) {
            extent=vec2(round(vertexColor.r*255.0)*2.0,40.0+mod(blue,128.0));
            panelHeight=extent.y;
            blue=floor(blue/128.0);
            radius=mix(15.0,21.0,clamp((extent.y-44.0)/72.0,0.0,1.0));
        } else {
            extent=vec2(round(vertexColor.r*255.0)*(kind>1.5?4.0:2.0),kind<0.5?40.0:kind<1.5?64.0:44.0);
            panelHeight=extent.y;
            radius=kind<0.5?14.0:kind<1.5?17.0:15.0;
        }
        edge=roundedBox(p-extent*.5,extent*.5,radius);
    } else if (shape>0.0) {
        // The free end is rounded. The docked end flares out into the screen edge.
        panelHeight=potions?20.0+54.0*floor(blue*0.5):74.0+54.0*floor(mod(packedStyle,64.0)/16.0);
        extent=vec2(66.0,panelHeight);
        radius=16.0;
        float halfHeight=panelHeight*0.5;
        float distanceToDock=shape>1.5?p.y:panelHeight-p.y;
        float x=abs(p.x-33.0);
        float cap=roundedBox(vec2(x,distanceToDock-halfHeight),vec2(33.0,halfHeight),16.0);
        float foot=16.0-length(max(vec2(49.0-x,16.0-distanceToDock),vec2(0.0)));
        edge=mix(cap,distanceToDock<halfHeight?foot:cap,vertexColor.r);
        edge=max(edge,-distanceToDock-0.6);
    } else if (pin.y<0.0) {
        top=-tabHeight;
        extent.y+=tabHeight;
        edge=roundedBox(p-vec2(0.0,top)-extent*.5,extent*.5,radius);
    }
    if (pin.y!=0.0 || pin.x!=0.0) {
        vec2 local=p-vec2(0.0,top);
        vec2 side=abs(local-extent*.5)-extent*.5;
        vec2 depth=mix(local,extent-local,greaterThan(pin,vec2(0.0)));
        if (pin.y!=0.0 && depth.y<radius) edge=shoulder(side.x,depth.y,radius);
        if (pin.x!=0.0 && depth.x<radius) edge=shoulder(side.y,depth.x,radius);
    }
    // Sidebar distances are already in framebuffer pixels. Avoid differentiating fwidth again.
    float aa=sidebar?1.0:max(fwidth(edge),0.001);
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
