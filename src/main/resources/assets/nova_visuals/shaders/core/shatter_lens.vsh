#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform Projection { mat4 ProjMat; };
#include <nova_visuals:shatter.glsl>
layout(location=0) out vec2 local;
layout(location=1) flat out vec2 pivot;
void main() {
    int i=gl_VertexIndex;
    local=vec2(i==1 || i==4 || i==5?1.:-1.,i==2 || i==3 || i==5?1.:-1.);
    mat3 view=mat3(ModelViewMat);
    bool rift=Core.w==6.;
    vec3 destination=Middle.xyz+(rift?riftOffset():vec3(0.));
    vec4 center=ProjMat*vec4(view*(Offset.xyz+destination),1.);
    pivot=.5+.5*center.xy/max(.001,center.w);
    // Rotate the whole surface clockwise so the rim and the closing flash stay aligned.
    vec2 plane=mat2(.940,-.342,.342,.940)*(local*vec2(1.52,1.63)*1.4);
    vec3 shift=rift?view*(riftRight()*plane.x+vec3(0.,plane.y,0.))
                   :vec3(local*5.*horizon(Offset.w/Burst.w),0.);
    gl_Position=center+ProjMat*vec4(shift,0.);
}
