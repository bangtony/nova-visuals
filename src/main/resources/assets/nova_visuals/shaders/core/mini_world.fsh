#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    // [0] the sky above and the brightness of the left side, [1] the sky at the horizon and the brightness of the right side,
    // [2] light of the sky and night vision of the right side, [3] where the right side begins, stars, begin of the haze, seconds
    mat4 TextureMat;
    vec4 ColorModulator; // the middle of the map, how wide the haze is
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
    return color;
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
    vec3 color=texel.rgb*lit;
    float far=smoothstep(TextureMat[3].z,TextureMat[3].z+ColorModulator.z,length(place-ColorModulator.xy));
    vec3 haze=mix(TextureMat[1].rgb,sky(d),0.7);
    fragColor=vec4(mix(color,haze,far),texel.a);
}
