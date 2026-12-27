#version 330
#extension GL_ARB_separate_shader_objects : require
#ifdef WORLD
#include <minecraft:fog.glsl>
uniform sampler2D WorldLight;
#endif
#include <nova_visuals:weather.glsl>
#ifdef PACK
// In a shader pack this is a part of its own program for the blocks, see Seasons: the color for a bright leaf and how much of it.
vec4 tinge;
#else
uniform sampler2D WorldDepth;
uniform sampler2D Scene;
layout(location=0) out vec4 fragColor;   // multiplied by its opacity
#endif
float greenness(vec3 own) { return smoothstep(0.03,0.12,(own.g-max(own.r,own.b))/max(own.g,0.004)); }

// Turns the green of leaves and grass into the colors of autumn. Every leaf of the texture keeps its own light and shadow.
void main() {
#ifdef PACK
    vec3 rel=Spot;
    float far=length(rel);
    if (far>488.0 || Autumn.x+Autumn.y<=0.0) discard;
#else
    float depth=texelFetch(WorldDepth,ivec2(gl_FragCoord.xy),0).r;
    if (depth<=0.0) discard;
    vec3 rel=unproject(gl_FragCoord.xy,depth);
    float far=length(rel);
    if (far>488.0) discard;
    vec3 was=texelFetch(Scene,ivec2(gl_FragCoord.xy),0).rgb,color=was;
    float fog=0.0;
#ifdef WORLD
    // The color without the fog of the game, which is already over it.
    fog=total_fog_value(fog_spherical_distance(rel),fog_cylindrical_distance(rel),FogEnvironmentalStart,FogEnvironmentalEnd,FogRenderDistanceStart,FogRenderDistanceEnd)*FogColor.a;
    if (fog>0.96) discard;
    color=max(was-FogColor.rgb*fog,0.0)/(1.0-fog);
#endif
#endif
    vec3 p=Eye.xyz+rel,q=p+rel/far*(0.010+far*0.0006);
    ivec2 cell=ivec2(floor(q.xz));
    Column c=column(cell);
    if (c.kind==0) discard;
#ifndef PACK
    // In the light of a lamp or of the evening green is less green.
    vec3 lit;
#ifdef WORLD
    lit=textureLod(WorldLight,vec2(c.lamp*16.0+8.0,232.0)/256.0,0.0).rgb;
#else
    lit=Lamp.rgb;
#endif
    vec3 own=color/max(lit,vec3(0.02));
    float green=greenness(own);
    if (green<=0.0) discard;
#endif

    float eps=0.02+far*0.001;
    bool leaf=false,grass=false,sown=(c.bits&16)!=0;
    float ground=c.ground+eps+((c.bits&2)!=0?2.0:(c.bits&1)!=0?1.0:0.0);
    if (p.y<=ground && p.y>c.ground-1.0-eps) grass=sown;
    else if (c.kind==2 && p.y>ground && p.y<c.top+eps) leaf=true;
    if (!leaf && !grass) {
        // Below a branch or an edge the columns beside it know more.
        for (int i=0;i<4 && !leaf && !grass;i++) {
            Column m=column(cell+(i<2?ivec2(i*2-1,0):ivec2(0,i*2-5)));
            if ((m.bits&16)!=0 && p.y>m.ground-1.1 && p.y<m.ground+1.3) grass=true;
            else if (m.kind==2 && p.y>m.ground+1.2 && p.y<m.top+1.0) leaf=true;
        }
    }
    float amount=leaf?Autumn.x:grass?Autumn.y:0.0;
    if (amount<=0.0) discard;

    // Every tree has its own color and its own time. One color goes over into the next, and nobody sees where a block ends.
    vec2 flat2=leaf?vec2(q.x+q.y*0.71,q.z-q.y*0.43)/19.0:q.xz/37.0;
    float each=clamp(0.5+(noise0(flat2).g-0.5)*1.6,0.0,1.0);
    vec2 season=seasonOf(q.xz,leaf?q.y:0.0);
    float hue=season.x+(each-0.5)*(leaf?0.40:0.50);
    float turn=clamp(amount*1.8-season.y*0.8,0.0,1.0);
    // First it gets yellow, then it takes its last color.
    vec3 first=vec3(0.86,0.74,0.22),last=leaf?leafColor(hue):grassColor(hue);
    float strong=leaf?2.75:2.15;
    vec3 goal=mix(first,last,smoothstep(0.35,1.0,turn))*strong;
    float share=smoothstep(0.0,0.5,turn);
    // Some places stay a little green.
    share*=1.0-0.30*smoothstep(0.66,0.90,season.y+0.25*(each-0.5));
#ifdef PACK
    tinge=vec4(goal,share);
#else
    share*=green;
    vec3 now=was+(goal*dot(color,vec3(0.30,0.59,0.11))-color)*(1.0-fog);
    fragColor=vec4(clamp(now,0.0,1.0)*share,share);
#endif
}
