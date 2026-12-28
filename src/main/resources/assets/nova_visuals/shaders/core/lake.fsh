#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:arena.glsl>
#include <nova_visuals:arena_sky.glsl>
// Water that shows everything above it, see HallStage. The picture upside down was painted before.
uniform sampler2D Mirror;
layout(location=0) in vec3 own;
layout(location=1) in vec4 clip;
layout(location=0) out vec4 fragColor;
float swell(vec2 p) {
    float t=seconds();
    return noise(p*vec2(.9,2.3)+vec2(t*.22,t*.31))*.55+noise(p*vec2(2.1,5.2)+vec2(-t*.35,t*.47))*.28+noise(p*vec2(4.6,10.)+vec2(t*.5,-t*.62))*.17;
}
void main() {
    vec3 look=back(turned(own)+arena_.ModelOffset);
    float far=length(look);
    vec3 v=look/far;
    vec2 p=own.xz;
    // Far away the waves are finer than a pixel and melt into a calm surface.
    float fine=smoothstep(70.,8.,far),step_=.05+far*.006,h=swell(p);
    vec2 lean=vec2(swell(p+vec2(step_,0.))-h,swell(p+vec2(0.,step_))-h)/step_*fine;
    vec3 n=normalize(vec3(-lean.x*.16,1.,-lean.y*.16));
    vec2 at=clip.xy/clip.w*.5+.5;
    at+=vec2(n.x*.10,n.z*.14)*clamp(6./far,.12,1.);
    vec3 shown=texture(Mirror,clamp(at,vec2(.002),vec2(.998))).rgb;
    float flat_=pow(1.-max(dot(n,-v),0.),3.2),through=mix(.40,.96,flat_);
    vec3 deep=mix(vec3(.040,.026,.070),vec3(.095,.050,.105),h);
    vec3 c=mix(calmed(deep),shown,through);
    // The sun breaks in the waves.
    vec3 r=reflect(v,n);
    float spark=pow(max(dot(normalize(r),normalize(STAR+vec3(0.,.02,0.))),0.),420.)*fine;
    c+=vec3(1.,.62,.32)*spark*.9*seen_();
    c=mix(c,calmed(horizon(v)),1.-exp(-max(far-34.,0.)*.010));
    fragColor=vec4(c,1.);
}
