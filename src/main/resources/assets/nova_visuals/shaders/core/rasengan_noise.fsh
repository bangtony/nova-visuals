#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:rasengan.glsl>
layout(location=0) out vec4 fragColor;
// A block of turbulence, painted once: 64 slices of 64x64, each with a border of its neighbors, side by side on one picture.
// Red and green are a slice and the next one, blue and alpha the same of another turbulence. It repeats after eight cells in every way.
vec3 slope(vec3 i,float seed) {
    i=mod(i,8.0);
    vec3 g=vec3(hash(i+seed),hash(i+seed+19.7),hash(i+seed+43.1))*2.0-1.0;
    return g*inversesqrt(max(dot(g,g),1e-3));
}
float perlin(vec3 p,float seed) {
    vec3 i=floor(p),f=p-i,u=f*f*f*(f*(f*6.0-15.0)+10.0);
    vec2 e=vec2(0.0,1.0);
    return mix(mix(mix(dot(slope(i,seed),f),dot(slope(i+e.yxx,seed),f-e.yxx),u.x),mix(dot(slope(i+e.xyx,seed),f-e.xyx),dot(slope(i+e.yyx,seed),f-e.yyx),u.x),u.y),
        mix(mix(dot(slope(i+e.xxy,seed),f-e.xxy),dot(slope(i+e.yxy,seed),f-e.yxy),u.x),mix(dot(slope(i+e.xyy,seed),f-e.xyy),dot(slope(i+e.yyy,seed),f-e.yyy),u.x),u.y),u.z);
}
void main() {
    vec2 at=floor(gl_FragCoord.xy),tile=floor(at/66.0),in1=at-tile*66.0-1.0;
    vec3 p=vec3(in1+0.5,tile.x+8.0*tile.y)/8.0,q=p+vec3(0.0,0.0,0.125);
    fragColor=0.5+0.80*vec4(perlin(p,3.0),perlin(q,3.0),perlin(p,71.0),perlin(q,71.0));
}
