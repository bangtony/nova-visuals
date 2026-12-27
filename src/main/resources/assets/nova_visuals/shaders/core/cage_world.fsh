#version 330
#extension GL_ARB_separate_shader_objects : require
uniform sampler2D Skin;
layout(location=0) in vec4 paint;
layout(location=1) in vec2 uv;
layout(location=2) flat in int kind;
layout(location=3) in float shine;
layout(location=0) out vec4 fragColor;
void main() {
    vec4 color=paint;
    if(kind==1) {
        vec3 base=texture(Skin,uv).rgb;
        vec4 coat=texture(Skin,uv+vec2(0.,.25)); // right_sleeve bottom overlay if wearing gloves
        color.rgb*=mix(base,coat.rgb,coat.a);
    } else if(kind==2) {
        float t=shine;
        // Two crisp diagonal specular gleams sweeping across the dark tinted sunglasses.
        float diag=uv.x*.78+uv.y*.62;
        float g1=exp(-pow((diag-(-0.3+fract(t*.38)*2.6))*7.5,2.));
        float g2=exp(-pow((diag-(0.45+0.12*sin(t*1.6)))*9.0,2.))*.28;
        float glint=clamp(g1*.68+g2,0.,1.);
        float rim=.12*smoothstep(.75,1.,uv.y);
        color.rgb=mix(color.rgb+vec3(.12,.16,.24)*rim,vec3(.88,.94,1.),glint);
    }
    if(color.a<.004) discard;
    fragColor=color;
}
