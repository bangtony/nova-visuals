#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};
layout(location=0) out vec4 paint;
layout(location=1) out vec2 uv;
layout(location=2) flat out int kind;
layout(location=3) out float heat;
layout(location=4) flat out vec2 sleeve;

mat2 turn(float a) { return mat2(cos(a),sin(a),-sin(a),cos(a)); }
float hash(float n) { return fract(sin(n*43.2+11.)*873.3); }
void main() {
    int q=gl_VertexIndex/6, c=gl_VertexIndex%6;
    vec2 st=vec2(c==1||c==2||c==4?1.:0.,c==2||c==4||c==5?1.:0.);
    vec2 xy=2.*st-1.;
    float t=ColorModulator.x;
    float lift=smoothstep(.5,1.22,t);
    float strike=smoothstep(2.07,2.24,t)-smoothstep(2.24,2.49,t);
    float drop=smoothstep(3.75,4.23,t);
    float retreat=smoothstep(3.25,3.8,t);
    float finish=smoothstep(4.08,4.68,t);
    float drawIn=smoothstep(2.45,3.13,t)-smoothstep(3.13,3.8,t);
    float fire=smoothstep(2.24,2.31,t)*(1.-smoothstep(3.77,3.96,t));
    float flicker=.94+.055*sin(t*49.)+.035*sin(t*83.);
    vec3 sway=vec3(.009*sin(t*4.),.01*cos(t*5.),0.);
    vec3 tip=vec3(.045,-.245,1.12)+sway+vec3(-.72,-1.34,-.16)*(1.-lift);
    tip.y+=.035*drawIn-.32*finish-.64*smoothstep(4.8,5.,t);
    vec3 axis=normalize(vec3(-.23-.5*(1.-lift),-.61+.37*finish,-.86));
    vec3 wick=vec3(.157,-.443,1.12)+sway+vec3(.86,-1.35,-.18)*(1.-smoothstep(1.75,2.25,t));
    wick.y-=1.55*drop;
    wick.x+=.025*strike;
    vec3 p,n;
    kind=0; heat=0.; sleeve=vec2(0); uv=st; paint=vec4(1);
    if(q<60) {
        int part=q/6, f=q%6;
        float side=f%2==0?1.:-1.;
        vec3 v=f<2?vec3(xy,side):f<4?vec3(side,xy.yx):vec3(xy.x,side,xy.y);
        n=f<2?vec3(0,0,side):f<4?vec3(side,0,0):vec3(0,side,0);
        if(part<2) {
            bool left=part==0;
            float w=4.-ColorModulator.z;
            float adjust=smoothstep(1.24,1.42,t)-smoothstep(1.42,1.7,t);
            vec3 grip=left?tip+axis*.27+vec3(-.148,.015,.02):wick+vec3(.128,-.256,-.064);
            if(left) {
                grip+=vec3(.02,.035,0.)*adjust;
                grip=mix(grip,wick+vec3(-.338,.016,.045),smoothstep(1.76,2.14,t));
                grip+=vec3(.053,-.122,-.04)*strike+vec3(-.85,-1.3,-.24)*retreat;
            }
            vec3 arm=normalize(vec3(left?-.88:.96,-.78,-.57));
            vec3 across=normalize(cross(arm,vec3(0,0,1)));
            vec3 up=cross(across,arm);
            mat3 basis=mat3(across,arm,up);
            float roll=left?.28-.5*strike+.75*retreat:-.25+.28*drop;
            v.xz=turn(roll)*(v.xz*vec2(w*.043,.172));
            n.xz=turn(roll)*n.xz;
            p=grip+basis*vec3(v.x,(v.y+1.)*.516,v.z);
            n=basis*n;
            vec2 base=left?vec2(32,48):vec2(40,16);
            vec2 offset=f<2?vec2(f==0?4.:8.+w,4.):f<4?vec2(f==2?4.+w:0.,4.):vec2(f==4?4.:4.+w,0.);
            uv=(base+offset+vec2(f>=2&&f<4?4.:w,f<4?12.:4.)*vec2(st.x,1.-st.y))/64.;
            sleeve=left?vec2(.25,0):vec2(0,.25);
            kind=1;
        } else {
            vec3 size,center;
            vec3 silver=vec3(.64,.69,.76);
            if(part==2) { size=vec3(.119,.155,.066); center=vec3(0,-.262,0); kind=f==1?8:7; }
            else if(part==3) { size=vec3(.079,.057,.049); center=vec3(0,-.052,0); kind=2; }
            else if(part==4) {
                size=vec3(.119,.065,.066);
                kind=7;
                float angle=2.28*smoothstep(1.98,2.235,t)*(1.-smoothstep(3.84,4.09,t));
                center=vec3(-.119,-.107,0);
                v*=size;
                v.xy=turn(angle)*(v.xy+size.xy);
                n.xy=turn(angle)*n.xy;
                size=vec3(1);
            } else if(part==5) { size=vec3(.022,.033,.074); center=vec3(-.119,-.107,0); silver*=.61; }
            else if(part==6) { size=vec3(.034,.036,.055); center=vec3(.065,-.012,0); silver*=.42; }
            else if(part==7) { size=vec3(.121,.007,.067); center=vec3(0,-.123,0); silver*=.35; }
            else if(part==8) { size=vec3(.015,.022,.015); center=vec3(-.022,.008,0); silver*=.22; }
            else { size=vec3(.12,.009,.067); center=vec3(0,-.405,0); }
            p=center+v*size;
            p.xz=turn(-.32)*p.xz; n.xz=turn(-.32)*n.xz;
            paint.rgb=silver*(kind>=7?1.25:.78+.36*sin(p.x*39.)+.45*smoothstep(.07,.1,p.x));
            p+=wick;
        }
    } else if(q<144) {
        int ring=(q-60)/12;
        float a=(float(q%12)+st.x)*.52359878;
        vec3 x=normalize(cross(axis,vec3(0,1,0)));
        n=x*cos(a)+cross(axis,x)*sin(a);
        float bounds[8]=float[8](0.,.016,.047,.29,.302,.364,.376,.86);
        float d=mix(bounds[ring],bounds[ring+1],st.y);
        p=tip+axis*d+n*(ring>=3&&ring<=5?.047:.043);
        paint.rgb=vec3(.43,.197,.09)*(.9+.09*sin(floor(d*110.)*17.+float(q%12)));
        if(ring==3||ring==5) paint.rgb=vec3(1.,.72,.24);
        if(ring==4) paint.rgb=vec3(.54,.054,.03);
        if(ring<2) {
            float burn=smoothstep(2.45,2.8,t);
            paint.rgb=mix(paint.rgb,ring==0?vec3(.61,.55,.49):vec3(.34,.08,.02),burn);
            heat=burn*(ring==0?.33:1.)*(.69+.71*drawIn)*flicker;
        }
    } else {
        uv=xy;
        if(q==144) {
            kind=3;
            float h=(.128+.25*drop)*flicker*fire;
            p=wick+vec3(.092*xy.x*fire-.02-.063*st.y,.015+1.12*h*(1.+xy.y),-.021);
        } else if(q<=146) {
            kind=4;
            p=(q==145?wick+vec3(-.02,.105,-.125):tip+vec3(0,0,-.07))+vec3(xy*(q==145?.31:.153),0);
            paint=vec4(1.,.42,.075,q==145?.32*fire*flicker:.23*smoothstep(2.5,2.8,t)*flicker);
        } else if(q>=179) {
            // Sparks from the flint.
            float id=float(q-179),r=hash(id*1.7),s=hash(id*2.9+5.),k=hash(id*4.3+9.);
            float age=(t-2.08-.10*r)/(.18+.20*s);
            if(age<=0. || age>=1.) {gl_Position=vec4(2.,2.,0.,1.);return;}
            kind=9;
            float a=mix(.25,2.35,k),far=(.24+.30*s)*age*(1.-.35*age);
            vec2 go=vec2(cos(a),sin(a)),now=normalize(go*(1.-.7*age)-vec2(0.,1.5*age));
            p=wick+vec3(.065+go.x*far,.02+go.y*far-.22*age*age,-.08);
            p.xy+=now*xy.x*.036+vec2(-now.y,now.x)*xy.y*.009;
            paint=vec4(1.,1.,1.,1.-age*age);
        } else {
            kind=5;
            float id=float(q-147);
            float age=fract((t-2.5)*.81+id/32.);
            if(t<2.5 || age>(t-2.5)*.81) {gl_Position=vec4(2.,2.,0.,1.);return;}
            heat=hash(id+3.);
            float radius=.044+.17*age;
            float wind=.083*sin(8.*age-2.*t)+.19*age+.05*(hash(id)-.5);
            p=tip+vec3(wind*smoothstep(0.,.3,age),.026+age*.91+.32*(finish-smoothstep(4.08,4.68,t-age/.81)),-.16);
            p.xy+=turn(id+t)*xy*radius;
            paint=vec4(.86,.875,.90,.32*(1.-age)*smoothstep(0.,.09,age)*(1.-smoothstep(4.65,5.,t)));
        }
        gl_Position=vec4(p.x*ColorModulator.y,p.y,.32,p.z);
        return;
    }
    paint.rgb*=.64+.36*max(0.,dot(n,normalize(vec3(-.3,.8,-.52))));
    vec3 delta=wick+vec3(-.05,.12,0)-p;
    heat+=fire*flicker*.047/(.038+dot(delta,delta))*(.48+.52*max(0.,dot(n,normalize(delta))));
    gl_Position=vec4(p.x*ColorModulator.y,p.y,.32,p.z);
}
