#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 Pixel;
    vec3 ModelOffset;
};
uniform sampler2D HandsLayer;
layout(location=0) out vec4 fragColor;
void main() {
    vec2 uv=gl_FragCoord.xy*Pixel.xy;
    // At 2x a linear lookup integrates four subpixels. Narrow shoulders soften
    // diagonal coverage without smearing the texture or sampling the world.
    vec4 center=textureLod(HandsLayer,uv,0.);
    if (center.a==0.) discard;
    vec2 dx=vec2(Pixel.z,0.), dy=vec2(0.,Pixel.w);
    vec4 edges=textureLod(HandsLayer,uv-dx,0.)+textureLod(HandsLayer,uv+dx,0.)
              +textureLod(HandsLayer,uv-dy,0.)+textureLod(HandsLayer,uv+dy,0.);
    fragColor=center*.72+edges*.07;
}
