#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;  // the accent, and 1 in the light theme
    vec3 ModelOffset;
};
layout(location=0) in vec2 place;
layout(location=1) flat in vec4 look;
layout(location=2) flat in float core;
layout(location=0) out vec4 fragColor;
void main() {
    float d=dot(place,place);
    if(d>=1.) discard;
    float fade=1.-d;
    float point=exp(-d*core*core),glow=fade*fade*fade*(.30*exp(-3.4*sqrt(d))+.07);
    vec3 dark=(point*mix(look.rgb,vec3(1.),.75)+glow*2.9*look.rgb)*look.a;
    // On a bright sky a star covers what is behind it instead of adding light.
    float cover=min(1.,(point+glow*3.4)*look.a);
    float light=ColorModulator.a;
    fragColor=vec4(mix(dark,mix(vec3(1.),ColorModulator.rgb,.08)*cover,light),cover*light);
}
