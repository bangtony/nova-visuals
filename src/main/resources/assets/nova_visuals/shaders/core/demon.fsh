#version 330
#extension GL_ARB_separate_shader_objects : require
#ifndef SHOWCASE
#include <minecraft:fog.glsl>
uniform sampler2D WorldLight;
#endif
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};
uniform sampler2D Feathers;
layout(location=0) in vec2 uv;
layout(location=1) in vec2 cloth;
layout(location=2) in vec3 worn;
layout(location=3) in vec3 seen;
layout(location=4) in float reach;
layout(location=5) in vec3 skin;
layout(location=6) in vec2 lamp;
layout(location=0) out vec4 fragColor;

vec3 spectrum(float hue) {
    return mix(vec3(1.),clamp(abs(fract(hue+vec3(0.,2./3.,1./3.))*6.-3.)-1.,0.,1.),.82);
}
void main() {
    vec3 across=dFdx(worn),down=dFdy(worn);
    // Every pixel of the skin has one color, so its light is worked out for its middle: this far away on the screen.
    vec2 cell=uv*64.,cx=dFdx(cell),cy=dFdy(cell),off=floor(cell)+.5-cell;
    float turnover=cx.x*cy.y-cx.y*cy.x;
    vec2 away=abs(turnover)<1e-9?vec2(0.):vec2(off.x*cy.y-off.y*cy.x,cx.x*off.y-cx.y*off.x)/turnover;
    vec3 smoothed=skin+dFdx(skin)*away.x+dFdy(skin)*away.y;
    // Red is the way from the bones to the free edge, green the light. Every pixel has one color.
    vec4 pixel=texture(Feathers,uv);
    if(pixel.a<.5) discard;
    bool bone=uv.y>.75;
    // Three colors from the bones to the free edge, and one for the bones.
    vec3 deep=TextureMat[0].rgb,middle=ModelOffset,edge=TextureMat[1].rgb;
    int coded=int(TextureMat[3].z+.5);
    vec3 horn=vec3(coded>>16&255,coded>>8&255,coded&255)/255.;
    float hue=TextureMat[2].x;
    if(hue>=0.) {
        float h=hue-.30*reach;
        deep=spectrum(h+.10)*.42;
        middle=spectrum(h)*.92;
        edge=mix(spectrum(h-.14),vec3(1.),.25);
    }
    float way=pixel.r;
    vec3 color=way<.5 ? mix(deep,middle,way*2.) : mix(middle,edge,way*2.-1.);
    if(bone) color=mix(horn,mix(middle,edge,.35),.62*floor((cloth.y-9.)*5.+.5)/5.);
    color*=1.+1.7*(pixel.g-.5);
    // Flat faces under two lamps like in the game, a little higher, that stay with the body.
    mat3 turned=mat3(ModelViewMat);
    vec3 n=turned*cross(across,down),eye=-normalize(seen);
    n/=max(length(n),1e-9);
    if(dot(n,eye)<0.) n=-n;
    if(!bone) {
        // Mostly one smooth surface. A little of the flat faces stays and makes it leather.
        vec3 even=normalize(smoothed);
        n=normalize(mix(dot(even,n)<0.?-even:even,n,.16));
    }
    vec3 back=normalize(turned*vec3(-.38,.74,.56)),front=normalize(turned*vec3(.38,.74,-.56));
    vec2 facing=vec2(dot(n,back),dot(n,front)),lamps=max(facing,0.);
    float day=.50+.50*(lamps.x+lamps.y);
    float shine=TextureMat[2].w,rim=1.-max(dot(n,eye),0.);
    vec2 glint=max(vec2(dot(n,normalize(back+eye)),dot(n,normalize(front+eye))),0.);
    if(bone) {
        // Polished horn.
        color*=.90*day;
        glint=pow(glint,vec2(34.));
        color+=shine*((.42*(glint.x+glint.y)+.16*rim*rim*rim)*mix(vec3(1.),horn,.35));
    } else {
        // The skin is darker next to the bones, where it folds, and lets the light of the far side through.
        float hollow=mix(.50,1.,smoothstep(-.1,3.4,cloth.y));
        float through=max(-facing.x,0.)+max(-facing.y,0.);
        color*=hollow*(.10+.94*day+.34*through*vec3(1.,.82,.74));
        vec2 satin=pow(glint,vec2(8.)),wet=pow(glint,vec2(44.));
        color+=shine*(.25+.75*hollow)*(.20*(satin.x+satin.y)*mix(vec3(1.),edge,.75)+.34*(wet.x+wet.y)*mix(vec3(1.),edge,.5)
                +.18*rim*rim*rim*edge);
    }
    color=min(color,1.);
    color=mix(color,vec3(1.,0.,0.),.3*TextureMat[2].z);
    // Glowing wings are a little brighter than daylight can make them.
    color+=.30*TextureMat[2].y*color*(1.-color);
#ifdef SHOWCASE
    fragColor=vec4(color,1.);
#else
    vec3 light=textureLod(WorldLight,clamp((lamp+8.)/256.,vec2(.03125),vec2(.96875)),0.).rgb;
    color*=mix(light,vec3(1.),TextureMat[2].y);
    fragColor=apply_fog(vec4(color,1.),fog_spherical_distance(seen),fog_cylindrical_distance(seen),
            FogEnvironmentalStart,FogEnvironmentalEnd,FogRenderDistanceStart,FogRenderDistanceEnd,FogColor);
#endif
}
