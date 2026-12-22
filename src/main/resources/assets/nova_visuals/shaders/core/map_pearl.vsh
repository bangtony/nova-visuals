#version 330
#extension GL_ARB_separate_shader_objects : require
// Column 0: accent, strength. 1: start and end on the map. 2: how far the pearl is, clock, seconds
// since the landing or -1, height of the arc. 3: size of a line, revealed part,
// 1 when a newer pearl draws the attention.
layout(std140) uniform MapView { mat4 View; };
layout(location=0) out vec2 uv;
layout(location=1) out vec2 along;
layout(location=2) flat out int kind;

const int LINES=40;
vec2 at(float t) { return mix(View[1].xy,View[1].zw,t)+vec2(0.,View[2].w*4.*t*(1.-t)); }

void main() {
    int id=gl_VertexIndex/6,n=gl_VertexIndex%6;
    vec2 corner=vec2(n==1||n==2||n==4?1.:-1.,n==2||n==4||n==5?1.:-1.);
    vec2 p;
    uv=corner;
    along=vec2(0.);
    if(id<LINES) {
        kind=0;
        float t=(float(id)+(corner.x>0.?1.:0.))/float(LINES)*View[3].y;
        vec2 way=at(t+.004)-at(t-.004);
        way/=max(length(way),1e-6);
        p=at(t)+vec2(-way.y,way.x)*corner.y*4.*View[3].x;
        uv.y=corner.y*4.;
        along=vec2(t,t*length(View[1].zw-View[1].xy));
    } else if(id==LINES) {
        kind=1;
        float age=View[2].z,open=smoothstep(.75,1.,View[3].y);
        p=View[1].zw+corner*.155*mix(1.8,1.,open)*mix(1.,.6,View[3].z)*(age<0.?1.:1.+.35*exp(-age*4.));
        along.x=open;
    } else {
        kind=2;
        p=at(View[2].x)+corner*.07*(View[2].z<0.?1.:0.);
    }
    gl_Position=vec4(p,.9,1.);
}
