#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform MapView { mat4 View; };
layout(location=0) in vec4 Position;
layout(location=1) in vec2 UV0;
layout(location=2) in vec4 Color;
layout(location=3) in vec4 Light;
layout(location=0) out vec2 uv;
layout(location=1) out vec4 tint;
layout(location=2) out vec3 relative;
layout(location=3) out vec4 levels;
layout(location=4) out vec2 localXZ;

void main() {
    vec2 tile=round(vec2(Color.a,Light.w)*255.);
    vec2 offset=mod(tile-View[1].xz+16.,32.)-16.;
    vec3 p=Position.xyz+(View[3].xyz+vec3(offset.x,0.,offset.y)*16.);
    p.xz=mat2(View[0].xz,View[2].xz)*p.xz;
    // Orthographic view with adjustable tilt. Compress very tall peaks
    // smoothly to keep the surrounding slopes in view when flying.
    float limit=View[3].w;
    float h=limit*p.y/sqrt(limit*limit+p.y*p.y);
    float scale=View[0].w,ct=View[1].w,st=View[2].w;
    gl_Position=vec4(vec2(p.x,st*h-ct*p.z)*scale,.50+.0028*(ct*h+st*p.z),1.);
    uv=UV0;
    tint=vec4(Color.rgb,Position.w);
    relative=p;
    float emit=round(Light.z*255.);
    levels=vec4(Light.xy,mod(emit,16.)/15.,floor(emit/16.)/15.);
    localXZ=Position.xz;
}
