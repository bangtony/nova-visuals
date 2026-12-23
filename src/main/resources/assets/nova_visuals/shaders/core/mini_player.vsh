#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform Projection { mat4 ProjMat; };
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;      // [0] swing of the arms and legs, turn and tilt of the head, [1] slim arms, size of the shell, its parts, height of the picture,
                          // [2] turn of the whole body, how high both arms are held in front of it
    vec4 ColorModulator;  // the light on it
    vec3 ModelOffset;
};
layout(location=0) out vec2 uv;
layout(location=1) flat out vec3 normal;
layout(location=2) out float height;

vec3 swing(vec3 p,float a) {
    float c=cos(a),s=sin(a);
    return vec3(p.x,c*p.y+s*p.z,c*p.z-s*p.y);
}
vec3 yawed(vec3 p,float a) {
    float c=cos(a),s=sin(a);
    return vec3(c*p.x+s*p.z,p.y,c*p.z-s*p.x);
}

// Six cuboids for the skin and six for its second layer, as in studio_avatar.vsh. A shell around them is a piece of armor.
void main() {
    int q=gl_VertexIndex/4,c=gl_VertexIndex%4;
    int part=(q/6)%6,face=q%6;
    bool outer=q>=36,armor=TextureMat[1].y>0.0;
    vec2 st=vec2(c==1||c==2?1.0:0.0,c>=2?1.0:0.0);
    if(armor && (outer || (int(TextureMat[1].z)>>part&1)==0)) {
        gl_Position=vec4(0.0,0.0,-1.0,1.0);
        uv=vec2(0.0); normal=vec3(0.0,1.0,0.0); height=0.0;
        return;
    }
    float side=part%2==0?-1.0:1.0;
    vec3 size,center;
    vec2 base;
    if(part==0) {
        size=vec3(8.0); center=vec3(0.0,28.0,0.0);
        base=vec2(outer?32.0:0.0,0.0);
    } else if(part==1) {
        size=vec3(8.0,12.0,4.0); center=vec3(0.0,18.0,0.0);
        base=vec2(16.0,outer?32.0:16.0);
    } else if(part<4) {
        float w=4.0-(armor?0.0:TextureMat[1].x);
        size=vec3(w,12.0,4.0); center=vec3(side*(4.0+w*0.5),18.0,0.0);
        base=part==2 || armor?vec2(40.0,outer?32.0:16.0):vec2(outer?48.0:32.0,48.0);
    } else {
        size=vec3(4.0,12.0,4.0); center=vec3(side*2.0,6.0,0.0);
        base=part==4 || armor?vec2(0.0,outer?32.0:16.0):vec2(outer?0.0:16.0,48.0);
    }
    float w=size.x,h=size.y,d=size.z;
    vec2 xy=st*2.0-1.0;
    vec3 p,n;
    vec2 atlas,sizeUV;
    if(face==0) {
        p=vec3(xy.x,-xy.y,1.0); atlas=vec2(d,d); sizeUV=vec2(w,h); n=vec3(0.0,0.0,1.0);
    } else if(face==1) {
        p=vec3(-1.0,-xy.y,xy.x); atlas=vec2(0.0,d); sizeUV=vec2(d,h); n=vec3(-1.0,0.0,0.0);
    } else if(face==2) {
        p=vec3(1.0,-xy.y,-xy.x); atlas=vec2(w+d,d); sizeUV=vec2(d,h); n=vec3(1.0,0.0,0.0);
    } else if(face==3) {
        p=vec3(-xy.x,-xy.y,-1.0); atlas=vec2(w+2.0*d,d); sizeUV=vec2(w,h); n=vec3(0.0,0.0,-1.0);
    } else {
        p=vec3(xy.x,face==4?1.0:-1.0,xy.y); n=vec3(0.0,face==4?1.0:-1.0,0.0);
        atlas=vec2(face==4?d:w+d,0.0); sizeUV=vec2(w,d);
    }
    // The left limb of an armor is the right one in a mirror.
    if(armor && (part==3 || part==5)) { p.x=-p.x; n.x=-n.x; }
    uv=(base+atlas+mix(vec2(0.015),sizeUV-0.015,st))/vec2(64.0,TextureMat[1].w);
    p*=size*0.5+(outer?(part==0?0.5:0.25):TextureMat[1].y);
    if(part==0) {
        p.y+=4.0;
        p=swing(p,-TextureMat[0].w); n=swing(n,-TextureMat[0].w);
        p=yawed(p,TextureMat[0].z); n=yawed(n,TextureMat[0].z);
        p.y-=4.0;
    } else if(part>1) {
        bool arm=part<4;
        float a=(part==2 || part==5?1.0:-1.0)*(arm?TextureMat[0].x:TextureMat[0].y),top=arm?4.0:6.0;
        p.y-=top;
        if(arm && TextureMat[2].y!=0.0) {
            // Both hands at a bow.
            float inward=part==2?0.12:-0.52;
            p=yawed(swing(p,TextureMat[2].y),inward); n=yawed(swing(n,TextureMat[2].y),inward);
        } else {
            p=swing(p,a); n=swing(n,a);
        }
        p.y+=top;
    }
    p=(p+center)*0.9375/16.0;
    height=p.y;
    p=yawed(p,TextureMat[2].x);
    normal=yawed(n,TextureMat[2].x);
    gl_Position=ProjMat*vec4(mat3(ModelViewMat)*(ModelOffset+p),1.0);
}
