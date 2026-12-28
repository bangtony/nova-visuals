#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform Projection { mat4 ProjMat; };
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;      // [0] arms, forwards and outwards, [1] legs, turn and tilt of the head,
                          // [2] lean, slim arms, height above the ground, [3] light of the aura
    vec4 ColorModulator;  // the accent, and 1 in the light theme
    vec3 ModelOffset;
};
layout(location=0) out vec2 uv;
layout(location=1) flat out vec3 normal;
layout(location=2) out vec2 place; // height above the ground in blocks, light from the limb itself
layout(location=3) out vec3 seen;  // from the camera

// Forwards is towards positive z. The point hangs below its joint.
vec3 swing(vec3 p,float a) {
    float c=cos(a),s=sin(a);
    return vec3(p.x,c*p.y+s*p.z,c*p.z-s*p.y);
}
vec3 spread(vec3 p,float a) {
    float c=cos(a),s=sin(a);
    return vec3(c*p.x-s*p.y,s*p.x+c*p.y,p.z);
}
vec3 yawed(vec3 p,float a) {
    float c=cos(a),s=sin(a);
    return vec3(c*p.x+s*p.z,p.y,c*p.z-s*p.x);
}

// Six cuboids for the base skin, then the hat, jacket, sleeves and trousers. The same layout as preview_avatar.vsh.
void main() {
    int q=gl_VertexIndex/4,c=gl_VertexIndex%4;
    int part=(q/6)%6, face=q%6;
    bool outer=q>=36;
    vec2 st=vec2(c==1||c==2?1.:0.,c>=2?1.:0.);
    float side=part%2==0?-1.:1.;
    vec3 size,center;
    vec2 base;
    if(part==0) {
        size=vec3(8); center=vec3(0,28,0);
        base=vec2(outer?32:0,0);
    } else if(part==1) {
        size=vec3(8,12,4); center=vec3(0,18,0);
        base=vec2(16,outer?32:16);
    } else if(part<4) {
        float w=4.-TextureMat[2].y;
        size=vec3(w,12,4); center=vec3(side*(4.+w*.5),18,0);
        base=part==2?vec2(40,outer?32:16):vec2(outer?48:32,48);
    } else {
        size=vec3(4,12,4); center=vec3(side*2.,6,0);
        base=part==4?vec2(0,outer?32:16):vec2(outer?0:16,48);
    }
    float w=size.x,h=size.y,d=size.z;
    vec2 xy=st*2.-1.;
    vec3 p,n;
    vec2 atlas,sizeUV;
    if(face==0) {
        p=vec3(xy.x,-xy.y,1); atlas=vec2(d,d); sizeUV=vec2(w,h); n=vec3(0,0,1);
    } else if(face==1) {
        p=vec3(-1,-xy.y,xy.x); atlas=vec2(0,d); sizeUV=vec2(d,h); n=vec3(-1,0,0);
    } else if(face==2) {
        p=vec3(1,-xy.y,-xy.x); atlas=vec2(w+d,d); sizeUV=vec2(d,h); n=vec3(1,0,0);
    } else if(face==3) {
        p=vec3(-xy.x,-xy.y,-1); atlas=vec2(w+2.*d,d); sizeUV=vec2(w,h); n=vec3(0,0,-1);
    } else {
        p=vec3(xy.x,face==4?1.:-1.,xy.y); n=vec3(0,face==4?1.:-1.,0);
        atlas=vec2(face==4?d:w+d,0); sizeUV=vec2(w,d);
    }
    uv=(base+atlas+mix(vec2(.015),sizeUV-.015,st))/64.;
    p*=size*.5+(outer?(part==0?.5:.25):0.);
    float own=1.;
    if(part==0) {
        // The head turns on the neck.
        p.y+=4.;
        p=swing(p,-TextureMat[1].w); n=swing(n,-TextureMat[1].w);
        p=yawed(p,TextureMat[1].z); n=yawed(n,TextureMat[1].z);
        p.y-=4.;
    } else if(part==2||part==3) {
        vec2 a=part==2?TextureMat[0].xy:TextureMat[0].zw;
        // Darker under the arm.
        own=face==(part==2?2:1)?.80:1.;
        p.y-=4.;
#ifdef TURNED
        // Both turns in one number, see EmoteStage.
        float other=floor((TextureMat[2].w+2048.)/4096.),turn=(part==2?TextureMat[2].w-4096.*other:other)*3.14159265/2047.;
        p=spread(yawed(swing(p,a.x),turn),side*a.y); n=spread(yawed(swing(n,a.x),turn),side*a.y);
#else
        p=spread(swing(p,a.x),side*a.y); n=spread(swing(n,a.x),side*a.y);
#endif
        p.y+=4.;
    } else if(part>3) {
        float a=part==4?TextureMat[1].x:TextureMat[1].y;
        own=face==(part==4?2:1)?.76:1.;
        p.y-=6.;
        p=swing(p,a); n=swing(n,a);
        p.y+=6.;
    }
    p+=center;
    if(part<4) {
        p.y-=12.;
        p=swing(p,-TextureMat[2].x); n=swing(n,-TextureMat[2].x);
        p.y+=12.;
    }
    p/=16.;
    normal=mat3(ModelViewMat)*n;
    place=vec2(p.y+TextureMat[2].z,own);
    seen=mat3(ModelViewMat)*(ModelOffset+p);
    gl_Position=ProjMat*vec4(seen,1.);
#ifdef MIRRORED
    // In the lake it stands upside down.
    gl_Position=ProjMat*vec4(seen.x,TextureMat[3].z-seen.y,seen.z,1.);
#endif
}
