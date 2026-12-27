#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;   // [0] the middle on the map, half the size, [1] turn, length, width, seed, [2] depth, rim, smear, time, [3] what it is
    vec4 ColorModulator;
    vec3 ModelOffset;
};
layout(location=0) out vec2 place;
layout(location=1) flat out vec4 form;
layout(location=2) flat out vec4 press;
layout(location=3) flat out float kind;
void main() {
    int copy=gl_VertexIndex/4,i=gl_VertexIndex%4;
    vec2 corner=vec2(i==1||i==2?1.0:-1.0,i>=2?1.0:-1.0);
    vec2 middle=TextureMat[0].xy;
    // The map goes on at its other side, so a print at an edge is drawn there as well.
    if ((copy&1)!=0) middle.x+=middle.x>0.5?-1.0:1.0;
    if ((copy&2)!=0) middle.y+=middle.y>0.5?-1.0:1.0;
    gl_Position=vec4((middle+corner*TextureMat[0].zw)*2.0-1.0,0.0,1.0);
    form=TextureMat[1];
    press=TextureMat[2];
    kind=TextureMat[3].x;
    float c=cos(form.x),s=sin(form.x);
    vec2 blocks=corner*TextureMat[0].zw*64.0;
    place=kind>0.5?blocks:vec2(c*blocks.x+s*blocks.y,-s*blocks.x+c*blocks.y);
}
