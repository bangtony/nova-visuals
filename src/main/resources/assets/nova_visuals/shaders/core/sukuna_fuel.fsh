#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:sukuna.glsl>
layout(location=0) out vec4 fragColor;
// What feeds the fire, seen from above: every piece on the ground burns with its own flames, and in the middle they all become one.
// How much burns there, how high it gets, and how high above the ground its fuel lies.
void main() {
    vec2 p=(gl_FragCoord.xy/96.0*2.0-1.0)*Fire.w;
    float grown=0.20*smoothstep(0.0,0.16,Fire.x)+0.80*pow(smoothstep(0.12,0.66,Fire.x),1.4),far=length(p)/mix(0.55,Mode.x>0.5?1.05:1.30,grown);
    float middle=max(1.0-far*far,-1.0),all=middle,tall=max(middle,0.0),lies=0.0;
    // It jumps from piece to piece, the outer ones catch fire last.
    for (int i=0;i<28;i++) {
        vec4 o=Pieces[i];
        if (o.w<=0.0) continue;
        vec2 from=o.xz-Pyre.xz;
        float caught=smoothstep(0.0,0.30,Fire.x-0.05-0.16*length(from)),d=length(p-from)/(o.w+0.30);
        if (caught<=0.0) continue;
        float own=(1.0-d*d)*caught-(1.0-caught)*0.6,near=max(own,0.0);
        all=max(all,own)+0.22*near*max(min(all,1.0),0.0);
        tall+=near*0.13;
        lies=max(lies,near*(o.y-Pyre.y));
    }
    fragColor=vec4(all,min(tall,1.0),lies,1.0);
}
