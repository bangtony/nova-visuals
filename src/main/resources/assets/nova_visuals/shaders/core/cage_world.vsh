#version 330
#extension GL_ARB_separate_shader_objects : require
uniform sampler2D Skin;
layout(std140) uniform Projection { mat4 ProjMat; };
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;   // view * handFrame (origin = wrist end of rightArm, +Y up, +Z back-of-hand toward camera, units = skin px)
    mat4 TextureMat;     // view * headFrame (origin = eye center, +X viewer-right, +Y up, +Z toward camera, units = skin px)
    vec4 ColorModulator; // x=time, y=worldLight, z=pxScale, w=slim(1 or 0)
    vec3 ModelOffset;    // x=unfurl(0..1.1), y=how far the glasses are down (0..1), z=handVisible(0..1)
};
layout(location=0) out vec4 paint;
layout(location=1) out vec2 uv;
layout(location=2) flat out int kind;
layout(location=3) out float shine;

mat2 turn(float a) { return mat2(cos(a),sin(a),-sin(a),cos(a)); }

vec3 boxVert(int f,vec2 st,out vec3 n) {
    vec2 a=st*2.-1.;
    if(f==0) { n=vec3(0,0,1); return vec3(a.x,-a.y,1); }
    if(f==1) { n=vec3(-1,0,0); return vec3(-1,-a.y,a.x); }
    if(f==2) { n=vec3(1,0,0); return vec3(1,-a.y,-a.x); }
    if(f==3) { n=vec3(0,0,-1); return vec3(-a.x,-a.y,-1); }
    float s=f==4?1.:-1.;
    n=vec3(0,s,0);
    return vec3(a.x,s,a.y);
}

// Rotates a local point/normal around the X axis (negative angle curls UP-pointing finger away from camera into -Z).
vec3 rotX(vec3 v,float a) {
    float c=cos(a),s=sin(a);
    return vec3(v.x,c*v.y-s*v.z,s*v.y+c*v.z);
}
vec3 rotZ(vec3 v,float a) {
    float c=cos(a),s=sin(a);
    return vec3(c*v.x-s*v.y,s*v.x+c*v.y,v.z);
}

// Places a 2-segment finger rooted at knucklePos with curl in [0..1] (0 = straight up, 1 = tight fist).
void fingerSeg(vec3 v,vec3 nIn,int seg,vec3 knuckle,float width,float depth,float len1,float len2,
               float curl,float splayZ,out vec3 p,out vec3 n) {
    float a1=-1.52*curl;       // curls away from camera (-Z) toward palm
    float a2=-1.58*curl;       // bends further down into palm
    float len=seg==0?len1:len2;
    vec3 local=v*vec3(width*.5,len*.5,depth*.5);
    vec3 nl=nIn;
    if(seg==0) {
        local.y+=len*.5;
        local=rotX(local,a1);
        nl=rotX(nl,a1);
    } else {
        local.y+=len*.5;
        local=rotX(local,a1+a2);
        nl=rotX(nl,a1+a2);
        local+=rotX(vec3(0.,len1,0.),a1);
    }
    p=knuckle+rotZ(local,splayZ);
    n=rotZ(nl,splayZ);
}

void main() {
    int q=gl_VertexIndex/6,c=gl_VertexIndex%6;
    int part=q/6,f=q%6;
    vec2 st=vec2(c==1||c==2||c==4?1.:0.,c==2||c==4||c==5?1.:0.);
    float t=ColorModulator.x;
    float worldLight=ColorModulator.y;
    float slim=ColorModulator.w;
    float unfurl=ModelOffset.x;
    float glasses=ModelOffset.y;
    float glassesAlpha=smoothstep(.0,.45,glasses);
    float handVisible=ModelOffset.z;

    vec3 n;
    vec3 v=boxVert(f,st,n);
    vec3 p;
    mat4 mat;
    uv=st;
    kind=0;
    shine=0.;
    paint=vec4(1.);

    if(part<8) {
        // Sunglasses in headFrame (origin = eyes center, +Z toward camera).
        if(glassesAlpha<=.004) { gl_Position=vec4(2.,2.,0.,1.); return; }
        mat=TextureMat;
        vec3 frame=vec3(.11,.12,.16);
        vec3 size,center;
        if(part==0) {
            // Viewer-left lens glass
            size=vec3(1.52,.94,.10); center=vec3(-2.12,-.26,5.14);
            kind=2; paint=vec4(.035,.045,.075,glassesAlpha);
            shine=1.;
            uv=vec2(st.x,st.y);
        } else if(part==1) {
            // Viewer-right lens glass
            size=vec3(1.52,.94,.10); center=vec3(2.12,-.26,5.14);
            kind=2; paint=vec4(.035,.045,.075,glassesAlpha);
            shine=1.;
            uv=vec2(st.x+1.1,st.y);
        } else if(part==2) {
            // Viewer-left lens rim
            size=vec3(1.74,1.16,.14); center=vec3(-2.12,-.26,5.02);
            paint=vec4(frame,glassesAlpha);
        } else if(part==3) {
            // Viewer-right lens rim
            size=vec3(1.74,1.16,.14); center=vec3(2.12,-.26,5.02);
            paint=vec4(frame,glassesAlpha);
        } else if(part==4) {
            // Top brow bar
            size=vec3(4.32,.20,.16); center=vec3(0.,.96,5.10);
            paint=vec4(frame*1.25,glassesAlpha);
        } else if(part==5) {
            // Nose bridge
            size=vec3(.56,.18,.16); center=vec3(0.,.30,5.08);
            paint=vec4(frame*1.2,glassesAlpha);
        } else if(part==6) {
            // Viewer-left temple arm
            size=vec3(.14,.20,2.55); center=vec3(-4.22,.56,2.55);
            paint=vec4(frame,glassesAlpha);
        } else {
            // Viewer-right temple arm
            size=vec3(.14,.20,2.55); center=vec3(4.22,.56,2.55);
            paint=vec4(frame,glassesAlpha);
        }
        p=center+v*size;
        // They come down from above, turning, and land on the nose.
        float up=1.-glasses,lean=.55*up;
        p.y+=6.5*up;
        p.xy=mat2(cos(lean),sin(lean),-sin(lean),cos(lean))*p.xy;
    } else {
        // Articulated 3D right hand in handFrame (origin = wrist end of rightArm).
        if(handVisible<=.5) { gl_Position=vec4(2.,2.,0.,1.); return; }
        mat=ModelViewMat;
        float w=4.-slim;
        float fw=w*.235;
        float fd=.92;
        kind=1;
        // Sample right-arm bottom face (pure hand/skin/glove color on vanilla + custom skins).
        uv=(vec2(48.-slim,16.)+vec2(st.x*max(2.,w-.4),st.y*3.4)+.2)/64.;
        int hp=part-8;
        if(hp==0) {
            // Palm / knuckles extending up cleanly from the wrist end of rightArm.
            vec3 size=vec3(w*.47,1.45,1.18);
            vec3 center=vec3(0.,.75,-.02);
            p=center+v*size;
        } else if(hp<=8) {
            // 4 fingers x 2 segments (0=pinky, 1=ring, 2=middle, 3=index).
            // Right hand viewed from the back: pinky at -X (viewer left), thumb/index at +X (viewer right).
            int fi=(hp-1)/2;
            int seg=(hp-1)%2;
            float fx=mix(-w*.37,w*.37,float(fi)/3.);
            float curl=fi==2?clamp(1.-unfurl,-.12,1.):1.;
            float len1=fi==2?1.85:fi==0?1.15:1.45;
            float len2=fi==2?1.60:fi==0?.95:1.25;
            float splay=(fi==2?0.:(float(fi)-1.5)*-.03);
            fingerSeg(v,n,seg,vec3(fx,2.10,.62),fw,fd,len1,len2,curl,splay,p,n);
            if(fi!=2) paint.rgb*=.92; // subtle depth separation on curled fingers
        } else {
            // Thumb (inner +X edge, folded across front palm facing player).
            int seg=hp-9;
            vec3 thumbBase=vec3(w*.47,.95,-.25);
            vec3 local=v*vec3(.44,seg==0?.72:.62,.46);
            local.y+=seg==0?.72:.62;
            vec3 nl=n;
            // Fold inward across -Z palm side.
            local=rotZ(local,seg==0?.95:1.35);
            nl=rotZ(nl,seg==0?.95:1.35);
            local=rotX(local,-.45);
            nl=rotX(nl,-.45);
            if(seg==1) local+=rotX(rotZ(vec3(0.,1.30,0.),.95),-.45);
            p=thumbBase+local;
            n=nl;
            paint.rgb*=.94;
        }
        // The back of a right hand has its thumb on the left.
        p.x=-p.x;
        n.x=-n.x;
    }

    vec4 vPos=mat*vec4(p,1.);
    vec3 nView=normalize(mat3(mat)*n);
    float diff=max(0.,dot(nView,normalize(vec3(-.30,.75,.60))));
    if(kind!=2) paint.rgb*=worldLight*(.60+.40*diff);
    else shine=t;
    gl_Position=ProjMat*vPos;
}
