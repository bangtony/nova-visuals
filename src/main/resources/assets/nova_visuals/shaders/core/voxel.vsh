#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:voxel.glsl>
uniform sampler2D Art;
layout(location=0) out vec4 clip;
layout(location=1) out vec4 at;        // what the part needs, smooth
layout(location=2) flat out vec4 ink;  // its color
layout(location=3) flat out vec4 side; // the way it faces, and one number more
layout(location=4) out vec2 more_;     // the place on a face
const vec2 CORNER[4]=vec2[4](vec2(-1.,1.),vec2(-1.,-1.),vec2(1.,-1.),vec2(1.,1.));

void put(vec3 world) { clip=gl_Position=seen(world); }
void none() { clip=gl_Position=vec4(0.,0.,-2.,1.); }

void main() {
    int q=gl_VertexIndex/4;
    vec2 c=CORNER[gl_VertexIndex%4];
    at=vec4(c,0.,0.);
    ink=vec4(1.);
    more_=c;
    side=vec4(0.,0.,1.,0.);

#ifdef VOXELS
    int pixel=q/6,face=q%6;
    ivec2 cell=ivec2(pixel%32,pixel/32),home=ivec2(int(item_.shape.x)%CELLS.x,int(item_.shape.x)/CELLS.x)*32;
    vec4 own=texelFetch(Art,home+cell,0);
    float burst=item_.shape.y,gap=item_.shape.w;
    if (own.a<.004) { none(); return; }
    float brush=item_.state.x*brushed(cell);
    if (own.a>.996 && burst<=0. && gap<=0. && face>1) {
        // Between two pixels nothing can be seen.
        ivec2 next=cell+(face==2?ivec2(0,-1):face==3?ivec2(0,1):face==4?ivec2(-1,0):ivec2(1,0));
        if (all(greaterThanEqual(next,ivec2(0))) && all(lessThan(next,ivec2(32))) && texelFetch(Art,home+next,0).a>.996) { none(); return; }
    }
    vec3 n=face==0?vec3(0.,0.,1.):face==1?vec3(0.,0.,-1.):face==2?vec3(0.,1.,0.):face==3?vec3(0.,-1.,0.):face==4?vec3(-1.,0.,0.):vec3(1.,0.,0.);
    vec3 p=face==0?vec3(c.x,c.y,1.):face==1?vec3(-c.x,c.y,-1.):face==2?vec3(c.x,1.,-c.y):face==3?vec3(c.x,-1.,c.y):face==4?vec3(-1.,c.y,c.x):vec3(1.,c.y,-c.x);
    float size=own.a*(1.-gap*.16)*max(0.,1.-item_.shape.z*(1.15+.6*hash(vec2(pixel,3.))));
    p*=vec3(.03125*size,.03125*size,.0625*size*(1.+.35*brush));
    vec3 seat=vec3((float(cell.x)+.5)/16.-1.,1.-(float(cell.y)+.5)/16.,0.);
    if (burst>0.) {
        // It comes apart into its pixels. Each has its own way and turns on it.
        vec3 way=vec3(hash(vec2(pixel,1.))-.5,hash(vec2(pixel,2.))-.5,hash(vec2(pixel,5.))-.5);
        way=normalize(way+vec3(seat.xy*1.1,0.)+.001)*(.5+hash(vec2(pixel,9.)));
        float a=burst*(hash(vec2(pixel,4.))-.5)*7.,b=burst*(hash(vec2(pixel,6.))-.5)*7.;
        mat3 turn=mat3(cos(a),0.,-sin(a),0.,1.,0.,sin(a),0.,cos(a))*mat3(1.,0.,0.,0.,cos(b),sin(b),0.,-sin(b),cos(b));
        p=turn*p;
        n=turn*n;
        seat+=way*burst;
    }
    seat.z+=.05*brush;
    vec4 world=item_.model*vec4(seat+p,1.);
    side=vec4(normalize(mat3(item_.model)*n),brush);
    ink=vec4(mix(own.rgb,stage_.more[3].rgb,brush*.72),1.);
    at=vec4(world.xyz,0.);
    put(world.xyz);
#endif

#ifdef PLATE
    // The empty places of the canvas. They come from the middle.
    ivec2 cell=ivec2(q%32,q/32);
    vec2 seat=vec2((float(cell.x)+.5)/16.-1.,1.-(float(cell.y)+.5)/16.);
    float open=clamp(stage_.wave.z*2.4-length(seat)*.95,0.,1.);
    open=open*open*(3.-2.*open);
    if (open<=0.) { none(); return; }
    float brush=brushed(cell);
    ink=vec4(float((cell.x+cell.y)&1),brush,cell.x==15||cell.x==16?1.:0.,open);
    put((item_.model*vec4(seat+c*.03125*open,-.075+.05*brush,1.)).xyz);
#endif

#ifdef MOTES
    // Pixels of its color that rise around it.
    float n=float(q),k_=stage_.tone.w*(.045+.05*hash(vec2(n,1.)))+hash(vec2(n,2.)),life=fract(k_),k=n+floor(k_)*37.;
    float angle=hash(vec2(k,3.))*6.2832+stage_.tone.w*.10,far=.75+1.1*hash(vec2(k,4.));
    vec3 p=vec3(cos(angle)*far,mix(-1.25,1.6,life),sin(angle)*far*.6);
    float size=(.012+.020*hash(vec2(k,5.)))*smoothstep(0.,.12,life)*smoothstep(1.,.72,life)*(1.-stage_.more[1].y)*(1.-stage_.wave.z);
    if (size<=0.) { none(); return; }
    ink=vec4(mix(stage_.tone.rgb,vec3(1.),.35*hash(vec2(k,6.))),.35+.65*hash(vec2(k,7.)));
    float a=stage_.tone.w*(hash(vec2(k,8.))-.5)*1.6;
    vec4 view=stage_.view*vec4(p,1.);
    view.xy+=mat2(cos(a),sin(a),-sin(a),cos(a))*c*size;
    clip=gl_Position=ProjMat*view;
#endif
}
