#version 330
#extension GL_ARB_separate_shader_objects : require
// One part of somebody whose arms and legs bend, see HubDance. The skin is the same as in studio_avatar.vsh.
layout(std140) uniform Projection { mat4 ProjMat; };
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;      // [0] the part, how slanted its joint is along x and z, its length, [1] what gives the height above the ground, [2].y slim arms, [3].z the lake
    vec4 ColorModulator;
    vec3 ModelOffset;
};
layout(location=0) out vec2 uv;
layout(location=1) flat out vec3 normal;
layout(location=2) out vec2 place;
layout(location=3) out vec3 seen;

void main() {
    int q=gl_VertexIndex/4,c=gl_VertexIndex%4,face=q%6,part=int(TextureMat[0].x+.5);
    bool outer=q>=6,limb=part>1,between=part>9,lower=limb&&!between&&part%2==1;
    int one=between?part-10:limb?(part-2)/2:0; // the arms, then the legs
    bool arm=limb&&one<2;
    vec2 st=vec2(c==1||c==2?1.:0.,c>=2?1.:0.);
    float w=part<2?8.:arm?4.-TextureMat[2].y:4.,h=part==0?8.:part==1?12.:TextureMat[0].w,d=part==0?8.:4.;
    float high=part==0?8.:part==1?12.:arm&&!lower&&!between?2.:0.,low=high-h;
    vec2 base;
    if (part==0) base=vec2(outer?32:0,0);
    else if (part==1) base=vec2(16,outer?32:16);
    else if (one==0) base=vec2(40,outer?32:16);
    else if (one==1) base=vec2(outer?48:32,48);
    else if (one==2) base=vec2(0,outer?32:16);
    else base=vec2(outer?0:16,48);
    // Between the pieces there is nothing to see.
    if (limb && (between?face>3:face==(lower?4:5))) { gl_Position=vec4(0.,0.,-2.,1.); uv=vec2(0.); normal=vec3(0.,0.,1.); place=vec2(0.); seen=vec3(0.); return; }
    vec2 xy=st*2.-1.;
    vec3 p,n;
    vec2 atlas,size;
    if (face==0) { p=vec3(xy.x,-xy.y,1); atlas=vec2(d,d); size=vec2(w,h); n=vec3(0,0,1); }
    else if (face==1) { p=vec3(-1,-xy.y,xy.x); atlas=vec2(0,d); size=vec2(d,h); n=vec3(-1,0,0); }
    else if (face==2) { p=vec3(1,-xy.y,-xy.x); atlas=vec2(w+d,d); size=vec2(d,h); n=vec3(1,0,0); }
    else if (face==3) { p=vec3(-xy.x,-xy.y,-1); atlas=vec2(w+2.*d,d); size=vec2(w,h); n=vec3(0,0,-1); }
    else { p=vec3(xy.x,face==4?1.:-1.,xy.y); n=vec3(0,face==4?1.:-1.,0); atlas=vec2(face==4?d:w+d,0); size=vec2(w,d); }
    float more=outer?(part==0?.5:.25):0.;
    bool up=p.y>0.;
    p.xz*=vec2(w,d)*.5+more;
    float slant=dot(p.xz,TextureMat[0].yz);
    if (up) p.y=high+(lower||between?slant:more);
    else p.y=low+(between?-slant:limb&&!lower?slant:-more);
    vec2 at=mix(vec2(.015),size-.015,st);
    // The pixels of the skin stay square on a slanted end. The piece between has the ones at the joint.
    if (limb && face<4) at.y=between?5.5+st.y:clamp(lower?12.-(p.y-low):high-p.y,.015,11.985);
    uv=(base+atlas+at)/64.;
    p/=16.;
    normal=mat3(ModelViewMat)*n;
    place=vec2(dot(TextureMat[1],vec4(p,1.)),1.);
    seen=mat3(ModelViewMat)*(ModelOffset+p);
    gl_Position=ProjMat*vec4(seen,1.);
#ifdef MIRRORED
    gl_Position=ProjMat*vec4(seen.x,TextureMat[3].z-seen.y,seen.z,1.);
#endif
}
