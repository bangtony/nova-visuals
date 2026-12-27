#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform Projection { mat4 ProjMat; };
#include <nova_visuals:shatter.glsl>
layout(std140) uniform Boxes { vec4 bounds[1000]; };
layout(location=0) out vec4 frozen;
layout(location=1) out vec3 eyeRay;
layout(location=2) out float pull;
layout(location=3) out vec4 skin;
layout(location=4) out vec2 armorUV;
layout(location=5) flat out int equipment;
layout(location=6) out vec4 rest;  // a place on the model in pixels of the skin, how far from the chest

// Equipment textures use the 64 by 32 humanoid atlas. Left limbs mirror the right.
vec2 atlas(vec3 f,int face,int region,bool mirror) {
    if(mirror) {
        f.x=1.-f.x;
        if(face<2) face=1-face;
    }
    vec2 base=region==1?vec2(0.):region==2?vec2(16.):region==3?vec2(40.,16.):vec2(0.,16.);
    float w=region<=2?8.:4.,h=region==1?8.:12.,d=region==1?8.:4.;
    vec2 st,offset,size;
    if(face<2) {
        offset=vec2(face==0?0.:d+w,d);
        size=vec2(d,h);
        st=vec2(face==0?1.-f.z:f.z,f.y);
    } else if(face<4) {
        offset=vec2(face==2?d:w+d,0.);
        size=vec2(w,d);
        st=vec2(f.x,1.-f.z);
    } else {
        offset=vec2(face==4?d:w+2.*d,d);
        size=vec2(w,h);
        st=vec2(face==4?f.x:1.-f.x,f.y);
    }
    return (base+offset+mix(vec2(.015),size-.015,st))/vec2(64.,32.);
}
mat2 rotateBy(float a) { return mat2(cos(a),sin(a),-sin(a),cos(a)); }
void main() {
    // All faces share the same 16 subdivisions along each edge, including the corners.
    int id=gl_VertexIndex;
    int cell=id/6,face=cell/256%6,box=cell/(256*6),v=id%6;
    vec2 uv=(vec2(cell%16,cell/16%16)+vec2(v==1 || v>=4,v==2 || v==3 || v==5))/16.;
    vec3 f=vec3(uv,float(face%2));
    if(face<2) f=f.zxy;
    else if(face<4) f=f.yzx;
    int layer=0;
    if(Screen.w>.5) { layer=box%3; box/=3; }
    vec4 lo=bounds[2*box],hi=bounds[2*box+1];
    int region=int(hi.w);
    equipment=0;
    armorUV=vec2(0.);
    if(layer==1) equipment=region==1?1:region==2 || region==3?2:region==4?4:0;
    if(layer==2 && (region==2 || region==4)) equipment=3;
    if(layer!=0 && (equipment==0 || (int(Screen.w)&(1<<(equipment-1)))==0)) {
        gl_Position=vec4(0.,0.,0.,1.);
        return;
    }
    int part=int(lo.w);
    float grow=Grow[part/4][part%4];
    if(grow<0.) grow=-grow;
    if(grow>2.) grow-=2.;
    // Burst.y: 1 for the skin of a player, 2 for the texture of a mob, 0 when there is nothing but the picture.
    if(Core.w>=6.) grow=layer==1?1.:layer==2?.5:Burst.y>.5 && Burst.y<1.5?.23:0.;
    vec4 p=vec4(mix(lo.xyz,hi.xyz,f)+(2.*f-1.)*grow/16.,1.);
    vec3 at=vec3(dot(Parts[3*part],p),dot(Parts[3*part+1],p),dot(Parts[3*part+2],p));
    // The picture is read a little inside of the outline, or the world behind the body would frame it.
    vec4 inner=vec4(mix(lo.xyz,hi.xyz,f)-(2.*f-1.)*min(vec3(.45/16.),.4*(hi.xyz-lo.xyz)),1.);
    frozen=Memory*vec4(dot(Parts[3*part],inner),dot(Parts[3*part+1],inner),dot(Parts[3*part+2],inner),1.);
    mat3 view=mat3(ModelViewMat);
    vec3 center=view*(Offset.xyz+Middle.xyz);
    vec3 delta=view*(at-Middle.xyz);
    rest=vec4(16.*p.xyz+32.*float(part),length(at-Middle.xyz));
    // A continuous radial field: the chest falls in first and the extremities trail it.
    float age=Offset.w/Burst.w;
    skin=vec4(0.);
    if(Core.w>=6.) {
        vec3 n=riftNormal(),right=riftRight();
        vec3 up=vec3(0.,1.,0.);
        mat3 basis=mat3(right,up,n);
        vec3 origin=transpose(basis)*(at-Middle.xyz);
        mat3 partRotation=transpose(mat3(Parts[3*part].xyz,Parts[3*part+1].xyz,Parts[3*part+2].xyz));
        vec3 axis=face<2?vec3(1,0,0):face<4?vec3(0,1,0):vec3(0,0,1);
        vec3 originalNormal=normalize(partRotation*axis)*(face%2==0?-1.:1.);
        vec3 eye=View.w>.5?View.xyz:normalize(-at-Offset.xyz);
        if(box<16 && Burst.y>.5) {
            int index=800+12*box+2*face;
            vec4 row0=bounds[index],row1=bounds[index+1];
            skin.xy=mix(mix(row0.xy,row0.zw,uv.x),mix(row1.xy,row1.zw,uv.x),uv.y);
            // The photographed shoulder includes armour and held items. Sample the
            // actual sleeve below it, where the expanded box can project past the wrist.
            skin.z=hi.w==3.?1.+smoothstep(.24,.39,f.y):1.;
        }
        skin.w=dot(originalNormal,eye);
        if(equipment!=0) armorUV=atlas(f,face,region,region>=3 && skin.x>.245 && (region==4 || skin.y>.625));
        // Keep the pivot of each limb attached while the chest is pulled backwards.
        vec3 joint=vec3(Parts[3*part].w,Parts[3*part+1].w,Parts[3*part+2].w);
        vec3 pivot=transpose(basis)*(joint-Middle.xyz);
        float side=pivot.x<0.?-1.:1.;
        if(Core.w==7.) {
            // Fold the lower half of each leg at the knee, keeping the ankle on the ground.
            vec3 front=vec3(Lamps[0].x,0.,Lamps[0].z);
            front=dot(front,front)>.001?normalize(front):n;
            mat3 facing=mat3(cross(up,front),up,front);
            float drop=smoothstep(.04,.275,age*age*3.45);
            float gaze=smoothstep(.16,.31,age)*(1.-smoothstep(.505,.60,age));
            // The blow only bends the back. The body burns on its knees.
            float tip=.15*smoothstep(.505,.56,age);
            const float thighAngle=-.83;
            float lean=mix(.15-.10*gaze,1.47,tip);
            const float kneeHeight=.155;
            // Rotate about the knees.
            vec2 knee=rotateBy(thighAngle)*vec2(-.375,0.);
            vec3 hip=vec3(0.,Middle.w-Middle.y+kneeHeight-knee.x,.12-knee.y);
            vec3 rel=transpose(facing)*(at-Middle.xyz);
            vec3 pose=rel+vec3(0.,.46,0.);
            if(region==4) {
                vec2 thigh=rotateBy(thighAngle)*vec2(-p.y,-p.z);
                vec2 shin=knee+rotateBy(1.57)*vec2(.375-p.y,-p.z);
                float s=dot(joint-Middle.xyz,facing[0])<0.?-1.:1.;
                float spread=.095*smoothstep(.0,.375,p.y)*(1.-.75*tip);
                pose=vec3(rel.x+s*spread,mix(thigh,shin,smoothstep(.32,.43,p.y)));
            } else {
                if(region==1 || region==3) {
                    vec3 pivotLocal=transpose(facing)*(joint-Middle.xyz)+vec3(0.,.46,0.);
                    vec3 limb=pose-pivotLocal;
                    float s=pivotLocal.x<0.?-1.:1.;
                    // Remove the victim's captured head yaw and pitch before aiming at the killer.
                    if(region==1) limb=vec3(p.x,-p.y,-p.z)*length(partRotation[1]);
                    float pitch=asin(clamp(View.y,-.72,.72));
                    float angle=region==1?mix(.10,-pitch-lean,gaze):mix(-.58-.18*s,.02,tip);
                    limb.yz=rotateBy(angle)*limb.yz;
                    if(region==3) limb.xy=rotateBy((.18+.23*tip)*s)*limb.xy;
                    pose=pivotLocal+limb;
                }
                pose.yz=rotateBy(lean)*pose.yz;
                if(region==1) pose.y+=.063*tip;
            }
            pose+=hip;
            // Turn around the vertical axis during the drop. Keep the whole fall on that heading.
            float yaw=atan(dot(n,facing[0]),dot(n,front));
            vec3 result=mix(rel,pose,drop);
            result.xz=rotateBy(-yaw*drop)*result.xz;
            result=facing*result;
            pull=0.;
            eyeRay=center+view*result;
            gl_Position=ProjMat*vec4(eyeRay,1.);
            return;
        }
        float wind=smoothstep(.105,.265,age);
        float snap=smoothstep(.25,.55,age);
        float release=smoothstep(.48,.685,age);
        float swing=(wind*.28+snap*.72)*(1.-release);
        float force=.74+.26*Burst.z;
        vec3 limb=origin-pivot;
        if(hi.w==3.) {
            limb.yz=rotateBy(-swing*(1.15+.23*side)*force)*limb.yz;
            limb.xy=rotateBy(side*swing*.89)*limb.xy;
        } else if(hi.w==4.) {
            limb.yz=rotateBy(-swing*(.46+.33*side)*force)*limb.yz;
            limb.xy=rotateBy(side*swing*.23)*limb.xy;
        } else if(hi.w==1.) {
            limb.yz=rotateBy(swing*.42)*limb.yz;
        }
        vec3 pos=pivot+limb;
        pull=smoothstep(.245,.69,age);
        pos.xz=rotateBy(-.17*wind+1.44*pull)*pos.xz;
        pos.yz=rotateBy(.12*wind-.89*pull)*pos.yz;
        pos.xy=rotateBy(-.52*snap+.22*release)*pos.xy;
        // Past the mouth, the entire figure recedes into the throat together.
        float sink=smoothstep(.43,.98,pull);
        pos*=1.-.43*pull-.52*sink;
        pos.z+=.13*wind*(1.-snap);
        pos.y+=.12*wind+.14*swing-.16*pull;
        pos.x-=.12*swing;
        eyeRay=center+view*(basis*pos+pull*(riftOffset()-.62*n));
        gl_Position=ProjMat*vec4(eyeRay,1.);
        return;
    }
    float distanceFromChest=length(delta);
    float start=.035+.31*min(1.25,distanceFromChest);
    pull=smoothstep(start,start+.40,age);
    float a=pull*(.85+.9*Burst.z)*(1.55+pull*.94);
    delta.xy=mat2(cos(a),sin(a),-sin(a),cos(a))*delta.xy;
    eyeRay=center+delta*(1.-pull);
    gl_Position=ProjMat*vec4(eyeRay,1.);
}
