#version 330
#extension GL_ARB_separate_shader_objects : require
#extension GL_ARB_gpu_shader5 : require
// The shadows in tiles of 8 x 8 points: the most and the least that anything in a tile is in front of a plane that goes through 0 in its
// middle, for each of the three sides of a block that the sun can reach, because each of them leans another way.
// Then two more steps take in the tiles beside and above it, everything that sunlight() could ask around a place in this one.
#define SHADOW_TILES
#include <nova_visuals:scene_light.glsl>
#include <nova_visuals:sunlight.glsl>
#ifdef AROUND
uniform sampler2D Most;
uniform sampler2D Least;
#endif
layout(location=0) out vec4 most;
layout(location=1) out vec4 least;
void main() {
    ivec2 at=ivec2(gl_FragCoord.xy);
    // The cosine and the sine by which the scene is turned, then how many tiles count on each side.
    vec4 numbers=light_.ColorModulator;
    // How much each side leans, from one point of the shadows to the next. The processor finds it out, see SceneLight.lean: the compiler of
    // a graphics card made infinity of it.
    vec3 lx=light_.TextureMat[0].xyz,ly=light_.TextureMat[1].xyz,high=vec3(-1e3),low=vec3(1e3);
#ifdef AROUND
    ivec2 way=AROUND==1?ivec2(1,0):ivec2(0,1);
    int reach=int(AROUND==1?numbers.z:numbers.w);
    for (int i=-reach;i<=reach;i++) {
        ivec2 q=at+way*i;
        // Nothing is known outside, so there it has to be asked.
        bool out_=q.x<0 || q.y<0 || q.x>=TILES || q.y>=TILES;
        vec3 lower=float(i*TILE)*(AROUND==1?lx:ly);
        high=max(high,out_?vec3(1e3):texelFetch(Most,q,0).xyz-lower);
        low=min(low,out_?vec3(-1e3):texelFetch(Least,q,0).xyz-lower);
    }
#else
    vec2 size=vec2(textureSize(Shadow,0));
    for (int y=0;y<TILE/2;y++) for (int x=0;x<TILE/2;x++) {
        vec2 k=2.*vec2(x,y)+1.,m=k-.5-float(TILE/2);
        vec4 d=textureGather(Shadow,(vec2(at*TILE)+k)/size);
        for (int i=0;i<4;i++) {
            // As textureGather gives them: above, above and beside, beside, itself.
            vec2 p=m+vec2(i==1||i==2?1.:0.,i<2?1.:0.);
            vec3 own=vec3(d[i])-p.x*lx-p.y*ly;
            high=max(high,own);
            low=min(low,own);
        }
    }
#endif
#ifdef AROUND
    if (AROUND==2) {
    // Half as many bits are enough at the end, when nothing becomes a little closer or further away by that.
    high=ceil((clamp(high,-1.,1.)*.5+.5)*65535.)/65535.;
    low=floor((clamp(low,-1.,1.)*.5+.5)*65535.)/65535.;
    numbers.xy=numbers.xy*.5+.5;
    }
#endif
    most=vec4(high,numbers.x);
    least=vec4(low,numbers.y);
}
