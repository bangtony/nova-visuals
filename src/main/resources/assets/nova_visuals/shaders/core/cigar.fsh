#version 330
#extension GL_ARB_separate_shader_objects : require
uniform sampler2D Skin;
layout(location=0) in vec4 paint;
layout(location=1) in vec2 uv;
layout(location=2) flat in int kind;
layout(location=3) in float heat;
layout(location=4) flat in vec2 sleeve;
layout(location=0) out vec4 fragColor;
void main() {
    vec4 color=paint;
    if(kind==6) {
        vec4 layer=texture(Skin,uv);
        if(layer.a<.05) discard;
        color*=layer;
    } else if(kind==1) {
        vec4 coat=texture(Skin,uv+sleeve);
        color.rgb*=mix(texture(Skin,uv).rgb,coat.rgb,coat.a);
    } else if(kind==2) {
        vec2 hole=fract(uv*vec2(4,3))-.5;
        if(dot(hole,hole)<.063) color.rgb*=.14;
    } else if(kind==3) {
        float d=length(vec2(uv.x*(1.5+.86*uv.y),uv.y));
        color=vec4(mix(vec3(1.,.34,.025),vec3(1.,.99,.64),1.-smoothstep(.2,.87,d)),1.-smoothstep(.76,1.,d));
        color.rgb=mix(color.rgb,vec3(.31,.59,1.),1.-smoothstep(-.97,-.52,uv.y));
    } else if(kind>=4) {
        float r=max(0.,1.-length(uv));
        color.a*=r*r;
    }
    if(color.a<.004) discard;
    fragColor=vec4(color.rgb+heat*vec3(1.,.366,.05),color.a);
}
