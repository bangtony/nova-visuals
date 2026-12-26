#version 330
#extension GL_ARB_separate_shader_objects : require
#include <minecraft:dynamictransforms.glsl>
// The finished GUI, blurred by TrackerGlass, and what is painted on the card, with premultiplied alpha.
uniform sampler2D InSampler;
uniform sampler2D Art;
layout(location=0) out vec4 fragColor;

// ModelViewMat: [0] the left and the upper edge and the size in pixels, [1] the radius, the visibility, the light theme and the outline,
// [2] the size of the window, whether there is a blur, and the pixels for one unit.
void main() {
    vec4 place=ModelViewMat[0],look=ModelViewMat[1],screen=ModelViewMat[2];
    vec2 p=vec2(gl_FragCoord.x,screen.y-gl_FragCoord.y)-place.xy;
    vec2 q=abs(p-place.zw*.5)-place.zw*.5+look.x;
    float edge=length(max(q,0.))+min(max(q.x,q.y),0.)-look.x;
    float coverage=clamp(.5-edge,0.,1.);
    if (coverage<=0.) discard;
    // The same glass as in tracker_glass.fsh.
    float light=look.z;
    vec3 tint=mix(vec3(.052,.054,.075),vec3(.981,.982,1.),light);
    float opacity=mix(.63,.73,light);
    vec3 c=tint;
    if (screen.z>.5) {
        c=mix(texture(InSampler,gl_FragCoord.xy/screen.xy).rgb,tint,opacity);
        c+=(fract(52.982*fract(dot(gl_FragCoord.xy,vec2(.06711056,.00583715))))-.5)/255.;
    }
    c+=vec3(.028)*(1.-clamp(p.y/place.w,0.,1.));
    c+=vec3(clamp(.5+edge+1.1*screen.w,0.,1.)*mix(look.w,-look.w,light));
    vec2 at=p/place.zw,extent=1./place.zw;
    vec4 art=vec4(0.);
    for (int i=0;i<4;i++) art+=textureLod(Art,at+(vec2(i&1,i>>1)-.5)*.5*extent,0.)*.25;
    fragColor=vec4(c*(1.-art.a)+art.rgb,coverage*look.y);
}