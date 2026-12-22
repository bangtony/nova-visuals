#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform MapView { mat4 Heading; };
layout(location=0) flat out vec4 ink;

void main() {
    int i=gl_VertexIndex;
    bool shadow=i<6;
    float side=i%6<3?-1.:1.;
    // Raised centre crease. The translation column carries the theme accent,
    // the last row the place on the map.
    vec3 p=i%3==0 ? vec3(0.,0.,.076) :
           i%3==1 ? vec3(side*.046,0.,-.056) : vec3(0.,.018,-.022);
    p=mat3(Heading)*p;
    vec2 screen=vec2(p.x,.42*p.y-.91*p.z);
    vec3 accent=mix(Heading[3].rgb,vec3(1.),side>0.?.64:.43);
    ink=shadow?vec4(.026,.031,.052,.74):vec4(accent,1.);
    if(shadow) screen=screen*1.23-vec2(0.,.004);
    gl_Position=vec4(screen+vec2(Heading[0].w,Heading[1].w),shadow?.87:.92,1.);
}
