#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    // [0] the sky above and the brightness of the left side, [1] the sky at the horizon and the brightness of the right side,
    // [2] light of the sky and night vision of the right side, [3] where the right side begins, stars, begin of the haze, seconds
    mat4 TextureMat;
    vec4 ColorModulator; // the middle of the map, how wide the haze is, from 10 on the turn of the sun and 8 for each twentieth of rain
    vec3 ModelOffset;
};
uniform sampler2D Blocks;
layout(location=0) in vec2 uv;
layout(location=1) in vec4 tint;
layout(location=2) in vec4 light;
layout(location=3) in vec3 direction;
layout(location=4) in vec2 place;
layout(location=0) out vec4 fragColor;

float hash(vec2 p) {
    p=fract(p*vec2(123.34,456.21));
    p+=dot(p,p+45.32);
    return fract(p.x*p.y);
}
// The valley of the fog has a sun and a moon. They go from the east, x, to the west.
bool sunny() { return ColorModulator.w>5.0; }
float turned() { return mod(ColorModulator.w-10.0,8.0); }
float cloudy() { return floor((ColorModulator.w-10.0)/8.0)/20.0; }
vec3 toSun() { return vec3(-sin(turned()),cos(turned()),0.0); }

vec3 lights(vec3 color,vec3 d) {
    vec3 s=toSun(),t=vec3(-s.y,s.x,0.0);
    float clear=1.0-cloudy(),along=dot(d,s);
    // The warm band around the place where the sun goes down.
    float low=1.0-smoothstep(0.02,0.46,abs(s.y-0.04)),side=0.5+0.5*sign(s.x)*d.x/max(length(d.xz),0.0001);
    float band=low*pow(side,3.0)*exp2(-9.0*max(d.y,0.0))*clear;
    color=mix(color,vec3(0.98,0.56,0.32),0.72*band);
    vec2 p=vec2(d.z,dot(d,t))/max(abs(along),0.0001);
    float edge=0.004,box=max(abs(p.x),abs(p.y)),far=length(p);
    if (along>0.0) {
        color+=clear*vec3(1.0,0.70,0.40)*(0.42*exp2(-far*far*42.0)+0.16*exp2(-far*4.5))*smoothstep(-0.16,0.06,s.y);
        color=mix(color,vec3(1.0,0.96,0.80),clear*(1.0-smoothstep(0.072-edge,0.072+edge,box)));
    } else {
        float night=smoothstep(0.10,-0.16,s.y)*clear;
        color+=night*vec3(0.30,0.38,0.60)*0.34*exp2(-far*far*60.0);
        // Darker squares on the moon.
        float spots=hash(floor(p*52.0)+3.0)>0.72?0.80:1.0;
        color=mix(color,vec3(0.86,0.90,1.0)*spots,night*(1.0-smoothstep(0.050-edge,0.050+edge,box)));
    }
    return color;
}
vec3 sky(vec3 d) {
    float up=d.y;
    vec3 color=mix(TextureMat[1].rgb,TextureMat[0].rgb,smoothstep(-0.02,0.55,up));
    color*=mix(0.72,1.0,smoothstep(-0.55,0.02,up));
    float night=TextureMat[3].y;
    if (night>0.0) {
        // One star in some of the cells, none near the horizon.
        vec2 p=vec2(atan(d.x,-d.z),asin(clamp(up,-1.0,1.0)))*26.0,cell=floor(p);
        float chance=hash(cell);
        vec2 middle=cell+0.25+0.5*vec2(hash(cell+7.1),hash(cell+3.7));
        float star=chance>0.72?smoothstep(0.085,0.02,length(p-middle)):0.0;
        star*=0.55+0.45*sin(TextureMat[3].w*(0.6+chance)+chance*40.0);
        color+=night*star*smoothstep(0.02,0.30,up)*vec3(0.75,0.82,1.0);
    }
    return sunny()?lights(color,d):color;
}

// The light map of the game.
float level(float l) { return l/(4.0-3.0*l); }
vec3 seen(float lamps,float open,float bright,float night) {
    float strong=(2.0*lamps-1.0)*(2.0*lamps-1.0);
    vec3 color=max(vec3(0.039),vec3(0.60,0.62,0.68)*night);
    color+=TextureMat[2].rgb*level(open);
    color+=mix(vec3(1.0,0.78,0.50),vec3(1.0),0.7*strong)*level(lamps)*1.35;
    color=clamp(color,0.0,1.0);
    float most=max(max(color.r,color.g),color.b),rest=1.0-most;
    vec3 lifted=color*((1.0-rest*rest*rest*rest)/most);
    return clamp(mix(color,lifted,bright),0.0,1.0);
}

void main() {
    vec3 d=normalize(direction);
    if (light.w>0.9) {
        fragColor=vec4(sky(d),1.0);
        return;
    }
    vec4 texel=texture(Blocks,uv)*tint;
    if (texel.a<0.1) discard;
    bool after=gl_FragCoord.x>=TextureMat[3].x;
    vec3 lit=light.w>0.4?vec3(1.0):seen(light.x,light.y,after?TextureMat[1].a:TextureMat[0].a,after?TextureMat[2].a:0.0)*light.z;
    if (sunny() && light.w<0.4) {
        // The low sun warms the sides that look at it.
        vec3 n=normalize(cross(dFdx(direction),dFdy(direction)));
        if (dot(n,d)>0.0) n=-n;
        vec3 s=toSun();
        lit*=1.0+vec3(0.62,0.34,0.10)*max(dot(n,s),0.0)*light.y*smoothstep(-0.02,0.10,s.y)*(1.0-smoothstep(0.35,0.90,s.y))*(1.0-cloudy());
    }
    vec3 color=texel.rgb*lit;
    float far=smoothstep(TextureMat[3].z,TextureMat[3].z+ColorModulator.z,length(place-ColorModulator.xy));
    vec3 haze=mix(TextureMat[1].rgb,sky(d),0.7);
    fragColor=vec4(mix(color,haze,far),texel.a);
}
