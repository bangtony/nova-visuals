#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:shot.glsl>
layout(std140) uniform Projection { mat4 ProjMat; };
layout(location=0) out vec2 uv;
layout(location=1) flat out int kind;
layout(location=2) out vec2 info; // strength, then what the kind needs

// The numbers are repeated in Prediction.
const int POINTS=64;
const float SPREAD=5.;

vec3 eyeSpace(vec3 p) { return mat3(ModelViewMat)*p; }
// Close to the eye the line does not get thicker. The preview is far away.
float thickness(vec3 p) {
    float far=length(p),wide=Look.x+Look.y*far;
    return Turn.w>.5?wide:min(wide,.0036*far*Look.y/.0014);
}
void show(vec3 view) { gl_Position=ProjMat*vec4(view,1.); }
// To the side of a line, as the eye sees it.
vec3 beside(vec3 p,vec3 way) {
    vec3 a=cross(way,p);
    float l=length(a);
    return l>1e-7?a/l:vec3(1.,0.,0.);
}

void main() {
    int id=gl_VertexIndex/4,n=gl_VertexIndex%4;
    vec2 corner=vec2(n==1||n==2?1.:-1.,n>=2?1.:-1.);
    bool preview=Turn.w>.5;
    uv=corner;
    info=vec2(0.);
    kind=LINE;
    if(id<POINTS-1) {
        int i=id+(corner.x>0.?1:0);
        float t=float(i)/float(POINTS-1);
        vec3 p=eyeSpace(Points[i].xyz),way=eyeSpace(Points[min(i+1,POINTS-1)].xyz-Points[max(i-1,0)].xyz);
        // Thin at the hand, which is closer to the eyes than anything else.
        float wide=thickness(p)*(preview?1.:mix(.35,1.,smoothstep(0.,.35,t)));
        show((p+beside(p,way)*corner.y*SPREAD*wide)*Points[i].w);
        uv=vec2(t*High.w,corner.y*SPREAD);
        info.x=smoothstep(0.,preview?.05:.14,t);
        return;
    }
    id-=POINTS-1;
    if(id==0) {
        kind=MARK;
        float shown=Normal.w;
        if(shown<=0.) { show(vec3(0.,0.,2.)); return; }
        vec3 across=cross(Normal.xyz,Turn.xyz);
        // The quad has room for the glow around the ring.
        vec3 p=Mark.xyz+Normal.xyz*.015+(Turn.xyz*corner.x+across*corner.y)*Mark.w*1.5*(1.+.7*(1.-shown));
        // A touch closer to the eye, so that the ground does not flicker through it.
        show(eyeSpace(p)*.996);
        uv=corner*1.5;
        info=vec2(shown,0.);
        return;
    }
    id-=1;
    kind=EDGE;
    if(Low.w<=0.) { show(vec3(0.,0.,2.)); return; }
    // Four edges along every axis.
    int axis=id/4,u=(axis+1)%3,v=(axis+2)%3;
    vec3 a=Low.xyz,b=High.xyz;
    if((id&1)==1) a[u]=b[u];
    else b[u]=a[u];
    if((id&2)==2) a[v]=b[v];
    else b[v]=a[v];
    vec3 from=eyeSpace(a),to=eyeSpace(b),way=normalize(to-from),p=corner.x<0.?from:to;
    float wide=thickness(p);
    // Both ends are a little longer, so that the three edges of a corner meet.
    show((p+way*corner.x*wide+beside(p,way)*corner.y*SPREAD*wide)*.998);
    info=vec2(Low.w,length(to-from));
    uv=vec2((corner.x*.5+.5)*info.y,corner.y*SPREAD);
}
