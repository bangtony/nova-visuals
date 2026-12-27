#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform Projection { mat4 ProjMat; };
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat; // view * cigarFrame (origin = outer burning tip, +Z toward mouth, units = skin px)
    mat4 TextureMat;   // view * lighterFrame (origin = wick base, +Y up, +X viewer-right, units = skin px)
    vec4 ColorModulator; // x=time, y=worldLight, z=pxScale, w=smokeFade
    vec3 ModelOffset;    // view-space world UP direction
};
layout(location=0) out vec4 paint;
layout(location=1) out vec2 uv;
layout(location=2) flat out int kind;
layout(location=3) out float heat;

mat2 turn(float a) { return mat2(cos(a),sin(a),-sin(a),cos(a)); }
float hash(float n) { return fract(sin(n*43.2+11.)*873.3); }
float cue(float a,float b) { return smoothstep(a,b,ColorModulator.x); }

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

void main() {
    int q=gl_VertexIndex/6,c=gl_VertexIndex%6;
    vec2 st=vec2(c==1||c==2||c==4?1.:0.,c==2||c==4||c==5?1.:0.);
    vec2 xy=2.*st-1.;
    float t=ColorModulator.x;
    float worldLight=ColorModulator.y;
    float px=ColorModulator.z;
    float smokeFade=ColorModulator.w;
    float drawIn=cue(2.55,3.)-cue(3.,3.55);
    float drop=cue(3.75,4.12);
    float fire=cue(2.24,2.31)*(1.-cue(3.86,4.08));
    float flare=.92+.05*sin(54.*t)+.03*sin(31.*t)+.22*drawIn;

    uv=st;
    kind=0;
    heat=0.;
    paint=vec4(1);

#ifdef FX
    vec3 tipView=ModelViewMat[3].xyz;
    vec3 wickView=TextureMat[3].xyz;
    vec3 upView=normalize(ModelOffset);
    vec3 rightView=normalize(cross(upView,vec3(0.,0.,1.)));
    uv=xy;
    vec3 vPos;
    if(q==0) {
        if(fire<=.002) { gl_Position=vec4(2.,2.,0.,1.); return; }
        kind=3;
        float h=(1.18+1.15*drop)*flare*fire*px;
        float sway=(.12*sin(t*35.)+.35*drop)*st.y*px;
        vPos=wickView+rightView*(.86*xy.x*fire*px+sway)+upView*(.05*px+1.12*h*(1.+xy.y));
        vPos.z+=.08*px;
    } else if(q<=3) {
        kind=4;
        if(q==1) {
            if(fire<=.002) { gl_Position=vec4(2.,2.,0.,1.); return; }
            vPos=wickView+upView*(.95*px)+vec3(xy*(3.8*px),0.);
            vPos.z+=.12*px;
            paint=vec4(1.,.42,.07,.32*fire*flare);
        } else if(q==2) {
            float ember=cue(2.48,2.80)*smokeFade;
            if(ember<=.002) { gl_Position=vec4(2.,2.,0.,1.); return; }
            vPos=tipView+vec3(xy*(1.75*px),0.);
            vPos.z+=.09*px;
            paint=vec4(1.,.36,.05,.24*ember*(.9+.1*sin(t*22.)));
        } else {
            if(fire<=.002) { gl_Position=vec4(2.,2.,0.,1.); return; }
            vPos=mix(wickView,tipView,.55)+upView*(1.15*px)+vec3(xy*(6.8*px),0.);
            vPos.z+=.14*px;
            paint=vec4(1.,.44,.12,.11*fire*flare);
        }
    } else {
        kind=5;
        float id=float(q-4);
        float age=fract((t-2.58)*.68+id/40.);
        if(q<44 && (t<2.58 || age>(t-2.58)*.68 || smokeFade<=.002)) { gl_Position=vec4(2.,2.,0.,1.); return; }
        float drift=(-.65*sin(age*9.-t*2.)-age*2.8+.55*(hash(id)-.5))*smoothstep(0.,.3,age);
        vec2 puff=turn(id+t)*xy*(.42+age*1.55)*px;
        vPos=tipView+upView*((.22+age*8.2)*px)+rightView*(drift*px)+vec3(puff,0.);
        vPos.z+=(.25+id*.004)*px;
        paint=vec4(.94,.95,1.,.42*(1.-age)*smoothstep(0.,.09,age)*smokeFade);
        heat=hash(id+3.);
        if(q>=44) {
            // Sparks from the flint, and in the end a long breath out of the mouth.
            float r=hash(id*1.7),s=hash(id*2.9+5.),k=hash(id*4.3+9.);
            if(q<58) {
                age=(t-2.07-.10*r)/(.18+.20*s);
                if(age<=0. || age>=1.) { gl_Position=vec4(2.,2.,0.,1.); return; }
                kind=9;
                float a=mix(.25,2.35,k),far=(2.2+2.6*s)*age*(1.-.35*age);
                vec2 go=vec2(cos(a),sin(a)),now=normalize(go*(1.-.7*age)-vec2(0.,1.5*age));
                vec3 across=cross(vec3(0.,0.,1.),rightView*now.x+upView*now.y);
                vPos=wickView+rightView*((.47+go.x*far)*px)+upView*((.05+go.y*far-2.1*age*age)*px);
                vPos+=(rightView*now.x+upView*now.y)*(xy.x*.40*px)+across*(xy.y*.10*px);
                vPos.z+=.45*px;
                paint=vec4(1.,1.,1.,1.-age*age);
            } else {
                age=(t-4.24-.50*float(q-58)/28.)/.80;
                if(age<=0. || age>=1.) { gl_Position=vec4(2.,2.,0.,1.); return; }
                vec3 ahead=-ModelViewMat[2].xyz,mouth=tipView-ahead*4.3;
                float far=1.-(1.-age)*(1.-age);
                vPos=mouth+ahead*(11.*far)+upView*(px*2.6*age*age);
                vPos+=(rightView*(r-.5)+upView*(s-.5))*(px*4.2*far)+vec3(turn(id+t*.7)*xy*(.45+3.1*far)*px,0.);
                paint=vec4(.93,.94,.99,.30*(1.-age)*smoothstep(0.,.10,age)*smokeFade);
            }
        }
    }
    gl_Position=ProjMat*vec4(vPos,1.);
#else
    vec3 p,n;
    mat4 mat;
    if(q<96) {
        // Cigar in cigarFrame (origin = outer burning tip, +Z toward mouth).
        mat=ModelViewMat;
        int ring=q/12;
        float a=(float(q%12)+st.x)*.52359878;
        vec3 rad=vec3(cos(a),sin(a),0.);
        float bounds[8]=float[8](0.,.18,.38,2.40,2.52,3.06,3.18,4.72);
        if(ring<7) {
            float d=mix(bounds[ring],bounds[ring+1],st.y);
            p=vec3(0.,0.,d)+rad*(ring>=3&&ring<=5?.43:.395);
            n=rad;
            paint.rgb=vec3(.41,.188,.078)*(.88+.14*sin(floor(d*8.)*19.+float(q%12)));
            if(ring==3||ring==5) paint.rgb=vec3(1.,.74,.27);
            if(ring==4) paint.rgb=vec3(.59,.048,.028);
            if(ring<2) {
                float burn=cue(2.48,2.80);
                paint.rgb=mix(paint.rgb,ring==0?vec3(.58,.52,.47):vec3(.34,.11,.035),burn);
                heat=burn*(ring==0?.42:.92)*(.85+.65*drawIn)*(.93+.07*sin(t*24.));
            }
        } else {
            p=rad*(.395*st.y);
            n=vec3(0.,0.,-1.);
            paint.rgb=vec3(.28,.10,.04);
            heat=cue(2.46,2.78)*(.66+.45*drawIn)*flare;
            kind=6;
            uv=rad.xy*st.y;
        }
    } else {
        // Zippo lighter in lighterFrame (origin = wick base, +Y up).
        if(t<1.48 || t>4.12) { gl_Position=vec4(2.,2.,0.,1.); return; }
        mat=TextureMat;
        int lq=q-96;
        int part=lq/6,f=lq%6;
        vec3 v=boxVert(f,st,n);
        vec3 metal=vec3(.72,.77,.85);
        vec3 size,center;
        if(part==0) { size=vec3(.90,1.18,.55); center=vec3(0.,-1.98,0.); kind=f==0?8:7; }
        else if(part==1) { size=vec3(.60,.44,.40); center=vec3(0.,-.39,0.); kind=2; }
        else if(part==2) {
            size=vec3(.90,.52,.55);
            kind=7;
            // Crisp inertia snap-open with slight overshoot bounce off the hinge stop, flung wide back (~155 deg), closes on drop.
            float openSnap=cue(1.80,1.94);
            float overshoot=cue(1.88,1.99)-cue(1.99,2.11);
            float bounce=.22*(cue(2.05,2.14)-cue(2.14,2.24));
            float closeSnap=1.-cue(3.80,3.96);
            float angle=(-2.70*openSnap-.38*overshoot+bounce)*closeSnap;
            center=vec3(.90,-.81,0.);
            v*=size;
            v.xy=turn(angle)*(v.xy+vec2(-.90,.52));
            n.xy=turn(angle)*n.xy;
            size=vec3(1.);
        }
        else if(part==3) { size=vec3(.15,.22,.57); center=vec3(.90,-.81,0.); metal*=.58; }
        else if(part==4) { size=vec3(.24,.25,.42); center=vec3(.47,-.07,0.); metal*=.40; }
        else if(part==5) { size=vec3(.91,.065,.56); center=vec3(0.,-3.12,0.); metal*=.42; }
        else if(part==6) { size=vec3(.085,.20,.085); center=vec3(-.06,.05,0.); metal=vec3(.20,.18,.16); }
        else { size=vec3(.91,.065,.56); center=vec3(0.,-.82,0.); metal*=.40; }
        p=center+v*size;
        paint.rgb=metal*(kind>=7?1.:.62+.28*sin(p.x*4.2+t*1.4)+.22*smoothstep(.55,.85,p.x));
    }

    vec4 vPos=mat*vec4(p,1.);
    vec3 nView=normalize(mat3(mat)*n);
    float diff=max(0.,dot(nView,normalize(vec3(-.35,.78,.52))));
    paint.rgb*=worldLight*(.56+.44*diff);
    vec3 flameView=TextureMat[3].xyz+normalize(ModelOffset)*(.85*px);
    vec3 delta=flameView-vPos.xyz;
    float d2=dot(delta,delta)/(px*px);
    float heatScale=q<96?6.5:2.2;
    heat+=fire*flare*heatScale/(4.6+d2)*(.42+.58*max(0.,dot(nView,normalize(delta))));
    gl_Position=ProjMat*vPos;
#endif
}
