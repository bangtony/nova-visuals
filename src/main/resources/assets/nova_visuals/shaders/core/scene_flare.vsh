#version 330
#extension GL_ARB_separate_shader_objects : require
// How strong the flares of scene_flare.fsh are. It is the same for the whole picture, so it is found out only here. Without any there is no picture.
#include <nova_visuals:scene_light.glsl>
uniform sampler2D Depth;
uniform sampler2D Scene; // the small picture of everything bright
layout(location=0) out vec2 texCoord;
layout(location=1) flat out float power;
void main() {
    texCoord=vec2((gl_VertexIndex<<1)&2,gl_VertexIndex&2);
    gl_Position=vec4(texCoord*2.-1.,0.,1.);
    vec2 sun=light_.TextureMat[3].xy/light_.ColorModulator.xy-light_.ColorModulator.zw;
    // How much of the sun one sees between the leaves.
    float seen=0.;
    vec2 disc=vec2(.030)/light_.ColorModulator.xy;
    for (int i=0;i<24;i++) {
        float r=sqrt((float(i)+.5)/24.),w=float(i)*2.39996;
        vec2 q=(sun+vec2(cos(w),sin(w))*r*disc)*.5+.5;
        // Outside of the picture nobody knows, there it stays free.
        seen+=q.x<.0||q.x>1.||q.y>1.?.55:step(light_.TextureMat[0].w,.05/max(textureLod(Depth,q,0.).r,1e-6));
    }
    seen/=24.;
    vec2 q=clamp(sun*.5+.5,.004,.996);
    float bright=textureLod(Scene,q,0.).g+textureLod(Scene,q+vec2(.004,0.),0.).g+textureLod(Scene,q-vec2(.004,0.),0.).g;
    seen*=mix(.25,1.,smoothstep(.0,.05,bright));
    // The camera follows the cursor: it is strongest when it turns to the sun.
    vec2 pull=vec2(light_.TextureMat[1].w,light_.TextureMat[2].w);
    float turned=smoothstep(1.5,.25,length((pull-clamp(sun,-1.,1.))*vec2(1.,.55)));
    // Above 1 it is the large flare of a sun in a dark sky.
    float grand=step(1.001,light_.ModelViewMat[0].w);
    power=seen*(mix(.30,.62,grand)+mix(.70,.38,grand)*turned)*(light_.ModelViewMat[0].w-grand);
    if (power<.004) gl_Position=vec4(0.,0.,-2.,1.);
}
