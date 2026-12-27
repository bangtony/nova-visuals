#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform TargetScanData {
    mat4 Clip;
    vec4 Shift;   // camera-relative anchor shift (xyz)
    vec4 Feet;    // feet xyz, height w (<0 means Local.x already holds 0..1)
    vec4 Color;   // rgb, opacity a
    vec4 Params;  // size x, glow y, flash z, rainbow w
    vec4 Motion;  // scanPos x, tail y, hue z, time w
    vec4 Waves;   // wave0 age x, wave1 age y
};
layout(location=0) in vec4 Position;
layout(location=0) out vec2 uv;
layout(location=2) out float localY;
layout(location=3) out vec3 spot;
void main() {
    vec3 p=Position.xyz+Shift.xyz;
    localY=(p.y-Feet.y)/max(Feet.w,0.1);
    uv=vec2(0.0);
    spot=p-Feet.xyz;
    // Match Minecraft's LayeringTransform (armor uses VIEW_OFFSET_Z_LAYERING = 1 - 1/4096).
    gl_Position=Clip*vec4(p*Position.w,1.0);
}
