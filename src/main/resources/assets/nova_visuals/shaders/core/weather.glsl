// Everything that the shaders of the weather share, see WeatherStage. Places are counted from the lowest block of the world,
// and x and z begin again every 1024 blocks.
layout(std140) uniform Weather {
    mat4 ToClip;   // from the camera to the picture
    mat4 ToWorld;  // and back
    vec4 Eye;      // the camera, seconds
    vec4 Fall;     // how far the air has carried everything, begins again every 256 blocks, 1 for rain
    vec4 Wind;     // its speed along x and z, how fast things fall, how much of a blizzard it is
    vec4 Amount;   // snow on the blocks, on the leaves, wet ground, puddles
    vec4 Air;      // the color of the air, haze in a block
    vec4 Above;    // the color overhead, how much of the sky the clouds cover
    vec4 Flakes;   // how many, how large, how much of the drifting fog, whether the camera is under a roof
    vec4 Screen;   // width, height, 1 or 2 for the range of the depth, 1 when the ground has no light map
    vec4 Trace;    // whether there are footprints, seconds until snow has filled them, the time of the footprints, whether fallen leaves stay
    vec4 Drift;    // the two layers of the drifting fog
    vec4 Lamp;     // the light on the ground without a light map, 1 when it is measured under a shader pack
    vec4 Leaf;     // a calmer wind for leaves along x and z, 1 for autumn, seconds since it began
    vec4 Autumn;   // colored trees, dry grass, leaves in the air and on the ground, seconds that they lie
    vec4 Measure;  // under a shader pack: how much of the measured light is new in this picture
};
uniform sampler2D Ground;
uniform sampler2D Noise;

// The highest block of a column in blocks, the ground below its leaves, what it is, its lamps.
struct Column { float top; float ground; int kind; int run; int bits; float lamp; float below; };
Column column(ivec2 at) {
    ivec4 v=ivec4(texelFetch(Ground,at&1023,0)*65535.0+0.5);
    Column c;
    c.top=float(v.r)/16.0;
    c.ground=float(v.g)/16.0;
    c.kind=v.b&7;
    c.run=v.b>>3&31;
    c.bits=v.b>>8;
    c.lamp=float(v.a&15);
    c.below=float(v.a>>4&15);
    return c;
}
// The same without leaves, because snow, drops and fog come through them.
float floor0(ivec2 at) { return texelFetch(Ground,at&1023,0).g*4095.9375; }
float roof(ivec2 at) { return texelFetch(Ground,at&1023,0).r*4095.9375; }

vec4 noise(vec2 at) { return texture(Noise,at); }
vec4 noise0(vec2 at) { return textureLod(Noise,at,0.0); }
float hash(vec2 p) {
    p=fract(p*vec2(.1031,.1030));
    p+=dot(p,p.yx+33.33);
    return fract((p.x+p.y)*p.x);
}
vec3 hash3(float i) {
    vec3 p=fract(i*vec3(.1031,.1030,.0973));
    p+=dot(p,p.yzx+33.33);
    return fract((p.xxy+p.yzz)*p.zyx);
}
// Which color this place has in autumn and how late it turns, both from 0 to 1. It never stands quite still.
vec2 seasonOf(vec2 at,float y) {
    vec4 broad=noise0(at/32.0+y*vec2(0.013,0.021)),wide=noise0(at.yx/64.0+0.37);
    float hue=0.40+(broad.b-0.5)*1.7+(wide.r-0.5)*1.2+0.07*sin(6.2831853*(Eye.w*12.0/4096.0+wide.g*2.0));
    return vec2(clamp(hue,0.0,1.0),clamp(0.5+(broad.g-0.5)*1.5,0.0,1.0));
}
vec3 leafColor(float t) {
    t=clamp(t,0.0,1.0)*6.0;
    vec3 c=mix(vec3(0.66,0.60,0.17),vec3(0.96,0.72,0.14),clamp(t,0.0,1.0));
    c=mix(c,vec3(0.96,0.52,0.10),clamp(t-1.0,0.0,1.0));
    c=mix(c,vec3(0.88,0.35,0.08),clamp(t-2.0,0.0,1.0));
    c=mix(c,vec3(0.80,0.22,0.08),clamp(t-3.0,0.0,1.0));
    c=mix(c,vec3(0.66,0.14,0.11),clamp(t-4.0,0.0,1.0));
    return mix(c,vec3(0.58,0.32,0.13),clamp(t-5.0,0.0,1.0));
}
vec3 grassColor(float t) {
    t=clamp(t,0.0,1.0)*3.0;
    vec3 c=mix(vec3(0.60,0.57,0.22),vec3(0.80,0.60,0.20),clamp(t,0.0,1.0));
    c=mix(c,vec3(0.82,0.45,0.15),clamp(t-1.0,0.0,1.0));
    return mix(c,vec3(0.66,0.36,0.17),clamp(t-2.0,0.0,1.0));
}
// From the camera, for a place in the picture.
vec3 unproject(vec2 pixel,float depth) {
    vec4 far=ToWorld*vec4(pixel/Screen.xy*2.0-1.0,depth*Screen.z+1.0-Screen.z,1.0);
    return far.xyz/far.w;
}
#ifdef WORLD_FALL
uniform sampler2D WorldLight;
// The light in the air: the light map of the game, or what a shader pack makes of the day. Lamps count from 0 to 15.
vec3 lightOf(float lamp,bool shade) {
    if (Lamp.w>0.5) return max(Lamp.rgb*(shade?0.72:1.0),vec3(1.0,0.80,0.54)*pow(lamp/15.0,1.7)*0.95);
    return textureLod(WorldLight,vec2(lamp*16.0+8.0,shade?216.0:248.0)/256.0,0.0).rgb;
}
#endif
