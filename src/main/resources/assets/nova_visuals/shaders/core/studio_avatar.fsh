#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};
uniform sampler2D Skin;
layout(location=0) in vec2 uv;
layout(location=1) flat in vec3 normal;
layout(location=2) in vec2 place;
layout(location=0) out vec4 fragColor;
void main() {
    vec4 pixel=texture(Skin,uv);
    if(pixel.a<.05) discard;
    vec3 n=normalize(normal);
    // A large lamp from the upper left, a weak one from the right, and the arch from behind.
    float key=max(dot(n,vec3(-.424,.585,.691)),0.),fill=max(dot(n,vec3(.80,.12,.59)),0.);
    float behind=max(dot(n,vec3(-.82,.30,-.49)),0.)+max(dot(n,vec3(.82,.30,-.49)),0.);
    float light=ColorModulator.a;
    vec3 lit=vec3(mix(.42,.56,light)+.66*key+.20*fill)*mix(vec3(1.),vec3(.97,.985,1.03),fill);
    lit+=ColorModulator.rgb*behind*mix(.62,.20,light);
    lit*=mix(.74,1.,smoothstep(-.1,1.15,place.x))*place.y;
    lit+=TextureMat[3].rgb*TextureMat[3].a*exp(-place.x*1.3)*(.62-.38*n.y);
    vec3 color=pixel.rgb*lit;
    color+=ColorModulator.rgb*behind*mix(.040,.0,light);
    // Bright skins keep their detail.
    color=min(color,1.-exp(-color*2.9)*.62);
    fragColor=vec4(color,pixel.a);
}
