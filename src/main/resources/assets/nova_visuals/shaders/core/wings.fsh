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
layout(location=1) in vec3 rest;
layout(location=2) in vec3 seen;
layout(location=3) flat in vec3 across;
layout(location=4) flat in vec3 upward;
layout(location=5) flat in vec3 restAcross;
layout(location=6) flat in vec3 restUpward;
layout(location=7) flat in vec4 crease;
layout(location=8) in vec2 lamp;
layout(location=0) out vec4 fragColor;

// Snow in a cold shadow, from the deepest tone to the brightest.
const vec3 TONES[4]=vec3[](vec3(.727,.806,.843),vec3(.790,.858,.873),vec3(.880,.912,.927),vec3(.984,.984,.988));

vec3 spectrum(float hue) {
    return mix(vec3(1.),clamp(abs(fract(hue+vec3(0.,2./3.,1./3.))*6.-3.)-1.,0.,1.),.82);
}
// The gloss of thin threads: brightest where the light and the eye lean equally to both sides of them.
float gloss(vec3 thread,vec3 lamp,vec3 eye,float power) {
    float along=dot(thread,normalize(lamp+eye));
    return pow(max(0.,1.-along*along),power);
}
void main() {
    // Red is the painted tone, green the light between the feathers, blue their direction. See tools/shade_feathers.py.
    vec4 pixel=texture(Feathers,uv);
    if(pixel.a<.5) discard;
    int tone=int(pixel.r*3.+.5);
    // Every pixel of a feather has one color, so all is worked out for its middle.
    vec2 cell=uv*vec2(192.,128.),off=floor(cell)+.5-cell;
    vec3 place=rest+restAcross*off.x-restUpward*off.y;
    vec3 eye=-normalize(seen+across*off.x-upward*off.y);
    float reach=length(place-vec3(1.86,20.22,2.28))/22.;
    float hue=TextureMat[2].x;
    vec3 color=hue<0. ? mix(TextureMat[0].rgb,TextureMat[1].rgb,smoothstep(.22,.92,reach)) : spectrum(hue-.42*reach);
    // White stays exactly as it is. A deep color needs more light and shadow to show its feathers.
    vec3 depth=1.-color;
    float strong=max(depth.r,max(depth.g,depth.b));
    vec3 shade=color*TONES[tone]*mix(1.,tone==0?.80:tone==1?.90:1.,strong);
    shade+=depth*(tone==3?.30:tone==2?.10:0.);

    // Two lamps like in the game, a little higher, that stay with the body.
    vec3 n=normalize(cross(across,upward));
    if(dot(n,eye)<0.) n=-n;
    mat3 turned=mat3(ModelViewMat);
    vec3 back=normalize(turned*vec3(-.38,.74,.56)),front=normalize(turned*vec3(.38,.74,-.56));
    vec2 facing=vec2(dot(n,back),dot(n,front));
    float day=.70+.42*max(facing.x,0.)+.42*max(facing.y,0.)+.08*n.y;
    // Folds are dark next to their hinge, and the more the sharper they are.
    float fold=1.-.75*smoothstep(.04,.45,crease.w)*exp2(-.24*dot(place-crease.xyz,place-crease.xyz)/2.);
    float open=clamp(pixel.g*fold*day,0.,1.);
    vec3 dusk=mix(vec3(.54,.61,.73),.30+.34*color,strong);
    shade*=mix(dusk,vec3(1.),smoothstep(.0,.86,open));

    // Feathers are arched, so the gloss is a band, and it runs over the wing as the wing turns and beats.
    float angle=pixel.b*3.14159265;
    vec3 thread=normalize(cos(angle)*normalize(across)+sin(angle)*normalize(upward)+n*(1.25*(reach-.52)+.07*(float(tone)-1.5)));
    vec2 lit=smoothstep(-.15,.45,facing);
    float sharp=lit.x*gloss(thread,back,eye,46.)+lit.y*gloss(thread,front,eye,46.);
    float wide=lit.x*gloss(thread,back,eye,9.)+lit.y*gloss(thread,front,eye,9.);
    float edge=1.-abs(dot(n,eye));
    float shine=TextureMat[2].w*(.25+.75*pixel.g)*(.45+.55*float(tone)/3.);
    shade+=shine*(.50*sharp*mix(vec3(1.),color,.25)+.16*wide*mix(vec3(.86,.93,1.),color,.7*strong)+.22*edge*edge*edge*mix(vec3(1.),color,.5));
    shade=min(shade,1.);
    shade=mix(shade,vec3(1.,0.,0.),.3*TextureMat[2].z);
    // In their own light only a deeper shadow still shows the feathers of white wings.
    shade=pow(shade,vec3(1.+.95*TextureMat[2].y*(1.-strong)));
    // Glowing wings are a little brighter than daylight can make them.
    shade+=.30*TextureMat[2].y*shade*(1.-shade);
#ifdef SHOWCASE
    fragColor=vec4(shade,1.);
#else
    vec3 light=textureLod(WorldLight,clamp((lamp+8.)/256.,vec2(.03125),vec2(.96875)),0.).rgb;
    shade*=mix(light,vec3(1.),TextureMat[2].y);
    fragColor=apply_fog(vec4(shade,1.),fog_spherical_distance(seen),fog_cylindrical_distance(seen),
            FogEnvironmentalStart,FogEnvironmentalEnd,FogRenderDistanceStart,FogRenderDistanceEnd,FogColor);
#endif
}
