#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:hitbox.glsl>
layout(std140) uniform Projection { mat4 ProjMat; };
layout(location=0) out vec2 uv;
layout(location=1) flat out int kind;
layout(location=2) flat out vec4 info; // strength, aimed, size of the side or length of the edge

// The numbers are repeated in CustomHitbox.
const int QUADS=19;
const float SPREAD=5.;

vec3 eyeSpace(vec3 p) { return mat3(ModelViewMat)*p; }
// A touch closer to the eye, so that the box does not flicker on the ground.
void show(vec3 view) { gl_Position=ProjMat*vec4(view*.998,1.); }
void hide() { gl_Position=vec4(0.,0.,-2.,1.); }
vec3 beside(vec3 p,vec3 way) {
    vec3 a=cross(way,p);
    float l=length(a);
    return l>1e-7?a/l:vec3(1.,0.,0.);
}

void main() {
    int id=gl_VertexIndex/4,n=gl_VertexIndex%4,part=id%QUADS;
    vec2 corner=vec2(n==1||n==2?1.:-1.,n>=2?1.:-1.),half_=corner*.5+.5;
    Body body=Bodies[id/QUADS];
    vec3 a=body.low.xyz,b=body.high.xyz;
    float aimed=body.high.w;
    kind=SIDE;
    uv=corner;
    info=vec4(body.low.w,aimed,0.,0.);
    if(part<6) {
        // A side: one axis stands still.
        if(Look.w<=0. && Look.z<SOFT) { hide(); return; }
        int axis=part/2,u=(axis+1)%3,v=(axis+2)%3;
        vec3 p=(part&1)==0?a:b;
        p[u]=mix(a[u],b[u],half_.x);
        p[v]=mix(a[v],b[v],half_.y);
        info.zw=vec2(b[u]-a[u],b[v]-a[v]);
        uv=half_*info.zw;
        show(eyeSpace(p));
        return;
    }
    part-=6;
    kind=EDGE;
    vec3 from,to;
    float wide=1.+.45*aimed;
    if(part<12) {
        if(Look.z==SOFT) { hide(); return; }
        int axis=part/4,u=(axis+1)%3,v=(axis+2)%3;
        if((part&1)==1) a[u]=b[u];
        else b[u]=a[u];
        if((part&2)==2) a[v]=b[v];
        else b[v]=a[v];
        from=a;
        to=b;
        info.z=Look.z==CORNERS?1.:0.;
    } else {
        if(body.look.w<0.) { hide(); return; }
        from=vec3((a.x+b.x)*.5,a.y+body.look.w,(a.z+b.z)*.5);
        to=from+body.look.xyz*(1.+(b.x-a.x)*.5);
        wide*=.85;
        info.z=2.;
    }
    info.w=length(to-from);
    from=eyeSpace(from);
    to=eyeSpace(to);
    vec3 way=normalize(to-from),p=corner.x<0.?from:to;
    float far=length(p);
    // Close to the eye it does not get thicker.
    wide*=min(Look.x+Look.y*far,3.8*Look.y*far);
    // Both ends are a little longer, so that the three edges of a corner meet.
    show(p+way*corner.x*wide+beside(p,way)*corner.y*SPREAD*wide);
    uv=vec2(half_.x*info.w,corner.y*SPREAD);
}
