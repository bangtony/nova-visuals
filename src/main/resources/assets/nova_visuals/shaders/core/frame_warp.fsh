#version 330
#extension GL_ARB_separate_shader_objects : require
uniform sampler2D Scene;
layout(location=0) in vec2 screen;
layout(location=1) in vec3 source;
layout(location=0) out vec4 fragColor;
void main() {
    // Keep the centre projective. Ease each component back to the original
    // picture at the border, where the old frame has no extra pixels to show.
    vec2 shift=clamp(source.xy/max(source.z,0.001)-screen,vec2(-.06),vec2(.06));
    vec2 edge=smoothstep(vec2(0.),vec2(.14),1.-abs(screen));
    fragColor=textureLod(Scene,(screen+shift*edge)*.5+.5,0.);
}
