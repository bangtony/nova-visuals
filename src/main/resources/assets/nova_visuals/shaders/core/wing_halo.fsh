#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};
uniform sampler2D Halo;
layout(location=0) in vec2 uv;
#ifdef WORLD
uniform sampler2D WorldDepth;
layout(location=1) flat in mat4 back;
#endif
layout(location=0) out vec4 fragColor;
void main() {
    vec4 halo=texture(Halo,uv);
    if(halo.a<.001) discard;
    vec3 light=halo.rgb;
    // The light belongs around the wings. On them it would wash out what they look like, and white is bright anyway.
    float least=min(light.r,min(light.g,light.b))/max(max(light.r,max(light.g,light.b)),1e-4);
    float strength=ColorModulator.z*mix(1.,.16,smoothstep(.25,.85,halo.a))*mix(1.,.62,least);
#ifdef WORLD
    // Resolve the visible surface per full-resolution pixel. The wing pivot
    // alone cannot distinguish the player's chest from the wing behind it.
    vec2 at=gl_FragCoord.xy/vec2(textureSize(WorldDepth,0))*2.-1.;
    float k=ColorModulator.w,z=texelFetch(WorldDepth,ivec2(gl_FragCoord.xy),0).r;
    vec4 p=back*vec4(at,1.-k+k*z,1.);
    if(p.w>1e-6) {
        vec3 surface=p.xyz/p.w;
        // TextureMat returns skin pixels in the posed torso frame. Background
        // pixels in the gaps between limbs remain outside this volume.
        vec3 local=(TextureMat*vec4(surface,1.)).xyz;
        float radius=7.+3.*smoothstep(8.,13.,local.y)*(1.-smoothstep(24.,28.,local.y));
        float outside=max(length(local.xz)-radius,max(-local.y,local.y-34.));
        if(outside<=0.) discard;
        strength*=smoothstep(0.,2.,outside);
        strength*=smoothstep(-.24,.02,ModelOffset.z-surface.z);
    }
#endif
    vec3 c=1.-exp(-1.9*strength*light);
    if(max(c.r,max(c.g,c.b))<.002) discard;
    // Without this grain a wide faint light has visible steps.
    float grain=fract(52.9829189*fract(dot(gl_FragCoord.xy,vec2(.06711056,.00583715))))-.5;
    fragColor=vec4(max(c+grain/255.,0.),0.);
}
