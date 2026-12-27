#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform Projection { mat4 ProjMat; };
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};
layout(location=0) out vec2 uv;
layout(location=1) out float light;
layout(location=2) out float localY;
layout(location=3) out vec3 spot;  // on the turned body, for the scan of the Target ESP

// Six cuboids for the base skin, then the hat, jacket, sleeves and trousers.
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
        float w=4.-ColorModulator.x;
        size=vec3(w,12,4); center=vec3(side*(4.+w*.5),18,0);
        base=part==2?vec2(40,outer?32:16):vec2(outer?48:32,48);
    } else {
        size=vec3(4,12,4); center=vec3(side*2.,6,0);
        base=part==4?vec2(0,outer?32:16):vec2(outer?0:16,48);
    }
    float w=size.x,h=size.y,d=size.z;
    vec2 xy=st*2.-1.;
    vec3 p;
    vec2 atlas,sizeUV;
    if(face==0) {
        p=vec3(xy.x,-xy.y,1); atlas=vec2(d,d); sizeUV=vec2(w,h); light=1.;
    } else if(face==1) {
        p=vec3(-1,-xy.y,xy.x); atlas=vec2(0,d); sizeUV=vec2(d,h); light=.73;
    } else if(face==2) {
        p=vec3(1,-xy.y,-xy.x); atlas=vec2(w+d,d); sizeUV=vec2(d,h); light=.8;
    } else if(face==3) {
        p=vec3(-xy.x,-xy.y,-1); atlas=vec2(w+2.*d,d); sizeUV=vec2(w,h); light=.72;
    } else {
        p=vec3(xy.x,face==4?1.:-1.,xy.y);
        atlas=vec2(face==4?d:w+d,0); sizeUV=vec2(w,d); light=face==4?1.12:.58;
    }
    uv=(base+atlas+mix(vec2(.015),sizeUV-.015,st))/64.;
    p*=size*.5+(outer?(part==0?.5:.25):0.);
    if(part==2||part==3) {
        float angle=side*(.085+.028*sin(ColorModulator.y*2.4));
        p.y-=5.;
        p.xy=mat2(cos(angle),sin(angle),-sin(angle),cos(angle))*p.xy;
        p.y+=5.;
    }
    localY=(p.y+center.y)/32.;
    spot=mat3(ModelViewMat)*((p+center)/16.);
    gl_Position=ProjMat*vec4(mat3(ModelViewMat)*(ModelOffset+(p+center)/16.),1.);
}
