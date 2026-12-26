#version 330
#extension GL_ARB_separate_shader_objects : require
// Only how close it is to the sun is wanted, see SceneLight.
layout(location=0) out vec4 fragColor;
void main() { fragColor=vec4(1.); }