#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform Projection { mat4 ProjMat; };
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;     // 0: skin color, style. 1: scale, opacity, glow, lift. 2: color of the glow, 1 while it is drawn
    vec4 ColorModulator; // fur color, time
    vec3 ModelOffset;
};
invariant gl_Position;
layout(location=0) out vec2 texel;
layout(location=1) flat out float part;
layout(location=2) flat out vec4 fur;
layout(location=3) flat out vec3 skin;
const float TAU=6.28318530718;
const float PIXEL=.0215;  // one pixel of the model in blocks
const int QUADS=21;       // head, body, two ears, two wings of two joints, tail, two eyes
const vec3 HEAD=vec3(4.17,2.94,3.55);
const float HEAD_Z=.46;
#include <nova_visuals:flight.glsl>
mat3 pitch(float a) { float c=cos(a),s=sin(a); return mat3(1.,0.,0.,0.,c,s,0.,-s,c); }
mat3 yaw(float a) { float c=cos(a),s=sin(a); return mat3(c,0.,-s,0.,1.,0.,s,0.,c); }
mat3 roll(float a) { float c=cos(a),s=sin(a); return mat3(c,s,0.,-s,c,0.,0.,0.,1.); }
vec3 corner(int face,vec2 st) {
    return face<2?vec3(st,float(face)):face<4?vec3(float(face-2),st):vec3(st.x,float(face-4),st.y);
}
void main() {
    int q=gl_VertexIndex/4,c=gl_VertexIndex%4;
    vec2 st=vec2(c==1||c==2?1.:0.,c>=2?1.:0.);
    bool halo=TextureMat[2].w>.5;
    float t=ColorModulator.w,scale=TextureMat[1].x;
    float i=float(halo?q:q/QUADS);
    int k=q%QUADS;
    vec3 origin=(ModelOffset+vec3(0.,TextureMat[1].w,0.))/scale;
    mat3 view=mat3(ModelViewMat);
    Flight f=flight(i,t);
    vec3 p=place(f,f.time);
    // The default is solid. Less than that lets the world shine through.
    fur=vec4(ColorModulator.rgb,min(1.,TextureMat[1].y/.9));
    skin=halo?TextureMat[2].rgb*f.size:TextureMat[0].rgb;
    texel=vec2(0.);
    part=0.;
    vec3 pos;
    if(halo) {
        texel=st*2.-1.;
        part=5.;
        pos=view*(origin+p)+vec3(texel*.42*f.size,0.);
    } else {
        vec3 way=place(f,f.time+.02)-place(f,f.time-.02);
        vec3 front=normalize(vec3(way.x,way.y*.45,way.z));
        vec3 right=normalize(cross(vec3(0.,1.,0.),front)),up=cross(front,right);
        // It leans into the turn.
        up=normalize(up-right*dot(normalize(vec3(p.x,0.,p.z)),right)*.32);
        right=normalize(cross(up,front));

        // The outer joint follows the inner one a little later.
        float beat=26.*t+.9*seed(i+31.).y;
        float inner=.13+.87*cos(beat),outer=inner-.05+.80*cos(beat-1.3);
        mat3 body=pitch(.88+.05*cos(beat)),head=pitch(.20);
        vec3 v;
        if(k<6) {
            vec3 w=corner(k,st);
            v=(w-vec3(.5,0.,.5))*HEAD;
            // The head gets narrower towards the ears.
            v.xz*=mix(vec2(1.),vec2(.46,.74),w.y);
            v.z+=HEAD_Z;
            v=head*v;
        } else if(k<12) {
            v=body*((corner(k-6,st)-vec3(.5,1.,.5))*vec3(3.,5.,2.4));
        } else if(k<14) {
            float s=k==12?1.:-1.;
            mat3 ear=head*yaw(s*.16)*roll(-s*.56);
            texel=st*vec2(3.,5.);
            part=2.;
            v=head*vec3(0.,HEAD.y-.78,.7)+ear*vec3(s*texel.x,4.2-texel.y,0.);
        } else if(k<18) {
            float s=k%2==0?1.:-1.;
            bool tip=k>=16;
            float along=(tip?6.:4.)*st.x;
            vec3 arm=yaw(-s*inner)*vec3(s*(tip?4.:along),0.,0.);
            if(tip) arm+=yaw(-s*outer)*vec3(s*along,0.,0.);
            texel=vec2((tip?6.:10.)-along,9.*st.y);
            part=1.;
            v=body*(vec3(s*1.5,3.1-texel.y,.4)+arm);
        } else if(k==18) {
            texel=st*vec2(3.,2.);
            part=3.;
            v=body*vec3(texel.x-1.5,-5.-texel.y,0.);
        } else {
            float s=k==19?1.:-1.;
            vec2 e=c==0?vec2(1.30,1.62):c==1?vec2(.68,1.22):c==2?vec2(.68,.74):vec2(1.12,.96);
            part=4.;
            v=head*vec3(s*e.x,e.y,HEAD_Z+.06+.5*HEAD.z*(1.-.26*e.y/HEAD.y));
        }
        v.y+=.6*sin(beat);
        pos=view*(origin+p+mat3(right,up,front)*v*PIXEL*f.size);
    }
    pos*=scale;
    fur.a*=smoothstep(.15,.8,-pos.z);
    gl_Position=ProjMat*vec4(pos,1.);
}
