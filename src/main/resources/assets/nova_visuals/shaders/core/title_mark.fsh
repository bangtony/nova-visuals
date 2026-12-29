#version 330
#extension GL_ARB_separate_shader_objects : require
uniform sampler2D Sampler0;
// In units of the menu, from the corner of the picture.
layout(location=0) in vec2 place;
layout(location=1) flat in vec4 accent;
layout(location=2) flat in float seconds;
layout(location=3) flat in float light;
// Where the name ends and the version begins.
layout(location=4) flat in float version;
// 0 is the violet of the logo, 1 the accent.
layout(location=5) flat in float dyed;
layout(location=0) out vec4 fragColor;

// See TitleMark: the picture, the middle of the logo and the beginning of the name.
const vec2 SIZE=vec2(512.,106.),LOGO=vec2(66.,50.);
const float NAME=129.;

#include <nova_visuals:title_logo.glsl>

// The picture under a whole pixel, also where it is much smaller than painted.
vec3 shapes(vec2 at,vec2 extent) {
    vec2 texels=extent*vec2(textureSize(Sampler0,0))/SIZE;
    int n=int(clamp(ceil(max(texels.x,texels.y)*.5-.05),1.,3.));
    vec3 sum=vec3(0.);
    for(int y=0;y<n;y++) for(int x=0;x<n;x++)
        sum+=textureLod(Sampler0,(at+((vec2(x,y)+.5)/float(n)-.5)*extent)/SIZE,0.).rgb;
    return sum/float(n*n);
}
// The name and the version.
vec4 words(vec2 extent) {
    vec3 tex=shapes(place,extent);
    if(tex.r+tex.g+tex.b<.004) discard;
    // The colors next to the violet flow along the digits. An accent stays the accent and only gets lighter and darker.
    vec3 ink=dye(mix(vec3(.77,.56,1.),vec3(.52,.26,.89),light),mix(.36,0.,light));
    float flow=wave(22.,-place.x*.01);
    vec3 color=hue(ink,mix(-.17,.13,flow)*(1.-dyed))*(1.-.22*dyed*flow);
    color=mix(color,vec3(1.),mix(.26,.0,light)*wave(33.,-place.x*.0155));
    // A glint glides across from time to time.
    float glint=fract(seconds*18./64.)*460.-40.,d=(place.x-318.-.15*(place.y-53.)-glint)/12.8;
    glint=exp(-d*d);
    color=mix(color,vec3(1.),glint*mix(.9,.34,light));
    // The light breathes: the wide one a moment after the close one.
    float breath=wave(24.,0.);
    float near=tex.g*mix(.05,.13,breath)*(1.+.7*glint);
    float wide=tex.b*mix(.05,.11,wave(24.,-.09));
    vec3 glow=mix(hue(ink,mix(-.2,.15,flow)*(1.-dyed)),vec3(1.),.08*(1.-light));
    float shape=tex.r*mix(.88,1.,breath);
    if(place.x<version) {
        // The color and white run through the name, one round in 4 seconds, like in Nova Utilities.
        float at=fract((place.x-NAME)/(2.*(version-NAME))+seconds/4.),run=1.-abs(2.*at-1.);
        color=mix(dye(mix(vec3(.66,.36,.98),vec3(.58,.31,.93),light),0.),dye(mix(vec3(.985,.955,1.),vec3(.22,.05,.50),light),mix(.93,-.62,light)),run);
        shape=tex.r;
    }
    return over(color,shape,glow,(near+wide)*mix(1.,.62,light));
}

vec4 logo(vec2 extent) {
    vec2 q=place-LOGO,p=sway(q);
    return living(q,p,shapes(LOGO+p,extent).rb,extent,1.);
}

void main() {
    vec2 extent=fwidth(place);
    fragColor=place.x<NAME?logo(extent):words(extent);
}
