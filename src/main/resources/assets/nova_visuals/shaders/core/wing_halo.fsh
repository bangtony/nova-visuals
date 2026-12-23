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
    vec3 light=halo.rgb;
    // The light belongs around the wings. On them it would wash out what they look like, and white is bright anyway.
    float least=min(light.r,min(light.g,light.b))/max(max(light.r,max(light.g,light.b)),1e-4);
    float strength=ColorModulator.z*mix(1.,.16,smoothstep(.25,.85,halo.a))*mix(1.,.62,least);
#ifdef WORLD
    // What stands clearly in front of the wings hides their light.
    vec2 at=gl_FragCoord.xy/vec2(textureSize(WorldDepth,0))*2.-1.;
    float k=ColorModulator.w,z=texelFetch(WorldDepth,ivec2(gl_FragCoord.xy),0).r;
    vec4 p=back*vec4(at,1.-k+k*z,1.);
    strength*=smoothstep(-ModelOffset.z-1.,-ModelOffset.z-.25,-p.z/max(p.w,1e-6));
#endif
    vec3 c=1.-exp(-1.9*strength*light);
    if(max(c.r,max(c.g,c.b))<.002) discard;
    // Without this grain a wide faint light has visible steps.
    float grain=fract(52.9829189*fract(dot(gl_FragCoord.xy,vec2(.06711056,.00583715))))-.5;
    fragColor=vec4(max(c+grain/255.,0.),0.);
}
