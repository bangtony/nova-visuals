#version 330
#extension GL_ARB_separate_shader_objects : require
// How far away everything is, in blocks and as small as the pictures of the light. They all ask for it very often.
#include <nova_visuals:scene_light.glsl>
uniform sampler2D Depth;
layout(location=0) out vec4 fragColor;
void main() {
    fragColor=vec4(.05/max(textureLod(Depth,middle(gl_FragCoord.xy/light_.TextureMat[0].xy,vec2(textureSize(Depth,0))),0.).r,1e-6));
}