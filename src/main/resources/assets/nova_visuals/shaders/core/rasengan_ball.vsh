#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:rasengan.glsl>
layout(location=0) out vec3 place;
void main() {
    int c=gl_VertexIndex%4;
    vec2 st=vec2(c==1||c==2?1.0:-1.0,c>=2?1.0:-1.0);
    float wide=Ball.w*(3.6+7.0*Power.y)+0.10;
    place=Ball.xyz+(Right.xyz*st.x+Up.xyz*st.y)*wide;
    gl_Position=ToClip*vec4(place,1.0);
}
