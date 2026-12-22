#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform PreviewLight {
    vec4 swatches[4];
    vec4 spans[4];
    vec4 settings; // phase, mode (-1 for auras), light theme, selected index
};
layout(location=0) in vec2 texCoord;
layout(location=0) out vec4 fragColor;

vec3 swatch(int index) {
    int rgb=int(swatches[index/4][index%4]);
    return vec3((rgb>>16)&255,(rgb>>8)&255,rgb&255)/255.;
}

void main() {
    bool aura=settings.y<0.;
    vec2 cell=texCoord*vec2(3.,aura?2.:5.);
    int id=int(cell.x)+3*int(cell.y);
    vec2 p=fract(cell)*2.-1.;
    vec3 tint;
    float falloff;
    if(aura) {
        // Core light behind the avatar, edge light towards the outer halo.
        float r=length(p*vec2(.96,1.04));
        tint=mix(swatch(id*2),swatch(id*2+1),smoothstep(.15,.86,r));
        falloff=1.-smoothstep(.22,1.,r);
    } else {
        // Same head position, age and clock as the path in PlayerTrails.Gallery.
        float age=clamp(.45-.5*p.x*spans[id/4][id%4],0.,1.);
        if(settings.y>1.5) {
            vec3 hue=fract(settings.x*.145+age*.82+vec3(0.,.667,.333));
            tint=mix(vec3(.18),vec3(1.),smoothstep(1.,2.,abs(hue*6.-3.)));
            tint=mix(tint,vec3(.64),.18);
        } else {
            tint=mix(swatch(0),swatch(1),smoothstep(0.,.84,age));
        }
        falloff=(1.-smoothstep(.48,1.,abs(p.x)))*(1.-smoothstep(.04,1.,abs(p.y)));
    }
    // The trail blit boosts low alpha samples. Keep the glow below the
    // brightness of the preview and feather to transparent before each label.
    float strength=aura?mix(.20,.25,settings.z):mix(.080,.088,settings.z);
    float a=falloff*strength*(id==int(settings.w)?1.25:1.);
    fragColor=vec4(tint*a,a);
}
