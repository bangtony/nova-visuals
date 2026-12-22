#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform Projection { mat4 ProjMat; };
#include <nova_visuals:shatter.glsl>
layout(location=0) out vec4 farPoint;
layout(location=1) flat out vec4 depthStep;
layout(location=2) flat out vec4 limits; // all the light together, how far the lamps spread, squared reach of the haze
layout(location=3) flat out vec3 tints[5];
layout(location=8) flat out vec4 across; // one pixel to the right and one up, along the far plane
layout(location=9) flat out vec4 above;

void main() {
    vec2 corner=vec2((gl_VertexIndex<<1)&2,gl_VertexIndex&2)*2.-1.;
    gl_Position=vec4(corner,0.,1.);
    // Reversed Z. Burst.x is the depth range of the device.
    mat4 inv=inverse(ProjMat*mat4(mat3(ModelViewMat)));
    farPoint=inv*vec4(corner,1.-Burst.x,1.);
    depthStep=inv[2]*Burst.x;
    across=inv[0]*2.*Screen.x;
    above=inv[1]*2.*Screen.y;

    // The same for every pixel, so it is worked out once here.
    vec3 core=Core.rgb*Core.rgb,edge=mix(core,Edge.rgb,.8);
    limits=vec4(0.);
    for(int i=0;i<5;i++) {
        vec3 tint=mix(edge,core,.25*fract(float(i)*.618));
        if(Core.w>.5 && Core.w<1.5) tint=mix(tint,spectrum(float(i)*.271+State.w*.06),.7);
        tints[i]=tint*Lamps[i].w;
        if(Lamps[i].w>0.) {
            limits.x+=max(tints[i].r,max(tints[i].g,tints[i].b));
            limits.y=max(limits.y,distance(Lamps[i].xyz,Middle.xyz));
        }
    }
    limits.z=(limits.y+1.16)*(limits.y+1.16);
}
