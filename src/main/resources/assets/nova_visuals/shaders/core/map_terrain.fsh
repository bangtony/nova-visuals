#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D Blocks;
uniform sampler2D WorldLight;
layout(location=0) in vec2 uv;
layout(location=1) in vec4 tint;
layout(location=2) in vec3 relative;
layout(location=3) in vec4 levels;
layout(location=4) in vec2 localXZ;
layout(location=0) out vec4 fragColor;

void main() {
    vec3 color;
    if(tint.w<0.) {
        float deep=smoothstep(.0,15.,-tint.w);
        vec2 p=uv*.02454369;
        float swell=sin(3.*p.x+5.*p.y)+cos(5.*p.x-2.*p.y);
        float ripple=sin(44.*p.x+161.*p.y+2.*swell)*sin(9.*p.x-61.*p.y);
        vec3 bay=mix(tint.rgb,vec3(.28,.81,.78),.57);
        vec3 sea=tint.rgb*vec3(.56,.80,.74);
        color=tint.w< -16. ? vec3(1.,.45,.08) : mix(bay,sea,deep);
        color+=vec3(.7,.9,1.)*(.019*swell+.029*ripple+.09*smoothstep(.81,1.,ripple));
    } else {
        vec4 albedo=texture(Blocks,uv,.38);
        if(albedo.a<.22) discard;
        color=albedo.rgb*tint.rgb*tint.w;
        color=mix(vec3(dot(color,vec3(.23,.65,.12))),color,1.04);
        color+=vec3(.008,.014,.023);
    }
    float haze=smoothstep(15.,55.,-relative.z)*.13;
    color=mix(color,vec3(.52,.7,.86),haze);

    // X is the block light propagated by the game, Y is sky exposure.
    // Sample the same texel centres as the world renderer on every frame.
    vec2 light=vec2(max(levels.x,levels.z),levels.y);
    vec3 illumination=textureLod(WorldLight,(light*15.+.5)/16.,0.).rgb;
    vec3 floorLight=vec3(.14,.16,.21);
    color*=mix(floorLight,vec3(1.),illumination);
    // Keep tiny emissive models visible even when a torch is subpixel.
    color+=vec3(1.,.76,.4)*.19*levels.z*levels.z;
    if(levels.w>0.) {
        vec2 d=fract(localXZ)-.5;
        color+=vec3(1.,.75,.37)*.64*levels.w*levels.w*exp(-dot(d,d)*13.);
    }
    fragColor=vec4(color,1.);
}
